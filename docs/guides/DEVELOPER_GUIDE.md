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

# Developer guide: connectors, plugins, modules and the API

This guide is for people who change Drishti's code or connect it to other systems. It explains how the repository is laid out,
how to build, run and test it from a fresh clone, which rules the build enforces, how a request (a view, a BI question, a live
tick) travels through the code, and gives worked recipes for the changes people make most often. Then it shows how to choose,
combine and write a **connector** (a source plugin), and how to call the server's **API** from scripts, notebooks and Excel. Part 12
is **How to create …**: a module, a plugin, a binding, a distribution, a compute and a visual, then one example that joins them.
Every class, path and command here exists in the repository; the recipes follow the idioms of the real classes they imitate.
Every endpoint, with its parameters and a captured answer, and every error code are in [API_REFERENCE.md](API_REFERENCE.md).

If you only want to run Drishti, read [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine); to run it from IntelliJ IDEA and PyCharm, read
[IDE_GUIDE.md](IDE_GUIDE.md). For the design and its reasons, read [ARCHITECTURE.md](../architecture/ARCHITECTURE.md), the BI model
architecture [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer) and the [decision records](../architecture/DECISIONS.md).

The API references are at **Help → Developer**, generated from the code: the Javadoc of the [plugin and connector SPI](/help/reference/latest/java/drishti-api/index.html) and the [shard machinery](/help/reference/latest/java/drishti-compute/index.html) with [`ShardedMeasure`](/help/reference/latest/java/drishti-server/com/ash/drishtiplatform/framework/server/shard/ShardedMeasure.html), and the Python references of the [compute worker package](/help/reference/latest/python/drishti_engine_python/contract.html), [BI Python items](/help/reference/latest/python/core/python_items.html), [`drishti.py`](/help/reference/latest/python/drishti.html) and [`drishti_client`](/help/reference/latest/python/drishti_client.html), the pack generator helpers ([`readme`](/help/reference/latest/python/readme.html), [`packsamples`](/help/reference/latest/python/packsamples.html), [`upper`](/help/reference/latest/python/upper.html), [`walks`](/help/reference/latest/python/walks.html)) and the test-data helpers ([`samplegen`](/help/reference/latest/python/samplegen/dates.html)). What you add to these surfaces is documented as you write it: the drill fails on a public Java member without a comment, a broken `{@link}`, or a public Python function without a docstring and type hints (`python3 tools/api_docs.py check`; [Tools](CLI_REFERENCE.md#api-references)).

## Contents

1. [The repository](#1-the-repository)
2. [Building and running from source](#2-building-and-running-from-source)
3. [Project rules](#3-project-rules)
4. [How a request travels through the code](#4-how-a-request-travels-through-the-code)
5. [Recipes](#5-recipes)
6. [Testing strategy](#6-testing-strategy)
7. [Debugging](#7-debugging)
8. [Common pitfalls](#8-common-pitfalls)
9. [Releasing](#9-releasing)
10. [Connectors: choosing, combining and writing one](#10-connectors-choosing-combining-and-writing-one)
11. [The API: calling the server from scripts, notebooks and Excel](#11-the-api-calling-the-server-from-scripts-notebooks-and-excel)
12. [How to create …](#12-how-to-create-) a module, a plugin, a binding, a distribution, a compute and a visual, step by step, and all of them together

## 1. The repository

Drishti has two programs. The **server** is one Spring Boot 3.5 application on Java 25 (Java 25 only)
(`drishti-server`), built from a Maven reactor of internal modules; it reads every source, lays out every screen, answers every BI
question and pushes every live change. The **console** is a FastAPI and Jinja2 web application in `drishti-console/` that renders the
server's JSON; the browser draws what it is sent and computes no number of its own (the BI rule *the servers compute, the browser
draws*, [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). Domains are **packs** (`config/packs/`),
which are content and configuration, not code: thirteen ship, in four modules (`ls modules/*/packs` lists them), every attribute of their documents in UPPER_SNAKE.

### 1.1 Java modules

All Java code lives under the package `com.ash.drishtiplatform.framework`. The parent POM (`pom.xml`, artifact `drishti-parent`) inherits from
`spring-boot-starter-parent`, which aligns library versions, so there is no separate BOM module.

**Subject folders.** The modules sit in a handful of folders by subject, so the repository's root shows these instead of every module.
A module's folder is its artifact id (`kernel/drishti-server`, artifact `drishti-server`), and an artifact id never changes when a
module moves, so jars, run configurations and anything outside the build do not notice; a Maven command names a module by its
artifact id (`./mvnw -pl :drishti-server -am ...`), which works wherever its folder is.

| Folder | Modules | What they are |
|---|---|---|
| `kernel/` | `drishti-common`, `drishti-module-runtime`, `drishti-registry`, `drishti-engine`, `drishti-engine-host`, `drishti-identity`, `drishti-packs`, `drishti-server` | the platform's spine: the shared library, the module runtime, the access registry, the view engine, the host of the hosted engines of `lib/engines` (`drishti-engine-host`, on the host library of the engine API), identity, packs and the Spring Boot application |
| `capabilities/` | fifteen `drishti-cap-*` modules (`api`, `analytics-host`, `analytics-items`, `cluster`, `collab`, `entitlements`, `genui`, `items`, `lake-access`, `links`, `live-tables`, `model`, `module-host`, `pivot`, `rachana-host`) | the server's feature packages, each a Maven module that depends only on the capabilities its `pom.xml` names (the rule is `kernel/drishti-server/src/test/resources/guards/capability-modules.yaml`); the controllers, security, the BI engine and the module and Sutra tooling live here, and `drishti-server` wires them |
| `compute/` | `drishti-rachana`, `drishti-inference`, `drishti-compute`, `drishti-tables` | what computes: the grammar and its expression language, layout inference, the compute engine (vectors, BLAS, sharding, the Python workers), the table layer (the pivot engine is `engine-analytics` of drishti-platform-engines, called in process by the analytics host) |
| `lake/` | `drishti-lake-host` | Drishti's side of Drishti Lake: the shipped lake files, the catalog, the one runtime of the process, the loader and checker started with it, the connectors' read helper. Drishti Lake itself (the lake files, the Delta, Iceberg and files stores, the loader, the in-memory lake, the data inbox, the read API) is a product with its own repository, used as jars |
| `net/` | `drishti-net`, `drishti-flight` | between machines: Drishti\*net membership and routing, and Arrow Flight |
| `plugins/` | `drishti-connectors` and the twelve `drishti-plugin-*` | the connectors: the light ones built in, one module; each with a driver or a native library a plugin of its own ([§1.2](#12-source-plugins)) |
| `modules/` | `external_data`, `market_data`, `news_and_events`, `reference_data` | the stock modules, each packed into a `.dmod` (`market_data` has Java of its own, `market-data-service`) |
| (Drishti API repository, `java/`) | `drishti-api`, `drishti-kernel-api`, `drishti-plugin-kit`, `drishti-module-parent`, `drishti-module-archetype` and the engine API artifacts | the plugin and connector SPI, the module API (the kernel API) and the Module SDK ([§1.6](#16-the-module-sdk)); the framework compiles against them at one version (`drishti.api.version`) and `build sdk` builds the SDK folder from them |
| (Drishti AI repository, `java/`) | `drishti-ai-api`, `drishti-ai` | the LLM provider and MCP client layer ([ADMIN_GUIDE.md section 27](ADMIN_GUIDE.md#27-ai-model-providers-and-mcp-servers)); the framework compiles against the API, the implementation jar is an optional add-on |
| `packaging/` | `drishti-app`, `dist` (`drishti-modules`) | what the build ships: the server jar (the kernel; no module in it), the first-party `.dmod` packages (`packaging/dist/target/dmod`, installed into `modules/` by the same Maven build) and the engine JARs of Drishti Engines (installed into `lib/engines`). Drishti Elements is its own repository, vendored as bundles |
| `testing/` | `drishti-it`, `drishti-modules-it`, `drishti-testkit`, `drishti-testroots`, `drishti-benchmarks` | repository-wide rules, the packaged-server tests, the connector contract kit, the JMH benchmarks |

**A module per subject, not per class group.** A small part is a package of its neighbour rather than a module of its own: the disk
cache (`diskcache`) and the message-queue connectors' state store (`messaging`) live in `drishti-common`, the entity links (`graph`) in
`drishti-engine`, the lake files, the data inbox and the in-memory lake are packages of Drishti Lake (`com.ash.drishtiplatform.lake.config`, `.inbox`,
`.memory`), and the light connectors in `drishti-connectors`. Where a module wall would keep two parts apart, an architecture
rule does ([§3.4](#34-architecture-rules)): the lake files and the lake file access do not see each other, the loader sees neither the
inbox nor the in-memory lake, the disk cache sees nothing of `common`, and so on.

| Module | Package | What it owns | Key classes |
|---|---|---|---|
| `drishti-api` (Drishti API repository) | `api` | The plugin SPI and data model. **No Spring**, no internal dependencies. | `SourcePlugin`, `PluginManifest`, `SourceCapabilities`, `SourceContext`, `EntityRef`, `EntityDocument`, `Provenance`, `AsOf`, `DataNode`, `HitIndex`, `PluginNotConfigured` (and, in `drishti-plugin-kit`, `HitIndex`) |
| `drishti-common` | `common`, `diskcache`, `messaging` | JSON, shape fingerprints, branding, a pack's samples (`PackSamples`) and live settings (the error codes and `DrishtiException` are in `drishti-api`, `api.error`; retries are `RetryPolicy` and `RetryBoard` of Drishti Tools); a disk-backed, size-bounded, self-clearing cache (RocksDB) for live connector state; the latest-state store and live fan-out shared by the ActiveMQ and RabbitMQ connectors. | `JsonCodec`, `ShapeFingerprinter`, `Branding`, `PackSamples`, `LiveSettings`, `diskcache.DiskCache`, `messaging.MessageStateSource` |
| `drishti-rachana` | `rachana` | The Rachana grammar: the Sutra model, the YAML parser (`*.sutra.yaml`, `rachana: 1.3`, the language level the server runs; a 1.2 Sutra that uses no fragment still reads), the registry with hot reload, the JSON Schema of the language, Rachana-EL, formats and tones. | `SutraRegistry`, `SutraMatcher`, `parse.SutraParser`, `parse.SutraBuilder`, `RachanaSchema`, `model.PanelKind`, `el.ElCompiler`, `el.Functions`, `format.Formats` |
| `drishti-inference` | `inference` | Layout inference: semantic hints, rules, the merge of a Sutra with inferred panels. | `InferenceEngine`, `Rules`, `Semantics`, `LayoutMerger`, `EffectiveLayout` |
| `drishti-engine` | `engine`, `graph` | Sources and routing (including a **union** of connectors that serve one kind together), the view pipeline, binding, the ViewModel, commands and type-ahead, search, history, impact, business dates, live topics; entity references (which fields link to which kinds) and link badges. | `ViewPipeline`, `source.SourceRegistry`, `source.SourceRouter`, `source.ConnectorInstance`, `bind.Binder`, `view.ViewModel`, `view.PanelData`, `live.TopicHub`, `live.ViewStream`, `command.CommandParser`, `search.StructuredSearch` |
| `drishti-identity` | `identity` | Users, passwords, roles, lockout, preferences, pack switches and the audit trail, in SQLite or PostgreSQL through JPA. | `UserService`, `JpaUserStore`, `RoleStore`, `PackStateStore`, `JpaAuditLog`, `IdentityDatabase`, `db.IdentityRepositories` |
| `drishti-packs` | `packs` | Loads the enabled packs and turns them into the lowest-precedence property source; reads the packs' connector templates (it writes no connector file). | `PackLoader`, `PackLineage`, `PackEnvironmentPostProcessor` (registered in `META-INF/spring.factories`) |
| `drishti-ai-api`, `drishti-ai` (Drishti AI repository) | `ai.api`, `ai` | The LLM provider layer and the MCP client: providers (Anthropic, OpenAI-compatible through Spring AI, a mock), model registry, call policy, prompt masking, MCP clients over streamable HTTP. The server compiles against `drishti-ai-api`; the implementation jar is an optional add-on. **Off by default**; see [ADMIN_GUIDE.md › 27.1 Model providers](ADMIN_GUIDE.md#271-model-providers) and [ADMIN_GUIDE.md › 27.2 The MCP client: other servers' tools, behind Drishti's policy](ADMIN_GUIDE.md#272-the-mcp-client-other-servers-tools-behind-drishtis-policy). | `ai.api.LlmGateway`, `ai.api.LlmRegistry`, `ai.api.LlmProvider`, `AnthropicProvider`, `SpringAiOpenAiProvider`, `ai.api.McpGateway`, `ai.api.McpRegistry`, `ai.api.McpClient` |
| `drishti-lake-host` | `lakehost` | Drishti's side of Drishti Lake (the product's jars: `lake-api`, `lake-io`, `lake-config`, `lake-delta`, `lake-iceberg`, `lake-files`, `lake-load`, `lake-memory`; its own repository, its own gate). `DrishtiLakeCatalog`: the shipped lakes (every jar's and live module's `drishti/lakes/shipped.txt`), the packs' files from the one resolution, the connectors' templates, the named lake writers and the modules' `ReadyRule` extensions. `DrishtiLake`: the one `LakeRuntime` of the process, built once from the server's settings (`lake.*`, `LAKE_*`) with the catalog and the `mem://` storage. `DrishtiLakeCli load` and `check`: the loader and `LakeCheck` with that runtime (the server's loader child process and `tools/drishti.py lake` start it). `LakeReads`: opens a connector's lake through the product's read API and maps a failed read to `UnreadableData`. | `DrishtiLakeCatalog`, `DrishtiLake`, `DrishtiLakeCli`, `LakeReads` |
| `drishti-testkit` | `testkit` | Contract tests every source plugin of a kind must pass. | `DatedSourceContract`, `MessageSourceContract`, `BrokerOutage` |
| `drishti-module-runtime` | `module.runtime` | The module runtime ([§1.5](#15-the-module-runtime)): the `.dmod` package and its hash list, the manifest, verification V1–V8, discovery, the dependency resolver, a class loader and a child Spring context per module, the live route table, the registry of contributions and the unload sequence with its leak check; and the conformance checks C1–C18 ([§1.6](#16-the-module-sdk): `module.conformance`, run by `ModuleCli` in the server jar). Spring and Jackson only; one implementation for the kernel and the console. | `ModuleRuntime`, `conformance.ModuleConformance`, `KernelLibraries`, `DmodManifest`, `Dmod`, `ModuleVerifier`, `DependencyResolver`, `ModuleClassLoader`, `RouteTable`, `Contributions`, `LeakCheck` |
| drishti-api `java/drishti-module-archetype`, `-parent` | `sdk` | The Module SDK ([§1.6](#16-the-module-sdk)): the archetype of a module project and the parent it inherits, whose executions run the server jar's packer and verifier (validate, pack the `.dmod`, the conformance checks C1–C18). | (none: the parent binds `exec-maven-plugin` to `java -jar <server jar> module verify` and `module pack`) |
| `drishti-app` | (none) | The runnable jar, no code and no module: the kernel as `lib/drishti-server-<v>-exec.jar`. The modules are `.dmod` packages beside it in `modules/` (`build modules`, or `build all` for the jar and the modules); with none, Health says *no modules*. | |
| `drishti-server` | `server` | The Spring Boot application: `DrishtiApplication`, the wiring, and the packages `admin`, `capacity`, `home`, `kernelapi`, `playground`, `settings` and `sources`. Every other feature package of `com.ash.drishtiplatform.framework.server` (`api` with the REST and SSE controllers, `security`, `bi`, `alerts`, `governance`, `cli`, `loads`, `pivot`, `reports` ...) is in the capability module that owns it (`capabilities/`, above); the BI engine is `bi` of the model and analytics capabilities (section 4.4). | `DrishtiApplication`, `api.*Controller`, `security.Entitlements`, `security.TokenFilter`, `governance.SutraGovernance`, `cli.ModuleCli`, `analytics.host.mq.MqService`, `analytics.host.query.QueryService` |
| `drishti-it` | `it` | Repository-wide rules, as tests only (the capability dependency rule is a guard file of the server, `guards/capability-modules.yaml`). | `ArchitectureRulesTest`, `LicenseHeaderTest`, `SourceFileSizeTest`, `NoBlockingUnderSynchronizedTest` |
| `drishti-benchmarks` | `benchmarks` | JMH benchmarks of the hot paths (fingerprint, Rachana-EL, formats, cold inference). | `HotPathBenchmark` |

### 1.2 Source plugins

The connectors live under `plugins/`. The light ones (no client library, no native code) are **built in**: one module,
`plugins/drishti-connectors`, a package each (`plugin.file`, `plugin.rest`, ...), their READMEs with the other built-in types in
`docs/connectors/types/<type>/`. Every connector with a driver or a native library is a **plugin** module of its own (it can then go
in the `lib/` folder instead of the jar). Each depends on `drishti-api` (plus `drishti-common`, and `drishti-testkit` for tests) and
registers itself in `src/main/resources/META-INF/services/com.ash.drishtiplatform.api.SourcePlugin`. The server depends on all of
them, so they are on its class path; each starts only when enabled or used by a named connector, one YAML file per connector in
`config/connectors/` ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors), [section 10](#10-connectors-choosing-combining-and-writing-one)).

| Module | Plugin name | Reads | Extra internal dependency |
|---|---|---|---|
| `drishti-connectors` | `demo`, `file`, `rest`, `feed`, `news`, `yfinance` | The built-in light connectors: the enabled packs' `samples/` with random-walk ticks ([demo](../connectors/types/demo/README.md)); JSON or JSON Lines documents in a folder, dated by folder ([file](../connectors/types/file/README.md)); an HTTP/JSON service ([rest](../connectors/types/rest/README.md)); public feeds: NY Fed SOFR, ECB €STR and FX, US Treasury, FRED ([feed](../connectors/types/feed/README.md)); headlines for a named entity from Google News RSS ([news](../connectors/types/news/README.md)); a quote and price history from Yahoo Finance ([yfinance](../connectors/types/yfinance/README.md)) | `drishti-common` |
| `drishti-plugin-jdbc` | `jdbc` | A database by your own SQL (query mode) and its write commands | — |
| `drishti-plugin-lake` | `delta` | Delta Lake tables through Delta Kernel (no Spark), with time travel; through Drishti Lake's Delta reader (no Hadoop); the demo lakes and every shipped pack's store | `drishti-lake-host` |
| `drishti-plugin-cassandra` | `cassandra` | Apache Cassandra, ScyllaDB, Astra: a keyspace per data domain, a partition per business day, generation and bucket keyed by id, `entity_days` and `kind_days` (`CassandraLayout`); `CassandraLoader` writes it, a day under a new generation | — |
| `drishti-plugin-redis` | `redis` | Redis (standalone or Cluster): today and recent days in memory, with live updates | — |
| `drishti-plugin-mongodb` | `mongodb` | A document per entity per business day, in a collection per data domain | — |
| `drishti-plugin-lake` | `iceberg` | Apache Iceberg tables in Drishti's layout (path-based or a REST catalog), with time travel; through Drishti Lake's Iceberg reader (no Hadoop) | `drishti-lake-host` |
| `drishti-plugin-iceberg-external` | `iceberg-external` | Iceberg tables other engines write, rows as documents, read-only, through Drishti Lake's Iceberg reader | `drishti-lake-host` |
| `drishti-plugin-duckdb` | `duckdb` | Every data domain in one embedded DuckDB file | — |
| `drishti-plugin-kafka` | `kafka` | Compacted topics of entity documents | `drishti-common` (`diskcache`) |
| `drishti-plugin-activemq` | `activemq` | ActiveMQ queues and topics | `drishti-common` (`messaging`) |
| `drishti-plugin-rabbitmq` | `rabbitmq` | RabbitMQ queues | `drishti-common` (`messaging`) |
| `drishti-plugin-s3` | `s3` | Documents in Amazon S3 or an S3-compatible store | — |

Besides these, the engine has the built-in plugin type `derived`: entities computed from other kinds (a pack's connector makes the pages of one kind from the rows of another).

### 1.3 How the modules depend on each other

Compile-scope dependencies, from the POMs:

```text
drishti-api (own repository)       (nothing internal; no Spring)
└── drishti-common                 (with the packages diskcache and messaging; RocksDB)
    ├── drishti-rachana
    │   └── drishti-inference ──── drishti-engine (with the package graph)
    ├── drishti-identity
    ├── drishti-packs
    └── drishti-testkit            (api, common)
drishti-lake-host                 (api, kernel-api, engine; on Drishti Lake's jars: the lake core, Delta, Iceberg, the loader, the in-memory lake, the inbox)
plugins/*                         (api, common; delta and iceberg add drishti-lake-host, and read through the product's read API)
drishti-server                    (engine, identity, packs, capabilities, drishti-lake-host, drishti-connectors and all eleven plugins)
capabilities/*                    (entitlements first; each names the others it may use in its pom)
drishti-it                        (server, testkit)
drishti-benchmarks                (inference)
```

`ArchitectureRulesTest` keeps these one-way (see [§3.4](#34-architecture-rules)): nothing below the engine may see `engine` or
`server`, the engine may not see `server`, `api` sees nothing internal, the in-memory lake sees neither the
server nor Spring, and the Delta and Iceberg source plugins read the lake through the product's public read API only (`sourcePluginsReadThroughThePublicReadApi`), the product knows no class of Drishti (`theLakeProductKnowsNoDrishti`). The reactor also builds
`examples/connector`, the worked example plugin of [section 10](#1013-a-worked-example-the-dayfolder-plugin).

### 1.4 Everything else

| Folder | What is in it |
|---|---|
| `drishti-console/` | The web console: `run_drishti_web.py` (entry point), `core/` (app factory, backend client, auth, business date, packs, config loader, and one module per feature such as `forms.py`, `rupaka.py`, `controls.py`, `calc.py`), `routes/` (one router per area), `web/templates/` (Jinja2, with `_macros/panels.html` holding one macro per panel kind), `web/static/` (`js/`, `css/`, `img/`, and third-party code under `vendor/`), `config/` (`application.yaml`, `help.yaml`, `workspaces.yaml`), `tests/` (pytest, with a fake backend in `conftest.py`; the Chromium tests are named `*_browser.py`) |
| `modules/<module>/packs/<name>/` | One domain pack: `pack.yaml`, `sutras/`, `samples/` (`catalog.jsonl` and one `<kind>.jsonl` per kind), `config/` (formats, semantics, help, workspaces), `guides/`, `python/` (Calc snippets) and `tests/`. Thirteen ship, in the four modules (the module folders list them; the README has the count).
| `examples/packs/` | Example packs (for instance `compute-demo`), kept as examples and as fixtures for tests written against them; loaded only with `DRISHTI_PACKS_EXTRA_DIRS=examples/packs` |
| `config/connectors/`, `config/connectors.examples/` | The site's connector files (yours: only what differs from a template, or a whole site connector; the server never writes one; not committed) and ready-made examples per store ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)) |
| `config/rupaka/` | The site's own BI files (reports, boards, notebooks, Python items, themes); a module ships its own in `modules/<id>/rupaka/` |
| `run-configs/`, `drishti-console/run-configs/` | The IDE launchers, each project's own (IntelliJ opens `drishti`, PyCharm `drishti-console`), in the folders **IntelliJ-drishti-build/-run/-test** and **PyCharm-console-setup/-data/-run/-check**; as ordinary `*.run.xml` files, no `.idea` in the source: [IDE_GUIDE.md](IDE_GUIDE.md) |
| `data/testdata/` | The committed test data: the datasets the shipped packs read, `.jsonl.gz`, with `testdata.yaml` and a README ([data/testdata/README.md](../../data/testdata/README.md)) |
| `tools/drishti.py` | The one command line over the tools below and the server's REST: `sutra`, `pack ...` (`new`, `make`, `check`, `about-check`, `diff`, `i18n`, `publish`, `install`, `regenerate`, `catalogue`, `bundle`, `verify`, `deploy`, `rollback`, `keygen`), `data ingest|load|profile`, `server health|packs|smoke`, `connector ...`, `bi ...`, `view get|explain`, `design ...`, `lake build|publish|scan|status|demo|maintain`, `doctor`, `completion`, `docs shots`; the `test_cli_*.py` and `test_drishti_cli.py` suites cover it. See [CLI_REFERENCE.md](CLI_REFERENCE.md) and [CLI_REFERENCE.md](CLI_REFERENCE.md) |
| `tools/loaders/` | the daily loaders, one parent folder: `external/` (public reference, statistics and market feeds), `news/` (news and events feeds), `common/` (the one feed engine behind `drishti.py feed`); each folder has a README for the person doing the daily loads ([tools/loaders/README.md](../../tools/loaders/README.md)) |
| `tools/lake/` | the lake commands (`lake build|publish|scan|status|demo|maintain|undo|delete`): thin front ends that configure and start Drishti Lake's loader and upkeep (the writer is chosen by `--engine`, [CLI_REFERENCE.md section 7.6](CLI_REFERENCE.md#76-the-lake-writers---engine)) and add Drishti's parts (the data-load signal, the BI-store stamp, the lake files); the loading rules, guards, archives and maintenance are Lake's ([LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md)) |
| `tools/testdata/` | `publicsnap.py` and `capture_market.py` (the committed public-data snapshots), `sample_docs.py`; an application's own test-data universe is in that application's repository; `test_public_data_pattern.py` and `test_capture_market.py` (the same bytes on every Python) |
| `tools/packgen/` | Pack generators: `common/` (`packbuild.py`, `packsamples.py`, `walks.py`, `upper.py`), and one folder per generated public-data pack (`world/`, `economics/`, `politics/`, `publicsector/`, `funds/`, `gleif/`, `us_equities/`) |
| `tools/samplegen/` | Sample-history helpers: `lake.py` (a pack's sample history as JSONL loader rows), `load_rows.py` (loads such rows into Delta), `layout.py` (the pack-declared lake layout: promoted columns, sorted files), `blocks.py`, `curves.py`, `ids.py`, `legs.py` (trade blocks, yield curves, identifiers with check digits, swap and bond legs), `dates.py` (business-day calendars), `demo_rows.py` (the installed modules' demo data as loader rows) |
| `tools/storeload.py` (`drishti.py data load`) | Load the samples into PostgreSQL, Iceberg, DuckDB, MongoDB, Redis, Aerospike, Cassandra, JSON-lines files or Delta |
| `tools/bench/` | The scale benchmark: `scale.sh <store> <trades-a-day>`, `measure.py`, `report.py`; `results/` keeps each run's raw JSON lines; see [BENCHMARK.md](../admin/BENCHMARK.md) |
| `tools/packgen/pack_from_jsonl.py`, `tools/packmake.py`, `tools/schemapack.py`, `tools/packbundle.py`, `tools/packform.py`, `tools/packdiff.py`, `tools/packi18n.py`, `tools/packregen.py`, `tools/sutragen.py`, `tools/authoring.py` | Pack authoring: a pack from JSON lines or from schemas, regeneration of unedited generated files, bundles, the `form:` section, `pack diff`, `pack i18n`; the `tools/drishti.py` commands call them (see [BUILD_GUIDE.md](BUILD_GUIDE.md) and [CLI_REFERENCE.md](CLI_REFERENCE.md)) |
| `tools/realdata/`, `tools/docs/`, `tools/elements-demo/` | The real-data builds of the world-economy pack ([WORLD_DATA_GUIDE.md (world-economy)](WORLD_DATA_GUIDE.md#the-world-economy-data-in-detail)); the documentation screenshots (`tools/docs/screenshots.py`, `shots/`, one module per guide and tutorial); a sample host page for Drishti Elements |
| `tools/packreg/` | `packreg.py`: signing keys, publishing packs to a signed registry, verifying one (ADR-018); `test_packreg.py` |
| `tools/` (files) | `drill.sh` (verify and publish), `calcruntime.py` (`drishti.py calc install`: installs Calc's Python runtime, pinned and verified, into `drishti-console/web/static/vendor/pyodide/`), `storeload.py` (`drishti.py data load`: the demo data into any of the nine stores), `render_sheet.py` (regenerates the renderer's stylesheet), `make_icons.py` (favicon and app icons), `ingest_jsonl.py` and `ingest_watch.py` (`data ingest`), `serverpacks.py`, `serverconnectors.py`, `doctor.py`, `completion.py`, `viewcmd.py`, `dataprofile.py`, `license_headers.py` (check or insert the copyright header), `test_no_hidden_names.py` (no hidden names, section 8), `rachana/md_to_yaml.py` (converts Markdown Sutras to `*.sutra.yaml`) |
| `deploy/` | `docker/` (`server.Dockerfile`, `console.Dockerfile`, `compose.yaml`, `compose.data.yaml`), `stack/` (a member and node settings), `systemd/`, `jvm/`, `aws/`, `prometheus/`, `grafana/`, `lake-maintenance.yaml`, `rolling.example.yaml`; the use is in [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md) |
| `config/license-header.txt` | The text of the copyright header that `license_headers.py` inserts |
| `data/` | The **data folder** (`DRISHTI_DATA_DIR`): everything Drishti writes at run time, all git-ignored except `testdata/`: `delta/` (the demo lakes), `bi-store/` (BI columns and rollups), `identity/`, `feeds/`, `packs/` (`added.yaml`, installed archives), `loads/`, `governance/`, `collab/`, `reports/`, `qa/` (the QA profile), `build/` (tool output and staging), `drill/` (the drill's logs) |
| `docs/` | These documents, by audience: `guides/` (getting started, user, developer, API, Rachana, reports and troubleshooting guides), `tutorials/` (18 hands-on tutorials), `connectors/` (the connector and plugin guides, a design document per store, demo data), `admin/` (operations, configuration, users, performance; the runbooks are in OPERATIONS_GUIDE.md), `architecture/` (architecture, design notes and the ADRs under `architecture/adr/`); `README.md` is the index; reference mockups and logos under `requirements/` |
| `.github/workflows/fast.yml`, `windows.yml` | CI: `fast.yml` builds Tools, Rachana and Lake from their release tags and Drishti API and the platform engines beside the checkout, packages Drishti (`./mvnw -B -q package -DskipTests`; Java 25), then runs the header check, `docs generate --check` and the docs and Help tests on Python 3.13; `windows.yml` builds on Windows, runs the native Delta engine, the Delta connector and server tests, then the Python commands (`build jar`, `setup`, `setup --check`, `start server`, `status`, `stop server`) with the server on a small lake asked for a view, a search and a past date |

### 1.5 The module runtime

`drishti-module-runtime` loads **modules**: separately built packages (`<id>-<version>.dmod`) installed unpacked under a module folder
as `<folder>/<id>/<version>/` with the package beside them (the design: [KERNEL_AND_MODULES.md sections 3, 4, 9.8 and 12](../architecture/KERNEL_AND_MODULES.md#3-the-module-package-dmod)).
It is a library; a host (the kernel, and the console) makes one `ModuleRuntime` and adds only its own kind of contribution through
`ModuleHost`. With no module folder, or an empty one, it does nothing.

```java
ModuleRuntime rt = new ModuleRuntime(KernelFacts.ofKernel(), kernelContext, kernelClassLoader, host);
List<ModuleHealth> rows = rt.start(List.of(modulesDir), ModuleDiscovery.readActive(activeYaml), id -> enabled(id));
rt.routes().lookup("/m/acme/items/c1");               // 200 draw it, 308 moved, 404 off
rt.unload("acme", ModuleRuntime.Leave.REMOVE, hot);  // the design's steps 1-9; hot drops the class loader and checks it is collected
```

| Step | Class | What it does |
|---|---|---|
| Package | `Dmod` | packs a folder (`module.yaml` first and stored, `META-INF/DMOD.MF`: `<sha-256>  <path>` per file), unpacks one (a path leaving the folder is refused), verifies an unpacked folder and the package beside it against the hash list. Package signing is not built: a package with no `DMOD.SIG` is accepted with a Health note |
| Manifest | `DmodManifest` | every field of the design's `module.yaml`; V1 refuses an unknown field, a missing required one, `format` other than 1, an unreadable version or range, and `taint` |
| Discovery | `ModuleDiscovery` | `<folder>/<id>/<version>/module.yaml` in folder order (first wins), the highest version |
| Checks | `ModuleVerifier`, `Claims` | V1 (id and version name the folders), V2 (hashes; no executables; no kernel API classes in a jar; native code only when declared and allowed), V3 (the API ranges the host knows), V5 (licence), V6 (API prefix, aliases, words, kinds and lenses against the kernel's reserved names and every loaded module), V7 (data needs parse; satisfiable when the host knows its kinds), V8 (memory budget: a warning, a refusal when strict) |
| Order | `DependencyResolver` | V4: topological by `requires`, then by id; a missing, out-of-range, refused or conflicting module refuses its dependants; a cycle is refused with its path |
| Code | `ModuleClassLoader` | the kernel first, always (the JDK, the kernel API and every library the server jar ships), then the site's `lib/ext` jars, then the module's own jars (`java/`, then `lib/`); a class of `com.ash.drishtiplatform.framework.` outside the kernel API is never the kernel's (unless in a first-party allowance). It is a Spring `SmartClassLoader`, so Spring keeps no cache of the module's classes |
| Context | `ModuleRuntime` | one `AnnotationConfigApplicationContext` per module, parent the host's, with the module's loader; `java.spring` classes and `java.entry` registered |
| Routes | `RouteTable` | the API namespace `/api/v1/<prefix>/…` and the format-2 `plugin.yaml` routes under `/m/<id>/…`, with aliases; immutable snapshots swapped atomically, looked up without a lock |
| Unload | `Contributions`, `LeakCheck` | a host records each surface with the action that withdraws it; unload runs the design's steps in order, a failing step does not stop the next (its entry stays for a retry); hot unload drops the loader and checks it is collected |

A refused module is absent: no class loaded, no route, only its Health row with the check (`V1`–`V8`, `PY`, `START`) and the words. The tests
build a small module from Java source at test time (`TestModule`), load, route and unload it (leak-free, five times over) and cover every
refusal.

**A module's libraries.** The kernel's libraries always win: a module's class loader asks the kernel first, so a library the server jar
ships (Spring, Jackson, SLF4J, Arrow, Kafka clients, Caffeine, SnakeYAML, Delta, Hipparchus, OpenBLAS ...) is always the kernel's copy. Compile
against it with `<scope>provided</scope>` and do not put it in the package. A module that carries one anyway still loads, its copy is never
used, and it is warned of by name and both versions at load (WARN, Health notes) and in `module verify`. The list it is compared with is
`META-INF/drishti/kernel-libraries.txt` in the server jar (`group:artifact:version` per jar of `BOOT-INF/lib`; written by
`packaging/drishti-app`). A library the kernel does not ship goes in the package's `lib/` (`java.lib` in `module.yaml`) and is the module's
alone. A site jar in `lib/ext` wins over a module's copy. Details: [KERNEL_AND_MODULES.md §4.4](../architecture/KERNEL_AND_MODULES.md#44-java-one-class-loader-per-module).

### 1.6 The Module SDK

A module is built apart from the kernel, against the kernel API (the design: [KERNEL_AND_MODULES.md section 8](../architecture/KERNEL_AND_MODULES.md#8-the-module-sdk-and-the-developer-path)).
**A `.dmod` is a documented zip anyone can produce** ([KERNEL_AND_MODULES.md section 3](../architecture/KERNEL_AND_MODULES.md#3-the-module-package-dmod)):
`module.yaml` first, then the module's folders (`java/`, `console/`, `data/`, `packs/`, `docs/` …) and `META-INF/DMOD.MF`, the SHA-256 of
every file. Any build that produces one is fine, **as long as it passes `check`** (the eighteen conformance checks below). Maven is one way,
not the only one: the packer and the checks are one implementation in `drishti-module-runtime` (`ModulePack` packs, `ModuleVerifier` and the
conformance checks verify), run by `ModuleCli` inside the server jar (`java -jar lib/drishti-server-<version>-exec.jar module pack|verify|inspect …`), reached
three ways:

| Way | For | Commands |
|---|---|---|
| **Maven** | a Maven project (the archetype makes one) | `mvn verify`: the parent's executions run the server jar's `module verify --manifest-only`, `module pack`, `module verify --conformance` with the Java that runs Maven (`mvn verify -Ddrishti.home=<Drishti folder>`; no Python) |
| **Any build** | Gradle, Bazel, a script, or `javac` and a folder | `java -jar <Drishti folder>/lib/drishti-server-<version>-exec.jar module pack <folder> [--jar <jar>] [--out <dir>]`, then `module verify <.dmod> --conformance` and `module inspect <.dmod>` |
| **The command line** | Linux, macOS and Windows | `python3 tools/drishti.py module pack <folder>`, `module verify <.dmod> --conformance`, `module inspect <.dmod>`: each runs the same `module` command of the server jar |

The packer and the verifier are `ModuleCli` inside the server jar (`<Drishti folder>/lib`, made by the build; `drishti.py … --jar` names another one). `pack` takes a folder in the `.dmod` layout (`module.yaml` at its root);
the jar named in `module.yaml`'s `java.jars` is either already under `java/` or given with `--jar`. `verify` takes a `.dmod` (a folder only with `--manifest-only`) and
`--conformance` for C1–C18, `--project <dir>` (the sources C10 reads), `--modules-path <folder>[,<folder>]` (folders to look for the modules it requires in), `--with <.dmod>` (more packages to take the modules it requires from; those beside it are always looked at); exit 0 when every check passed, 1 when one failed or
the module was refused, 2 for usage. `inspect` prints the manifest, the parts and the hash list's verdict; `visual <folder> --id <module> --name <kind>` adds a visual. A Gradle build, for example. Run these from your module project's folder (the one with `module.yaml` at its top; the code is the Maven or Gradle project under `java/<id>/`).

```bash
gradle jar                                          # build/libs/greet.jar, compiled against drishti-kernel-api (compileOnly)
java -jar $DRISHTI_HOME/lib/drishti-server-*-exec.jar module pack . --jar java/greet/build/libs/greet.jar --out java/greet/build/dmod
java -jar $DRISHTI_HOME/lib/drishti-server-*-exec.jar module verify java/greet/build/dmod/greet-0.1.0.dmod --conformance --project .
```

For Maven the SDK is two more artifacts of this repository, `com.ash.drishtiplatform.framework:*` at the product's version:

| Artifact | What it is |
|---|---|
| `drishti-module-archetype` | makes a module in the one module layout that builds green on its first `mvn verify`: the `.dmod` content at the folder's top (`module.yaml`, `packs/`, `console/`, `data/`, `docs/`), the code as the Maven project `java/<artifactId>/` with the aggregating `pom.xml` beside `java/`; a function (`Greeting`, a bean of the module's Spring configuration) with its route and page (`console/plugin.yaml` format 2, `console/pages/hello.html`), a style on the theme tokens, a kind with its data contract and the data needs, `docs/` (README with front matter, Help, a guide, a tutorial) and a JUnit test |
| `drishti-module-parent` | the parent the project inherits: Java 25; the kernel API and Spring as `provided` (the kernel supplies them; never inside a `.dmod`); JUnit and AssertJ; the `exec-maven-plugin` executions that run the packager and the verifier of the install's server jar, `java -jar ${drishti.home}/lib/drishti-server-<version>-exec.jar module …` with the Java that runs Maven (`validate`: `module verify --manifest-only`; `package`: `module pack`; `verify`: `module verify --conformance`) |

**The SDK folder.** A third party builds a module from the SDK alone, with no Drishti source. `python tools/drishti.py build sdk` (Java 25 and
the install's Maven wrapper; it runs `package`, never `install`, so nothing reaches `$DRISHTI_LOCAL_MAVEN_REPO`) writes `<Drishti folder>/sdk/`:

| In `sdk/` | What it is |
|---|---|
| `repo/` | a Maven file repository with every Drishti artifact a module build asks for: `drishti-kernel-api`, the test kit, the product's parent pom, `drishti-module-parent`, `drishti-module-archetype`, and Drishti Tools, Rachana, Lake, Math, AI, the Drishti API (engine API and engine kit) and the platform engines at the versions the product pins. `build sdk` refuses to finish when a pom in it names a Drishti artifact it does not hold, so a module also builds with an empty local Maven repository; other libraries and Maven's plugins come from your own repository or mirror |
| `settings.xml` | a Maven settings file naming `repo/` by its absolute path: `mvn -s <Drishti folder>/sdk/settings.xml ...` finds the parent and the kernel API in a project that names no path |
| `drishti-module-parent/pom.xml` | the parent pom, for a project that names it by `relativePath` (a sample project does) |

**The framework tier (`build sdk --framework`).** An application repository that is more than a module (it compiles against framework classes beyond the kernel API and runs the framework's own test helpers) takes the framework at one exact revision. `python tools/drishti.py build sdk --framework` writes the same folder with every artifact of the reactor in `repo/` (the application modules, the packaging, the examples and the integration tests are left out), and the `-tests` jar of each module that builds one (`drishti-engine`, `drishti-server`); the folder's `README.md` marks everything beyond the artifacts the README lists first as *lockstep: exact version only*, with no API promise. The application's poms name the framework's parent at that one revision (`-Drevision=...`). The build also installs the stamped `drishti-module-parent` (with `drishti.framework.version` set) into the local Maven repository it was given (`DRISHTI_LOCAL_MAVEN_REPO`, else the `-Dmaven.repo.local` of `MAVEN_ARGS` or `MAVEN_OPTS`, else the default local Maven repository), over the copy that drishti-api's own build leaves there unset, so an application resolving the parent by version finds the stamped one. The test-jars need no change to the reactor: those two modules' poms already build them at `package` (`-DskipTests` still builds the test classes), and the SDK copies them.

The parent's own `<repositories>` entry reads `${drishti.home}/sdk/repo` (`-Ddrishti.home=<Drishti folder>` only: the parent never reads an environment variable, so a build never reads another install).
**Quickstart with Maven: archetype → build → load.** Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 tools/drishti.py build sdk
mvn -B -s sdk/settings.xml archetype:generate -DarchetypeGroupId=com.ash.drishtiplatform.framework -DarchetypeArtifactId=drishti-module-archetype \
    -DarchetypeVersion=$(ls sdk/repo/com/ash/drishtiplatform/framework/drishti-module-archetype) -DarchetypeRepository=file://$PWD/sdk/repo \
    -DgroupId=com.example.greet -DartifactId=greet -Dpackage=com.example.greet
cd greet && DRISHTI_HOME="$(cd .. && pwd)" mvn -s ../sdk/settings.xml -Ddrishti.home="$(cd .. && pwd)" verify    # the test, java/greet/target/dmod/greet-0.1.0.dmod, then "C1 No kernel internals: passed" ... C18
cp java/greet/target/dmod/greet-0.1.0.dmod ../modules/             # the modules folder beside the jar: a server loads its packages at start
curl -s localhost:18480/api/v1/greet/greeting/Asha                 # the module's REST API, mounted by the kernel (after a restart)
rm ../modules/greet-0.1.0.dmod                                     # removed the same way: its paths are unknown (404) at the next start
```

`archetype:generate` runs Maven's own `maven-archetype-plugin`, which is not in the SDK: Maven takes it, as any other plugin, from the repository
your settings name. Where that repository does not hold it, make the same project folder from the template in the SDK and go on with `cd greet`:

```bash
unzip -q sdk/repo/com/ash/drishtiplatform/framework/drishti-module-archetype/*/*.jar 'archetype-resources/*' && mv archetype-resources greet
mv greet/java/__artifactId__ greet/java/greet && mv greet/packs/__artifactId__-pack greet/packs/greet-pack
mv greet/packs/greet-pack/contracts/__artifactId__-greeting.yaml greet/packs/greet-pack/contracts/greet-greeting.yaml
for s in main test; do mkdir -p greet/java/greet/src/$s/java/com/example/greet && mv greet/java/greet/src/$s/java/*.java greet/java/greet/src/$s/java/com/example/greet/; done
find greet -type f -exec sed -i 's/${artifactId}/greet/g; s/${artifactId.toUpperCase()}/GREET/g; s/${groupId}/com.example.greet/g; s/${package}/com.example.greet/g; s/${version}/0.1.0/g; s/${domain}/general/g; s/${drishtiVersion}/1.0.0/g' {} +
```

**A company repository (Artifactory, Nexus).** `-s sdk/settings.xml` takes the place of your own user settings file of Maven, with the mirror it names. Give
your company's file beside it: `mvn -gs <company settings.xml> -s sdk/settings.xml ...`. For the commands that call Maven themselves
(`tools/app.py` of an application) set it once: `export MAVEN_ARGS="-gs <company settings.xml>"`. The mirror in that file must leave the SDK's folder alone:

```xml
<mirror><id>company</id><mirrorOf>external:*</mirrorOf><url>https://maven.example.com/all</url></mirror>
```

With `<mirrorOf>*</mirrorOf>` Maven asks the company repository for the SDK's parts too and does not find them. Maven with no network at all (`-o`) also
refuses a repository in a folder: add `-Daether.offline.protocols=file` to the command or to `MAVEN_ARGS` (it has no effect in a settings file).

(To keep your `$DRISHTI_LOCAL_MAVEN_REPO` untouched while trying it, add `-Dmaven.repo.local=<folder> -Dmaven.repo.local.tail=$DRISHTI_LOCAL_MAVEN_REPO` to each
Maven command: writes go to the folder, reads fall back to `$DRISHTI_LOCAL_MAVEN_REPO`.) The `.dmod` sits directly in `<Drishti folder>/modules` (one folder for every tool and the
server; discovery lists `*.dmod` there and nothing else); at start the server checks its hash list and the eighteen checks, unpacks it under
`<data folder>/cache/modules/` and loads it (a single node needs no `config/placement.yaml` entry: a module the file does not name is placed on it,
and Health notes *single node: placed here*). In a cluster the same file goes into every node's modules folder, one node restarted after the other ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).
**Production loads only verified `.dmod` packages.**

**Edit → rebuild → restart.** While you work on a module, rebuild its package and restart the server; a change shows at the next start.
The module project's folder (the one with `module.yaml` at its top) sits under `<Drishti folder>/modules/`; the commands run from the
Drishti folder.

```bash
python3 tools/drishti.py build modules greet      # (or IntelliJ's Drishti: build modules) the package, stamped for the jar in lib/
python3 tools/drishti.py start server             # the log says "modules from the boot: ... greet"; Admin → Modules shows it ok
```

A module always loads from its verified package. Run `mvn verify` (the eighteen checks) before you ship.

**Several jars.** `java.jars` names the module's own jars (the project's first: a service jar, a compute jar ...); `java.lib` names
third-party jars, packed under the package's `lib/`. Every jar of the package is named in one of the two (V1 refuses one that is not); all of them are
the module's class path, its own first. give the packer every jar with `module pack <folder> --jar <own jar> --jar <jar> --jar <jar>`, each placed by its file
name (`commons-math3-3.6.1.jar`).

```yaml
java: {jars: [acme-service.jar, acme-compute.jar], lib: [commons-math3-3.6.1.jar], entry: com.example.acme.AcmeModule,
       spring: [com.example.acme.ModuleConfig]}
```

A library every module and connector of the site shares (a JDBC driver, a company's own jar) goes into the shared lib folder instead
(`drishti.lib.path`, default `<home>/lib/ext`; [ADMIN_GUIDE.md](ADMIN_GUIDE.md)): a module sees it after its own jars.

**Getting the SDK without the framework source.** `build sdk` runs the framework's Maven reactor, so today it needs a checkout of the framework
at the release's tag (with the pinned Drishti products installed in the local Maven repository: it says which one is missing). A release bundle
carries the server jar and the modules but **not** `sdk/`. A third party therefore gets `sdk/` from whoever builds the release (copy the folder
whole; `settings.xml` names `repo/` by an absolute path, so edit that one path on the new machine, or build the SDK on that machine). Which
Maven plugin versions to mirror into a private repository is the parent pom's `pluginManagement` (`drishti-module-parent/pom.xml`): mirror what it names.
Shipping `sdk/` in the release is a design decision, not made.

### 1.6b An application's own settings file and modules folder

An application (a product built on the framework) is one more settings file, never a change to the framework's. `--settings` takes several files,
comma-separated and absolute (`python tools/drishti.py --settings /abs/framework.ini,/abs/<app>.ini start all`, [CLI_REFERENCE.md](CLI_REFERENCE.md)): a
key set in a later file wins over an earlier one, a `--profile` after both. The application's file holds only what differs: its distribution, which modules
are enabled, its data folder and, when its packages are not in the framework's folder, its modules folder:

```ini
# <settings folder>/<app>.ini
[roots]
drishti.distribution=<app distribution>              # config/distributions/drishti.<name>.yaml: modules, brand, lenses, Home
drishti.modules.home=<app install folder>/modules    # ONE folder (a list is not read today)
drishti.modules.<id>.enabled=true                    # false switches one module off for this run
```

`drishti.modules.home` names one folder or a comma-joined list of absolute folders, which the server's boot reads in order (each folder has its own
`first-party.yaml`). So an application either installs its `.dmod` files into the framework's modules folder (the way an application's own install guide does) or
keeps a modules folder of its own and lists it after the framework's.

### 1.6c A third-party module and the first-party list

`origin: first-party` in `module.yaml` is a claim the kernel verifies against the install's `<modules folder>/first-party.yaml` (id and the SHA-256 of
`META-INF/DMOD.MF`); a claim that does not match loads as third-party ([KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml)).
The procedures:

| Who | Manifest | Install | Result |
|---|---|---|---|
| A third party (a customer, a partner) | `origin: third-party` (or no `origin:`) | copy the `.dmod` into the modules folder (`cp`), restart | third-party: no `kernel-internals:` allowance (C1 refuses internals); everything the public API allows works |
| The product or an application's own modules | `origin: first-party` | `java -jar lib/drishti-server-*-exec.jar module install DMODS --into <modules folder>` (`drishti.py module add` is the set-based way on a running install), restart | the command copies the packages and **rewrites `first-party.yaml` from every package in that folder**, so each one with a first-party claim now verifies |

Rules that follow: do not run `module install` for a package you do not trust to claim first-party (it would list it); a third-party package copied
beside is not harmed by a rewrite (it claims nothing). `module list --loaded` and Health show each module's origin and why. Package signing is not
built, so the list is the only trust there is.

### 1.6d A module written in Python

The module's manifest has a `python:` part ([KERNEL_AND_MODULES.md section 4.6](../architecture/KERNEL_AND_MODULES.md#46-python-compute)): `path:` (package folders),
`wheels:` (a folder of vendored wheels), `requires:` (each needs its wheel) and `host-requires:`. **Its engines are engine JARs**: the Maven project `engines/<project>/` (the generated worker-shell
classes and the package under `engine-code/`) builds one JAR, `module pack --jar` places it as `engines/<name>.jar` (named in `engines: {jars: [<name>.jar]}` of module.yaml), and each engine's
settings are `engines/<id>.yaml` (for example `engines/my_engine_py.yaml`). `engines:` (`module:Class` entry points) and `pool:` under `python:` are the old form: read, frozen, removed in
the next major release; `pool:` without `engines:` is refused, and an engine in both ways is refused. A module's Python runs in supervised workers (no network, no pip at install, one door `PythonRuns`). **Vendored libraries are pure-Python wheels** (`py3-none-any`); a native or compiled file in
the Python folders or a wheel is refused (V2, C9). A library that is native (numpy, pandas, polars, scipy) is not vendored: the module names it in `host-requires:` as a condition
(`scipy: ">=1.13"`) and the node's own Python, `drishti.python`, must already have it. At every start the kernel checks each name on every node where the module's compute part is
placed; a miss refuses the module **on that node** with one sentence that carries the exact `pip install` command, which the kernel prints and never runs
(`python3 tools/drishti.py doctor` and `setup` print the same row per installed module, from `tools/hostlibs.py`). In the old form the module's pool then gets the node Python's site-packages after
its own, and the kernel caps the threads of native libraries from `python.pool.threads` (default 1); an engine JAR's worker has its own options in `engines/<id>.yaml`.

### 1.6e The seams a module fills

What a module brings to the framework's own pages, each found through the module resolvers (the framework names no module; a module off or not in the
distribution contributes nothing; the first owner of a name keeps it):

| Seam | The module's file | Read by |
|---|---|---|
| Pivot presets | `console/pivot-presets.yaml` | the Pivot (`core/pivot_presets.py`) |
| Knowledge pages and glossary | `docs/knowledge/*.md`, `glossary.yaml` | Help, `WHAT <term>` |
| Menus, in-context pages | `menus:`, `in-context:` of `console/plugin.yaml` | menus, the sitemap guard |
| Admin pages | `admin-pages:` of `console/plugin.yaml` | Admin's tab strip |
| Data contract links | `docs/contracts/` pages and the "Data contracts" section of `console/help.yaml` | the data map (`core/datamap.py`) |
| Guide data sections | `docs/guide_data.yaml` | `tools/docs/guide_data.py` (generate and `--check`) |
| Command-line groups | `cli/<name>.py`, `cli:` of `module.yaml` | `tools/drishti.py` |

The design of each is [KERNEL_AND_MODULES.md section 4.7](../architecture/KERNEL_AND_MODULES.md#47-the-console-part-loaded-by-the-drishti-console).

### 1.6a How a module calls the kernel

A module never calls its own server over HTTP. Its Spring context takes the kernel's typed `Kernel` (a bean of the kernel's context; a
module's entry gets the same through `ModuleContext.kernel()`), and a request-serving bean asks it for the person of the request:

```java
@RestController
class MyLandingController {
    private final Kernel kernel;
    MyLandingController(Kernel kernel) { this.kernel = kernel; }

    @GetMapping("/api/v1/my-module/landing")
    Object landing() {
        Person p = kernel.person();                                   // copied from the request in hand
        var found = kernel.records().search(p, "TRD where CURRENCY = 'EUR' limit 50");
        return found.rows();
    }
}
```

Each service (`records()`, `history()`, `dates()`, `settings()`, `live()`, `pivots()`, `lenses()`, `access()`, `operations()`) answers what
the REST path it replaces answers for the same person, through the same doors; a refusal is `Kernel.Refused` (status, code, words).
A person is made by the kernel only (`Kernel.person()`, `Person.onDate`): keep what you work out per person in `kernel.cache(size, ttl)`,
keyed by `Person.key()`. The `Asker` interface (a record of `kernel` and `person`) reads the typed answers as JSON-shaped maps,
as the market-data landing does. Another module's work is asked through `kernel.operations()`. `NoLoopbackTest` fails a
module class that builds a URL on its own server.

### 1.6f Authoring a module: ids, manifest keys, who may use it

The design and every field are [KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml); this is the checklist.

- **The id** is `[a-z0-9][a-z0-9_]{0,63}` with at least one letter: no hyphen. It is the folder, the class-loader name, the events prefix and the first segment of `api.prefix`. The
  archetype takes the id from the Maven `artifactId` and refuses one that is not an id, so name the project `energy_markets`, not `energy-markets`.
- **Scheduled refresh.** A module that computes kinds can have the server recompute them at a fixed time of day, with no scheduler of its own:

  ```yaml
  feeds:
    refresh:
      schedule: { at: "06:30", days: weekdays }   # HH:MM, 24-hour; days: daily | weekdays
      kinds: all                                   # or a list of the module's computed kinds
  ```

  Every kind named must be in `provides.kinds` and be produced by an engine of the package (check C18). Admin → Data feeds lists the run.
- **`required` is not a manifest key.** The application's distribution file marks a module it cannot work without: `- { id: reference_data, required: true }`. A `required:` in
  `module.yaml` is refused (V1).
- **Who may use it.** Nothing in the manifest grants it. An administrator grants roles in Admin → Modules → Access or with `POST /api/v1/admin/modules`
  ([ADMIN_GUIDE.md section 22.2](ADMIN_GUIDE.md#222-who-may-use-a-module-grant-deny-the-default)); each person's own *My modules* choices decide what is listed
  ([section 22.3](ADMIN_GUIDE.md#223-what-people-see-the-activation-policy)). A module's `landing:` is where its card opens.
- **Try it on a running single server**, with no restart: put the package where the server's module folders can see it, then

  | | |
  |---|---|
  | UI | Admin → Modules → Available → **Add** (and **Remove from the set** on the Installed tab) |
  | CLI | `python3 tools/drishti.py module add <id or /abs/path/<id>-<version>.dmod> --reason "trying it" [--entitle admins]`, `module remove <id> --reason "done"` |
  | API | `POST /api/v1/admin/modules/add` and `/remove` |

  A module added to a running server is visible to administrators only until they grant roles. A cluster refuses both with `409 DRS-1033`: put the file in every node's folder and
  restart them one at a time ([CLUSTER_GUIDE.md section 1.10](CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)). Check C14 (*Absent everywhere*) and C16 (*Leaves nothing
  behind*) are what a clean hot remove depends on.
- **A module that moved from hyphen ids.** An installation that ran the old id keeps its data: the server maps the old id in its own stores
  ([KERNEL_AND_MODULES.md section 7.4](../architecture/KERNEL_AND_MODULES.md#74-upgrade-and-rollback)); the module's own manifest, settings keys and distribution entries are renamed by its owner.

### 1.6g Browser functions in Python (preview, off as shipped)

A module may ship a small calculation that runs **in the reader's browser** for a preview, such as a what-if. Every figure it computes is a
preview: nothing that stores, exports, pins, approves or checks a limit takes a figure from the page. It is off unless the console has
`elements.python.enabled: true` (`DRISHTI_ELEMENTS_PYTHON`), and it needs the browser runtime installed (`python3 tools/drishti.py calc
install`).

Each function is one plain `.py` file and a declaration under `browser.python` of `module.yaml`:

```yaml
browser:
  python:
    - name: var_preview                 # the one public function of the file
      file: browser/var_preview.py
      packages: [numpy]                 # numpy, scipy
      in: {pnl: "float64[]", level: number}
      out: number
      timeoutMs: 2000                   # at most 60000
      vectors: browser/var_preview.vectors.json   # test vectors, required unless the function mirrors one of drishti-math (mirrors: drishti-math:<name>)
```

The kinds of `in` and `out` are `number`, `boolean`, `string`, `null`, `float64[]`, `float32[]`, `int32[]`, `uint8[]` and `matrix`.

**The review rules** are applied by `drishti.py module verify` and `module check` on a module folder, and again by the console:

- the file is at most 20 KB and has one public function of the declared name, taking exactly the declared `in`;
- imports only `math`, `cmath`, `numpy`, `scipy` and a short pure standard-library list; no `import *`;
- no `eval`, `exec`, `open`, `getattr` and the like; no name or attribute that starts with `_` or reaches the interpreter or the page; no
  `match` statement;
- no module state besides UPPER_CASE constants.

A function that fails is left out of what the console offers, and the log says why once; the module's other functions stay. The console
offers only the functions of modules on and drawn for the person, each file served under the hash of its content.

### 1.7 What a module can contribute

A loaded module's beans (of its Spring configuration) and the `META-INF/services` entries of its jars that are of one of the kernel's
extension types are seen by the kernel while the module is loaded and gone when it unloads: each one is recorded in the registry of
contributions and withdrawn in the unload's own step ([KERNEL_AND_MODULES.md section 12](../architecture/KERNEL_AND_MODULES.md)). Only
the kernel API (`com.ash.drishtiplatform.api.kernel`) and the entity types its signatures use (`com.ash.drishtiplatform.api`: `EntityRef`,
`EntityDocument`, `AsOf`, `DataNode`) are visible to a module.

| Type (kernel API) | What the kernel does with it |
|---|---|
| `data.KindProvider` | routes the kinds it computes like any source: views, Rachana, the pivot, BI |
| `SourcePlugin` (the plugin API, `com.ash.drishtiplatform.api`): a **connector extension** | routed under its own name while the module is loaded, started with `module-dir` (the installed module) and `data-dir` (`<data>/modules/<id>`) (a module's own file reader, for example). A connector only one module's kinds use ships inside the module; a jar every part may use (a JDBC driver) goes in the lib folder |
| `function.FunctionProvider` | adds its functions to Rachana (the archetype's `<id>_greet(name)` in any expression, Sutra or measure); a name already taken refuses the start |
| `engines.ComputeEngine` | lists and starts it as the engine registry would at start (its switch and needs apply) |
| `@ModuleApi` + `@RestController` | mounts its endpoints under `/api/v1/<prefix>/` (its manifest's `api.prefix`); off: 404 |
| `module.DrishtiModule` (the manifest's `java.entry`) | started with the kernel's `ModuleContext` (kinds as rows, settings `drishti.module.<id>.*`, its data folder, audit, the business date); stopped before its context closes |
| `approvals.ApprovalSource`, `explain.Explainer`, `view.ViewAugmenter`, `pivot.PivotSourceProvider` | the Approvals queue, Explain this number, the views, the pivot's sources |
| `health.HealthFigures`, `capacity.CapacityFigures` | Health and the capacity page |
| `home.MeasureSource`, `home.HomeTable` | the role Homes: a module's engine figures (KPIs, followed measures) and its home tables, read live while the module is loaded |
| `vocabulary.DomainVocabulary`, `official.OfficialResults` | the module's own words, the readers of official results |
| `ai.AiToolProvider` | held for the AI layer |

Pages and their routes come from the console part (`console/plugin.yaml` format 2, served under `/m/<id>/`), through the live route table.

**First-party modules and the allowance** ([KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml)).
The product's own modules say `origin: first-party`; the kernel believes it only when the module's id and the SHA-256 of its
`META-INF/DMOD.MF` are in the `first-party.yaml` of the same build (`module first-party DIR --out FILE` of the server jar writes
it; `packaging/dist` does in the build, and the install into `modules/` writes it again for the packages there). Only such a module may declare `kernel-internals:` (a list, or a file the packer writes in): its
class loader then asks the kernel for those kernel packages too (never a library: every library the kernel ships reaches every module), C1 lets them through, and the packer stamps `kernel-build:`, the one kernel
build it loads on (`module pack --kernel-build ID` or `--kernel-jar FILE`, default the build of the server jar that packs). Anything else is refused in words: an allowance
on a third-party module or on a first-party claim that does not verify (C1), or another kernel build ("built for kernel X, this is Y:
install the matching module", V3). `module inspect` and `drishti.py module list` print the origin; Health's module rows carry it.
For the runtime checks `check` installs the modules it requires (transitively, not optional) beside it, from the packages in its own folder and any `check --with a.dmod,b.dmod`; a module with an allowance is made with its
beans lazy there (the harness has no kernel beans).

**What the bridge also connects for a first-party module's allowance** (a first-party module's own beans): a connector
type (`com.ash.drishtiplatform.api.SourcePlugin` in `META-INF/services`: the connectors whose files name it start, and stop when it leaves), the
engines' catalogue entries (`META-INF/drishti/engines.yaml` in its jar) and their defaults (`engines/<id>.yaml`, added to the settings
last, so the site's `config/engines/<id>.yaml` wins), engine caches (`CacheGroup`, joining the memory budget), readiness gates, drains,
cache reports, ready rules and Flight forms, a REST controller whose every path is already in its namespace (`/api/v1/<prefix>/...`,
mounted as it is), and its class loader, so a pack's reactive connector naming one of its engine classes finds it while it is loaded.
The module's context gets the host's conversion service (`"a,b"` to a list, durations, sizes) and is refreshed with its own loader as the
thread's, so a playground's built-in template is read from the module's jar.

**Leaving without a trace.** When the module unloads, every kernel registry it joined directly (the load service's ready listeners, the
disk budget's folders, the admission gate's load slots and open heaps, the dates engines hold open) drops what belongs to the module's
class loader (`ModuleLoaders`), the shared JSON and conversion caches are emptied of its types, and the leak check waits up to about ten
seconds for a stopping engine's last tasks. Removing a module from a running server and installing it again answers the same, and the
first class loader is collected (`leakFree: true` in the deployment's report).

**The conformance checks** ([KERNEL_AND_MODULES.md section 8.6](../architecture/KERNEL_AND_MODULES.md#86-the-conformance-suite)), each
failure a sentence naming the file and the fix:

| Check | How the tool (and so the plugin) checks it |
|---|---|
| C1 No kernel internals | every class file's constant pool: a type of `com.ash.drishtiplatform.framework` outside `api.kernel`, the plugin API (`com.ash.drishtiplatform.api`) and the module's own packages fails, except a verified first-party module's declared allowance (below) |
| C2 No bespoke UI | pages draw no `<table>`, `<canvas>` or `<svg>`; scripts import only `@drishti/elements-*` and their own files |
| C3 Theme tokens only | CSS: no hex, `rgb()`/`hsl()` or named colours outside `var(--…)`, no `!important` |
| C4 `drishti_` asset prefix | every file under `console/static/` and `elements/` is `drishti_<name>`; no vendored library |
| C5 CSP-clean | no inline `<script>`, `on*=` handler, `javascript:` URL, `eval`, `new Function` or remote origin |
| C6 Routes namespaced | `plugin.yaml` format 2, unique route ids, paths inside the module (served under `/m/<id>/`), each page present; no code in the console part |
| C7 Help, guide, tutorial present | README with front matter, the Help file, at least one guide and one tutorial, every relative link and image of `docs/` present |
| C8 Data contracts present | each provided kind has `packs/<pack>/contracts/<kind>.yaml` with `contract-format: 1`, a `binding-hint:` and no `storage:`; each need names a contract range |
| C9 No secrets, no connectors, pure Python | private keys, cloud keys, `jdbc:` anywhere; connector and secret keys (`connector:`, `password:`, `token:` …) in YAML, except in connector templates (a source module's `connectors:` folder, a pack's `connectors:` entries and `connectors/examples/`) and inbox rules (`dataload:` of the module or a pack), where hosts and secrets stay `${...}` placeholders; the `python:` section's entry points present, every `requires:` vendored as a pure-Python wheel, nothing compiled |
| C10 Licence headers | the publisher's copyright at the top of every Java source, script and style |
| C11 Functions answer | loaded into `ModuleRuntime`, every word of `functions.yaml` has a route that answers 200; every `calc` and `engines` row has a `worked` line, and a `calc` line is run and must give its result; a required module found nowhere fails the check by name (give it with `--with` or put its folder on `--modules-path`; the parent pom passes the repository's `target/dmod` and the install's `modules` folder) |
| C12 Two people at once | no static field that is not final, and no static collection that is not unmodifiable (the class initialiser's `List.of`, `Map.copyOf`, `Collections.unmodifiable…`, `Stream.toList`), in the module's classes; a field that is one value for the whole engine on purpose carries `@EngineWide("why")` (kernel API) |
| C13 Off means gone | switched off, every route answers 404 and nothing stays loaded |
| C14 Absent everywhere | stopped, no contribution is left and the class loader is collected |
| C15 No thread of its own | no class makes a thread; named executors come from `ModuleExecutors` |
| C16 Leaves nothing behind | no shutdown hook, JDBC driver registration, system property, MBean, `java.util.logging`, or `ThreadLocal` that is set and not removed |
| C17 Landing resolves | `landing:` names a Home, console route or kind of the module's own package |
| C18 Feed refresh resolves | every kind named by `feeds.refresh` is in `provides.kinds` and is produced by an engine of the package |

`ModuleCliTest` (in `drishti-server`) runs these paths without Maven: it generates a module from the archetype's templates, compiles it, packs it with the one packer (`ModulePack`), passes the eighteen checks through `ModuleCli`, adds a visual, and a broken copy fails the checks with their words.

### 1.7a A module's console part

The console hosts a module's `console/` part **declaratively** (design: [KERNEL_AND_MODULES.md sections 4.7, 9 and 14.2.1](../architecture/KERNEL_AND_MODULES.md#47-the-console-part-loaded-by-the-drishti-console)):
it reads the files the kernel verified and runs none of them, so a module brings no Python, no Java and no route registration to the
console. Everything is declared in `console/plugin.yaml` (`format: 2`):

| Key | What it gives | Example (the archetype) |
|---|---|---|
| `routes:` | pages under `/m/<id>/…`: `page:` a template of the module (tier 2), `sutra:` a Sutra, opened as the kernel's page of its `function:` (tier 1); the word opens the route (`GREET asha` → `/m/greet/hello/asha`) | `{id: hello, path: "/hello/{name}", page: hello.html, function: GREET}` |
| `menus:` | top-bar entries: `menu:` a menu of the product (`help`, `views`, `economies` …) or a new one of the module; `route:` + `params:`, `href:` or `cmd:` | `{menu: help, label: Say hello, route: hello, params: {name: world}}` |
| `home: cards:` | Home's quick cards (`lens:` to show one in one lens only) | `{title: Say hello, route: hello, params: {name: world}, cmd: GREET world}` |
| `in-context:` | pages that open from another page and have no menu entry of their own (the sitemap guard holds each to a page of a menu): address → where it is reached from | `/m/greet/board: "the Greet board tab of Admin"` |
| `admin-pages:` | Admin tabs after the kernel's, for an administrator only: `id`, `label`, `route:` (a route of the module) or `href:`, `icon`, `desc`; `ADMIN <id>` opens it, and a distribution's `admin.pages` filter applies as to any Admin page | `{id: greet-board, label: Greet board, route: board}` |

Help comes from `docs/help.yaml` (`sections:` with `pages:` of `file:` relative to it; one Help section each, `/help/section/module-<id>`). A page may carry `engine:`: the page is greyed for an administrator, and left out for everyone else, while that engine runs nowhere.

The Help file's other keys (all optional):

| Key | What it does |
|---|---|
| `knowledge:` | "What does this mean?": screen or kind to `slug#anchor` of a Knowledge page |
| `contextual:` | F1: screen to `slug#anchor` of a page of this module |
| `hub:` | the module on the Help hub (below) |

`hub:` is `{position: ..., most-used: [{slug: module-<id>-<n>, label: Quick start guide, position: 1}]}`. `position` is a whole number (the tile's place among the tiles the person
sees, counted from 0), `{before: <tile id>}` or `{after: <tile id>}` (a tile that is not there: at the end); without it the module's tiles stand at the end.
`most-used` adds `slug` pages to the hub's Most used row: `label` (optional) is the chip's text, `position` (optional) its place in the row counted from 0 (else after the console's own). A person sees these only when the module is on for them
(every F1, Knowledge and hub entry is read per request, never from a shared library). A `hub:` that is not this shape refuses the module's console part, and
the console's log says which key and why.

**Two more places a module fills, by their folder alone** (read with the console part, only while the module is on and in the distribution; a name
the kernel or an earlier module (by id) already owns keeps its first owner, and the later one is left out and said in the console's log):

- **Pivot presets**: `console/pivot-presets.yaml`, the kernel's own file format (`presets: {<name>: {title, word, source, lens, landing, help, engine, mode, view, views, meanwhile}}`;
  `config/pivot-presets.yaml` documents each key). `/pivot?preset=<name>` and the preset's word open it; a preset's word grammar is registered by the module's
  Java/Python plugin.
- **Knowledge**: `docs/knowledge/*.md` are Knowledge pages (listed in Help's Knowledge section under the module's title, slug `knowledge-<id>-<file>`), and
  `docs/knowledge/glossary.yaml` is the module's glossary in the kernel's format (`domains:` page and title, `terms:` term, name, synonyms, domain, meaning,
  command). `WHAT <term>` opens an entry on the module's page at its anchor `term-<term in lower case, hyphens>`; the pages carry that anchor as a heading.

**Templates** live in `console/pages/` (check C6) and are rendered in the module's **own Jinja environment**: they extend
`kernel/page.html` (the console's shell: top bar, command line, theme; blocks `title`, `assets`, `page` or `content`, `aside`, `scripts`),
use the Elements macros of `kernel/elements.html` through `elements` (`elements.card`, `elements.grid`, `elements.header`,
`elements.notice`) and the phone parts of `drishti-console/web/templates/kernel/phone.html`, and name their own files `<id>:<path>`. Nothing else is reachable: a
template that includes or extends any other console template is refused. The context has `module` (id, version, title), `route`,
`params`, `asset(path)` (`/m/<id>/static/<version>/<path>`, cached a year: the version busts it), `url_for(route_id, **params)` and
`api(path)`, besides the shell's own values.

**Statics** are `console/static/drishti_<module>-*.js|css` (the `drishti_` prefix, theme tokens only); a domain Elements library is
`elements/<lib>/`, served at `/m/<id>/elements/<lib>/<version>/`. Drishti Elements and the vendored libraries are the console's: **a part
that carries a copy of one (by content), a `vendor/` folder, a library with an Elements name, code (`.py`, `.jar`, `.class` …) or an
unprefixed static file is refused whole**, and Admin → Modules and `GET /api/modules/hosted` say why.

**Where parts come from.** The server's module registry (`GET /public/modules/console`; an active version's part arrives as a zip from
`/public/modules/console/<id>/<version>`, kept under the console's data folder, `module-parts/<id>/<version>-<hash16>/`, the first 16 hex of the listing's `contentHash`; the bare version when the server gives none, and then each changed listing fetches again; older folders and those of modules no longer listed are removed; a part's `/m/<id>/static/…` and `/elements/…` addresses carry the same `<version>-<hash16>` and are immutable only with a hash), and the modules the product
ships (`modules/<id>/`, `module_manifests_dir`) while the server lists them loaded. The console asks every
`modules.parts_refresh_seconds` (5) and at once after an apply in Admin → Modules.

**When the module goes** (switched off or removed) every surface goes with it: its pages answer the not-available page (404), its statics 404, its menu entries, Home cards, words (*… is not available: needs module X*), Help section, AI tools and lens
links disappear; an open page of it is frozen under the notice within 15 seconds; saved work that uses it (Sutras, BI reports and
dashboards, baskets in Build; saved searches in Forms; alert rules) stays, marked *needs module X* and not openable, and comes back on reinstall. Nothing of it
is kept per person.

**A page reads its module's API** through the console: `api('genes/TP53')` in a template is `/m/<id>/api/genes/TP53`, which the console
reads from the server's `/api/v1/<id>/genes/TP53` as the person (GET only; 404 off). The page's own script draws the rows
with Drishti Elements (`Drishti.elements.grid`, `Drishti.elements.load('drishti-chart')`).

### 1.8 A module's own visual (the custom-visual SDK)

A module that needs a chart Drishti does not have ships it **as a Drishti Elements extension**, never as a drawing of its own: a **kind
of drishti-chart's registry** (`registerKind(name, {build, label, family, cartesian, sample})`), built from drishti-chart's primitives
(`buildScatter`, `buildSeriesChart`, `buildWaterfall`, the annotations, `toneColour`), in the module's **domain library**
`elements/drishti-<module>/drishti_<module>.js`. Because the chart card draws it, the kind gets the theme, tooltips, Explain on a mark, the
data table, export, zoom and the keyboard like every kind, and the conformance checks hold (no canvas, svg or table of its own, no colour:
tones `good`, `bad`, `warn`, `accent`, `muted` come from the theme).

```bash
python3 tools/drishti.py module visual . --id acme --name gauge --title "Acme gauge"     # in a module project made from the archetype
```

writes the library (once) with a kind `<module>.gauge` started on `buildSeriesChart`, and declares it in `console/plugin.yaml`:

```yaml
visuals:
  - kind: acme.gauge
    library: drishti-acme
    file: drishti_acme.js
    title: Acme gauge
    summary: "One measure against its limit: a needle on a dial ..."
```

**Where it shows.** The module's pages load the library (`/m/<id>/elements/<library>/<module tag: {{ module.tag }}>/<file>`) and draw the kind with
`new Chart(el, {kind: 'acme.gauge', ...})`. The **Elements gallery** asks the console for the hosted modules' visuals
(`GET /api/elements/visuals`), loads each library and gives each kind a page drawn from its `sample()`; a module that is off or removed
is not listed, so its visual is gone from the gallery (and its library answers 404). The library registers the kind once
(`kindOf` first) and exposes `Drishti.elements.visuals.<module>.ready`.

## 2. Building and running from source

### 2.1 Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 25 (any vendor) | The enforcer rule in `pom.xml` (`requireJavaVersion [25,26)`) stops any other Java with `Drishti needs Java 25 (any vendor). Maven is running on Java …` The bytecode is release 25 (`maven.compiler.release`) and the `enforce-bytecode` rule has `maxJdkVersion` 25; `.java-version` says `25`. Compact object headers are always on (about 10% less heap). On Java 25 `synchronized` no longer pins a virtual thread (JEP 491); main code still uses a `ReentrantLock` for anything that blocks or does I/O, as its one way (`NoBlockingUnderSynchronizedTest` enforces it; see [ARCHITECTURE.md section 14](../architecture/ARCHITECTURE.md#14-concurrency-and-performance)). |
| Python | 3.13 ([the minimum and why](OPERATIONS_GUIDE.md#21-prerequisites)) | The console and the tools. CI uses 3.13. |
| The offline wheel pack | the release's | you install the libraries from it with two pip commands (`requirements.txt`, then `config/compute/locks/python.lock`; [DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup)) into the Python you run Drishti with; `setup` only checks them (the system's, a dedicated one, or a virtual environment you made yourself). |
| Docker | optional | Only for the Testcontainers tests (PostgreSQL, Aerospike, Cassandra, ScyllaDB, ActiveMQ, RabbitMQ, MinIO) and `deploy/docker/compose.yaml`. |

Set `JAVA_HOME` in every terminal:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw -v
```

You should see `Java version: 25…` in the output. Maven itself comes with the repository (`./mvnw`, Maven 3.9.12).

**From a fresh clone to a running stack** (what [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine) and
[data/testdata/README.md](../../data/testdata/README.md) walk through; measured on a 24-core laptop):

```bash
# in the platform folder (source zip, or clone_all.py; QUICKSTART_DEVELOPERS.md sections 1 and 2): a clone of drishti alone cannot build
python3 build_all.py --release <release> --skip-tests              # the products, then Drishti's jar AND modules (Windows: py -3.13 build_all.py ...)
cd drishti
# first your two pip commands and `drishti.py setup` (DEPLOYMENT_AND_QA_GUIDE.md 1.6)
python3 tools/drishti.py lake demo           # about 15 min: the Delta tables, sixty days, under data/delta/demo
```

then the server and the console as the run configurations start them ([OPERATIONS_GUIDE.md, Steps 6 and 7](OPERATIONS_GUIDE.md#25-start-the-server)).

### 2.2 Maven commands

Run them from the repository root.

| You want to… | Command |
|---|---|
| Build everything, no tests | `./mvnw -q package -DskipTests` |
| Build the server jar and every module package, and install them into `lib/` and `modules/` (what `drishti.py build all` runs) | `./mvnw -q clean package -DskipTests -pl :drishti-app,:drishti-modules -am` |
| Build only the server jar and install it into `lib/` (`build jar`) | `./mvnw -q clean package -DskipTests -pl :drishti-app -am` |
| Build only the module packages, stamped for the jar already in `lib/` (`build modules`) | `./mvnw -q clean package -DskipTests -pl :drishti-modules -am -Pmodules-only` |
| Any of these without installing anything (`--no-copy`) | add `-Ddrishti.install.skip=true` |
| Build and run every test and rule | `./mvnw -q verify` |
| The same, without touching the network (what the drill runs) | `./mvnw -q -o verify` |
| Build one module and what it needs | `./mvnw -q -pl :drishti-engine -am package -DskipTests` |
| Run one module's tests | `./mvnw -q -o -pl :drishti-rachana -am test` |
| Run one test class | `./mvnw -q -o -pl :drishti-server -am test -Dtest=ViewPipelineTest -Dsurefire.failIfNoSpecifiedTests=false` |
| Run one test method | `./mvnw -q -o -pl :drishti-rachana -am test -Dtest='ElTest#pathsOperatorsAndFunctions' -Dsurefire.failIfNoSpecifiedTests=false` |
| Run only the repository rules | `./mvnw -q -o -pl :drishti-it -am verify -Dtest='LicenseHeaderTest,SourceFileSizeTest,ArchitectureRulesTest' -Dsurefire.failIfNoSpecifiedTests=false` |
| Format before committing | `./mvnw -o -q spotless:apply -pl <module>` |

What the flags mean:

- `-q` quiet: a successful build prints little or nothing.
- `-o` offline: use only what is already in `$DRISHTI_LOCAL_MAVEN_REPO`. It fails on a fresh machine; run once without `-o` first.
- `-pl <module>` build only that module; `-am` ("also make") builds the modules it depends on first. Without `-am`, Maven takes the
  upstream modules from `$DRISHTI_LOCAL_MAVEN_REPO`, which may be stale.
- `-DskipTests` compiles tests but does not run them.
- `-Dtest=…` selects tests; `-Dsurefire.failIfNoSpecifiedTests=false` stops the upstream modules that `-am` pulls in from failing
  because they hold no such test.

The server jar is `lib/drishti-server-<version>-exec.jar` (the `exec` classifier is set on the
`spring-boot-maven-plugin` of `packaging/drishti-app`, which writes it to `kernel/drishti-server/target` and installs it into `lib/` at
`package`, through a `.part` file and one rename, any other server jar there removed; `-Ddrishti.install.skip=true` leaves it in `target/`).
`packaging/dist` packs every module with the server classes' `module pack` (Java, no Python), runs the conformance checks of the
modules with a server part, and installs the packages and `first-party.yaml` into `modules/` the same way (an older version of a module removed;
`-Ddrishti.modules.ids=a,b` installs only those). A full `./mvnw package` installs as well. The plain `drishti-server-<version>.jar` beside it is the library jar, not the
application.

> **Note:** tests read the same `${ENV:default}` placeholders as the running server. Run Maven in a shell where `DRISHTI_PACKS`,
> `DRISHTI_SECURITY_ENABLED` and the other `DRISHTI_*` variables are **not** set (the run configurations set them only for the server
> they start). The server's tests set their own packs in `kernel/drishti-server/pom.xml` (`drishti.packs.extra-dirs` is `examples/packs` and
> `drishti.packs.enabled` is `finance`, so the tests written against the `finance` example pack, such as `ApiTest` with its
> `IRS-48213`, keep it as a fixture).

### 2.3 Tests that need Docker

Tests annotated `@Testcontainers(disabledWithoutDocker = true)` start real services in Docker and are **skipped** (not failed) when
Docker is not reachable:

| Test | Starts |
|---|---|
| `drishti-identity` `PostgresIdentityStoreTest` | PostgreSQL 18 |
| `drishti-plugin-jdbc` `PostgresTlsTest`, `PostgresReconnectTest` | PostgreSQL |
| `drishti-plugin-lake` `AerospikeSourcePluginContainerTest` | Aerospike Community Edition |
| `drishti-plugin-cassandra` (every test class but `CassandraLayoutTest`) | one Cassandra 5 node shared by the module's classes, ScyllaDB for `ScyllaSourcePluginTest`, a TLS node for `CassandraTlsTest` |
| `drishti-plugin-activemq` `ActiveMqSourcePluginTest`, `ActiveMqOutageTest` | ActiveMQ |
| `drishti-plugin-rabbitmq` `RabbitMqSourcePluginTest`, `RabbitMqOutageTest` | RabbitMQ |
| `drishti-plugin-lake` `DeltaOnS3Test` | an S3-compatible store |

`DeltaAfterMaintenanceTest` instead assumes `uv` is installed (it runs `drishti.py lake maintain`, Drishti Lake's upkeep) and is skipped otherwise. The Kafka
tests use an embedded broker from `spring-kafka-test` and need no Docker. The tests never use a fixed port: Testcontainers and the
in-test servers take free ones, so they run beside a Drishti, a PostgreSQL or a Kafka you already run.

A green build on a machine without Docker has therefore not run the PostgreSQL schema check. Run the identity tests on a machine with
Docker before you merge a schema change ([§5.6](#56-add-a-table-to-the-identity-database)).

### 2.4 The console from source

First the libraries into this Python (yours: Drishti makes no environment), the two pip commands and `drishti.py setup`
([DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup)), plus `-r drishti-console/requirements-test.txt` for pytest-xdist, Playwright and the test extras. Then:

```bash
python3 drishti-console/run_drishti_web.py
```

You should see `Uvicorn running on http://0.0.0.0:17480` (`server.host` is every interface by default; `DRISHTI_CONSOLE_HOST=127.0.0.1`
for this machine only). `drishti-console/requirements.txt` holds FastAPI, Uvicorn, Jinja2, httpx, PyYAML, Markdown, pytest,
`cryptography`, numpy, pandas, pyarrow and Drishti Lake's Python package (the last two for `lake build` and `lake demo`, so the console's Python is also the
tools' Python), boto3 for the Bedrock AI provider and, optionally, `brotli`. Run with no arguments (an IDE's *Run current file*),
`run_drishti_web.py` is the launcher **Drishti: run console**: `<settings folder>/dev.ini` with the demo profile and the development secrets
of `drishti.py start all --demo` (`tools/launch/devsecrets.py`, the one place they are spelled), each said in one line; a Python
lacking a library stops at once with the `setup` line.

For Calc (Python on a view, `Alt+C`), install its runtime once: `python tools/drishti.py calc install` (about 340 MB downloaded to
`<user cache folder>/drishti/`, 53 MB kept; see [USER_GUIDE.md](rupaka/CALC.md#12-installing-the-python-runtime)). Without it the console runs
as usual, `GET /healthz` says `"pythonRuntime": "not installed: run python tools/drishti.py calc install"` and the Calc panel says how to install it.

The console reads `drishti-console/config/application.yaml`, then `drishti-console/config/application.local.yaml` if present
(git-ignored), then environment variables, then `--key=value` arguments:

```bash
# three ways to move the console to port 17481
DRISHTI_CONSOLE_PORT=17481 python3 drishti-console/run_drishti_web.py
DRISHTI_CONSOLE__SERVER__PORT=17481 python3 drishti-console/run_drishti_web.py
python3 drishti-console/run_drishti_web.py --server.port=17481
```

`DRISHTI_CONSOLE__A__B` sets any key `a.b` (the prefix is `DRISHTI_CONSOLE__`, double underscores separate the levels). Named
variables such as `DRISHTI_CONSOLE_PORT` and `DRISHTI_SERVER` exist only where the YAML says `${NAME:default}`. Against a server
with sign-in on, the console needs the same `DRISHTI_TOKEN_SECRET` and `DRISHTI_AUTH_ENABLED=true` (the run configuration **Drishti
console** sets them); without them every call answers `401 DRS-5010` and the console's log says `business date unavailable: DRS-5010
missing bearer token`.

### 2.5 Running the server from source

Build the jar, then start it from the repository root (the server finds `./config/packs` and `./data` relative to the working
directory):

```bash
./mvnw -q package -DskipTests -pl :drishti-app -am     # the jar only; the server also needs the modules: `python3 tools/drishti.py build all` (Windows `py -3.13 tools\drishti.py build all`)
DRISHTI_DEMO_ENABLED=false DRISHTI_STUDIO_SAVE=true \
  java -jar lib/drishti-server-*-exec.jar
```

Server settings follow the same precedence as the console: `kernel/drishti-server/src/main/resources/application.yaml`, then
`./application.local.yaml` (git-ignored; imported by `spring.config.import`), then environment variables, then `--key=value`
arguments. For example `--drishti.live.frame=100ms` or `--server.port=18481`. The settings of each way of starting it (the demo, the
built-in samples, the QA pair on its own ports and data folder) are the committed profiles `config/profiles/*.ini`, which the run
configurations in `run-configs/` and `drishti-console/run-configs/` (generated from `tools/launch/launchers.yaml`) and `drishti.py --profile` name alike;
[IDE_GUIDE.md](IDE_GUIDE.md) lists them.

The development loop that works best:

| You changed | Do |
|---|---|
| A Sutra under `config/packs/*/sutras/` or a site Sutra directory | Nothing: `drishti.rachana.hot-reload` reloads it; an invalid edit keeps the last good version |
| A connector file in `config/connectors/` | Nothing: the folder is watched and only that connector restarts |
| A BI file under `config/rupaka/` | Nothing: the folder is watched (`drishti.items.watch`, `ItemFolder`); a changed file becomes the next version, one that does not parse keeps its last good version and is listed as a problem |
| Java code | Rebuild with `python3 tools/drishti.py build all` (`build modules` when only a module changed; `build jar` only when no module did), restart the server |
| `pack.yaml` or anything in a pack folder | Nothing, usually: the packs folder is watched (`drishti.packs.watch`, `PackReloader`) and the running packs are reconciled with it; a change that cannot be applied live keeps the last version running, is refused with the reason in the log and on Admin → Packs, and is tried again by itself |
| The demo lakes | `drishti.py lake demo` again: a running server is told (or notices a rebuilt Delta date by itself), so no restart |
| A console template | Reload the page |
| Console Python, or anything under `drishti-console/web/static/` | Restart the console (the asset fingerprint is computed at start-up; see [§8](#8-common-pitfalls)) |

### 2.5a The `sutra` command's application

`python tools/drishti.py sutra lint|test|shape|design|preview <path>` runs `java -jar <exec jar> sutra ...`, which starts `SutraCliApplication` (`kernel/drishti-server`, package `...server`), not the server's `DrishtiApplication`. It is a plain class with an `@Import` list (an allow-list: the engine configuration, which brings the Sutra registry, formats, About catalogue and the source router, and `PackRegistryConfiguration`), no component scan and no auto-configuration, so the web layer, security, the engine host, Flight, identity seeding, caches and clustering are never started. The packs, the modules' packs and their formats reach it as they reach the server: the environment post-processors of `drishti-packs` read `drishti.packs.enabled`, the module snapshot and the formats files before any configuration runs. A cold run over the neutral `workplan` pack takes about 5 s.

Add a configuration to the list only when a command needs one of its beans; `SutraCliApplicationGuardTest` refuses the web, security, engine-host, Flight and identity configurations. In a test JVM the build's `drishti.packs.enabled=finance` is added to the packs the command line names (finance and us-equities both define `IDX`): a launcher test that lints packs clears that setting first (`SutraCliTest.launcherLintsEveryExternalDataPack`).

### 2.6 The drill: `tools/drill.sh`

"Drill it" is how work reaches `main`. The script verifies everything, and only then publishes:

```bash
tools/drill.sh
```

Options: `--docs` (the light drill, below), `--full` (the full drill even when only docs changed), `--no-push` (verify only: no push,
no merge, and it may run on any branch), `--keep-going` (run every job to its end after one has failed, to see every failure at
once; by default the first failure stops the rest), `--gate` (the gate only, stage 1 below, then stop: no lanes and no push, on any
branch; a check of a few minutes before a drill), `--affected [--base REF] [--dry-run]` (only the Maven modules and test files the diff can reach, for a builder's
iterations: [TEST_HARNESS.md](../architecture/TEST_HARNESS.md) section 3.16; `tools/docs/shots_affected.py` does the same for screenshots), `--fix` (a fix drill: the gate,
then only the lanes that have not passed at an ancestor of HEAD or that the commits since their last pass can reach; below), `--lanes a,b` (the gate and
these parts only, to verify: a part by its name (`E-console`, `N-java-1`, ...; `N-java` selects both of its shards) or every part of a lane: `browser`, `other`, `tools-a`, `tools-b`, `java` (or `java-core` and `java-it`), `java-docker`, `containers`, `anywhere`, `dropin`; `--parts a,b` is the same; a gate that already passed at this exact commit with a clean tree is not run again, one line says so, and `--regate` runs it anyway), `--plan` (print the parts and their threads and GB by window, and run nothing; exit 1 over 22 threads or 40 GB), `--dry-run` (the admission loop alone, each part sleeping: [TEST_HARNESS.md](../architecture/TEST_HARNESS.md) section 3.36). `DRILL_MVN_ARGS="..."` adds Maven arguments to every Maven run (for example
`-Ddrishti.test.forks=1` to run the test classes serially). `DRILL_BROWSER_WORKERS` and `DRILL_OTHER_WORKERS` set the console
lanes' workers and `DRILL_TOOLS_WORKERS` each tools lane's (by the machine: browser max(2, CPUs/3), other max(2, CPUs/4), tools max(2, CPUs/6); 24 CPUs give 8, 6 and 4), `DRILL_BUDGET_<LANE>` a lane's wall budget in seconds, `DRILL_JAVA_CORE_ARGS` and `DRILL_JAVA_IT_ARGS` the Java 25 verify as two concurrent lanes, `DRILL_BROWSER_RERUNS` the browser-lane files re-run at a time (default 2), `DRILL_CONTAINERS` the containers lane (`full`: every
Testcontainers test too; `smoke`: never; default: when the diff since `origin/main` needs them), `DRILL_LANE_LIMIT` a console lane's
time limit in seconds (default three hours), `DRILL_GATE_THREADS` the gate build's Maven threads (default `1C`, one per CPU). The
script prints
`drill: mode = full` or `drill: mode = docs`, the machine's CPUs and memory with the workers it chose, each job's time, then a
summary. It is costly (it runs everything): run it once per release, and targeted tests in between.

**Which mode.** The commits since `origin/develop` decide: when every changed file is under `docs/` or `tools/docs/`, is a `*.md` file
or is a `help.yaml`, the drill runs in docs mode by itself; otherwise it runs in full mode. `tools/drill.sh --docs` on anything else is
refused, with the files that are not documentation listed.

**Before anything runs**, the drill refuses to start unless the current branch is `develop` (`drill: must be on develop`; not checked
with `--no-push`), the working tree is clean (`drill: commit your changes first`) and the Python it runs the tests with (`DRISHTI_PYTHON`, passed in from outside, else `python3`) holds `drishti-console/requirements-test.txt` at the lock's pins (the drill makes no environment).

**Stage 1, the gate** (a few minutes, all at once; the first failure stops the drill and prints the failed job's log):

- **Static checks** (`gate-static.log`): the copyright headers (`tools/license_headers.py`), CONFIGURATION.md current
  (`tools/settings_catalogue.py --check`), the data contracts and their pages (`tools/contracts.py check`, `docs --check`), the data
  samples' pages, docstrings and type hints of the public Python API (`tools/api_docs.py check-python`), and every pack generator's
  `--check`.
- **The docs and help console tests** (`gate-docs.log`): `test_docs_*.py`, `test_help*.py` and `test_tools_guide.py`.
- **The quick file checks** (`gate-checks.log`): every test marked `static` (it reads files and starts no server, console or
  browser), found by `tools/drillkit/drill_plan.py static`; the console lanes then run with `-m "not static"`, so each runs once.
- **One Java 25 build of the working tree** (`gate-java.log`; `DRILL_JAVA_HOME`): `./mvnw -q -o clean package spotless:check -P api-docs -T 1C`,
  with Error Prone, Javadoc with doclint, Spotless and the Java 25 bytecode rule, running only the rule tests (`drishti-it`,
  `TokenScopeGuardTest`, `ArrowAnswersTest`). Its jar is the one stage 2 starts.

Before it starts, with no server running from the checkout, the drill moves a server's state left in the data folder by an earlier
run (`identity/`, `net/`, `compute/`, `fstore/`, `cache/`) aside to `<data dir>/tmp/stale-<stamp>/` and lists it,
so every drill starts from the same data folder; nothing is deleted.

**Stage 2** runs the drill's **parts** side by side under one admission loop, each with its own log in `<data dir>/drill/`: the console
suite's browser and other parts, the Python tool tests, the Java lanes (Java 25, the JDK pinned by `DRILL_JAVA_HOME`), the containers' smoke test, the
release-from-another-folder and drop-in tests. What each part holds, how the parts are admitted, the shared lane servers and the one
shared lake, re-runs of a failed test, the journal and `--resume`, and fix drills (`--fix`) are in
[TEST_HARNESS.md](../architecture/TEST_HARNESS.md) (sections 3.36, 3.10a, 3.22, 3.32 and 3.15).

**After the tests** the drill checks that they left `config/` and the data folder (`DRISHTI_DATA_DIR`, else `data/`) as they found
them: a file added or changed there fails the drill with its name (a server running from the repository turns the data-folder check
into a warning). Every test writes to its own scratch folder (`@TempDir`, pytest's `tmp_path`, `--connectors-dir`,
`DRISHTI_CONNECTORS_DIR`), and the drill's temporary files go to `data/tmp/drill` (`DRISHTI_DRILL_TMP`), never the system `/tmp`.

**Then** it pushes `develop`, fast-forwards `main` to `develop`, pushes `main`, returns to `develop`, and prints
`drilled (full): <the last commit>`.

**Docs mode** runs the gate without its Java build, then the other documentation console tests and the Python tool tests, then the
same checks, push and merge. The drill's times and the lanes' benchmarks are in [BENCHMARK.md](../admin/BENCHMARK.md) (the drill's lanes);
a drill that fails at the gate stops within a few minutes.

The drill removes its own temporary files on exit. The console suite needs `pytest-xdist` 3.7 or newer (in `requirements-test.txt`).
The inotify watch limit of a loaded desktop (`fs.inotify.max_user_watches`) can make the Sutra hot-reload tests fail in any mode:
that is the machine, not the drill.

### Your settings file for the IDE launchers

Every IDE launcher passes one per-developer settings file, `<settings folder>/dev.ini`: [IDE_GUIDE.md › What you need](IDE_GUIDE.md#21-the-settings-file-settings-folderdevini). Create it once from the example:

```
mkdir -p <settings folder> && cp config/settings.examples/dev.ini <settings folder>/dev.ini    # then edit the /path/to/... placeholders
```

The file must exist (a missing file is a clear error at start). Keep one ini per environment (`dev.ini`, `test.ini`, `prod.ini` examples are in
`config/settings.examples/`); a `-D` or command-line argument always beats the file. The format and rules are in
[Configuration](../admin/CONFIGURATION.md); passwords and tokens go in a second file (`secrets.ini`, given last), never in `dev.ini`.

## 3. Project rules

Some rules are enforced by tests, so a plain `./mvnw verify` fails when they are broken. Others are conventions that reviews hold to.
Both kinds are listed here.

| Rule | Enforced by |
|---|---|
| Every source file carries the copyright header | `LicenseHeaderTest`, `tools/license_headers.py` (drill, CI) |
| No non-UI source file over 2,500 lines | `SourceFileSizeTest`; `drishti-console/tests/test_assets_policy.py` for console Python |
| One-way module dependencies, a Spring-free SPI, controllers only in `server`, no field injection, no `Serializable` | `ArchitectureRulesTest` |
| No `synchronized` around blocking I/O (virtual threads) | `NoBlockingUnderSynchronizedTest` |
| Front end vendored: no CDN, no external URL, no inline script, handler or style | `drishti-console/tests/test_assets_policy.py`, the console's Content Security Policy |
| Phone: no sideways scroll, targets of at least 44 px | `test_page_widths_browser.py` and the pages' own browser tests |
| Every sitemap page and top-bar link opens clean and within the page-load budget (10 s); every page a browser test opens is timed, p95 and median per page in BENCHMARK.md section 18.2; the key pages laid out at 1366 and 1920 px, dark and light; about 30 key pages look as their golden images (`--update-snapshots` refreshes them; TEST_HARNESS.md, "The visual snapshots") | `test_page_walk_browser.py` (TEST_HARNESS.md, "The page walk": how to run it alone or against a running console) and `test_snapshots_*_browser.py` (the snapshots) |
| The core names no domain (a module's words go through `DomainVocabulary` and the console's plugin hooks); the kernel boots with no module | `tools/domain_strings.py`, `KernelWithoutModulesTest`, `ApiSurfaceTest` ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md)) |
| No copy and paste: duplicated lines per language never rise above `tools/cpd/baseline.txt`, which is only lowered | `tools/duplicates.py` (PMD's copy-paste detector at 100 tokens, in the gate) |
| No hidden file or folder of our own; everything written at run time under the data folder | `tools/test_no_hidden_names.py` |
| Generated files match their generators | `--check` in the drill |
| Sutras shown in docs and pack guides are valid | `DocumentedSutrasTest` |
| Every pack Sutra loads without problems | `PackSutrasTest` |
| Warm views stay fast | `ViewPipelineTest.warmViewsStayWellUnderFiftyMillisecondsAtP99` |
| Every relative link and anchor in the documents resolves; an obsolete design is deleted, not archived: git keeps its history, so move any live content into the current document first, and a document that still mentions it names the release tag where it last lived, as text | `drishti-console/tests/test_docs_rot.py` |
| Object-oriented, concurrent, configuration-driven code; virtual threads; no SQL in code; schema files per database; git author only | Review (this section) |

### 3.1 The copyright header

Every file whose suffix is `.java`, `.py`, `.js`, `.css`, `.html`, `.yaml`, `.yml`, `.xml`, `.md`, `.properties` or `.sh` must contain
`Copyright (c) 2026 Ashutosh Sinha` within its first 2000 characters. Build output, `.git`, a virtual environment of your own, `vendor`, `recorded`,
`__pycache__`, `.mvn`, `.idea` and `docs/requirements` are skipped, as are `mvnw`, `mvnw.cmd` and `LICENSE`. JSON files cannot hold
comments and are exempt. SQL files carry the header in `--` comments by convention.

Check, then insert what is missing:

```bash
python3 tools/license_headers.py          # lists "missing <file>" and exits 1 if any file lacks it
python3 tools/license_headers.py --fix    # inserts the header and prints "fixed <file>"
```

The header text is `config/license-header.txt`, written in the comment style of each suffix: `/* … */` for Java, JavaScript and CSS;
`#` for Python, YAML, properties and shell (after a `#!` line if there is one); `<!-- … -->` for XML and Markdown (after an `<?xml`
line); `{# … #}` for Jinja templates (`.html`). A Markdown document therefore starts like this one.

### 3.2 File size

`SourceFileSizeTest` fails when any `.java`, `.py`, `.yaml`, `.yml` or `.xml` file outside `drishti-console/web/` has more than the one code line cap
(`CODE_LINE_CAP` in `tools/code_cap.py`: 2,500 lines). UI templates, styles and scripts under `drishti-console/web/` are exempt. When a class approaches the
limit, split it by responsibility (a pack generator, for example, is a dozen focused modules under `tools/packgen/<pack>/`).

### 3.3 Error Prone and Spotless

- **Error Prone** checks every compile. A finding at error level stops the build with the check's name, for example
  `[ReturnValueIgnored] Return value of 'apply' must be used`. Fix the code. If the finding is intended, add
  `@SuppressWarnings("ReturnValueIgnored")` on the smallest element, with a comment saying why. Warnings (missing `@Override`, Javadoc
  summaries) do not fail the build but are worth fixing when you touch the file.
- **Spotless** runs at `verify`. On a failure it prints the diff; `./mvnw -o -q spotless:apply -pl <module>` fixes unused imports,
  trailing whitespace, missing final newlines and tabs. Run it before every commit of Java code.

### 3.4 Architecture rules

`testing/drishti-it/src/test/java/com/ash/drishtiplatform/framework/it/ArchitectureRulesTest.java` checks the compiled main code (tests are excluded) with
ArchUnit:

| Rule | Meaning |
|---|---|
| `apiIsSpringFree` | Nothing in `com.ash.drishtiplatform.api..` may use `org.springframework..`. A plugin must not need Spring. |
| `apiDependsOnNothingInternal` | `api` may not use `common`, `rachana`, `engine` or `server`. |
| `lowerLayersDoNotSeeEngine` | `common`, `diskcache`, `messaging`, `rachana`, `inference`, `graph` and `identity` may not use `engine` or `server`. |
| `engineDoesNotSeeServer` | `engine` may not use `server`. |
| `controllersOnlyInServer` | `@RestController` classes live only in `com.ash.drishtiplatform.framework.server..` (the server and its capability modules). |
| `noFieldInjection` | No field is annotated `@Autowired`. Use constructor injection. |
| `noSerializable` | No class implements `java.io.Serializable`, except enums, throwables and JPA `@Embeddable` keys (JPA requires composite keys to be serialisable). |

Tests may use `@Autowired` fields (`@Autowired MockMvc mvc;`), because test classes are not analysed.

### 3.5 Object-oriented, concurrent and configuration-driven

- **Beans per module.** Each module contributes its beans from its own `@Configuration` class (`EngineConfiguration`,
  `RachanaConfiguration`, `IdentityConfiguration`, `SecurityConfiguration`, `BiConfiguration`, `MqConfiguration`, …).
  `DrishtiApplication` imports them. Domain classes take their collaborators in the constructor and are plain Java, so they unit-test
  without Spring (ADR-001).
- **Configuration, not constants.** Every limit, timeout, path and switch is a property under `drishti.*`, bound to an immutable
  `@ConfigurationProperties` record whose compact constructor supplies the defaults (`LiveProperties`, `SearchProperties`,
  `GovernanceProperties`, `QueryProperties`). Industry vocabulary belongs in packs, never in core code (ADR-010): no attribute name such
  as `ECONOMY_ID` appears in Java. The product name and legal notices are configuration too (`drishti.branding.*` on the server, `ui.*` in
  the console): a message names the product with `Branding.sqlName()`, `Branding.netName()` or `Branding.name(fallback)`, a template
  with `{{ PRODUCT }}`, a script with `document.body.dataset.product`; `BrandingLiteralTest` and `tests/test_branding_guard.py` fail on
  a literal.
- **Virtual threads.** `spring.threads.virtual.enabled: true` runs every request on a virtual thread. Blocking I/O (a source read, a
  link fan-out) is fine and cheap. `EngineConfiguration` provides `drishtiVirtualExecutor` (a thread per task) for fetches and SSE
  writers, `drishtiBindPool` (a `ForkJoinPool`, `drishti.engine.bind-parallelism`, 0 = one per core) for CPU-bound panel binding, and
  `drishtiFrameScheduler` (two platform threads) for live frames.
- **Do not hold a monitor across I/O.** Guard I/O with a `ReentrantLock`, not `synchronized`, so a blocked virtual thread releases its
  carrier. The code says so where it matters, for example in `TopicHub` (`a ReentrantLock: the upstream subscribe may do I/O, and
  synchronized would pin`), `FileAuditLog` and the BI store's single-flight builds (`analytics.host.query.Layers`).
- **Request context is a scoped value.** What one piece of work carries for the code it calls (the BI work class and budget,
  `QueryContext`; a read's deadline, `ReadDeadline`; the write-back's caller, `DrishtiChangeSink.as`; an engine ask's control, key,
  class and session in the engine host) is a `ScopedValue` bound for the call (`ScopedValue.where(...).call(...)`), never a
  `ThreadLocal` set and removed by hand: nothing outlives the call on a pooled thread and a nested binding restores the outer one. It is
  not inherited: work handed to another thread binds its own on that thread (the engine host re-binds an ask on its ask thread).
- **Thread safety is the default expectation.** `SourcePlugin` implementations are called concurrently from many virtual threads.
  Shared state is either immutable and swapped whole (`HitIndex` keeps an immutable list in an `AtomicReference`; `PackStateStore` keeps
  an immutable snapshot map that readers use lock-free), or guarded by a lock for writers only. Each class says in its Javadoc whether
  it is thread-safe. Concurrency has its own tests (`HitIndexConcurrencyTest`, `UserServiceConcurrencyTest`, `TopicHubTest`,
  `LiveStreamSlotsTest`).
- **One exception type with a stable code.** Code that crosses a module boundary throws `DrishtiException(ErrorCode, message)`.
  `ApiExceptionHandler` turns it into RFC 7807 `problem+json` with `code: "DRS-nnnn"`. Codes are grouped by first digit (1 sources and
  data, 2 Sutra, 3 inference, 4 engine and graph, 5 API, 6 identity, 7 collaboration, 8 embedding, 9 BI) and are never reused; every code is in
  [the error code table](API_REFERENCE.md#error-code-table) and a test keeps that table in step with `ErrorCode`.
- **Imperfect data never fails a view.** A panel whose data does not fit is returned empty ("No data available"), never an exception
  (`Binder.bind`, `Emptiness`, `ImperfectDataTest`).
- **The Rachana-EL is closed.** Functions must be pure, total (never throw on odd input) and cheap; adding one is an amendment to
  ADR-003.

### 3.6 Data access: no SQL in code

The identity database (`drishti-identity`) is reached only through Spring Data JPA:

- Repositories are interfaces nested in `db.IdentityRepositories` and use **derived queries only**
  (`findBySubjectOrActorOrderByIdDesc`), never `@Query` strings or JDBC.
- The schema is two files, `kernel/drishti-identity/src/main/resources/db/schema-sqlite.sql` and `db/schema-postgres.sql`. `IdentityDatabase`
  applies the one for the configured URL at every start. Every statement is idempotent (`CREATE TABLE IF NOT EXISTS`), so the file *is*
  the schema: there are **no migrations**.
- Hibernate never changes the schema. On PostgreSQL it **validates** the entities against it (`hibernate.hbm2ddl.auto: validate`), so a
  mismatch stops start-up. SQLite types columns by value, so the check cannot apply there; the identity contract tests round-trip every
  column on both databases instead.

The BI engine's SQL is not hand-written either: `analytics.host.query.SqlEmitter` and `SqlCompiler` emit parameterised DuckDB SQL from the plan
(values are always parameters; names are checked against the model and quoted by `Dialect.quote`), and `QueryEngineTest` proves that
names and values from a request never change the SQL's shape.

### 3.7 The front end is vendored

The console uses Bootstrap, Bootstrap Icons, ECharts (and ECharts GL), CodeMirror (with its Python mode), Vega and Vega-Lite (the
`vega-lite` visual and a Python visual's output), copied under
`drishti-console/web/static/vendor/` (Drishti Elements, the pinned release tree, is at `vendor/drishti-elements/<version>/` in the repository root, served at `/static/vendor/drishti-elements/<version>/`; one home for the re-vendor); `vendor/VENDOR.md` lists each library with its version, licence, size and whether the repository
holds it. No FINOS Perspective or DuckDB-Wasm: **the servers compute every number and the
browser draws**, so no BI page loads WebAssembly (a report's `perspective-*` visuals are drawn as Drishti's own grid of the server's
answer). Pyodide, for Calc only, is installed by script, not committed (below). There is no npm, no build step and no CDN (ADR-006).
The Content Security Policy in `drishti-console/core/app.py` is:

```text
default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; font-src 'self';
connect-src 'self'; frame-src 'self'; worker-src 'self'; frame-ancestors 'self'
```

Two files have their own, narrower policy. Calc's worker, `/static/js/drishti_calc-worker.js`, is served with
`default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src <host>/static/ <host>/pyodide/`, so it alone may compile
WebAssembly (Pyodide) and it can fetch nothing but static files and the runtime (never an `/api` route, which would carry the user's
session).
For Pyodide, `python tools/drishti.py calc install` downloads a pinned release, checks its SHA-256 and unpacks what Calc needs into
`drishti-console/web/static/vendor/pyodide/` (git-ignored); the console serves it at `/pyodide/<version>/`
([USER_GUIDE.md](rupaka/CALC.md#12-installing-the-python-runtime)).

So templates may not contain inline `<script>` blocks, `on…=` handlers or `style=` attributes, and nothing may load from another origin.
`drishti-console/tests/test_assets_policy.py` checks all of this. Behaviour goes in a file under `web/static/js/`, wired by `data-*`
attributes; widths and colours come from classes and `data-*` values that a script applies (bars and gauges use `data-w`, see
`drishti_view.js`).

### 3.8a The console boundary

The console is the framework's shell, kept behind a boundary that a guard measures (`tools/test_console_boundary.py`, static, no server).
`tools/console_boundary.baseline` holds today's reach as `<rule> <key> <count>` lines; the lines only shrink. A new reach fails with
`NEW` or `MORE`; a count that fell while its line stayed fails with `STALE` (lower or delete the line: `python tools/console_boundary.py --write`
rewrites the file from the tree, and the test fails if that raises a number). The rules:

| Rule | Counts |
|---|---|
| R1 no path out | console source and settings that build a path above the console's folder |
| R2 no code in | `sys.path` edits, load-by-path and processes started from console source |
| R3 no reach in (code) | files outside the console that import `core.*` / `routes.*` or load console code by path |
| R4 no reach in (files) | poms, Java sources and tools that name a path inside `drishti-console/` |
| R5 published surface | the server paths the console calls that `API_REFERENCE.md` does not list (a documented path is no reach; a call's entity path `{kind}/{id}` counts as two segments, a `pause`/`resume` choice as both paths, and a reference row of several methods or paths lists each); 0 since i12, routes that serve only the console are in its section 42 (stability `console`) |
| R6 one client | console files that use `httpx` |
| R7 parts by declaration | `core/plugins.py` is present |
| R8 run-time proof | the console files the detached-console test lets read outside its folder (its `KNOWN_READERS`) |

Exceptions that stay for good (launchers and their tests, the guards that scan every folder, the documentation build) are the `PERMANENT`
list in `tools/console_boundary.py`, each with a reason. Nothing in the guard changes how the console runs.

### 3.8b Drishti Elements has one home

The pinned Drishti Elements release tree lives in `vendor/drishti-elements/<version>/` at the repository root, outside `drishti-console/`.
`drishti-console/core/elements_pin.py` reads it (the folder's name is the version) and `elements_pin.mount` serves it at
`/static/vendor/drishti-elements/<version>/`, so no page changed. The root pom's `drishti.elements.version`, the SDK build's typings
(`tools/launch/sdkbuild.py`), the module range generators (`tools/packgen/elements_range.py`) and the Node tests read the same folder. To
re-vendor, follow `drishti-console/web/static/vendor/VENDOR.md` (one folder is replaced; the pin guards `test_elements_vendored.py`,
`test_elements_version.py` and `tools/test_console_boundary.py` hold it).

### 3.8 Git

- Work happens on `develop`; `main` only moves by fast-forward through the drill.
- Commits are authored as the repository owner (`ajsinha`). Do not add co-author or tool-attribution trailers.
- Commit messages say what changed for a user or an operator, in plain sentences (see `git log`).

### 3.9 Temp files, heap and operator folders

New code asks the kernel: a temporary file or folder comes from `TempFiles`, never from `java.io.tmpdir` or `Files.createTempFile`; a
memory budget is a share of `KernelMemory`, never read from `Runtime.maxMemory()` by the module or engine itself; and nothing writes under a
folder an operator owns (`config/`, the connector and pack folders, `lib/`). The reasons and the design are in
[MICROKERNEL.md](../architecture/MICROKERNEL.md) (the guards) and [MEMORY_AND_STATE.md](../architecture/MEMORY_AND_STATE.md).

## 4. How a request travels through the code

This section follows `ECON ECON-ABW <GO>` from the keyboard to the screen, then the live updates that follow, then a BI question
and its live push.

### 4.1 From the command line to a view

| Step | Where | What happens |
|---|---|---|
| 1 | `drishti-console/web/templates/terminal/_topbar.html`, `web/static/js/drishti_command.js` | The command line is a plain form (`action="/go"`). `drishti_command.js` adds the dropdown: it calls the console's one search, `GET /api/search?in=command` (`core/search.py`), which calls the server's `GET /api/v1/command/suggest` (`CommandController.suggest` → `SuggestionService`), filtered by `Entitlements.filter`. With a union of trade connectors, the hits of all three are merged. |
| 2 | `drishti-console/routes/terminal_routes.py` `go()` | Text that looks like a search (`<MN> where …`, `order by`, `limit`) is redirected to `/s`. Otherwise `BackendClient.command()` posts `{"text": "ECON ECON-ABW"}` to `POST /api/v1/command`. |
| 3 | `drishti-console/core/backend.py` `BackendClient._send` | Every call carries the caller (`X-Drishti-User`, and `Authorization: Bearer …` when sign-in is on) and the business date (`X-Drishti-As-Of`, from `core/asof.py`, which `AuthGate` in `core/app.py` sets from the `drishti_asof` cookie). An unreachable server becomes `BackendError(503, "DRS-5003", …)`. |
| 4 | `server.security.PathGuard`, `server.security.TokenFilter` | `PathGuard` first refuses a request line under `/api` or `/actuator` that does not spell its path plainly (`;`, a needless `%`-escape, a dot or empty segment: `400 DRS-5001`); filters decide on `RequestPaths.routed`, the decoded path that is served, never the raw URI. For every `/api/v1/**` request: with security off, the caller is `Principal.anonymous(X-Drishti-User)` with every role; with it on, the bearer token is verified (`TokenVerifier`: a session token signed with `DRISHTI_TOKEN_SECRET`, or a personal API token `drk_…`) or the answer is `401 DRS-5010`. The principal is a request attribute (`Principal.ATTRIBUTE`). |
| 5 | `server.http.AsOfResolver` | Gives any controller parameter of type `AsOf` the request's business date: `X-Drishti-As-Of`, else `?asOf=`, else the current business date (`BusinessDates.parse`). |
| 6 | `server.api.CommandController.command` | `CommandParser.parse` turns the text into an `EntityRef` (`economy/ECON-ABW`). `Entitlements.requireOpen` checks the caller's roles and active packs (`403 DRS-5002`). If the entity exists (`SourceRouter.fetchAll`), the answer is its ref (`{"ref":{"kind":"trade","id":"MX-20000001"},"mnemonic":"TRD",…}`); otherwise the text becomes a pick list (`SearchQuery.pick` + `StructuredSearch.run`), and exactly one match opens directly. An unreadable command is `400 DRS-4001`; a search that names a field the kind does not have is `400 DRS-4004` with suggestions (`no trade has a field 'NOTIONAL'; did you mean LEGS.CASH_FLOWS.NOTIONAL, LEGS.NOTIONAL?`). |
| 7 | `terminal_routes.go()` | Redirects (303) to `/v/economy/ECON-ABW`, or to `/s?q=…` for a pick list. |
| 8 | `terminal_routes.view()` | `BackendClient.view()` calls `GET /api/v1/views/economy/ECON-ABW`. |
| 9 | `server.api.ViewController.view` | `requireOpen` again, then `ViewPipeline.view(ref, asOf)` (timed as the `drishti.view` metric), then `Entitlements.restrict` (disables links the caller may not follow), then `RecentEntities.touch` (feeds "recent" in the dropdown). |
| 10 | `engine.ViewPipeline` | The pipeline (below) returns a `ViewModel`. |
| 11 | `terminal_routes.view()` | Splits the panels into `main` and `right` by `area`, renders `terminal/view.html`. Each panel is drawn by the `panel(p)` macro in `web/templates/_macros/panels.html`; `web/static/js/drishti_view.js` adds charts (vendored ECharts), tabs, F-keys and the raw-JSON drawer. |

### 4.2 Inside `ViewPipeline`

`ViewPipeline` (`drishti-engine`) documents itself as "command → fetch → classify → fingerprint → layout → link → bind". In code:

1. **Fetch.** `SourceRouter.fetch(ref, asOf)` picks the plugins that serve the kind (the kind's route, the union it belongs to, named
   connectors, `default-route`), tries dated sources first for a picked date, and gives up after `drishti.sources.fetch-timeout` (10s).
   No source holding it is `404 DRS-1001`.
2. **Match a Sutra.** `SutraMatcher.match(kind, data)` asks `SutraRegistry` for the highest-priority Sutra of the kind whose
   `match.where` expression holds for this document (for an economy: `ECONOMY_ID`; `ECON-ABW` matches the `economy` Sutra). None means inference alone.
3. **Fingerprint the shape.** `ShapeFingerprinter` hashes the document's structure (not its values). It is cached per (entity,
   generation, business date).
4. **Lay out.** `LayoutMerger.merge(sutra, data, kind)` merges the Sutra with inferred panels into an `EffectiveLayout`. Layouts are
   cached in Caffeine per (Sutra *object identity*, kind, fingerprint), so the cost of inference is paid once per shape, and a reloaded
   Sutra can never be served an older layout. A registry change clears the cache.
5. **Link.** `ReferenceCatalog.discover` finds fields that reference other entities (from the packs' `graph.fields` and
   `graph.id-patterns`: an id pattern such as `ECON-` → `economy`, …), and line charts may name a `source` entity. All are
   fetched in parallel by `SourceRouter.fetchAll` within `drishti.graph.link-budget` (40ms); late ones show as pending.
6. **Bind.** One call of Rachana Core's `ViewBuilder.build(Request)`: the controls, the panels (each by `Binder.bind`, in parallel on
   `drishtiBindPool` through `BindRunner.on`), the strip, title, F-keys, grid and phone, as every Rachana host builds them. The host hands it
   its own `ScreenWire` (augmenters, table rows), the entities fetched in step 5 as stored (`Request.withLinked`; Core masks them for the
   reader) and the business date in the request's `AsOf`. Expressions are compiled once by `ElCompiler` (Rachana-EL) and values formatted
   by `Formats` and toned by `Tones`.
7. **Return** Core's `ViewModel` with what only the host knows stamped on it: `ref`, `mnemonic`, `provenance`, `timings`, a linked source's own provenance on its panel, and Drishti's error codes at the edge (`DrishtiBinder.edge`). `provenance` carries the layout label, the
   fingerprint, source, generation, `live` and business date; `timings` has `fetch`, `layout`, `links`, `bind` and `total` in
   milliseconds. On the demo lakes, `GET /api/v1/views/economy/ECON-ABW` with `X-Drishti-As-Of: 2026-10-15` answered
   `"layout": "Sutra irs-fixfloat v1 + inference"` and `timings` `{"fetch": 2.95, "layout": 0.57, "links": 5.57, "bind": 3.01,
   "total": 12.09}`.

### 4.3 Live updates of a view

| Step | Where | What happens |
|---|---|---|
| 1 | `terminal/view.html` | `drishti_live.js` is loaded only when `vm.provenance.live` is true. A picked business date is a static snapshot: no stream. A Delta lake is not live (its documents change by day); live entities come from a stream (Kafka, ActiveMQ, RabbitMQ, Redis) or the demo source. |
| 2 | `web/static/js/drishti_live.js`, `web/static/js/drishti_channel.js`, `web/static/js/drishti_live-hub.js` | `drishti_live.js` subscribes `view:economy/ECON-ABW` on `window.Drishti.Channel`. `drishti_channel.js` hands every tab's subscriptions to one hub per browser (`drishti_live-hub.js`, in a SharedWorker, or in a tab elected with a Web Lock that relays over a BroadcastChannel), which keeps **one** `EventSource` for the whole browser, to the console's `GET /api/channel?s=…`, and adds or removes subscriptions with `POST /api/channel/{cid}` instead of reconnecting. Workspace panes (iframes) share their parent's subscriptions. Tests: `tests/test_live_hub.py` (the protocol, in Node), `tests/test_live_tabs_browser.py` (Chromium). |
| 3 | `drishti-console/routes/api_routes.py` `channel()` | For each subscription it opens an upstream stream (`BackendClient.stream` → `GET /api/v1/views/{kind}/{id}/stream`; `alerts`, `monitor:<name>` and `mq:<id>` go to their own server streams), in **detached** tasks, and multiplexes everything into one SSE response as `{"ch": "<subscription>", "d": …}`. Frames are rewritten by `_view_event`: each patched panel is rendered to HTML with the same `panels.html` macro as first paint (charts stay data). A watchdog ends a channel nobody has read for five seconds; a comment every ~15s keeps proxies from closing it. |
| 4 | `server.api.StreamController.stream` | Takes a slot from `LiveStreamSlots` (cap `drishti.live.max-streams`), builds the initial view, and creates a `ViewStream`. A writer on a virtual thread sends a `view` event, then a `frame` event per frame, or a heartbeat comment (`drishti.live.heartbeat`, 15s). Each client has its own latest-wins `FrameMailbox`, so a slow client never slows others. |
| 5 | `engine.live.TopicHub` | One topic per live entity, shared by every view of it, holding a single source subscription (`SourceRouter.subscribe` → the plugin's `subscribe`). Ticks land in a latest-wins slot and are delivered at most once per frame (`drishti.live.frame`, 50ms). The subscription closes with the last listener. |
| 6 | `engine.live.ViewStream`, `PatchDiffer` | On a tick, the view is rebuilt (`ViewPipeline.build`) and `PatchDiffer.diff(before, after)` produces `Patch`es; they travel as a `Frame`. A deletion (`EntityDocument.deleted()`) is sent as one `deleted` patch instead, and nothing is rebuilt until the entity comes back (`restored`). |
| 7 | `drishti_live.js` | Applies the patches in place: strip cells get new text and tone, panels are swapped for the server-rendered HTML, charts move to new data, and changed values flash. A `deleted` patch greys the view under a "deleted at" banner. |

[DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#1-live-updates) has the details: frames, coalescing, reconnects and the latency metrics.

### 4.4 A BI question: model query, DEL and SQL

The BI engine lives in the capability modules `drishti-cap-model`, `drishti-cap-analytics-host` and `drishti-cap-analytics-items` (packages `server.model`, `server.analytics.host` and `server.analytics.items`), on the platform item store `drishti-cap-items` (package `server.items`, which names no model or analytics class: the kinds, rules, notifier and powers come through its ports `ItemKinds`, `ItemRules`, `ItemNotifier`, `ItemPowers`), and follows the model architecture of
[ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer): **datasets** (one governed table each, every pack kind publishing
one automatically, `bi.layer.PackDatasets`), **data models** (datasets in a star, relationships, measures written in **DEL**, the
Drishti Expression Language, [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions)), and **consumers** (reports, boards, notebooks, alerts, subscriptions,
exports, embeds, AI) each bound to one model. Every consumer asks a model the same way: a **model query** (MQ), a versioned JSON or YAML
question ([the API reference](API_REFERENCE.md#5-models-and-the-model-query-language-apiv1bi)). Drishti SQL ([the API reference](API_REFERENCE.md#8-drishti-sql-apiv1bisql)) is a second front end onto the same
plan. Nothing is computed in the browser.

| Step | Where | What happens |
|---|---|---|
| 1 | `web/static/js/drishti_rupaka-consume.js` (a report, a board, Analyse) | A visual becomes one model query; the browser posts it to the console's `/bi/api/mq` (or `/bi/api/models/{id}/query`), which passes it to the server as the signed-in user. |
| 2 | `analytics.items.mqhost.MqController` (`POST /api/v1/bi/mq`), `analytics.items.sql.SqlController` (`POST /api/v1/bi/sql`) | Read on the model is checked (`ItemAccess`), then `bi.mq.MqParser` (or `analytics.host.sql.DsqlParser` for SQL) reads the question. |
| 3 | `analytics.host.mq.MqService`, `bi.mq.MqValidator`, `bi.mq.MqCompiler` | Validates the question against the model (names, types, additivity, the currency guard, `DRS-91xx` problems with the field to fix), and compiles it to the engine's `QueryRequest`s: relative windows from the as-of date and the calendar, `top` as its own grouped request, totals per level for measures that do not add up. |
| 4 | `analytics.host.plan.Planner`, `SecurityRewriter`, `Guards`, `Optimiser`, `TierPlanner` | The logical plan: each measure aggregated at its own grain, facts met on shared fields, the reader's row rules and masks applied **before** any aggregation or join, guards (a join that would repeat rows is refused), then each node placed on a tier: the source (a SQL store that can aggregate), the console backend (Python nodes) or the Java tier. |
| 5 | `analytics.host.plan.ResultCache`, `analytics.host.query.QueryService` | The answer cache, keyed by plan hash, security signature and the model data's **generation** (any load, refresh or live batch moves it, so a stale answer is never served). Then admission (server and per-user concurrency) and the smallest layer that can answer. |
| 6 | `analytics.host.query.Layers` | The BI store (`<data>/bi-store`): typed Parquet **columns** per table and business date, read once from the connectors (`ServerSourceGateway` → the union of a kind's connectors, a lake, a database) and **rollups** built from them; single-flight per partition. A data-load signal (`POST /api/v1/packs/{pack}/loads`, sent by `lake build --signal` and `lake demo`) clears the date's partitions; each partition also records the source data version it was read from (a Delta date's files), so a rebuilt lake is read again even without a signal. |
| 7 | `analytics.host.query.DuckDbEngine`, `SqlEmitter` | One in-process DuckDB runs the parameterised SQL over the layer's Parquet files, each query with a watchdog at the time limit; row and byte limits apply. |
| 8 | `MqService` | Writes the one answer shape: typed columns with stable ids, additivity and masks, the rows, the totals, and the meta (as-of, dates, layer, tables, masks, warnings, cache, time, the data generation). The console draws it with ECharts or Vega-Lite. |

`EXPLAIN` (an MQ with `explain: true`, or `EXPLAIN SELECT …` in SQL) answers the plan with the tier and time of each node.

### 4.5 Live BI: pushed, not polled

| Step | Where | What happens |
|---|---|---|
| 1 | `drishti_rupaka-consume.js` `follow()` | A live visual posts its model query to `/bi/api/mq/subscribe` (`POST /api/v1/bi/mq/subscribe`, `{query, throttle, deliver}`) and gets its first answer and a subscription id, then subscribes `mq:<id>` on the browser's one channel (section 4.3). A closed tab ends its standing queries (`DELETE …/mq/subscribe/{id}`, sent with `keepalive`); an unread one is dropped after `drishti.model.mq.idle-close` (60 s). |
| 2 | `analytics.host.query.LiveTables` | For a dataset whose time mode is `live`, one in-memory table per live table, started on first use: it reads the kind once and subscribes to its entities through the connectors that push (a stream, the demo source); nothing in it is per reader. |
| 3 | `analytics.host.query.GenerationBus` | Every change of the data a model reads is published once, in order: a live batch with its change set, a data load or refresh for a business date (`backdated` when the date is past), a history sample. |
| 4 | `analytics.host.mq.StandingQueries`, `StandingQueryRegistry`, `Maintainer` | Only the subscriptions on the model whose data moved are evaluated, grouped by (plan hash, security signature): one evaluation per group however many viewers share it, each delivered to its own throttled, latest-wins mailbox. A group is kept current by difference (sums and counts), by re-asking the touched groups, or on a tick when past the model's maintenance budget. |
| 5 | `analytics.items.mqhost.MqController` `GET /api/v1/bi/mq/stream` (+ `POST /api/v1/bi/mq/stream/{stream}`, `analytics.host.mq.StandingStreams`) → the console's `core/mq_feed.py` → its channel | One stream per person per holding node carries all their standing queries, changed while open; the console routes each event to its `mq:<id>` key and keeps only the newest pending answer per visual. Server-sent `answer` events (at most one per throttle; the latest state wins), `status` events, and `gone` for a subscription it no longer carries. A visual's chip says **Live** while changes flow, **Listening** while it follows data that has not changed (a daily lake), and why a subscription was refused. |

## 5. Recipes

Each recipe lists every file you touch. New files need the copyright header (`python3 tools/license_headers.py --fix` inserts it); the
snippets below leave it out to save space.

### 5.1 Add a REST endpoint

**Goal:** `GET /api/v1/mnemonics` lists the mnemonics the caller may use; `GET /api/v1/mnemonics/{code}` gives one, or `404 DRS-4005`.
(There is no such endpoint today: on the demo stack `GET /api/v1/mnemonics` answers `404`.)

**1. Add the error code** to `drishti-api/java/drishti-api/src/main/java/com/ash/drishtiplatform/api/error/ErrorCode.java`, in its group (4 = engine and graph),
with the next free number. Never reuse a code.

```java
    BAD_SEARCH("DRS-4004", 400),
    MNEMONIC_NOT_FOUND("DRS-4005", 404),
```

**2. Write the controller** in `capabilities/drishti-cap-api/src/main/java/com/ash/drishtiplatform/framework/server/api/MnemonicController.java`. Controllers live in
`server.api` (an ArchUnit rule), take their collaborators in the constructor, read the caller from the request attribute, and check
entitlements before doing anything:

```java
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.command.CommandsProperties;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The mnemonics the caller may type: code, kind and label, within the kinds the caller may open. */
@RestController
@RequestMapping("/api/v1/mnemonics")
public class MnemonicController {

    /** One mnemonic. */
    public record MnemonicInfo(String code, String kind, String label) {}

    private final Mnemonics mnemonics;
    private final Entitlements entitlements;

    public MnemonicController(Mnemonics mnemonics, Entitlements entitlements) {
        this.mnemonics = mnemonics;
        this.entitlements = entitlements;
    }

    @GetMapping
    public List<MnemonicInfo> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return mnemonics.all().entrySet().stream()
                .filter(e -> entitlements.mayOpen(p, e.getValue().kind()))
                .map(e -> new MnemonicInfo(e.getKey(), e.getValue().kind(), e.getValue().label()))
                .toList();
    }

    @GetMapping("/{code}")
    public MnemonicInfo one(@PathVariable String code, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        CommandsProperties.Mnemonic m = mnemonics.of(code)
                .orElseThrow(() -> new DrishtiException(ErrorCode.MNEMONIC_NOT_FOUND, "no mnemonic '" + code + "'"));
        entitlements.requireOpen(p, m.kind());
        return new MnemonicInfo(code.toUpperCase(Locale.ROOT), m.kind(), m.label());
    }
}
```

Points to copy from the existing controllers:

- `@RequestAttribute(Principal.ATTRIBUTE) Principal p` is how every controller learns the caller.
- `entitlements.requireOpen(p, kind)` (roles and active packs), `requireAdmin(p)` for `/api/v1/admin/**`, and
  `mayOpen`/`filter`/`redact`/`restrict` to trim answers. Field masks have one source, `entitlements.redactor(p)`: pass it to every
  engine call that reads documents for the caller (`pipeline.view(ref, asOf, redactor)`, `records`, `ViewStream`, `impact.analyse`,
  `search.run`), never mask an answer after the fact. They throw `DrishtiException(FORBIDDEN, …)`, which becomes `403 DRS-5002`.
- Add a parameter of type `AsOf` when the answer depends on the business date; `AsOfResolver` fills it.
- Throw `DrishtiException`; never build error responses by hand. `ApiExceptionHandler` writes the `problem+json` with the code, and
  logs 5xx errors.
- Admin actions that change something are audited: `users.recordAudit(p.user(), "cache-purged", name, detail)` in `CacheController` is
  the pattern.
- A personal API token reads only, unless it was made with a scope that opens this `METHOD path`: a write endpoint adds its pattern to
  `drishti.security.token-scopes` in `application.yaml` (`TokenScopeGuardTest` fails when a write endpoint is in no scope).

**3. Test it with MockMvc** in `kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/MnemonicApiTest.java`. With security off (the
default), pass the user in `X-Drishti-User`. To test refusals, turn security on and mint a token with
`TokenVerifier.mint(user, roles, ttlSeconds)`, as `SingleSignOnTest` does. Name the shipped packs the test needs: here
`world-economy`, whose `economist` role opens the economy kinds:

```java
package com.ash.drishtiplatform.framework.server;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** Mnemonics are listed within what the caller may open; an unknown one is DRS-4005. */
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=world-economy",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long"})
@AutoConfigureMockMvc
class MnemonicApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    @Test
    void listsResolvesAndRefuses() throws Exception {
        String economist = "Bearer " + tokens.mint("erin", List.of("economist"), 300);
        mvc.perform(get("/api/v1/mnemonics").header("Authorization", economist)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='ECON')].kind").value(hasItem("economy")));
        mvc.perform(get("/api/v1/mnemonics/ECON").header("Authorization", economist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("ECON"));
        mvc.perform(get("/api/v1/mnemonics/NOPE").header("Authorization", economist))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRS-4005"));
        mvc.perform(get("/api/v1/mnemonics")).andExpect(status().isUnauthorized());   // no token
    }
}
```

**4. Document it.** Add the endpoint to [API_REFERENCE.md](API_REFERENCE.md) and the new code to its [error code table](API_REFERENCE.md#error-code-table), and to the code table in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#21-troubleshooting) (the console tests `test_docs_api_endpoints.py` and `test_docs_error_codes.py` fail when one is
missing). The OpenAPI document at `/api/docs` picks the endpoint up by itself.

**5. Call it from the console** (if a page needs it): add a method to `BackendClient` in `drishti-console/core/backend.py`, following
its pattern (`return await self._get("/mnemonics", ident)`), and a matching method to `FakeBackend` in
`drishti-console/tests/conftest.py`.

### 5.2 Add a source plugin

See [section 10](#105-the-sourceplugin-spi): the SPI, testing with the testkit contracts and a
worked, contract-tested plugin end to end. Declare its settings (`settingSpecs()`, or `drishti/plugin-settings.yaml` for a shipped
plugin) so Admin → Connectors builds its form; if the BI store should notice when its data changes without a data-load signal,
implement `SourcePlugin.dataVersion(kind, date)` (the Delta plugin answers each date's file set). Then add the module to the plugin table
in §1.2 and in `README.md`.

### 5.3 Add a Rachana-EL function

**Goal:** `round(x, digits?)` rounds half up: `round(2.345, 2)` is `2.35`.

Adding a function changes the grammar: record it as an amendment to
[ADR-003](../architecture/DECISIONS.md). Functions must stay pure, total (odd input gives
`null`, never an exception) and cheap. (Rachana-EL lays out views; BI measures are written in DEL, which has its own catalogue,
`bi.expr.FunctionCatalog`, and its own guide, [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions).)

**1. Register it** in Rachana's `Functions`. `ARITY` holds `{min, max}` arguments
(the parser checks it and says `unknown function '…'; known: …` for a name not in it), and `FUNCTIONS` holds the implementation:

```java
    static final Map<String, int[]> ARITY = Map.ofEntries(
            // … the existing entries …
            Map.entry("contains", new int[] {2, 2}), Map.entry("startsWith", new int[] {2, 2}),
            Map.entry("round", new int[] {1, 2}));

    private static final Map<String, ElFunction> FUNCTIONS = Map.ofEntries(
            // … the existing entries …
            Map.entry("round", Functions::round));

    /** Half-up rounding to 0-12 decimals; null for anything that is not a finite number. */
    private static Object round(java.util.List<Object> a, EvalContext c) {
        double v = Values.number(a.get(0));
        if (!Double.isFinite(v)) {
            return null;
        }
        int digits = a.size() > 1 ? (int) Math.max(0, Math.min(12, Values.number(a.get(1)))) : 0;
        return Values.normalise(java.math.BigDecimal.valueOf(v).setScale(digits, java.math.RoundingMode.HALF_UP).doubleValue());
    }
```

`Values.number` turns any value (a number, numeric text, a boolean) into a `double` (`NaN` when it cannot), and `Values.normalise` makes
whole results `Long`, so `round(7.5)` prints `8`.

**2. Test it** in Rachana's `ElTest`, with its `eval` helper over the test document
(`notional` is 50,000,000; the test document is the unit tests' own, so its names need not follow a pack's):

```java
    @Test
    void roundsHalfUpAndIsTotal() {
        assertThat(eval("round(2.345, 2)")).isEqualTo(2.35);
        assertThat(eval("round(7.5)")).isEqualTo(8L);
        assertThat(eval("round($.notional / 1000000)")).isEqualTo(50L);
        assertThat(eval("round($.nope, 2)")).isNull();
        assertThat(eval("round('abc')")).isNull();
    }
```

**3. Document it** in the functions row of [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md) and in
[BUILD_GUIDE.md](BUILD_GUIDE.md).

### 5.4 Add a panel kind

See [RACHANA_REFERENCE.md (developing a panel kind)](RACHANA_REFERENCE.md#developing-a-panel-kind): the complete, tested walk-through (the `metric` tile end
to end: grammar, binder, console, workbench, export, accessibility and the guard tests).

### 5.5 Add a pack

See [BUILD_GUIDE.md](BUILD_GUIDE.md): the complete walk-through (a help-desk pack from an empty folder), every
`pack.yaml` key, generators, signing and the tests that cover packs. Users and admins: the packs that ship, turning them on and who sees which are in [BUILD_GUIDE.md](BUILD_GUIDE.md). Give the pack's documents
UPPER_SNAKE attribute names, its samples as `samples/<kind>.jsonl`, its connectors as templates (read in place; a site file overrides keys of one), and its
Sutras a folder layout that suits it (folders are organisation only).

After you change a pack, a setting, a contract, a mapping or a registry, run `python3 tools/drishti.py docs generate`: it rewrites every
generated document (READMEs, CONFIGURATION.md, contract pages, CSV formats, launchers, the Help map) in the right order, and
`docs generate --check` fails naming each stale one. Details: [CLI_REFERENCE.md](CLI_REFERENCE.md#docs-generate-every-generated-document).

**The product documents in Help (offline).** Our documents link the Rachana and Elements guides on GitHub at the tag this release pins, and the
demo machine is offline, so Help carries those guides itself. The documents keep one home, the product's repository; the build never fetches
them from the network and no Maven artifact carries them (the Elements release tree has no `docs/`). Instead `tools/docs/product_docs.py`
(a generator in `docs generate`, its pins and file list in `tools/docs/product_docs.yaml`) copies the pinned files byte for byte with
`git show <tag>:<path>` from the sibling clone (`<platform folder>/drishti-rachana`, `<platform folder>/drishti-elements`) into the committed `docs/products/<product>/<tag>/<repo
path>`, and `--check` fails when a copy differs from its tag; with no clone (a source-zip build) it only verifies the committed copy is complete,
so the zip still builds and checks. Help lists the copies under Reference, Product documents; the console (`core/guides.py`) rewrites a GitHub link
to a bundled tag and path into the local page and keeps its anchor, leaves every other link alone, and sends a relative link inside a copy
to a file that was not copied to GitHub at that tag. To move to a new pin, change `tag:` (and the pom's version) in the YAML, run the generator,
and update the `doc:` paths in the console's `help.yaml`.

### 5.5a A Bring your data guide for a new kind

Every loadable kind has a guide, `bring-your-data/<kind>.md` beside its pack's contract page
(`docs/` of a repository, or `modules/<module>/docs/` of a module that keeps its own contract pages). Nobody writes it whole:
`tools/docs/byd.py` (a generator in `docs generate`) builds it from the kind's contract, its pack (connectors, README front matter, samples,
inbox rules, field maps) and the feeds that name the kind, and `--check` fails for a guide that is missing, stale or left over. A folder opts
in by having a `bring-your-data/` folder: a module without one is listed as pending (`byd.py --list`), never failed. For a new kind, add the
contract and the pack's sample, then run `python3 tools/docs/byd.py` (add `--repo DIR` for an application or module repository). What
generation cannot know goes in the optional hand file `bring-your-data/<kind>.yaml` (keys `format`, `kind`, `pack`, `for`, `example`, `screens`,
`daily`, `errors`; unknown keys fail): what the data is for, a worked example, where it shows on the screens, the daily routine and the
errors in words. Fields are never copied by hand; the guide links the contract. A generated command that is wrong is fixed in the template
in `byd.py`, never in the page.

The same run writes the navigation, so nobody keeps a list by hand: a landing page per pack (`bring-your-data/pack-<pack>.md`: what the pack
is for from its README front matter, its kinds with a line each from the contract, the three ways to load), the folder's index
(`README.md`, grouped module, then pack, then kind, with the other repositories' indexes named as paths), a breadcrumb (Index, pack, kind) and
previous/next on every kind page, and the Help tree (a group per pack in a module's `docs/help.yaml`; the pack pages with their kinds as
subpages of the index in the console's `help.yaml`, between the `>>> bring-your-data` markers). `--check` also fails when a pack page is
not linked from the index or a kind page not from its pack page. A kind may not be named `README` or start with `pack-`.

### 5.6 Add a table to the identity database

**Goal:** a `drishti_notice` table: site-wide notices that administrators switch on and off.

**1. The entity**, `kernel/drishti-identity/src/main/java/com/ash/drishtiplatform/framework/identity/db/NoticeEntity.java`, in the style of `SwitchEntity`
(public fields, explicit column names):

```java
package com.ash.drishtiplatform.framework.identity.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A site-wide notice ({@code drishti_notice}), shown while active. */
@Entity
@Table(name = "drishti_notice")
public class NoticeEntity {

    @Id
    @Column(name = "name", length = 64)
    public String name;

    @Column(name = "text", nullable = false)
    public String text = "";

    @Column(name = "active", nullable = false)
    public boolean active;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    public String updatedBy = "";
}
```

A composite key is an `@Embeddable` class (the one place `Serializable` is allowed); see `PreferenceEntity.Key`.

**2. The repository**, nested in `db/IdentityRepositories.java`. Derived queries only:

```java
    public interface Notices extends JpaRepository<NoticeEntity, String> {
        List<NoticeEntity> findByActiveTrueOrderByName();
    }
```

**3. Both schema files.** Add the table to **both** `db/schema-sqlite.sql` and `db/schema-postgres.sql`, idempotent, with matching
names. Follow the existing type mapping: SQLite `TEXT`, `INTEGER`, `TIMESTAMP`; PostgreSQL `VARCHAR(n)`/`TEXT`, `INTEGER`,
`TIMESTAMP WITH TIME ZONE`. A flag is `INTEGER NOT NULL` holding 0 or 1 in **both** databases, never a boolean or bit column type: the entity keeps a
Java `boolean` and the auto-applied flag converter (`FlagConverter` in `drishti-identity`) maps it. A guard refuses a boolean or bit
column in either file (`OverrideSchemaTest`, with `SchemaParityTest` holding the two files to one shape).

```sql
-- schema-sqlite.sql
CREATE TABLE IF NOT EXISTS drishti_notice (
    name       TEXT    PRIMARY KEY,
    text       TEXT    NOT NULL DEFAULT '',
    active     INTEGER NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    updated_by TEXT    NOT NULL DEFAULT ''
);
```

```sql
-- schema-postgres.sql
CREATE TABLE IF NOT EXISTS drishti_notice (
    name       VARCHAR(64)  PRIMARY KEY,
    text       TEXT         NOT NULL DEFAULT '',
    active     INTEGER      NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_by VARCHAR(64)  NOT NULL DEFAULT ''
);
```

There are no migrations. A **new table** is created on the next start of an existing installation. A **new column on an existing
table** is not added by `CREATE TABLE IF NOT EXISTS`; it needs its own idempotent statement in each file (and a release note), so prefer
new tables or nullable columns, and say in the release notes what an upgrade does. Hibernate validates the PostgreSQL schema at
start-up, so a column the entity has and the file lacks stops the server.

**4. The store**, `kernel/drishti-identity/src/main/java/com/ash/drishtiplatform/framework/identity/NoticeStore.java`, in the style of `PackStateStore`: an
immutable snapshot for readers, a lock for writers, every change in a transaction and audited:

```java
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.identity.db.NoticeEntity;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.transaction.support.TransactionTemplate;

/** Site-wide notices: readers see an immutable snapshot (lock-free); changes are serialised and audited. */
public final class NoticeStore {

    public record Notice(String name, String text, Instant updatedAt, String updatedBy) {}

    private final IdentityRepositories.Notices notices;
    private final TransactionTemplate tx;
    private final AuditLog audit;
    private final ReentrantLock writes = new ReentrantLock();
    private volatile List<Notice> active;

    public NoticeStore(IdentityRepositories.Notices notices, TransactionTemplate tx, AuditLog audit) {
        this.notices = notices;
        this.tx = tx;
        this.audit = audit;
        reload();
    }

    private void reload() {
        active = tx.execute(s -> notices.findByActiveTrueOrderByName().stream()
                .map(e -> new Notice(e.name, e.text, e.updatedAt, e.updatedBy)).toList());
    }

    /** The active notices; lock-free. */
    public List<Notice> active() {
        return active;
    }

    public void set(String name, String text, boolean on, String actor) {
        writes.lock();
        try {
            tx.executeWithoutResult(s -> {
                NoticeEntity e = notices.findById(name).orElseGet(NoticeEntity::new);
                e.name = name;
                e.text = text;
                e.active = on;
                e.updatedAt = Instant.now();
                e.updatedBy = actor;
                notices.save(e);
            });
            reload();
            audit.record(actor, "notice-set", name, on ? "on" : "off");
        } finally {
            writes.unlock();
        }
    }
}
```

**5. The bean**, in `IdentityConfiguration`:

```java
    @Bean
    public NoticeStore noticeStore(IdentityRepositories.Notices notices, TransactionTemplate identityTransactions, JpaAuditLog auditLog) {
        return new NoticeStore(notices, identityTransactions, auditLog);
    }
```

**6. The contract test.** Add a test to `kernel/drishti-identity/src/test/java/com/ash/drishtiplatform/framework/identity/IdentityStoreContract.java`. It runs
twice: `SqliteIdentityStoreTest` (always) and `PostgresIdentityStoreTest` (PostgreSQL 18 in Docker; skipped without Docker). The
contract's `schemaIsIdempotentSoAStartAgainstAnExistingDatabaseChangesNothing` already checks that a second start against the same
database works.

```java
    @Test
    void noticesRoundTripOnEveryDatabase() {
        NoticeStore notices = bean(NoticeStore.class);
        notices.set("maintenance", "Read-only from 18:00 NY", true, "drishti-dev-admin");
        assertThat(notices.active()).extracting(NoticeStore.Notice::text).containsExactly("Read-only from 18:00 NY");
        notices.set("maintenance", "", false, "drishti-dev-admin");
        assertThat(notices.active()).isEmpty();
        assertThat(bean(AuditLog.class).recent(10, "maintenance")).extracting(AuditLog.Event::action).contains("notice-set");
    }
```

Run it on both databases before you merge (Docker must be running for the PostgreSQL half):

```bash
./mvnw -q -o -pl :drishti-identity -am test -Dtest='SqliteIdentityStoreTest,PostgresIdentityStoreTest' -Dsurefire.failIfNoSpecifiedTests=false
```

### 5.7 Add a configuration property

**Goal:** `drishti.notices.max-length` (default 500), settable as `DRISHTI_NOTICE_MAX_LENGTH`, used by `NoticeStore` from the previous
recipe (apply that one first).

**1. A record** with its defaults in the compact constructor and each key documented as a `@param`, in
`kernel/drishti-identity/src/main/java/com/ash/drishtiplatform/framework/identity/NoticeProperties.java`:

```java
package com.ash.drishtiplatform.framework.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code drishti.notices.*}.
 *
 * @param maxLength the longest notice text an administrator may set
 */
@ConfigurationProperties("drishti.notices")
public record NoticeProperties(Integer maxLength) {

    public NoticeProperties {
        maxLength = maxLength == null || maxLength <= 0 ? 500 : maxLength;
    }
}
```

Boxed types (`Integer`, `Boolean`, `Duration`) let the constructor tell "not set" from a value. If a record has a second constructor,
mark the canonical one `@ConstructorBinding`, as `SearchProperties` does.

**2. Register it** on the module's configuration class: in `IdentityConfiguration`,
`@EnableConfigurationProperties(IdentityProperties.class)` becomes

```java
@EnableConfigurationProperties({IdentityProperties.class, NoticeProperties.class})
```

and inject it where it is used. The `noticeStore` bean takes it as one more parameter:

```java
    @Bean
    public NoticeStore noticeStore(IdentityRepositories.Notices notices, TransactionTemplate identityTransactions, JpaAuditLog auditLog,
            NoticeProperties noticeProperties) {
        return new NoticeStore(notices, identityTransactions, auditLog, noticeProperties.maxLength());
    }
```

and `NoticeStore` keeps the limit and checks it first in `set` (add the imports `com.ash.drishtiplatform.api.error.DrishtiException` and
`com.ash.drishtiplatform.api.error.ErrorCode`):

```java
    private final int maxLength;

    public NoticeStore(IdentityRepositories.Notices notices, TransactionTemplate tx, AuditLog audit, int maxLength) {
        this.notices = notices;
        this.tx = tx;
        this.audit = audit;
        this.maxLength = maxLength;
        reload();
    }

    public void set(String name, String text, boolean on, String actor) {
        if (text.length() > maxLength) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a notice is at most " + maxLength + " characters");
        }
        writes.lock();
        // … as before …
```

To add a key to an **existing** record instead, add a component to it. Every `new XxxProperties(...)` call in tests then needs the
extra argument (for example `ImperfectDataTest` constructs `RachanaProperties` directly).

**3. Put it in `kernel/drishti-server/src/main/resources/application.yaml`** with an environment override and a comment saying what it does.
The file has one `drishti:` block: add `notices:` inside it (for example after `identity:`), not a second `drishti:` key, which YAML
rejects as a duplicate:

```yaml
drishti:
  notices:
    max-length: ${DRISHTI_NOTICE_MAX_LENGTH:500}   # longest notice text admins may set
```

The default in the YAML and in the record must agree: the record's default applies when the key is absent (`SearchProperties` keys are
not in the bundled file at all).

**4. Document it** in [CONFIGURATION.md](../admin/CONFIGURATION.md), in the section for its prefix: key, default, meaning, and the
environment variable (the console test `test_docs_settings.py` fails when a key of `application.yaml` is missing there).

**5. Test it** where the behaviour is, with the property set in the test: `@SpringBootTest(properties = "drishti.notices.max-length=40")`,
or in the identity contract by adding `props.put("drishti.notices.max-length", "40");` in `open()` (40, so the previous recipe's
23-character notice still fits) and a test beside `noticesRoundTripOnEveryDatabase`:

```java
    @Test
    void aNoticeLongerThanTheConfiguredMaximumIsRefused() {
        assertThatThrownBy(() -> bean(NoticeStore.class).set("long", "x".repeat(41), true, "drishti-dev-admin"))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("at most 40");
    }
```

Then run `./mvnw -o -pl :drishti-identity -am install` and `./mvnw -o test -pl :drishti-server` (the server starts with the new property
bound).

**In the console** the pattern is the same YAML: add the key to `drishti-console/config/application.yaml` as
`${DRISHTI_SOMETHING:default}` and read it with `settings.get("section.key", default)`. Every console key can also be set as
`DRISHTI_CONSOLE__SECTION__KEY` without a named variable.

### 5.8 Add a console page

**Goal:** `/sources`, a page listing the connectors the server runs, their kinds and health.

**1. The route**, `drishti-console/routes/source_routes.py`. Pages call the server through `request.app.state.backend` with
`ident(request)`, turn a `BackendError` into a message, and render with `render`, which adds the signed-in user, packs, business date
and settings to the template context:

```python
"""Sources at a glance: every connector the server runs, the kinds it serves and its health."""
from __future__ import annotations

from fastapi import APIRouter, Request

from core.backend import BackendError
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

@router.get("/sources")
async def sources(request: Request):
    try:
        data, error = await request.app.state.backend.sources(ident(request)), None
    except BackendError as e:
        data, error = {"sources": [], "failures": {}}, e
    return render(request, "sources.html", sources=data.get("sources", []), failures=data.get("failures", {}),
                  error=error, screen="sources")
```

**2. Register it** in `create_app` in `drishti-console/core/app.py` (import `source_routes` beside the other routers and
`app.include_router(source_routes.router)`), and add `"/sources"` to the `PROTECTED` tuple in the same file. **A path that is not in
`PROTECTED` is public** when sign-in is on. To list it in the top bar, add an entry to the menus in
`web/templates/terminal/_topbar.html`.

**3. The template**, `drishti-console/web/templates/sources.html`, extends `base.html` like the other terminal pages (the admin and
workspace templates are good models):

```jinja
{% extends "base.html" %}
{% block title %}Sources · {{ PRODUCT }}{% endblock %}
{% block body_class %}terminal{% endblock %}
{% block nav %}{% include "terminal/_topbar.html" %}{% endblock %}
{% block content %}
<div class="adm">
  <h1>Sources</h1>
  {% if error %}<p class="pnl-err" role="alert">{{ error.code }} {{ error.detail }}</p>{% endif %}
  <label for="srcFilter" class="visually-hidden">Filter</label>
  <input id="srcFilter" class="studio-in mono" placeholder="Filter by name or kind" data-src-filter>
  <div class="tbl-wrap"><table class="tbl">
    <thead><tr><th>Source</th><th>Kinds</th><th>Live</th><th>Health</th></tr></thead>
    <tbody>{% for s in sources %}<tr data-src-row="{{ s.name }} {{ s.kinds | join(' ') }}">
      <td class="mono">{{ s.name }}</td><td class="mono">{{ s.kinds | join(', ') or 'any' }}</td>
      <td>{{ 'yes' if s.live else 'no' }}</td><td class="mono">{{ s.health }}</td></tr>
    {% else %}<tr><td colspan="4">No sources.</td></tr>{% endfor %}</tbody>
  </table></div>
</div>
{% endblock %}
{% block scripts %}<script src="/static/js/drishti_command.js?v={{ ASSET_V }}"></script><script src="/static/js/drishti_sources.js?v={{ ASSET_V }}"></script>{% endblock %}
```

Jinja autoescapes, so values from the server are safe to print. `ASSET_V` is the asset version plus a fingerprint of `static/js` and
`static/css`: always add `?v={{ ASSET_V }}` to your own script and style URLs. A table must not scroll the page sideways at 390 px
(`tbl-wrap` scrolls it inside itself), and every control needs a 44 px target on a phone.

**4. The script**, `drishti-console/web/static/js/drishti_sources.js`. No inline script: the page wires behaviour by `data-*` attributes, and
the script is an IIFE in strict mode like the others:

```js
/* Sources page: filters the table as you type. */
(function () {
  'use strict';
  var box = document.querySelector('[data-src-filter]');
  if (!box) { return; }
  var rows = document.querySelectorAll('[data-src-row]');
  box.addEventListener('input', function () {
    var q = box.value.trim().toLowerCase();
    rows.forEach(function (r) { r.hidden = q !== '' && r.getAttribute('data-src-row').toLowerCase().indexOf(q) < 0; });
  });
})();
```

**5. The test.** The `client` fixture in `drishti-console/tests/conftest.py` builds the real app with a `FakeBackend` in place of the
server. Add the method your page calls to `FakeBackend`:

```python
    async def sources(self, ident=None):
        return {"sources": [{"name": "macro-store", "version": "1.0", "kinds": ["economy"], "live": False, "search": True,
                             "reverseLookup": True, "health": "UP (engine: native)"},
                            {"name": "news-store", "version": "1.0", "kinds": ["headline"], "live": False,
                             "search": True, "reverseLookup": True, "health": "UP (engine: native)"}],
                "failures": {}}
```

and a test file, `drishti-console/tests/test_sources.py`:

```python
"""The sources page lists connectors and their kinds, under the CSP."""

def test_sources_page_lists_connectors(client):
    r = client.get("/sources")
    assert r.status_code == 200
    assert 'data-src-row="news-store headline"' in r.text
    assert "/static/js/drishti_sources.js?v=" in r.text
    assert "script-src 'self'" in r.headers["content-security-policy"]
```

Run the console tests:

```bash
python3 -m pytest -q -p no:cacheprovider drishti-console/tests/test_sources.py -k connectors
python3 -m pytest -q -p no:cacheprovider -n 4 --dist loadfile drishti-console/tests        # the whole suite
```

(`-p no:cacheprovider`: no `.pytest_cache` folder.) `test_assets_policy.py` will fail if the template gains an inline script, handler or
style, or an external URL.

#### Regenerating the favicon and app icons

The browser-tab icon, the home-screen icons and the app manifest's icons are all the logo mark (the amber braces and eye of
`web/static/img/drishti_mark.svg`), filling a navy tile with the eye's outline in white, so they read on light and dark tab bars. They
are generated, never drawn by hand, into `drishti-console/web/static/img/icons/`:

| File | Size | Used by |
|---|---|---|
| `drishti_favicon.ico` | 16, 32 and 48 px in one file | `/favicon.ico` (browsers ask for it on their own) and `<link rel="icon">` |
| `drishti_favicon.svg` | scalable | `<link rel="icon" type="image/svg+xml">` in `base.html`; modern browsers prefer it |
| `drishti_favicon-16.png`, `drishti_favicon-32.png`, `drishti_favicon-48.png` | as named | the `.ico`; 16 and 32 px use heavier strokes so the mark survives at tab size |
| `drishti_apple-touch-icon.png` | 180 px, square corners | iOS "Add to Home Screen" (iOS rounds the corners) |
| `drishti_icon-192.png`, `drishti_icon-512.png`, `drishti_icon-maskable-512.png` | as named | `drishti_manifest.webmanifest`; the maskable one keeps the mark inside the 80 % safe zone |

```bash
python3 tools/make_icons.py            # writes every file above (needs Inkscape and ImageMagick)
python3 tools/make_icons.py --check    # exit 1 when an icon is missing or drishti_favicon.svg is not what the script makes
```

Change the colours, the fill or the stroke weights in the script, never in the files. `tests/test_icons.py` checks that the files
exist, that `/favicon.ico` answers, and that the pages and the manifest link them.

#### Regenerating the renderer's stylesheet

`<drishti-view>` (Drishti Elements, [INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)) styles its Shadow DOM with the **generated** sheet of Drishti Render,
`drishti-console/web/static/render/<version>/drishti-render.css`, and `integrity.json` records the hash of every file of that version. The
sheet is Drishti Elements' tokens and the painter's sheets (and the console's About sheet) with `:root`, `html` and `body` rewritten to
`:host`, no `@font-face` (the element registers the icon font with the document's `FontFace` API), and of Bootstrap Icons only the glyphs
the painter names. Regenerate it after changing any of those sheets:

```bash
python3 tools/render_sheet.py            # write the sheet and the integrity record
python3 tools/render_sheet.py --check    # exit 1 when either is stale
```

The output is reproducible. A released version's folder never changes: copy it to a new version, bump `VERSION` in
`core/render_dist.py` and run the tool.

**Writing element CSS: width rules become container rules.** Write responsive rules in the shared sheets as usual
(`@media (max-width: 640px) { ... }`). The generator (`core/element_sheet.py`) rewrites every width-based `@media` rule into
`@container drishti (max-width: 640px) { ... }`, so an embedded view answers to the width of its **element** (the host element is a
size container, `container: drishti / inline-size`), not to the host page's viewport; `:host` inside such a rule becomes `.view` (a
container cannot style itself) and `vw` becomes `cqw`. Non-width media (`prefers-color-scheme`, `prefers-reduced-motion`, `print`,
`hover`, `pointer`) are kept. Do not write `@container` by hand in the sheets, and do not use `100vw` or `vh` for something
inside the element's tree where the element's own size is meant.

### 5.9 The multi-select and the date fields

The console draws its pickers with **drishti-inputs** (Drishti Elements, [ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/main/docs/DESIGN.md) section 8.2),
loaded on every page by `base.html`. A form stays a plain server form: `drishti_app.js` calls `upgradeFields(document)`, which turns
every `<input type="date">` into the business-date picker (the field becomes a hidden input with the same name and value, so the form
sends `2026-11-06` as before) and every group marked `data-multiselect` with more than six checkboxes into the multi-select (chips, a
search field, *Select all* and *Clear*; the **real checkboxes** stay in the form, so the criteria encoding is unchanged). The
query-by-form renderer marks every enum field with more than three values `data-multiselect` (`terminal/form.html`; the renderer
decides by option count, no pack is hard-coded); a dependent list's labels carry `qf-dep-off` when they do not apply and the
multi-select offers only the others. `drishti_controls.js` builds a Sutra's `multi-select`, `date` and `date-range` controls with
`MultiSelect`, `DatePicker` and `DateRangePicker` (the server's presets). Inside `<drishti-view>` drishti-inputs is one of the
allow-listed scripts (`routes/embed_v2_routes.py` `SCRIPTS`), loaded before `controls`, with its style
sheet in the renderer's sheet and on the host page (a picker's list floats in the page's body). Tests: `test_form_browser.py` (multi-select,
search, keyboard, URL, phone), `test_controls_browser.py` (the embedded view's controls are tested in the application that ships a Sutra with them).

### 5.10 Write a view enhancer (the `init(root)` contract)

A script that makes a rendered view interactive (sorting, charts, popovers) must work on the console's page and inside a
`<drishti-view>` Shadow DOM, from one copy of the code ([ARCHITECTURE.md section 30](../architecture/ARCHITECTURE.md)). The contract:

- Wrap the code in `function init(root, options)`; `root` is `document` or a `ShadowRoot`. Query with `root.querySelector*` and
  `root.getElementById`, never `document.*` for view content; use `root.activeElement` and `root.elementFromPoint`.
- Watch for new panels with a `MutationObserver` on `root === document ? document.body : root`; listen for keys and events on `root`
  (never on `document` or `window` when root is a shadow root), so a host page's keys are untouched.
- Take everything environmental from `options`: `fetch(url, init)` and `url(path)` (the embed API differs from the console's paths),
  feature switches (`save`, `exports`, `guideKey`), callbacks (`open`, `reload`). No `location`, no `localStorage` keys that collide,
  no fixed positions computed against the window without the host's origin (`root.host.getBoundingClientRect()`).
- Read theme tokens from `getComputedStyle(root.host || document.documentElement)`; size with a window `resize` for the document and a
  `ResizeObserver` on `root.host` for a shadow root.
- Return `{ dispose }` (remove listeners and observers). Register `window.Drishti.modules.<name> = { init }`; start `init(document)`
  unless `document.currentScript` has `data-manual`; publish console globals only in that case.
- Add the script to `SCRIPTS` in `routes/embed_v2_routes.py` and to the renderer's behaviours; extend `test_embed_elements2_browser.py` to prove it inside the element. The console's own browser tests must
  pass unchanged.

### 5.11 Retry and live-reload utilities

Two small, Spring-light pieces serve every area that keeps something running from files (packs, connectors, AI
providers, MCP servers, BI artifacts). Operator view: [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#138-retries-what-failed-is-tried-again-by-itself).

**Retrying what failed** (`com.ash.drishtiplatform.tools.concurrent` in the `tools-concurrent` module of Drishti Tools, no Spring, virtual-thread friendly, locks are `ReentrantLock`, nothing blocks under
`synchronized`):

| Class | Use |
|---|---|
| `RetryPolicy.of(env::getProperty, "bi")` | reads `drishti.retry.*` then the area's `drishti.retry.bi.*` (`enabled`, `initial`, `factor`, `max`, `jitter`, `permanent-after`); `baseDelay(attempt)`, `delay(attempt, permanent, random)`; `looksPermanent(error)` classes refused credentials and bad settings |
| `RetryTracker` | the state of one failing thing: `failed(error, permanentHint)` plans the next try, `due()`, `retryNow()`, `succeeded()`, `status()` |
| `RetryBoard` | the failing things of one area by name: `failed(key, error, hint)` (logs failures 1, 2, 4, 8, ...), `succeeded(key)` (logs the recovery, returns true if it had failed), `due()`, `retryNow(key)`, `retryAllNow()`, `statuses()`, `forget(key)`, and a `Listener` for the audit log; `RetryBoard.describe(status, now)` is the JSON the Admin pages read |

The owner supplies the timer: call `board.due()` from a scheduler, a watcher pass or a request, try each key, and report the outcome
with `failed` / `succeeded`. Do the attempt outside any lock the board does not own.

**Following settings without a restart** (`LiveSettings`): a bean built from settings a pack contributes implements
`Runnable prepare(Environment candidate)`. The pack reloader calls it with a *candidate* environment (the current one with the new pack
settings in it); `prepare` binds, validates and builds the new state and returns the commit that swaps it in. Throw from `prepare`, never
from the commit: a throw refuses the whole reload and nothing has changed. The commit only assigns a `volatile` reference (or a
copy-on-write structure), so a reader sees the old state or the new one, never a mixture; take one local snapshot per call when you read
the state more than once. Examples: `ReferenceCatalog`, `SearchProperties`, `RoleCatalog`, `Formats`, `AboutCatalog`, `SourceRouter`,
`SourceRegistry` (plain plugins' settings).

## 6. Testing strategy

| Layer | Where | How | Examples |
|---|---|---|---|
| Unit | every module, `src/test/java` | JUnit 5 and AssertJ, plain constructors, no Spring | `DataNodeTest`, `ShapeFingerprinterTest`, `SearchQueryTest`, `DocumentDiffTest`, `FormatsTest`, `SutraParserTest`, `IdColumnTest` |
| Property-based | `drishti-rachana`, `drishti-engine` | plain JUnit 5 `@ParameterizedTest` over seeded generators (`SplittableRandom`/`Random`, base seed overridable with `-Ddrishti.test.seed`); failures print the case index, seed and input, with a greedy shrink | `ElTest` (random arithmetic), `ShapePropertyTest` |
| Concurrency | api, engine, identity, server | many threads on one object, then invariants | `HitIndexConcurrencyTest`, `TopicHubTest`, `UserServiceConcurrencyTest`, `LiveStreamSlotsTest` |
| Contract | `drishti-testkit` and subclasses | one abstract test class, one subclass per implementation | `DatedSourceContract` (Delta, Delta on S3, PostgreSQL query mode, Aerospike, Cassandra, ScyllaDB), `MessageSourceContract` and `BrokerOutage` (ActiveMQ, RabbitMQ), `IdentityStoreContract` (SQLite, PostgreSQL) |
| Spring and HTTP | `drishti-server` | `@SpringBootTest` + `@AutoConfigureMockMvc`, properties set per test class | `ApiTest`, `SecurityTest`, `SingleSignOnTest`, `IdentityApiTest`, `WorkspaceApiTest`, `StructuredSearchTest`, `LiveTest` |
| Whole pipeline | `drishti-server` | `ViewPipeline` from the context, real packs | `ViewPipelineTest`, `SamplePacksTest`, `ImperfectDataTest`, `BusinessDateTest` |
| Multi-source kinds | engine, server | the union of connectors, read, searched and aggregated as one | `UnionConnectorsTest`, `UnionTableTest` |
| BI engine | `drishti-server` `bi.*` | a small generated lake (`TestLake`), the real DuckDB engine | `QueryEngineTest` (layers, rollups, caching, a data load, a rebuilt source date, row rules and masks for several readers, SQL injection attempts), `DatasetRefresherTest`, `LiveTablesTest`, `TimeIntelligenceTest` |
| Real services | plugins, identity | Testcontainers, skipped without Docker ([§2.3](#23-tests-that-need-docker)) | `PostgresIdentityStoreTest`, `AerospikeSourcePluginTest`, `RabbitMqOutageTest` |
| Repository rules | `drishti-it`, `tools/` | ArchUnit and file walks | `ArchitectureRulesTest`, `LicenseHeaderTest`, `SourceFileSizeTest`, `NoBlockingUnderSynchronizedTest`, `tools/test_no_hidden_names.py` |
| Documentation | rachana, server, console | the docs are parsed as code | `DocumentedSutrasTest` (every complete Sutra, a ```` ```yaml ```` block starting `rachana:`, in `docs/`, `drishti-console/web/guides/` and pack guides), `PackSutrasTest`; console `test_docs_*.py` (endpoints, error codes, settings, plugins, placeholders), `test_help*.py`, `test_tutorials.py`, `test_guide_images.py`, `test_tools_guide.py` |
| Performance gate | `drishti-server` | timed in the test | `ViewPipelineTest.warmViewsStayWellUnderFiftyMillisecondsAtP99`: 300 warm-up views, then 2000 timed; p99 must be under 50ms and the layout cache hit rate above 0.99 |
| Micro-benchmarks | `drishti-benchmarks` | JMH, run by hand | `HotPathBenchmark` ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#16-tuning) has the commands) |
| Console | `drishti-console/tests` | pytest with `FakeBackend`; fixtures in `tests/fixtures/` are ViewModels captured from the real server | `test_terminal.py` (every panel kind with broken data), `test_assets_policy.py` (no CDN, no inline code, Python size), `test_contrast.py` (theme contrast), `test_help.py` (every catalogued guide renders) |
| Python tools | `tools/` | `unittest` | `tools/samplegen/test_samplegen.py`, `tools/lake/test_build.py`, `tools/lake/test_demo.py`, `tools/lake/test_maintain.py` |
| Generated content | `tools/packgen`, pack tools | `--check` | run by the drill |
| In the browser | your machine (`drishti-console/tests/*_browser.py`) | Playwright with Chromium; skipped when not installed | `test_live_tabs_browser.py`, `test_page_widths_browser.py` (no sideways scroll at 390, 1600 and 2560 px; images fit), `test_workspace_keys_browser.py`, `test_calc_browsers.py`. Install with `python3 -m pip install -r drishti-console/requirements-test.txt` (into the Python you run Drishti with) and `python3 -m playwright install chromium`. Run **one browser test file at a time** on a laptop. They do not replace a look by hand: after a UI change, open the page in the running console in at least one dark and one light theme and on a phone width, use the keys (F-keys, `/`, `Alt+←`, table keys), watch a live view tick, and check the browser console for CSP violations. |

Habits that keep the suite fast and reliable:

- Turn the demo plugin's ticking off in Spring tests that do not test live updates:
  `"drishti.sources.plugins.demo.settings.ticking=false"`.
- Name the packs a test needs (`"drishti.packs.enabled=world-economy"`) rather than relying on the default. The build sets
  `drishti.packs.extra-dirs` to `examples/packs` and the default to `finance` for the server tests, so the tests written against the
  example packs keep them as fixtures; a new test should name shipped packs and UPPER_SNAKE fields.
- Server tests write only into their fork's run folder, `target/test-run/fork<N>/` (`drishti.test.dir`, `kernel/drishti-server/pom.xml`),
  which the fork removes when it ends (`TestRun` closes the Spring test contexts first), so a run leaves nothing in `target/` but the
  build's output and never touches `./data`. A test names its folders `${drishti.test.dir}/...` in its properties, seeds a folder before
  its context starts with `TestRun.dir(name)`, and takes a temporary folder from `TestRun.temp(prefix)`; a test without Spring uses
  JUnit's `@TempDir`. Never write under a bare `target/...` path: per-test folders there survive every run until `mvn clean`;
  a Python test that runs `lake build` or `lake demo` sets `DRISHTI_DATA_DIR` or `DRISHTI_ITEMS_STORE` to a temporary folder and
  passes `--server` (or `--no-signal`) so it never writes into the repository's `data/` or signals a real server.
- Keep local test data small (a few thousand rows): a laptop is not a scale-test machine.
- Prefer one assertion chain that reads like the behaviour (`assertThat(p99).as("warm p99 ms").isLessThan(50)`).
- Name tests as sentences: `aMissingFigureIsAnEmptyPanelNotAnError`.

Java tests share the lane's servers and never build a lake: how they ask for a server ([TEST_HARNESS.md section 3.32](../architecture/TEST_HARNESS.md#332-lane-servers-one-server-per-lane)) and why no test builds a lake (section 3.15) are in the test harness document.

The browser and PDF tests need Playwright with Chromium in that Python: the check and the install commands are in [QUICKSTART_DEVELOPERS.md](../QUICKSTART_DEVELOPERS.md#13-the-consoles-environment). A test that needs it
skips, with the reason, when it is absent; nothing installs it.

## 7. Debugging

### 7.1 Where to look

With sign-in on (the run configurations), every `/api/v1` call needs `-H "Authorization: Bearer <token>"`: a personal API token
([OPERATIONS_GUIDE.md, Step 10](OPERATIONS_GUIDE.md#28-a-personal-api-token-for-the-command-line)). With it off, add
`-H 'X-Drishti-User: ash'` to act as a user. The answers below were captured on the demo lakes.

| Question | Ask |
|---|---|
| Is the server up? | `curl -s localhost:18480/actuator/health` → `{"status":"UP","groups":["liveness","readiness"]}` (`/actuator/health/liveness` and `/readiness` for probes; open even with sign-in on) |
| Is the console up, and can it reach the server? | `curl -s localhost:17480/healthz` (the process: `{"status":"UP","pythonRuntime":…}`) and `curl -s localhost:17480/readyz` (`503` while the server is unreachable or refuses the console) |
| Which packs, sources and problems? | `curl -s localhost:18480/api/v1/admin/health \| python3 -m json.tool`: version, uptime, heap, every source with status, health (`UP (engine: native)`), kinds, live/dated/search and read counts, `failedToStart`, pack problems, connectors, BI. *Admin → Health* shows the same; `drishti.py doctor --server … --token-file …` sums it up. |
| What does the server return for a view? | `curl -s localhost:18480/api/v1/views/economy/ECON-ABW \| python3 -m json.tool`. Add `-H 'X-Drishti-As-Of: 2026-10-15'` for a past date; `drishti.py view get economy/ECON-ABW` prints it as text |
| What did the source send? | `F9` in the view, or `curl -s localhost:18480/api/v1/entities/economy/ECON-ABW/raw` (provenance `"source":"macro-store"`; masked fields read `•••` for roles without `raw`) |
| Which Sutra, how long? | The view JSON's `provenance.layout` (`Sutra irs-fixfloat v1 + inference`, or `inference only`) and `timings` (`fetch`, `layout`, `links`, `bind`, `total` in ms) |
| What would inference do on its own? | `curl -s localhost:18480/api/v1/studio/inferred/economy/ECON-ABW` returns the inferred Sutra as YAML (`text/yaml`, starting with a comment, then `rachana:` and `sutra: economy-custom`) |
| Is a Sutra broken? | `curl -s localhost:18480/api/v1/sutras/problems` (`{}` when none); see [OPERATIONS_GUIDE.md › A Sutra is broken](OPERATIONS_GUIDE.md#202-a-sutra-is-broken-or-an-edit-does-not-show) |
| Which sources run? | `curl -s localhost:18480/api/v1/sources` (and `failures`); `drishti.py connector list` for the connector files |
| What changed between dates? | `curl -s localhost:18480/api/v1/history/economy/ECON-ABW/diff` |
| How are live streams doing? | `curl -s localhost:18480/api/v1/health/live` → `{"streams":0,"topics":2000,"frames":0,"p50Ms":0.0,"p99Ms":0.0}` |
| What did a BI question do? | the answer's `meta` (layer, tables, cache, time, generation) or `explain: true` in the model query; *Admin → BI* and the model's page |
| What is in the BI store? | `<data>/bi-store/columns/<dataset>/<table>/date=<d>/meta.json` (rows, how it was read, the source version) |
| Metrics | `/actuator/metrics/drishti.view`, `/actuator/prometheus` (`drishti_view_seconds`, `drishti_live_*`) |
| Every endpoint | `/api/docs` (OpenAPI JSON) and `/api/docs/ui` (Swagger UI). With security on, `/api/docs` needs a token and `/actuator` (except health) an admin token or `DRISHTI_METRICS_TOKEN`. |

### 7.2 Logs

Both programs log to standard output. The server logs each plugin it starts (`source plugin started: …`), plugins left idle (`…
installed but not configured …`), failures with stack traces, the identity database it opened (`identity database ready: …`), a lake rebuilt
while it was stopped (`The lake was rebuilt while the server was stopped …`), and every 5xx answer (`request failed: …`). Raise the
level for Drishti's packages with Spring's usual environment form:

```bash
LOGGING_LEVEL_COM_ASH_DRISHTI=DEBUG java -jar lib/drishti-server-*-exec.jar
```

The console runs Uvicorn with access logs off (`access_log=False` in `run_drishti_web.py`). To debug the server from the IDE: [IDE_GUIDE.md › Debug the server](IDE_GUIDE.md#35-debug-the-server-intellij).

### 7.3 Debugging a live view

1. Does the view say **Live** in the top bar? A picked business date is static: no stream is opened. On the demo lakes with the demo
   source off nothing ticks: start with `DRISHTI_DEMO_ENABLED=true` and open a live sample (a curve, an FX spot,
   [the demo plugin's README](../../docs/connectors/types/demo/README.md)).
2. `provenance.live` in the view JSON must be `true`; only live sources (`SourceCapabilities.live`) tick.
3. Watch the server stream directly; you should see an `event:view` and then `event:frame` lines:

   ```bash
   curl -sN localhost:18480/api/v1/views/ir-curve/CRV-USD-BASIS/stream -H "Authorization: Bearer $DRISHTI_TOKEN" | head -c 600
   ```

4. There should be exactly one `/api/channel?s=…` request for the whole browser, staying open: in the network panel of the SharedWorker
   (`chrome://inspect/#workers`), or of the leader tab when there is no SharedWorker. `Drishti.Channel.transport()` in a tab's console
   says which (`shared-worker`, `leader`, `follower`).
5. If ticks arrive but the page does not change, check the browser console for errors in `drishti_live.js`.

For a live BI visual: its chip says **Live**, **Listening** (following, nothing has changed: a daily lake) or why it was refused; the
server's `GET /api/v1/bi/mq/stream` sends `answer` and `status` events (section 4.5).

## 8. Common pitfalls

1. **Starlette cancel scopes in streaming responses.** In `drishti-console/routes/api_routes.py`, upstream work for `/api/channel` runs
   in tasks created with a **fresh** `contextvars.Context` (`detached()`), carrying only the business date and "known at". A task started
   from the request's context inherits Starlette's (anyio's) cancel scope, which, once the request has ended, cancels every `await` in it
   for good: clean-up never completes, the console's connections to the server stay open, the pool runs out, and the UI freezes. End
   streams by **closing the upstream response**, never by cancelling a task that is reading it. Follow the same pattern in any new
   streaming route.
2. **Stale scripts after a change.** `ASSET_V` (in `drishti-console/core/app.py`) is `ASSET_VERSION` plus a hash of the names, sizes and
   modification times of `web/static/js/*` and `web/static/css/*`, computed **once at start-up**. Restart the console after editing
   scripts or styles, or browsers keep the cached file. Files you add elsewhere (images, vendor upgrades) are not fingerprinted; change
   their name or bump `ASSET_VERSION`.
3. **Editing generated files.** Generated `pack.yaml`, Sutras, samples, guides, test data and `help.yaml` are overwritten by the next
   generator run, and the drill's `--check` rejects a hand edit. The packs' generated guides copy their header from the first 15
   lines of `docs/guides/RACHANA_REFERENCE.md` (`tools/packgen/<domain>/make_docs.py`), so editing that document's header makes them
   stale too.
4. **Sutras in documentation are compiled.** `DocumentedSutrasTest` parses every ```` ```yaml ```` block whose first line after any
   comments is `rachana:` in `docs/`, `drishti-console/web/guides/` and pack guides, and compiles its expressions. Such a block must be a
   complete, valid Sutra. A fragment (a panel, a strip) is a `yaml` block without `rachana:`; a block that is deliberately abridged
   contains `…` and is skipped.
5. **Environment variables leak into tests.** See [§2.2](#22-maven-commands): unset `DRISHTI_*` before running Maven.
6. **A page that is public by accident.** New console paths must be added to `PROTECTED` in `drishti-console/core/app.py`. `/t` and `/s`
   are matched exactly (they are prefixes of public paths such as `/static`); the rest by prefix.
7. **Inline code under the CSP.** `onclick=`, `<script>…</script>` and `style="…"` are blocked by the browser and rejected by
   `test_assets_policy.py`. Use a script file and `data-*` attributes.
8. **A plugin that starts by surprise.** Plugins are enabled by default when they are on the class path. Disable them in
   `application.yaml` until configured, or throw `PluginNotConfigured` from `start`.
9. **`synchronized` around I/O** pins a virtual thread to its carrier. Use `ReentrantLock` (see
   [§3.5](#35-object-oriented-concurrent-and-configuration-driven)).
10. **Adding a record component** to a `@ConfigurationProperties` record breaks every direct constructor call in tests; a record with two
    constructors needs `@ConstructorBinding` on the canonical one.
11. **SQLite hides schema mismatches.** Hibernate validates only on PostgreSQL. Run the identity contract on PostgreSQL (Docker) after
    changing an entity or a schema file.
12. **Packs that clash.** Two unrelated packs defining the same mnemonic, role, route or connector stop the server. The `finance` example
    pack and the `market_data` pack both define `CRV`; never enable them together.
13. **Layouts that do not change.** The layout cache is keyed by the Sutra object, kind and data shape; a hot reload clears it. If you
    changed inference code or semantic hints instead, restart, or purge the engine cache from *Admin → Caches*.
14. **A test that reads the repository** (`DocumentedSutrasTest`, `ImperfectDataTest`, the `drishti-it` rules) resolves paths relative
    to its module (`../docs`, `../config/packs`). Run Maven from the repository root.
15. **A hidden file or folder.** Drishti makes none, in the repository or at run time: a person must be able to see what is where. Name a
    new file or folder with a visible name (`history/`, `generated/`, `drishti-temp-folder.txt`, a temp file `name-xxxx.tmp`, never
    `.history`). Everything the server, the console and the tools write goes under the data folder (`DRISHTI_DATA_DIR`, default
    `./data`), never the repository root. When a name changes, the old name is not read: nothing is renamed at start. `tools/test_no_hidden_names.py` fails on a new hidden name or a tracked
    one.
16. **camelCase in a pack.** The shipped packs' documents, Sutras, BI files, samples and test data are UPPER_SNAKE (`ECONOMY_ID`,
    `GDP_USD_BN`, `GROWTH_PATH[].GROWTH`). A Sutra path, a DEL measure or a search written in camelCase finds nothing (a search
    says `DRS-4004 no economy has a field …; did you mean …`). The example packs under `examples/packs` are camelCase; do not copy their names.
17. **A test that signals the user's server.** `lake demo` and `lake build --signal` talk to `DRISHTI_SERVER`, default
    `http://localhost:18480`. A test or script must pass its own `--server` (or `--no-signal`) and its own data folder.

### 8.1 Why these few names start with a dot

Only names an external tool looks for by exactly that name keep the dot:

| Name | Why |
|---|---|
| `.gitignore`, `.gitattributes`, `.git/` | Git |
| `.dockerignore` | Docker |
| `.editorconfig` | editors |
| `.java-version` | version managers (jenv, SDKMAN) |
| `.mvn/` | the Maven wrapper |
| `.github/` | GitHub |
| `.idea/` | your own IDE settings (git-ignored, never committed; the launchers are in `run-configs/`: [IDE_GUIDE.md](IDE_GUIDE.md)) |
| `.claude/` | Claude Code |
| `_rels/.rels` | the Excel file format (OOXML) names it so: a workbook template's package relationships (the Capacity and Playground templates) |

Everything else is visible. The user's own `<user cache folder>/drishti*` (downloads of the fetch tools) follows the operating system's convention
and is outside the repository.

## 9. Releasing

Releases are numbered `MAJOR.MINOR.PATCH` and tagged `vX.Y.Z` on `main` (`git tag` lists `v1.0.0` …). The last `Release X.Y.Z` commit
(`git show`) shows every file a bump touches.

1. **Start clean on `develop`** with everything for the release merged and drilled.
2. **Bump the version in one place.** The product version lives in `.mvn/maven.config` (one line, `-Drevision=<version>`) and nowhere else. Every pom takes it as `${revision}` (the flatten plugin writes the real number into an
   installed pom), the console's asset version, the tools, the image tags (`export DRISHTI_VERSION=$(python3 tools/version.py)`) and the
   release check read it, and the UI asks the server (`/api/v1/about`). `python3 tools/version.py` prints it, `--tag` prints the tag
   (an increment such as `i5` is tagged with an underscore, `.i_5`). The guard test `drishti-console/tests/test_one_version.py` fails when any other file carries a
   product version (a jar name, an image tag, a pom version). Documents write `<version>`. Leave historical entries (old changelog
   sections) alone.
3. **Write the release text.** Add a section at the top of `CHANGELOG.md` (`## X.Y.Z — <headline> (<date>)`, then what changed,
   grouped, with the settings and endpoints involved) and of `RELEASE_NOTES.md` (`# Drishti X.Y.Z — release notes`, a short, user-facing
   summary; the previous release's heading becomes `# Previous release: Drishti …`). Add upgrade notes when the identity schema,
   configuration keys, on-disk formats or pack attribute names change.
4. **Verify locally on a fresh clone.** Clone, build the jar, `lake demo`, start the server and the console as
   [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine) says, and follow the tutorials; `curl -s localhost:18480/api/v1/about` reports the
   `version`.
5. **Commit** as `Release X.Y.Z` on `develop`.
6. **Drill:** `tools/drill.sh`. Nothing reaches `main` unless the whole build, every test, the console tests, the header check and the
   generator checks pass.
7. **Tag `main`** with an annotated tag and push it:

   ```bash
   TAG=$(python3 tools/version.py --tag)          # the tag of the version file
   git tag -a "$TAG" -m "Drishti <version>: <headline>" main
   python3 tools/version.py --check "$TAG"        # fails when the tag is not the version file's
   git push origin "$TAG"
   ```

8. **Images (optional):** `docker build -f deploy/docker/server.Dockerfile -t drishti-server:$(python3 tools/version.py) .` and
   `docker build -f deploy/docker/console.Dockerfile -t drishti-console:$(python3 tools/version.py) .` from the repository root, after building the jar.
   [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md) covers deployment and upgrades.

## 10. Connectors: choosing, combining and writing one

This chapter is for the person who connects Drishti to data: choosing among the eighteen connectors that ship (six built in, twelve plugins), combining
and operating them, and, when none fits, writing a new one. The exact settings, data layouts, health texts and limits of each
connector live in its README (`plugins/drishti-plugin-<name>/README.md`; the built-in types in `docs/connectors/types/<type>/README.md`),
and this chapter links there instead of repeating them. Named connectors are **files**, one YAML file per connector in
`config/connectors/`: the folder, the format, live reload and the Admin page are in [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors).

| If you want to… | Go to |
|---|---|
| understand the words (entity, kind, connector, route, dated, live) and how a read picks a connector | [Concepts in plain words](#101-concepts-in-plain-words) |
| pick a connector for your data | [Which connector should I use?](#103-which-connector-should-i-use) |
| see each shipped connector in one screen, with a minimal configuration | [The shipped connectors](DATA_GUIDE.md#82-which-connector) |
| write your own connector | [The SourcePlugin SPI](#105-the-sourceplugin-spi) and [A worked example](#1013-a-worked-example-the-dayfolder-plugin) |
| run several connectors together, check them, fix them | [Combining connectors](DATA_GUIDE.md#84-combining-connectors), [Operating connectors](DATA_GUIDE.md#912-health-and-problems) (health, caches, disk state, timeouts and capacity), [Troubleshooting](OPERATIONS_GUIDE.md#216-connectors) |

### 10.1 Concepts in plain words

#### Entities, kinds and documents

Everything Drishti shows is an **entity**: an economy, a jurisdiction, a curve, a headline. Each entity has a
**kind** (`economy`, `jurisdiction`, [`ir-curve`](../contracts/packs/market_data.md#example-market_data-ir-curve) ([contract](../contracts/packs/market_data.md#crv-interest-rate-curve-ir-curve))) and an **id** (`ECON-ABW`, `JUR-ABW`). The data behind an
entity is one **document**: a JSON object, as your system holds it. Drishti lays the document out on screen by
itself (and with a Sutra, if a pack ships one for the kind), so you do not reshape your data for Drishti; you only
tell Drishti where to find it.

A user opens an entity by typing `<MNEMONIC> <ID> <GO>` in the terminal, for example `ECON ECON-ABW <GO>`. The mnemonic
(`ECON`) comes from a pack and stands for a kind (`economy`). A connector can serve any kind, but a user can only type a
kind that some enabled pack gives a mnemonic (or an id pattern) to; through the API any kind can be read
(`GET /api/v1/views/{kind}/{id}`).

#### Plugin, connector, connector file, route

| Word | What it is | Example |
|---|---|---|
| **plugin** | a piece of software that knows how to talk to one *type* of store | `jdbc` talks to databases, `kafka` to Kafka |
| **connector** | one plugin pointed at one *particular* store, with a name and its own settings | `desk-db`: the `jdbc` plugin, pointed at `jdbc:postgresql://db.example.com/desk` |
| **connector file** | one YAML file, `config/connectors/<name>.yaml`; the file name is the connector's name. Connectors belong to the site, not to a pack ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)) | `config/connectors/macro-store.yaml` (Delta Lake) |
| **pack template** | what a pack suggests for a connector it names (its `pack.yaml` `connectors:` mapping); it runs as shipped, read in place and merged in memory with the site's override | the world-economy pack's template for `macro-store` (Delta Lake) |
| **site connector** | a connector file no pack suggests | anything you add yourself |
| **route** | "for this kind, ask this connector first" | `economy: macro-store` |
| **default route** | the connector asked second, for every kind | `demo` (the sample data), as shipped |

A plugin can also run **as itself**, without a connector name, under `drishti.sources.plugins.<plugin>`. That is how
the shipped `demo` and `file` run. It is fine for one store; for anything more, use named connectors: you can run the
same plugin several times, each connector shows under its own name in health, and documents say which connector they
came from.

#### Dated and undated; snapshot and effective

A **dated** connector keeps history: ask it for 29 September and it answers with the data for 29 September. Delta
Lake (Delta, Iceberg, PostgreSQL), Aerospike, dated folders on disk or in S3, and the public feeds are dated. An
**undated** connector only knows "now": a REST service, a Kafka topic, a message queue.

Dated stores keep each kind in one of two ways:

| Mode | Stored | A read for a date returns |
|---|---|---|
| `snapshot` (the default) | every entity, in full, for every business date | the newest date on or before the one asked, but no older than `lookback-days` (10); an entity missing from that date is gone |
| `effective` | a row only when the entity changes (reference data: issuers, classifications) | each entity's last row on or before the date, however old |

#### Live and picked dates

The top bar of the console has a business date. By default it shows **Live** (the current business date, latest
version): views can tick as new data arrives. When a user picks an earlier date, or the current date explicitly, the
view is a **static snapshot** for that date. API callers choose the same way with `X-Drishti-As-Of: 2026-09-29` or
`?asOf=2026-09-29`; `X-Drishti-Known-At` / `?knownAt=` asks for the data *as it was known* at an instant (before
later corrections; Delta Lake and Iceberg only: other dated connectors refuse it with `DRS-1007`).

A **live** connector pushes changes to open views (Kafka, ActiveMQ, RabbitMQ, and the demo samples). The others are
read when a view opens.

#### How a request picks a connector

This is the single most useful thing to understand. For a read of `<kind>/<id>`, Drishti
(`SourceRouter` in `drishti-engine`) makes a list of candidates:

1. the kind's **route**, if it names a running connector that serves the kind;
2. the **default route** (`demo`), if it serves the kind;
3. **every other** running connector that serves the kind, **in the order they were registered** (a connector keeps its place in the order when its file changes or it is restarted). A connector with no `kinds` list serves *every* kind
   (the shipped `demo` and `file` do; so does a Kafka or message-queue connector before its first message, unless you
   give it `kinds`).

Then it re-orders the list, keeping the order inside each group:

- **For a picked date:** dated connectors first, then undated ones. History comes from history.
- **For Live:** live connectors first, and among them a real stream before the default route's samples; then the
  rest.

Drishti asks the candidates one by one. A connector that does not hold the entity says so and the next is asked. The
first that holds it answers. A connector that **holds the date** is authoritative for it: an entity it does not list
for that date is not held, and the connectors behind it are not asked (`DRS-1001 recent-files holds economy for
2026-09-29 and does not list economy/ECON-AFG`). A recent store that dropped an economy is not overruled by the lake
behind it, and the view agrees with a search of the same date. Only a date the connector does not hold passes on (a
recent store of the last weeks in front of years in a lake). Which connectors can tell: the file connector over dated
JSON-lines snapshots (a date is held when a day's file serves it, within `lookback-days`); others cannot tell, and
an entity they do not hold passes to the next (see [`coverage`](#coveragekind-asof-which-dates-you-hold) in the SPI). A connector
that **fails** (the database is down, the service answers 500, a file or
table it holds cannot be read, a store it has not reached yet so it cannot tell what it holds) stops the read with
`DRS-1003 <connector> failed reading <kind>/<id>`: Drishti does not silently show you another store's data instead.
When the connector says what to do (a Delta date in a codec its engine does not read), the error says so too
(`…: economy 2026-09-30 cannot be read: …; rewrite the date with Snappy or ZSTD …`). The whole read must finish
within `drishti.sources.fetch-timeout` (10 s) or it ends with `DRS-1004`. If nobody holds the entity the answer is
`DRS-1001`; if no connector serves the kind at all, `DRS-1002` (rare, because `demo` and `file` serve every kind).
A read *as known at* an instant (`knownAt`) is only put to connectors that keep earlier versions (Delta Lake,
Iceberg). A dated connector without them that may hold the date stops the read with `DRS-1007` (400) naming it
(`recent-files keeps no earlier versions, so a read 'as known at' an instant cannot be answered from it …`), rather
than showing today's data as if it were what was known then; one that does not hold the date is passed over.
Undated connectors have one version and are read as usual (the view says the data is current).

Live updates follow the read: the ticks come from the first live connector that holds the entity, in the same order
(a real stream before the samples). So if an economy comes from Kafka, it ticks from Kafka.

Search (the type-ahead under the command line) asks every connector that supports search and merges the hits.
A structured search (`TRD where …`) lists the kind the same way and reads what it lists, in read order up to the
first connector that holds the date (the ones behind it are not listed, as they are not read); a connector that fails, does
not answer within the search budget, says its list of the kind is incomplete (a table it could not index), or cannot
answer a *known at* search, makes the answer `partial: true` and is named in it with why (`failed`), so a failure
never reads as "nothing matched".
Reverse lookups (what refers to this entity) ask every connector that supports them.

**A real example.** On a server running the world-economy pack with its Delta Lake and the demo samples on, the same economy is read three ways:

```bash
B=http://localhost:18480/api/v1
curl -s $B/entities/economy/ECON-ABW/raw | jq -c .provenance
curl -s "$B/entities/economy/ECON-ABW/raw?asOf=2026-09-29" | jq -c .provenance
curl -s "$B/entities/economy/ECON-ABW/raw?asOf=2026-08-01" | jq -c .provenance
```

- **Live**: the demo samples are live, so they go first; the provenance names the sample's own source.
- **A picked date the lake holds**: dated sources go first, so the lake connector (`macro-store`) answers, and the provenance carries its `businessDate`.
- **A date before the lake's first**: the lake does not hold it and the undated samples answer. The console says so above the view:
  *No data held for 2026-08-01: the current data of <source>, a source that keeps no dates*

#### Where configuration goes

A connector is configured by **one file**, `config/connectors/<name>.yaml`, edited in your editor, in **Admin → Connectors**, or with
`drishti.py connector apply`, and applied to the running server without a restart. A pack does not carry connection settings: it **names** the connectors it
reads through (`connectors: [macro-store]` and `routes:` in its `pack.yaml`) and may **suggest** a template for each. Precedence, highest first
(the layers and the rules are in [DATA_GUIDE.md section 9](DATA_GUIDE.md#connector-layers)):

| Source | Role |
|---|---|
| environment variables, and `drishti.sources.connectors.*` in `application.yaml` / `application.local.yaml` (**deprecated**) | override a file setting by setting until you move them to the file; a warning names the file to write |
| the Admin override (a row of `drishti_override`) | what an administrator saved in Admin → Connectors: only the keys that differ, merged over the layers below in memory |
| `config/connectors/<name>.yaml` | the site's file: an override of a template (only the keys it changes) or a whole site connector; the server never writes it |
| the pack's template (the `connectors:` mapping in `pack.yaml`) | the pack's suggestion, read in place; it runs as shipped until a file or an override changes a key |

A file with no template of that name is a new site connector. A connector file holds `plugin`, `enabled`, `kinds`, `description` and `settings`; nesting under
`settings` is flattened to dotted keys. Values like `${DRISHTI_DELTA_ROOT:${lake.data.dir:${drishti.data.dir}}/delta/demo}` are placeholders: the environment variable if set, else the default
after the colon. A **credential** setting (`password`, `secret…`, `token`, `api-key`, `access-key`, `private-key`, `credential`) may only be an `${ENV_VAR}` or a
`file:/path` reference ([DATA_GUIDE.md section 9, Credentials and TLS](DATA_GUIDE.md#95-credentials-and-tls)). The server's own settings (`drishti.sources.fetch-timeout`,
`routes`, `plugins.<plugin>`) stay in `application.yaml` and `application.local.yaml`.

### 10.2 Several connectors of one plugin: unions and stores in turn

A connector is a *named instance* of a plugin, one file in `config/connectors/<name>.yaml` (the file name is its name;
[DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)). You may run as many instances of a plugin as you like; each has its own
settings, its own `source-name` (shown in provenance), its own entry in Admin → Health and in `GET /api/v1/sources`, and its own cache.

**Several slices of one kind: a union.** A site may read one kind from several tables: for example three `delta` connectors, each
reading its own table of the kind `economy` and each marked `union: "true"`. A union serves one kind **together**: a read of one id asks all
three (ids are unique across them), a search or a type-ahead merges their hits, labelled by source, and a BI table over the kind reads
the three tables as one (`source.SourceRouter`, `analytics.host.query.SourceGateway.plugins`; tests: `UnionConnectorsTest`, `UnionTableTest`).
`drishti.py connector test <name>` reads each connector and lists its kinds, business dates and rows; `GET /api/v1/sources` lists each
as its own source. Adding a fourth slice is one more file with `union: "true"` and its own table; no pack changes.

**Several stores of one kind, asked in turn.** Without `union`, instances serving one kind are asked one after another and the first
that holds the entity answers. Two `file` connectors split by age, with the kind's `routes:` entry deciding which is asked first:

```yaml
# config/connectors/recent-files.yaml: the last weeks, written nightly by an export job
plugin: file
kinds: [economy]
settings:
  root: ${FEEDS_RECENT:./data/feeds/recent}
  domain: economics
  lookback-days: 10
  rescan-seconds: 30
  source-name: recent-feed
  stale-after: 2d
```

```yaml
# config/connectors/archive-files.yaml: older months, a different folder
plugin: file
kinds: [economy]
settings:
  root: ${FEEDS_ARCHIVE:./data/feeds/archive}
  domain: economics
  lookback-days: 400
  rescan-seconds: 300
  source-name: archive-feed
```

with `drishti.sources.routes.economy: recent-files` in the site configuration (or a pack's `routes:`). Other plugins follow the same
shape: a Delta connector on S3 (`root: s3a://…`, `s3.endpoint`, `s3.access-key: ${LAKE_ACCESS_KEY}`), a PostgreSQL lake (`plugin: postgres`, `lake: orders`) or a JDBC connector in query mode
(`url`, `user`, `password: ${PG_PASSWORD}`, `query.<kind>` and `ids.<kind>` SQL), a Kafka
connector in `mode: ticks` (it only pushes changes to open views; the documents come from the dated stores) or `mode: state`.

Which of them answers a read is decided as in [How a request picks a connector](#how-a-request-picks-a-connector):
a store that holds the date is authoritative for it, so keep the dated stores of one kind **disjoint by date**: here `recent-files`
holds the last 10 days, `archive-files` anything older. Give a `file` or `kafka` instance a `kinds:` list: without one it serves
every kind.

What a server answered with the two file connectors above,
with the files `feeds/recent/economics/2026-10-01/economy.jsonl` (`ECON-ABW`) and
`feeds/archive/economics/2026-06-30/economy.jsonl` (`ECON-AFG`):

```
GET /api/v1/entities/economy/ECON-ABW/raw?asOf=2026-10-01  -> 200, "source":"recent-feed"
GET /api/v1/entities/economy/ECON-AFG/raw?asOf=2026-06-30  -> 200, "source":"archive-feed"   (recent-files does not hold that date)
GET /api/v1/entities/economy/ECON-AFG/raw?asOf=2026-10-01  -> 404 DRS-1001 recent-files holds economy for 2026-10-01 and does not list economy/ECON-AFG
```

**What happens when an external system is not there.** The server **starts** (`/actuator/health` is `UP`); `GET /api/v1/admin/health`
says `DEGRADED` and each connector's health is its own: a local folder or lake reads `UP`, a missing lake folder `DOWN: cannot reach
<root>/<domain> (engine: native)`, a JDBC connector `DOWN: <driver message> (reconnecting)` until the database returns, a Kafka
connector `UP` with no data (its consumer retries), and a connector that cannot even start (a Delta lake on an unreachable S3
endpoint) is listed under `failedToStart` and retried by itself ([DATA_GUIDE.md section 9, retries](DATA_GUIDE.md#a-connector-that-fails-to-start-or-loses-its-connection-is-retried)).
One `DOWN` connector does not take the others with it.

A connector is a file of its own, never a block of a site configuration file
([DATA_GUIDE.md section 9, section 9.11](DATA_GUIDE.md#911-where-connectors-are-defined)).

### 10.3 Which connector should I use?

Whichever you choose, it is configured as a connector file (`config/connectors/<name>.yaml`), and every document in the list below ends with an
"As a connector file" section holding a complete example. Ready-made files for the databases, caches and lakes are in
[`config/connectors.examples/`](../../config/connectors.examples).

#### By situation

| Your data is… | Use | Why | Watch out for |
|---|---|---|---|
| JSON or CSV files dropped in a folder by a nightly job | [`file`](DATA_GUIDE.md#82-which-connector) | no infrastructure; one folder per business date gives history | search sees new files after `rescan-seconds`; no live updates |
| behind an in-house HTTP/JSON API, one entity per GET | [`rest`](DATA_GUIDE.md#82-which-connector) | uses the API the owning system already has | undated, no search, no reverse lookups; every view is a request to that service |
| in an existing database schema | [`jdbc` query mode](DATA_GUIDE.md#82-which-connector) | one SQL statement per kind; your tables stay as they are | no search or reverse lookups; you write the SQL for dates |
| loaded by you into PostgreSQL for Drishti | [`postgres` lake](stores/postgresql.md) | one table per table of a schema, dated, loaded by the Lake loader | you run the load; size the database |
| in a data lake (Delta Lake on disk, S3, MinIO) | [`delta`](DATA_GUIDE.md#82-which-connector) | the shipped default; years of history, *known at* time travel, search, reverse lookups, no Spark | partitions by `business_date`; keep it bounded with `drishti.py lake maintain` |
| in Aerospike | [`aerospike`](stores/aerospike.md) | key reads of an Aerospike lake, recent days beside Delta for the years; retention is the lake's row retention | the lake file's promoted columns |
| on Kafka topics (latest state per entity) | [`kafka`](DATA_GUIDE.md#82-which-connector) | live views that tick; the topic is the state | undated: pair it with a lake for history |
| on ActiveMQ queues or topics | [`activemq`](DATA_GUIDE.md#82-which-connector) | live; the connector keeps the latest document per entity on local disk | a queue delivers once: the local state store is the only copy |
| on RabbitMQ queues | [`rabbitmq`](DATA_GUIDE.md#82-which-connector) | as ActiveMQ, AMQP 0-9-1 | as ActiveMQ |
| JSON objects in a bucket (S3, MinIO, Ceph) | [`s3`](DATA_GUIDE.md#82-which-connector) | the `file` layout in object storage, dated by folder | cost of listing large buckets; reads cached `cache-seconds` |
| a total or summary of another kind (a region's total from its economies) | `derived` ([BUILD_GUIDE.md](BUILD_GUIDE.md)) | computed by the server from the other kind, through whichever connectors serve it | reads every member once per `refresh`; keep `max-scan` above the member count |
| public rates and FX | [`feed`](DATA_GUIDE.md#82-which-connector) | NY Fed SOFR, ECB €STR and FX, US Treasury curve, FRED; switched on by one variable each | needs internet (or a mirror); FRED needs a free key |
| headlines about a named entity, computed on demand | [`news`](DATA_GUIDE.md#82-which-connector) | Google News RSS, filtered, de-duplicated and cached per name; nothing stored | needs internet; names leave the network; off by default |
| a quote and price history for a ticker, computed on demand | [`yfinance`](DATA_GUIDE.md#82-which-connector) | Yahoo Finance's unofficial chart endpoint; samples and internal demos only | needs internet; unofficial and restricted; off by default |

#### What each connector can do

| Connector | History (picked dates) | Live ticks | Search | Reverse lookups | Long-lived connection | Local disk |
|---|---|---|---|---|---|---|
| `demo` | no | yes | yes | yes | — | — |
| `file` | yes, by folder | no | yes | yes (JSON lines) | — | — |
| `rest` | no | no | no | no | — | — |
| `news`, `yfinance` | no (computed now) | no | only names or symbols already asked for | no | — | a bounded in-memory cache |
| `jdbc` query mode | when a query uses `:asOf` | no | no | no | a small pool | — |
| `postgres` lake | yes (`snapshot`/`effective`) | no | yes | yes | the lake's pool | — |
| `delta` | yes (`snapshot`/`effective`, *known at*) | no | yes | yes | — | read cache in memory |
| `aerospike` | yes (`snapshot`/`effective`) | no | yes | yes, from promoted bins (`reverse-index`) | cluster client | promoted bins cached in memory |
| `iceberg` | yes (`snapshot`/`effective`, *known at*) | no | yes | yes, from promoted columns | — | read cache in memory |
| `duckdb` | yes (`snapshot`/`effective`) | no | yes | yes, from promoted columns | — (the file is read in-process) | the DuckDB file; a day's promoted columns cached in memory |
| `mongodb` | yes (`snapshot`/`effective`) | no | yes | yes, from promoted fields (`reverse-index`) | driver pool | promoted fields cached in memory |
| `redis` | recent days (`snapshot`/`effective`) | yes (`<domain>:changes`) | yes | yes, from promoted columns | Lettuce connection | everything in Redis memory |
| `kafka` | no | yes | yes (`state` mode) | no | consumer | optional disk cache |
| `activemq`, `rabbitmq` | no | yes | yes | no | broker connection | state store (required) |
| `s3` | yes, by folder | no | yes | no | — | — |
| `feed` | yes, recent history | no | yes | no | — | — |
| `derived` | yes, wherever its members have it | no | yes | no | — | computations cached per date |

**For BI datasets** the `delta`, `postgres`, `duckdb` and `file` connectors implement `scan` over their promoted columns, and `duckdb` and `postgres` expose a `sqlTarget` for `direct` tables
([Bulk reads for BI](#bulk-reads-for-bi-scan-and-sqltarget)); every other connector is read record by record, with a warning that a large table will be slow.

**Rules of thumb.**

- **History lives in a dated store; "now" can live in a stream.** The shipped packs do this: a Delta Lake
  connector per pack, and a Kafka connector where a pack reads a live stream (off until switched on). See
  [Combining connectors](DATA_GUIDE.md#84-combining-connectors).
- **Reverse lookups** (the *Linked entities* panel, impact analysis with F8) need a connector that indexes references:
  Delta Lake, a PostgreSQL lake, Aerospike, or the demo samples.
- **Cost.** `rest` and `jdbc` query mode put one request on your system per view opened (plus linked entities).
  Delta Lake, S3 and Aerospike read from storage Drishti does not load. Kafka, ActiveMQ and RabbitMQ read everything
  that arrives, whether or not anyone is looking.

### 10.4 Before you start: the common steps

Every chapter below uses the same few commands. They are collected here once.

**1. Build once** (from the repository root; see [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine) for Java 25 and the
Python you run Drishti with, its libraries from `setup`):

```bash
./mvnw -q package -DskipTests
```

**2. Choose the packs.** A pack gives your kinds their mnemonics and its connectors. The examples use the shipped
packs:

```bash
export DRISHTI_PACKS=world-economy,market_data
```

**3. Put each connector in a file in `config/connectors/`**, in the folder you start the server from (the repository root when developing). The file name is
the connector's name (`config/connectors/desk-db.yaml` is the connector `desk-db`); copy one of `config/connectors.examples/` or write it in **Admin → Connectors**.
The folder is created on the first write; the server writes no connector file itself. Every chapter shows the file to write:

```yaml
# config/connectors/desk-db.yaml
plugin: jdbc
kinds: [economy]
settings:
  url: ${DESK_DB_URL}
```

Routes (`kind -> connector`) are the pack's `routes:`; the server's own settings stay in `application.local.yaml` (git-ignored, imported at start through
`spring.config.import: optional:file:./application.local.yaml`, so a missing file is fine).

**4. Start the server**, then the console in a second terminal:

```bash
java -jar lib/drishti-server-*-exec.jar
python3 drishti-console/run_drishti_web.py
```

The server listens on `http://localhost:18480`, the console on `http://localhost:17480`. Configuration is read at
start, except connector files: **a change to a file in `config/connectors/` is applied to that connector within seconds; after changing `application.local.yaml`, a pack or an
environment variable, restart the server.**

**5. Check the connectors.** For anyone (security on or off):

```bash
curl -s http://localhost:18480/api/v1/sources | jq -c '.sources[] | {name, kinds, health}'
curl -s http://localhost:18480/api/v1/sources | jq '.failures'
```

For administrators (with security on, add `-H "Authorization: Bearer $TOKEN"`; see
[Minting a token for a script](INTEGRATION_GUIDE.md#minting-a-token-for-a-script)):

```bash
curl -s http://localhost:18480/api/v1/admin/health | jq '{status, summary, failedToStart}'
curl -s http://localhost:18480/api/v1/admin/health | jq '.sources[] | select(.name=="macro-store")'
```

A healthy connector looks like this (real output from a running server):

```json
{
  "name": "macro-store",
  "version": "1.0",
  "status": "UP",
  "health": "UP",
  "kinds": ["economy"],
  "live": false,
  "dated": true,
  "search": true,
  "reads": { "reads": 14, "found": 5, "notHeld": 9, "errors": 0, "lastError": null, "lastErrorAt": null,
             "lastOkAt": "2026-10-01T01:48:56.510246522Z", "p50Ms": 2.938, "p99Ms": 72.586 },
  "cache": { "timeTravel": 0, "partitions": 3, "tables": 1 }
}
```

In the console the same information is **Admin → Health** (`/admin/health`): a table of connectors (Connector,
Status, Kinds, Reads, Errors, Last error, Cache), the packs with their connectors, and anything that *failed to
start*. It refreshes every 5 seconds.

**6. Read one entity directly** to see which connector answered, before you look at the console:

```bash
curl -s http://localhost:18480/api/v1/entities/<kind>/<id>/raw | jq -c '{ref, provenance}'
```

`provenance.source` is the connector (or, for the demo samples, the sample's own source name); `businessDate` is
the date the document is for (`null` for undated connectors); `live` says whether it can tick.

### 10.5 The SourcePlugin SPI

A source plugin brings entity documents from one system into Drishti. Plugins depend only on `drishti-api` and the small `drishti-common` (no
Spring, no Jackson), so they stay small and cannot clash with the server's libraries. The interface is
`com.ash.drishtiplatform.api.SourcePlugin`; the types around it (`EntityRef`, `EntityDocument`, `AsOf`, `Provenance`,
`PluginManifest`, `SourceCapabilities`, `SourceContext`, `HitIndex`, `ColumnSet`, `DateCoverage`, `SettingSpec`, `ScanRequest`, `ArrowScan`, `SqlTarget`) are in the same
package. Only two methods are abstract beyond `manifest`/`start`/`fetch`: everything else has a default that says "I do
not do that", so a first plugin is three methods long.

**The API reference.** Every public type and member of `drishti-api` is in the Javadoc at **Help → Developer**: [`SourcePlugin`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/SourcePlugin.html), [`SourceContext`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/SourceContext.html), [`PluginManifest`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/PluginManifest.html), [`SourceCapabilities`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/SourceCapabilities.html), [`EntityDocument`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/EntityDocument.html), [`AsOf`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/AsOf.html), [`ScanRequest`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/ScanRequest.html), [`HitIndex`](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/HitIndex.html), the shared [TLS](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/tls/package-summary.html) and [proxy](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/proxy/package-summary.html) modules and the [compute engine SPI](/help/reference/latest/java/drishti-api/com/ash/drishtiplatform/api/compute/package-summary.html). The console builds it with `python3 tools/api_docs.py build --maven` (the links open the newest version built).

The main members (the Javadoc lists every one, among them the date and file inventories, vector reads, pausing a live feed and the write methods):

```java
public interface SourcePlugin extends AutoCloseable {
    PluginManifest manifest();
    void start(SourceContext context) throws Exception;
    Optional<EntityDocument> fetch(EntityRef ref) throws Exception;
    default Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception;
    default DateCoverage coverage(String kind, AsOf asOf);
    default boolean timeTravel();
    default Subscription subscribe(EntityRef ref, Consumer<EntityDocument> listener);
    default boolean pushes(EntityRef ref);
    default java.time.Instant lastUpdate();
    default Optional<String> dataVersion(String kind);
    default Optional<String> dataVersion(String kind, LocalDate date);
    default Optional<String> tableIdentity(String kind);
    default java.util.Set<String> columnar(String kind);
    default Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) throws Exception;
    default boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) throws Exception;
    default Optional<ArrowScan> scan(ScanRequest request) throws Exception;
    default HistoryRead history(HistoryRequest request) throws Exception;
    default Optional<NavigableSet<LocalDate>> days(EntityRef ref, LocalDate from, LocalDate to);
    default Optional<SqlTarget> sqlTarget();
    default List<EntityRef> reverse(EntityRef target, String kind);
    default List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf);
    default List<EntityHit> search(String kind, String text, int limit);
    default List<EntityHit> search(String kind, String text, int limit, AsOf asOf);
    default Optional<String> listingProblem(String kind);
    default Map<String, Object> cacheStats();
    default Optional<TypeAheadIndex> typeAheadIndex();
    default Optional<PoolStats> poolStats();
    default boolean dependsOn(String kind);
    default void purgeCaches();
    default Optional<FieldNote> describeField(String kind, String field);
    default Map<LocalDate, Long> inventory(String kind, int maxDates);
    default Health health();
    default void close();
    default List<SettingSpec> settingSpecs();
}
```

#### The vocabulary

| Type | What it is |
|---|---|
| `EntityRef(kind, id)` | the address of one entity; both parts non-blank |
| `EntityDocument(ref, data, provenance, deleted)` | a document: `data` is a `DataNode` tree (object, array, value; `get`, `at(path)`, `asText`, `asDouble`), `deleted` marks a tombstone pushed to open views |
| `Provenance(source, generation, fetchedAt, live, businessDate)` | where the document came from; the console shows it in *How this view was built* |
| `AsOf(businessDate, knownAt, live)` | which data is wanted: `AsOf.LATEST` (live, current), `AsOf.of(date)` (a picked business date), optionally `knownAt` (as known at an instant, before later corrections) |
| `EntityHit(ref, title, subtitle)` | one line of type-ahead |
| `SettingSpec(name, type, required, defaultValue, description, secret, group)` | one setting the plugin reads, as the connector form and validator see it ([`settingSpecs()`](#settingspecs-describing-your-settings)) |

#### `manifest()`: name, version, kinds, capabilities

```java
new PluginManifest("dayfolder", "1.0", kinds, new SourceCapabilities(live, reverseLookup, search, dated))
```

- `name` is the plugin's name, the value of `plugin:` in a connector. A plugin running as itself is also known by it.
- `kinds` lists the kinds served. An **empty set means any kind**: the plugin is a candidate for every read and
  answers "not held" for what it does not have. A plugin that learns its kinds from its store has an empty set until
  it has looked.
- `SourceCapabilities(live, reverseLookup, search, dated)` must be honest: the engine calls an optional method only
  when its capability is declared. `dated = true` means the plugin overrides the `AsOf` overloads and stamps
  `Provenance.businessDate`; dated sources always receive a concrete date.

#### `start(SourceContext)`: settings, JSON parser, scheduler

`SourceContext` gives a plugin everything it may use from the host:

| Method | Use |
|---|---|
| `settings()` / `setting(key, fallback)` | the connector's flat `Map<String, String>`; `setting` returns the fallback for a missing or blank value. Nested maps in a pack arrive as dotted keys, lists as comma lists. Prefix families (`query.<kind>`, `mode.<kind>`, `header.<Name>`) are read by iterating the map |
| `parseJson(InputStream)` | the host's JSON parser, so the plugin carries none: returns a `DataNode` |
| `scheduler()` | a shared `ScheduledExecutorService` for background refreshes; cancel your tasks in `close()` |
| `reader()` | reads *other* kinds through the server's routing (`list`, `read`); for connectors built on others, such as `derived`. Use it when serving reads, not inside `start` (the router is built after the plugins start). It applies no entitlements: the server redacts what it serves |

`start` runs once. If the plugin cannot run without a setting, throw `PluginNotConfigured`: the plugin is then
*installed but not configured*, stays idle and is not counted as a failure (see
[Reconnecting and failures](#1010-reconnecting-and-failures)). Any other exception fails the start and shows under
`failedToStart` in Admin → Health; the server still runs. **A store that is down at start should not fail the
start**: start a background task that retries and report `DOWN` through `health()` until it answers.

#### `fetch(ref)` and `fetch(ref, asOf)`: reading one entity

```java
Optional<EntityDocument> fetch(EntityRef ref) throws Exception;
default Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception { return fetch(ref); }
```

- Called concurrently from many virtual threads: it may block (JDBC, HTTP) but must be thread-safe.
- **Return `Optional.empty()` only when you know you do not hold the entity** (no row, no key, a date outside what you
  keep). Anything else throws: the store is down, a file is there but unreadable, a line does not parse, and also *not
  connected yet*. An empty answer for a failure would let the next store answer with its own, different data. See
  [Failure semantics](#failure-semantics).
- **Dated sources** override the second form, read the date from `asOf.businessDate()` and stamp
  `Provenance.businessDate` with the date the document is *for*, which may be earlier than the one asked (the last
  business day that has data). Undated sources need do nothing: the default ignores the date, and the view tells the
  user the data is current.
- `Provenance.source` is the name users see (take it from the `source-name` setting, defaulting to the connector's
  name). `generation` must be monotonic: higher means newer. A file's modification time, a table version, a counter
  or an ETag number all work.

#### `coverage(kind, asOf)`: which dates you hold

`DateCoverage` is `HELD`, `NOT_HELD` or `UNKNOWN` (the default). It must be cheap: no remote call. A source that
reports `HELD` for a date is **authoritative** for it: an entity it does not list is not held, the read stops with
`DRS-1001` naming the source, the sources behind it are not asked, and a structured search lists the kind only up to
it, so views and searches agree. Only a date you report `NOT_HELD` passes on to older stores. When you cannot say,
return `UNKNOWN` and the next source is asked.

#### `timeTravel()`: *known at* reads

Return `true` only if you keep earlier versions and honour `AsOf.knownAt` (Delta Lake, Iceberg). A read *as known at*
an instant is never put to a dated plugin that does not, and may hold the date: it ends with `DRS-1007` (400) naming
the source, and a search is partial.

#### `search(kind, text, limit[, asOf])` and `HitIndex`

`search` powers the type-ahead under the command line and structured searches, so it **must answer from memory**: it
runs on every keystroke. `HitIndex` is a ready-made, lock-free index: call `replaceAll(hits)` after each scan,
`add`/`remove` for single changes, and `search(kind, text, limit)` ranks ids by prefix, then by containment, then by
title. Declare `search = true` in the capabilities. The four-argument form defaults to the three-argument one.

#### `listingProblem(kind)`: an honest "partial"

If the index of a kind could not be rebuilt (a table you cannot read, a scan that failed), keep the previous index and
say so: return `Optional.of("reason")`, which must name what cannot be read **without secrets**. Structured searches
that list the kind are then marked `partial: true` with that reason, instead of looking exact. Empty means complete.

#### `columnar(kind)` and `columns(kind, paths, asOf)`: promoted fields as columns

For stores that keep a pack's promoted fields beside the document (Delta, a PostgreSQL lake, DuckDB, Redis,
MongoDB, Aerospike, Iceberg). `columnar` lists the document paths held as columns; `columns` returns every entity of
the kind on the date, column by column (`ColumnSet`: `ids`, `numbers`, `texts`, `mixed`), so searches, pick lists,
derived kinds and impact analysis read columns instead of documents. Return `Optional.empty()` when you cannot answer
as columns and documents are read instead. `columns` is only called with paths `columnar` lists. A plugin that does not
keep columns leaves both as they are.

#### `documents(kind, asOf, sink)` and `dataVersion(kind[, date])`: one pass over a day, and when it changed

`documents` hands every document of the kind on the business date to `sink`, in one pass over the store (a Delta table streams
the date's files one at a time), for connectors built from other kinds: the grouped pages of a `derived` connector read a day
this way instead of one `fetch` per member, so a million members cost one sequential read. Return `false`, having given
nothing to `sink`, when you cannot read so (the caller then reads entity by entity, up to its `max-scan`); `true` when you
read the date, even if it held nothing. Give each document as you read it; do not collect the day first.

`dataVersion` names the kind's data as the store holds it now (a Delta table's version and commit time), and the dated form
the data of one business date; empty when you cannot tell. It must be cheap: the BI store and the grouped pages ask it often
(every `version-check`, 10 s) and rebuild what they built from the data only when it changes. A source that cannot say its
version leaves the grouped pages on their `refresh` timer. `dependsOn(kind)` is true for a connector built from that kind
(the `derived` one), so a data-load signal for the kind purges it too.

#### `tableIdentity(kind)`: the same data on several servers

With Drishti*net ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)) several servers may read the same table. `tableIdentity` names where the kind's data lives so that every
server reading the same data says the same: the Delta connector gives the table's id from its log (`delta:<id>`), else its location (an object
store's address, or a local path with the machine's name, since the same path on another machine is another table). Two servers whose sources
name the same identity are *replicas* of the kind and a search asks only one; different identities are *shards* and a search asks all. Return
empty (the default) when you cannot be sure: the source is then taken as unique to its server, which is always safe (asked, and duplicates
removed by id). It must be cheap.

#### Bulk reads for BI: `scan` and `sqlTarget`

The BI engine ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)) reads **whole tables** through the same connectors, by their logical names. Two **optional** methods say how, both default to "no":

```java
default Optional<ArrowScan> scan(ScanRequest request) throws Exception      // columns of a kind over a date range, as column batches
default Optional<SqlTarget> sqlTarget()                                      // where this store's SQL tables are, for pushdown
```

* **`scan(ScanRequest)`**: `ScanRequest(kind, paths, filters, from, to, batchRows)` asks for chosen document paths (no leading `$.`), optional conjunctive filters (`EQ NE LT LE GT GE IN`), and a business-date range (`from == null`: the
  source's latest day; an undated source ignores the range). Answer `Optional.empty()` when you cannot give **every** path as a column; the engine then reads records and warns that a large table will be slow. Otherwise return an
  `ArrowScan`: call `next()` for a `ColumnBatch` (the date, the entity ids, and one array per path: `String[]` for text, `double[]` with `NaN` for an absent number, `boolean[]`) until it returns null, then `close()`; `warnings()` after the last batch lists
  anything to show. The batch types are the Arrow type model without Arrow's memory libraries; the engine writes the Parquet layer from them. **A scan returns a date's own rows only**: a snapshot source that answers a date it
  does not hold with an earlier day must skip that day, or a range would count it twice.
* **The easy way.** A source that already promotes columns implements `columnar` and `columns` (above); give `scan` in one line: `return ColumnScans.over(this, request);`. It walks the days of the range, calls your `columns`, applies the filters, cuts batches, and
  skips days that are not the date asked. The Delta, DuckDB, PostgreSQL (table mode) and file connectors do exactly this, so **what they can scan is what they promote** (`layout.<kind>.columns`); a dataset that names a column they do not promote is read from
  documents instead. They do not push filters into their own storage: the filters are applied to the column set after it is read.
* **`sqlTarget()`**: for SQL stores. A `SqlTarget` gives the `dialect()` (`duckdb`, `postgresql`), a `relation(kind)` (the table expression, the kind column, the business-date column, the id column, and a function from a document path to its quoted column or
  null) and `with(work)`, which runs work on a connection borrowed from **your** pool. The engine compiles one SELECT over the relation, values bound as parameters, and runs it there (`mode: direct` tables). The DuckDB connector (the `entities` table of its
  file) and the `postgres` connector (a PostgreSQL lake: its relation is the version's live rows, a table expression over the segments the log lists, less the rows an older load shadowed, text compared by bytes) provide it; Delta, Iceberg and files do not (their pushdown is the scan above). A connector wrapper (`ConnectorInstance`, the named connector) forwards both methods.

Test it as the engine does: [`ColumnScansTest`](../../kernel/drishti-common/src/test/java/com/ash/drishtiplatform/framework/common/support/ColumnScansTest.java) is a stub source and the range, filter, batch and refusal cases; the engine's tests read a small generated lake through a stub connector.

#### `history(request)` and `days(ref, from, to)`: one entity over business dates

`TRD 1000015 30` (history queries, [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time)) reads one entity on many business dates.

```java
default HistoryRead history(HistoryRequest request) throws Exception     // the entity on each date it holds, oldest first
default Optional<NavigableSet<LocalDate>> days(EntityRef ref, LocalDate from, LocalDate to)   // the dates it holds the entity, no document read
```

* **`HistoryRequest(ref, from, to, dates, fields, knownAt, lastDays, budget, parallelDays)`**: the dates `from`..`to` (both included);
  `dates` are the business dates of that span from the server's calendar (a plugin has no calendar; empty means every calendar day);
  `fields`, when not empty, are the top-level fields wanted (you may return whole documents); `knownAt` asks for time travel (only when
  `timeTravel()` is true); `lastDays > 0` asks for only the last N dates with data on or before `to`; `budget` is how long the whole read
  may take; `parallelDays` how many dates the default reads at once.
* **`HistoryRead(days, covered, failed)`**: `days` are `HistoryDay(date, document, versions)`, one per date the source holds the entity
  on, where the document's provenance names that date. A date answered by an **earlier** date (a snapshot lookback, an effective kind
  carrying a change forward) is not a day. `versions` is how many versions of the date the store keeps, or `null` when it cannot say
  cheaply. `covered` are the dates `coverage()` says `HELD`; the router asks the next connector of the kind only for the others (Redis in
  front of Delta). `failed` maps a date to why it could not be read (`HistoryReads.TIMED_OUT` when the budget ran out).
* **The default**, `HistoryReads.perDay`, reads date by date through `fetch(ref, asOf)`, newest first, `parallelDays` at once on
  virtual threads, and stops early for `lastDays`. When `days()` is present it reads only those dates. Every connector therefore has
  history on day one; override `history` (and `days`) only when your layout can do better: one range query, a list of the entity's
  dates, a read of promoted columns without the document.
* The contract (`DatedSourceContract`) holds the default and every fast path to the same answers, including
  `historyMatchesFetchDayByDay`: each day's document equals `fetch(ref, AsOf.of(date))`.
* `ConnectorInstance` (the named connector) forwards both methods for the kinds it serves.

#### `reverse(target, kind[, asOf])`: what refers to this entity

Returns the entities of `kind` that refer to `target` (for example the entities whose group is `NS-A`): this feeds
the *Linked entities* panel and impact analysis. Declare `reverseLookup = true`. The server asks every source that
declares it and merges the answers. The date form defaults to the undated one.

#### `subscribe(ref, listener)`, `pushes(ref)` and `lastUpdate()`: live data

A live plugin (`live = true`) returns a `Subscription` whose `close()` stops the pushes; each call to `listener` with a
new `EntityDocument` repaints open views (a document with `deleted = true` says the entity was removed). The default
throws, and is never called for a plugin that does not declare `live`. Subscriptions follow the read: they go to the
first live source that holds the entity, so ticks come from the source that answered. `pushes(ref)` returns `true` for
a plugin that pushes a kind that another source serves (a Kafka connector in `ticks` mode over a lake). `lastUpdate()`
says when new data last arrived (null when it cannot tell, as for a database read on demand): views show how old their
data is, and the connector's `stale-after` setting turns it into a warning.

#### `health()`, `cacheStats()`, `purgeCaches()`, `close()`

| Method | Contract |
|---|---|
| `health()` | a `com.ash.drishtiplatform.api.engine.Health`, the family's one shape ([LIFECYCLE.md](../architecture/LIFECYCLE.md)): `Health.up(now)`, `Health.degraded(now, reasons...)` (serving, but some data cannot be read: amber in Admin → Health, overall status `DEGRADED`) or `Health.down(now, reasons...)` (`DOWN: reason (reconnecting)`), one reason per failed check, each starting with the check's name. A field read: no I/O, no blocking, no secrets; the kernel asks it only through a bounded call (a throw or a late answer reads `DEGRADED`) |
| `cacheStats()` | a small `Map` for Admin → Caches (entry counts, sizes, hits); empty when nothing is cached |
| `purgeCaches()` | drop everything cached (memory and disk) so the next reads refill from the source of truth. Called by an admin at any time; must be safe while reads are in flight. Never purge the only copy of data (the message-queue state stores do not) |
| `close()` | stop background tasks and release connections; called at shutdown and when a connector is reloaded |

#### `describeField(kind, field)` and `inventory(kind, maxDates)`: optional explanations

Both default to "nothing to say" and are never needed for a first plugin.

- `describeField` returns a `SourcePlugin.FieldNote(means, formula, origin)` for a field of one of your kinds, which **About this page** shows in its glossary.
  A connector that computes fields (the `derived` connector) says there "sum of GDP over the economies" and the formula as configured; a store has nothing to add.
- `inventory` returns, newest business date first, the dates the source holds for a kind and how many entities each has (at most `maxDates`), or an empty map when it
  cannot say. **Admin → Packs → Data source → Test connection** shows it. It may read data, so it is never called on a request path.

#### `settingSpecs()`: describing your settings

Optional. A connector is a file whose `settings:` the plugin reads ([Configuration binding](#107-configuration-binding)), and **Admin → Connectors** generates its
form, and the validator checks the file, from a description of those settings. The plugin gives it by overriding

```java
default List<SettingSpec> settingSpecs()      // the default declares none
```

returning one `com.ash.drishtiplatform.tools.settings.SettingSpec` per setting:

```java
public record SettingSpec(String name, String type, boolean required, String defaultValue,
                          String description, boolean secret, String group)
```

| Component | Meaning |
|---|---|
| `name` | the setting key as the plugin reads it (`root`, `bootstrap-servers`). A trailing `.*` covers a whole subtree (`layout.*`, `mode.*`, `query.*`), so free-form keys the plugin reads per kind are not reported as typos |
| `type` | `string` (the default when blank), `int`, `boolean`, `duration`, `path`, `list` or `enum:a\|b\|c` |
| `required` | true when the plugin cannot start without it; the form marks it and the validator refuses a file without it |
| `defaultValue` | what the plugin uses when the setting is absent, or null; shown as the field's placeholder |
| `description` | one line, shown under the field |
| `secret` | true for a credential: the form accepts only an `${ENV_VAR}` or a `file:/path` reference for it, and the validator refuses a literal value |
| `group` | the form section (`connection`, `security`, `tuning`, `tls`, …; `general` when blank) |

```java
@Override public List<SettingSpec> settingSpecs() {
    return List.of(
        new SettingSpec("root", "path", true, null, "Folder of day files", false, "connection"),
        new SettingSpec("rescan-seconds", "int", false, "30", "How often the folder is listed", false, "tuning"),
        new SettingSpec("mode.*", "string", false, null, "Per-kind read mode (mode.<kind>)", false, "mapping"));
}
```

A setting a file carries that no spec covers is a **warning** (a likely typo), never a refusal. The shipped plugins are described in
`kernel/drishti-engine/src/main/resources/drishti/plugin-settings.yaml`, which also holds the settings every plugin shares (`source-name`, `mode.*`, `domain`,
`stale-after`) and the shared `tls.*` block; **a plugin that overrides `settingSpecs()` wins** over its entry there, and a plugin that declares nothing falls back
to that catalogue. A plugin of yours that declares nothing still works: its form then offers only the free-form **Other settings** list.

#### Failure semantics

The router asks the candidate sources one by one (see [How a request picks a connector](#how-a-request-picks-a-connector)).
What your plugin throws decides what the user sees:

| Your plugin | Result |
|---|---|
| returns `Optional.empty()` | not held here: the next source is asked |
| holds the date (`coverage` = `HELD`) and returns empty | not held, and authoritative: `DRS-1001`, no further source asked |
| throws any exception | the read ends with `DRS-1003 <connector> failed reading <kind>/<id>`; the **store order** does not matter: a failing store stops the read, and Drishti never silently shows another store's data instead |
| throws `UnreadableData(message, cause)` | as above, but the *message* is shown in the `DRS-1003` error and with the searches it makes partial. Use it when the data is there but cannot be read for a reason the reader can act on (an unsupported codec, a line that is not JSON). The message must carry no secrets: any other exception's message only reaches the log and Admin → Health |
| takes longer than `drishti.sources.fetch-timeout` | the whole read ends with `DRS-1004` |
| no source holds the entity / no source serves the kind | `DRS-1001` / `DRS-1002` |

So a plugin returns empty **only** when it knows it does not hold the entity. A plugin that learns its kinds from its
store and has not yet reached it cannot tell what it holds, so it throws until its first catalogue read succeeds (the
`jdbc`, `duckdb` and `mongodb` plugins do).

### 10.6 Registration and discovery

Drishti finds plugins with the JDK's `ServiceLoader` (`PluginDiscovery` in `drishti-engine`). Two steps:

1. Put the plugin's fully qualified class name, one per line, in
   `META-INF/services/com.ash.drishtiplatform.api.SourcePlugin` inside the jar:

   ```text
   com.ash.drishtiplatform.framework.examples.dayfolder.DayFolderSourcePlugin
   ```

   The class needs a public no-argument constructor.
2. Make the jar visible: put it in the server's **lib folder** (`drishti.lib.path`, default `<home>/lib/ext`). Every jar there
   is loaded at start into one lib class loader under the kernel's (it never replaces a kernel class); a jar added needs no rebuild,
   only a restart. A shipped plugin is a Maven dependency of `drishti-server` instead. A connector that only one module's kinds use
   ships **inside that module**: it goes with the module.

A plugin whose name no connector uses and that is not listed under `plugins` starts with empty settings, and, if it
needs one, stays idle (see below). `GET /api/v1/sources` lists the running connectors; the failures are under
`failures`.

### 10.7 Configuration binding

A plugin runs in one of two ways. **As itself**, under `drishti.sources.plugins.<plugin>`: one instance, one set of
settings. **As named connectors**, each a **file** in `config/connectors/` (`config/connectors/<name>.yaml`; the file name is the connector's name): the
same plugin several times, each with its own settings, name and, optionally, kinds. A pack names the connectors it reads through and may suggest a template for
each, which runs as shipped until the site overrides it ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)).

```yaml
# application.local.yaml: the server's own settings
drishti:
  lib:
    path: lib/ext                               # the site's jars (connectors, JDBC drivers), in one lib class loader; under the install folder (the default)
```

```yaml
# config/connectors/desk-days.yaml
plugin: dayfolder
kinds: [economy, jurisdiction]
settings: { root: ./data/days, id-field: id, mode.jurisdiction: effective }
```

and the pack that reads it routes the kind: `connectors: [desk-days]` and `routes: { economy: desk-days }` in its `pack.yaml`.

A connector file has these keys: `plugin`, `enabled` (default true), `kinds` (limits what it serves: reads, subscriptions,
reverse lookups and search for other kinds answer nothing) `description` (free text) and `settings` (nesting is flattened to dotted keys, and the plugin is handed a `Map<String,
String>`; `source-name` defaults to the connector's name, so documents say which connector they came from). A connector is defined by its file only. **The
settings of each shipped plugin, with defaults, are in that connector's own document** (the table in
[CONFIGURATION.md](../admin/CONFIGURATION.md#connector-settings-plugin-by-plugin) lists the plugin names a connector
can name); a plugin of yours documents its own.

Rules worth knowing when you write a plugin:

- **Which instances start.** Every plugin on the class path runs as itself unless `plugins.<name>.enabled` is `false`,
  *except* a plugin used by any named connector: that one runs as itself only if it is also listed under `plugins`.
  A plugin that is neither listed nor used by a connector starts with empty settings; one that needs a setting then
  throws `PluginNotConfigured` from `start`, the log says *installed but not configured*, and health does not count it
  as a failure. Do the same for your plugin when it has nothing to run with.
- **Names.** Routes, health and *How this view was built* use the connector's name. A plugin running as itself is known
  by its manifest name or its `source-name`.
- **Setting keys with dots** (`mode.economy`, `header.Authorization`) are literal keys. In a connector file write them
  flat (`mode.economy: effective`) or nested (`mode: {economy: effective}`); both arrive as the same dotted key. In a pack's `pack.yaml` template write them
  flat. Only in the deprecated `application.yaml` form does Spring drop characters other than letters, digits, `-` and `.` from map keys unless the key is
  bracketed and quoted: `"[kind.desk_orders]": order`.
- **Values are strings.** YAML numbers and booleans are converted; parse them yourself and fail with a clear message.
  Placeholders (`${DESK_ROOT:./data}`) are resolved when the connector starts, in connector files as well as in packs, so secrets stay out of
  files; a credential setting may only be a reference (`${ENV_VAR}` or `file:/path`).
- **Describe your settings.** Override [`settingSpecs()`](#settingspecs-describing-your-settings) so Admin → Connectors can generate the form for your plugin and check its files.
- **Routing order** for a kind is its route, then the `default-route`, then every other source serving it, re-ordered
  for a picked date (dated first) or Live (live first): see [How a request picks a connector](#how-a-request-picks-a-connector).

### 10.8 TLS for a connector: the shared module

A connector that connects to a server over the network gets TLS from one shared module in the plugin API,
`com.ash.drishtiplatform.tools.net` (the Drishti Tools library, reached through `com.ash.drishtiplatform.api.pluginkit.DrishtiTools`; pure JDK, no Spring, no extra dependency), so that every connector offers the
same settings, the same source forms and the same start-up messages. Operators learn the `tls.*` keys once:
[DATA_GUIDE.md section 10](DATA_GUIDE.md#10-tls-and-the-outbound-proxy). A connector that opens a TLS connection should use it instead of the JVM-wide `javax.net.ssl.*` properties.

| Class | What it is |
|---|---|
| `TlsSettings` | a record parsed from the connector's settings under a prefix (`TlsSettings.from(ctx.settings())` for `tls.`; `TlsSettings.parse(settings, "other.tls.")` for a second endpoint). Resolves `${ENV}` placeholders and `…-file` password files; its `toString` never prints a secret. |
| `TlsContexts.build(settings)` | validates everything and returns a `TlsMaterial`; throws `TlsException` (a `RuntimeException`) whose message names the setting, the file and the reason. |
| `TlsMaterial` | the result: `sslContext()`, `keyManagers()` (null when there is no client identity), `trustManagers()`, `sslParameters()` (protocols, cipher suites, and `HTTPS` endpoint identification when hostname verification is on), `socketFactory()`; the raw parts for a library that wants PEM or a key store instead (`clientKey()`, `clientChain()`, `trusted()`, `usesJvmDefaultTrust()`); `certificates()` with their expiry; `warnings()`; `annotate(health, now)`. |
| `Secrets` | `Secrets.get(settings, key)` and `Secrets.secret(settings, key)` for any setting that may hold a secret (`${ENV}` placeholders, the `-file` twin). Use it for connector-specific credentials too. |
| `PemReader` | PEM certificates and private keys (PKCS#8, encrypted PKCS#8, PKCS#1 RSA, SEC1 EC) if you need them on their own. |

**Using it in a connector** (the three steps every shipped connector follows):

```java
@Override
public void start(SourceContext ctx) {
    TlsSettings tls = TlsSettings.from(ctx.settings());
    boolean secure = tls.enabled() || ctx.setting("url", "").startsWith("https:");     // whatever your address says
    if (tls.enabled() && !secure) {
        throw new TlsException("tls.enabled is true but url is not https://");         // never a silent downgrade
    }
    this.tlsMaterial = secure ? TlsContexts.build(tls) : null;                          // fails the start with the file and the reason
    ...
}

// when you create a client:
client.sslContext(tlsMaterial.sslContext());                  // or tlsMaterial.socketFactory(), or keyManagers()/trustManagers()
socket.setSSLParameters(tlsMaterial.sslParameters());         // protocols, ciphers, the hostname check: on every SSLSocket/SSLEngine

@Override
public Health health() {
    return ConnectionNotes.up(Instant.now(), tlsMaterial);   // UP, with the reason "tls: TLS certificate … expires in 12 days …" when it does
}
```

Rules the shipped connectors follow, which a new one should too:

1. **Build at start**, so a wrong file or password stops the connector with a clear message
   instead of failing at the first connection. Build once; reuse the material for reconnections.
2. **Never downgrade.** `tls.enabled: true` against a plain address is an error.
3. **Apply `sslParameters()` to every socket or engine**, not only the context: hostname verification, protocols and
   cipher suites live there. A library that takes only an `SSLContext` and cannot take parameters needs its own
   hostname option (ActiveMQ's `socket.verifyHostName`).
4. **Do not log or show secrets**; `TlsSettings.toString()` and `TlsMaterial.warnings()` carry none.
5. **Build `health()` with `ConnectionNotes`** so an expiring certificate reaches Admin → Health.
6. **Test with generated certificates**: `drishti-testkit` has `TestPki` (a CA and certificates made at test time with the
   JDK alone, written as PEM in every key format, PKCS12 or JKS, with chosen validity), so tests need neither keytool nor
   openssl. The shipped connectors' tests (`KafkaSecureBrokerTest`, `ActiveMqTlsTest`, `RabbitMqTlsTest`) run a real
   broker in Docker with them; `TlsContextsTest` covers the module itself.
7. **Document the keys** by pointing at [DATA_GUIDE.md section 10](DATA_GUIDE.md#10-tls-and-the-outbound-proxy) and showing a complete example for your protocol.

Where a client library builds its own TLS from properties (Kafka), translate from the `TlsMaterial` raw parts: see
`KafkaSecurity` in `drishti-plugin-kafka`, which hands Kafka the PEM text it understands.

Other shapes the shipped connectors show, for a library that wants something other than an `SSLContext`:

- **The JDK `HttpClient`** (REST, feeds): `TlsHttp.material(settings, url, "base-url")` does the whole start-up rule (null for
  `http://`, a `TlsException` for `tls.*` beside a plain URL, the built material for `https://`) and `TlsHttp.apply(builder, material)`
  gives the client the context, protocols and ciphers, and honours `tls.verify-hostname: false`, which the JDK client would
  otherwise ignore.
- **A driver that loads its socket factory by class name** (PostgreSQL's `sslfactory`): register the `TlsMaterial` under a
  generated id and pass the id as the driver's factory argument (`PgSslFactory` in Drishti Lake's `lake-postgres`, the jdbc connector reaches it through `PostgresDatabase` of `lake.postgres.connect`; the postgres plugin hands its pushdown to the engine as `lake.read.SqlRelation`, which Drishti Lake gives for a PostgreSQL version); unregister on close.
- **A client that takes its own policy object** (Aerospike's `TlsPolicy`, MongoDB's `SslSettings`, Lettuce's `SslOptions`, the AWS
  SDK's `TlsTrustManagersProvider`): copy `sslContext()`, `trustManagers()`/`keyManagers()`, the protocols and the cipher suites
  from the material; see `AsConnect` (Drishti Lake's Aerospike store), `MongoTls`, `RedisTls` and `S3SourcePlugin.tlsMaterial`.
- **A library with no hook** (Hadoop's S3A has none for a private CA): say so at start when `tls.*` is set, and name the JVM
  truststore as the way out, as the Delta and Iceberg connectors do, rather than ignoring the settings.
- **The settings form** is generated for you: `TlsSettings.settingSpecs("tls.")` is what Admin -> Connectors offers, and a test
  (`SettingCatalogueTlsTest`) fails if it drifts from what `TlsSettings` reads. A plugin with `tls: true` in
  `plugin-settings.yaml` gets the section; a second endpoint lists its prefix under `tls-prefixes`.
- **Test** with `TlsFixture` in `drishti-testkit` (a CA, a server certificate for `localhost` and `127.0.0.1`, a client
  certificate, a second CA to prove refusal, PEM and PKCS12 files, and a server `SSLContext` for an in-process HTTPS server).

### 10.9 Outbound HTTP proxy: the shared module

A plugin that speaks HTTP should honour the site's forward proxy the same way every shipped one does. The settings (`proxy.url`, `proxy.username`, `proxy.password`,
`proxy.password-file`, `proxy.no-proxy`, `proxy.enabled`, or the bare `proxy: none`), the site default `drishti.http.proxy.*` and the rules are in
[DATA_GUIDE.md section 10 (proxy)](DATA_GUIDE.md#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers); the code is `com.ash.drishtiplatform.tools.net.ProxySettings` in Drishti Tools (Spring-free, like the TLS module). In `start`:

```java
ProxySettings proxy = ProxySettings.resolve(ctx.settings(), baseUrl);   // connector block, else site default, else environment, else none
HttpClient.Builder b = proxy.apply(HttpClient.newBuilder());            // selector (honours no-proxy) and Basic authenticator
...
HttpResponse<String> r = proxy.send(client, request, BodyHandlers.ofString());   // I/O errors come back in plain words (407, CONNECT refused, DNS)
...
public Health health() { return ConnectionNotes.up(Instant.now(), tlsMaterial, proxy, baseUrl, List.of()); }   // reason "via proxy host:port (connector)" or "proxy ... not used for host: no-proxy"
```

`resolve` throws `ProxyException` for a malformed block (a literal password, an `https://` proxy, a username without a password): let it fail the start with its message.
A library with its own proxy settings (the AWS SDK, Hadoop's S3A, the Iceberg REST client) is given `host()`, `port()`, `username()` and `password()` instead of
`apply` (`appliesTo(host)` and `uri()` help; `decided()` says to switch the SDK's own reading of the JVM's proxy properties off); see `S3SourcePlugin`,
`HadoopLake` and `SchemaRegistryClient`. Never print `password()`: `describe()`, `note()`, `annotate()` and `toString()` never include it. The form of **Admin -> Connectors** offers the **Proxy** section to a plugin with `proxy: true` in
`plugin-settings.yaml` (generated from `ProxySettings.settingSpecs()`, so a plugin does not list the keys itself). Test with `FakeProxy` in `drishti-testkit`: a forward
proxy on a local port that tunnels `CONNECT`, counts what passes and can demand Basic credentials.

### 10.10 Reconnecting and failures

Every connector recovers from an outage without a restart of Drishti, and starts even when its store is down. Your
plugin should too: **start must not fail because the store is down.** Keep the connection lazy or retry in the
background, answer `health()` with `Health.down(now, "… (reconnecting)")` meanwhile, and throw from `fetch` (never return empty) until
you know what you hold. How each shipped connector does it:

| Connector | How |
|---|---|
| `jdbc` | a pool of lazy slots: each opens its connection on first use and reopens it when broken; table kinds are listed in the background (every 10 s) until the database answers |
| `kafka` | the Kafka client rides out a broker outage and carries on (health `DOWN: no connection to the broker (reconnecting)` after 10 s without one); a supervisor recreates the consumer after a fatal error (backoff 1 s → 30 s) and resumes at the last applied offset (a restart of the server replays the topic from the beginning, in both modes) |
| `iceberg` | each table's snapshot is checked every `refresh-seconds`; a failed check keeps the last one, and the next succeeds by itself |
| `duckdb` | nothing to reconnect to: the file is read in-process. A missing or unopenable file shows `DOWN: no DuckDB file at …` or `DOWN: DuckDB file … not opened: …`; the file is checked every `refresh-seconds` and opened once it is there. A file replaced by a load is reopened as a new generation, and reads in flight finish on the old one |
| `mongodb` | the driver connects in the background; reads of kinds not yet catalogued answer "not held"; the next refresh fills the catalogue |
| `redis` | Lettuce reconnects by itself; the next refresh refills the catalogue and the `<domain>:changes` subscription resumes. While health says `DOWN`, reads fail at once (`fail-fast`) and a check every `recheck-ms` (1 s) resumes them as soon as Redis answers |
| `aerospike` | the client tends the cluster in the background (`failIfNotConnected` off); the next refresh refills the catalogue |
| `activemq` | the failover transport reconnects; its interruptions show in health; a supervisor rebuilds the session after any other failure |
| `rabbitmq` | a supervisor retries until the first connection succeeds; then the client's automatic recovery reconnects and re-subscribes (a consumer the broker cancels, `DOWN: consumer cancelled on <queue>`, is not re-subscribed until a restart) |
| `delta`, `file`, `rest`, `s3`, feeds, `news`, `yfinance` | nothing long-lived to lose: each call reads or connects afresh |

While a store is down its reads fail (views say which source failed) and `health` reports `DOWN: … (reconnecting)`.

**What the host adds.** A plugin that throws from `start` (other than `PluginNotConfigured`), or whose `health()` stays *down* after it was up, is retried by the
server itself with the shared backoff `drishti.retry.connectors.*` (5 s doubling to 5 min, 20 % jitter; errors no retry can fix are retried only every `max`): see
[DATA_GUIDE.md section 9](DATA_GUIDE.md#a-connector-that-fails-to-start-or-loses-its-connection-is-retried). A plugin that retries inside (HTTP calls to a service)
uses `RetryPolicy` from Drishti Tools (`tools-concurrent`) in the same shape (`RetryPolicy.of(lookup, area)`), as the `news` and `yfinance` plugins do with their `retry-*` settings.

### 10.11 Connectors that compute data on demand

A connector does not have to sit in front of a store. `fetch(ref)` is Java code, and what it returns can be **worked out when it is asked
for**: a web search, a calculation, a call to an in-house service, a join of several systems. Two shipped connectors are written this way
and are the examples to read: [`news`](../../docs/connectors/types/news/README.md) (headlines for the name in the id, from Google News RSS) and [`yfinance`](../../docs/connectors/types/yfinance/README.md) (a quote
and price history for the ticker in the id, from Yahoo Finance). Neither has a database, a Delta table or a file behind it.

The pattern, in six rules:

1. **The id is the question.** `NEWS-Federal_Reserve`, `QUOTE-AAPL`. Parse it defensively (length, characters, prefix); an id that is not
   yours, or names nothing, is `Optional.empty()`, not an error. A pack's document holds the id, and a panel reads the answer with
   `source: "link($.newsId, 'news')"`.
2. **Do nothing at `start`.** There is no entity yet, and the world may be unreachable. Read and validate the settings (fail with the
   setting's name), build the HTTP client, and return. Health is `UP` until a call fails.
3. **Bound everything.** A timeout on every call, a limit on the bytes read, a limit on the cache. The work runs on a virtual thread
   and must never run longer than its timeout.
4. **Cache what is dear to compute**, keyed by what the answer depends on (not by the id when two ids share one expensive call: `NEWS-x` and
   `NEWS-x~all` share one web call), with a TTL and a maximum size, and make concurrent callers for one key share a single call.
   Serve an older answer when a refresh fails rather than nothing, and say so in `health()`.
5. **Fail loudly, retry sensibly.** Throw from `fetch` when the work fails (never return empty, which means "not held" and would tell the
   view the entity does not exist). Repeat only what waiting can fix (connection errors, timeouts, 429, 5xx) with the shared backoff
   (`RetryPolicy` from Drishti Tools, the shape of `drishti.retry.*`), and stop at once for the rest (403, an oversized body).
6. **Treat the answer as hostile.** Parse XML with DOCTYPEs and external entities off; parse JSON for the fields you need and read the
   wrong type as missing; allow only `http` and `https` links; strip markup from text.

Show the logic in the document. The news connector returns, beside the headlines, the list of steps that chose them and how many each
dropped (`pipeline`), so a person who wonders why a headline is missing can see which step removed it.

What it costs the rest of the system: a view waits for linked entities only `drishti.graph.link-budget` (40 ms), so the first view of a
slow computed entity shows its panel as pending, and the next shows it from the cache. Raise the budget if you build pages on such
connectors ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#16-tuning)). And data that leaves the network must be said so wherever it is switched on:
both shipped connectors are `enabled: false` as shipped and name what they send in their documents and in the pack's pages.

Test it without the network: a local `com.sun.net.httpserver.HttpServer` serving canned answers (and a bad answer for every rule above:
an XXE attempt, an oversized body, a slow response, two 503s then success), and the contract of a source that is not dated. See
`FakeNewsServer` and `NewsSourcePluginTest` in `plugins/drishti-connectors` (package `plugin.news`), and `FakeYahooServer` beside them (package `plugin.yfinance`).

### 10.12 Testing with drishti-testkit

`drishti-testkit` holds the contract tests every plugin must pass: write the setup, inherit the assertions. Add it as
a test dependency (with `drishti-common` for its JSON codec).

| Class | For | You supply | It checks |
|---|---|---|---|
| `DatedSourceContract` | any dated store | `plugin()`: the started plugin over a store holding `ROWS` (one kind as `snapshot` data over three business days, another as `effective` data), with `mode.<kind> = effective` for the second; `context(settings)` builds a `SourceContext` | it is dated and serves `trade` and `counterparty`; each business date reads its own data; a snapshot kind takes the newest date on or before the one asked, an entity absent from it is gone; an effective kind carries the last change forward; reverse lookups follow the date; search finds ids; `history` gives one day per date held (snapshot lookback days and carried effective days left out), the last N days, the fields asked, `days()` agreeing with it, and each day equal to `fetch` of that date |
| `MessageSourceContract` | a message-queue connector, against a real broker | `start(Path state)`, `send(destination, id, body, deleted)` | documents and envelopes become entities; updates reach live views; deletes remove; the latest state survives a restart of Drishti; messages sent while Drishti was down arrive when it returns; search finds what arrived |
| `BrokerOutage` | a message connector's recovery | `broker(port)` (kill it by closing), `start(port, state)`, `send(port, destination, body)` | a connector started before its broker exists connects when the broker comes up, and again after the broker is killed and started on the same port |

The `file`, `jdbc`, `delta`, `iceberg`, `duckdb`, `mongodb` and `redis` plugins all extend
`DatedSourceContract` (the postgres and aerospike lakes are read by the delta plugin and share `SourceShapeParityTest`), and `activemq` and `rabbitmq` extend `MessageSourceContract` and `BrokerOutage`; the tests of
the stores that need a server run it in Docker with Testcontainers and skip where Docker is not reachable. Use Testcontainers or a
port nothing else listens on for your own store; never point a test at a service that is already running.

`DatedSourceContract.plugin()` is called more than once per test, so build the plugin once and cache it. The teaching
plugin's test is the whole recipe:

```java
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DayFolderContractTest extends DatedSourceContract {
    private SourcePlugin plugin;

    @Override
    protected synchronized SourcePlugin plugin() throws Exception {
        if (plugin == null) {
            Path folder = Files.createTempDirectory("dayfolder-contract");
            // write ROWS as <kind>/<date>.jsonl, one line per entity ...
            DayFolderSourcePlugin p = new DayFolderSourcePlugin();
            p.start(context(Map.of("root", folder.toString(), "id-field.trade", "tradeId",
                    "mode.counterparty", "effective", "rescan-seconds", "0")));   // plus the link setting the contract needs
            plugin = p;
        }
        return plugin;
    }
}
```

The contract covers the happy path. **Add your own tests for the failure semantics**, which are where plugins go wrong:
`PluginNotConfigured` without the required setting, `UnreadableData` for a bad line, `health()` going `DOWN` or
`DEGRADED` and healing, `Optional.empty()` versus a thrown exception, and discovery through `ServiceLoader`
(`DayFolderFailureTest` does each).

### 10.13 A worked example: the dayfolder plugin

`examples/connector/` is a complete, small, **dated** source plugin written for teaching. It is built and
tested with the rest of the project (`./mvnw verify`), but it is **not shipped**: the server does not depend on it,
it is not one of the connectors that ship, and it exists to be copied.

```text
examples/connector/
  pom.xml                                          depends on drishti-api (+ drishti-common and testkit for tests)
  src/main/java/.../DayFolderSourcePlugin.java     the plugin (under 300 lines)
  src/main/resources/META-INF/services/com.ash.drishtiplatform.api.SourcePlugin
  src/test/java/.../DayFolderContractTest.java     the DatedSourceContract
  src/test/java/.../DayFolderFailureTest.java      discovery, not configured, unreadable data, a failed rescan
  sample/                                          a folder you can point it at
```

**The data.** A folder `<root>/<kind>/<yyyy-MM-dd>.jsonl`, one JSON document per line:

```text
sample/trade/2026-09-29.jsonl         {"id":"T-1","book":"RATES-1","mtm":100.5,...}  ...
sample/trade/2026-09-30.jsonl         three trades (T-3 appears only here)
sample/counterparty/2026-09-29.jsonl  {"id":"CP-X","name":"Acme","rating":"A"}
```

**How it maps onto the SPI**, method by method:

| SPI | In the plugin |
|---|---|
| `manifest` | `new PluginManifest("dayfolder", "1.0", kinds, new SourceCapabilities(false, true, true, true))`: not live, reverse lookups, search, dated. The kinds are the folders found; before `start` the set is empty (any kind) |
| `start` | reads `root` (throws `PluginNotConfigured` when missing), loads the whole folder once (fails loudly if it cannot), then schedules a rescan every `rescan-seconds` on `ctx.scheduler()` |
| the scan | builds an immutable `Snapshot` (kind → day → id → `DataNode`), parsed with `ctx.parseJson`, and swaps it in with one volatile write; concurrent reads see the old or the new, never half. A bad line throws `UnreadableData("trade/2026-09-28.jsonl line 2 is not a document")` naming the file and line and no content |
| `fetch(ref, asOf)` | `view(kind, date)`: for a `snapshot` kind the newest day on or before the date; for an `effective` kind every day up to it, merged. Returns the entity as an `EntityDocument` whose `Provenance` carries the day the document is for. Empty only because it is not in that view |
| `coverage` | `HELD` when the kind has a day on or before the date, `NOT_HELD` when it has none, `UNKNOWN` without a date |
| `search` | a `HitIndex` rebuilt by each scan: answers from memory |
| `reverse` | setting `link.<kind>.<target-kind>` names the document field that refers to the target; returns the ids in the date's view whose field equals the target id |
| `listingProblem` / `health` | after a failed rescan the previous scan keeps serving, `health()` says `DEGRADED: … (serving the previous scan)` and `listingProblem` makes searches partial; the next good scan heals both |
| `cacheStats` / `purgeCaches` | the counts of the snapshot; a purge rescans |
| `close` | cancels the rescan |

The settings it reads are in the class's javadoc: `root`, `source-name`, `id-field` and `id-field.<kind>`,
`mode.<kind>` (`snapshot` or `effective`), `link.<kind>.<target-kind>`, `rescan-seconds`.

**Run its tests** (they run in every `./mvnw verify`):

```bash
./mvnw -q -o test -pl :drishti-example-dayfolder -am -Dtest='DayFolder*' -Dsurefire.failIfNoSpecifiedTests=false
```

**Serve a view from it.** Build the jar, put it in the site's lib folder (`drishti.lib.path`, [section 10.6](#106-registration-and-discovery)), and declare a connector:

```bash
./mvnw -q -o package -DskipTests -pl :drishti-example-dayfolder -am
mkdir -p lib/ext && cp examples/connector/target/drishti-example-dayfolder-*.jar lib/ext/
```

```yaml
# application.local.yaml
drishti:
  sources:
    routes: { trade: desk-days, counterparty: desk-days }
```

```yaml
# config/connectors/desk-days.yaml
plugin: dayfolder
kinds: [trade, counterparty]
settings: { root: examples/connector/sample, source-name: desk-days, mode.counterparty: effective }
```

Restart (the plugin jar is loaded at start; the connector file is applied within seconds), then `curl -s localhost:18480/api/v1/sources | jq -c '.sources[] | select(.name=="desk-days")'` and open
`trade T-1` in the console (a pack that gives `trade` a mnemonic is needed for typing it; the API reads any kind).
Pick 29 September in the business-date picker: the view shows the figure of that day's file (100.5); pick the 30th: the next file's. *How this view was built*
names `desk-days`.

![Admin → Health: desk-days (the example plugin) UP, a database and a broker that nothing answers on DOWN with the reason, and the shipped connectors](../connectors/img/connectors/sources-health.jpg)

![The business-date picker on a dated source](../connectors/img/connectors/business-date-picker.jpg)

![A view served by the example plugin](../connectors/img/connectors/dayfolder-view.jpg)

![How this view was built: the provenance names the source](../connectors/img/connectors/provenance.jpg)

**What to take from it.** Keep the scan separate from the reads; swap state atomically; never return empty for a
failure; keep search in memory; say `DEGRADED` instead of lying; test the failure paths as well as the contract. What
it leaves out, on purpose: streaming a large file instead of reading it whole, a persistent index, columns
(`columnar`/`columns`), live updates and time travel. The shipped plugins show each of those: the table below says
which.

| To learn… | Read the shipped plugin |
|---|---|
| persistent indexes, id offsets, columns | `drishti-connectors`' `file` (JSON lines), `drishti-plugin-duckdb` |
| live updates, supervisors, backoff | `drishti-plugin-kafka`, `drishti-plugin-rabbitmq` |
| time travel (`knownAt`) | `drishti-plugin-lake`, `drishti-plugin-lake` |
| lazy connection slots and reconnecting | `drishti-plugin-jdbc` |
| a plugin built on other kinds | the engine's `derived` source (uses `SourceContext.reader()`) |

### 10.14 The README standard for connectors

Every connector **type** has a `README.md`: each plugin at its root (`plugins/drishti-plugin-<x>/README.md`, carried in its jar at
`drishti/readme/<artifactId>/README.md`) and each built-in type (`derived`, `net`, `reactive`) in `docs/connectors/types/<type>/README.md`. Every
folder of ready-made connector **templates** (`config/connectors.examples/<x>/`) has one too. One or two pages each, for people, for
Admin → Connectors (a connector's page shows its type's README) and for AI (`GET /api/v1/admin/connectors/types/{type}/readme`). A new
plugin needs one before it merges: `tools/test_readmes.py` lists the plugin folders, the built-ins and the template folders from the disk
and fails on a missing README, a missing or invalid front matter, an empty section or a stale generated block.

The licence comment, a YAML front matter, `# The <x> connector`, then six `## ` sections in this order:

```markdown
---
connector: dayfolder          # the name a connector file's plugin: gives (templates: template: <folder>)
category: plugin              # plugin | built-in | template
summary: One line.
capabilities: [fetch, search, history]   # of fetch, search, subscribe, history, reverse-lookup, bulk-scan, write
settings: []                  # written by tools/connector_readmes.py from the settings catalogue
auth: How it signs in (secrets as ${ENV} or file:).
licence: The client library, its licence, bundled or not.
windows: What differs on Windows (no .exe may be placed on the QA machine).
doc: plugins/drishti-plugin-dayfolder/README.md   # the full document: for a plugin, its README itself
---
# The dayfolder connector
## What it reads
## Settings
<!-- settings:begin (generated by tools/connector_readmes.py from kernel/drishti-engine/src/main/resources/drishti/plugin-settings.yaml; edit the catalogue, not this table) -->
<!-- settings:end -->
## Data structure              # the record it returns: the field mapping, the id rule, nested structures; for a store the table
                               # layout or DDL; when generic, "depends on the source; mapping via <settings>"
## Examples                    # a connector file; a template folder's README ends with <!-- files:begin --> <!-- files:end -->
## Troubleshooting
## See also                    # the guides and documents it relates to
```

`python3 tools/connector_readmes.py` fills the generated parts: a type's settings table and its `settings:` list from
`plugin-settings.yaml` (the catalogue Admin → Connectors builds its form from), a template folder's table of files and its `files:` and
`connectors:` lists from the files. `--check` fails when they are stale. A type the catalogue does not list (the built-ins) keeps a
hand-written settings table and `settings:` list. A plugin's README is its one document: deeper sections (how it reads, dates,
loading, limits) may follow Troubleshooting, before See also.

## 11. The API: calling the server from scripts, notebooks and Excel

Calling the server from a script, a notebook or Excel (a token, the clients, authentication, the business date, errors, Arrow answers and
scripting recipes) is part 3 of [INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md#3-the-api-calling-the-server-from-scripts-notebooks-and-excel);
every endpoint with a `curl` command is in [API_REFERENCE.md](API_REFERENCE.md).

## 12. How to create …

Step by step: a module, a connector plugin, a binding, a distribution, a compute engine, a custom visual and a blotter, then all of them together in
one worked example. Each step links the section that holds the detail instead of repeating it. For the picture of how the pieces connect
(the kernel, the console, modules, bindings, placement, distributions and every file between them), read
[How Drishti fits together](../../HOW_IT_FITS.md) first.

### 12.1 How to create a module

A module is an industry's knowledge in one `.dmod`: its kinds and their contracts, computations, Rachana functions, a REST API, pages
and Help ([HOW_IT_FITS.md section 3](../../HOW_IT_FITS.md#3-modules)). It never holds a connector, a host or a credential (C9).

**1. Start a project.** Either the archetype (Maven) or a plain folder. Run this in the folder where the project should be created:

```bash
mvn -B archetype:generate -DarchetypeGroupId=com.ash.drishtiplatform.framework -DarchetypeArtifactId=drishti-module-archetype \
    -DarchetypeVersion=<the product's version> -DgroupId=com.example.freight -DartifactId=freight -Dpackage=com.example.freight -Ddomain=logistics
```

The archetype builds green on its first `mvn verify` and holds one of everything below ([section 1.6](#16-the-module-sdk) lists its files).
Without Maven, make the same layout by hand: a folder with `module.yaml` at its root, your jar under `java/` (or given to `pack --jar`),
and the `console/`, `data/`, `packs/` and `docs/` folders.

**2. Write `module.yaml`.** The manifest is read strictly: an unknown field, a missing required one or `format` other than 1 refuses the
module (V1). The fields that matter, in a minimal real manifest:

```yaml
format: 1                                   # required, always 1
id: freight                                 # required: the module id rule (KERNEL_AND_MODULES: lower-case letters, digits, underscores, one letter at least); names the folder <id>/<version>
version: 0.1.0                              # required: a version; a stored version is never rebuilt with other bytes
title: Freight                              # required
about: Shipments, lanes and their costs     # required: one line
domain: logistics                           # required: the Help domain and the distribution's grouping
publisher: {name: Example Logistics, id: com.example}   # required: both keys
licence: {feature: freight}                 # required: the licence feature that must include it (V5)
kernel: ">=1.0 <2.0"                        # required, all five: the API ranges it is built for (V3)
rachana: ">=1.0"
contracts: ">=1.0"
plugin-api: ">=2.0"
elements: ">=5.0 <6"
landing: "sutra:shipment"                   # required: the page the module opens with, one of its own (C17)
provides: {kinds: {freight: [shipment, lane-cost]}}     # pack name -> the kinds whose contracts it ships (C8)
api: {prefix: freight}                      # its REST namespace: /api/v1/freight/...
java: {jars: [freight.jar], lib: [], entry: com.example.freight.FreightModule, spring: [com.example.freight.ModuleConfig]}
console: {plugin: console/plugin.yaml, menus: [freight]}  # its console part; menus: the top-bar menus it adds (a distribution's menus.top picks from them)
data: {needs: data/needs.yaml}              # the kinds it reads (section 12.3)
functions: [{word: SHIP}]                   # its command words; each needs a route that answers (C11)
docs: {readme: docs/README.md, help: docs/help.yaml, guides: [docs/guide.md], tutorials: [docs/tutorial.md], domains: [logistics]}
resources: {memory-mb: 256}                 # its memory budget (V8)
```

Optional fields used later in this part: `requires:` (`{market_data: ">=1.0 <2"}`, the modules it needs, V4), `parts:` (section 12.5),
`compute: {engines: [{id: …, required: …, version: …}]}` (section 12.5) and `java.lib` (third-party jars, [section 1.6](#16-the-module-sdk)). `origin` and
`kernel-internals` are for the product's own modules only ([section 1.7](#17-what-a-module-can-contribute)).

**3. Add what it contributes.** Each is an ordinary Spring bean of the module's configuration (`java.spring`); the full list of types
is in [section 1.7](#17-what-a-module-can-contribute).

| To add | Write | The archetype's example |
|---|---|---|
| a kind it computes | a `KindProvider` (`kernel.data`): `name()`, `kinds()`, `fetch(ref, asOf)`, `documents(kind, asOf, sink)`, plus the contract `packs/<pack>/contracts/<kind>.yaml` (`contract-format: 1`, `kind`, `version`, `binding-hint`, `fields`) | `GreetingKinds` |
| a function | a `FunctionProvider` (`kernel.function`): `functions()` returns `Provided(name, minArgs, maxArgs, signature, description, fn)`; the name is usable in any Rachana expression, Sutra or measure | `GreetingFunctions` |
| a REST API | a `@RestController` with `@ModuleApi("<prefix>")` (`kernel.module`); mounted under `/api/v1/<prefix>/` | `GreetingController` |
| start and stop | the `java.entry` class, a `DrishtiModule`: `start(ModuleContext)` gives the kinds as rows (`kinds()`), a writer, its settings (`drishti.module.<id>.*`), its data folder, audit and the business date | `HelloModule` |
| a page | `console/plugin.yaml` (`format: 2`, `routes:`, `menus:`, `home:`, `ai:`) and a template extending `kernel/page.html`: [section 1.7a, the console part](#17a-a-modules-console-part) | `console/pages/hello.html` |
| Help | `docs/README.md` with front matter (`title`, `domain`, `summary`), `docs/help.yaml` (`sections:` of `pages:` with `file:`), a guide and a tutorial (C7); shown as `/help/section/module-<id>` | `docs/` |

**4. Build it, one of three ways** (one packer, one set of checks; [section 1.6](#16-the-module-sdk)). Run these from your module project's folder (the one with `module.yaml` at its top; the code is the Maven or Gradle project under `java/<id>/`); the Python line needs the path to the Drishti folder's `tools/drishti.py`.

```bash
mvn verify                                                              # Maven: java/freight/target/dmod/freight-0.1.0.dmod, then C1 ... C18
python3 tools/drishti.py module pack . --jar java/freight/build/libs/freight.jar --out java/freight/build/dmod      # any other build
```

**5. Check it.** `module verify --conformance` (or `mvn verify`, which runs it) runs the eighteen checks of
[section 1.7](#17-what-a-module-can-contribute), each line `C<n> <title>: passed` or `FAILED` followed by its problems in words, then
`all 18 conformance checks passed` or `<n> of 18 checks failed`. Exit 0 passed, 1 a check failed or the module was refused, 2 usage.

```bash
python3 tools/drishti.py module verify java/freight/build/dmod/freight-0.1.0.dmod --conformance --project .     # --project: the sources C10 reads
python3 tools/drishti.py module inspect java/freight/build/dmod/freight-0.1.0.dmod                # the manifest, its origin, the hash list's verdict
```

| A failure of | Usually means | The fix |
|---|---|---|
| C1 | a class uses a kernel type outside `api.kernel` and the plugin API | use the kernel API; ask for an extension point |
| C2, C3, C4, C5 | a page draws its own `<table>`, `<canvas>` or `<svg>`; a colour literal or `!important`; a static file not named `drishti_<name>`; an inline script or handler | the Elements macros and libraries; theme tokens; rename; move the script to a static file |
| C6 | `plugin.yaml` is not format 2, a route id repeats, a page file is missing | fix `console/plugin.yaml` |
| C7, C8 | a README without front matter, a missing Help file, guide, tutorial or link; a provided kind without its contract, a contract without `binding-hint` or with `storage:`, a need without a contract range | add the file or field it names |
| C9 | a connector key, host, `jdbc:` URL or key file in the package | move it to the site's connector files (section 12.2) |
| C10 | a source without the publisher's copyright header | add the header |
| C11 | a function word with no route that answers 200 | add the route with `function: <WORD>` |
| C12 | a mutable static field | make it an instance field, or mark a deliberate one `@EngineWide("why")` |
| C13, C14 | something stays after switch-off or removal: a route, a contribution, a thread, a static cache | stop it in `DrishtiModule.stop()` or the bean's destroy method |

**6. Install it.** Three ways, by where you are:

| Where | How | What you see |
|---|---|---|
| your own machine, while you edit | `python tools/drishti.py build modules freight`, then restart the server (the project's folder sits under `<Drishti folder>/modules/`; [section 1.6](#16-the-module-sdk)) | the log's *modules from the boot: … freight*; Admin → Modules shows it *ok* |
| your own machine, the package alone | `python3 tools/drishti.py module run java/freight/build/dmod/freight-0.1.0.dmod`: the kernel's thin jar with this module only, on a free port, every part placed on it | the address of its API; Ctrl-C stops and removes the run |
| one server | put the `.dmod` into `<Drishti folder>/modules/` and restart; the server checks, unpacks and loads it | Admin → Modules: *LOADED* |
| a cluster | place its parts (section 12.5), then the same file into every node's modules folder and a restart, one node after another ([CLUSTER_GUIDE.md section 1.10](CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)) | Admin → Modules on each node: *LOADED* |

On a single node (no cluster) a module that `config/placement.yaml` does not name is placed on that node: it loads with no placement
entry, and Health notes *freight: single node: placed here*. In a cluster there is no all-nodes default: a third-party module runs only
where `config/placement.yaml` places it ([CLUSTER_GUIDE.md section 1.9](CLUSTER_GUIDE.md#19-module-placement)).

**7. Remove and reinstall.** Take the `.dmod` out of the modules folder and restart (its paths are unknown, `404`); put it back and restart to
reinstall. To pause a module without removing it, `enabled: false` in the module's switch file (its API answers `404 DRS-1025`). Saved
work that uses it is kept, marked *needs module freight*, and comes back with it ([HOW_IT_FITS.md section 6](../../HOW_IT_FITS.md#6-a-modules-life)).

### 12.2 How to create a plugin (a connector type)

**A plugin or a module?**

| You want | Write | Because |
|---|---|---|
| to read a new kind of **store, protocol or file format** that any pack or module may use (a database, a broker, a vendor's files) | a **plugin**, in a jar | it knows no domain; the site makes as many connectors of it as it needs, each a file |
| to bring a domain's **kinds, computations, functions, API, pages and Help** | a **module** (section 12.1) | it reads its data through bindings and connectors it never names |
| a reader that **only one module's kinds** use (a format no one else reads) | a plugin **inside that module** | it arrives, starts and leaves with the module (a format that is not data in a lake; the files of a lake are loaded by a loader, as the daily loaders do) |
| a library several connectors or modules share (a JDBC driver) | neither: put the jar in `lib/` | one class loader for everyone |

**1. Start from the shipped pattern.** Each shipped plugin is `plugins/drishti-plugin-<name>/`: a `pom.xml` depending on `drishti-api`,
the classes under `com.ash.drishtiplatform.framework.plugin.<name>`, `src/main/resources/META-INF/services/com.ash.drishtiplatform.api.SourcePlugin`, contract
tests and a `README.md` in the connectors' README standard ([section 10.14](#1014-the-readme-standard-for-connectors)). For your own,
copy the teaching plugin `examples/connector/` (the `dayfolder` plugin, [section 10.13](#1013-a-worked-example-the-dayfolder-plugin)).

**2. Implement the SPI.** `SourcePlugin`: `manifest()` (its name, the plugin type connector files name, version, kinds, capabilities),
`start(SourceContext)`, `fetch`, `coverage`, `search`, `health()` and the optional reads your store can do; every method and its failure
semantics: [section 10.5](#105-the-sourceplugin-spi). Describe its settings with `settingSpecs()`, so Admin → Connectors draws its form.

**3. Register it.** One line per class in `META-INF/services/com.ash.drishtiplatform.api.SourcePlugin`, a public no-argument constructor
([section 10.6](#106-registration-and-discovery)).

**4. Test it** with `drishti-testkit`: extend `DatedSourceContract` (a dated store) or `MessageSourceContract` and `BrokerOutage` (a
broker), then add the failure tests ([section 10.12](#1012-testing-with-drishti-testkit)):

```bash
./mvnw -q -o test -pl :drishti-example-dayfolder -am -Dtest='DayFolder*' -Dsurefire.failIfNoSpecifiedTests=false
```

**5. Package it**, one of two ways:

- **A jar in `lib/ext/`** (the one place for the site's jars: `drishti.lib.path`, default `<home>/lib/ext`). Every jar there is loaded at start into one
  class loader under the kernel's and found by the `ServiceLoader`; adding one needs a restart, not a rebuild. Admin → Health lists each
  jar of the lib folder with its SHA-256.
- **Inside a module**: the class in the module's jar with the same `META-INF/services` line (or a bean of its configuration). It starts
  while the module is loaded, with the settings `module-dir` (the installed module) and `data-dir` (`<data folder>/modules/<id>`); a
  connector file may name its type, else it serves under its own name. It leaves when the module unloads.

**6. Make a connector of it.** A file per connector, `config/connectors/<name>.yaml` (the file name is the connector's name):

```yaml
plugin: dayfolder                          # the plugin's name from its manifest
description: The depot's shipment files
settings: { root: /srv/depot/days, id-field.shipment: SHIPMENT_ID, rescan-seconds: 60 }
```

or **Admin → Connectors** (*New*, the form from `settingSpecs()`), or `drishti.py connector apply shipments-days.yaml --test-first`. A
change to the file applies within seconds; credentials are only `${ENV_VAR}` or `file:` references
([section 10.7](#107-configuration-binding), [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)).

**7. See it run.** **Admin → Health** lists the connector with its status, kinds, reads, errors and cache; a connector that failed to
start is listed with the reason. From a terminal: `drishti.py connector list`, `drishti.py connector test shipments-days`,
`drishti.py connector plugins dayfolder` (the settings it reads) and `drishti.py server health`.

### 12.3 How to create a binding

A module says **what** it reads (kinds); the site says **where** each comes from (a binding)
([HOW_IT_FITS.md section 4](../../HOW_IT_FITS.md#4-data-bindings)).

**1. The module's needs** (`data/needs.yaml`, named by `data.needs` in `module.yaml`; V7 checks it parses and names contract ranges):

```yaml
needs:
  - {kind: shipment, contract: ">=1.0 <2", required: true, used-by: [SHIP]}   # without it, SHIP is switched off
  - {kind: fx-rate, contract: ">=1.0 <2", required: false}                    # optional: its features hide when unbound
```

Each need: `kind`, `contract` (a range of the kind's contract version), `required` (`true`, `false`, or `{for: [WORDS], with: <kind>}`:
required only for those functions, or only while another kind is bound), `use` (`read`, `live`, `write`), `any-of` (a group one bound
member satisfies), `demo: false` (the demo lake may not serve it) and `used-by` (the functions that depend on it).

**2. The connector** that serves the kind exists first (section 12.2; the designer of step 5 makes it and binds it in one go): a binding names connectors and lakes, never a host, URL or
credential (the file refuses one).

**3. The binding**, one per kind, shared by every module that needs it, in `config/bindings.yaml`:

```yaml
format: 1
bindings:
  shipment:
    read: [shipments-days, shipments-archive]   # connectors, in read order
    union: true                                 # rows from all of them as one store (needs two or more in read)
    live: shipments-kafka                       # the connector that pushes changes
    note: depot files, the archive before them
  lane-cost-official:
    write: { lake: freightlake, table: freight.lane-cost-official }   # where a produced kind is written
  fx-rate:
    demo: true                                  # the demo lake's samples, on purpose (never with read)
```

The keys are exactly `read`, `union`, `live`, `write`, `demo` and `note`; anything else is refused with the allowed list.

**4. How a kind finds its data**, first hit wins: the site's binding (`BOUND`), the distribution's default from a pack's `routes:`
(`BOUND`), a lake that holds the contract's `binding-hint` table (`AUTO`), the demo lake while demo is on (`DEMO`), else `UNBOUND`
([HOW_IT_FITS.md section 4](../../HOW_IT_FITS.md#4-data-bindings)).

**5. Change it with four eyes.** The easy way is the **connector and binding designer** (**Create → New connector**): pick the connector type, fill its settings (a secret is only a reference), test it, preview real rows, bind the kind (read, union, live or write; it shows the resolution now and after and the functions that come on), review the diff of both files and propose; a second administrator approves ([ADMIN_GUIDE.md section 23.0](ADMIN_GUIDE.md#230-the-connector-and-binding-designer-create--new-connector)). For a connector that exists, **Admin → Data bindings**: *Bind…* on the kind's row (connectors in read order, union, live, demo, why),
*Propose*; a second administrator approves, and it applies without a restart. Over the API: `POST /api/v1/admin/bindings/proposals`
(`{kind, binding, reason}`), then `…/proposals/{id}/approve`. A hand edit of the file is picked up within
`drishti.bindings.refresh-seconds` (30) ([ADMIN_GUIDE.md section 23](ADMIN_GUIDE.md#23-data-bindings)).

**6. What an unbound need does.** A **required** kind that nothing serves switches off exactly the functions that use it, and they say
why: the needs-data page (*… needs data: shipment is not bound*), the same words on the command line, `409 DRS-1035` from the API. The rest
of the module keeps working; an optional kind only hides its features. Bind it and the functions come back without a restart. A `.dmod`'s
needs join the gate when it loads and leave it when it unloads (binding a needed kind where nothing serves it shows
the function's needs-data page).

### 12.4 How to create a distribution

A distribution is one file that makes a product of the kernel: brand, theme, modules, lenses, menus, Home and Help
([HOW_IT_FITS.md section 7](../../HOW_IT_FITS.md#7-distributions-white-label), [ADMIN_GUIDE.md section 24](ADMIN_GUIDE.md#24-white-label-distributions)).

**1. Copy a shipped file** in `config/distributions/` (`drishti.all.yaml`, `drishti.finance.yaml`, `drishti.kernel.yaml`,
`drishti.public-sector.yaml`) to `drishti.<name>.yaml` beside it, and change it. Every field, annotated:

```yaml
format: 1
distribution: drishti.freight          # its id, drishti.<name>: --distribution freight finds drishti.freight.yaml
version: 1.0.0                         # informational (shown with the file, not acted on)
kernel: ">=2.9.11 <2.10"               # informational
brand:                                 # each value fills the console's ui.<key>; a blank one keeps the product's
  product: Acme Freight                # the product name: top bar, title, About, the web manifest
  product_native: ""                   # the name in a second script, beside the product name
  tagline: Lanes, costs and shipments  # under the name on the landing page
  headline: ""                         # the landing page's headline
  headline_second: ""                  # a second line under the headline, in italic serif ("": none)
  headline_second_accent: ""           # its closing part, drawn in gold
  owner: Acme Logistics                # the footer's owner
  copyright: Copyright © 2026 Acme Logistics. All rights reserved.
  notice: Internal use only.           # the footer's notice
  logo: /static/img/drishti_acme-logo.svg   # instead of the eye: a URL under /static/ or a data: URL; blank: the eye
  favicon: /static/img/drishti_acme-icon.svg   # the browser icon (and the web manifest's); blank: the eye
  about: ""                            # a line for the About page
  support: { email: help@acme.example, url: "" }   # shown where people look for help
theme: { tokens: terminal-blue, mode: dark, density: compact }
                                       # tokens: the default theme (list below); mode: dark or light, shown with it;
                                       # density: compact or comfortable. A person's own choice still wins
modules:                               # module ids; or the word all (Drishti All: every module, no filter)
  - { id: freight, required: true }    # required (default true): start refuses without its manifest; enabled: false leaves it out
  - { id: market_data, required: false }
                                       # a listed module brings the modules it requires
kernel-packs: [core]                   # the kernel's packs it takes (default: kernel.yaml's list); [] for none
lenses:
  offered: [market]                    # the lenses people may open
  default: market                      # the one they land in; "" for the full Home
menus:
  top: [freight, views, bi, admin, help]   # the top bar, in order: kernel menus and the modules' console.menus only
  placeholder: "SHIP LANE:LON-RTM …  then <GO>"   # the command line's hint
home:
  cards: [SHIP LON-RTM]                # the commands shown as Home cards
features: { internal-only-data: off }  # features (a module's engines among them) switched on or off
commands:
  words: { PIVOT: off }                # one command word switched off (or on)
docs:
  title: Acme Freight Help             # Help's title
  # categories: [...]                  # Help's categories, when it should show fewer than all (left out: all)
demo: { ships: false, enabled: false } # informational
locale: { language: en }               # informational
```

**Themes** (`theme.tokens`; the console's theme menu shows the same): `terminal` (Terminal), `light` (Parchment), `blue`, `wallstreet`
(Wall Street), `green`, `crimson`, `crimson-dark`, `terminal-green`, `terminal-crimson`, `terminal-blue`, `simple`, `simple-dark` (the one list is Elements' `drishti-themes.json`, generated from its token sheet; the console, the server and the tests read it, none keeps a list).

**Logo and favicon.** Each is a URL the console serves itself (its content policy allows images only from itself and `data:` URLs): put
the file in the console's static folder, `drishti-console/web/static/img/`, named `drishti_<name>` like every static file of the console,
and write `/static/img/drishti_<name>.<ext>`; or give a `data:` URL. The logo is drawn as an image in the top bar and on the public
pages, so any format a browser draws (SVG best, PNG, WebP); the favicon is the page's icon link, so SVG, PNG or ICO.

**2. Make its modules known.** A distribution reads each module's own manifest, with the same package reader as the module registry:
the modules the server booted (the `.dmod` packages of `<Drishti folder>/modules/`, each read from its unpacked cache folder, or under
the development switch the source folder `modules/<id>/module.yaml`, every module's one layout). So a third-party `.dmod` dropped into the
modules folder is listed by its id with nothing copied elsewhere. That is where its words, menus, packs and Help come from; a module
with `required: false` and no manifest anywhere adds none. The console reads no manifest: the server compiles the distribution and
sends it with every module in its installation answer (`GET /api/v1/console/bootstrap`), asked again whenever `/public/about`'s
`stamps.installation` changes, so a package installed after the start joins a running console's distribution and a removed one leaves it.

**3. Start it**: `python tools/drishti.py start all --distribution freight` (Windows `py -3.13 tools\drishti.py ...`), or `start server` and
`start console` each with `--distribution freight`, or `DRISHTI_DISTRIBUTION=freight`, or `drishti.distribution: freight`; a path
instead of a name loads a file elsewhere. What it leaves out does not exist in it: a word typed anyway answers *DRS-4023 … is not in
Acme Freight*.

**4. Two consoles over one cluster.** A console keeps its own distribution whatever the servers run:

```bash
python tools/drishti.py start console --server http://<server>:18480 --port 17480 --distribution finance
python tools/drishti.py start console --server http://<server>:18480 --port 17481 --distribution freight --name freight
```

In a stack file, a `consoles:` list does the same (`{ name: freight, port: 17481, distribution: freight }`, the `console:` block
their defaults; `drishti.py start cluster` starts each).

**5. Check it.** **Admin → White label** shows every distribution file side by side, the running one first: brand, theme, modules (and
whether each is loaded), lenses, menus, Home cards, Help title and the command that starts it. **Admin → Health** shows the console's and
the server's distribution.

### 12.5 How to create a compute

**(a) A built-in engine inside a module (`ComputeEngine`).** To deliver a computation as a JAR that is dropped in, write a hosted engine instead: [ENGINE_DEVELOPER_GUIDE.md](ENGINE_DEVELOPER_GUIDE.md). A built-in engine is a long-running computation the site switches on or off per node
([ADMIN_GUIDE.md section 21](ADMIN_GUIDE.md#21-compute-engines-on-or-off)). A module contributes one in four pieces:

| Piece | Where | What it does |
|---|---|---|
| the engine | a bean implementing `com.ash.drishtiplatform.api.compute.ComputeEngine` (drishti-api): `id()`, `running(boolean)`, `running()`, and optionally `start()`, `stop()`, `memoryBytes()`, `threadPrefixes()` | attached to the engine registry while the module is loaded; started when its switch is on and its needs run |
| its catalogue entry | `META-INF/drishti/engines.yaml` in the module's jar: `engines:` with `id`, `title`, `about`, `file`, `switch`, `env`, `aliases`, `live-on` and the lists `needs`, `uses`, `api`, `console`, `words`, `menus`, `help`, `kinds`, `inputs` … | what Admin → Engines shows and what disappears for people when it is off; without one: title = id, file `<id>.yaml`, switch `drishti.engines.<id>.enabled` |
| its settings | `engines/<id>.yaml` in the module's jar | joins the server's settings **last**, so the site's `config/engines/<id>.yaml` and every other setting win |
| its declaration | `compute: {engines: [{id: <id>, required: true, version: '>=1.0'}]}` in `module.yaml` | the distribution reader's list: a distribution without the module switches them off. `required` and `version` (the engine API's range, `''` for any) are both written: under production a required engine that is missing or outside its range refuses the start, an optional one only turns its feature off; an entry that names only an id is refused ([DEPLOYMENT_AND_QA_GUIDE.md › Install the engines](../DEPLOYMENT_AND_QA_GUIDE.md#14a-install-the-engines)) |

**Admin → Engines** lists it like the kernel's own (switch, state, memory, needs, where the switch is set); `drishti.py admin engines
list|show|on|off` does the same from a terminal. A module's engines arrive
exactly this way: the catalogue in its jar, its settings files in its jar's `engines/`; its switch is a ledger entry and `config/engines/<id>.yaml` holds its settings ([SWITCHES.md](../architecture/SWITCHES.md)).
When the module unloads, its engines leave the registry.

**(b) A Python compute.** The worker package (`drishti_engine_python`, pure Python, pyarrow required, in drishti-platform-engines; the framework and the engine host start the same package) runs Python engines out of process in
the kernel's compute pools. What is supported:

- An engine is a class of the SDK: `class LaneCost(Engine)` with `kinds = ("lane-cost",)` and `compute(self, req, inputs, progress)`
  returning `Result(rows=…)` (or raising `ComputeError("…")`, shown in those words); inputs arrive as pyarrow tables
  (`inputs.table("shipments")`). The contract and the protocol: [drishti-compute's README](#drishti-compute-compute-workers).
- It runs in a **pool** of `config/compute/compute.yaml` (`compute.enabled: true`): the pool's `engines:` lists `module:Class`, and its
  `python-path:` adds the folder your package lives in; workers, memory, timeouts and the sandbox:
  [OPERATIONS_GUIDE.md section 15](OPERATIONS_GUIDE.md#15-compute-workers).
- It is reached through a **reactive connector** file (`plugin: reactive`, `engine: { type: python, entry: <module:Class>, pool: <pool> }`,
  the kinds it computes, the inputs it reads, triggers): [the reactive connector](../connectors/types/reactive/README.md); a whole worked
  run is [tutorial 25, step 1](../tutorials/25-computed-panels.md#step-1--switch-on-the-compute-workers-and-the-sample-pack).
  The kinds it computes are then read like any other, and a module reads them through its needs.
- **A module carries its Python.** A Python engine of a new module is an engine JAR in the `.dmod` (section 1.6d); the old form below (`python.engines`) is frozen and
  removed in the next major release. The `python:` section ships the engine inside the `.dmod`, with everything it needs; the
  kernel installs it when the module loads and withdraws it when the module unloads, so a site configures no pool for it:

  ```yaml
  # module.yaml
  python:
    version: "3.10"                         # the least Python it runs on
    path: [python]                          # package folders put on the module's workers' path (default python)
    wheels: python/wheels                   # the vendored wheels (default python/wheels)
    requires: ["tinylib==1.0"]              # each must have a wheel in that folder
    engines: [freight_py.lanes:LaneCost]    # module:Class entry points
    pool: {workers: {min: 0, max: 2}, mode: auto, timeout: 30s}   # the pool's own settings, as in compute.yaml
  ```

  On **load** the wheels are unpacked into `<data>/compute/modules/<id>/site` and a pool named `m-<id>` (the module id, lower case) joins
  the compute service: the same pool and workers as a site's, never a second mechanism. Its workers see the SDK, that folder and the
  module's package folders and nothing else, so two modules cannot clash. A reactive connector file (shipped in the module's pack) or a
  compute request names `pool: m-<id>` and the entry point as for any pool. On **unload** the pool is withdrawn (waiting requests fail,
  running ones are cancelled, workers stop) and the unpacked folder is removed; loading it again installs it again. Compute must be on
  (`compute.enabled: true`); with it off, the module loads and its Python answers "compute is off".

  The rules, which the load refuses and conformance check C9 reports in words: no network install (every `requires:` entry needs a
  `py3-none-any` wheel of that name, and of that version when it says `==`, in the wheels folder); no native code (no `.so`, `.pyd`,
  `.dll`, `.dylib` or executable in the Python folders or inside a wheel); every `engines:` entry point has its module file and class in
  the package folders. **Placement:** a module that declares a `compute` part gets its pool only on the nodes that part is placed on (part
  (c) below); one that declares none gets it wherever it loads.

**(c) Placing heavy compute.** A module declares its **parts** and their resource class; the site places them in `config/placement.yaml`
([HOW_IT_FITS.md section 5](../../HOW_IT_FITS.md#5-where-things-run-placement), [CLUSTER_GUIDE.md section 1.9](CLUSTER_GUIDE.md#19-module-placement)):

```yaml
# module.yaml: the parts; a request path belongs to the part whose paths match longest, every other path to api
parts:
  api:     { class: light }
  compute: { class: heavy, memory-mb: 2048, paths: [estimate] }   # /api/v1/freight/estimate/...
```

```yaml
# config/placement.yaml: where each part runs (roles: match a node's tags; nodes: by name; all: every node)
format: 1
modules:
  freight:
    parts:
      api:     { nodes: [drishti-main, drishti-b] }
      compute: { roles: [heavy], max-nodes: 1 }
```

Classes: `light`, `heavy` (with `memory-mb`), `feed` and `singleton` (exactly one runner, the first live placed node by name). A heavy part
over its `max-nodes`, or on every node of a cluster without `allow-all: true`, is refused (`DRS-1030`). A node where a part is not placed
forwards its requests once to a placed node (`X-Drishti-Placement` names who ran it); with none up, `503 DRS-1032`. The module itself
(its engines, kinds and functions) loads on every node where any of its parts is placed. Change it from **Admin → Cluster → Modules**
(*Plan a placement*, then a second administrator applies) or `POST /api/v1/admin/cluster/placement/plans` `{placement, reason}`.

### 12.6 How to create a custom visual

A chart Drishti does not have is a **kind of drishti-chart's registry** in the module's own Elements library, never a drawing of its own
([ELEMENTS.md section 7.4](https://github.com/drishti-platform/drishti-elements/blob/main/docs/DESIGN.md)):

```bash
python3 tools/drishti.py module visual . --id freight --name lane-flow --title "Lane flow"     # in the module project
```

It writes `elements/drishti-freight/drishti_freight.js` once (a kind `freight.lane-flow` started on drishti-chart's primitives; a second
visual is added to that file by hand) and its `visuals:` entry in `console/plugin.yaml` (`kind`, `library`, `file`, `title`, `summary`).
A page draws it with `new Chart(el, {kind: 'freight.lane-flow', ...})`; the **Elements gallery** gives it a page from its `sample()`
while the module is on. The rules (no canvas, svg or colour of its own; tones from the theme): [section 1.8](#18-a-modules-own-visual-the-custom-visual-sdk).

### 12.6a How to create a blotter (a live table)

A blotter is a declaration, not code: one live table of Rachana's engine ([Live results and blotters](USER_GUIDE.md#make-a-new-blotter), with a complete inventory example and the declaration format in [section 6](USER_GUIDE.md#the-declaration)).

1. In your module, add `blotters/<name>.live.yaml`: `rachana: 1`, `live-table`, the `kind`, `snapshot` and `stream` (the kind), an optional
   `where` (Rachana-EL over the row), `key`, `version`, `columns`, `links`, `retention` and, for edits, `edit:` (a Rachana form with
   `save:`; no key field: the table's key names the row).
2. List it in `module.yaml` (`blotters: {folder: blotters, list: [<name>]}`) and the kind in `data/needs.yaml`.
3. The site binds the kind (`config/bindings.yaml`: `read:` the store, `live:` the messaging connector) and, for edits, gives the connector a
   `writes:` command ([ADMIN_GUIDE.md › 28.4 Writing to a source: writes:](ADMIN_GUIDE.md#284-writing-to-a-source-writes)).
4. Check it: `GET /api/v1/rdp/tables` lists it (a declaration set aside is listed in Admin, with why); `POST /api/v1/rdp/tables/<name>/query`
   answers its rows.

### 12.7 Putting it together: one module, end to end

A small module `freight`: a kind it reads (`shipment`), a kind it computes (`lane-cost`), a Rachana function, a page with a custom
visual; its data read through a plugin's connector, placed on two nodes, offered in its own distribution, deployed to a cluster. Each step
says the file, then what you see in the console (UI), from a terminal (CLI) and in the file (YAML).

**Step 1 · The project.** Generate it with the archetype (section 12.1, step 1) inside the repository's `modules/` folder, beside the shipped modules, so a
distribution can read its manifest; write `module.yaml` as in section 12.1, step 2, with these two blocks added:

```yaml
parts:
  api:     { class: light }
  compute: { class: heavy, memory-mb: 1024, paths: [estimate] }
compute: {engines: [{id: lane-costing, required: true, version: '>=1.0'}]}
```

*UI*: nothing yet. *CLI*: `mvn verify` builds the archetype's first package.

**Step 2 · The kinds and their contracts.** `packs/freight/contracts/shipment.yaml` and `lane-cost.yaml`:

```yaml
contract-format: 1
kind: shipment
version: "1.0"
binding-hint: freight.shipment          # the table a lake would hold it in
fields:
  - {name: SHIPMENT_ID, type: string, key: true}
  - {name: LANE, type: string}
  - {name: KG, type: number}
  - {name: COST, type: number}
```

```yaml
contract-format: 1
kind: lane-cost
version: "1.0"
binding-hint: computed by the freight module
fields:
  - {name: LANE, type: string, key: true}
  - {name: COST_PER_KG, type: number}
```

and the needs, `data/needs.yaml`:

```yaml
needs:
  - {kind: shipment, contract: ">=1.0 <2", required: true, used-by: [SHIP]}
```

**Step 3 · The code.** Five beans in `ModuleConfig`, shaped like the archetype's:

| Class | Type | Does |
|---|---|---|
| `FreightModule` | `DrishtiModule` (`java.entry`) | keeps the `ModuleContext` it is started with |
| `LaneCosts` | `KindProvider` of `lane-cost` | sums the shipments per lane: `ctx.kinds().documents("shipment", asOf, …)` reads the bound kind as the kernel serves it |
| `FreightFunctions` | `FunctionProvider` | `freight_cost_per_kg(cost, kg)` in any Rachana expression |
| `FreightController` | `@RestController` `@ModuleApi("freight")` | `GET /api/v1/freight/lanes/{lane}` and, in the heavy part, `GET /api/v1/freight/estimate/{lane}` |
| `LaneCosting` | `ComputeEngine` (`id()` = `lane-costing`) | the estimate's engine, switched in Admin → Engines; its defaults in `src/main/resources/engines/lane-costing.yaml` |

```java
@Override
public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
    if (!KIND.equals(kind)) {
        return false;
    }
    Map<String, double[]> byLane = new TreeMap<>();                          // lane -> {cost, kg}
    module.context().kinds().documents("shipment", asOf, d -> add(byLane, d));   // the bound shipments
    byLane.forEach((lane, t) -> sink.accept(document(lane, t[0] / t[1])));
    return true;
}
```

**Step 4 · The page and the visual.** `console/plugin.yaml`:

```yaml
format: 2
routes:
  - {id: lane, path: "/lane/{lane}", page: lane.html, function: SHIP, title: "Lane"}
menus:
  - {menu: freight, label: "Lanes", route: lane, params: {lane: LON-RTM}}
home:
  cards:
    - {title: "London to Rotterdam", route: lane, params: {lane: LON-RTM}, cmd: "SHIP LON-RTM"}
```

`console/pages/lane.html` extends `kernel/page.html`, reads `api('lanes/' ~ params.lane)` and draws an `elements.card`; then
`python3 tools/drishti.py module visual . --id freight --name lane-flow --title "Lane flow"` adds the visual, which the page draws with its script. The Help:
`docs/README.md`, `docs/help.yaml`, `docs/guide.md`, `docs/tutorial.md`.

**Step 5 · Build and check.** *CLI*: `mvn verify`, which ends with `all 18 conformance checks passed` and
`java/freight/target/dmod/freight-0.1.0.dmod`; `python3 tools/drishti.py module inspect java/freight/target/dmod/freight-0.1.0.dmod` shows the manifest and
`hashes: every file matches META-INF/DMOD.MF`. A failure names the check and the file (section 12.1, step 5).

**Step 6 · The plugin and its connector.** The depot's shipments are day files, `<root>/shipment/<yyyy-MM-dd>.jsonl`, one shipment per
line: the `dayfolder` plugin reads exactly that (section 12.2). Copy it into your own plugin project, build its jar into `lib/`, restart,
and write the connector:

```yaml
# config/connectors/shipments-days.yaml
plugin: dayfolder
description: The depot's shipment files
settings: { root: /srv/depot/days, id-field.shipment: SHIPMENT_ID, rescan-seconds: 60 }
```

*UI*: Admin → Health lists `shipments-days` *UP*. *CLI*: `drishti.py connector test shipments-days`.

**Step 7 · The binding.** The module's need meets the connector:

```yaml
# config/bindings.yaml
format: 1
bindings:
  shipment:
    read: [shipments-days]
```

*UI*: Admin → Data bindings, row `shipment`: *Bind…*, `shipments-days`, *Propose*; a second administrator approves; the state turns
`BOUND`. Before that the row says `UNBOUND` and `SHIP` answers *… needs data: shipment is not bound* (`409 DRS-1035`). *CLI*:
`POST /api/v1/admin/bindings/proposals` with `{"kind": "shipment", "binding": {"read": ["shipments-days"]}, "reason": "depot files"}`.

**Step 8 · Placed on two nodes.** The light part on both nodes, the heavy part on the one tagged `heavy` (`tags: [heavy]` in that node's
`config/net/node.yaml`):

```yaml
# config/placement.yaml
format: 1
modules:
  freight:
    parts:
      api:     { nodes: [drishti-main, drishti-b] }
      compute: { roles: [heavy], max-nodes: 1 }
```

*UI*: Admin → Cluster → Modules, *Plan a placement*, a second administrator *Applies*; the matrix shows `api` on both nodes, `compute`
on the heavy one. *CLI*: `POST /api/v1/admin/cluster/placement/plans` `{placement, reason}`, then `…/plans/{id}/apply`.

**Step 9 · Installed.** *UI*: Admin → Modules on each node lists `freight`. *CLI*: the same file into each node's modules folder, then a restart,
one node after the other:

```bash
cp java/freight/target/dmod/freight-0.1.0.dmod <each node's Drishti folder>/modules/       # the modules folder beside the jar
# restart the node (python3 tools/drishti.py stop server / start server), then the next one
python3 tools/drishti.py module list
```

Admin → Modules shows *LOADED* on `drishti-main` and `drishti-b`; Admin → Engines lists `lane-costing`; Help has the section
*Freight*.

**Step 10 · Its own distribution.** `drishti.freight.yaml` from section 12.4 beside the shipped files in `config/distributions/`,
naming `freight` (`required: true`; the distribution finds the project's `module.yaml` in the modules folder). *CLI*: a second console over the same
cluster, `python tools/drishti.py start console --server http://<server>:18480 --port 17481 --distribution freight --name freight`. *UI*: on port 17481 the top bar says
*Acme Freight* with the `freight` menu, Home shows the card *London to Rotterdam*; typing the word opens `/m/freight/lane/LON-RTM`, its
figures read from the depot's files through `shipments-days`, and the page's lane-flow chart is drawn by the module's visual.
Admin → White label shows *Acme Freight* beside the shipped distributions.

**What you wrote, in order:** `module.yaml` (what the module is and declares) → contracts and `needs.yaml` (what it provides and reads)
→ the beans (what it does) → `plugin.yaml` and the page (what people see) → the plugin's jar in `lib/` and the connector file (where the
site's data is) → `bindings.yaml` (which connector serves each kind) → `placement.yaml` (where each part runs) → the deploy (the package
on the placed nodes) → `drishti.freight.yaml` (the product people open). Every file of the chain, with who writes it and when it is
read: [HOW_IT_FITS.md section 8](../../HOW_IT_FITS.md#8-the-files-and-how-they-relate).

## drishti-compute: compute workers

The supervisor of out-of-process Python workers for computed connectors, with the worker package they run, the locked environments they run
in and the approval that gates them. The workers are generic: nothing in them knows any domain. The worker processes are started by the node's one supervisor (`Worker` of the engine API, `com.ash.drishtiplatform.api.engine`); this module is the pools, the queue and the requests. Design:
[README.md](rupaka/README.md); operating it: [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#15-compute-workers). Beside them, the compute that stays in the server's JVM next to the data: the in-memory **vector store**
(package `vector`), which needs no worker.

### What is in it

| Package | Does |
|---|---|
| `com.ash.drishtiplatform.framework.compute` | `ComputeService` (the supervisor: pools, submit, fan-out, cancel, Admin's overview), `ComputeSettings` and `PoolSettings` (`config/compute/compute.yaml`), `ComputeRequest` (correlation id, pool, engine, kind, params, Arrow inputs, viewer, class, budget, seed), `ComputeResult`, `ComputeHandle`, `ComputeException` (off, refused, busy, timeout, cancelled, crashed, limit, engine, failed, invalid, unavailable), `ProgressSink`; `Pool` (one pool's workers and fair queue) |
| `…compute.worker` | `Scratch` (a request's folder: inputs in `in/`, results in `out/`, removed at the end), `Sdk` (extracts the Python SDK from this jar), `ReadOnly` |
| `…compute.sched` | `FairQueue` (classes in order, users in turn, per-user in-flight limit, batch share, bounded queues), `Latencies` |
| `…compute.cluster` | `FanOut` (split, spread by load over this node and peers, gather in order), `PeerTransport` (the server implements it over Drishti*net) |
| `…compute.arrow` | `ArrowTable` (int64, float64, bool, utf8, fixed-size vectors of float64), `ArrowIpc` (the IPC stream format from `arrow-format` alone) |
| `…compute.env` | `Requires` (`requires:` of a connector), `LockFile` (pins and hashes), `Environments` (the pin check of the configured interpreter against the lock: Drishti installs no Python package; a missing library is an error naming it and the operator's pip command), `Manifest`, `JavaLibraries` (sha256, native-code scan, staging) |
| `…compute.vector` | `GroupedVectors`, `PermutedVectors` and `MappedMatrix` (vectors of one width by ordinal over mapped memory, grouped and permuted), `OrdinalSet` (exact union, difference and intersection of row ordinals), `SetSums`, `MultiSums` and `ParallelSums` (sums on a bounded pool, slices added in a fixed order), `RowSpill` |
| `…compute.approval` | `Approvals` (request, approve, reject, revoke; four eyes; audit), `ApprovalStore` (memory, or the Drishti database's `drishti_compute_request` and `drishti_compute_approval`) |
| `…compute.reactive` | the built-in connector plugin `reactive` ([REACTIVE_CONNECTOR.md](../connectors/types/reactive/README.md)): `ReactiveSourcePlugin`, `ReactiveConnector` (authorise, parameters, pin, key with the view signature, cache, single flight, admission, inputs read as the viewer, engine, validate, stamp, audit), `ReactiveSpec` and `ParamSpec` (the connector file's computation), `PythonRunner` (a pool, with fan-out and `Reduce`) and `JavaRunner` (a `ComputeEngine` in the server), `Triggers`, `Coalescer`, `SeenEvents`, `Watermark`, `ResultCache`, `Sandboxes`, `RequestEvents` (a request's events to its owner only), `ReactiveHub` and `ReactiveHost` (what the server provides); `samples.VectorSumEngine` (the Java twin of the sample `sum-vectors`) |
| `drishti_engine_python` (drishti-platform-engines `python/worker/src`, listed in `index.txt`; the framework reads it from the `worker` classifier jar of `engines-python`) | the worker package, pure Python (pyarrow required): `contract` (`Engine`, `Request`, `Inputs`, `Progress`, `Result`, `ComputeError`, `register_cache`), `frames` (table files through pyarrow), `worker` (the loop the supervisor starts; the sandbox and limits are the supervisor's `guard`), `items` (the pool `python`'s engine: code people write, Python items, Python-driven tables, Notebook cells, in the strict sandbox: [rupaka/NOTEBOOK_AND_PYTHON.md section 19](../architecture/ARCHITECTURE.md#291-one-python-runtime)), `pivot_fn` (the pivot functions' worker), `samples.vectors` (echo, sum, sum of vectors), `samples.paths` (`PathSumEngine`: the sample reactive connector's sum of P&L paths, the shape of its Java twin) |

### The worker protocol

The supervisor starts `python -I -B boot.py drishti_engine_python.worker --engines <module:Class,...> [--path DIR]... [--threads N] [--host-site]` with an empty environment (no credentials), the mode, the isolation and the limits in its environment, and the package on its code path. With
`--isolate strict` (a pool's `isolation: strict`; Linux, fork mode) the worker leaves the network at start and each request's child is held by
Landlock to its scratch folder and the Python installation; where that cannot be had, the worker says why and does not start. One JSON object per line:

| Direction | Message |
|---|---|
| worker → server | `ready` (pid, mode, Python, SDK version, its isolation, each engine's kinds), once |
| server → worker | `run` (`id`, `engine`, `kind`, `params`, `user`, `roles`, `viewSignature`, `cls`, `seed`, `scratch`, `inputs`: name → `in/<name>.arrows`, or `in/<name>` for a file handed over as it is, `chunk`, `cpuSeconds`) |
| worker → server | `started` (the pid running it: the fork child, which the supervisor kills alone at a timeout or cancel) |
| worker → server | `progress` (`data`: the engine's partial result), any number |
| worker → server | `result` (`rows`, `tables`: name → `out/<name>.arrows`, `files`: name → `out/<name>` handed back as it is, `meta`) or `error` (`code`: `engine`, `limit` or `failed`; `message`) |
| worker → server | `done` (the worker is free again; in fork mode with the child's exit code or signal) |
| server → worker | `shutdown` |

### An engine

```python
from drishti_engine_python import ComputeError, Engine, Result

class SumEngine(Engine):
    kinds = ("sum",)

    def compute(self, req, inputs, progress):
        t = inputs.table("values")              # a pyarrow.Table, memory-mapped
        if t.num_rows == 0:
            raise ComputeError("nothing to sum")    # shown to the person in these words
        x = t.column("X").to_pylist()
        progress.fraction(1, 1)
        return Result(rows=[{"sum": sum(x)}])
```

### Tests

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
./mvnw clean test -pl :drishti-compute -am -Ddrishti.compute.test.python=<python 3.10+>   # Java: pools, warm mode, fan-out, environments, approvals
# the worker package's own tests are in drishti-platform-engines: <python> -m pytest python/worker/tests
./mvnw test -pl :drishti-compute -Dcompute.excluded.groups=none -Dgroups=load -Dtest=ComputeLoadTest -Ddrishti.compute.load.workers=32
```

Tests that need a worker look for Python in `-Ddrishti.compute.test.python`, `DRISHTI_PYTHON`, then `python3` on the PATH, and the
interpreter needs pyarrow (a named interpreter without it fails the run in words); without any they skip. `EnvironmentTest` also needs `pip` in that interpreter. Fork-mode tests skip on Windows.

### Functions a pack declares

A pack carries Python functions under the `python:` key of its `pack.yaml` (`functions:` with a name, version, entry, inputs, output, `pure`, `pool`, `timeout` and `memory`, and `requires:` for the packages they need). The host lists them in one catalogue with the declared functions of the hosted engines under one reference `<owner>/<name>@<version>`: a person calls a pure one from a Sutra expression with `call('<ref>', {…})`, a Java engine calls any through `context.functions()` ([ENGINE_DEVELOPER_GUIDE.md section 11](ENGINE_DEVELOPER_GUIDE.md#11-calling-catalogue-functions-from-an-engine)), and a Python function calls a Java one with `ctx.call`. Each call runs as the person it is for; compute must be on. The contract (the decorator, the manifest keys, the types, mapped inputs, the retry and switch-off rules) has one home, [the Python runtime guide of the platform engines](https://github.com/drishti-platform/drishti-platform-engines/blob/main/python/README.md#pack-functions-write-declare-call); the operator's side (the table in Admin → Compute → Functions, the figure `functions` in Health, the per-pack log, the CLI `compute functions`) is [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md) and [CLI_REFERENCE.md](CLI_REFERENCE.md#14-compute-contract-and-feed).

### Frames from the lake

`LakeFrames.of(table, snapshot, date, columns, visibleRows)` (drishti-lake-host) makes a frame of the promoted columns of one business date, so the maths and the frame engines can work on lake data without
a query. Number columns are views over the arrays the lake reader handed over (no copy); integers are converted exactly (a value that is not an integer a double carries, or is 2^53 or more, is
refused with its column and row); text columns and the id column are strings. Dates, flags, timestamps and lists are not in frames: ask for the number and text columns only. A lake null is NaN
in a number column, null in a text column, and null in an integer column.

```java
Frame trades = LakeFrames.of("trades", snapshot, LocalDate.of(2026, 12, 14), List.of("PNL", "QTY"), null);
Frame sums = LazyFrame.scan("trades", trades).groupBy("QTY").agg(Expr.col("PNL").sum().alias("PNL_SUM")).sort(SortKey.asc("QTY")).collect();
double mean = Moments.mean(sums.column("PNL_SUM").vec());          // the maths reads the result's own view
```

`LakeFrames` knows no person. The caller passes the rows the person may see as `visibleRows` (ascending row numbers; null is every row) and never asks for a column the person may not read. Frames for people
read through the Data Protocol, which applies the masks and row rules of the reader. The frame runs on the engine `compute.frames.engine` chooses when it goes through `FrameService.collect`.

### Table steps over the Data Protocol

A Sutra entry written `steps: [...]` (language level 1.8, Rachana SPEC 2.16.6) is sent to the host as a plan of the frame contract in the query document (`frame: { plan, sources }`, PROTOCOL 6.7), and
`FrameQuery` (drishti-cap-live-tables, `ComputeConfiguration.frameQuery`) runs it. `LiveTablesController.frameQuery` makes the protocol host read through `FrameQuery.over(liveTables)`, so each table's schema
and listing say `frame` in `can`; without the bean (no compute) a table cannot run steps and the query is `rdp.query.unsupported`. The caller's rights are the provider's own: each source table is read with
`TableProvider.rows` for the caller, so nothing outside the caller's row rule or under a mask reaches the plan; the plan is checked against those frames before it runs. The limits are `FrameQuery.Limits`
(`wholeRows` 2,000,000, `queryMs` 10,000, `steps` 32, `pageRows` 10,000: the protocol's defaults). Test it with `FrameQueryTest` (a provider with a row rule and a masked column, a real non-admin principal)
and, on the lake's stores, `LakeFramesStoresParityTest` (Delta and Iceberg, on disk and in memory, one answer).

A source is read **by columns** when the provider can (`ColumnAccess`, implemented by `LiveColumns` for a kind's own live table; `FrameQuery.over(liveTables)` finds it): the typed arrays its store holds
(`KindBindings.Store.columns`, one read; `project` is written over it) become the frame's columns, with no row held as a map. The caller's view is the authoriser's own (`DrishtiAuthoriser.columnView`:
the same refusal, the same masks, the same row rule as one `RowPredicate` object); the rule is tested in one columnar pass (`RowPredicate.visible`: per row the rule's fields fill one reused row, then the
rule's own `test`; the verdict is kept per distinct tuple of values, up to 4,096, for a rule that is only comparisons and logic, never for one with a call). A masked column is never asked of the store for
the frame (a rule may read it for the cut). Only the columns the plan names are read when a `select` or `group_by` sits above its scan. The rows come in the order of the key's text, as the rows of the table
do. Everything else is read as rows (the reference, and the answer must be the same): a refused viewer, a table made in code (a FORM's result, an MCP feed), a table-level condition, a store the table does not
page from (peers, read whole), a key that is not text, masked values inside other columns (`drishti.security.mask-copies`), a live change applied for the reader over the store, or a field the store does not keep
as a column. `FrameQuery.counters()` counts `columnar`, `rows` and `fallback.<reason>`. Tests: `RowPredicateVisibleTest` (300 seeded rules over 2,000 seeded rows: columnar = the rule's own test, memo on and
off), `FrameQueryColumnarTest` (the same plans, five viewers, columns = forced rows) and `FrameQueryLoadTest` (the bars: a query at most 2 x (the store's read + the plan alone) for an administrator, at most 3 x for a
rule of at most 4,096 tuples, and the heap beyond the plan's own at most 2 x the typed columns).

### Static asset names and the one namespace

The console's static files, scripts and styles share pages with other libraries (vendored ones) and, embedded, with a host's own. So that
nothing of ours collides with theirs:

* **Files.** Every file we write under `drishti-console/web/static/` (`js/`, `js/build/`, `css/`, `img/`, `img/guide/`, `img/icons/`, `calc/`
  and the web manifest) is named `drishti_<name>.<ext>`: the rest of the name says what it is (`drishti_rupaka-runs-tab.js`,
  `drishti_tokens.css`, `drishti_logo.png`). The Calc module `calc/drishti.py` is already ours by name. Vendored libraries
  (`static/vendor/`, listed in VENDOR.md) keep their own names, and a published renderer version (`static/render/<version>/`) is never
  changed.
* **One global.** Our scripts put one name on `window`: `Drishti`. A script that exports something starts with
  `(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis);` and sets
  `window.Drishti.<name>` (`Drishti.workbench`, `Drishti.Busy`, `Drishti.pivotEngine`, `Drishti.drsMessage`). The root-scoped
  behaviours register under `Drishti.modules` and the report code under `Drishti.bi`. One name stays on `window`, because the published
  renderer and Elements versions read it: `drishtiGeo` (the map).
* **Events, storage, elements.** A custom event is named `drishti:<what>` (`drishti:bi-reload`, `drishti:navigate`); a browser storage
  key starts `drishti.` or `drishti-`; a custom element is `drishti-<name>`.
* **Classes and data- attributes.** A new CSS class is `drishti-<name>`, never a generic word. The generic classes the sheets already
  define (`on`, `ok`, `mono`, `pill`...) and the data- attributes other libraries also read (`data-theme`, `data-state`, `data-target`,
  `data-action`, `data-toggle`...) are shared with the published renderer and Elements versions, so they keep their names while those
  versions are served.
* **Addresses.** The embed routes keep their public names (`/embed/v1/js/<name>.js`, `/embed/v2/js/<name>.js`, `/embed/v2/css/<name>.css`
  serve `drishti_<name>`), and `/static/js/<name>.js` or `/static/css/<name>.css` for a name without the prefix answers with the
  `drishti_` file: what a page pinned to an older renderer version asks for.

`drishti-console/tests/test_asset_names.py` refuses a new file, global, event, storage key or custom element without the prefix, and a new
generic class or third-party data- attribute. `tools/dev/asset_prefix.py` makes the change on any checkout (`scan`, `apply`, `check`), from
the mapping in `tools/dev/asset_prefix_map.yaml`; a second run changes nothing.

## Known limitations and workarounds

The list of what to know before deploying, with the Linux and PowerShell commands for each workaround, is in [the deployment and QA guide](../DEPLOYMENT_AND_QA_GUIDE.md#known-limitations-and-workarounds). For a module built from the quickstart, give both `DRISHTI_HOME` and `-Ddrishti.home` as full paths; for large dates, a date's build is limited to 600 seconds (`DRISHTI_MARKET_RISK_REQUEST_SECONDS`).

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

# The kernel and its modules

This document describes how Drishti is divided into a kernel, a console and modules: the kernel and its API, the signed module package
(`.dmod`), loading, data binding, the distribution file, the Module SDK, a module's pages, what happens when a module is taken away,
configuration resolution, the access model and the distributions. The overview of the four parts (kernel, module, engine, connector),
what each may see and what the kernel guarantees is [MICROKERNEL.md](MICROKERNEL.md); the lifecycle and health of every part is
[LIFECYCLE.md](LIFECYCLE.md); the switch ledger is [SWITCHES.md](SWITCHES.md).

This is the one home for the three blocks, the module package, loading, data binding, distributions, the SDK and the console tier. It builds on what is already
built and does not repeat it: the access chain (licence → module → lens → function → permission) and the registry are
[the access model](#19-the-access-model-licence-module-lens-function-permission); the boundary, the dependency rules and the layout are
[section 21](#21-modules-the-boundary-between-the-core-and-a-module); the JavaScript libraries are
[ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.1.0/docs/DESIGN.md); the lakes and connectors are [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md); the lenses are [LENSES.md](LENSES.md).

Worked examples (files, not product code) are in `docs/architecture/kernel-and-modules/examples/` (a distribution file, a console configuration, and the site's bindings, placement and identity map); the screens' mock-ups in `docs/architecture/kernel-and-modules/mockups/`
(`docs/architecture/kernel-and-modules/mockups/` holds them as static pages). The developer path is section 8, a module's own pages section 9,
Elements section 11, and what happens when a module is removed section 12.

## Contents

- 1. [The three building blocks, goals and principles](#1-the-three-building-blocks-goals-and-principles)
- 2. [The kernel](#2-the-kernel)
- 3. [The module package (`.dmod`)](#3-the-module-package-dmod)
- 4. [Loading](#4-loading)
- 5. [Data needs and connector binding](#5-data-needs-and-connector-binding)
- 6. [The distribution file (white label)](#6-the-distribution-file-white-label)
- 7. [Lifecycle and tooling](#7-lifecycle-and-tooling)
- 8. [The Module SDK and the developer path](#8-the-module-sdk-and-the-developer-path)
- 9. [Module UI and the developer's own pages](#9-module-ui-and-the-developers-own-pages)
- 10. [The Drishti Console](#10-the-drishti-console)
- 11. [Drishti Elements: the controlled UI statics](#11-drishti-elements-the-controlled-ui-statics)
- 12. [Taking a module away: everything disappears](#12-taking-a-module-away-everything-disappears)
- 13. [Security](#13-security)
- 18. [Configuration resolution: packs, connectors, bindings and inbox rules](#18-configuration-resolution-packs-connectors-bindings-and-inbox-rules)
- 19. [The access model: licence, module, lens, function, permission](#19-the-access-model-licence-module-lens-function-permission)
- 20. [Drishti distributions](#20-drishti-distributions)
- 21. [Modules: the boundary between the core and a module](#21-modules-the-boundary-between-the-core-and-a-module)

## 1. The three building blocks, goals and principles

### 1.1 The three building blocks

Drishti is built from three blocks, and every later section of this document hangs off one of
them or off the glue between them. The names below are used throughout; *the kernel*, *the console* and *a module* are their short forms.

![The three building blocks: the Drishti Kernel (Data & BI Kernel), the Drishti Console (Data & BI Console) in front of one or many kernels, and Drishti modules whose server parts the kernel hosts and whose console parts the console hosts; the glue: the shared module runtime, the distribution file, the Module SDK and placement](kernel-and-modules/diagrams/building-blocks.svg)

| Block | What it is | What it owns | Hosts of modules | Sections |
|---|---|---|---|---|
| **Drishti Kernel** (Data & BI Kernel) | the server: a Spring Boot application on Java 25, domain-free | connectors and their bindings, lakes, data load and `.ready`, the Sutra grammar (Rachana), the pivot, BI and aggregation engines, Explain, the registry and access, the cluster (Drishti\*net, placement), audit, and **kernel-managed Python workers** | hosts modules' **server parts** (Java, Python compute, packs, feeds, REST) | 2, 4, 5, 7, 12, 13 |
| **Drishti Console** (Data & BI Console) | the experience tier: a **separate** Spring Boot web application on Java 25 | the shell (header, lenses, themes, keys, Home, Help, search), **Drishti Elements** and the Sutra renderer, the BI and pivot screens, Admin; one console sits in front of **one or many kernels** | hosts modules' **console parts** (declared pages, templates, static files, a module's own Elements library) | 9, 10, 11 |
| **Drishti modules** (`.dmod`) | signed packages built apart from both | packs, Java and Python compute, custom experiences (Sutras first, composed pages, a module's own Elements library), functions, lenses, Home cards, Help, feeds; a module **declares its data needs and never brings connectors** | (is hosted) | 3, 5, 8, 9 |

**The glue:**

- **`drishti-module-runtime`**: one Java library that reads and verifies a `.dmod`, builds a class loader per module, keeps the live route
  table and runs the unload and absence machinery. **One implementation, two hosts**: the kernel uses it for server parts, the console for
  console parts. No dual machinery.
- **The distribution file** (white label, section 6): which modules, brand, theme, lenses, Home and docs; it may differ per console.
- **The Module SDK** (section 8): the kernel API jar, the console API jar, the Elements typings, the harness, the conformance suite.
- **Placement** (section 4.11): which nodes run which part of a module; consoles are nodes with the role `console`.

### 1.2 Goals

| # | Goal | Proof |
|---|---|---|
| G1 | **A domain-free kernel**: general BI and aggregation (packs runtime, Sutras, Rachana, Pivot, BI, tables and models, lakes, connectors, search, Explain, approvals, security, cluster, Elements core) that serves any domain unchanged | the kernel boots and serves BI, Pivot and its own reference data with **no module installed**; `tools/domain_strings_allowed.yaml` is empty |
| G2 | **Modules built and shipped separately**, like Linux kernel modules: one signed file (`.dmod`) per module, compiled against the kernel API only, dropped into a configured folder | a module is built in its own build against the SDK jars and passes its suite against the kernel alone |
| G3 | **A module carries everything its capability needs**: Java compute, services and API; Python compute; packs (kinds, contracts, Sutras, samples); console routes, templates, its own Elements library, CSS on the theme tokens; lenses, functions, Home cards; feeds; Help, guides, tutorials, glossary; settings schema; licence feature | removing a `.dmod` leaves none of its words, page, file, Help page, engine or API anywhere ([ACCESS_MODEL.md section 19.6](#196-guarantees-as-tests), extended to "not installed") |
| G4 | **The kernel controls connectors.** A module declares the *data* it needs (kinds and contracts); the site binds its configured connectors and lake tables to them | no host or credential in any module file, and no connector outside its read-only templates, whose site values are `${...}` placeholders (a packager check, C9); Admin → Data bindings shows every need and what serves it |
| G5 | **White label by configuration**: one distribution file picks modules, brand, theme, lenses, Home and docs | `drishti.finance` and `drishti.public-sector` boot from configuration only, from the same kernel build |
| G6 | **Answers exactly equal** whether a part is a module or in the kernel | each module's own parity tests, bit for bit |

### 1.3 Non-goals

- No public module marketplace or online repository (a site's module repository is not built).
- No third-party connector plugins inside modules, ever (G4). Connector plugins remain kernel extensions (section 2.4).
- No OSGi or JPMS layer: one class loader per module with an explicit export list is enough and keeps Spring and the build simple.
- No second way: a module does not keep an "in the jar" path once it is a `.dmod` (no dual machinery: the development fat jar is a build of the kernel plus modules, not a different loading path; section 4.10).
- No hot load of code (packs and Sutras are hot; code modules load and unload at the next start). Pages, words, menus and
  every other surface **disappear hot** (section 12).

### 1.4 Principles

1. **The kernel knows no domain.** No domain word, engine id, kind, path or package in kernel code, templates, scripts or styles. The
   rule-4 check of [section 21.3](#213-the-dependency-rules) becomes a gate with an empty allow list.
2. **One way. Every domain ships as a module like any other.** No privileged module, no "built-in" path. The content modules (`reference_data`, `external_data`, `news_and_events`)
   are packaged the same way. The kernel's own reference data (the calendar) stays kernel content.
3. **Modules reach the kernel only through the kernel API** (section 2.2): versioned SPIs and services, the Rachana grammar, the
   data-contract format, the Elements core API, the REST namespace given to the module, the event bus. Everything else of the kernel is
   invisible to a module's class loader.
4. **Modules never depend on each other's internals.** `requires:` names a module and a version range; a module may use another's
   *published kinds and functions* (data), never its classes.
5. **Standard libraries, standard formats.** The package is a zip with a SHA-256 hash list; YAML manifests; JSON Schema for settings;
   ES modules and `.d.ts` for JavaScript; semver for versions; data in JSONL and Delta/Iceberg via their official libraries.
6. **Secure by default.** A package whose files do not match its hash list is refused; licences decide
   what loads; Python runs in the kernel's sandbox; module assets live under a strict CSP; **secrets never enter a module**.
7. **Elements, never bespoke UI.** A module's screens are Sutras first, then composed pages, then its own Elements library (section 9), all built from Drishti Elements on the kernel's theme tokens ([ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.1.0/docs/DESIGN.md)).
8. **Declared, so removable.** Everything a module shows or offers (routes, words, menus, cards, Help, jobs, SPIs) is declared and
   registered by the kernel, never by module code at import; removing a module withdraws the declarations, so it is absent everywhere
   (section 12).
9. **Refused means absent, with the reason.** A module that fails a check is not loaded at all; Health and Admin → Modules say why in
   words.

### 1.5 The Linux analogy (the owner's frame)

![The Linux-module analogy: kernel, .ko, vermagic, modinfo, modprobe, signing, insmod/lsmod, taint, drivers, distributions mapped to Drishti](kernel-and-modules/diagrams/linux-analogy.svg)

| Linux | Drishti |
|---|---|
| kernel | the Drishti Kernel (the Data & BI server with its connector plugins) |
| desktop environment over the kernel (one desktop, several machines over X or a remote session) | the Drishti Console: a separate process, in front of one or many kernels (section 10) |
| `.ko` module | `.dmod` module package |
| module ABI, `vermagic` | the versioned kernel API and the manifest's `kernel:` range |
| `modinfo` | `module.yaml` (and `drishti.py module inspect`) |
| `depmod` / `modprobe` dependency resolution | `requires:` with version ranges, resolved before loading |
| module signing, Secure Boot | the hash list checked at every start (publisher signatures are not built), licence through the registry |
| `insmod` / `rmmod` / `lsmod` | copy or remove the `.dmod` file and restart; `drishti.py module list`, Admin → Modules |
| taint | Health marks a module loaded from a development folder |
| device drivers talk to hardware via the kernel's bus | modules read data via kernel **bindings**; connectors are the kernel's drivers |
| distribution (Debian, Fedora) | distribution file (`drishti.finance`, `drishti.public-sector`) |

## 2. The kernel

![Kernel, modules, distributions: distributions pick modules; modules plug into the kernel through the kernel API; connectors are the kernel's drivers](kernel-and-modules/diagrams/layers.svg)

### 2.1 What is in it

The kernel's Maven modules are listed in [MICROKERNEL.md](MICROKERNEL.md) section 1. Besides them the kernel is made of the library modules under `compute/`, `lake/`, `net/` and `plugins/` (the pivot and compute engines, the lake hosts, Drishti\*net, Flight and the connector plugins). The kernel also carries the core pack (calendar and generic entities), GLEIF reference data, the compute-demo pack, its own Help (generic guides and tutorials), the CIO and oversight lenses and the default theme. The module runtime, `drishti-module-runtime`, is shared with the console host (section 10).

**Not in it, because it is the Drishti Console** (a separate application, section 10): the shell, command line, Home, the Pivot, BI, Build,
Notebook and Admin screens, the Help centre, search, embed and phone pages, and **Drishti Elements** with the vendored libraries
(section 11). The kernel answers their questions over its REST API; it serves no page and no UI static file.

**Not in it, because they are modules:** a module's compute jars, its console parts and Elements library, its
packs (now in each module's own `packs/` folder), their lenses, lakes, BI content, feeds, guides and tutorials. Each of those is a
module.

### 2.2 The kernel API

The kernel API is a **published, versioned contract**: what a module may compile against and rely on. It is one version number for
the whole surface, `kernelApi: MAJOR.MINOR`, separate from the product version (its current value is in `kernel-api.properties`, [MICROKERNEL.md](MICROKERNEL.md) section 5.1).

| Surface | Form | Where |
|---|---|---|
| Java SPIs and services | `drishti-kernel-api-<v>.jar` (interfaces, records, annotations only; no implementation) | section 2.3 |
| Python compute API | `drishti_kernel` package (the compute SDK's item, frame and result types; the sandbox's rules) | section 4.6 |
| Rachana and Sutras | grammar version `rachana: 1.2` (already in every Sutra) | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md) |
| Data contracts | contract format `contract-format: 1` (the `*.contract.yaml` shape the packs use today) | section 5.2 |
| Elements core | `@drishti/elements-core` etc.: ES modules + `.d.ts`, the theme tokens | [ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.1.0/docs/DESIGN.md) |
| Console API (the Drishti Console's half, versioned as `plugin-api`) | `plugin.yaml` format 2 (routes, words, menus, cards, slots, the API proxy list) and `drishti-console-api-<v>.jar` (the Java context-builder interface); replaces format 1 and the hooks of `core/plugins.py` | sections 4.7, 9, 10.4 |
| REST | the namespace a module is given (`/api/v1/<module api>/…`) and the kernel's public endpoints | section 2.5 |
| Events | the kernel event catalogue | section 2.6 |
| Manifest | `module.yaml` format 1 | section 3.3 |

**Versioning rules.**

- **Semver on the kernel API**, not on the product: a MINOR adds (a new SPI, a new optional method with a default, a new event); a MAJOR
  removes or changes. The product version and the kernel API version are both printed on About, Health and `drishti.py module list`.
- **Deprecation over one release** (the rule): a deprecated element keeps working for one product release, logged once per start
  and listed on Admin → Modules against each module that still uses it ("market_data 1.0.0 uses `HealthFigures.contribute(Map)`, deprecated,
  gone in the next release"); the next release removes it and bumps MAJOR.
- **Compatibility range**: the kernel declares `kernelApi: MAJOR.MINOR` and `serves: [previous minor, current minor]` (the current minor and the one before it within
  the major). A module declares a range, for example `kernel: ">=1.0 <2.0"`. A module is loadable when its range contains the kernel's `kernelApi` and its
  lowest bound is not older than `serves`' lowest (the `vermagic` check, section 4.3).
- **The SDK jar is the contract**: anything not in `drishti-kernel-api` is not API, even if public in `drishti-server`. An architecture
  test fails a module class that imports anything else of `com.ash.drishtiplatform.framework..` (section 4.4).
- **API diffs are generated** each release (`japicmp` on the API jar, a `.d.ts` diff, a manifest-schema diff) and a MAJOR change without a
  MAJOR bump fails the gate.

### 2.3 The SPIs

**Existing SPIs.** Each lives in `drishti-kernel-api` under
`com.ash.drishtiplatform.api.kernel.*` or at its own home, as listed.

In `drishti-kernel-api` (the jar is on the class path of the kernel modules, `ApiSurfaceTest` pins its surface):
`ViewAugmenter`
(`kernel.view`), `Explainer`, `ExplainRequest`, `Explanation` (`kernel.explain`), `Principal` (`kernel.security`), `ShardedMeasure` and
`ShardGather` (`kernel.shard`), `CapacityFigures`, `HealthFigures`, `OfficialResults`, and `DomainVocabulary` (`kernel.vocabulary`).
The pivot types are in `drishti-analytics-api` (`api.analytics`: `AggFunction`, `Kind`, `Batch`, `ModelQuery`, `ModelQueryPort`; `api.analytics.preview`: `PivotProvider`, `PivotSourceProvider`, `PivotView`, `AggregationPlan`, `Dim`, `Viewer` and the rest).
Still at their own homes, off this jar: `FunctionProvider` (its `EvalContext` carries the formats), `CacheGroup`/`CacheReport` (Caffeine and
`MemoryBudget` in their shape), `ApprovalSource`, `FlightForm` (Arrow types); `SourcePlugin`, `StorageProvider` and `ProviderFactory` are kernel-only.

| SPI (today's home) | What a module contributes | Example |
|---|---|---|
| `ComputeEngine` (`drishti-api`, `com.ash.drishtiplatform.api.compute`: the one engine interface, its switch and the reactive computation) | a compute engine with its switch, words and health | a module's compute engine |
| `PivotProvider` (`engine-analytics` spi) | measures the pivot engine computes per cell (non-additive totals) | a measure that is not a plain sum, by any grouping |
| `PivotSourceProvider` (`server.pivot`) | a source the pivot asks before the tabular provider | a module's own data source for the pivot |
| `FunctionProvider` (`drishti-rachana` el) | Rachana functions | a module's own functions in BI and Sutras |
| `ViewAugmenter` (`drishti-engine`) | fields added to a kind's view as the page opens | a module's computed fields on an entity page |
| `Explainer` (`server.explain`) | the Explain drawer's formula, inputs and lineage for its numbers | a module's own figures |
| `CacheGroup` / `CacheReport.Owner` (`server.caches`) | caches the kernel reports and clears in order | a module's date caches |
| `ApprovalSource` (`kernel.approvals`) | items in the Approvals inbox | a module's sign-offs |
| `ShardedMeasure` (`server.shard`) | a measure computed across shards | a module's measure across a cluster's shards |
| `FlightForm` (`server.flight`) | an Arrow Flight descriptor it serves | a module's tables out over Flight |
| `CapacityFigures` (`server.capacity`) | its rows in the capacity planner | a module's memory and time per date |
| `HealthFigures` (`server.api`) | figures in Health | a module's own health figures |
| `OfficialReaders.OfficialResults` (`drishti-packs`) | published results lakes it reads | a module's own published results lakes |
| `SourcePlugin` (`drishti-api`) | **kernel only** (section 5.7): a module's computed kinds are `KindProvider`s | — |
| `StorageProvider` (`lake-io`), `ProviderFactory` (`drishti-ai`) | **kernel only** (storage back-ends, LLM providers) | — |

**Module SPIs:**

| SPI | Purpose | Example |
|---|---|---|
| `DrishtiModule` | the module's entry point: `start(ModuleContext)`, `stop()`, `health()`; the context gives the kernel services below, its settings and its data folder | a module's `DrishtiModule` class |
| `ModuleContext` services | `Kinds` (read and subscribe to bound kinds **as the person**), `KindWriter` (write produced kinds to their bound target), `ModuleSettings`, `audit`, the module's data folder, the business date, and `Kernel` (the typed services below). A module gets **no secrets** (section 13.4) | a module reads its bound kinds through `Kinds` |
| `KindProvider` | answers a kind the module **computes** (replaces modules' `SourcePlugin`s and the reactive-connector Java runners): fetch, search, subscribe; inputs read through `Kinds` | a kind derived from other kinds |
| `ModuleSettings` | binds the module's `settings/schema.json` to a typed record; validated at start and on change | a module's own windows, roots and defaults |
| `AiToolProvider` | tools the AI assistant may call, each tied to a function (off function = no tool) | a tool that answers a question about the module's data |
| `HomeTable`, `MeasureSource` | a module's own role-Home tables (served to the Homes it names) and measure source (figures and followed measures) | market data: `market_moves`, engine `marketdata` |
| `@ModuleApi` | marks the module's controllers; the kernel mounts them under the module's namespace (section 4.5) | `/api/v1/<prefix>/**` |

The Java SPIs are discovered with `ServiceLoader` **inside the module's class loader** (`META-INF/services/…` in the module's jars) and,
for Spring beans, through the module's own child application context (section 4.4).

**The kernel's typed services** (`com.ash.drishtiplatform.api.kernel.services`, kernel API). A module reads what a client reads through one
bean, `Kernel`, in process: no HTTP call to its own server. `Kernel.person()` copies the person of the request in hand (user, display
name, administrator or not, roles, lens, date box and known-at, the scopes of a personal API token); the copy is usable from any thread,
and every service takes it explicitly (no thread local, nothing per person in a static or a shared cache; `Kernel.cache` keys on
`Person.key()`). A `Person` the kernel did not make is refused. Each service answers what the REST path it replaces answers for the same
person, **by the same body**: the controller and the typed service call one method, and a typed service never calls a controller.

| Service | Replaces | The body both call |
|---|---|---|
| `records().search(p, query)` | `GET /api/v1/search` | `Searches.search` (row rule joined, masks, the edition, the cluster's shards) |
| `records().raw(p, ref)` | `GET /api/v1/entities/{kind}/{id}/raw` (empty where the path answers `DRS-1001`) | `RecordReads.raw` |
| `history().series(p, ref, path, days, to)` | `GET /api/v1/history/{kind}/{id}/series` | `RecordReads.series` |
| `dates()` | `GET /api/v1/business-date` (`current`, `selected`, `live`) | the server's business dates (`drishti.business-date.*`, a fixed `today` included) |
| `settings().of(p)` | `GET /api/v1/me/settings` | `MySettings.of` |
| `live().query(p, query, limit)` | `GET /api/v1/rdp/searches` | `FormResults.answer` |
| `pivots().inline(p, request)`, `pivots().figures(…)` | `POST /api/v1/pivot/inline` | `PivotInline.inline` (the engine switch, the edition's `PIVOT`, the audit row) |
| `lenses().block(lens, block)` | a block of `config/lenses/<module>/<lens>.yaml` | `KernelLenses.whole` |
| `access()` | the entitlements a REST path applies (`requireOpen`, the masks) | `Entitlements` |
| `operations()` | one module asking another (below) | the provider's `@Operation` method; with `rest`, the method its REST path's controller calls |

What each door of a REST path does for a typed call:

| Door | Typed call |
|---|---|
| `TokenFilter` (identity, token scopes) | the identity is copied into `Person`; each service checks the scope of the path it replaces against the same table (`TokenScopes`), refusing `403 DRS-5002` with the filter's words |
| Entitlements, masks, row rules | inside the body, as the controller applies them |
| `AsOfResolver` (date box, known-at), the lens header | values of `Person` (the header, else the query parameter, as the REST paths read them) |
| A refusal | the status, code and words the REST path answers, from the one exception table (`ApiExceptionHandler.problem`) as `Kernel.Refused` |
| The access log (`AccessRecorder`) | a search, a raw record and a series are recorded as their REST reads are |
| Time | a read runs on its own (virtual) thread and is given 60 s, then refuses `503 DRS-5003` |
| `EngineGateFilter`, `ModuleGateFilter`, `PlacementGuardFilter` | the kernel's services run on every node and have no engine switch of their own; an operation passes all three (below) |
| `RequestsInFlight`, `RequestActivity` | not counted again: the request that made the typed call already holds its slot |
| `PathGuard`, `RequestSizeFilter` | not applicable: no path, no body |

**Operations: one module asks another.** A module serves an operation from a bean of its own child context (the module keeps its child
context): a method `@Operation(value = "scope.summary", rest = "POST /api/v1/<prefix>/scope/summary")` of the shape `(Person, <request record>) ->
<answer record>`. When the module starts, the module runtime's wiring registers every such method of its context's own beans as
`<module>:<name>` (`OperationRegistry`), and withdraws them first when it unloads; two of one name in one module stop its start, both named.
A consumer declares an interface of its own, each method `@Operation("name")` on `(Person, <its request record>)`, and asks
`kernel.operations().of("<module>", MyView.class)`: the request is converted to the provider's record and the answer back by field name
(the kernel's `ObjectMapper`), so neither module sees the other's classes. `available(module)` says whether the module is loaded, on and
serves operations here.

`rest` names the REST path the operation answers as; a call passes that path's doors, in the REST path's order, with its answers (one rule
each, shared with the filter):

| Door | An operation |
|---|---|
| `TokenFilter` (token scopes) | the scope of `rest` (`403 DRS-5002`); an operation without `rest` is checked as `POST /api/v1/net/modules/operation/{module}/{name}`, which no API token holds (`token-never`) |
| `ModuleGateFilter` | the module off (`404 DRS-1025`), its function waiting for data (`409 DRS-1035`), off (`404 DRS-1026`) or not the person's (`403 DRS-1027`), in the gate's words; without `rest`, the module's switch alone |
| `PlacementGuardFilter` | the part that answers `rest` (the module's `api` part without it): placed here, it runs here; placed on another node, it is asked there (`POST /api/v1/net/modules/operation/{module}/{name}`, signed with the cluster key, for the same person: identity from the on-behalf-of claims, lens, date box, known-at and token scopes in the body), once, and runs or is refused there; no placed node up, or the node does not answer: `503 DRS-1032` in the guard's words |
| `EngineGateFilter` | the engine whose `api:` prefix holds `rest`: running here, the call is counted while it runs (switching the engine off drains it); running on another node, the call is asked there; else `404 DRS-1020` (`502 DRS-5052` when that node does not answer) |
| A refusal, the time | as every typed call: the provider's exception mapped by `ApiExceptionHandler.problem` to `Kernel.Refused`, 60 s on its own thread (`503 DRS-5003`) |
| The access log | every call that runs, is forwarded or is refused here: action `operation`, the module, the name, the outcome, the date box |
| `RequestsInFlight` | not counted again: the request that asked holds its slot; a call asked on another node is a request there and counted there |

An operation nobody serves here refuses `404 DRS-1020`. `OperationsTest` holds the parity, typed against REST, row by row (a local call,
the module off, the engine off, a read-only API token on a write, the provider's own refusal, a name served twice, the module withdrawn);
`OperationsClusterTest` an operation placed on another node (the same answer as the REST path through this node, computed there only) and
that node down (the same `503 DRS-1032`).

**Data quality: `kernel.quality()` (kernel API 1.2).** A module reports what its intake refused as a `Finding` (kind, business date, rule,
`warn` or `hold`, rows checked and failing, words, at most 20 sample keys): `kernel.quality().report(finding)`; the kernel keeps it as a result of
the kind and date and opens or resolves its issue. `state(kind, date)` answers `passed`, `warned`, `failed`, `held`, `checking` or `not-checked`.
Before an official publish a module calls `requirePublishable(inputKinds, date)`, which throws `Kernel.Refused` (`409 DRS-4091`) while an input is
under a data hold or still being checked. Without the data quality capability `quality()` is `Quality.NONE`: nothing is kept and everything is
publishable. An engine reports the same through its answer (`Answer.findings`, engine API 0.1.12). See [DATA_QUALITY.md](../guides/DATA_QUALITY.md).

`TypedCallParityTest` holds the parity: every call the Homes make, typed and over REST, for an administrator, a masked role, a
row-ruled role, a role the kind is closed to, a lens, an earlier date box, another language, a read-only API token and a scoped one, several
people at once, and again with the business today fixed. The market-data Home calls these services: a module's Spring
context takes `Kernel` from the kernel's context (or asks `ModuleContext.kernel()`), the Home's controller asks for the person of the
request (`Kernel.person()`), and every read is a typed call of that person. No module calls its own server over HTTP (`NoLoopbackTest`);
a Home reaches another module's engines through operations.

### 2.4 What stays kernel-only, and why

| Kernel-only | Why |
|---|---|
| Connector plugins (`SourcePlugin`), storage providers, the lake formats | the site's data, credentials and network belong to the site's administrators; one place to secure and audit them (G4) |
| Identity, RBAC, the licence check, the registry's model | one trust point ([ACCESS_MODEL.md section 19.2](#192-one-registry-asked-by-every-layer)) |
| The Python runtime, its lock file and sandbox | one runtime ([ARCHITECTURE.md section 29.1](ARCHITECTURE.md#291-one-python-runtime)) |
| In the Drishti Console, never in a module: the shell, menus, Help centre, search, Drishti Elements and every vendored library | one look, one search, one Help, one controlled set of UI statics (section 11) |
| The database schema files | no migrations, two complete schema files; modules keep state in files under their data folder or in kinds |

A new connector type (say, a reader for a binary file format) is a **kernel extension**: a connector plugin jar shipped with the kernel or added to the
kernel's `plugins/` folder by the site, signed by the kernel's publisher key; never part of a `.dmod`. A module that needs such a format
says so in its data needs (`formats: [xyz]`), and Admin → Data bindings shows *no connector of type xyz is installed*.

### 2.5 REST namespaces

| Prefix | Owner |
|---|---|
| `/api/v1/{admin,bi,pivot,tables,packs,sutras,views,entities,search,explain,approvals,changes,export,flight,modules,functions,…}` | kernel (the about 100 prefixes of today) |
| `/api/v1/<api>/…` | a module, `<api>` declared in its manifest (`api.prefix: market_data` for market_data); unique across installed modules, refused when it clashes with the kernel's list or another module's |
| `/api/v1/admin/modules`, `/api/v1/admin/bindings` | kernel: module and binding administration (sections 5, 7) |
| `/m/<module>/static/<version>/…` | console: a module's static files (section 4.7) |
| `/m/<module>/…` pages | console: a module's pages (declared routes, section 9.8); a declared `alias:` keeps a current address (an old address kept for a moved page), checked against the reserved names, refused on clash |
| `/m/<module>/api/…` | console: the console's API proxy to the owning kernel's `/api/v1/<api>/…`, declared endpoints only, as the person (section 9.5) |
| `/k/<kernel>/…` | console: a kernel page on a named kernel when the console fronts several; absent with one kernel |

### 2.6 Events

One kernel event bus (in process, gossiped over `drishti-net` where marked). Modules subscribe through `ModuleContext.events()`; a module
may publish only events under its own id (`<module>.*`).

| Event | Payload | Typical module use |
|---|---|---|
| `data.loaded` | lake, table, kind, business date, batch id, rows | a module rebuilds a date when its input kind lands |
| `data.changed` | kind, ids or range, cause (correction, restatement) | a module recomputes what depends on the kind |
| `binding.changed` | kind, old and new source | a module drops caches for that kind |
| `date.rolled` | new business date | hot file prepared |
| `module.started` / `module.stopped` / `module.refused` | id, version, reason | a dependent module reacts |
| `settings.changed` | module, keys | a module reloads its settings |
| `approval.decided` | item, decision | a module's sign-off |
| `cache.invalidated` | group | — |
| `function.switched` | word, on/off | AI tools refreshed |

### 2.7 How the kernel is versioned and shipped

- The kernel ships as `drishti-kernel-<product version>.jar` (the thin jar) with its connector plugins and the kernel's content. The
  **Drishti Console ships separately** as `drishti-console-<product version>.jar` with Elements and the vendored libraries (section 10). Its `kernelApi` and `serves` are in `/public/about`.
- A **distribution build** (section 6.6) is the kernel, the console and the `.dmod` files the distribution names, in one archive; the modules stay
  separate files inside it.

## 3. The module package (`.dmod`)

### 3.1 File format

- A **zip** (ZIP64 allowed) named `<id>-<version>.dmod`, e.g. `market_data-1.0.0.dmod`.
- `META-INF/DMOD.MF` lists every entry with its SHA-256. An entry not listed, or listed with another hash, refuses the whole module.
  `META-INF/DMOD.SIG` and `publisher.pem` are reserved for a publisher signature, which is not built (section 13.1).
- Uncompressed `module.yaml` first in the archive, so `module inspect` reads it without unpacking.
- No executable native binaries (`.exe`, `.so`, `.dll`, `.dylib`) at the top level of `python/` or `console/` (Windows QA rule: a module
  runs on Java and the kernel's Python only); native code a jar bundles (JavaCPP) is allowed and declared (`native: true`), and refused on a
  site that forbids it.
- Installed **unpacked** into `<modules.dir>/<id>/<version>/` (read-only to the server process), with the original `.dmod` kept beside it for
  verification at every start.

### 3.2 Folder layout

![Anatomy of a .dmod: manifest and trust, code, data (kinds not sources), experience, content and settings; never connectors or credentials](kernel-and-modules/diagrams/dmod-anatomy.svg)

<!-- module-layout:begin -->
```
<id>-<version>.dmod
├── module.yaml                       the manifest (section 3.3)
├── META-INF/                         DMOD.MF (hashes) · DMOD.SIG (Ed25519) · publisher.pem
├── dataload.yaml                     how its data is loaded (kinds, files, dates)
├── README.md                         what it is, its kinds and words (generated)
├── functions.yaml                    its command words and the APIs behind each
├── packs/                            its packs, exactly the pack folders (pack.yaml, contracts/, sutras/, samples/, python/, guides/)
├── console/                          plugin.yaml, templates/, static/ (drishti_*.js, drishti_*.css), help.yaml, pivot-presets.yaml
├── data/                             its needs (needs.yaml) and its test data (testdata/)
├── docs/                             guides/, tutorials/, img/, help pages, knowledge/, contracts/, guide_data.yaml, README.md
├── guides/                           its guides and tutorials as documents of their own
├── examples/                         its worked examples (examples/<name>/, served by the console part: Studio, the workbench, the designs)
├── connectors/                       connector templates (never a credential)
├── mappings/                         its source-to-kind mappings
├── blotters/                         its live result-set declarations
├── elements/                         its own Elements library, elements/<lib>/ (ES modules, CSS on tokens, manifest)
├── lenses/                           its lenses (lenses/<lens>.yaml: modules, functions, cards, chips; menus, Home, Help)
├── homes/                            its Home pages and measure/panel files
├── reports/                          regulatory report definitions
├── java/                             its jars, each project in java/<project>/ (own class loader, the kernel API only)
├── lib/                              its third-party jars
├── python/                           its Python package(s) (python.path), the wheels it vendors and python.host-requires; its engines are named in module.yaml engines.python (python.engines and python.pool are the old form)
├── cli/                              its command-line groups (cli/<name>.py), read by tools/drishti.py
├── engines/                          the settings of each engine it ships (engines/<id>.yaml); for engines.python each engine's descriptor (engines/descriptors/<id>.engine.yaml) and kit certificate (engines/<id>.certificate.json); else the engine JARs named in engines.jars (engines/*.jar)
├── lakes/                            its lake forms: tables only, no location
├── rupaka/                           reports, boards, notebooks, python, themes (Rūpaka items)
├── tables/                           tables and models (<domain>/<name>.table.yaml, .model.yaml)
├── feeds/                            feed definitions and their refresh scripts
├── settings/                         schema.json (JSON Schema 2020-12) and defaults.yaml
├── tokens/                           token-scopes.yaml, its API token scopes
├── i18n/                             message bundles
├── tests/                            its conformance and acceptance tests (run by `module verify --deep`; never loaded by the server)
├── apps/                             its promoted applications, apps/<name>/ (an approved application: its document, pages/, tests/, app.lock, review.json, bundles/), named in module.yaml apps:
└── NOTICES/                          LICENSE, THIRD-PARTY-NOTICES.md
```
<!-- module-layout:end -->

This tree is generated from the one layout list, `module-layout.yaml` (its `content` names and their `describe` lines; `docs generate --check` fails on a stale tree).
A name at a module's top that the list does not hold is left out of the package and said so (section 8.10).
A module that still has the folder `bi/` or the manifest key `bi:` is refused at start (V1) in words naming `rupaka/` (and the module's own `tables/` for its `bi/tables/`); nothing is read from the old name. A site's items folder `<site>/bi` beside the default `<site>/rupaka`, and a pack's `config/bi` (a pack archive's BI content), are refused the same way.

The shipped modules' trees are the folders `modules/<id>/`.

### 3.3 The manifest (`module.yaml`)

The manifest grows from today's `META-INF/drishti/module.yaml` (id, domain, title, feature, requires, contributes); it is still read only by
the registry (other kernel parts ask the registry). Every field:

| Field | Required | Meaning |
|---|---|---|
| `format` | yes | manifest format, `1` |
| `id` | yes | the module id, unique (`market_data`); also the folder, the class-loader name, the events prefix. **The id rule** is one pattern, `[a-z0-9][a-z0-9_]{0,63}`, with at least one letter `a-z` (`ModuleIds` in the module runtime: used by the manifest, the module-set document and the first segment of `api.prefix`; the console and the tools mirror it and a guard test compares them). A hyphen is refused, in these words: *lower-case letters, digits and underscores (no hyphens), starting with a letter or digit, at most 64 characters, with at least one letter*. An id a store of an earlier release still holds with hyphens (`market-data`) is read as its current id (`market_data`): [section 7.4](#74-upgrade-and-rollback) lists the map and what it does not reach |
| `version` | yes | semver of the module (`1.0.0`) |
| `title`, `about` | yes | words for Admin, About, Help |
| `domain` | yes | the domain it serves (`market_data`, `external_data`, `reference_data`) |
| `publisher` | yes | `{name, id, contact}`; must match the signing certificate's subject |
| `licence.feature` | yes | the licence feature that unlocks it (`market_data`); `licence.limits` it understands (`nodes`) |
| `kernel` | yes | the kernel API range (`">=1.0 <2.0"`) |
| `rachana`, `contracts`, `plugin-api`, `elements` | yes | grammar, contract-format, console API and **Elements API** ranges it was built for (`elements: ">=2.4 <3"`, checked by the console: section 11.3) |
| `requires` | no | other modules with ranges, and `optional:` ones it uses when present (`market_data` optional for a module that reads it) |
| `conflicts` | no | modules it cannot run beside |
| `provides.kinds` | no | kinds it owns (defined in its packs), by pack |
| `java` | no | `jars:` (in `java/`), `entry:` the `DrishtiModule` class, `spring:` its auto-configuration, `exports:` packages other modules may *not* see (default none), `native:` true when a jar bundles native code |
| `compute` | no | its engines (ids, words, pools, switches) |
| `python` | no | the module's Python declaration: `version:` (the least Python), `path:` (package folders, default `python`), `wheels:` (the vendored wheels folder, default `python/wheels`), `requires:` (each needs a pure-Python wheel in it), `host-requires:` (libraries the node's own Python must already have: name to a condition of `>= > == < <=` joined by commas; never installed, never also in `requires:`). `engines:` (`module:Class` entry points) and `pool:` (the pool's settings; `threads:` caps the native-library threads) are the OLD form: optional, frozen, read with one log line, removed in the next major release; `pool:` without `engines:` is refused. Built: section 4.6 |
| `engines` | no | `python:` rows `{id, entry: <package>.<module>:<Class>}`, one per Python engine, with no Java (each needs `engines/descriptors/<id>.engine.yaml` and `engines/<id>.yaml`; a row without them, an entry whose module or class is not in the package, or a descriptor no row names is refused in words; kernel API 1.1 or later); or `jars:` the engine JARs the module ships, file names in `engines/` (each engine's settings are its `engines/<id>.yaml`; `module pack --jar` places the built JAR as `engines/<name>`); a JAR not named, or named and missing, is refused; an engine both here and in `python.engines` is refused |
| `packs` | no | its packs (folders under `packs/`) and which are on by default |
| `data` | no | `needs:` file (`data/needs.yaml`, section 5); `sources:` a list of `public`, `customer`, `synthetic` |
| `api` | no | `prefix:` (its REST namespace), `tokens:` |
| `console` | no | `plugin:` (`console/plugin.yaml`, format 2: routes, aliases, words, menus; section 9), `handlers:` the context-builder jar under `console/java/` (Java), `elements:` libraries it ships |
| `functions` | no | `functions: functions.yaml` (the file form) or an inline list of words. The file is the module's one command catalogue, with the sections `functions` (words), `pivot-words`, `cli`, `api`, `calc`, `engines`, `tools`; an unknown section is refused (V6) |
| `landing` | yes (required from kernel API 1.0) | where the module opens: `home:<home id>`, `route:<route id>` or `sutra:<kind>`, one of its own package (conformance C17) |
| `family`, `standalone`, `language` | no | for the catalogue: `family:` one lower-case word (`energy`, `cross-domain`); `standalone:` true when useful alone, false for an add-on; `language:` `java`, `python` or `none`, checked against the package (an id ending `_py` is `python`) |
| `libraries` | no | the Rachana fragment libraries the module brings, as a list of names (`libraries: [finance@1, regulatory@1]`; `name` or `name@major`, V1 refuses any other entry). The framework resolves the libraries every installed module names (the libraries themselves sit in the Rachana jars) and offers a library's fragments only to people entitled to a module that names it and while that module is on; a library no module names (a framework library such as `core`, or one from a site folder) is everyone's. A person who switched the module off in their own Drishti can still fetch a fragment by name but does not see it listed |
| `actions` | no | the **action contracts** the module offers: named changes a screen or a generated application may ask for, and the only way such a screen writes (drishti-api `spec/module/actions.schema.json`). Each is `{id, title, about, kind, form: <sutra>#<panel>, input: [field ids], requires: [roles], confirm, approval: none\|one\|two, audit}`. The form named is a Sutra form with `save:` of the module's packs: it decides where the change goes, the field types, roles and masks, the reason and the approvals; the action only narrows it. V1 refuses an unknown key, a malformed id, form or field, a missing `confirm` and a repeated id; the server refuses (and does not offer) an action whose form is missing, does not save to `kind`, lacks an input field, or asks for other approvals than the action says. An action is offered to a person only while the module is on and theirs, editing is on, they hold the edit power, may open the kind, hold one of `requires` and may edit every input field; its submit is token-never (a person confirms), its dry run answers an agent. GenUI guide: Actions |
| `apps` | no | the **promoted applications** the module ships (drishti-api `spec/module/apps.schema.json`): a list of distinct names, each the folder `apps/<name>/` holding an approved GenUI application exported with its `app.lock`, `review.json` and code bundles (`drishti.py module app-add`). V1 refuses a name that is not lower-case letters, digits and `-` and a repeated name; the verifier refuses a named folder without its document, lock or review record and a folder under `apps/` that is not named. The server serves each with the AI layer off while its lock matches the installed actions, kinds and layers, and refuses it with the reason otherwise (the module still loads). GenUI guide: Promotion |
| `acceptance` | no | the module's acceptance proofs, one per kind it provides: `acceptance: {proofs: [{kind: <kind>, query: "search <WORD>", expect: {rows: N}}, {kind: <kind>, computed: "<why>"}]}`; `drishti.py doctor --acceptance` runs exactly these for a loaded module (a module that declares none is a warning). V1 refuses any other key under `acceptance` and a proof that names no `kind` |
| `lenses`, `home` | no | `lenses/lenses.yaml`; Home cards and chips per lens |
| `feeds` | no | one key, `refresh`: the module's scheduled refresh of its computed kinds (below). Any other key under `feeds` is refused (V1) |
| `rupaka` | no | its Rūpaka folders (`folders: [rupaka]`); the old key `bi` is refused (V1) naming this one |
| `docs` | no | Help sections and pages, guides, tutorials, glossary; `features:` rows for the docs register |
| `settings` | no | `schema:` and `defaults:` |
| `events` | no | events it publishes and subscribes to |
| `parts` | no | the parts the site places separately, each with its resource class (`light`, `heavy` with `memory-mb`, `feed`, `singleton`) and what it contains (section 4.11.2) |
| `resources` | no | expected memory and threads (the capacity planner and the loader's budget check) |
| `health` | no | its health checks' ids |
| `taint` | no | set by the kernel, never by the publisher |
| `required` | refused | not a manifest key: a module cannot make itself mandatory. V1 refuses it with *`required` is set by the application that lists the module, not by the module* (the application's `modules:` entry carries it, below) |

**Feed refresh (`feeds.refresh`).** A module that computes kinds can have the kernel recompute them at a set time of day:

```yaml
feeds:
  refresh:
    schedule: { at: "06:30", days: weekdays }   # at: HH:MM, 24-hour, required; days: daily | weekdays, default daily
    kinds: all                                   # all (the default), or a non-empty list of the module's computed kinds
    enabled: true                                # default true
```

- At that time, in the site's business-date zone, the server recomputes the kinds: the same recompute a load of their inputs makes, and nothing else. A module has
  at most one `refresh`. No scheduler of the module's own, no feed file and no operating-system job is needed or read.
- `ModuleFeedRefresh` arms one timer on the server's scheduler when the module loads, and cancels it when the module is gated, unloaded or switched off. Each run appends
  one row to the feed ledger (feed = the module id, trigger `schedule`; `admin` for *Run now*), so Admin → Data feeds lists it beside the pulled feeds (schedule column
  *weekdays 06:30 · runs in the server*) and the `data-feed-failed` alert covers it. A time missed while the server was down is not replayed: the load of the inputs
  and *Run now* cover it.
- On a cluster exactly one node runs each fire: the owner of the module's `feed` singleton (section 4.11). With the module switched off the run is refused in words and
  the row says so.
- Verification: V1 refuses a `feeds` that is not a map with only `refresh`, a `refresh` with a key other than `schedule`, `kinds` and `enabled`, a `schedule` with a key
  other than `at` and `days`, an `at` that is not `HH:MM`, a `days` that is not `daily` or `weekdays`, and `kinds` that is neither `all` nor a non-empty list. Conformance
  check C18 (*Feed refresh resolves*, section 8.6) refuses a `refresh` that names a kind the module does not provide or no engine of this package produces.
- `energy_analytics_py` ships `at: "06:30"`, `days: daily`, `kinds: all`.

**`required: true` is the application's.** An application (a distribution file, `config/distributions/<app>.yaml`, section 6) marks a module it cannot work
without in its `modules:` entry: `- { id: reference_data, required: true }`. Every module a distribution lists must be present, or the start stops with the module named;
`required` adds only that the module is **fixed**: always installed, never removed (a `module remove` or a set document that removes it is refused in words and the module stays),
never switched off, active for everyone whatever `drishti.modules.<id>.activation` says (a different setting is ignored, said once in the log), and entitled for
everyone (section 19.3.1). What a required module `requires` is required too. `required: true` with `enabled: false` stops the start (*a required module is always in the
application, so it cannot also be left out*). `GET /api/v1/admin/modules` reports each module's `required`, and a person's attempt to turn one off, an administrator's switch-off of it and a deny of it to a role are refused in words (*<title> is part of <application> and cannot be turned off*, *…is for everyone: it cannot be denied to a role*).

**First-party modules, like in-tree Linux drivers**. The manifest's `origin:` says `first-party` (built and
shipped by the Drishti product, like a driver built in the kernel tree) or `third-party` (the default, like an out-of-tree driver). The
claim is **verified, never trusted**: the kernel ships `first-party.yaml`, the ids and content hashes of its own
modules, and a `.dmod` is first-party only when its id and its `DMOD.MF` hash match (a publisher signature is not built). Only
a verified first-party module may use a **declared allowance** of kernel internals (`kernel-internals:` in its manifest, the list that may
only shrink; the list is in the allowance file); conformance check C1 honours the allowance for it and refuses internals for every other
module. Health and `drishti.py module list` show the origin; a third-party module, or a first-party claim that does not verify, loads as
third-party and, where it needs more than the public API, is refused with the reason. `drishti.py module inspect` prints the origin and why.

**Exact kernel version for an allowance**. A first-party module that uses a `kernel-internals:` allowance is
built for **one exact kernel build** (its manifest's `kernel-build:`, the kernel's version and build id, like a Linux in-tree driver's
vermagic) and loads only on that build; on any other the kernel refuses it with "built for kernel X, this is Y: install the matching
module". First-party modules without an allowance, and every third-party module, keep the ordinary `kernel-api` version range. The product's
one build and release train builds the first-party modules with each kernel, so the two always ship together.

**As built.** One implementation, `FirstParty` in the module runtime, answers for the verifier (`ModuleCli`) and the kernel.
The build (`packaging/dist`, Maven with no Python) packs every one of the product's first-party modules with the one packer (`ModulePack` of the module runtime, run as `ModuleCli module pack` on the server classes), verifies the ones with a server part with `ModuleCli verify` and writes
`first-party.yaml` (id, version, SHA-256 of each `DMOD.MF`) from the packed files, in `packaging/dist/target/dmod`; at `package` it installs the packages and the list into the modules folder beside the server jar, which holds neither (`module install`: each through a `.part` file and one replace, an older version of the same module removed; `-Ddrishti.install.skip=true` installs nothing), and `packaging/drishti-app` installs the exec jar into `lib/` the same way (`module install-jar`). A package is stale (R2) when `module fresh` finds its module folder changed (by content, never by time) or its stamp is another jar's; `start server`, `start cluster` and a test session refuse it, naming the module and the command. A manifest
whose `kernel-internals:` names a file (the module's `java/kernel-internals.txt`) gets the list written in by the packer, and the packer stamps
`kernel-build:` with the build of the server jar the build runs for (`<version>+<build time>` from the server's `build-info.properties`, read from the jar or from its nested server jar in an exec jar, or `--kernel-build`).
Verification adds `origin: first-party (verified ...)` or `origin: third-party (why)` as the first Health note; an allowance on a module
that does not verify is refused (C1), one built for another kernel is refused (V3, the words above); the module's class loader asks the
kernel for exactly the allowed packages (not their sub-packages). The allowance file lists, besides the packages the module's sources reach,
the ones only its compiled classes reach (`# bytecode`) and the third-party libraries it shares with the kernel (`# library`: Caffeine,
the Kafka client, SnakeYAML), which must be the kernel's own classes so that objects cross unchanged.

**A full example:** `modules/market_data/module.yaml`. It lists the server part's jar and Spring configuration, the pack, the 23 functions, the console plugin and menus, the lens, the data needs, the docs and the kernel range.

### 3.4 The first-party modules by data family, and the upgrade from the old ids

A module is the delivery and licensing unit; a **pack is the switch** (Admin → Artifacts). The first-party modules are the data families, and
no lake folder or table is renamed or moved by any of this: tables are known by their symbolic names, a pack declares the tables it reads.

| Module (id) | Packs | Requires |
|---|---|---|
| `market_data` | `market_data` | `reference_data` |
| `reference_data` | `core`, `gleif` | kernel only |
| `external_data` | `world-economy`, `world-development`, `national-statistics`, `oecd`, `central-banks`, `funds`, `us-equities` | `reference_data` (optional) |
| `news_and_events` | `official-news`, `gdelt-events`, `news-and-markets` | `market_data` (optional) |

A module that brings its own data families adds its own packs the same way: `pack new --source-for KIND --system SYS` writes a source pack of the kind's module (`modules/<module>/packs/<system>/`, listed in the module's `packs.list` and on by default), checks it and bundles it (`dist/<system>-<version>.tar.gz`, deployable in Admin → Packs); no module is made.

## 4. Loading

![Loading a module: discover, verify, resolve dependencies, ask the registry, bind data, class loader and context, contribute, console plugin; refused means absent, unbound required data degrades](kernel-and-modules/diagrams/load-sequence.svg)

### 4.1 Module paths

| Setting | Default | Meaning |
|---|---|---|
| `drishti.modules.home` (`DRISHTI_MODULES_HOME`) | `<drishti.home>/modules` | the modules folder, or a **comma-joined list** of absolute folders read in order (the framework's first, then an application's): one `<id>-<version>.dmod` file per module (files directly in it only); read by the module boot at start, read-only to the server. A relative entry in a list is refused; one id in two folders refuses both packages, naming both files |
| `drishti.modules.added` | `<data>/modules/added` | the one modules folder the server may write; read after the list (also when `drishti.modules.home` is `none`); it never has a first-party list. A module added from a file is copied here, and deleted here when it is removed (section 4.10) |
| `drishti.modules.notify-seconds` | `30` | an add or a remove waits at most this long for the readers of the module set to follow the swap; a late or failed one is named in the answer and in Health |
| `drishti.modules.unload.grace-seconds` | `30` | a remove waits at most this long for the requests already inside the module's API; one still inside refuses the remove |
| `drishti.engine-lib.path` (`DRISHTI_ENGINE_LIB_PATH`) | `<drishti.home>/lib/engines` | the engine folders, a list the same way; an engine JAR name in two folders, or an engine two JARs register, refuses both |
| `drishti.modules.<id>.enabled` | `true` | the existing switch ([section 19.8](#198-the-backend)) |
| `drishti.lib.path` | `${drishti.home}/lib/ext` | **the site's shared jars, Tomcat `lib/` style** (kept on an upgrade; `<home>/lib` holds Drishti's own jar): every jar there is loaded at start into one shared *lib* class loader (section 4.4); restart to pick up changes |
| `drishti.modules.dev` | `false` | **development only**: the module source folders of the modules folder are the modules, loaded unverified; Health marks each *development (unverified)*; refused in a cluster and in a production distribution |
| `drishti.modules.sources` | `false` | **the kernel's own tests of the shipped files**: the module source folders of the modules folder are the modules, read (manifests, packs, console parts, data needs) and not loaded as code, because the module's classes are already on the class path |

All folders live under the configurable data folder or the install folder (no root litter, visible names); the server never writes to a
module's folder. **Each folder has its own `first-party.yaml`, and it vouches only for the packages of that folder** (a list never vouches across
folders; the added folder has none). The cluster digest is over the booted set, so it covers every folder.

**A module is a file, and the module set decides.** A `.dmod` in a modules folder is offered; the boot **verifies before it unpacks**
(section 4.3: hashes, the 15 checks, origin and exact kernel build) and unpacks every offered package once into the cache (section 4.2.1).
The module set (section 4.2) says which are installed; those load. A module is added to or removed from the running server with
`module add` and `module remove` (or Admin → Modules), no restart (section 4.10); a restart installs exactly the same set. Nothing is
copied from one node to another, and nothing unverified runs, except a development folder under `drishti.modules.dev`.

### 4.2 Discovery

At start, before any bean: list every `<home>/modules/*.dmod` (section 4.2.1); parse each manifest against the manifest schema; build the
dependency graph. Nothing else of a module is touched yet.

**The module set decides, the folders offer.** A package lying in a module folder is only *available*; it is *installed* when the cluster's
module set names it. The set is the distribution's `modules:` plus the administrators' documents: rows of the override store, scope
`module`, name = the module id, text `{id, version, contentHash, sha256, state, entitle, reason, actor}` with `state` one of `staged`
(prepared, not yet in the set), `active` (in the set) or `leaving` (on its way out); a withdrawn row takes a module out. The JSON is closed
(an unknown field is refused). With no distribution named, every offered package is installed, as today. A document that removes a module
the distribution marks `required: true` is refused in words and the module stays. Two documents of one id merge by the ledger's rule (the
higher stamp, at a tie the greater node id), so every node reaches the same set whatever order the rows arrive in. A document that names a
content hash selects the package with that hash and the other packages of the id are listed as *available* (how a newer file replaces an
application's); without a hash, two packages of one id are refused, naming both. A member that requires a module the set does not name is
reported in words; nothing is added for it. The set's **fingerprint** (a SHA-256 of the installed ids with their chosen package and
entitlement, the staged and the leaving; no stamps, nodes or times) is what the cluster digest carries to compare nodes. The set is pure
logic (`ModuleSet`, `ModuleSetDocument`, `ModuleSetStore` in `drishti-module-runtime`); the running server reads it through the live module
snapshot below.

**The live module snapshot.** The installed modules of a running node are ONE immutable value: the homes every reader takes
(`ModuleHomes`), the boot result and the module set of the same moment, and a version that starts at 1 and only grows. It sits in one
reference of the one holder (`ModuleHomes.HOLDER`, readable by every caller); `ModuleHomes.current()`, `ModuleHomes.snapshot()` and `ModuleBoot.current()` all read
it, so a reader never sees the homes of one moment with the boot result of another. Writing goes through the holder's one
writer (`Holder.writer()`), handed out once, to `ModuleSnapshots` (`drishti-module-runtime`), before any module class loader exists: a module
can read the holder but never obtain the writer. The start publishes the first snapshot (no listener hears it; a later publish, a second
start in one JVM, is heard like a swap). After the start only `ModuleSnapshots` replaces it: the next value is built whole outside any
lock, then `swap(expectedVersion, …)` takes the holder's one lock, compares the version, sets the reference and queues the notification
under it (so the listeners hear the swaps in version order, whatever the writers' threads do) and releases the lock; two writers at once,
the second is refused with the version it lost to and builds again on purpose (nothing is merged). After the lock, the listeners
(`ModuleHomes.listen`, **kernel code only**: a caller whose class a module's class loader defined is refused, so module code never runs on
`module-snapshot`) hear `onModulesChanged(before, after)` on the one thread `module-snapshot`, in registration order, each guarded: a
listener that fails with a runtime exception or a `LinkageError` (a class of an unloaded module) is logged with its name and stops nobody,
and `Swapped.notified()` completes with the names of the listeners that failed, so the caller can answer "swapped, but the registry did
not refresh" instead of "done"; an error of the JVM itself (out of memory) is not caught (MK-G11) and completes `notified()` exceptionally; a listener may read the snapshot, never swap it (refused). The thread exists
only while there is something to tell; a read is one volatile read. What a reader may assume: the value it took is whole and does not change
under it; a later read may be newer, never older.

**How a snapshot is built, and who swaps it.** One function builds every snapshot: `ModuleSetPlan.build` (`drishti-packs`), from the plan of
the start (the modules folders in order, the added folder, the cache, the site's override folders, the distribution's base set) and the set
documents of the moment. The start (`LaunchRoots`) builds with no document, because the override store is not there yet: the base set is
the **distribution file's `modules:`** (the file `drishti.distribution` names, through `Distributions.file`: an explicit path, no second
lookup), each listed module with the modules it requires; `modules: all`, or no distribution named, is every offered package, as always; an
entry `required: true` is fixed (never removed). Every package the set does not hold is *available*: unpacked, never loaded, and named in
the start report and Health with the words that add it (`available <id> <version>: offered, not in the module set; add it with python
tools/drishti.py module add <id>`). There is no switch that installs every offered package under a named distribution: `modules: all` is
the word for it. Once the override store is up and before any module is loaded, the server runs **one reconcile through the same code as
a hot add** (`ModuleSets.reconcile`: build with the documents, swap when it differs, wait for the listeners, apply); with no document it
changes nothing and builds nothing twice. So a module a document added is installed at a restart by the code that installed it live.
The one caller of `swap` is the node's module set service (`ModuleSets`, section 4.10); a test may swap through the process's writer and
restores the holder after itself.

The settings `drishti.module.homes`, `drishti.module.dir.<id>` and the modules' lake files (`lake.lakes.files`) are served by a live
property source over the holder, placed right after the launch roots: a placeholder or a property lookup sees a swap at its next read. The
system properties a child process inherits are written by the start and by a listener after each swap, set and cleared (a removed module's
`drishti.module.dir.<id>` goes).

**The readers that keep derived state follow each swap** through named kernel listeners, registered in this order
(`ModuleConfiguration.moduleSnapshotRegistry`): `child-process-settings` (the system properties), `access-registry` (the registry reads
the modules again), `module-settings` (the list of modules with settings; an added module's retired setting names are checked before it
stays), `engine-files` (an added module's engine files join the environment just above `application.yaml`; a removed module's values stay
for a later add, as its stored settings do), `packs` (the pack reloader loads an added module's packs and unloads a removed one's, replacing
the packs' property source and the pack registry whole; nothing is written to the administrator's overlay) and `engine-host` (an engine
whose file came with a module is hosted and started when switched on; one whose file left is shut down, its JAR stays installed); then,
once every singleton exists, each `ModuleSetFollower` of a capability above the module host, in order: `bi-folders` (the module BI and
tables folders watched follow) and `live-tables` (an added module's blotters are declared, a removed one's released: their streams end).
Each waits for a running reload at most `drishti.modules.notify-seconds`; one that fails or is late is named.

A property **lookup** is live: `env.getProperty("drishti.module.dir.<id>")` and a placeholder resolved at the moment of use see the swap. A
value **bound at the start** (`@Value`, `@ConfigurationProperties`, a placeholder resolved into a bean's field) is not: it keeps the start's
modules. Today nothing binds these keys; the rule is that nothing does. The pack resolution follows a swap at the first read after it, one
flight per context (the requests that find it stale wait for one resolution); the registry's listener then resolves once more, as a module
switch does: at most two resolutions per swap.

**Tests.** The holder is one per JVM, and every Spring context of a test fork reads it. A test that boots modules in the JVM on the
process's holder (`LaunchRoots.bootModules`, `ModuleBoot.remember`, `ModuleSnapshots.process()`) carries
`@ExtendWith(ModuleSnapshotRestore.class)` (the `drishti-module-runtime` test-jar), which restores the holder after each test at a new
version and waits for the listeners; `ModuleSnapshotRestoreGuardTest` holds it. A test of the holder itself makes its own
`new ModuleHomes.Holder()`. Nodes with different module sets cannot share one JVM: a cluster test of differing sets uses separate processes.

#### 4.2.1 The module boot and its result

`ModuleBoot` (`drishti-module-runtime`) is the one class that answers *which modules, from which file, unpacked where*, before any
Spring context exists. It reads `<home>/modules/*.dmod` (files directly in that folder only), refuses in words a file not named
`<id>-<version>.dmod` after its manifest, two files of one id and a module built for another kernel API, and unpacks each package into
`<data>/cache/modules/<id>/<version>-<hash16>/` (the first 16 hex digits of the file's SHA-256) through a `.part-<pid>-<thread>` folder
and one atomic move: two boots racing on one cache use the folder of whichever moved first. A present cache folder is checked against
its `META-INF/DMOD.MF` and unpacked again when a file changed.

Each module carries two hashes. The **file hash** (SHA-256 of the `.dmod`) names the cache folder only. The **content hash** (SHA-256 of
the module's `META-INF/DMOD.MF`, the sorted `<sha-256>  <path>` list with no time in it) is the module's identity: two packages of the
same files have the same content hash whatever their zip bytes, file times or build machine. `first-party.yaml` lists it, and the
cluster digest compares it.

**The plain value.** The boot's result is projected into `com.ash.drishtiplatform.framework.common.resolution.ModuleHomes` (`drishti-api`, below every
reader): id → *home* (`id`, `version`, `dir`, `contentHash`, `origin`: first-party, third-party or development). `ModuleBoot.remember`
publishes it once per process; readers ask `ModuleHomes.current()`. `Home.identity()` is `<id> <version> <content hash>` (`development`
without one), `fingerprint()` the SHA-256 of those lines in id order (equal on two processes exactly when they booted the same content),
and `dirProperties()` the `drishti.module.dir.<id>` properties a child process is given. `drishti-packs` depends on
`drishti-module-runtime`, so the launch can run the boot before any reader asks.

**Source mode.** `ModuleBoot.source(checkout, facts)` boots a checkout's module folders (`<checkout>/modules/<id>/` with a
`module.yaml`) through the development path: every module read where it lies, origin *development (unverified)*, no content hash,
nothing unpacked or swept. It is what the command-line tools and the tests mean by "the shipped files" of a checkout; servers under
test and the drill boot packages.

**The sweep and the in-use markers.** The server (only it) deletes cache folders no present `.dmod` owns. Nodes that share one data
folder through a rolling upgrade protect each other: a running server writes `<cache>/<id>/<version>-<hash16>.in-use-<node>` beside each
of its folders (`ModuleBoot.markInUse`, refreshed every 5 minutes, removed at stop by `releaseInUse`), and the sweep keeps a folder with
a marker younger than 15 minutes, saying so; an older marker is deleted.

**Who runs it, and who reads it.** `LaunchRoots` runs the boot right after the launch roots (`bootModules`; the server sweeps, a command
line such as `resolve --json` does not and keeps its overrides' views apart). The result is published for the process
(`ModuleHomes.current()`) and as settings first in the environment: `drishti.module.homes` (the whole value) and `drishti.module.dir.<id>`
(each folder, also for placeholders such as `${drishti.module.dir.market_data:}`); the loader process is given both and never boots. Every
reader asks `ModuleHomes.resolve(property)`: the published value, else no module; none lists a modules folder or the cache (guard G9,
`NoModuleFolderReaderTest`, which has no exception). The readers: the resolver (`PackResolver`, `ConfigResolution`, `ResolveCli`), the
overrides, the access registry (`YamlAccessStore`), the distributions and module manifests, the module settings, the live tables
(Rachana's live tables), the loader process and a module's own parameter files. `tools/resolved.py` keys its cached answers on the fingerprint of the
modules folder (`ModuleHomes.fingerprint()` worked out without the jar), so a rebuilt module never serves an old answer. The module
host (`ModuleNode`) loads the boot's candidates into one `ModuleRuntime` at start; a module whose package was refused is absent.

**Leftover folders.** The folders of an earlier release's deployment store (`installed`, `store`, `shipped`, `staging`, `tombstones`
under `<data>/modules` or the modules folder, `<data>/overrides/installed`) and `<data>/modules/registry.json` are never read and never
deleted: each is named once as *not read: safe to delete*.

#### 4.2.2 The cluster digest and Admin → Modules

**What each node publishes.** Once its modules have loaded, each node puts what it booted into its Drishti\*net digest
(`GET /api/v1/net/digest`, pulled by every peer when the gossiped hash changes): `modules`, one entry per module of its boot and per
package the boot refused, and `modulesFingerprint`, the boot's `ModuleHomes.fingerprint()`. An entry (`Digest.ModuleEntry`, built by
`ModuleNode.identity()`) holds:

| Field | Meaning |
|---|---|
| `id`, `version` | the module (a refused file whose manifest could not be read: its file name, no version) |
| `contentHash` | SHA-256 of its `DMOD.MF` (section 4.2.1): what two nodes compare; null for a development folder or a refused package |
| `origin` | `first-party`, `third-party`, `development`; null when refused |
| `state` | `loaded`, `off` (switched off, or a module it requires is off), `not-placed`, `refused`, `stale` (built for another kernel) |
| `parts` | the parts of it placed on this node (`api`, `console`, `compute`, …) |
| `problems` | `{kind, severity, text}`: `stale`, `refused`, `need` (a required module missing, refused or off), `library` (it carries a library the kernel ships: the kernel's copy is used, section 4.4), `resource` (over the module budget), `development`; severity `problem` (it does not run) or `warning` (it runs) |

A node compares modules by content, never by file bytes: two nodes that each built a module from one commit agree. Per module, the nodes
are grouped by what they booted (the content hash; a refused package by its state; a node that reported and has no entry: *not
installed*) and the largest group is the **majority** (a tie: the asking node's group). A node whose group is not the majority
**differs**. A node that has not reported its modules (an older node, or one still starting) is left out, never counted as different.

**Where it shows.** The capability table's warnings (Admin → Net) carry one `modules` warning per module the nodes disagree on, and the
cluster's health (`GET /api/v1/admin/health` → `net.modules`) says it in the same words:

```json
{"agree": false, "nodes": ["drishti-b", "drishti-c", "drishti-main"],
 "disagree": [{"module": "market_data", "majority": "5b0d77e8", "differing": ["drishti-c"],
   "text": "nodes disagree on module market_data: drishti-b, drishti-main booted 5b0d77e8 (example) (the majority); drishti-c booted 9c13aa40 (example)"}]}
```

**The Admin → Modules answer (contract `admin-modules/2`).** `GET /api/v1/admin/modules` (administrators only, never a token) answers
one document for the page (mock-up C, [docs/lenses/mockups/admin-modules/C.html](../lenses/mockups/admin-modules/C.html)): the modules ×
nodes matrix, each module's detail, the nodes with their fingerprints, the problems and the install steps. In a cluster every node reads
every node, itself included, from the digests, so each node answers the same matrix; a single server has one column. `POST` on the same
path is the module switch (section 7). The recorded example, made by the server's code over the mock-up's three nodes and ten modules,
is `drishti-console/tests/answers/admin-modules.json` (`AdminModulesRecordTest`,
`-Ddrishti.record=true` writes it again); the console's page and its tests are built against it. The schema (JSON Schema, draft 2020-12;
fields not listed may be added within `admin-modules/2`, a removed or renamed field raises the number):

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "admin-modules/2",
  "type": "object",
  "required": ["contract", "self", "kernel", "counts", "fingerprint", "nodes", "modules", "disagree", "problems", "install"],
  "properties": {
    "contract": {"const": "admin-modules/2"},
    "self": {"type": "string", "description": "the node that answered"},
    "kernel": {"type": "string", "description": "its kernel version"},
    "counts": {"type": "object", "required": ["modules", "on", "off", "nodes", "nodesAgree", "nodesDiffer", "problems", "warnings", "stale", "notLoaded"],
      "additionalProperties": {"type": "integer"}},
    "fingerprint": {"type": "object", "properties": {
      "majority": {"type": ["string", "null"], "description": "the fingerprint most nodes booted (64 hex)"},
      "short": {"type": ["string", "null"], "description": "its first 8 hex digits"},
      "nodes": {"type": "array", "items": {"type": "string"}, "description": "the nodes that have it"},
      "agree": {"type": "boolean"}}},
    "nodes": {"type": "array", "items": {"$ref": "#/$defs/node"}, "description": "this node first, then by id"},
    "modules": {"type": "array", "items": {"$ref": "#/$defs/module"}, "description": "by id"},
    "disagree": {"type": "array", "items": {"type": "object", "properties": {
      "module": {"type": "string"}, "majority": {"type": "string"},
      "differing": {"type": "array", "items": {"type": "string"}},
      "groups": {"type": "object", "additionalProperties": {"type": "array", "items": {"type": "string"}},
        "description": "short hash (or state, 'not installed') -> nodes, the majority first"},
      "text": {"type": "string"}}}},
    "problems": {"type": "array", "items": {"$ref": "#/$defs/problem"}, "description": "every module's, flattened"},
    "install": {"type": "object", "properties": {
      "modulesFolder": {"type": ["string", "null"]},
      "steps": {"type": "array", "items": {"type": "object", "properties": {"command": {"type": "string"}, "comment": {"type": "string"}}}},
      "text": {"type": "string", "description": "the steps as one block to copy; <file> stands for a row's file"},
      "note": {"type": "string"},
      "mayInstall": {"type": "boolean", "description": "the caller holds modules:install"},
      "fourEyes": {"type": "boolean", "description": "add and remove are proposals for a second administrator"},
      "runtime": {"type": "object", "properties": {"available": {"type": "boolean"}, "says": {"type": "string"}}},
      "folders": {"type": "array", "items": {"type": "string"}}, "commands": {"type": "array", "items": {"type": "string"}}}},
    "available": {"type": "array", "description": "packages in the module folders that the module set does not name (API_REFERENCE.md, Admin → Modules)"},
    "pending": {"type": "array", "description": "four-eyes proposals to add or remove a module that still wait"},
    "licence": {"type": "object"}, "lenses": {"type": "array"}, "store": {"type": "object"}, "warnings": {"type": "array"}
  },
  "$defs": {
    "node": {"type": "object", "required": ["id", "self", "up", "reported"], "properties": {
      "id": {"type": "string"}, "self": {"type": "boolean"}, "up": {"type": "boolean"},
      "reported": {"type": "boolean", "description": "false: an older node or one still starting; its cells are 'unknown'"},
      "fingerprint": {"type": ["string", "null"]}, "short": {"type": ["string", "null"]}, "agrees": {"type": ["boolean", "null"]}}},
    "cell": {"type": "object", "required": ["node", "state", "differs"], "properties": {
      "node": {"type": "string"},
      "state": {"enum": ["loaded", "off", "not-placed", "leaving", "refused", "stale", "on", "absent", "unknown"]},
      "version": {"type": ["string", "null"]}, "contentHash": {"type": ["string", "null"]}, "short": {"type": ["string", "null"]},
      "origin": {"type": ["string", "null"]}, "parts": {"type": "array", "items": {"type": "string"}},
      "differs": {"type": "boolean", "description": "this node booted other content than the majority"}}},
    "problem": {"type": "object", "required": ["module", "node", "kind", "severity", "text"], "properties": {
      "module": {"type": "string"}, "node": {"type": "string", "description": "one node, or the differing nodes joined by ', '"},
      "kind": {"enum": ["differs", "stale", "refused", "need", "library", "resource", "development"]},
      "severity": {"enum": ["problem", "warning"]}, "text": {"type": "string"}}},
    "module": {"type": "object", "required": ["id", "cells", "problems", "differs"], "properties": {
      "id": {"type": "string"}, "title": {"type": "string"}, "domain": {"type": "string"},
      "installed": {"type": "boolean", "description": "false: only a peer booted it"},
      "licensed": {"type": "boolean"}, "enabled": {"type": "boolean"}, "on": {"type": "boolean"}, "reason": {"type": "string"},
      "switchSource": {"type": "string"}, "loaded": {"type": "boolean"}, "restartNeeded": {"type": "boolean"},
      "required": {"type": "boolean"}, "requiredBy": {"type": "array", "items": {"type": "string"}},
      "removable": {"type": "boolean"}, "removeNote": {"type": ["string", "null"]},
      "brings": {"type": "object"}, "sourceSystems": {"type": "array"},
      "version": {"type": ["string", "null"]}, "origin": {"type": ["string", "null"]},
      "contentHash": {"type": ["string", "null"]}, "short": {"type": ["string", "null"]},
      "state": {"type": "string", "description": "this node's cell state (else the first node's)"},
      "file": {"type": ["string", "null"], "description": "<id>-<version>.dmod"},
      "parts": {"type": "object", "additionalProperties": {"type": "array", "items": {"type": "string"}}, "description": "node -> parts placed"},
      "majority": {"type": ["string", "null"]}, "differs": {"type": "boolean"},
      "cells": {"type": "array", "items": {"$ref": "#/$defs/cell"}, "description": "one per node, in the nodes' order"},
      "problems": {"type": "array", "items": {"$ref": "#/$defs/problem"}}}}
  }
}
```

An abridged answer (market_data booted with other content on `drishti-c`; the recorded file has all ten modules):

```json
{"contract": "admin-modules/2", "self": "drishti-main", "kernel": "1.0.0",
 "counts": {"modules": 10, "on": 7, "off": 3, "nodes": 3, "nodesAgree": 2, "nodesDiffer": 1, "problems": 7, "warnings": 6, "stale": 1, "notLoaded": 1},
 "nodes": [{"id": "drishti-main", "self": true, "up": true, "reported": true, "fingerprint": "…", "short": "…", "agrees": true}, "…"],
 "modules": [{"id": "market_data", "title": "Market data", "on": true, "version": "1.0.0", "origin": "first-party", "file": "market_data-1.0.0.dmod",
   "differs": true, "cells": [{"node": "drishti-main", "state": "loaded", "short": "…", "differs": false}, "…",
     {"node": "drishti-c", "state": "loaded", "short": "…", "differs": true}],
   "problems": [{"module": "market_data", "node": "drishti-c", "kind": "differs", "severity": "problem", "text": "nodes disagree on module market_data: …"}]}, "…"],
 "install": {"modulesFolder": "/opt/drishti/modules", "steps": [{"command": "python3 tools/drishti.py module verify <file>",
   "comment": "the same verifier the server runs at start"}, "…"]}}
```

### 4.3 Verification, in order

Each step refuses with a reason code and words; a refused module is **absent everywhere** (section 4.9).

| # | Check | Refusal (example words) |
|---|---|---|
| V1 | manifest valid (schema, `format: 1`, id = folder) | *sample 1.0.0: module.yaml line 12: `kernel` missing* |
| V2 | hash list: `DMOD.MF` hashes match the unpacked files and the `.dmod` | *hash list does not match (file java/sample-1.0.0.jar changed)* |
| V3 | kernel range (`vermagic`): `kernel`, `rachana`, `contracts`, `plugin-api`, `elements` ranges contain the kernel's | *built for kernel API >=2.0; this kernel is older* (example) |
| V4 | dependencies: every `requires` present, in range, and itself not refused; no cycle; no `conflicts` | *needs market_data >=1.2; 1.1 installed* |
| V5 | licence through the registry: the licence names the feature, is valid on this date, within limits | *the licence does not include sample* |
| V6 | claims: its API prefix, paths, functions, kinds and lens ids clash with no kernel or other module's | *function CRV is claimed by market_data and sample* |
| V7 | data needs: every `provides.kinds` contract parses; every `needs` contract range is satisfiable by some module or kernel kind | a missing *binding* does not refuse: it degrades (section 5.6) |
| V8 | resources: its declared memory fits the node's budget | *needs 6 GB; 3 GB free in the module budget* (a warning) |
| V9 | enabled: the site switch | not a refusal: *off by the administrator* |

**Order:** topological by `requires` (a module after everything it requires), then by id for a stable order. A refusal propagates to
every module that requires it (*refused: requires sample, which is refused*).

### 4.4 Java: one class loader per module

```
            bootstrap / platform
                    │
        kernel class loader  (drishti-server and every jar of its BOOT-INF/lib: the kernel's libraries)
                    │
        site lib loader  (lib/ext, drishti.lib.path)
           ┌────────┴─────────┐
   module "market_data" loader   module "sample" loader      (parent-first: kernel → lib/ext → the module's own java/ and lib/)
```

**The rule: the kernel's libraries always win.** A module's class loader asks the kernel first for every class and every resource, then
the site's lib jars, and only then the module's own jars (`java/`, then `lib/`):

- **The kernel's libraries**: every jar the server jar ships (Spring, Jackson, SLF4J, Arrow, Kafka clients, Caffeine, SnakeYAML, Delta,
  Hipparchus, OpenBLAS ...) is the one a module gets. A module never replaces one; its own copy is **never used**.
- **A module's private libraries**: a library the kernel does not ship comes from the module's own jars (its `lib/`); two modules may carry
  different versions of one such library.
- **Site jars** (`lib/ext`, `drishti.lib.path`) sit on the kernel side: a site jar wins over a module's copy.
- **Kernel internals stay hidden**: a class of `com.ash.drishtiplatform.framework.` outside the kernel API (`com.ash.drishtiplatform.api.kernel.`,
  `com.ash.drishtiplatform.api.`) is never the kernel's (`ClassNotFoundException` unless the module's own jars define it), except a verified
  first-party module's declared `kernel-internals:` allowance (section 3.3). The allowance lists kernel packages only: no library needs a
  line in it. The conformance check C1 fails a module class that imports anything else of `com.ash.drishtiplatform.framework.`.
- **No module sees another module's classes**; modules talk through kinds, functions and events.
- **Resources** follow the same order: `getResources` lists the kernel's, then the site's, then the module's; a kernel `META-INF/services`
  file is listed only when every provider it names is a class the module may take from the kernel (a `ServiceLoader` with a module's loader
  also finds the providers of the kernel's libraries; the kernel's own collection of a module's providers takes only those of the module's loader).
- **The thread context class loader** is the module's loader on every call the runtime makes into the module (its configuration classes,
  its context's start, the unload steps) and is restored after.
- **Spring**: each module gets a **child `ApplicationContext`** with the module's class loader; its parent exposes only the kernel API
  beans (the `ModuleContext` services). SPI implementations are beans or `ServiceLoader` entries in that context; the kernel collects them
  through the registry of contributions, never by scanning a module's packages. **This is the one design**: there is no mode in which a
  module's beans join the kernel's context. Bean names of two modules never clash (each context has its own), a module's controller is
  mounted only under its own `/api/v1/<prefix>/` (or the paths its manifest declares), and a module's objects of a kernel extension type
  reach the kernel's lists only through the registration bridge, once each. Guards G11 and G12 (TEST_HARNESS.md) hold these.

**The library warning.** The build writes `META-INF/drishti/kernel-libraries.txt` into the server jar (`packaging/drishti-app`): one line
per jar of `BOOT-INF/lib`, `group:artifact:version`, the jar's name and its package prefixes, checked against `BOOT-INF/lib` after the
repackaging. `KernelLibraries` compares each jar of a module's `java/` and `lib/` with it: by its Maven coordinates
(`META-INF/maven/.../pom.properties`), else by its file name, else by the packages of its classes. Every overlap gives one sentence:

> sample 0.1.0 carries jackson-databind 2.17.1 (jackson-databind-2.17.1.jar); the kernel's jackson-databind 2.21.4 is used instead.
> Remove the jar from the module and compile against the kernel's (scope provided).

It is a **warning, never a refusal**: logged (WARN) when the module loads, in the module's Health notes, and in `module verify`, which
prints `N library warnings (M kernel libraries compared)` (`--json`: `libraryWarnings`). The first-party modules carry none.

**Where every library comes from**:

| Library | Lives in | Loaded by | Seen by |
|---|---|---|---|
| The JDK, the kernel API and every library the kernel ships | the server jar (`BOOT-INF/lib`) | the kernel | every module, **first: never replaced**; a module's copy is warned of and unused |
| Site additions: JDBC drivers, connector plugins, a company's shared library | the server's **`lib/ext` folder** (`drishti.lib.path`) | one shared *lib* loader under the kernel | the kernel's connectors and every module, after the kernel, before a module's own; listed in Health with SHA-256 and marked *lib* |
| A module's own jars and its private libraries | the `.dmod`'s `java/` and **`lib/`** | that module's loader, after the kernel and the site | that module only |

- **Stop**: `DrishtiModule.stop()`, then the child context closes, the contributions are withdrawn, the class loader is dropped (a hot
  unload depends on this being leak-free; the runtime's tests load and unload a module many times and check that its loader is collected).

### 4.5 REST

The module's controllers (`@ModuleApi`) are mounted by the kernel under `/api/v1/<prefix>/`, behind the kernel's filters in this order:
TLS/identity → module gate (`DRS-1025` when off) → function gate (`DRS-1026`) → permission (`DRS-1027`) → audit → the module's
`DispatcherServlet` (one per module, bound to its child context). A module cannot register a filter, a servlet or a path outside its
prefix.

### 4.6 Python compute

- The module's `python/` packages are made importable **only in that module's runs**: a run submitted by `sample` gets
  `<module>/python` prepended to its sandbox's import path; another module's runs never see it. The kernel's `drishti_kernel` package and
  the locked libraries are shared.
- **Built (the old form, `python.engines`: frozen, removed in the next major release): the module's Python runs in the kernel's compute pool.** On load the module's vendored wheels are unpacked into
  `<data>/compute/modules/<id>/site` and a pool `m-<id>` joins the compute service (`ComputeService.addModulePool`, the same `Pool` and
  workers as a site's pool: one implementation); its workers' path is the SDK, that folder and the module's `python:` `path:` folders, so
  modules cannot clash. The reactive connector and compute requests name the pool. On unload the pool is withdrawn (`PYTHON_ITEM`, step 4)
  and the folder removed (`PYTHON_PATH`, step 7). A module whose `compute` part is not placed on a node gets no pool there.
- **Pack functions.** A pack's `python:` key may also declare `functions` (with `requires` and `version-range`): Python functions in package folders under the pack's `python/`, callable through the function catalogue (`docs/architecture/FUNCTION_CATALOGUE.md`, Sutra `call(...)`). They run in derived pools `fn-<pack>-<pool>`; the manifest keys are in the Python runtime guide of the engines repository (`python/README.md`).
- **No network, no pip at install time.** A module vendors its dependencies as pure-Python wheels (`py3-none-any`) in its wheels folder and
  lists them in `python.requires`; the verifier (V2) and conformance check C9 refuse a requirement without its wheel, a native or
  compiled file in the Python folders or a wheel, and an entry point without its module and class.
- Every run goes through the kernel's one door (`PythonRuns`): same strict sandbox, limits, audit line, the person's row rules on every
  frame. The audit line gains `module`.
- **Built: host libraries (`python.host-requires`).** The kernel makes one short run of the node's one Python (`drishti.python`) on every node where the module's
  `compute` part is placed, at every start: its version against `python.version`, and the installed version of every name (`importlib.metadata`). A miss refuses the
  module **on that node** (check `PY`, health `refused`, digest problem `python`) in one sentence with the exact command, for example *energy_analytics_py 0.2.0:
  this node's Python (/usr/bin/python3.12) lacks scipy >=1.13 and has pandas 2.1.4 (needs >=2.2). Run: /usr/bin/python3.12 -m pip install "scipy>=1.13" "pandas>=2.2" then
  drishti.py module add energy_analytics_py*; **the command is printed and never run** (no auto-install, no `.venv`, no registry). Two modules whose conditions on one
  library cannot both hold refuse the later one naming both. Each node's digest carries, per module, the versions found (`ModuleEntry.hostLibraries`: name to version,
  empty when missing), and `GET /api/v1/admin/modules` shows them per node (`hostLibraries`: versions, `ready`, `refusal`). `drishti.py doctor` and `setup` print one row per
  installed module that declares host libraries (the same sentence), from `tools/hostlibs.py`.
- **Built: the pool of a module that declares host libraries** gets the node Python's own site-packages **after** the SDK, the module's vendored site and its packages
  (`--host-site` of the worker); a module that declares none keeps the closed path. **Native-library threads are capped by the kernel** from `python.pool.threads`
  (default 1): the worker sets `OMP_NUM_THREADS`, `OPENBLAS_NUM_THREADS`, `MKL_NUM_THREADS`, `NUMEXPR_NUM_THREADS` and `POLARS_MAX_THREADS` before any engine imports a
  library (`--threads`). `resources.memory-mb` is the worker's memory limit unless the pool names `memory`. A pool a site writes in `compute.yaml` is not capped unless it sets `threads`.
- **A module names its Python engines in `module.yaml`, with no Java** (`engines.python`: one row `{id, entry}` per engine; the descriptor is
  `engines/descriptors/<id>.engine.yaml`, the settings `engines/<id>.yaml`): the engine host registers each one through one generic adapter over the worker shell
  (`SuppliedWorkerEngine`), with no generated code. The engines are identified by one SHA-384 digest over the module id, the canonical `engines` and `python`
  sections and every file of the package (path and hash, sorted, length-framed); the digest takes the place of the JAR digest in the pins, the kit certificate and the
  engine list, and the package's files are checked against the package's hashes at each start. The worker's copy of the package is a folder named by the full digest,
  checked byte by byte or rewritten before each start. A module folder runs its Python engines only on a single developer node (`drishti.modules.dev`); in a cluster or
  under production it is BLOCKED (`ENG-1007`) in words. A failed `python.version` or `host-requires` probe is BLOCKED (`ENG-1007`) in words. An engine id shipped by two
  modules is BLOCKED on both, naming the two (`ENG-1006`). A module may also ship engine JARs (`engines.jars`, the earlier form, still loaded); the two kinds are on
  together. `python.engines` and `python.pool`
  (the pool `m-<id>` above) are the old form: still read, frozen, one log line; `python.pool` without `python.engines` is refused
  (V1) naming `engines/<id>.yaml`; an engine named in `python.engines` and shipped in a JAR is refused (V1) in words. A `python:` section with no `engines:` makes no pool: the
  `host-requires` check (`PY`) and the verifier's folder, wheel and native-code rules are unchanged. BI python visuals and Python measures registered through `PythonRuns`
  stay design (shown in Build with the module's name).

### 4.7 The console part (loaded by the Drishti Console)

- **Where**: the console never reads the kernel's module folders: it receives the **console part** of each module (`console/`,
  `elements/`, `docs/` with the signed hash list) from the kernel once the kernel reports the module active. The Python
  console reads the part the kernel has verified and hosts it **declaratively** (section 4.7). A Spring Boot console would load it with the shared `drishti-module-runtime`.
- **`plugin.yaml` format 2**: everything the console shows for a module is declared (routes, the API proxy list, words, menus, Home
  cards, slots, settings page); format 1's `routers:` (FastAPI routers included at import) and the shared template loader go. Section 9
  is the design; format 1 is refused.
- **Java context builders** (optional, small; a module with none installs fully hot): `console/java/<id>-console.jar`, in the console's class loader for the module, which sees only
  `drishti-console-api`; a builder returns plain values and registers nothing. No Python runs in the console.
- **Templates**: one sandboxed Jinjava instance per module, namespace `<id>:`, which sees only the kernel's public layouts and its own
  files; a kernel template never includes a module's (rule 1) and a module never overrides a kernel template (section 9.2, 9.3).
- **Static files**: served from `/m/<id>/static/<version>/…` with a year-long cache (the version busts it) and SRI, only to people for
  whom the module is on and their lens uses it (today's `_module_asset_refused`, unchanged). The `drishti_` prefix stays (section 9.7).
- **Elements**: the module's `elements/<lib>/` is added to the Elements manifest with `module: <id>`; the loader's existing refusal applies;
  the module's Elements API range is checked against the console's train, and copies of Elements or vendored libraries are refused (section 11).
- **Help merge**: a page's `engine:` greys it (administrator) or leaves it out while the engine runs on no node; `console/help.yaml` heads and pages (today's `help-sections:` / `sections:`) merge into Help; the guides and tutorials
  are read from the module's `docs/` folder; the docs register gains the module's `docs.features` rows, so the docs gates check a module's
  docs like the kernel's.
- **Sitemap and menus**: module menu entries carry `requires: module:<id>` as today; lens files from `lenses/` replace
  `config/lenses/<module>/`.
- **Six contribution points, read through the module resolvers** (`core/module_parts.py`; the framework names no application, a module
  fills them by its own folder and they go with it when it is off or not in the distribution; a name the kernel or an earlier module by id owns keeps
  its first owner, the later one is left out and logged):
  1. *Pivot presets*: `console/pivot-presets.yaml` (`presets:`, the format of the kernel's `config/pivot-presets.yaml`), merged by `pivot_presets.merged`.
  2. *Knowledge*: `docs/knowledge/*.md` pages (the Knowledge section of Help, a group per module) and `docs/knowledge/glossary.yaml` (the glossary format of
     `docs/knowledge/`), merged into `WHAT <term>`, its type-ahead and the Home facts' links.
  3. *Menus and in-context pages*: `menus:` (as before) and `in-context:` (address → where it opens from) of `console/plugin.yaml`; the sitemap guard reads
     the kernel's `config/sitemap.yaml` with the modules' entries (`menus.spec_of(..., parts)`).
  4. *Admin pages*: `admin-pages:` of `console/plugin.yaml` (`id`, `label`, `route:` or `href:`, `icon`, `desc`): tabs after the kernel's in the Admin strip and
     ids of `ADMIN <page>`, for an administrator only, after the server's own `admin-pages` answer and under the distribution's `admin.pages` filter.
  5. *Data map contract links*: a module's `docs/contracts/` pages (`<code>.md` per kind, `packs/<pack>.md` per pack), listed in its `help.yaml` under a
     "Data contracts" section, give the data map (`core/datamap.py`) its links into the module's own Help pages, searched after the framework's
     `docs/contracts/` and only for a page the Help library holds (`datamap.build(..., module_docs)`, the hosted parts' `docs/` folders).
  6. *Guide data*: `docs/guide_data.yaml` in the module folder (the format of the framework's `tools/docs/guide_data.yaml`, each `file` and `sample` relative to
     the module folder) makes the data sections of the module's guides: `python3 tools/docs/guide_data.py` writes them between their markers and `--check`
     fails on a stale section, a kind with no contract, a sample that matches no file or a guide without markers. This one is read by the tool through the
     resolver's module list (`tools/resolved.py`), not by the console.

  The module developer's own list of what to put where is the table in [DEVELOPER_GUIDE.md section 1.6e](../guides/DEVELOPER_GUIDE.md#16e-the-seams-a-module-fills).

### 4.8 Order of start

1. Kernel core (settings, registry, licence, identity).
2. Discovery and verification of modules (4.2, 4.3).
3. **Data bindings resolved** for every need (section 5): before any module starts, so a module starts knowing which of its needs are bound.
4. Modules started in dependency order: class loader, child context, `DrishtiModule.start`, contributions registered.
5. Packs loaded (kernel packs, then modules' packs in module order), Sutras, lenses, functions.
6. Kernel services open (REST, console, scheduler, feeds); `module.started` events.

### 4.9 Failure: refused means absent

A refused module (any of V1–V8, a start failure or a crash in `start`) is treated exactly as *not installed*: no class loaded (its loader
is dropped), no bean, engine, job, API, pack, connector binding, route, menu, search hit, command, Help page, asset, AI tool, export or
embed. What remains:

- **Health**: one row per module: `LOADED`, `LOADED (degraded: 2 data needs unbound)`, `OFF (administrator)`, `REFUSED (reason)`, `TAINTED`.
- **Admin → Modules**: the same with the full reason, the check that failed, and what to do.
- **Words for people**: a typed function of a refused module answers *CRV is not available: the market_data module is not running (signature
  does not verify). Ask your administrator.* (administrators see the reason; others see *not available*).
- **A loaded module that faults at run time** is `FAILED` (Health, Admin → Modules): the module call guard took a surface out after repeated
  errors of the Java runtime, and the surface comes back by itself after its cool-down ([MICROKERNEL.md](MICROKERNEL.md) section 3).
- **A module added while the server runs that the start would refuse** (it does not boot, a requirement is not in the set, a retired setting
  or retired module a site still sets, a `settings.production-off` setting on under the production profile) is refused before anything is
  written: the add builds the set with its document by the start's own function and checks it first (`409 DRS-1036`, *Nothing was
  changed*). **One that fails after its document was written** (a claim taken, its own start, any fault on the way) is taken back: the
  module's row as it was before (its earlier document, its withdrawn row, or *no document*: an `unset` row the set reads as no row, never a
  withdrawn row that would keep the id out), the snapshot rebuilt from it (the module unloaded through the gate if it loaded), the grants the
  add wrote written off, and a file the add copied deleted only when its module is not installed after all. Nothing of it stays.
- **Kernel keeps running**; a refused module never stops the kernel. A refused *required-by-distribution* module (section 6.2, `required:
  true`) makes Health `DEGRADED` for the whole instance.

### 4.10 Adding and removing a module while the server runs

| What | When a change counts |
|---|---|
| Packs, Sutras, lenses, Help, BI content inside a module | **hot** (the pack reloader) |
| Settings of a module | hot where the schema marks a key `hot: true`; else *restart needed* |
| Data bindings | hot (section 5.8) |
| A module's lenses, functions and packs, and the pages, menus, words and Help that follow them | **at once** on a switch (the ledger; [SWITCHES.md](SWITCHES.md)) |
| A module itself: its code (Java class loader and child context, routes, contributions), packs, engines, live tables, BI, console part, settings | **at once** on `module add` / `module remove` (below); a restart installs the same set |

**The one path.** `POST /api/v1/admin/modules/add` and `/remove` (and `module add / remove`, Admin → Modules, an approved four-eyes
proposal) check and audit in `ModuleSetCoordinator`, then ask the node's one module set service (`ModuleSets`, the `ModuleSetService`
bean). It is the one caller of the snapshot's swap. One change at a time on a node: a second waits, bounded, then is refused in words, and a
change reached from inside a change (a module's start code calling back) is refused. Each change writes the set document (the override
store, scope `module`), then runs **the one path** (`ModuleSets.reconcile`; the start's reconcile, an add, a remove are this code):

1. **Build** the whole next snapshot (`ModuleSetPlan.build`), with every package the node runs **pinned** to the content hash it runs: a
   newer `.dmod` of another module dropped into a folder is listed as available and adopted at the next restart (or by a remove and an add
   of that id), never half adopted by a change of some other module (a new entry, console part and packs over the old code).
2. **Gate and drain** every module the build no longer holds (section below: in-flight work).
3. **Swap** it in (a swap that lost to another writer is built again over the newer snapshot, twice at most).
4. **Wait for the listeners** at most `drishti.modules.notify-seconds`; when a module leaves, the wait goes on up to that bound per listener
   (each waits at most that long for its own lock), so nothing is unloaded while the packs or the engines still follow. A listener still
   running past that: nothing is unloaded by this change (a remove is taken back). A late or failed listener is named in the answer and in
   Health's `moduleSet` row, and told again before the next change (`ModuleSets.retryReaders`).
5. **Cancel the leaving modules' work** (spec R4): the tasks of their executors are told to stop at once and given at most
   `drishti.modules.unload.cancel-seconds` (60) in all; their Python runs are cancelled with their pool.
6. **Apply**: bring the node's loaded modules to it (`ModuleNode.apply`, under a lock bounded like the change): unload hot what left, load
   what came. The class loaders' **leak checks run after the change**, with no lock held (each may take seconds of collections).

**Add.** By the id of an available package, or by the absolute path of a `.dmod` on the machine (copied into the added folder through a
`.part` file; a file already in a modules folder stays where it is). The document names the package's content hash. The new module is
verified against the loaded set (claims, requirements: `ModuleRuntime` verifies only what is new) and loaded: class loader, child context,
routes, contributions; its packs, engines, live tables, BI folders and console part follow through the listeners (section 4.2). Who may use
it at once: administrators only (switch ledger row `role:*` off) unless the add says `everyone` or roles; a module that has role rows
already keeps them. **The rows are written before the document**, so before the module can serve; a node that stops between the two leaves
rows for a module that is not installed, never an installed module with no row. They are written by the one writer of module access rows
(`ModuleAccessRows`, the same as Admin → Modules → Access: the role must exist, a grant also grants what the module requires, a
`module-grant` or `module-deny` audit line, `module.access.changed`). When the module has role rows already (an earlier install's, or
the closed rows a taken-back add left), the add writes none and its answer says the rows were kept and where to change them. An add that
does not load is taken back (section 4.9): every access row it wrote gets its earlier value back, the rows its grant wrote for the modules
it requires included; a row it created (the ledger keeps a row once written) is written off, or, for the `role:*` row of a required module,
to what `drishti.modules.entitlement.default` gave it.

**A stop between the copy and the rows.** A file is copied into the added folder before any row is written. A node that stops right
then finds, at its next start, a package nobody installed: with a named distribution it is listed as available, as a file an operator
dropped into a folder is; with no distribution named, every offered package is in the set by itself, so it loads with no row and
`drishti.modules.entitlement.default` decides who may use it (open when not set). That is the same as an operator copying the file by
hand, and it is accepted: remove it, or set its access in Admin → Modules → Access.

**Remove.** Refused in words, with nothing changed, when an installed module requires it (`required by X: remove that module first`) or
when the distribution marks it `required: true`. Then the document is withdrawn and the one path runs. A remove that does not complete
(work still inside, an engine job, readers that did not follow, a module that stays loaded, any fault) **is taken back**: the module's
row as it was is written back and the node brought to it again, so store, snapshot and node agree. Done: a package in the added folder is
deleted; one in an operator's or an application's folder stays and is listed as available.

**In-flight work (every unload, of every path).** The module's **gate closes**: a new request to its API, and a new call of the kernel into
it (the call guard's views, `run`), answers `404 DRS-1025` ("being removed"); only the change's own thread passes (the unload still calls
the module's stop). Its **streams** (an answer of `text/event-stream`) end with the event `module-removed` (`{"module", "detail"}`) and
complete. Then the **work already inside** runs to its end within `drishti.modules.unload.grace-seconds` (30): requests, the async
answers they started (counted until they complete, not when the first dispatch returns) and the kernel's calls into it (the call guard is
the one boundary every call crosses and counts them). None of its engines may be preparing a snapshot (checked with the gate closed, so
none starts after: `wait for it to finish, or stop the engine in Admin -> Engines`). Nothing is cut off half way and nothing partial is
published. Work still inside at the bound refuses the change (`1 request or call is still running in it after 30 s; nothing was removed`),
every gate opens again and the module keeps serving. After the unload: the engines whose file left with the module are shut down with
their schedule triggers cancelled, placement forgets the module (`module.removed`), and the gate filter answers `404 DRS-1025` for a
mounted route of a module the registry no longer knows (it never passes without the entitlement check).

**Class loaders.** An unloaded module's loader is collected when nothing in the JVM points at its classes (the leak check proves it). When
it is not, the module is still functionally gone, the remove's answer and Health say its classes stay in memory until the node restarts
(`restartRecommended`) and name the live threads that hold it (a thread of the module's class, or one whose context class loader it is;
any other holder, a static, a cache or a registration of a shared library, is said to be one), and after three leaked loaders of one id a
further hot load of it on that node is refused until a restart. On a JVM that ignores `System.gc()` (`-XX:+DisableExplicitGC`) the check
cannot prove anything: it says *not checked* and counts no strike.

**What an unload reaches, and what it does not.** Withdrawn: routes, contributions (connector extensions and feeds among them), the child
context, the module's executors (cancelled, step 5), its Python pool and runs, its streams (closed with the event), its engines' files and
schedule triggers, its packs, its placement, its class loader. **Not reached, said as it is:** an Arrow allocator a module opens itself
(the Arrow classes are the kernel's, visible to a module): it does not pin the module's class loader, so the leak check is silent, and its
memory stays until it is closed; a module closes what it opened in its own stop (its `DrishtiModule.stop` or its context's destroy
methods, which the unload runs), and the kernel does not track it. An Arrow Flight stream is served by the kernel from the lake, never by a
module, so a remove has none to close. **Engine JARs** are read from the server's engine `lib` folders at the
start; a `.dmod` brings engine *files* (`engines/<id>.yaml`) and the module's own engines (`engines.python`, or the JARs of `engines.jars`),
which the engine host installs while the module is on and closes after it is off or removed (`EngineHost.filesChanged`); a JAR in a module's
`java/` or `lib/` is module code, loaded by the module's own loader. **Child processes:** the only child that is given the module folders
(`drishti.module.homes`, `drishti.module.dir.<id>`) is the lake loader of the data inbox, one process per load, started with the snapshot
of the moment it starts (`DrishtiLakeCatalog.childProcessSettings`, read from the holder); a load running across a swap finishes with the
folders it started with, bounded by its load timeout, and the next load has the new ones. Python workers are given their own pool's
folders, and a module's pool goes with the module; engine workers are given no module folder. No long-lived child needs restarting.

**A start that cannot read the documents.** When the start's reconcile fails (the override store cannot be read, a build fault), the node
does not fall back to every offered package: it loads only the distribution's `required: true` modules (a module an administrator removed
must not run again because a read failed), Health's `moduleSet.startFailed` says why, and the reconcile is tried again every 30 s (20
times at most) until it succeeds.

**The development build:** the SDK's harness and the developer's IDE run the kernel with the modules folder holding the module's source
folder (`drishti.modules.dev`), same loader, same checks except the hash list, a development mark in Health (section 8.5). There is no
"on the class path" second path.

### 4.11 Modules in a cluster

**As built.** Each node boots the packages of its own modules folder and decides each module's state for itself (section 4.3); the cluster knows what every node booted
(the digest, section 4.2.2) and **the site decides which node runs which part of a module** (`config/placement.yaml`). Nothing sends a module from one node to another, and a
running cluster does not take `module add` or `module remove`: the server answers `409 DRS-1033` in words and changes nothing (a single server adds and removes while it runs,
section 4.10). Installing, upgrading and removing a module on a cluster is the file, node by node:
[CLUSTER_GUIDE.md section 1.10](../guides/CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster). Placement, its file, its plan-then-apply change and its errors are
[CLUSTER_GUIDE.md section 1.9](../guides/CLUSTER_GUIDE.md#19-module-placement); this section holds the design they follow. Drishti\*net itself (membership, gossip, the capability digest,
routing, roles and tags) is [CLUSTER_GUIDE.md section 1](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet).

![Modules in a cluster: a module's API on main and b, its compute on b only, feeds on main as a singleton, nothing on c; a sample module's compute on one GPU node; the console through the registry and the proxy](kernel-and-modules/diagrams/cluster-modules.svg)

#### 4.11.1 Explicit placement

- A module part runs on **the nodes the site names**, by node name or by a node label (a resource class such as `heavy` or `web`, or `role:<name>`, from `config/net/node.yaml`).
  **In a cluster there is no all-nodes default**: a part not listed runs nowhere and Health and Admin → Cluster → Modules say *not placed*. A single node places a module the file does
  not name on itself (Health notes *single node: placed here*). Modules still inside the server count as placed on every node, unguarded, and a placement that names one is refused.
- **One home**: `config/placement.yaml` (`drishti.placement.file` moves it), changed as a plan that a second administrator applies, audited, effective at once without a restart.
  The example: [examples/site/placement.yaml](kernel-and-modules/examples/site/placement.yaml).
- Placement decides who **runs** a part; it does not decide who **holds the file**: every node boots every package of its own folder (section 4.11.4).

#### 4.11.2 Placement per part, with resource classes

The manifest declares the module's **parts** and each part's **resource class**; the site places each part separately, so heavy parts go on fewer nodes than light ones.

```yaml
# module.yaml (the publisher declares the parts; never where they go)
parts:
  api:      { class: light,     contains: [rest, view-augmenters, explain, functions] }   # the façade
  compute:  { class: heavy,     contains: [engines: [align], kind-providers, python-items], memory-mb: 6144 }
  feeds:    { class: feed,      contains: [feeds] }                                         # always singleton
  jobs:     { class: singleton, contains: [scheduled-jobs, results-publish] }
  console:  { class: light,     contains: [console-bundle, help, glossary] }
```

A module with a REST namespace (`api: {prefix: …}`) always has the `api` part: when its `parts:` do not name it, the part is `api`, class `light` (a request to a path no other part
declares belongs to it); a module that declares no parts has that one part.

| Class | Meaning | Guard |
|---|---|---|
| `light` | registry entries, the REST façade, Help, the console part | may be placed widely |
| `heavy` | compute engines, `KindProvider`s, Python items; declares `memory-mb` | a **`max-nodes`** limit in the placement; a plan that puts it over the limit is refused (`DRS-1030`) |
| `feed`, `singleton` | feeds, schedulers (the `feeds.refresh` timer among them), daily jobs, publishing official results | **exactly one runner**: the first live placed node by name; the next placed node takes over when it stops, never an unplaced one |

#### 4.11.3 Guards against heavy work spreading

- **Singletons run once.** Every node sees the same placement and the same members, so all agree on the owner without a vote.
- **A node never computes for a part it is not placed for.** A request for a part runs on a node only when the part is placed there; any other node forwards it once, for the same
  person, to a placed node that is up, and the answer's `X-Drishti-Placement` header names the node that ran it. With none up: `503 DRS-1032`.
- **A plan that puts a heavy part on every node is refused** (*on 3 of 3 nodes: allow-all*) unless the placement says `allow-all: true` and a second administrator applies it.
- **Health and Admin → Cluster show the effective placement**: per module and part, the nodes placed, up, and the owner of a singleton.

#### 4.11.4 Install on each node

- **One file, every node.** A module is installed by putting its `.dmod` into the modules folder of each node (on AWS with EFS, the one shared folder; the three nodes of the local
  stack share one checkout and so one folder) and restarting that node. No coordinator, no per-node deployment, no replication: a node never receives a module from another.
- **Every node verifies itself.** Each node's boot checks the hash list, the kernel range, the allowance and the licence (V1–V9) of its own files; a node never trusts another's
  verification. A module refused on one node is absent there and shown in its Health.
- **Placement decides who runs what.** A node boots every package of its folder and runs the parts placed on it (section 4.11.2); a node with no part of a module forwards the
  module's requests to a placed node that is up (section 4.11.5).
- **A late joiner** has its own modules folder: put the packages in, start it, and it serves the parts placed for it from its start.

#### 4.11.5 Routing and availability

- Drishti\*net routes a module's API calls to nodes where that part is placed and up (each node's digest carries a `modules` part: id, version, content hash, origin, state, the parts
  placed here and the problems, section 4.2.2). **Failover stays inside the placement**: the next placed node, never an unplaced one.
- **No placed node up** for a part: the part is **unavailable** (`503 DRS-1032`), not absent. Saved artefacts, schedules and data stay; nothing is marked. Absent (section 12) is
  only for an off or missing module.

#### 4.11.6 Drift

- Each node publishes its modules in its digest: per module the **content hash** (SHA-256 of `DMOD.MF`), origin, state, the parts placed there and its problems, with the boot's
  **fingerprint** (section 4.2.2). **Drift** is a node that booted other content than the majority, or that lacks a module the others booted.
- Admin → Modules shows the **nodes × modules matrix** (each cell the content hash a node booted, marked when it differs from the majority) and each node's fingerprint, agreeing or
  not; Admin → Health (`net.modules`) and Admin → Net's warnings say *nodes disagree on module market_data*, naming the nodes. Nothing is re-sent between nodes: the fix is the
  right `.dmod` in that node's modules folder and a restart (section 4.11.4).
- A node whose package was refused runs nothing of it, and requests go to a placed node that is up.

#### 4.11.7 How the console interacts

- **The console never talks to "a node's module".** It asks the cluster through its entry node (`backend.urls` with discovery:
  [CLUSTER_GUIDE.md section 1.8](../guides/CLUSTER_GUIDE.md#18-the-console-and-several-servers)) which modules are loaded and what each person may list; the module's console
  part is read from the server (`GET /public/modules/console`), and **its API calls go through the console's API proxy (section 9.5) to the kernel's entry node**, which routes
  by placement as in 4.11.5.
- A person's activation (section 19.3.2) is one preference document replicated with the person's other preferences between the nodes; when a peer's change arrives, this node's
  consoles hear the same change as on the node it was made on, and only that person's live feed carries it.

#### 4.11.8 Rolling restart

- A cluster takes a new version of a module node by node: replace the file on one node, restart it, check Health, go on. While the roll runs the nodes' content hashes of the module
  differ, which Admin → Modules and Health show as drift (section 4.2.2).
- Rolling back is the same in reverse: the old file back, the node restarted.

## 5. Data needs and connector binding

The heart of requirement 4: **a module says what data it needs; the kernel decides where that data comes from.**

![Data needs and kernel-controlled binding: a module's kinds, the kernel's bindings, and the site's sources (examplelake Delta, Kafka, the demo lake, the secret store)](kernel-and-modules/diagrams/data-binding.svg)

### 5.1 Who owns what

| Thing | Owner | Where |
|---|---|---|
| Connector **types** (plugins) | kernel | `plugins/drishti-plugin-*`, the kernel's plugin folder |
| Connector **configurations** (a Kafka cluster, a JDBC database, a Delta root on S3) | the site's data administrator | `config/connectors/<name>.yaml` (unchanged), credentials as references `${secret:…}` |
| **Credentials** | the site's security administrator | the kernel's secret store (environment, a secrets file outside `config/`, or an external vault) |
| Lakes and their tables | the site | `config/lakes/<lake>.yaml` (unchanged) |
| **Kinds and their contracts** | the module that defines them (`provides.kinds`), or the kernel (core kinds) | the module's packs (`packs/<pack>/contracts/*.contract.yaml`) |
| **Data needs** (which kinds a module reads or writes, which contract versions, required or optional) | the module | `data/needs.yaml` in the `.dmod` |
| **Bindings** (kind → which connectors / lake tables serve it, in what read order, live or not, and where produced kinds are written) | the site's data administrator, **through the kernel** | `config/bindings.yaml` (new) + Admin → Data bindings, four eyes |
| Default bindings for a product | the distribution | `bindings.defaults` in the distribution file (section 6) |

### 5.2 Contracts: the format the kernel owns

The contract format is today's `*.contract.yaml` (kind, mnemonic, pack, version, class, grain, key, dated-by, cadence, fields with type and
presence, vectors) with **one change**: the `storage:` block (which named a connector, a plugin and a table) is
**removed from the contract** and replaced by a connector-free **hint**:

```yaml
binding-hint:                 # what a site usually binds; never a connector name, plugin or location
  lake-table: market.equity-index           # the table name a lake file would use
  partition: [BUSINESS_DATE]            # the first partition is always the business date
  live: optional                        # a live source makes sense (intraday)
  test-data:
  - data/testdata/market_data/equity-index  # the demo lake's sample for this kind
```

The kernel reads `contract-format: 1`; a module declaring `contracts: ">=1 <2"` is checked at V3.

A contract may add `audit: every-view`: every read of the kind by a person is then a line in the audit trail
([ARCHITECTURE.md section 18, View audit](ARCHITECTURE.md#18-security-and-identity)). The module writes nothing for it.

### 5.3 Data needs (`data/needs.yaml`)

Each need: the kind, the contract version range, `use` (`read`, `write`, `live`), `required` (true / false), `any-of` groups, the
functions and engines that depend on it, and its `demo` allowance. The market_data module's needs, abridged (the full file:
`modules/market_data/data/needs.yaml`):

| Kind | Contract | Use | Required | Notes |
|---|---|---|---|---|
| `ir-curve` | `>=1.0 <2` | read | no | the CRV screens |
| `fx-spot` | `>=1.0 <2` | read | no | the FX screens |
| `fx-vol-surface` | `>=1.0 <2` | read | no | the FXV screens |
| `equity`, `equity-index` | `>=1.0 <2` | read | no | the EQ and EQX screens |
| `credit-curve` | `>=1.0 <2` | read | no | the CDS screens |
| `calendar` | kernel `>=1.0` | read | yes | business dates; a kernel kind |

A kind a module derives from others is **computed**, never bindable, and not listed as a need.

### 5.4 Bindings (`config/bindings.yaml`)

**Bindings are per kind, not per module.** A kind is one dataset at a site; every module that needs it reads the same binding. The file
([examples/site/bindings.yaml](kernel-and-modules/examples/site/bindings.yaml)) is an example site:

```yaml
bindings:
  ir-curve:
    read: [market-store]                               # a Delta connector on examplelake (lake: examplelake)
    live: market-kafka                                 # live updates (a Kafka connector)
  fx-spot:
    read: [market-redis, market-store]                 # read order: Redis for recent days, Delta behind it
  equity-index:
    demo: true                                         # explicitly the demo lake (a test site)
```

| Key | Meaning |
|---|---|
| `read` | connectors that serve the kind, in read order (Redis for recent days, Delta behind it) |
| `union` | rows from all of them (one store across several connectors) |
| `live` | a connector that pushes changes (Kafka, RabbitMQ, ActiveMQ); subscribers get them through `Kinds.subscribe` |
| `write` | where a produced kind is written: a lake and table (the kernel's writer; the module never names a path) |
| `demo` | `true` binds the demo lake's samples explicitly |
| `for:` (exception) | a per-module override, `for: {sample-qc: [qc-store]}`; allowed only for kinds marked `shareable: per-module` in their contract (Q4) |

**Status:** connector files keep `plugin`, settings and `lake:` and name no kinds; `config/bindings.yaml` is the one home (a `kinds:` line in a connector file is ignored). The Pack designer proposes its binding to Admin → Data bindings (the file connector saved through the connectors API, each kind proposed for a second administrator's approval); there is no `site/` folder side path.

### 5.5 How a kind finds its data (resolution)

**The order a kind's connectors are decided in is section 18.6** ([Configuration resolution](#18-configuration-resolution-packs-connectors-bindings-and-inbox-rules)); this section and 5.4 and 5.6 follow it when it is built.

For each kind any loaded module needs, in this order, first hit wins:

1. **The site's binding** in `config/bindings.yaml` (as approved).
2. **The distribution's default** (`bindings.defaults`, section 6), e.g. `drishti.finance` binds a module's kinds to `examplelake` tables by
   their hints when a lake file holds them. Today: the kind's route in its pack, then the connectors whose pack template names the kind
   (`kinds:` in the pack's `connectors:` templates, never in the written connector file), then the sources that name the kind themselves.
3. **The lake convention**: a configured lake (not demo) whose lake file has the contract's `binding-hint.lake-table` table, read by a
   connector of the lake's format → bound, marked `AUTO` (Admin shows *found by convention: confirm*).
4. **The demo lake**, only while `drishti.demo.enabled` and the need allows demo: marked `DEMO` (amber everywhere: "demo data").
5. Otherwise **UNBOUND**.

The router reads in the same order: a bound kind from its bound connectors (the `read` list, then `live`) and no other; a connector that
names no kind is asked for a kind only when one of these steps picks it, never merely because its plugin could read the kind.

Demo and real never mix ([DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md)): a kind is either demo or real; a pack whose kinds are bound
to more than one lake is `DEGRADED` (today's warning, moved from packs to bindings).

### 5.6 What a missing or bad binding does

| State | Meaning | Effect |
|---|---|---|
| `BOUND` | a source serves it; its schema satisfies the contract range | normal |
| `AUTO` | found by convention | normal; Admin asks to confirm |
| `DEMO` | demo samples | works; "DEMO DATA" badge on screens using it |
| `STALE` | bound, but no load within the contract's cadence | works; Health amber *ir-curve last loaded 2026-11-04 (cadence daily)* |
| `MISMATCH` | the source's columns or types break the contract (a required field missing) | **treated as unbound for that need**; Health red with the columns |
| `UNBOUND`, required | nothing serves it | the module **loads but is degraded**: functions that depend on the need are off with the reason (*CRV needs ir-curve: no source is bound; ask your data administrator*); others work |
| `UNBOUND`, optional | nothing serves it | info only; dependent features hidden (e.g. a screen that reads an optional kind) |

A binding that names only connectors no file defines (their files removed, their pack not loaded) is set aside: Health lists it as a
problem and the kind resolves as if unbound by the site (the next steps of section 5.5). A need on a kind the site does not offer at all
(no loaded pack defines it and nothing binds it) switches nothing off: the pack switch decides those functions; Health still shows the
kind UNBOUND. The one-time upgrade writes `bindings.yaml` from the site's own connector files only: a file a pack's template generated
and nobody edited is the distribution's default (it resolves by step 2 or 3), a connector switched off by its file or the properties is
left out, and a connector defined only in properties is never written into the file.

`any-of` groups are satisfied by one bound member. Health lists `needs[]` per module; `GET /api/v1/admin/bindings` answers the same.

### 5.7 Computed kinds and the end of module connectors

A module does not ship connectors. What it derives from other kinds, it **computes**: a `KindProvider` in the module, a *computed kind*
(`provides.kinds[].computed: true`), never bindable, always the module's. The transport part of a live feed (reading Kafka) is the kernel's Kafka
connector bound as the kind's `live:` source; the module subscribes to the kind.

### 5.8 Changing a binding

Admin → Data bindings: proposed, approved by a second
administrator (four eyes), audited, applied **hot**: the kernel validates the new source against the contract, swaps the route, publishes
`binding.changed`; modules drop their caches for that kind. A binding change never needs a module restart.

### 5.9 Two modules, one kind

- One binding per kind: two modules that both read `ir-curve` read the one binding.
- **Contract ranges must intersect**: if one module needs `ir-curve >=1.0 <2` and another needs `>=1.3 <2`, the bound source must satisfy
  1.3+; V7 refuses a module whose range cannot meet the kind owner's version (*sample needs ir-curve >=2.0; market_data provides 1.4*).
- **One owner per kind**: the module that defines it in its packs; another module that needs it `requires` the owner (optionally) or uses
  a kernel kind. Two modules defining the same kind id → V6 refuses the second.
- Per-module views of a kind are row rules and masks (permissions), not separate bindings; the `for:` exception is Q4.

### 5.10 Credentials never inside a module

- A module's files contain no connector, plugin, host, URL of a data source, user name, password, key or token: the packager and V1 scan
  for connector keys (`plugin:`, `connector:`, `bootstrap-servers`, `jdbc:`, `password`, `secret`, `token`) and known secret patterns, and
  refuse. The one exception is the read-only **connector templates** (section 18.5): a pack's `connectors:` section and a source module's
  `connectors/` files travel with the module (an installed module serves its kinds as its source folder does) and name plugins, kinds and
  lakes, but every host, user and secret in them is a `${...}` placeholder the site fills; the site's override and secrets stay the site's.
- At run time a module has no API to read connector settings or secrets; `Kinds` returns rows, never the connection.
- Feeds a module ships (public sources such as the ECB rates) name a public URL and need no credentials; one that needs a key reads it
  from the kernel's secret store by a **name the site provides** in the feed's binding (`feeds.market_data.api-key: ${secret:ecb}`), not from
  the module.

## 6. The distribution file (white label)

### 6.1 What it is

![White label: drishti.finance and drishti.public-sector drawn from one kernel build with different modules, brand, theme, lenses and Home](kernel-and-modules/diagrams/distributions.svg)

One YAML file, `config/distributions/drishti.<name>.yaml` (chosen by `--distribution <name|path>`, `DRISHTI_DISTRIBUTION` or
`drishti.distribution`; none: Drishti All), that turns the kernel into a product: which modules, which
brand and theme, which lenses and Home, which docs, which default bindings. It folds today's scattered product settings
(`drishti.edition`, `ui.product`, `ui.copyright`, `drishti.branding.*`, the lens files' `title`, the old default pack list) into
one place, **as the one way**: a deprecated key is read and named on Health as deprecated. Built:
[section 20.7](#207-how-it-works).

**Kernel and console.** The same file format serves both blocks. On a kernel it decides **what is loaded** (modules, default bindings); on
a Drishti Console it decides **the presentation** (brand, theme, lenses, Home, the modules shown, docs). A console in front of several
kernels shows the intersection of its distribution and the modules active on those kernels, so one estate can run
differently branded consoles over the same kernels. Brand and theme are always tokens, never module CSS (section 11.6).

### 6.2 Fields

| Field | Meaning |
|---|---|
| `distribution` | id (`drishti.finance`) |
| `version` | the distribution's own version |
| `kernel` | the kernel product version range it was tested with |
| `brand` | `product` (name in the top bar), `product_native`, `tagline`, `owner`, `copyright`, `logo` (light/dark files), `favicon`, `about` page text, `support` contact |
| `theme` | the theme token set (`finance-navy`), overrides of tokens (`--ac`, `--bg`…), default mode (dark/light/system), density |
| `modules` | each module id, with `required: true` (fixed: always installed, never removed or switched off, section 3.3) and `enabled: false` (left out) as options; `modules: all` is every offered package. Every module listed must be present or the start stops naming it |
| `lenses` | which lenses are offered, the default lens, per-lens title overrides |
| `home` | the default Home per lens, cards and chips order, the welcome text |
| `menus` | top-level menu order; menu entries hidden for the whole product |
| `features` | presets of switches (today's `config/distributions/kernel.yaml `features:``) |
| `docs` | which Help sections and tutorials show, their order, the docs title ("Drishti Finance Help"), extra pages from the distribution's folder |
| `bindings.defaults` | default bindings for this product (section 5.5) |
| `demo` | whether the demo lake ships and is on |
| `glossary` | extra terms |
| `locale` | default language and formats |

### 6.3 Examples

The shipped distributions (Drishti Finance, Drishti Public Sector, Drishti Kernel, Drishti All), what each holds and how to start each:
the distributions part.

- [examples/distributions/drishti.finance.yaml](kernel-and-modules/examples/distributions/drishti.finance.yaml): an example distribution file.

### 6.4 How Help and docs follow

Help is assembled at start from the kernel's pages plus each loaded module's pages, filtered by the distribution's `docs` (sections and
order), then by the person's lens and functions (as today). The product name in every page is the brand's (`{product}`), never a literal
(the branding rule). Exported PDFs, the About page and the console title use the brand. Docs built
for print (`docs build --distribution drishti.finance`) render the same selection.

### 6.5 What a distribution may not do

It cannot add code, connectors or credentials; it names modules, never contains them. It cannot widen a licence (the licence still
decides). It cannot rename functions (command words are the modules').

### 6.6 Distribution builds

A distribution is assembled from the kernel jar, the console, the connector plugins, the named `.dmod` files, the distribution file and the
brand's assets. Installing it is unzipping it; the modules are the `.dmod` files of the distribution's modules folder, booted at the
first start. A packaging command for it is not built.

## 7. Lifecycle and tooling

### 7.1 The command line

The file commands below need no running server; `module add`, `module remove`, `module status` and `module list --available` ask the
running server (section 4.10).

| Command | Does |
|---|---|
| `drishti.py module pack <folder> [--jar <jar>] [--out <dir>]` | packs a module folder (`module.yaml` at its root) into `<out>/<id>-<version>.dmod`, the same bytes on every run, with its `.sha256` |
| `drishti.py module verify <file> [--conformance]` | the package rules and API ranges through the server jar's own verifier; `--conformance` adds the checks C1–C18 (`module check` is the same with the checks on); `--modules-path <folder>[,<folder>]` names where the modules it requires are looked for |
| `drishti.py module inspect <file or folder>` | what a package or module folder is and holds, and the hash list's verdict |
| `drishti.py module list [--loaded] [--available] [--json]` | the `.dmod` files of the modules folder; with `--loaded` also what the server booted or refused and why; with `--available` the packages the module set does not name |
| `drishti.py module add <id\|file> --reason "…" [--entitle admins\|everyone\|role,role]` | adds an available package (or a `.dmod` on the server's machine, by its absolute path) to the running server's module set (section 4.10); administrators only until granted, unless `--entitle` says otherwise |
| `drishti.py module remove <id> --reason "…"` | takes a module out of the set while the server runs (section 4.10) |
| `drishti.py module status [<id>] [--json]` | each module's state on every node, the problems and the proposals waiting for a second administrator |
| `drishti.py module run <file>` | the developer's loop: the kernel with this module only on a free port (section 8.4) |
| `drishti.py module visual` | adds a visual kind (an Elements extension) to a module folder |

A module is offered by copying its file into a modules folder and installed by the module set (the distribution's list, or `module add`
on the running server); `module remove` takes it out without a restart. `add`, `remove` and `status` ask the running server; on a cluster the server refuses `add` and `remove`
(`409 DRS-1033`, section 4.11) and a module is installed as a file on each node. `--go-without NODE` is accepted by `module add` and has no effect. The previous version is whatever file the operator keeps. The data bindings and the distribution file are edited as files (sections 5 and 6) and in Admin.

### 7.1a The runtime lifecycle

Modules, packs and connectors share one lifecycle (init, start, suspend, resume, shutdown), with health, stats and one dependency graph:
[LIFECYCLE.md](LIFECYCLE.md).

### 7.2 Admin → Modules

The page is for administrators and has four tabs over a strip of the cluster's nodes ([ADMIN_GUIDE.md section 25](../guides/ADMIN_GUIDE.md#25-modules) describes the screen; the data is
`admin-modules/2`, section 4.2.2).

| Tab | Shows | Acts through |
|---|---|---|
| **Installed** | each module with its version, origin (first-party, third-party, development), whether it is loaded, on or off and why, the modules refused with the reason and the fix, the nodes × modules matrix, the extra libraries (marked *lib*), and the switch (a reason is required, audited) | `POST /api/v1/admin/modules` (switch, grant, deny); **Remove from the set** on a row: `POST /api/v1/admin/modules/remove` |
| **Available** | packages the module folders hold that the set does not name: title, version, file, what it needs, and whether it can be added | **Add**: `POST /api/v1/admin/modules/add`; the list is `GET /api/v1/admin/modules/available` |
| **Access** | modules × roles (granted, denied, Everyone) and each module's activation policy | `POST /api/v1/admin/modules` with a `grantee`; the grid is `GET /api/v1/admin/modules/access` |
| **Activity** | the module events of the audit log, newest first | read only |

`/admin/modules/setup` is the first-run page of an installation with no module: Place (copy the `.dmod` files into the module folder), Add, Grant and Check.

### 7.3 Who may install

Putting a `.dmod` into a modules folder is a file operation on the server's machine, so the operating system's permissions and the site's own change process decide who may do it;
the kernel verifies every file at every start and refuses what fails a check. **Adding a package to the running set and removing a module** (section 4.10) needs the
permission `modules:install` (every administrator holds it unless the site narrows it; a personal API token never does), a reason that is kept in the audit log, and, on a
production installation (`drishti.profile: production`, or `drishti.modules.four-eyes: on`; `auto` follows the profile), a second administrator holding the permission: the change
is then a proposal in the Approvals inbox (kind `module`), the proposer can only withdraw it, and approving it runs it. Data bindings and settings stay proposals in the same inbox.
Who may **use** a module once it is installed is entitlement (section 19.3.1) and activation (section 19.3.2).

### 7.4 Upgrade and rollback

- Upgrade: replace the file (one package per module id) and restart; `module.started` carries the new version; the module upgrades its own state files when it starts. On a
  running single server a newer file of a module that is installed is listed as available and adopted at the next restart, or by a `module remove` and an `module add` of that id
  (section 4.10). A cluster restarts node by node (section 4.11.8).
- Rollback: put the previous file back and restart; state written by the newer version must be readable by the older.

**Upgrading from a release whose module ids had hyphens.** Module ids are underscore ids (section 3.3). The server maps the old ids by one table, `module-id-renames.properties`
in the `drishti-api` jar (`ModuleIdMap`: `market-data` to `market_data`, `external-data`, `reference-data`, `news-and-events`, `trading-systems`, the `source-*` systems and the
rest of the shipped and example ids); an id the table does not hold is returned unchanged. There is no migration step: start the new release on the old data folder.

| What | What the server does | What you do |
|---|---|---|
| The switch ledger and its log (module rows and role grants), the override store (module-set documents, the revision log and each document's `id`) | rewritten once, when the ledger reads such a row; where an old and a new row both exist the newer stamp wins | nothing |
| A module's data folders `<data>/modules/<old id>` and `<data>/compute/modules/<old id>` | moved to the new id once, at the first use, when the new folder does not exist | nothing |
| `proposals.json` of the Approvals inbox and each person's activation preference (`modules/activation`) | read as the new ids; written back in the new form at the next change | nothing |
| Settings keys in your own files: `drishti.modules.<id>.enabled`, `.activation`, `.entitlement`, and `config/modules/<id>.yaml` | **not touched** (operator-owned text); a key with a hyphen id names no module | rename the id in each key and file |
| A distribution or application file that lists a hyphen id in `modules:` | **not touched**; the start stops, naming the id | rename the id |
| Lake domain folders and feed state named after the module (`<data>/lake/market-data`, `feeds/market-data`) | not touched | `mv` the folder, or reload |
| Staged package files `<id>-<version>.dmod` with an old id | a stale file with the old name is ignored as a package of an unknown id | take it out of the folder; put the package built for the new id |

### 7.5 Health

A module loaded from a development folder (`drishti.modules.dev`) is marked *development (unverified)* in Health and in Admin → Modules.
The health states of a module are [LIFECYCLE.md](LIFECYCLE.md).

### 7.6 Doors: every way into a module opens

A **door** is a way a person reaches a module: its landing (the switcher entry and `MODULE <id>`), its Home (the page under `/home/` named by its id, and the View as
row), its layouts, its lens (the lens's Home), the top-bar menu entries and Home cards that point into it, the commands its Home's panels
run, its command words and its playgrounds (`PLAY`). Every door of every installed module, Java or Python, built-in or `.dmod`, must open
for a person it is meant for, and say in the gate's words why not for anyone else; a door that does nothing is a defect of the release.

- **One name rule.** A Home and a lens are named by `HomeIds` (letters, digits, `_` and `-`, starting with a letter): a role's name
  (`risk-manager`) or a module's own, named like the module (`market_data`, `sa_cva_py`). A module id is `ModuleIds`. No other pattern judges
  these names, in the server or the console (`core/ids.py` is the console's one mirror); the guard tests fail on any other.
- **A module's own Home comes with it; its lens follows the list.** A Home named like its one module is offered to everyone the module is
  offered to. A lens is offered as `drishti.lenses` (or the distribution's `lenses: offered`) says: with `default`, every lens of the modules
  that are on; with a list, only the lenses it names. A lens of a module that is on which the list leaves out is not offered; the check shows
  it as a warning (name it in the list to offer it).
- **Playgrounds: `PLAY <MEASURE>`.** A route of `plugin.yaml` declares `playground: <MEASURE>` (or a list, `[SACVA, CVA]`). For one
  more release, a module that declares no `playground:` at all keeps the older form (a page route whose word is `<MEASURE>PLAY` is that
  measure's playground), and the server's start log warns `<id>: declare playground:, the inference from route names ends next release`. `PLAY <MEASURE>` opens it for anyone the module is drawn for; `PLAY` with nothing
  to open lists the playgrounds (`/playgrounds`).
- **Kernel page words.** `HEALTH`, `LOADS [kind]`, `FEEDS`, `ALERTS`, `APPROVALS`, `MODULES` open the kernel's pages; a module's Home panels may
  run them, and no pack or module may take them.
- **One table, made by the server.** `GET /api/v1/modules/doors` answers, for the caller, every door of every module that is on:
  `{module, kind: landing|home|lens|menu|card|word|playground, id, title, address, state, reason, fix}`. It is read from what the package
  already declares (`DeclaredDoors`: `landing:`, `home:`, `lenses:`, `console/plugin.yaml` `menus:` and `home.cards:`, `functions`, a route's
  `playground:`), Java and Python alike, plus the Homes offered to the person (the View as row). `state` is `open`; `no-data` (none of the
  kinds the module needs has a row: the link opens, and the module's first-use panel says how to load it); `unknown` (a source asked
  whether the module has rows failed or ran out of time: the link opens, the reason says so, it is never taken as no data and is asked
  again next time); `not-for-you` (the module is not theirs, they switched it off, the Home, word or record kind is not theirs, or a gate
  closes the address); or `missing` (the door has no address: drawn disabled with `reason`, the file and key at fault, and `fix`). Whether
  a kind has rows is asked of the search, and for a kind the search does not hold (a connector outside its `SearchScope`) of its store
  (DATA: the newest day, its key column). The console draws every module menu entry and Home card from this table
  (`GET /public/modules/doors`, the same rows without a person) and makes no address for them itself; Admin, Modules, Doors lists the
  missing ones (`GET /api/v1/admin/modules/doors`). Two modules naming one playground measure are both `missing`: `PLAY` could not tell
  which (`DeclaredDoors.clashed`, the one clash rule; `PLAY <MEASURE>` and the Playgrounds page follow it). `module doors PATH...` prints
  the rows a set of module packages declares, by the same rules.
- **A record is picked when it is opened.** A menu entry or card to a record route says `open: first` or `open: latest` instead of an id; its
  address is `/doors/open?module=&kind=&id=`, which asks `GET /api/v1/modules/doors/open` as the person and goes to the kind's first or
  latest id by the kind's date (its store's oldest and newest day, then its timestamp or date column; a kind only the search holds: text
  order) that the person may see: a kind their roles do not open makes the door not-for-you, and with a
  row rule the newest records are read until one passes it (at most 100; none: the door names no record). The first-use panel opens when
  the kind has no rows. First-use facts are answered only for the person's own modules. A literal id (`params: {id: ...}`) is right only
  with `sample: true` (conformance C19 checks the module's `data/` holds it).
- **First use.** `/modules/<id>/first-use` (from `GET /api/v1/modules/<id>/first-use`) lists the kinds of `data/needs.yaml` and whether each
  has rows, and the commands that load them: `load: {commands: [...], sample: "..."}` of `needs.yaml` when given, else the module's CLI group
  (`drishti.py <id> build`, `drishti.py <id> verify`), and its data guide.
- **Search scope per kind.** A connector's detail (`GET /api/v1/admin/connectors/<name>`) carries `indexed: {kind: true|false}` from the
  same `SearchScope` its plugin applies (lake and file store; null for other plugins): whether a kind is asked by search or by DATA.
- **Admin pages, labels, external links.** `admin-pages:` of `plugin.yaml` are doors of kind `admin` (the route, a console path, else
  `/admin/<id>`), not-for-you to anyone who is not an administrator; the console's Admin tabs read their address from the table. Two menu
  entries (or two cards) with one label fail C19; a package already released keeps both opening, each a door keyed by its target
  (`<label>@<route|href|cmd|fill>`), with a start-log warning once per module version (this runtime allowance ends next release). An `href:` is a console path or an `https:` address; the
  console draws an `https:` door as external (an icon and the words "opens outside Drishti", a new tab, `rel="noopener noreferrer"`), and the
  check counts a link out of Drishti drawn any other way red. A module's words and its type-ahead lines open through
  `/go?q=<WORD> ... <GO>` while the word's door is open; a type-ahead line to a route with no word opens through that route's `hook` door
  (the route's path, its parameter filled with the typed text); the console builds no module address from a route name.
- **Closed addresses.** A part of the server that guards console pages names the addresses it closes to a person, with its words (a
  `DoorGate` bean: the BI pages under `/bi/` without the bi power, each live table `/live/<name>` the person may not read). The doors table
  gives a door under one the state not-for-you with those words, and the person's console answer carries them as `closed`, so every link
  the console draws to one (a menu entry, a Home card, a link inside a module's page) is drawn disabled with the reason, never a live link
  that answers 403. Links a script draws (role-Home cards, Elements widgets) follow the same list: the page carries it
  (`<meta name="drishti-closed">`) and `drishti_closed-links.js` disables such links as they appear. A gate that
  throws is caught on its own and logged; it closes nothing that time and never breaks the console answer. A module may still gate its own
  pages; nothing depends on it.
- **The check.** `python tools/drishti.py doors [--json FILE]` opens every door the running stack offers, as the administrator, an ordinary
  role and a person with no role (short-lived check accounts it makes and removes; needs `DRISHTI_TOKEN_SECRET`), and exits 1 on any red.
  A lens the lens list hides is a warning row (`warning: hidden by the lens list ...`), listed apart and never a red.
  It enumerates what the server answers: a module declares nothing for it. `doctor --acceptance` runs it as the kernel step "module doors".
  Red: a door that lands on a dead end, a declared door the doors table says is `missing` or `unknown`, two modules naming one playground measure, and an
  HTTP 403 on a live link the person was offered (a link drawn disabled with the server's words is green). A warning: a module's own lens that a site's or distribution's lens list leaves out (the lists
  win). Without the token secret it runs as the real administrator alone and changes nothing of theirs (no View as, layout or lens switch).

## 8. The Module SDK and the developer path

A module is **its own Maven project**, built and tested apart from the kernel, by anyone who has the SDK: a Drishti team, a
partner or a customer's own developers. This section is the path from an empty folder to a module running at a customer, with the
command at every step.

![The module developer path: new, run, test, package, sign, install, with the command at each step](kernel-and-modules/diagrams/dev-path.svg)

### 8.1 What the SDK contains

| Part | Contents |
|---|---|
| `drishti-kernel-api-<v>.jar` | the SPIs and service interfaces of section 2.3, Javadoc; Maven `com.ash.drishtiplatform.framework.sdk:drishti-kernel-api`, always scope **`provided`** (the kernel supplies it at run time; never inside a `.dmod`) |
| `drishti-testkit` | the test harness (8.5); scope `test`. The conformance checks (8.6) and the absence check (12.11) are run by `tools/drishti.py module check` and `module verify --conformance` |
| `drishti-module-parent` (pom) | the parent every module project inherits: Java 25, the versions of the kernel's libraries (section 4.4), the plugin's defaults, the licence-header check |
| `drishti-module-parent` executions | `exec-maven-plugin` runs `drishti.py module verify --manifest-only` (validate), `module pack` (package) and `module verify --conformance` (verify); signing and publishing are not built |
| `drishti-module-archetype` | the Maven archetype that creates a module project (8.3) |
| `@drishti/elements-*` `.d.ts` | the Elements core typings (from ELEMENTS.md's distribution channels), the plugin.yaml format 2 schema, the kernel templates' macro reference |
| `drishti-console-api-<v>.jar` | the Drishti Console's half: the context-builder interface (`PageContext.Builder`), the page context and the `ModuleApi` client types; scope `provided` |
| `drishti_kernel` Python | the compute SDK's types and a local sandbox runner for tests (Python runs only on the kernel's workers) |
| schemas | `module.schema.json`, `needs.schema.json`, `contract.schema.json`, `plugin.schema.json` (format 2), `distribution.schema.json` (editors validate as you type) |
| `drishti.py module …` | the command line of section 7.1 |
| a sample | the `sample` module the archetype makes, used by the SDK's own tests |

**As built: the SDK folder.** `python tools/drishti.py build sdk` writes `<home>/sdk/`: `repo/` (a Maven file repository with `drishti-kernel-api` and what it needs, the product's parent pom, `drishti-module-parent` and the archetype), `settings.xml` (that repository by absolute path, for `mvn -s`) and `drishti-module-parent/pom.xml` (for a `relativePath`). Maven runs `package`, never `install`. Nothing needs the kernel's sources: `tools/test_sdk_builds_sample.py` builds the sample module from the SDK folder alone and packs and verifies it. The SDK folder also holds `drishti-testkit` in its repository (test scope in the parent's management), `kernel-libraries.txt` (read from `META-INF/drishti/kernel-libraries.txt` of the server jar in `<home>/lib`; the parent pom manages every library of it at the kernel's version, scope `provided`, so a module compiles against the copy the kernel runs with), `typings/` (the Elements and renderer `.d.ts` files of the newest vendored release) and `schemas/` (`contract.schema.json`; the other schemas of the table above are not written yet).

### 8.2 The module as a Maven project

**The one module layout is section 8.10.** The `.dmod` content is not a Maven sub-module: it sits at the module folder's top, as inside
the package, and only the code is Maven, one project per jar under `java/<project>/` (the archetype makes one, `java/<artifactId>/`,
whose parent is `drishti-module-parent`), aggregated by the `pom.xml` beside `java/`. The parent runs `drishti.py module verify
--manifest-only` (validate), `module pack` (package) and `module verify --conformance` (verify) through `exec-maven-plugin`.

| Folder | Holds | Into the `.dmod` |
|---|---|---|
| `java/<project>/` | the `DrishtiModule` entry point, `ModuleSettings`, `@ModuleApi` controllers, engines, `KindProvider`s, the other SPIs | `java/` |
| `packs/`, `data/`, `lenses/`, `bi/`, `feeds/` | packs (kinds, contracts, Sutras, samples), `data/needs.yaml`, lenses, `functions.yaml`, BI, feeds | the same folders |
| `console/`, `elements/` | `plugin.yaml` (format 2), the module's own templates, static files, i18n, context builders, its own Elements library | the same folders |
| `docs/` | README, Help, the guide, the tutorial, glossary, the docs register rows, images | `docs/` |

The complete example: `modules/market_data/` (a module with a server part).

### 8.3 Creating a module: the archetype

```
$ mvn -s <home>/sdk/settings.xml archetype:generate -DarchetypeGroupId=com.ash.drishtiplatform.framework.sdk -DarchetypeArtifactId=drishti-module-archetype \
      -DgroupId=com.example.sample -DartifactId=sample
```

The generated project has the one layout of section 8.10 with a sample kind, Sutra, page, guide and tests, and builds with `mvn verify`.

### 8.4 The dev loop: `module run`

```
$ python3 tools/drishti.py module run dist/sample-0.1.0.dmod --port 18600 --dir target/run
```

Starts the kernel with this module only, on a free port (never 18480), with a data folder of its own (a temporary one removed on exit,
unless `--dir` names one). `--dry-run` lays out the run folder and prints the command without starting. Options it does not know go to
the kernel (for example `--drishti.ui.dev=true`). Nothing it writes leaves its data folder.

### 8.5 The test harness (kernel + one module)

The module's tests run against the real kernel through the SDK's testkit: a temporary data folder (`@TempDir`), the module packed and
loaded, a REST client as a test person, the `Kinds` API with fixture bindings, and the module-off and module-removed variants of
sections 8.6 and 12.11.

**Kernel tests and module tests are separate projects.** The kernel's projects (`kernel/*`, `lake/*`, `compute/*`, `net/*`, `plugins/*`) run on fixtures with
`drishti.modules.home=none`: no kernel test opens the repository's `modules/` folder and no pom outside the modules' own names a module's artefact (guard G2,
`KernelNamesNoModuleTest`). The tests that need the real modules are in `testing/drishti-modules-it`, which runs servers on the built `.dmod` packages (never on module sources), and
holds guard G14: golden answers asked of a server started on the exec jar and the packages. See `TEST_HARNESS.md` section 3.30.

### 8.6 The conformance suite

Every module passes it before it is delivered: `module verify --conformance` (or `module check`) runs it.

| # | Check | How |
|---|---|---|
| C1 | **No kernel internals** | ArchUnit: no class imports `com.ash.drishtiplatform.framework..` outside `api.kernel`; the jar's classes resolve against the API loader alone; the console jar's classes import only `drishti-console-api` and the module's own packages |
| C2 | **No bespoke UI** | templates use only `kernel/*` layouts and `kernel/elements.html` macros plus the module's own Elements library; no `<table>`, `<canvas>`, `<svg>` drawing or hand-made widgets outside Elements components; JS imports only `@drishti/elements-*` public entry points |
| C3 | **Theme tokens only** | CSS lint: colours, spacing, fonts and radii are `var(--…)` tokens; no hex, rgb or named colours; no `!important` over kernel classes |
| C4 | **`drishti_` asset prefix** | every file under `static/` and `elements/` is `drishti_<name>` (the static-asset rule); vendor libraries are not allowed in a module (they belong to the console's vendored set; the hash scan of section 11.5) |
| C5 | **CSP-clean** | no inline `<script>`, no `on*=` attributes, no `javascript:` URLs, no `eval`/`new Function`, no remote origins; SRI hashes for every static file written into the manifest |
| C6 | **Routes namespaced** | every route under `/m/<id>/`; aliases and words checked against the reserved names (9.9); no route registered by code (no controller or `@RequestMapping` in a console jar) |
| C7 | **Help, guide, tutorial present** | `docs/README.md` with front matter; a Help section; one guide and one tutorial per `docs.features` row; the docs gates (links, images, register) on the module's `docs/` |
| C8 | **Data contracts present** | every kind in `provides.kinds` has a contract (`contract-format: 1`) with `binding-hint:` and no `storage:`; every need names a contract range |
| C9 | **No secrets, no connectors, pure Python** | the secret patterns and connector keys of section 5.10 in every file, samples included; the connector templates (a pack's `connectors:` section, a source module's `connectors/` files, section 18.5) may name plugins and kinds, and every host, user and secret in them is a `${...}` placeholder; the module's Python (section 4.6): entry points exist, declared requirements vendored as pure-Python wheels, nothing compiled |
| C10 | **Licence headers** | the publisher's header on every source file (the parent pom's check) |
| C11 | **Functions answer** | every word of the command catalogue (`functions.yaml`, or the inline list) answers through the harness (a page, a view or an API); every `calc` and `engines` row has a `worked` line, `name(arguments) = result`, and a `calc` line is run against the module's `FunctionProvider`s and must give its result (an engine's line is checked for its form: its Python runs in the kernel's pool). The modules it requires are looked for in `--with` packages, the `--modules-path` folders (each folder's `.dmod` files, those one folder down and those in a `target/dmod` there) and the checked package's own folder; one found nowhere is a failure that names it and says what to supply, in C11, C13 and C14, never a skipped check |
| C12 | **Two people at once** | the session-isolation test: two people, different row rules, concurrent requests, no crossed data in any page, API or cache |
| C13 | **Off means gone** | the module switched off: every surface refused (the existing guarantee, ACCESS_MODEL section 6) |
| C14 | **Absent everywhere** | the absence suite of section 12.11: install, record every surface, remove, assert each one gone and nothing left in the registry |
| C15 | **No thread of its own** | no class refers to `Thread`'s constructors, `Thread.ofPlatform`, `Thread.ofVirtual`, `Executors`, `ForkJoinPool.commonPool` or `parallelStream`; a module's threads come from `ModuleExecutors` (the kernel's named, bounded, stopped executors) |
| C16 | **Leaves nothing behind** | no class parks something in a JDK-wide place that would keep its class loader after a remove: `Runtime.addShutdownHook`, `DriverManager.registerDriver`, `System.setProperty`, an MBean registration, `java.util.logging`, a `ThreadLocal` that is set and never removed |
| C17 | **Landing resolves** | `landing:` names something of the module's own package: `home:<id>` a Home it ships, `route:<id>` a route of its console plugin, `sutra:<kind>` a kind it provides; never another module or the kernel. From kernel API 1.0 a manifest with none fails |
| C18 | **Feed refresh resolves** | a `feeds.refresh` (section 3.3) names only kinds in `provides.kinds` that an engine of this package produces (`functions.yaml` `engines[].kind`, Java or Python); a module with `feeds.refresh` and no engine fails; a module with no `feeds.refresh` passes |
| C19 | **Doors open** | every door the package declares has an address: the `landing:`, the `home:` (its file shipped), each lens, each `console/plugin.yaml` menu entry and Home card (a route of the plugin, an `href` inside the console, or a `cmd`), each word and each route's `playground:` measure (one route per measure). A menu entry or card to a record route says `open: first` or `open: latest` (the server picks the record when the page is drawn); a literal id (`params: {id: ...}`) is accepted only with `sample: true`, and then the module's `data/` must hold that record. The same reader builds the server's doors table (`GET /api/v1/modules/doors`, section 9) |

### 8.7 The release path

1. **Version**: semver in the pom and `module.yaml` (validated equal).
2. **Build**: `mvn verify` (tests, harness, conformance), then `module pack` writes the `.dmod` and its `.sha256`.
3. **Deliver**: the customer receives the `.dmod` and copies it into the modules folder (section 4.1).
4. **Support**: `module inspect` and the support bundle carry the module's id, version, publisher and hash list.

Signing a package with a publisher key and a module repository are not built (section 13.1).

### 8.8 From start to delivery: the steps

| Step | Who | Command | Result |
|---|---|---|---|
| 1 Get the SDK | developer | `python tools/drishti.py build sdk`, then `mvn -s <home>/sdk/settings.xml ...` | `drishti-module-parent`, the API, the testkit, the archetype |
| 2 Create | developer | `mvn archetype:generate …` (section 8.3) | a project that builds |
| 3 Model the data | developer | edit `packs/`: contracts, `data/needs.yaml`, samples | kinds the kernel can bind (section 5) |
| 4 Show it | developer | Sutras first; composed pages in `console/` (section 9) | pages, words, menus, Home cards |
| 5 Compute | developer | Java in `java/<project>/`, Python in `python/` | engines, `KindProvider`s, APIs |
| 6 Run | developer | `drishti.py module run <file>` | the kernel + this module |
| 7 Test | developer, CI | `mvn verify` | unit, harness, conformance (C1–C18), absence |
| 8 Package | CI | `drishti.py module pack` | `sample-0.1.0.dmod` and its `.sha256` |
| 9 Install | customer administrators | copy the file into the modules folder, restart | the module boots (section 4) |
| 10 Bind data | customer data administrator | Admin → Data bindings | needs `BOUND` (section 5) |
| 11 Upgrade or remove | customer administrators | replace or take out the file, restart | section 7.4 and section 12 |

### 8.9 Worked example: the market_data module

The files, all in `modules/market_data/` (laid out as inside the `.dmod`):

| File | Shows |
|---|---|
| `module.yaml` | the manifest of a module with a server part, a pack, functions, menus and a lens |
| `console/plugin.yaml` | format 2: routes, API proxy, words, menus, Home cards, slots, settings, search |
| `data/needs.yaml` | the data it needs, by kind (section 5) |
| `java/market-data-service/` | the server part's Maven project |

### 8.10 The one module layout

Every module in this repository, and every module the archetype makes, has **one folder layout**. Its `.dmod` content sits at the
top of its folder, exactly as inside the package; its code, only when it has any, is one or more Maven projects under `java/`, with the
`pom.xml` beside `java/` aggregating them. There is no `dmod/` or `src/dmod/` folder anywhere.

```
modules/<module>/
├── module.yaml                     the manifest (section 3.3): always, at the top
├── content.yaml                    what the packer brings in from elsewhere in the repository (never packed itself), if any
├── dataload.yaml                   its inbox rules, if any
├── packs/ console/ data/ docs/     the .dmod content, as in the package (section 3.2) ...
├── connectors/ mappings/ blotters/ elements/
├── cli/                            its command-line files, if any (packed): module.yaml `cli: [cli/xcli.py]` lists them; each defines
│                                   register(groups, srv, ctx) and the CLI loads it from the installed module (never from a source path)
├── tools/                          its own generators and the tests of its cli/ files (never packed), if any
├── java/<project>/                 ONLY when it has Java: each a Maven project (pom.xml, src/main/java, src/test/java)
└── pom.xml                         ONLY when it has Java: aggregates java/* (built by the root pom)
```

| Module | Its code |
|---|---|
| `market_data` | `java/market-data-service` (the landings' figures, read as the person: Spring wiring, Home tables, API) |
| `sample` (what the archetype makes) | `java/sample`, the SDK's sample project (its parent is `drishti-module-parent`; its parent's `module pack` execution packs the module folder, two up) |
| the content modules | none: no `java/`, no `pom.xml` |

The names a module's top may hold are ONE list, `module-layout.yaml` (`ModuleLayout` in the kernel's API; `tools/module_layout.py` reads
the same file): `content`, the `.dmod` content of section 3.2, and `build`, what only builds the module (`content.yaml`, `pom.xml`,
`target/`, `tools/`). The packer (`ModulePack`, `module pack` of the server jar: one for Maven, the command line and `packaging/dist`) stages only the
content names (in `java/`, only jars already there are kept) and names anything else at the top in words, left out (an old build folder
an older checkout keeps); a `content.yaml` `trim` or `copy` may leave out only what a module does not carry (a pack's `tests/`, `tools/`),
never what a pack serves (`samples/`, the records a read falls back to when no lake is built, `sutras/`, `config/`, `contracts/`,
`pack.yaml`): the packer refuses it, so an installed server answers what the source tree answers. The one exception is explicit: a `restricted:` list in `content.yaml` names single files the package may never carry, each with its `reason` (a licence; the external_data module lists the four IMF-derived samples of world-economy, internal demos only; the packer ships the samples' catalogue without those kinds' entries); the packer refuses an entry with no reason or naming no file, and a test asserts the package holds exactly the other files; the module's own jar goes into the package's `java/` by the name its manifest gives. The overrides view
(section 18.10) copies the same content names. A folder under `modules/` without a `module.yaml` is not a module: the resolvers skip it
with a one-line note, and `drishti.py setup` lists such leftovers (it never deletes them). The resolver and every reader (the kernel's
`PackResolver` and `ModuleManifests`, the tools through `resolve --json` and `tools/resolved.py`) find a module by
`<modules>/<dir>/module.yaml` and nothing else. `tools/test_module_layout.py` keeps every `modules/<module>` to this layout, on what git tracks: only the
names of the list at the top, `java/` and `pom.xml` together or neither, the `pom.xml` listing exactly `java/*`, no `dmod/` folder.

### 8.11 The developer guide

The how-to is DEVELOPER_GUIDE section 12.1 and 12.7 ([DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md)).

## 9. Module UI and the developer's own pages

![A module page from request to data: browser, console dispatcher, live route table, module template with Elements, API proxy, the server module](kernel-and-modules/diagrams/page-flow.svg)

### 9.1 Three tiers, preferred first

| Tier | What the developer writes | Code | When |
|---|---|---|---|
| **1 Sutras** | YAML pages in Rachana (`packs/<pack>/sutras/*.sutra.yaml`): strips, tables, charts, linked entities, Explain, keys | none | **first choice**: an entity's page, a list, a dashboard of a kind; the kernel draws them, search and Help find them, the designer edits them |
| **2 Composed pages** | the module's **own templates** (Jinja syntax, rendered by Jinjava in the console), built only from Drishti Elements macros and components, rendered inside the console's shell; optional Java context builder | a template (+ a small handler) | a screen Sutras cannot express: a workflow, an explorer with linked filters, a playground |
| **3 A module's own Elements library** | `elements/<lib>/`: ES modules and custom elements (`<drishti-sample-track>`) on the Elements core API, CSS on tokens, `.d.ts`, a manifest | JavaScript | a visual the general library lacks (a timeline track, a bullet bar); used by tiers 1 and 2, never alone |

A tier-3 component is offered to Sutras as a panel type and to composed pages as a tag; the no-bespoke-UI rule holds at every tier
(conformance C2). Most modules need tier 1 only.

### 9.2 Serving a module's own templates: the namespace and the loader

- **One namespace per module**: a module's templates are addressed `<id>:<path>` (`sample:explorer.html`). The console builds
  **one Jinjava instance per module** (autoescape forced on, Jinjava's restricted methods and properties, the console's filters and
  functions only) whose resource locator has exactly two prefixes: `kernel` → the console's **public** platform templates
  (`kernel/page.html`, `kernel/elements.html`, `kernel/partials/*`; the prefix keeps its name because it is the platform's published
  layout API), and `<id>` → the module's `console/pages/`. Nothing else is reachable: not the console's private templates
  (`terminal/*`, `admin/*`), not another module's namespace.
- The console's own pages keep their instance; it has **no** module locator at all, so a platform template cannot include a module's
  (principle 1, structurally rather than by review).
- Parsed-template cache per module instance (in memory, keyed by `<id>/<version>`); dropping the instance drops its cache.
- Today's `templates:` list (format 1) and the shared loader chain (`Jinja2Templates(directory=[web, plugin dirs…])`, where a module's
  file could shadow a kernel file of the same name) are **removed** with format 2.

### 9.3 Layouts, Elements macros and extension slots

- A composed page **extends `kernel/page.html`** (the shell: top bar, menus, command line, notices, the live channel, the theme) and fills
  its blocks: `title`, `assets`, `page`, optional `aside` and `keys`. `kernel/page.html` is part of the kernel API (`plugin-api`
  version; its blocks change only with a MAJOR).
- It uses only the macros of `kernel/elements.html` (page header, KPI strip, filter bar, grid, chart, map, tabs, panel, form fields,
  notices, Explain button, export) and tags of Elements libraries (kernel or its own). Each macro emits the markup of an Elements
  component with its data source; the JavaScript is the kernel's.
- **No override of kernel templates.** A module that ships `terminal/_base.html` or any `kernel/…` path is refused at V6 (*claims a
  kernel template*). The only ways into a kernel page are **declared extension slots**:

| Slot | Kernel page | Today's equivalent |
|---|---|---|
| `home.cards` | Home, per lens | lens cards |
| `pivot.top`, `pivot.below` | Pivot, by lens or kind | `screens.pivot` (the MR lens panes) |
| `entity.panels` | an entity's view, by kind | view augmenters' panels |
| `admin.tabs` | Admin, a tab | `/admin/scopes` |
| `help.section` | Help centre | `help.yaml` heads |
| `explain.drawer` | the Explain drawer, by measure | `Explainer` SPI's text |

  A slot template is in the module's namespace, gets the slot's context only, and is drawn in an isolated container
  (`<section data-module="sample">`) so its removal leaves the page whole.

### 9.4 The template context the console provides

| Name | What | Not included |
|---|---|---|
| `user` | id, display name, roles, locale | tokens, cookies, the session id, other people |
| `lens` | the person's current lens id and title | — |
| `theme` | mode (dark/light), density, token set name | raw colours (CSS uses tokens) |
| `t(key, **args)` | i18n: the module's bundle, then the kernel's | — |
| `csrf_token` | for forms posting through the proxy | — |
| `module` | `id`, `version`, `title`, `settings` (only keys listed in `settings.expose-to-pages`) | secrets (there are none), other settings |
| `route` | the route's id, typed params, title | the raw request |
| `params`, `query` | the route's path variables (`{name}` one segment, `{name...}` the rest of the path), and the query parameters its route declares (`query: [lang, {tone: formal}]`: the first value of each, at most 2048 characters, else its default) | every other query parameter |
| `url_for(route_id, **params)` | a link to the module's own route (canonical address) or `kernel:<page>` | another module's routes (use command words or `link()` to entities) |
| `api(path, **query)` | the proxied URL of one of its declared API endpoints (9.5) | the server's address |
| `asset(path)`, `elements(lib)` | versioned `<link>`/`<script type=module>` tags with SRI (9.7) | other modules' assets |
| `product`, `business_date`, `now` | the brand (distribution), the business date | — |
| the builder's map | whatever the module's optional context builder returns (plain values: strings, numbers, lists, maps, records) | objects with behaviour, callables |

A **context builder** (`handler: ExplorerContext` → `com.example.sample.console.ExplorerContext`, a class in the module's
`console/java/` jar implementing `PageContext.Builder` from `drishti-console-api`) is given a read-only page context (the person, the typed
params, a `ModuleApi` client bound to the module's declared endpoints as that person) and returns a map of plain values. It cannot register
routes, read the raw request, set cookies or keep state (no mutable fields: an architecture test): per-person data lives only in the call
(session isolation). A module declares no `handler:` at all
(section 4.7).

### 9.5 How a page calls its module's API: the console's API proxy

- The browser calls **`/m/<id>/api/<path>`** on the console's own origin; the console's proxy forwards to the server's
  **`/api/v1/<prefix>/<path>`** on **the kernel that owns the module** **as the person** (the console's `KernelClient` for that kernel, with
  that kernel's token only), adds the request id and
  `Drishti-Module: <id>`, and streams the answer back (JSON, JSON Lines, Arrow, xlsx keep their media types).
- **Only declared endpoints** pass: `api.proxy` in `plugin.yaml` lists `METHOD /path` lines (`{name}` is one path segment; a line may be a map with
  `timeout`, `max-body` and `where`, a regular expression a named variable must match whole); anything else is 404 at the console, before the server
  is asked. `api.prefix` names the server's `/api/v1/<prefix>/` (default: the module id), `api.limits` the read timeout and the body size. GET, POST,
  PUT and DELETE; a write passes the console's same-origin check (every non-GET request) and its body is JSON (415 otherwise). The query and the body
  go on as they came: a page sends the server's own parameter names, and the server checks every value. Streaming is by media type, never by module
  code: JSON, JSON Lines, CSV, Arrow and xlsx keep their media types, `Content-Disposition` and status; a busy refusal keeps its `Retry-After`. A bad
  `api:` block refuses the module's console part with the reason. One example (sample): `GET /scope` is called as `/m/sample/api/scope`
  and forwarded to `/api/v1/sample/scope`.
- The server applies its gates in order (module → function → permission → audit, section 4.5); the proxy adds nothing it could bypass.
- The proxy keeps **no per-person state**: no cache unless keyed by person and module; it is the same code for every module
  (session-isolation rule).
- Elements data sources (`source=api("/variants")`) and the module's own JS (`fetch(api.url("/variants"))` from the Elements data
  library) both use it; the JS never builds URLs to other paths (lint C5, CSP `connect-src 'self'`).

### 9.6 Template sandboxing: what is forbidden

| Forbidden | Enforced by |
|---|---|
| Inline `<script>`, `on*=` attributes, `javascript:` URLs, `eval` | CSP `script-src 'self'` (nonce only for the console's shell), conformance C5 |
| Raw HTML from data (the `safe` filter, `Markup`) | the module's Jinjava instance has no `safe` filter; autoescape forced; only Elements macros emit markup |
| Styles other than tokens; `style=` with colours | conformance C3; CSP `style-src 'self'` |
| Network calls to other origins; `<iframe>`, remote images, fonts or scripts | CSP `connect-src 'self'`, `frame-src 'none'`, `img-src 'self' data:`; lint C5 |
| `fetch` to anything but `/m/<id>/api/…` | lint C5 (CSP cannot restrict paths), proxy 404 for undeclared endpoints |
| Other modules' templates, assets, JS modules or globals | the per-module loader (9.2); the Elements loader refuses another module's library; lint C1 |
| Console internals: private templates, the request, the session, the `KernelClient`, Java methods on context values | the Jinjava sandbox (restricted methods and properties; the context holds plain maps and records only); the context of 9.4 is all there is |
| Forms posting outside the proxy | lint; the console's CSRF check (Spring Security) on every non-GET |

### 9.7 Static assets

- Served at **`/m/<id>/static/<version>/<path>`** from the module's `console/static/` (and `elements/<lib>/` at
  `/m/<id>/elements/<lib>/<version>/`), read-only, `Cache-Control: public, max-age=31536000, immutable`: the version in the path **busts the
  cache** on upgrade; rollback serves the older version's path again.
  The `<version>` of the path is the module's **tag**: its version, plus `-<hash16>` of its package when the server gave a content hash.
  A page that names a library file by hand writes `{{ module.tag }}` (`module.version` is the plain version and names nothing served).
- **SRI**: the packer writes the SHA-384 of every static file into `console/assets.lock`; `asset()` emits `integrity=` from it; the
  console refuses to serve a file whose hash differs (tamper check at run time, besides V2 at load).
- **CSP**: `script-src 'self'` and `style-src 'self'`; no inline, no remote origins; the module cannot change the policy.
- **`drishti_` prefix** on every file (C4); vendor libraries are the kernel's only.
- Served only to people for whom the module is on and whose lens uses it (today's `_module_asset_refused`, unchanged); a removed module's
  paths answer 404 (section 12.10).

### 9.8 Routes: declared, namespaced, live

- **Declared, never registered by code.** Every page and every API pass-through is an entry of `plugin.yaml` (`routes:`, `api.proxy:`).
  No module code runs at import to add a route (format 1's `routers:` and FastAPI `include_router` are removed). A route names what draws
  it: `sutra:` (tier 1), `page:` (tier 2, with an optional `handler:`), or `moved:` (a 308 to another route for one release).
- **The namespace**: every route lives under **`/m/<id>/…`**; ids are unique in the module and are what links, menus, cards and words
  use (`route: variant-explorer`), never raw paths.
- **The live route table.** The console registers its own pages at start as today plus **one dispatcher** for `/m/{id}/{path}` and one
  fall-through for declared aliases (consulted only after the kernel's routes miss). The dispatcher looks the path up **per request** in an
  immutable **route table snapshot**; a new snapshot is built from the loaded modules' `plugin.yaml` files and swapped atomically when a
  `module.*` event or a cluster config version arrives (copy-on-write; no lock on the request path; nothing per person in it). Each entry
  carries the module, function, permission and state, so the dispatcher answers: render, *not available* (404 for an off module, as today),
  (404, section 12.10).
- **What needs no console restart**: switching a module off or on; **removing** a module (every page, word, menu, asset gone at
  once); installing, upgrading or rolling back a module whose console part is **declarative** (Sutras, templates, static, menus, words,
  Help: no `handlers:`), once the server reports it loaded.
- **What still needs a restart**: a module's **console context builders** (Java) newly installed or changed (the console loads a
  module's console jar only at start so no two versions of it ever share a console process; a rolling restart of the consoles
  applies it), and the server's Java and Python code
  (section 4.10). Until then the new routes are listed to administrators as *installed, restart pending* and absent for everyone else.
- **Deep links and bookmarks.** The canonical address is `/m/<id>/<path>`; an alias answers the same page (200) with
  `<link rel="canonical">`; page state lives in the query string (Elements' URL state), so a link reproduces the view. A path that changes
  between versions is declared `moved:` (308 for one release). Upgrades keep route ids and paths unless a `moved:` says otherwise.
  After removal, a bookmark lands on the removed-module page (12.10), and Drishti's own bookmark list marks it *needs module X*.

### 9.9 Aliases, short words and reserved names

- A module may declare **short path aliases** (`alias: /variants`) and **command words**. Both are checked at V6 against
  the **reserved names**: the kernel's paths (`/t`, `/pivot`, `/bi`, `/build`, `/admin`, `/help`, `/data`, `/static`, `/m`, `/api`,
  `/embed`, `/public`, `/healthz`, `/readyz`, …), the kernel's words (`PIVOT`, `BI`, `FUNC`, `FORM`, `HELP`, `WHAT`, `DATAMAP`, `EXPORT`,
  …), the site's own list (`config/reserved-names.yaml`), and every name already claimed by an installed module.
- `alias:` on a route is a path or a list of paths (the same `{name}` and `{name...}` variables as `path:`). The console answers an alias only
  after its own routes missed (its 404 handler), with the page of the route, status 200 and `Link: </m/<id>/…>; rel="canonical"`; a module
  that is off answers 404 there as at its canonical address. An alias on a kernel first segment (`/admin`, `/pivot`, every first segment
  of the console's own routes) is refused.
- **Conflicts are refused at load with the reason**, never resolved by order: *sample 0.1.0 refused: alias /explore is claimed by
  other 2.1.0 (route other:explore)*. The first-installed keeps it; the newcomer is refused whole (refused means absent).
- Path aliases outside `/m/` are allowed for **Drishti-signed modules**; partner modules get them only when the site grants
  `drishti.modules.<id>.allow-aliases: true` (four eyes) (question Q15). Command words are allowed for all, checked the same way.

### 9.10 Menus, functions, Home cards and search, declared

`plugin.yaml` declares the module's **menu entries** (merged into the sitemap's menus, tagged `domain: <id>`), its **words** (each to a
route, with its grammar), **Home cards and chips** per lens, **slots**, the **settings page** (generated from the settings schema), and extra
**search** entries. The kernel builds every door from these declarations plus the module's Sutras, functions and Help; nothing is drawn
from module code. That is what makes removal complete: withdrawing the declarations withdraws the doors (section 12.3).

**Declared hooks.** What format 1 registered in code (`core/plugins.py`) are keys of the module's `plugin.yaml`, read by one reader
(`core/module_hooks.py`) and withdrawn with the module: `words:` (reserved words and the paths they open), `console-commands:` (FUNC's lines),
`figure-explainers:`, `phone-pages:`, `connector-actions:` (the url is under `/m/<id>/`), `type-ahead:` (a pattern, a title with `{text}`,
a route), `retired:` (a kind and where `/v/<kind>/<id>` lives now) and `build-types:` (an object type of the Build home, its rows listed
from one of the module's own declared `GET` endpoints). A typed word's grammar (command words, hints, Pivot presets) is not a declared key:
the server's word resolver answers it (Java, in the module).

## 10. The Drishti Console

The console is a Python (FastAPI) tier in front of one or many kernels; see ARCHITECTURE section 17. A later move of the console to a Spring Boot application is planned.

## 11. Drishti Elements: the controlled UI statics

Drishti Elements is **the one set of UI statics**, and it is tightly controlled. The libraries
themselves, their APIs and their packaging are [ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.1.0/docs/DESIGN.md). This section says only who serves Elements, what a module may
and may not ship, and how that is enforced.

### 11.1 Who owns and serves Elements

- **The platform owns Elements**: the libraries (drishti-core, -inputs, -grid, -chart with maps, -data, -insight, -renderer and the
  generic additions) and **every vendored third-party library** (`static/vendor` with `VENDOR.md`).
- **Only the Drishti Console serves them** (the Python console), from its own **signed, versioned bundle**: one Elements release train per console
  (`elements.json`, [ELEMENTS.md section 8](https://github.com/drishti-platform/drishti-elements/blob/v5.1.0/docs/DESIGN.md)), served under
  `/static/elements/<library>/<version>/` with immutable caching, **SRI** on every tag and the console's **CSP** (`script-src 'self'`, no
  inline script, no remote origin). A console's About and Health show its Elements train version.
- The kernel serves no UI statics. A module's own statics (its pages' scripts, its own library) are served by the console under
  `/m/<id>/…` (section 9.7), separate from Elements.

### 11.2 What a module may not ship

- **No copy of Elements**, in whole or in part, under any name.
- **No vendored library**: no second chart, grid, date picker, map or icon library, no framework (React, Vue, jQuery), and no copy of a
  library the platform already vendors.
- **Nothing from a CDN** or any other origin: no remote script, style, font or image.
- **No bespoke UI**: no hand-drawn tables, canvases or widgets outside Elements components (the no-bespoke-UI rule, conformance C2), no
  inline styles or colours (C3), no `eval` or inline scripts (C5).

### 11.3 Version ranges

- A module declares the **Elements API range** it was built for in its manifest: `elements: ">=2.4 <3"` (section 3.3). The range is checked
  against the console's Elements train version.
- **The console refuses a mismatch with a reason**, like the kernel's `vermagic` check: *sample 0.1.0 refused on console-research: needs
  Elements >=1.4 <2, this console serves 2.0.0*. A refused console part means the module's pages are absent on that console (section 4.9),
  while its server parts are unaffected.
- Elements follows **semver** and the **deprecation over one release** rule. A deprecated component keeps working for one release and is
  listed in Admin → Modules against each module that still uses it.

### 11.4 Module libraries

- A module's own library is **built on Elements core through the SDK**. It
  imports only the **published Elements API** (`@drishti/elements-*` entry points and their `.d.ts`), never a file path inside a library.
- It uses **theme tokens only** (no colours, fonts or spacing of its own), the **`drishti_` asset prefix** on every file (C4), and it is
  **versioned with its module**: it ships inside the `.dmod` (`elements/<lib>/`), is served by the console at
  `/m/<id>/elements/<lib>/<version>/`, and goes away with its module (section 12).
- It is licensed with its module (ELEMENTS.md section 8). An unlicensed or removed module's library is not served.

### 11.5 Enforcement

| Where | Check |
|---|---|
| **SDK conformance** (`drishti:conformance`, section 8.6) | a **hash scan** refuses known library files inside a `.dmod` (the SHA-256 of every vendored file of every supported Elements train, and of the popular libraries' published builds, in a list shipped with the SDK), plus a name-and-signature scan for minified bundles; no bespoke UI (C2); tokens only, no inline styles or colours (C3); `drishti_` prefix (C4); no CDN or remote origin, no `eval`, no inline scripts (C5); imports only of published Elements entry points |
| **Console load-time verification** (V6 for the console part, section 4.3) | the same scans run again on the bundle the console receives, before anything is served. A failure refuses the console part with the reason (*elements/drishti-sample/vendor/chart.min.js matches chart.js 4.4.1: modules may not ship libraries*). |
| **Guard tests** | the existing guards (no-bespoke-UI, the static-asset prefix, vendor without CDN, the Elements loader's refusal of another module's library) **become part of the conformance suite**, so partners run the same tests as the kernel's own code |

### 11.6 Governance

- Changes to Elements go through **the platform team**: semver, deprecation over one release, and an **API diff gate** (the `.d.ts` diff
  generated each release, like the kernel API's `japicmp` gate in section 2.2). A breaking change without a major version fails the build.
- **A module that needs a new widget extends Elements**: it files a request to the platform, and the widget is added to the right library
  (or to the module's own library on Elements core when it is truly domain-specific). It never draws its own. This is the
  no-bespoke-UI rule, **now enforced on partners too**.
- **White labelling** follows: brand and theme are **tokens** chosen by the distribution file (section 6), never module CSS. A module looks
  right under every brand because it has no colours of its own.

## 12. Taking a module away: everything disappears

**When a module is switched off or taken out, all its pages, and everything else it brought, are gone** (a switch-off takes its
lenses, functions and packs at once and its code at the next start; `module remove` on a running single server takes all of it at once, section 4.10; a file taken out of the
folder goes at the next start), and nothing a person saved and no data the site holds is lost.

![Offloading a module: gate closes, tell, withdraw contributions, content, console, server, record; what stays and what goes](kernel-and-modules/diagrams/unload-sequence.svg)

### 12.1 Two ways a module is not there

| | Switched off | File taken out |
|---|---|---|
| Trigger | the switch in Admin → Modules (a ledger entry) or `drishti.modules.<id>.enabled: false`; code at the next start | the `.dmod` removed from the modules folder, then a restart |
| Files | kept | the package is gone (a copy may be kept as the previous one by `module remove`); its cache folder is swept |
| Pages | **404** + notice *not available* | **404**: the module is unknown (nothing reveals what a site installed) |
| Every other surface | never registered (12.3) | never registered (12.3) |
| Open tabs | notice *switched off* once the console sees the module gone | the same |
| Saved work | marked *needs module X (off)* | kept as saved; marked *needs module X* where the server still knows the names |
| Schedules, alerts | paused | paused |
| Data, bindings | stay | stay (bindings orphaned) |
| Reverse | switch on, restart | put the file back, restart: everything marked works again |

A switched-off or missing module is simply never started. `module remove` on a running single server is a third way: the module is unloaded hot, in the order of section 4.10, and
what it brought goes through the sequence below; the same sequence runs when a server **stops** and in the conformance check C14, which unloads a module and looks for leaks.
On a cluster nothing unloads a module while the servers run (section 4.11).

### 12.2 The unload sequence

Ordered. Each step is idempotent and logged; a failing step does not stop later steps (it is shown in Health).

| # | Step | Server |
|---|---|---|
| 1 | **Gate closes** | the module's routes answer *not available*; the scheduler starts nothing of it |
| 2 | **Tell** | `module.leaving` on the bus |
| 4 | **Withdraw contributions** | every SPI registration in `Contributions` (engines, `PivotProvider`s, `FunctionProvider`s, explainers, approval sources, Flight forms, health figures, AI tools, exports, playground templates); its `KindProvider`s; its `CacheGroup`s cleared |
| 5 | **Withdraw content** | packs, kinds, contracts, Sutras, lenses, functions, Home cards, BI content, report definitions, feeds; the search index's entries tagged `module:<id>`; Help pages, glossary terms; designer palette entries |
| 6 | **Console** | static and Elements mounts withdrawn; its settings page removed |
| 7 | **Server** | `DrishtiModule.stop()`; the child Spring context closed (its `@ModuleApi` mappings gone); the Python pool's import-path entry removed; the class loader dropped, with the leak check |
| 8 | **Record** | the module's metrics series ended; Health row `OFF`; `module.stopped` |

(The steps keep the numbers of the design's earlier sequence; there is no step 3 and no step 9: nothing is written for saved work. On a hot remove the gate closes first and the work already
inside the module drains before the sequence runs: section 4.10, *In-flight work*.)

### 12.3 The inventory: every surface and how it goes

| Surface | Contributed by | Removed by (step) | The absence test asserts |
|---|---|---|---|
| Routes and pages | `plugin.yaml` `routes:` | route table → off (1, 6) | every recorded URL answers 404 with the notice page |
| Menus | `plugin.yaml` `menus:` | sitemap entries tagged `domain:<id>` (5) | no menu, Admin tab or BI rail item links into the module, in every lens |
| Lens entries | `lenses/lenses.yaml` | registry lenses withdrawn (5); a person on that lens falls back to the default lens with a notice | the lens list has none of its lenses |
| Function / command words | `functions.yaml`, `plugin.yaml` `words:` | registry functions (5); console hooks (5) | each word answers *not available*; `FUNC` lists none |
| Home cards and chips | `plugin.yaml` `home:`, `module.yaml` `home:` | lens cards (5) | Home in every lens has none |
| Search index entries | Sutras, functions, Help, `search:` | entries tagged `module:<id>` (5) | a search for each of its words, titles and terms finds nothing |
| Help pages, guides, tutorials | `docs/`, `help.yaml` | Help centre sections, the docs register rows (5) | Help index, Help search, guides list and tutorials list have none; their URLs 404 |
| Glossary | `docs/glossary.yaml` | glossary terms (5) | none of its terms |
| Static assets | `console/static`, `elements/` | mounts withdrawn (6) | every recorded asset URL answers 404 |
| REST endpoints | `@ModuleApi` | child context closed (7); gate first (1) | every recorded endpoint answers 404 `DRS-1025` |
| SPI registrations | `ServiceLoader`, beans | `Contributions` withdrawn (4) | the registry of contributions has no entry whose class loader is the module's |
| Scheduled jobs and feeds | `feeds/`, scheduler registrations | suspended, then removed (3, 5) | the scheduler lists none; no run starts after step 1 |
| Python compute | `python.items`, packages | items unregistered (4), import path removed (7) | Build lists none; a run naming one is refused |
| Caches (pivot, BI, Explain, its own) | `CacheGroup`, tagged entries | cleared (4) | cache reports have no group or entry tagged with it |
| AI tools | `AiToolProvider` | withdrawn (4) | the assistant's tool list has none |
| Settings pages | `settings/`, `plugin.yaml` `settings:` | page removed (6); stored values kept for reinstall | Admin → Modules has no settings tab for it |
| Sutras | `packs/*/sutras/` | pack withdrawn (5) | no kind matches one of its Sutras; its Sutra URLs 404 |
| Designer palettes | tier-3 panel types | palette entries (5) | the designer offers none |
| Exports | the module's export buttons and routes | withdrawn (4) | the export list has none; scheduled exports paused |
| Audit | audit lines carry `module` | **kept** (audit is never removed) | the module's audit lines are still there |
| Metrics | meters named `<id>.*` | meters removed, series ended (9) | the metrics endpoint exposes none |
| Event subscriptions | `events.subscribes` | removed (4) | publishing `data.loaded` reaches no handler of it |
| Embeds and tokens | embed pages, `tokens/token-scopes.yaml` | scopes withdrawn (5); embed URLs 404 | its scopes are not grantable; embeds 404 |

### 12.4 Open browser tabs

- The console's shell asks every 15 seconds whether the page's module is still hosted (`GET /api/modules/hosted`); the shell (the console's
  JavaScript, not the module's) handles the answer.
- On a page **of** a module that is now off: the shell freezes the page's Elements (they stop polling and refuse input) and shows the
  kernel's notice *Market data is switched off* with *Go to Home*. The page's own JS is not called again.
- On a kernel page **with** module parts (a slot, a menu entry, a card, a palette): the shell removes the slot containers
  (`[data-module=sample]`), refreshes menus and cards from the next answer, and shows a quiet notice.
- A navigation to a page of a module that is off or unknown lands on the 404 notice page.

### 12.5 In-flight requests and running jobs

A server that stops finishes the requests already inside within its shutdown grace period; jobs, feeds and Python runs get a cooperative
cancel at once and a hard cancel after `cancel-seconds` (60); partial results are discarded, never published (a produced kind is written
only on success). A hot `module remove` drains the module first: its gate closes, requests and calls already inside finish within `drishti.modules.unload.grace-seconds` (30), and
a change that cannot drain is refused with the module still serving (section 4.10).

### 12.6 Users' saved artefacts

Saved views, workspaces, dashboards, bookmarks, BI reports, notebooks, scheduled exports, alerts and subscriptions that reference a
module's pages, words, kinds, Sutras or functions are **kept, marked and restored, never silently deleted**:

- **How the kernel knows**: the modules of this boot (their API prefix, console paths, words and kinds: `ModuleNode.needs`) are looked up
  in the artefact's stored text when it is listed or opened; a reference to a module that is off is reported as *needs module market_data*.
  No artefact is rewritten and **no database change is needed** (no migration; artefacts keep their stored form).
- **Shown**: in lists, the artefact keeps its place with a *needs market_data* chip and is not openable; a workspace or dashboard opens with
  the missing tiles replaced by a notice tile and everything else working; a BI report shows the visuals that depend on it as notices.
- **Schedules and alerts** pause with status *paused: needs module market_data*; the owner is notified once.
- **The module back**: references resolve again, chips disappear, paused items resume (same major version), or stay paused with the list of
  what is still missing (a new major that dropped something).
- **Deletion** only by the owner (or an administrator acting for them), with the usual confirmation.

### 12.7 The data in lakes

Data belongs to the site, bindings to the kernel (section 5): **nothing in a lake is touched**. The module's produced kinds
(`official-results`) stay where the site bound them; its kinds' bindings stay in `config/bindings.yaml` and show as *orphaned: no installed
module needs this kind* in Admin → Data bindings (never removed automatically); the data stays readable by Pivot, BI and `DATA` through the
kernel's connectors only if another module or the kernel defines the kind (otherwise the lake tables are still there for a reinstall).
The module's own state folder (`${drishti.data.dir}/module-state/<id>/`) is kept; `module purge-state <id>` (four eyes) deletes it.

### 12.8 Sessions

Session isolation makes removal clean: nothing module-scoped lives in shared state. Per-person caches keyed by person **and module**
are dropped on `module.leaving`; the person's session and cookie are untouched; a person whose current lens was the module's falls back
to the distribution's default lens at the next request, with a notice. The absence test (12.11) runs with two people signed in during the
removal and asserts neither sees the other's data or a broken page.

### 12.9 The cluster

- A module is off or absent **per node**: each node boots the packages of its own modules folder (section 4.11.4). A module taken out of
  one node's folder is absent there at that node's restart and its parts, if placed there, are unavailable on it (`503 DRS-1032`) while
  the placement still names it; change the placement to move the work.
- Every node's **module fingerprint** (section 4.11.6) changes with its modules; a node that starts with a `.dmod` the placement does not
  name shows **amber** (*present but not placed*) in the node × module matrix and serves nothing of it.
- Consoles are placement nodes: each console holding the console part follows the server's module list
  (`GET /public/modules/console`) and drops a module's cached console bundle when the server no longer lists it; a console in front of
  several kernels drops only that kernel's entries from its route table.

### 12.10 What people see: the not-available page, 404

- A module that is **switched off, refused or not installed**: **404**, with `Cache-Control: no-store`. Pages render the kernel's notice
  page (in the kernel shell, so menus and the command line still work): *Not available: the market_data module is switched off; ask your
  administrator* (off), or *There is no page at …* (unknown, so nothing reveals what other sites install), with *Go to Home* and *Search*.
  APIs answer an RFC 7807 problem: `DRS-1025`, *module off*, `module: market_data`.
- There is no 410: a module that was removed is unknown, and one that is off answers as off, so nothing tells a visitor what a site installed. While a hot remove drains, a new request to
  the module answers `404 DRS-1025` (*being removed*).

### 12.11 The "absent everywhere" guarantee, and how it is tested

**Guarantee**: after a module is removed (or switched off), no person, page, API, search, Help, job, cache, AI tool or registry anywhere
on any node can reach anything of it; what stays is the site's data, people's saved work (marked) and the audit.

**The absence check** (conformance C13 and C14, `tools/drishti.py module check`; every module passes it):

1. **Install** the module in the harness (kernel + module, demo lake, two people signed in, one composed page open in a headless
   browser, one saved view, one workspace tile, one scheduled export).
2. **Record every surface** into an inventory: the console route table and every URL it can produce; the sitemap per lens; the function
   list and type-ahead for each word; a search for each title, word and glossary term; the Help index; the asset list; the server's mapped
   endpoints (OpenAPI); the scheduler; the Python items; `Contributions` entries; AI tools; cache reports; metrics names; the
   designer palette; settings pages; exports; event subscribers.
3. **Switch it off** (the module switch with a test approver, and a restart of the harness's context).
4. **Assert each surface is gone**: every recorded URL 404 with the right page or problem; every list,
   index and registry without the module's entries; the kernel's own entries unchanged (the inventory diff is exactly the module's).
5. **Assert the open tab** shows the notice, logged **no JavaScript error**, and made no further request to the module's paths.
6. **Assert saved work** is marked, not changed or deleted; the export paused; the two people still isolated.
7. **No references left**: a reachability scan from every kernel registry (contributions, caches, scheduler, event bus, AI tools,
   route table, Jinjava instances) finds **no object whose class loader is the module's**, in the kernel **and in the console** (the
   console's context-builder loader included; the loader itself is collected there too).
8. **Class loader released** (in the harness): a `WeakReference` to the module's class loader is cleared
   after GC within a bounded number of cycles; repeated 50 times (install/remove) without growth in metaspace or threads named
   `mod-<id>-…`.
9. **Switch it on again** and assert everything recorded is back and saved work resolves again.

A failure names the surface and the leftover (*search still finds "curves" (index entry 41922, tag module:market_data)*).

## 13. Security

### 13.1 Signing

- Every `.dmod` carries a SHA-256 hash list (`META-INF/DMOD.MF`) that the boot verifies before it unpacks anything (V2). A publisher
  signature (`DMOD.SIG`, `publisher.pem`), a publisher trust folder, a revocation list and signing of the kernel jar and the connector
  plugins are decided and not built; until they are, the site's operating-system permissions on the modules folder decide who may add a
  module.

### 13.2 The licence

The licence of [section 19.8](#198-the-backend)
names **features**; each module's `licence.feature` must be in it (V5). Limits (`positions`, `nodes`, `users`) are read by the registry and
offered to the module through `ModuleContext.licence()` (read-only, the module cannot change them). The licence check is the kernel's;
modules know nothing of it beyond the limits.

### 13.3 Sandboxing

| Part | Isolation |
|---|---|
| Java | own class loader, sees only the kernel API; no `System.exit`, no thread of its own (conformance finding C15 refuses a class that refers to `Thread`'s constructors, `Thread.ofPlatform`, `Thread.ofVirtual`, `Executors`, `ForkJoinPool.commonPool` or `parallelStream`): its threads come from the `ModuleExecutors` bean of its context (kernel API 0.7), named `drishti-m-<module>-<name>-N`, bounded, shown on its card and stopped when it stops; file access only to its own data folder through `ModuleContext.folders()` (checked by the conformance suite; the JVM has no Security Manager any more, so this is a review and test rule, not a runtime wall: Q5) |
| Python | the kernel's strict sandbox (no network interface, Landlock, audit hook), per-run import path, the person's row rules on every frame |
| Console part | runs in the **Drishti Console, never in the kernel** (section 10); context builders in their own class loader that sees only `drishti-console-api`, with no mutable state (architecture test); templates in a per-module Jinjava sandbox (section 9.6); no Python in the console at all |
| JavaScript and CSS | served from `/m/<id>/static/<version>/`, under the console's CSP (`script-src 'self'` plus SRI hashes from the module's manifest; no inline script, no `eval`, no remote origins) |

### 13.4 Secrets

Never in a module (5.10). A module has no secret API. Its own sensitive settings (none for market_data) would be references the site fills
(`${secret:name}`) and only the kernel resolves.

### 13.5 Session isolation

A module runs in a multi-user, concurrent server: the module conformance suite runs two people at once and fails on any per-person
state in statics, singletons or shared caches without the person's identity (the session-isolation rule; cross-person leaks are release blockers and
release blockers). `Kinds` reads are always **as the person**.

### 13.6 Audit

Install, upgrade, rollback, remove, switch, binding change, refusal, taint, and every run of a module's API and Python items carry the
module id and version in the audit line.

## 18. Configuration resolution: packs, connectors, bindings and inbox rules

**In plain words:**

1. Drishti reads configuration from three places, always in this order: **your site** (`config/`), **the modules that are on**, **the kernel**.
2. A module that is off contributes nothing, anywhere. A module that is on contributes everything its manifest lists, from wherever it is installed.
3. Your site adds to what is shipped, and changes it only where it says so: a pack by `replaces:`, a connector by an override file of the same name, a binding by an entry for the kind, and any other module file (a Sutra, a pack's YAML, a page's `plugin.yaml`) by a file at the same path in its override folder (section 18.10).
4. The server only reads. It never writes, moves, upgrades or retires a configuration file; only an administrator's own save does.
5. One resolver answers every reader (server, loader, console, tools), and Admin shows for each pack, connector, binding and inbox rule where it came from and why.

```
                     what is on?                          one resolver                          every reader
  distribution + licence + switches ──► modules ON ─┐
                                                    ▼
  1 SITE     config/packs/<pack>   config/connectors/<name>.yaml   config/bindings.yaml   config/dataload.yaml
  2 MODULES  <module>/packs/<pack> <module>/connectors/<name>.yaml (kinds: in templates)  <module>/dataload.yaml
  3 KERNEL   the kernel's packs (core, gleif, compute-demo)
                                                    │
                                                    ▼
             ConfigResolution (one immutable snapshot, a version, a digest)
               packs · connectors · bindings · inbox rules · problems · why
                                                    │
        server · lake loader · command line · console (Python twin) · tools · Admin "origin" columns
```

Packs and inbox rules are **found** top down (the first place that has it). Connectors are **layered** bottom up (the template, then
the site's changes over it). Bindings are **decided** top down (the site's entry, else what the templates declare).

### 18.1 The one source of "what is on"

The access registry ([the access model](#19-the-access-model-licence-module-lens-function-permission)) decides each module's state from the distribution, the licence, the
administrator's switch and the modules it requires. The resolver asks it and nothing else: no reader looks at a switch file, the
distribution or `drishti.packs.enabled` to decide whether a module's content counts. For each module the registry gives its id,
version, state, the reason when off, and **its folder**: the one the module boot gave it (section 4.2.1, `ModuleHomes`): the cache folder
of its package, or its source folder in source mode (the view of section 18.10 when the site overrides a file). The command line and the tools, which have no server, compute the same
from the distribution file and the switch files (licence not evaluated); the console takes the list from the server.

**The reader rule.** Every reader of the installed modules asks the live snapshot (section 4.2) at the moment it answers: it takes the
snapshot once per call or request and uses that one value to the end, and a reader that keeps derived state (a registry, a resolution, an
index) keys it by the snapshot's version and rebuilds when the version moved (the registry is refreshed by its listener; the pack
resolution is resolved again when its homes are no longer the snapshot's). A value kept from the start is a bug: an added module would be
half there. The place a reader is declared is the inventory `testing/drishti-it/src/test/resources/guards/module-readers.txt`: one line per
file and kind of use with its word (`per-call`, `versioned`, `boot-only` with the reason, or `writer`); a use not in the list fails the
build, and the swap guard asks every per-call and versioned reader after a swap. The list has a second tier too: every caller of a
per-call function over the modules (`Distributions.homes`, `PackPaths.resolve` / `resolution` / `scan` / `moduleDirs`,
`ModuleManifests.read`, `LaunchRoots.overrides`), because a per-call function's caller can still keep the answer of the start. Those that
derive state at the start (module and pack settings in the environment, the pack registry, live table declarations, hosted engine files,
the BI module folder watchers, the lifecycle's module packs) follow each swap through their named listener (section 4.2) and are listed
`versioned`; the overrides report is asked per call. The only `boot-only` lines are a command line and two tools that name the keys
without reading a value. The guard also fails a `per-call` or `versioned` use whose answer is
kept in a field (an initializer or a `this.x =` assignment); an answer kept in a local a lambda captures is found in review.

### 18.2 Settings: one per concept

| Setting (variable) | Default | What it is |
|---|---|---|
| `drishti.packs.site-dir` (`DRISHTI_PACKS_DIR`) | `./config/packs` | the site's own packs: `<dir>/<pack>/pack.yaml`, or one folder down (`<dir>/<group>/<pack>/`) |
| `drishti.packs.installed-dir` | `<data>/packs/installed` | packs an administrator deployed (Admin → Packs, a registry); part of the site |
| `drishti.modules.home` (`DRISHTI_MODULES_HOME`) | `<home>/modules` | the modules folder: the packages (`*.dmod`) the module boot reads (section 4.2.1); read by the boot alone, every other reader asks the boot's result. Under `drishti.modules.dev` or `drishti.modules.sources` its source folders are the modules |
| `drishti.module.dir.<id>`, `drishti.module.homes` | the live snapshot | **not set by hand**: the module snapshot as the live property source serves it (a module's folder; the whole value), for placeholders (`${drishti.module.dir.market_data:}`) and child processes |
| `drishti.modules.dir` (`DRISHTI_MODULES_DIR`) | `./config/modules` | the administrator's module switches (unchanged: an existing setting keeps its meaning) |
| `drishti.kernel.packs-dir` | `./config/packs/core` | the kernel's own packs. It is inside the site's packs folder today and is **never read as site packs**; when the folder moves, only this default changes |
| `drishti.sources.connectors-dir` (`DRISHTI_CONNECTORS_DIR`) | `./config/connectors` | the site's connector files |
| `drishti.bindings.file` | `./config/bindings.yaml` | the site's bindings |
| `drishti.dataload.rules-file` | `./config/dataload.yaml` | the site's inbox rules |

No setting is derived from another folder's position, and no folder's name changes what is read.

### 18.3 The resolver

Plain Java in drishti-api (`com.ash.drishtiplatform.api.resolution`: the server, the loader process and the command line share it), held to
its fixture of file trees and expected answers. There is no second implementation: the console asks the server, and the Python tools
read the Java resolver's answer through the kernel jar (`java -jar <home>/lib/drishti-server-*-exec.jar resolve --json [--root DIR |
--site DIR] [--connectors DIR]`, read by `tools/resolved.py`, kept under the data folder by its inputs' modification times;
[THIN_CONSOLE_DESIGN.md](THIN_CONSOLE_DESIGN.md) step S5). **No other code lists or joins a pack, module, connector, bindings or rules
folder**; a guard test enforces it.

```java
ResolutionSettings s = ResolutionSettings.of(property);                    // section 18.2, nothing else
ConfigResolution r = ConfigResolution.build(s, modules, enabledPacks);     // immutable; modules = the registry's list (18.1)

r.packs().find("world-economy")            // Optional<ResolvedPack>: name, version, origin, module, folder, state, replaces, reason
r.packs().require("world-economy")         // or DRS-1041 / DRS-1043, in words
r.packs().loaded()  .all()  .ofOrigin(Origin.KERNEL)  .manifests()
r.connectors().find("my-source")   // Optional<Effective>: plugin, enabled, settings, kinds, writes, layer, templateFrom,
                                     //   origins (each key's layer), baseDirs (each relative file's folder)
r.connectors().all()  .unused()      // unused: files that are not read, each with its reason
r.bindings().read("ir-curve")  .live("ir-curve")  .write("ir-curve", "SRC")       // Resolved: connectors, union, state, origin, reason
r.inboxRules()                       // List<Rule>, in match order, each with its origin
r.modules().on()  .all()
r.problems()                         // List<Problem>: code, message, the places it names
r.why("pack", "world-economy")             // every place looked in, in order, and what was found there
r.version()  r.digest()  r.watchRoots()
```

```python
import resolved                                          # tools/resolved.py: the Java resolver's answer, no rule of its own
r = resolved.repository()                               # the checkout with every module on; current() = this process's settings
r.packs.find(name); r.packs.dir(name); r.modules; r.connectors.find(name); r.connectors.templates; r.rules; r.problems
resolved.pack_dir(name); resolved.pack_dirs(); resolved.manifests()
```

`Origin` is `SITE`, `MODULE` or `KERNEL`. A pack's `state` is `LOADED`, `AVAILABLE` (found, not enabled), `MODULE_OFF` or `NOT_READ`.

### 18.4 Packs

**Where a pack is found**, first hit wins:

1. **Site**: `drishti.packs.installed-dir`, then `drishti.packs.site-dir` (the kernel packs folder excluded).
2. **Modules that are on**: for each, the packs its manifest lists (`packs: {folder, list}`), in `<module folder>/<folder>/<pack>/`.
   Only listed packs count: a folder the manifest does not list is reported, not read.
3. **Kernel**: `drishti.kernel.packs-dir`.

**Tie rules:**

| Case | What happens |
|---|---|
| A site pack has the name of a module's or the kernel's pack and its `pack.yaml` says `replaces: <that name>` | the site pack is read; the shipped one is shown as *replaced* |
| The same, without `replaces:` | **the shipped pack is read**; the site folder is `NOT_READ` and listed (DRS-1042), naming both folders |
| Two site folders hold the same name | neither site folder is read (DRS-1042); a shipped pack of that name still is |
| Two modules that are on list the same pack name | neither is read (DRS-1042); both modules are named |
| A deploy of a pack whose name is shipped | refused at the deploy unless the archive says `replaces:` |

Every case leaves the server running with the shipped pack and a red line in Health.

**Which packs load:** every pack of every module that is on, the kernel's `core`, and the kernel's other packs and the site's packs
when the distribution or the administrator enables them. `drishti.packs.enabled` (`DRISHTI_PACKS`) narrows that set when it names
packs; a name whose module is off is not loaded and says so (DRS-1043). The manifests' `packs.list` is the one list of what a module
brings. A pack whose manifest says `includes: [a, b]` brings those packs with it (a pack `bundle` with `includes: [a, b]` loads `a` and `b`);
`-name` in the list switches a pack off, also when another pack includes it; an include that does not load is listed in Health `packsNotLoaded` and never stops the start.

**Pack sections.** A pack may add a section to the record page of any kind, its own or another pack's: `sections:` in `pack.yaml`.

```yaml
sections:
- kind: ir-curve
  when: "$.SOURCE == 'EXAMPLE'"                # the rows it is shown for (a Rachana expression over the record)
  file: sutras/example-native-fields.v1.section.yaml
```

The `file` is a Rachana document in the pack's `sutras/` folder, named `<name>.v<N>.section.yaml`: the same shape as a Sutra (`match: {kind, where}`, `panels:`, and
`use:` of fragments), whose panels are appended after the page's own, whether the page is a Sutra or inferred. Each panel is shown only for the records whose
`match.where` holds (it is joined to the panel's own `when:`), so the layout stays one for every record of a shape; `when:` in `pack.yaml` states the same condition
for the reader and the README. A section is not a Sutra: it is never matched to a record on its own, is not listed with the Sutras and carries no priority. It
follows the pack's switch (Admin -> Artifacts): pack off, the section is gone from every page, with no other change. A source pack uses it for its native fields
(each native field under its own name, for that source's rows); `pack new --source-for` writes one. The pack's README lists its sections.

### 18.5 Connectors

**The effective connector** is computed in memory:

1. **Template** (read-only): an entry of a loaded pack's `connectors:`, or a file directly in an on module's connectors folder
   (`connectors: {folder}` in its manifest). The connector's name is the file's `name:` key, else the file's name. Files under
   `connectors/examples/` are examples to copy and are not templates. Two templates of one name: neither is used (DRS-1045).
2. **Site file** `config/connectors/<name>.yaml`, merged over the template key by key (a setting's dotted path is its key:
   `settings.set.SOURCE`). **Any key may be changed, the plugin included, and every other key is still inherited**; a key set
   to `null` removes the inherited one. Over a template that names a lake, `settings.root` alone keeps the lake (its tables are read
   under that root); with `domain`, `table.<kind>` or `layout.<kind>` it is the older form and the lake keys are dropped. With no template of that name the file is a complete **site connector** and must name its
   plugin.
3. **Secrets**: `${VAR}` and `file:` references, resolved when the connector starts. A template never holds one.

A relative file in a setting (`map: mappings/example.yaml`) is read from the folder of the layer that set the key: a template's
from its module's folder (installed or development), a site file's from the connectors folder (`drishti.sources.connectors-dir`), both
absolute; never from the server's working folder. A map in neither refuses the connector (DRS-5034) naming the paths tried.

| A site file… | is… |
|---|---|
| has a template of its name | an **override**: its keys win, the rest is the template's |
| has no template, names a plugin, and has no `template:` key and no generated mark | a **site connector** |
| says `template: <owner>` (Admin and the tools always write it) and that template is not here (its module is off or removed) | **not used**; listed with the module and why it is off (DRS-1046) |
| was generated by an earlier release and never edited (its stamp or marker says so) | **superseded**: not read, the template is in force; listed *safe to delete* |
| was generated by an earlier release and edited | an override, like any other |
| was generated by an earlier release and its template is not here | **not used**; listed (DRS-1046). It is never run as a site connector |

**The server writes no connector file** at start, on reload or on deploy. Admin → Connectors saves only the keys that differ from the
template, with `template: <owner>`; *Reset* deletes the override. There is no generation, upgrade, retirement, `.history` or
`.migrated` step. Folders and markers an earlier release left (`.history`, `.generated`, `<data>/connectors/generated`, per-pack
connector overrides in `<data>/packs/settings`, connector edits in the content store) are read where they are needed to recognise a
generated file, listed in Health, and otherwise left alone: the content-store fold at start is removed, because every node that ran
the earlier release has already folded, and a start that writes files from an inference is the fault this section removes.

### 18.6 Bindings

**How a kind finds its connectors.** One resolution, used by Admin, Health, every read, the inbox and every write; first hit wins:

1. **The site's binding** for the kind in `config/bindings.yaml` (as approved). Names that no effective connector has are set aside
   and reported; the rest serve. If none is left the next step decides.
2. **What is shipped and declared**: every effective connector whose template or plugin names the kind (`kinds:` in a template, a
   pack's `routes:`), in the order: the pack's route first, then by name; `union: true` when the templates say so. This is how a
   source enters: a source pack, on, brings its connector with `kinds: [<kind>]`, and the kind reads it; off, it leaves. No site
   file lists the sources.
3. **Demo samples** (state DEMO): for a kind the site binds with `demo: true`, and, while the demo is on, for a kind nothing above
   offers and every module that needs it allows demo data. With the demo off (`drishti.demo.enabled: false`) no kind is DEMO: one the
   samples alone would serve is UNBOUND and its pages say *no source serves kind '…'*, never an error.
4. Otherwise **UNBOUND** (section 5.6).

A connector is asked for a kind only when one of these steps names it; the router reads the packs' samples only for the kinds this
resolution puts in DEMO. The guess of earlier releases, *any lake connector whose lake holds the kind's table*, is gone. Every kind of
every shipped pack is named by a template or a route, so nothing shipped depended on it, and a kind the guess served on an upgraded site
is read from the connectors that declare it at once: the state `AUTO` (*found by convention: confirm*) is no longer produced, so an
upgrade needs no administrator's click. A binding that names only a write path (`write: {connectors: …}`) leaves the
read to steps 2 to 4.

**Live**: the site binding's `live`, else the effective connectors that name the kind and can push.

**Write** (a correction from a form), `write(kind, source)`:

1. the connector the form names (`save.connector`);
2. the site's binding: `write: {connector: <name>}` or, by source, `write: {connectors: {SRC1: <name>, SRC2: <name>}}`;
3. what is shipped and declared: the effective connectors with `writes:` that name the kind; with a source, the one of that
   source (its `set:` key, else its name); without, the only one.

The source is the record's own: the source of the connector the record was read from. A bound or
defined write connector of that source is a candidate even while it is not running (it must be running when the change is applied).

None: DRS-9308, naming the kind, the source, and the connectors that could serve if enabled. More than one: DRS-9309, naming them.
The connector must be running with its `writes:` command switched on (Admin → Edits), as before. `write: {lake, table}`, for a kind
a module produces, keeps its meaning.

Admin shows any on module's connector that names a kind and is *not in your binding*.

### 18.7 Inbox rules, and what happens when something changes

**Inbox rules**: the site's rules (`config/dataload.yaml`) first, then each on module's rules (`dataload:` in its manifest) in module
order; the first rule that matches a file wins. A rule that names no connector takes the kind's first read connector (18.6). A rules
file that cannot be read is a problem in Health (DRS-1048), never an empty list.

**One snapshot, replaced whole.** The server holds the current `ConfigResolution`. It is rebuilt when: a module is switched
on or off (`module.started`, `module.stopped`); a file under `watchRoots()` changes (the site's folders and the booted modules' folders); an administrator saves a connector, a binding or a pack switch; a pack is deployed.
The rebuild reads everything again, compares with the snapshot before, swaps, and publishes **one** event, `resolution.changed`
(version, packs added and removed, connectors added, removed and changed, kinds whose binding changed, rules changed):

| Consumer | On `resolution.changed` |
|---|---|
| Pack registry | loads the added packs, unloads the removed ones (section 12) |
| Connector manager | starts added connectors, stops removed ones, restarts changed ones |
| Binding service | hands the router the new read order per kind; publishes `binding.changed` per kind |
| Data inbox | uses the new rules from its next cycle; the loader process is given the same snapshot's inputs |
| Console | sees the new version on its next request and drops what it cached by the old one |

A rebuild that fails (a file half written) keeps the snapshot before and reports the problem. In a cluster every node resolves from
its own files; the digest is shown per node in Health and a difference is a problem.

### 18.8 What Admin shows

- **Admin → Packs**: for each pack *Origin* (Site, Module `market_data 1.0.0`, Kernel), its folder, *State* (loaded; available; module
  off, with the reason; not read, with the reason and both folders), *Replaces*. A *Why* link shows the places looked in, in order.
- **Admin → Connectors**: the layer of the connector (template, override, site) and of each setting, the template's owner, and the
  list *not used* (superseded, template not here), each *safe to delete* or with the module to switch on.
- **Admin → Data bindings**: each kind's origin (site, declared by `<module or pack>`, demo), read, live and write, and connectors
  that offer the kind but are not in the site's binding.
- **Admin → Data inbox**: each rule's origin, and a rule an earlier one always shadows.
- **Health**: every problem of the resolution, and the digest per node; the module files the site overrides, each with its source, and the
  refused ones (section 18.10).
- `GET /api/v1/admin/resolution` answers all of it.

### 18.9 Messages

Each names the thing, both places, and what to do.

| Code | When | The message, by example |
|---|---|---|
| DRS-1041 | a pack is not found | *No pack 'world-econmy'. Looked in the site's packs (config/packs, data/packs/installed), the modules that are on (market_data, external_data) and the kernel's packs (config/packs/core). Did you mean 'world-economy' (module external_data)?* |
| DRS-1042 | one name in two places | *Pack 'world-economy' is in config/packs/world-economy and in module external_data (modules/external_data/packs/world-economy). The module's is read. To use yours instead, add `replaces: world-economy` to its pack.yaml; otherwise the folder is safe to delete.* |
| DRS-1043 | a pack's module is off | *Pack 'world-economy' belongs to module external_data, which is off (switched off). Switch it on in Admin → Modules.* |
| DRS-1045 | two templates of one name | *Connector 'my-source' is declared by pack a and by pack b. Neither is used. Remove one declaration.* |
| DRS-1046 | a site connector file is not used | *config/connectors/my-source.yaml overrides the template of pack b, which is off (not in distribution drishti.finance). It is not used.* |
| DRS-1048 | rules or bindings cannot be read | *The inbox rules of module external_data (modules/external_data/dataload.yaml) cannot be read: line 12, … Its files will not be matched.* |
| DRS-9308 | no write path | *Kind 'ir-curve' (source SRC) has no write path: no connector that serves it offers writes. Bind one in Admin → Data bindings (write).* |
| DRS-9309 | more than one write path | *Kind 'ir-curve' has two write paths, my-source-a and my-source-b, and the record names no source. Name one in Admin → Data bindings (write).* |

### 18.10 Site overrides of module files

A site changes any file a module ships, without touching the module, by putting its own copy at **the same relative path** in an
**override folder**: `<override folder>/<module id>/<path inside the module>`. The first folder is the module's **id** (`id:` of its
`module.yaml`), the one key for a module of the modules folder and one installed from its `.dmod` alike: `market_data/packs/…`, never
a folder name that differs from the id (refused, naming the id to use). One rule, applied once by the server at start
(`ModuleOverrides`, called by `LaunchRoots` before any reader):

| | |
|---|---|
| **Where** | `drishti.overrides.dir` in the settings file (`drishti.overrides.dir=/abs/overrides` under a label section such as `[roots]`), `-Ddrishti.overrides.dir`, or `DRISHTI_OVERRIDES_DIR`. A comma-separated list is allowed: the right-most folder wins a path. Paths are absolute (a relative one is taken under `drishti.home`, never the process folder) |
| **What** | any module file: every YAML (a pack's `pack.yaml`, contracts, `console/plugin.yaml`, `data/needs.yaml`, mappings, blotters, `docs/help.yaml`), every Sutra (`*.sutra.yaml`, `*.block.yaml`), pages and docs. A file the module does not ship is added |
| **Never** | `<module>/module.yaml` (the module's identity); `<module>/connectors/` (a connector is changed in `config/connectors/<name>.yaml`, merged over the template, section 18.5; connectors stay read-only); `pom.xml`, `target/`, `tools/` (they only build the module); **code**: `java/`, `lib/`, `python/`, `engines/`, any `.jar`, `.class`, `.py`, `.pyc`, `.pyd`, `.so`, `.dll`, `.dylib`, `.exe`, `.sh`, `.bat`, `.cmd`, `.ps1` file wherever it sits, and every symbolic link (never followed): an override changes what a module says, never what it runs. Each is refused in words, in the log and in Health, and not used |
| **How** | when at least one file overrides, a module the boot took from a package gets a **view** of its own, `<data>/overrides/modules/<id>/<version>-<hash16>/` (its cache folder copied, only what changed since the last start, then the overrides laid over it), and the boot's result names the view as the module's folder. With no package booted the server brings the view `<data>/overrides/modules` of the modules folder as a whole up to date and the launch names it as the modules folder; the module's own folder is never written. Every reader (the pack resolver, Sutras, pages, blotters, data needs, Help) sees the overridden file and needs no rule of its own. A module installed from its `.dmod` (the module store, which the resolver reads before the folder's copy: the shipped domain, market-data, capital-markets and economy on a server that installs them) gets the same rule where the resolver picks its folder: `<data>/overrides/installed/<id>/<version>`, the installed folder with the overrides under `<id>/` laid over it. With no override the views are removed and the folders are read as they are |
| **Shown** | one report, keyed by the module id: the log's `module overrides:` block; **Admin → Health**, *module files overridden by the site* (each `<id>/<path>`, its source, *added* when the module has no such file, and the file it is applied to: in `<data>/overrides/modules/<folder>/` or in an installed module's view; the refused ones; the *waiting* ones, whose id names no module of the modules folder, until a module of that id is installed from its `.dmod`); `GET /api/v1/admin/health` → `moduleOverrides` (`dirs`, `view`, `modulesHome`, `files` with `applied`, `refused`, `waiting`); the view's own list, `overrides.yaml`, which the console's resolver reads to use the same view |
| **When** | at start: change an override, restart the server (and the console). Removing the file and restarting restores the module's |

**Example: change one Sutra and try it from outside.** A market-data Sutra ships at
`modules/market_data/packs/market_data/sutras/market_data/bond.v1.sutra.yaml`. To try a change without touching the module:

```bash
mkdir -p <overrides folder>/market_data/packs/market_data/sutras/market_data
cp modules/market_data/packs/market_data/sutras/market_data/bond.v1.sutra.yaml <overrides folder>/market_data/packs/market_data/sutras/market_data/
# edit the copy (a title, a section, a field), then name the folder in your settings file:
#   drishti.overrides.dir=<overrides folder>
python tools/drishti.py --settings <settings folder>/dev.ini stop server
python tools/drishti.py --settings <settings folder>/dev.ini start server
```

The start's log says `module overrides: 1 file(s) over /…/modules, read from the view /…/data/overrides/modules` with the line
`market_data/packs/market_data/sutras/market_data/bond.v1.sutra.yaml <- <overrides folder>/…`; the page of that Sutra now shows
the edited Sutra, and Admin → Health lists the file. Delete the copy (or the setting) and restart: the module's Sutra is back and the
view is gone.

## 19. The access model: licence, module, lens, function, permission

Drishti serves many industries and lines of business as **modules**. A
customer runs only what it licenses, and a person sees only what their role allows. This document fixes how that is decided and enforced,
end to end: backend, data, screens, JavaScript, Help.

### 19.1 Four layers, one chain

| Layer | Question | Decided by |
|---|---|---|
| **Licence** | Which modules may this customer run, within which limits? | the customer's licence |
| **Module** | Does this capability exist here? | installed ∧ licensed ∧ enabled by an administrator |
| **Lens** | Which experience does a person work in? (Market, World, ...) | its definition; offered only when every module it needs is on |
| **Function** | Which functions (command words such as CRV, FX, EQV, NEWS) may be used? | each belongs to one module; lenses bundle functions; roles are granted or denied single functions on top (as market-data terminals entitle functions) |
| **Permission** | Which lenses may this person open, and what may they do inside? | their roles and attributes; row rules and masks inside |

```
licence  →  modules on  →  lenses offered  →  functions this person may use  →  actions, rows and columns inside
(customer)  (installation)  (needs its modules)  (lens bundles + grants/denials)  (role + row rules + masks)
```

A module sells; a lens serves. Permissions are granted per lens and action, never per screen.

### 19.2 One registry, asked by every layer

**drishti-registry** is its own backend component (a Maven module). Every layer asks it; nothing else reads the access model.

| Asked by | What it asks | What "no" means |
|---|---|---|
| The server at start | which modules to load | an unlicensed or disabled module's beans, engines, jobs and APIs are never registered |
| Every API call | module on? lens open to this person? action allowed? | 404 "module not licensed" for a module that is off; 403 with the reason for a person not entitled; audited |
| Data | which packs, connectors and lake tables to load | an off module's packs and connectors are not loaded |
| The console | routes, menus, the sitemap, the Build home, search, commands, Help | entries absent; direct links refused |
| The command line, type-ahead, keys, shared views | function allowed for this person? | the function is invisible; typed anyway, it answers "CRV is not available to you: ask your administrator", audited |
| JavaScript and assets | which libraries may be served (a module's own library) | not served to an installation or person without the module |
| The AI assistant, exports, embeds, API tokens | the same questions | tools, exports and embeds absent; tokens never exceed their owner |

The console and the browser never ask the registry directly: they ask the server, which asks the registry. One trust point.

### 19.3 The model

| Entity | Holds |
|---|---|
| **Module** | id, domain, version, dependencies on other modules, what it contributes (compute, services, packs, screens, JavaScript libraries, Help, AI tools), the licence feature that unlocks it |
| **Licence** | customer, modules allowed, limits (users, nodes, data volume, per module or per installation), valid from and to |
| **Lens** | name, the modules it needs, the functions it bundles, its menus, home and Help |
| **Function** | the command word (CRV, FX, EQV ...), its module, the APIs and screens behind it, its Help page; the administrator's on/off switch (the mnemonic switch, folded in) |
| **Role** | lenses it may open; single functions granted or denied on top of the lenses' bundles; actions inside (view, edit, approve, see raw rows, administer) |
| **Assignment** | a person or group → roles, plus the attributes row rules use (department, legal entity, ...) |

#### 19.3.1 Who is entitled to a module

A role is entitled to a module through rows of the switch ledger (`module:<id>:role:<role>`, no new table): **on** grants the role, **off** denies it, and
`role:*` is everyone. The registry decides once, in `AccessRegistry.moduleAllowed(subject, id)` (and `modulesFor(subject)`); every door asks it and none has a
rule of its own:

> *An administrator has every module that is on and loaded here. Anyone else needs a grant (their role's, or `role:*`) and no deny among their roles; a deny wins over every grant.*

A module with **no role row** is decided by `drishti.modules.entitlement.default`: `open` (not set: everything that is on is open, today's behaviour) or `closed`
(administrators only until a role is granted); any other value is read as `closed`, with a warning. `role:*` switched off is not a deny: it withdraws the grant to everyone and leaves single-role grants.
A module added while the server runs gets `module:<id>:role:*` = off, written with its enabled row **before any node loads it**: administrators only, until granted.
Granting a role a module also writes rows for the modules it requires; the check itself is one lookup over one immutable snapshot, so nothing is kept per person.
A module the application marks `required: true` (section 3.3) is entitled for everyone while it is on and loaded, whatever rows or `drishti.modules.entitlement.default` say.

A person who is not entitled is refused at every door and told nothing of the module: an API call `403 DRS-1027` (audited `module-denied`) in the words of the function (`GEO is not
available to you: ask your administrator`); a kind cannot be opened and a link into it is drawn disabled; a share or mention does not reach them; the module list, the word
`MODULE`, the commands list, GenUI and Home leave it out; its pack and console parts are not listed. Tokens, embeds, schedules and alerts act as their owner and never exceed
the owner's set. `/public/about` names the loaded modules, and `/public/modules/*` the parts and manifests, to the console's service identity or a signed-in session only.
`ModuleDoorsInventoryTest` lists every door and fails when a new class asks the registry about modules without being classified.

#### 19.3.2 Which modules a person has: activation

Entitlement says what a person **may** open; activation says what is **listed** for them (menus, type-ahead, search, the switcher, Home, Help's index, the GenUI tool lists).
Activation never blocks: an API, a typed word, a direct address, a token, a schedule or a shared link of an entitled module answers whether or not the person has it active, so a
person who tidies their menu never breaks a saved dashboard. A module the person is not entitled to is never listed and always refused.

**The effective set** of a person (`ModuleActivation`) is: the modules they are entitled to (the registry, one place), keeping those whose policy is `always`, or that the person turned
`on`, or whose policy is `on` and the person did not turn it `off`; then closed under `requires` (what an active module needs is active). It is computed from the registry, the policy
and the person's document on every ask, and nothing of a person is kept in a shared structure, so two people at once never see each other's set.

- **Policy** per module: `drishti.modules.<id>.activation` = `always` (nobody can turn it off), `on` (active unless the person turns it off) or `off` (inactive until the person turns it
  on); a module with no setting takes `drishti.modules.activation.default` (`on`; `off` for the Shell, where people compose their own Drishti); a required module (section 3.3) is
  always `always`. `drishti.modules.user-activation=false` switches self-service off: everything a person is entitled to is active. The settings are read when asked, so a change
  reaches everyone at once. The values are in [ADMIN_GUIDE.md section 22.3](../guides/ADMIN_GUIDE.md#223-what-people-see-the-activation-policy).
- **The person's choice** is one preference document, `modules/activation` (`{on: [], off: [], version}`), holding only what differs from the policy. It travels with the person's other
  preferences between the cluster's nodes; when a peer's change arrives, this node's consoles hear the same change as where it was made and only that person's live feed carries it.
- **Changing it**: the switcher and *My modules* in the console (`/modules`), the word `MODULE <id> ON|OFF` (`MODULE` alone opens My modules, `MODULE <id> COMMANDS` lists a module's
  commands), or `PUT /api/v1/modules/mine/{id}` with `{"active": true|false}`. A module the application requires, or one another active module of the person needs, is refused in words
  (*<title> is part of <application> and cannot be turned off*). Each change is audited (`module-activate`, `module-deactivate`).
- **Support**: `DELETE /api/v1/admin/modules/activation/{user}` forgets one person's choices so that the policy applies again (`module-activation-reset`).

### 19.4 The store behind one interface

The model is read through `AccessStore` (read, change, watch); the store is **YAML**: each module's manifest in its jar
(`META-INF/drishti/module.yaml`, `lenses.yaml`), the module switches (the switch ledger, [SWITCHES.md](SWITCHES.md)), and `config/access/licence.yaml`,
`lenses.yaml`, `roles.yaml` and `assignments.yaml` (section 8). Changes are proposed and approved through the Approvals queue (four eyes) and
audited. A database-backed implementation of the same interface is not built.

### 19.5 Embedded in the server

The registry runs inside `drishti-server`, in process: `AccessRegistry` is answered by `EmbeddedAccessRegistry`. Every answer is cacheable and
invalidated on change. A registry served from its own process is not built.

### 19.6 Guarantees, as tests

- **Module off = gone everywhere**, per module: no bean, engine, job, API, pack, connector, route, menu entry, search hit, command, Help
  page, JavaScript asset, AI tool, export or embed (the engine switches' existing "engine off everywhere" test, generalised).
- **A lens whose modules are off does not exist**: no menu, no home, no link.
- **Function off = gone everywhere**, per function: command line, type-ahead, search, menus, keys, the APIs behind it, its Help page, AI tools, links, embeds and tokens.
- **Only drishti-registry reads the access model** (an architecture test, as for the module boundaries).
- **Both stores answer the same** (one suite, run against each).
- **Session isolation**: nothing per person in shared state.
- **A module's typed call passes the same doors as the REST path it replaces** (entitlements, masks, row rules, token scopes, the
  refusal's code and words, the access log): `TypedCallParityTest`; the table of doors is in
  [KERNEL_AND_MODULES.md section 2.3](#23-the-spis).

### 19.7 What the model does not do

- The licence file is read and decided **unsigned**; its signature, grace period and enforced limits are not built.
- A person's permissions are the lens bundles, the function switches, the module entitlement of section 19.3.1 and the named permissions of section 19.8; per-action grants and denials
  and data licensing are not built.
- The model has no database store (section 19.4).

### 19.8 The backend

What the server and the console do with the model (the console's part: [section 21.5](#215-what-a-modules-switch-removes-from-the-console-and-the-configuration)).

| Part | As built |
|---|---|
| **drishti-registry** | A Maven module of its own, plain Java (Jackson only). `AccessRegistry` (the questions) with `EmbeddedAccessRegistry` (one immutable snapshot of decisions, recomputed when the model changes, listeners told); `AccessStore` (read, change, stamp, watch) with `YamlAccessStore`; `AccessRegistries.embedded(settings)` makes it from the server's settings. Nothing else reads the model: an architecture test fails a class outside the registry that names `YamlAccessStore` or `AccessModel`. |
| **Module manifests** | Each module has a `module.yaml`: id, domain, title, feature, requires, and what it contributes (Java packages, engines, packs, connectors, API prefixes, functions, lenses). A module is installed exactly when its `.dmod` is in the modules folder. The four first-party modules are `external_data`, `market_data`, `news_and_events` and `reference_data`; the three content modules (`reference_data`, `external_data`, `news_and_events`) carry packs, lenses and functions and no code (section 21.6). The core is always on and is not a module file. |
| **The switch** | An entry of the switch ledger for the whole cluster (`POST /api/v1/admin/modules`, with a reason, audited; the core is always on). Switched off, a module's lenses, functions and packs go at once and its code unloads at the next start (Admin shows *restart needed*); switched on, the same in reverse. `drishti.modules.<module>.enabled` (`DRISHTI_MODULES_<MODULE>_ENABLED`) given at launch wins over the ledger. The site's file `config/modules/<module>.yaml` (`enabled:`) is read only: the server never writes it, and a hand edit under a ledger entry that says otherwise is not applied (audited as `module-file-edited`). A module is on when installed ∧ licensed ∧ enabled ∧ every module it requires is on. |
| **Licence** | `config/access/licence.yaml` (customer, modules or `*`, limits, valid-from, valid-to) is read and decided, **unsigned**; without the file the installation runs the **development licence** (every module, no limits, no end), so nothing changes for an existing installation. Signature, grace and limits' enforcement are not built (section 19.7). |
| **Loading** | A module is loaded into its own child Spring context (the kernel's is its parent; the one design, KERNEL_AND_MODULES.md section 4.4) only when it is on: off, none of its beans, engines, scheduled jobs or controllers exist. Its engines show *not installed: the module 'market_data' is off* on Admin → Engines; its API answers `404 DRS-1025` in words; its packs (by the manifest's list, else by the pack's `domain:`) and its connectors do not load. |
| **Lenses** | A module's lens files are `config/lenses/<module>/<lens>.yaml` (market_data: market; external_data: world, markets), each with the modules it needs and the functions it bundles; `config/access/lenses.yaml` adds or replaces lenses. A lens whose modules are off is not offered. |
| **Functions** | Each manifest lists its functions (the engines' words with the APIs behind them, and every command of its packs); a word no module declares is the core's. The mnemonic switches (Admin → Functions, kept in the switches ledger and gossiped) fold in: the ledger is the store of the installation-level switch, the registry decides (`functionOn` = its module on ∧ not switched off), and `CommandSwitches` asks the registry. A function that is off answers `404 DRS-1026` on its APIs. |
| **Per person** | `lensesFor(subject)`, `allowed(subject, lens, action)` and `functionAllowed(subject, word)` take the person already; with no `roles.yaml` every offered lens and every function that is on is open to everyone (`403 DRS-1027` is the refusal for a grant that is denied). |
| **Module permissions** | A module's action permissions: a role carries `permissions`, a list of the names `RoleDefinition.PERMISSIONS` knows (a module names its own, for example `<module>:<action>`). Configured roles and packs' roles list it (`permissions: [<module>:<action>]`); a role defined in Admin → Roles ticks it in its *Permissions* group (`PUT /api/v1/admin/role-definitions/{name}` `permissions`, kept as a row of `drishti_role_power` by its own name in both schema files: no schema change); every administrator holds every permission. `Entitlements.holds(person, permission)` asks; `requirePermission` answers `403` naming the permission. |
| **API** | `GET /api/v1/admin/modules` (states, what each brings, licence, lenses, warnings), `POST /api/v1/admin/modules` (the switch), `GET /api/v1/modules` (as the caller: the modules loaded and `off` with why, the lenses open to them with their modules and functions, and `functions.off`: each function they may not use with its module, the reason and the words to say); `/public/about` lists the `modules` loaded at this start. |
| **The console** | Asks the server, never the model: the installation's `modules` (from the about answer, per console app) and the person's `/api/v1/modules` (cached per person, set per request). Every door asks one helper module (`core/modules.py`): routes and pages (404), words (the edition's `word_on`, `command_shown`, `typed_shown`), menus and the sitemap (`domain:` tags, `requires: module:<id>`), the Admin strip, search and the type-ahead, the command line (*CRV is not available to you: ask your administrator*), Help, the Build home and static files (a module's files are not served while it is off, nor to a person whose lens does not use it; the Elements loader refuses a library of a module the page does not list). What a module brings to the console is its `drishti-console/plugins/<module>/plugin.yaml`. |
| **Configuration by module** | A module's packs, lakes, BI files, tables, report definitions and lenses sit in a folder named after it (`config/packs/<module>/`, `config/lakes/<module>/`, `config/rupaka/reports/<module>/`, `config/tables/<module>/`, `config/reports/<module>/`, `config/lenses/<module>/`), read only while it is on; its token scopes come with its jar (`META-INF/drishti/token-scopes.yaml`) and its Help with its console plugin. Editions are lenses: `config/lenses/<module>/<lens>.yaml` carries a lens's packs by module, Home, menus, Help and branding ([section 21.5](#215-what-a-modules-switch-removes-from-the-console-and-the-configuration)). |
| **Guarantee tests** | `AccessRegistryTest` (the decisions), the architecture rules; in the console `test_module_boundaries.py`. |

### 19.9 Related

The module boundaries: [section 21](#21-modules-the-boundary-between-the-core-and-a-module). The kernel, the module package, its loading and data binding, and distributions: [the kernel and modules document](#contents). The JavaScript libraries
modules contribute: the Drishti Elements design. The one database: [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md).

### 19.10 Row rules

A role may restrict **which records of a kind** its holders see, by the record's fields and the person's attributes. Row rules are declared
in the configured roles (`drishti.security.roles.<role>` in `config/application.yaml` or a pack's roles), beside `kinds` and `permissions`:

```yaml
drishti:
  security:
    roles:
      usd-curves:
        kinds: [ir-curve]
        edit: true
        rows:
          ir-curve: "CURRENCY = 'USD'"
      regional-analyst:
        kinds: [ir-curve]
        edit: true
        rows:
          ir-curve: "CURRENCY in $user.currencies"
        edit-systems: [SRC1]            # write-back only to the records of source SRC1
```

| Key | Meaning |
|---|---|
| `rows.<kind>` | A row predicate ([DATA_LAKE_GUIDE.md section 6.2](../guides/DATA_LAKE_GUIDE.md#62-shared-tables-where-set-and-map): `=`, `<>`, `in (...)`, `and`, `or`, `not`, `is null`; text quoted). `$user.<attribute>` is the person's attribute (`currencies`, `name`, `roles`, `email`, as the user directory gives them): a list after `in`, its one value otherwise; an attribute the person lacks matches nothing. A rule that cannot be read shows no record; the server log names it. |
| `edit-systems` | The sources whose records the role may change through write-back; absent or empty: every source. |

**Combining.** A person sees a record when any of their roles that opens the kind passes it; a role that opens the kind without a rule for
it opens every record of it; an administrator and a server with sign-in off see every record. A person may change a record of a source when
none of their roles lists `edit-systems`, or one of them lists that source.

**Where they apply.** A person whose rule shows them part of a kind's records has a **limited view** of it. These ways test every record against the
rule, and answer for a hidden record as for one that does not exist:

- the record's page (FORM) with its live updates, its panels and its explanation;
- search, with its CSV and JSON Lines, live search, and a command that names a record;
- the live tables behind lists and blotters (per request, on every row and every live change; the rule is part of the audience, so two people with
  different rules never share a filled set);
- an engine's answer (the engine host hands it the rule with the question).

**Every other way that shows or changes a record of the kind refuses** with a `403` that says so in words, the same for a record they may see, one they
may not and one that is not there: the raw document, history, comparison, impact, exports of a page, the Data page and Arrow Flight, the pivot over
the kind, calculations, alerts on a field, monitors, subscriptions, comments, shares, drafts, changes and their approval, questions to the AI about the page,
Studio and Designer previews of stored records, a model looked at as another role. What was set up earlier (an alert, a subscription, a change awaiting its turn) is asked again when it
runs. Where the kind is one of several, it is left out: suggestions, impact of another record (without a count), panels and linked records of
another kind's page, data loads, the values a search form offers (the form stays; values are typed). The record page leaves out what would refuse.

In code, `Entitlements.mayOpen` and `requireOpen` are closed for a limited view, so a new way refuses until it applies the rule; only a way that
applies it, or that names a kind and no record, asks `mayOpenKind` or `requireOpenKind`. `Access.requireOpen` of `drishti-api` is the closed
question. `RecordExitsTest` names the way of every route of the running server, and the way or test of every place that asks for the kind alone
(`limited-view-calls.tsv`); a route or a call that is in neither list fails the build.

**What row rules do not decide:**

- **Published tables and BI have their own rules.** A published table with a rule of `true` shows records that a kind's row rule hides; whoever
  publishes a table over a kind with row rules must give the table a rule. A person with a limited view sees **no rows** of a published table
  or dataset that has no rule of its own over the kind (a pack's generated datasets have none), the same on every path: Core panels
  (`source: { table }`), the pivot, Sutras, GenUI code panels, BI and SQL. A table meant for every reader of the kind declares
  `rows: open` ([TABLES_AND_MODELS.md section 7](../guides/rupaka/TABLES_AND_MODELS.md)); the editor's checks and the catalogue check warn of a
  table over a kind with neither rules nor `rows: open`, so the author and the approver, an administrator and a module release see it before it
  is published. A person with a limited view cannot read a dataset they wrote themself. In code, `TableAccess` closes such a table for a
  reader whose `ModelAnswers.Reader.limited` names its root kind, and `DatasetService.reads` opens a BI table only for rules or `rows: open`.
- **Another kind made from the records** (a derived kind, a module's figures on a page) is a kind of its own: give it a rule too.
- **What is already open keeps its rule.** A rule that comes, changes or goes with a pack while the server runs holds for every new request at once;
  a live page, table or pivot that is open keeps the rule it was opened with for as long as it stays open. There is no time limit: it ends when the reader
  closes it, the connection drops or the server stops. If a tighter rule must hold for open pages at once, restart the server. A live pivot, a pivot's kept figures and a
  standing query are not read again from a new request once the person's view is limited.
- **A module answers for its own pages and figures.** A module that shows single records of a kind must ask the kind's row rule, or refuse a person
  who has one.
- **Every node of a cluster must hold the same role settings.** The node that is asked applies the rule; nothing checks that the others agree. While a
  changed pack is copied from node to node, each node answers by the pack it has.
- **A site cannot yet** close a kind's records to a person and still let them calculate with them: a role that may use a kind in a calculation may
  open its records, unless a row rule limits them.

**Tests.** `RecordExitsTest` (every way a record leaves or is changed, over HTTP, for a rule, a mask and a closed kind), `RowRulesTest` (two people on one canonical kind, a role without a rule, edit rights per source, a rule that cannot
be read), `PackReloaderTest` and `NetRowRulesClusterTest` (a rule that comes, changes and goes with its pack, on one server and on the nodes of a cluster), `LiveIsolationTest` (a reader's row scope on shared sets), `SourceRoutingTest` (write-back to the record's own source).

## 20. Drishti distributions

The distribution file of
[KERNEL_AND_MODULES.md section 6](#6-the-distribution-file-white-label). One kernel build, one console build; each
distribution is a distribution file plus the modules it picks. A distribution that lists no module proves the kernel carries no domain content.

A distribution loads only the modules it carries and requires: a page of a module the distribution lacks answers a plain "Not part of this distribution" page,
and the Elements gallery asks only for the libraries of modules that are on. The platform's own engines (FORM search, mnemonics, [live results](../guides/USER_GUIDE.md)) serve every distribution.

### 20.1 The shipped distributions at a glance

| Id | Modules | Lenses offered (default) | Theme |
|---|---|---|---|
| `drishti.all` | every module the kernel has | world, market (none: the full product's Home) | terminal tokens, dark, comfortable |
| `drishti.finance` | `external_data`, `news_and_events`, `market_data`, `reference_data` | markets, world (markets) | light, comfortable |
| `drishti.public-sector` | `external_data`, `news_and_events` | world, publicsector (world) | light, comfortable |
| `drishti.kernel` | none | none | light, comfortable |

The kernel in every one: lakes and connectors, bindings, Rachana, Pivot and BI, Sutras, forms, data loads and the Inbox, Health,
Admin, Help, AI, Drishti Elements, the cluster. The files are in `config/distributions/`.

### 20.2 Drishti Finance (investment, research and economics)

For investment and research analysts, economists, portfolio and fund analysts: "What are these companies, funds and economies doing, and what moves them?"

**Functions (commands):**

| Area | Commands | Module |
|---|---|---|
| Companies | USEQ, USEQS, SIC, FACT, FILING, EDGAR, HLD, PXH, IDX, ETF | external_data |
| Funds | FUND, FUNDS, FND, HELD, TOP, TRACK, TRK, VIEW | external_data |
| Economies | WRLD, ECON, MACRO, FCST, FISC, LABR, ELEC, SOCI, REGN, REGE, JUR, OFFC, PARTY, ECG | external_data |
| Central banks and statistics | CBANK, CBNK, CBSER, SER, NSTAT, STCAN, OECD, OECDS, OECDP, MEAS, WDI, WDIS, WDEV, IND | external_data |
| News and events | NEWS, NWMK, QUOTE, TOPIC, CO, ONEWS, PRESS, PREL, LIST, GDELT, GDLT | news_and_events |
| Market data | MKT, CRV, IRV, FX, FXF, FXV, EQ, EQV, EQX, CMD, CMDC, CMDV, INF, INFC, BND, CDS, REPO, DIV, CORR, CPV, FIX | market_data |

**Screens:** Home "Markets and economy" (indices, movers, central-bank decisions, news); company and fund pages; the world map and
country pages; series charts; Pivot and BI over fundamentals and series; Admin → External data (the refresh scripts).

**Backend:** the `external_data` and `news_and_events` modules (content modules: packs, kinds, Sutras, pages; [21.6](#216-the-content-modules-reference_data-external_data-and-news_and_events)), the public-data refresh scripts, the memory lake for news, Flight for data out.

**Cautions:** IMF data and US equity prices stay internal-only (`features: { internal-only-data: off }`).

### 20.3 What is shared, and what is not

- **One kernel build and one console build.** A distribution never forks code: it is a file (brand, theme, lenses, Home, menus, docs,
  features, default bindings, demo) plus the modules it lists.
- **Help per distribution:** each shows only its modules' guides and tutorials, titled "Drishti Finance Help" etc.; kernel guides in all.
- **Commands not in a distribution's modules do not exist there** (not greyed out): they are not in the command bar, menus, Help or AI.
- **Several distributions on one estate:** one kernel cluster with the modules of all placed, and one console per distribution
 , each showing the intersection of its distribution and the kernels' modules. Or separate stacks; the file decides.

### 20.4 Drishti All

`drishti.all`: **every module, every lens, every engine**, the neutral Drishti brand. It is:

- **the default when no distribution file is given**, so installs and habits keep working unchanged;
- **the developer and QA distribution**: the drill, the page walk and the tutorials run on it, so one run covers every module;
- **the demo switcher**: one stack where the lens picker moves between the lenses.

It is not a product to sell (too broad for any one user community), so customer installs pick a narrower distribution. Every module is packed and installed; the
distribution files decide who sees which.

### 20.5 Starting a particular distribution

The distribution is chosen **at start, by one argument or one setting**; nothing else changes.

| How | Command |
|---|---|
| One node, Linux and macOS | `python tools/drishti.py start all --distribution finance` (or `public-sector`, `kernel`, `all`) |
| One node, Windows | `py -3.13 tools\drishti.py start all --distribution finance` |
| A cluster | `python tools/drishti.py start cluster --cluster deploy/stack/stack.yaml` with `distribution: finance` in the stack file (per console, so one cluster can serve a console of each distribution) |
| Any start, by setting | `DRISHTI_DISTRIBUTION=finance` or `drishti.distribution: finance` in `config/drishti.yaml`; a path instead of a name loads a custom distribution file |

`python tools/drishti.py status` and Admin → White label show the running distribution; Health says which modules it asked for and which loaded. A short
name maps to `config/distributions/drishti.<name>.yaml`; a site may add its own file there (its own brand) without touching the shipped ones.

### 20.6 Rules of the distributions

1. **Commands of a module the distribution leaves out do not exist there.**
2. **Shared modules are listed by every distribution that wants them** (`market_data` is in `drishti.finance` and `drishti.all`).
3. **One console per distribution over one cluster**, from one stack file.
4. **Drishti All is the default** when no distribution is named.

### 20.7 How it works

**The files.** `config/distributions/drishti.all.yaml`, `drishti.finance.yaml`, `drishti.kernel.yaml` and `drishti.public-sector.yaml`, and
`config/distributions/kernel.yaml`, the kernel's own packs, words and menus. A site adds its own file beside them (or anywhere, named by
path). What each module holds is read from **its own manifest**, never from a hand list: every module's `modules/<id>/module.yaml`
(one layout for all, [KERNEL_AND_MODULES.md section 8.10](#810-the-one-module-layout)), the `.dmod` manifest (`packs.list`, `functions`,
`compute.engines`, `console.menus`, `docs.domains`, `requires`). The modules are the ones the server booted from its modules folder
(`drishti.modules.home`, `DRISHTI_MODULES_HOME`; default `./modules`). A listed module brings the modules it requires (market_data brings
reference_data); a listed module the server did not boot stops the start, naming it (`required: true` only fixes a module, section 3.3). A module with code (market_data)
keeps its manifest at the same place, its Maven projects under `modules/<id>/java/`. The console reads
none of these files: it draws the server's installation answer (`GET /api/v1/console/bootstrap`, the compiled distribution and every
module with its menus), asked again when `/public/about`'s `stamps.installation` changes. A file may name the kernel's packs it takes
(`kernel-packs:`; a distribution of no packs loads none, not the default list).

**The content modules.** Four `.dmod`s, each a folder in the `.dmod` layout (`module.yaml`, `console/plugin.yaml` with a Sutra page per
function under `/m/<id>/`, `docs/` with a README, Help section, guides and tutorial, `data/needs.yaml`) plus `content.yaml`, the
repository content the packer brings in when it packs (the packs without their connector templates, the lens, the tutorial), so
every file keeps one home. `python3 tools/drishti.py module pack modules/<id>` writes `<id>-1.0.0.dmod`; `module verify --conformance` passes C1 to C18.

| Module | Packs | Lens | In |
|---|---|---|---|
| `market_data` | market-data (MKT, CRV, REPO, IRV, CPV, FIX, INF, INFC, FX, FXF, FXV, CDS, BND, EQ, EQX, DIV, EQV, CMD, CMDC, CMDV, CORR) | Market | Finance, All |
| `external_data` | world-economy, world-development, central-banks, national-statistics, oecd, funds, us-equities | World, Markets | Finance, Public sector, All |
| `news_and_events` | news-and-markets, official-news, gdelt-events | World | Finance, Public sector, All |

The IMF figures stay out of the `external_data` package (world-economy's samples are left out); US equity prices stay internal-only and off.

**Choosing one.** `--distribution <name|path>` (the server's `--distribution=` argument, the console's `--distribution=` setting, every
`bin/` start script), else `DRISHTI_DISTRIBUTION`, else `drishti.distribution` in the server's configuration (`distribution:` in the
console's). Nothing named: Drishti All, and a server with no `config/distributions` folder behaves as Drishti All too. A named
file that does not exist stops the start with the list of names. A console that names its own distribution (a Finance console over a
Drishti All cluster) asks the server for it (`GET /api/v1/console/bootstrap?distribution=finance`): the server compiles it from its own
files, and refuses (`409`) a name that is not one of its distributions; the console reads no distribution file.

**One reader.** The kernel (drishti-packs `Distributions`) reads the file and compiles it; the console draws what the server compiled
(the `distribution` of the installation's answer: the filter, the brand, the settings layers, each offered lens's arrangement):

| From the file | On the kernel | On the console |
|---|---|---|
| `brand` | `drishti.branding.*` (the About answer, messages) | `ui.product`, `ui.tagline`, `ui.copyright`, `ui.owner`, `ui.notice`, `ui.logo`, `ui.favicon` |
| `theme` | | the default theme (`tokens`), mode and density; each person's own choice still wins |
| `modules` | the packs to load (kernel's and its modules'); the engines of the modules it leaves out are *not installed* | the visibility filter below |
| `lenses` | `drishti.lenses` (the lenses a person may open; a lens changes nothing the server answers) | the same; `lenses.default` is everyone's starting workspace; a lens arranges, never hides |
| `features` | each feature's server keys, through `kernel.yaml`'s `features:` (an engine: off only) | each feature's console keys, the same way |
| `menus`, `home` | | the top menus, the command line's placeholder, Home's cards |
| `docs` | | Help's title ("Drishti Finance Help") |

**The three layers of switches.** The distribution says what exists; a module's switch whether it is on at this site (an entry of the switch ledger for the whole cluster, Admin → Modules; [SWITCHES.md](SWITCHES.md)); an engine's switch whether its compute runs on this server (a ledger entry, [SWITCHES.md](SWITCHES.md)).
A distribution's `features:` presets the settings `kernel.yaml`'s `features:` maps (the one list: the feature, its server keys, its
console keys); it presets an engine off when its module is not in it, never on (that engine does not exist there: it shows *not installed*). A **lens** (`config/lenses/<module>/<lens>.yaml`) is a
workspace: it arranges Home and the menus for a role and never hides anything.

**The visibility filter.** A distribution other than All is a filter: the commands of the kernel's packs (each pack's mnemonics and
code) and of its modules (each manifest's `functions:`, the one list), the command words of the modules it leaves out switched off (for example, a distribution without `news_and_events` has no NEWS or QUOTE), its menus, and Help kept to the kernel's guides plus its modules' (by the guide's domain or engine; a pack's guide by its
pack). What it leaves out does not exist there: not on the command line, the type-ahead, FUNC, menus, Home, Help or the catalogue the AI
reads. A command of another module typed anyway answers `DRS-4023 NEWS is not in <distribution>`; its pages answer 404.

**A console of its own.** A console started with `--distribution` keeps it whatever the server runs, so one Drishti All cluster serves a
Drishti All console on 17480 and a Drishti Finance console on 17481. A console started without one follows the server's (learned from
its about answer).

**Menus from the modules.** A module's top menus are in its manifest (`console.menus`, in the console sitemap's form; a menu of
another module's id adds its columns, as external_data does to market_data's Markets); `drishti-console/config/sitemap.yaml`
keeps only the kernel's pages. A module's menu is in the top bar only while the module is active: in the running distribution, installed,
loaded and on at this site; it goes and comes back at the next page when that changes.

**Keys that are not read.** `drishti.edition` (`DRISHTI_EDITION`: a lens file is never an instance's filter), and a site's
`drishti.branding.*`, `DRISHTI_PRODUCT`, `ui.product`, `ui.tagline`, `ui.copyright`, `ui.owner`, `ui.notice` (the file's `brand:`
decides). Health names each one a site still sets.

**Health and Admin.** Admin → Health shows the console's and the server's distribution, which of its modules loaded ("loaded", "off",
"not installed": a listed module whose package is not deployed) and the deprecation notes; `GET /api/v1/health` carries the same under
`distribution`. Admin → White label shows every distribution file side by side (mock-up A): brand, theme, modules (loaded here or not),
lenses, menus, Home cards, Help title and how to start it, the running one first. It is read only: a distribution changes in its file
and takes effect at the next start.

**Starting** a distribution is section 20.5.

**Modules shipped with the server.** The server jar is the kernel and holds no module. The first-party packages (`modules/<id>-1.0.0.dmod`: `market_data-`, `external_data-`, `news_and_events-`, `reference_data-`) and `first-party.yaml` sit beside it in the
modules folder, made by `python tools/drishti.py build modules` (Maven's `packaging/dist` packs those with Java; each is put through the
eighteen checks there). At start the server installs each one that is not installed or was rebuilt (`drishti.modules.shipped`, default true); one an administrator removed or switched
off stays so. The default placement for first-party modules puts every part on every node unless `config/placement.yaml` names the
module. The access registry reads these manifests (installed when its manifest is among the modules the server booted), so their packs and functions are the
modules'. A module's code is not on the kernel's class path.

Packs load from `config/packs` and from the modules that are on (section 18.4); a distribution ships its own logos and favicons, and a brand without them draws none.

### 20.8 Drishti Public Sector

`drishti.public-sector` (`--distribution public-sector`, `config/distributions/drishti.public-sector.yaml`) is the distribution for economies, governments
and their statistics: product name *Drishti Public Sector*, the modules `external_data` and `news_and_events` both required, the lenses World and Public
sector (World the default), and Home cards for `ECON CAN`, `WDI WDI-CAN`, `CBANK CBANK-BOC` and `NEWS rates`. Like every distribution it starts with `start all --distribution public-sector`, or `distribution: public-sector`
for a console of a stack file ([20.5](#205-starting-a-particular-distribution)). The IMF-derived data stays internal-only in it as in the others
(`features: { internal-only-data: off }`), so it is for internal demonstrations until the licence is settled. `drishti.finance` requires
`external_data`, `news_and_events`, `market_data` and `reference_data` (lenses Markets and World, Markets the default).

## 21. Modules: the boundary between the core and a module

The core knows no industry: each domain is a set of modules owning its compute, services and API, console screens and assets, Help,
tutorials and packs; what a person sees follows role and lens, and licences name modules. This part is the two sides, the layout, the
dependency rules, the seams where the core meets a module and what a module's switch removes. The native libraries' module, which every
module shares, is [DRISHTI_NATIVE](ARCHITECTURE.md#25-drishti-native-native-maths-behind-abstractions-with-java-fallbacks). A module with its own
engines and screens documents them in that application's own guides.

### 21.1 The two sides

| Side | What belongs | How to tell |
|---|---|---|
| **Core** | everything generic: entities, packs and the pack loader, Sutras and Rachana, Pivot, BI, tables and models, lakes, loaders and the data inbox, connectors, search, Explain, approvals and changes, collaboration, security, the cluster, Flight, AI, the console shell, the generic compute (Python workers, the vector store) | no module's name appears in it |
| **Modules with code** | a module's compute, services and API, its console screens and assets | `modules/<id>/java/`; the market_data module's server part is `com.ash.drishtiplatform.framework.marketdata` |
| **Content modules** (no code of their own: `reference_data`, `external_data`, `news_and_events`) | the packs of public and reference data and the lenses | see [21.6](#216-the-content-modules-reference_data-external_data-and-news_and_events) |

### 21.2 The layout

| Module | Holds | Depends on |
|---|---|---|
| `drishti-registry` | the access registry ([the access model](#19-the-access-model-licence-module-lens-function-permission)): `AccessRegistry`, `EmbeddedAccessRegistry`, `AccessStore`, `YamlAccessStore`; plain Java | Jackson only |
| `drishti-compute` | the generic compute of section 2.1 | core modules |
| `drishti-server` | the core server: every generic package, the SPIs the modules fill (section 2.3), `server.modules` (the registry in the server, `@ConditionalOnModule`, the module gate, the module switch over REST, `/api/v1/admin/modules`) and the core lenses | core modules |
| a module's service (`modules/<id>/java/<id>-service`) | its services, storage and Spring wiring (`@ConditionalOnModule("<id>")`); its manifest and lenses | `drishti-server` |
| `config/packs/*/pack.yaml`, `modules/*/packs/*/pack.yaml` | each pack names its `domain:` | |
| `docs/tutorials`, `docs/guides` | Help groups them by module | |

Every module has the one folder layout of [section 8.10](#810-the-one-module-layout): `modules/<module>/` holds its `.dmod` content at the
top (`module.yaml`, `packs/`, `console/`, `data/`, `docs/` ...) and, only with code, its Maven projects under `java/` with the aggregating
`pom.xml`. The core pack keeps the calendar and generic entities; the organisation entities (book, desk, trader, counterparty, legal entity) are `reference_data`'s.

### 21.3 The dependency rules

Rules 1 to 3 are enforced on the Java side by `ArchitectureRulesTest` (drishti-it) and the console import guard, and rule 4 by a string check:

1. **The core never imports a module**: no class outside `com.ash.drishtiplatform.framework.<module>..` depends on one inside it; no core template includes a module's template.
2. **Modules never import each other**: their package roots are disjoint.
3. **Modules reach the core only through its SPIs** (section 2.3) and public services; a module may use anything public of the core.
4. **Strings count too**: the core names no domain word, engine id, source name or path in code (a static check over the core's
   sources, `tools/domain_strings.py`, with an allow list that starts empty).

### 21.4 The seams between the core and a module

Where the core would otherwise name a module's code, it asks an interface a module fills. Java seams (J) and console seams (C):

| # | Core side | Interface a module fills |
|---|---|---|
| J1 | `server.pivot.PivotConfiguration` | `PivotSourceProvider`: the pivot engine asks every one before the tabular provider |
| J2 | `server.caches.CachesConfiguration` | `CacheGroup`, joined in `@Order` |
| J3 | `server.capacity.CapacityController`, `CapacityLive` | `CapacityFigures` (its key, figures and planner inputs) |
| J4 | `server.api.HealthController` | `HealthFigures` |
| J5 | `packs.edition.Edition.WORDS` | the core holds its own words; a module declares its functions in its manifest |
| C1 | `core/app.py` | `drishti-console/plugins/<module>/plugin.yaml` lists the module's routers, the files that register its hooks and its other code; a module's routes answer 404 while it is off |
| C2 | `routes/terminal_routes.py` | `plugins.command(fn, needs=words)` and `plugins.retired(fn)`; the terminal asks `plugins.redirect` and `plugins.retired_link` |
| C3 | `core/search.py` | `plugins.type_ahead(pattern, fn, needs)` and `plugins.hints(...)` |
| C4 | `routes/admin_routes.py` | `core/workbook_stream.py` `stream(...)`, the one workbook streamer |
| C5 | `routes/edition_routes.py` | `plugins.landing_rule(fn)`; a lens opens a Home ([ROLE_HOME_SUTRAS.md](ROLE_HOME_SUTRAS.md)) |

No core module imports a module's code: in Java `ArchitectureRulesTest`, in the console `tests/test_module_boundaries.py` (no core module
imports a module's code, no core template includes a module's template or names its static files, no core script or style names a
module's file).

### 21.5 What a module's switch removes from the console and the configuration

- **The console asks the server** and nothing else. The public about answer lists the `modules` loaded at the server's start;
  `GET /api/v1/modules`, as the person, answers the modules loaded and not (with why), the lenses open to them and `functions.off`: every
  function they may not use, each with its module and the words to say. The
  console caches it per person (`ui.user_cache_seconds`) and sets it per request.
- **Every door asks** `core/modules.py`: routes (`core/edition_gate.py`: a module's pages and APIs 404), words, menus and the Admin strip
  (sitemap `domain:` tags, `requires: module:<id>`), search and the type-ahead, the command line, Help, the Build home, keys and static
  files.
- **Static assets by module and lens**: a module's file is served only while the module is on for the person and, when they work in a lens,
  only when that lens uses the module. The Elements manifest carries each library's `module`, and the loader refuses a library of a module
  the page does not list.
- **Each module's console part** is `drishti-console/plugins/<module>/plugin.yaml` (`routers`, `registers`, `code`, `engines`, `words`,
  `paths`, `templates`, `assets`, `screens`).
- **The engine catalogue by module**: a module's engines are entries of its own `META-INF/drishti/engines.yaml`, read before the core's
  `engines/catalogue.yaml` and absent when the module is not installed.
- **Strings count too**: `tools/domain_strings.py` counts domain names in the core's code against `tools/domain_strings_allowed.yaml`, which
  only shrinks.
- **Token scopes** are the module's: `META-INF/drishti/token-scopes.yaml` in its jar, merged by `ModuleTokenScopes` only while the module is on.
- **Packs by domain**: a packs root holds packs directly or one level down in domain folders (`com.ash.drishtiplatform.framework.common.support.PackFolders`); a pack's
  `domain:` names its folder; where a pack is found is [section 18](#18-configuration-resolution-packs-connectors-bindings-and-inbox-rules).
- **Configuration by module**: a content folder holds a module's files one level down and a folder named after a module is read only while
  the module is on (`server.modules.DomainFolders`): `config/lakes/<module>/`, `config/reports/<module>/`, `config/tables/<module>/`.
  With a module off, BI lists none of its reports, tables or models.
- **Lenses**: a lens file is `config/lenses/<module>/<lens>.yaml` (the server's `drishti.lenses-dir`, default `<config>/lenses`) or `modules/<id>/lenses/`; the feature
  presets are `config/distributions/kernel.yaml` `features:`. The registry's lens carries its Home cards and chips (`cards:`, `chips:` in
  its module's `META-INF/drishti/lenses.yaml`), each shown only while its function is on ([LENSES.md](LENSES.md)).
- **Tests**: `test_module_boundaries.py` (no core file names a module).

### 21.6 The content modules: reference_data, external_data and news_and_events

Three content modules (no code of their own) carry the data every domain reads; `market_data` is the fourth module (it has a small server part). A **pack is the switch** (Admin → Packs); the **module is the
delivery and licensing unit**, with a licence feature of its own name. Lake folders and table names do not follow a module or a pack
([DATA_LAKE_GUIDE.md section 2.2.1](../guides/DATA_LAKE_GUIDE.md#221-tables-by-symbolic-name-where-a-name-is)).

| Module | Packs (every pack on by default) | What it brings | Needs |
|---|---|---|---|
| `reference_data` | `core`, `gleif` | the parties and organisation every domain builds on (counterparty, counterparty-group, issuer, ccp, book, desk, trader, calendar, clearing-account) and the GLEIF legal entities (LEI): commands `CORE`, `CPTY`, `GRP`, `ISS`, `CCP`, `LE`, `BOOK`, `DESK`, `TRDR`, `CAL`, `CLR`, `GLEIF`, `LEI*` | |
| `external_data` | `world-economy`, `world-development`, `national-statistics`, `oecd`, `central-banks`, `funds`, `us-equities` | public data of the world: economies and forecasts, governments and elections, development indicators, central banks, national statistics, the OECD, US listed companies (SEC EDGAR) and the largest US funds and ETFs; the World and Markets lenses; the Economies and Companies menus | `reference_data` (optional) |
| `news_and_events` | `news-and-markets`, `official-news`, `gdelt-events` | news and quotes by topic, official press releases, GDELT world events; the News and Quotes menu entries | `market_data` (optional) |

`market_data` requires `reference_data`: the counterparties, books and desks it reads are its packs, so a distribution that
offers it lists it. Each pack is filled by its own refresh script (Help → External data); the IMF-derived figures of `world-economy` stay internal-only
(the module's `content.yaml` lists the restricted sample files; the package carries none of them). Switching a module off removes its
lenses, menus, functions, Help pages and Sutras; switching one pack off removes that pack's only
([ADMIN_GUIDE.md section 29.3](../guides/ADMIN_GUIDE.md#293-admin--packs-switching-a-pack-off-for-everyone)).

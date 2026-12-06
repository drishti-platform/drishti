<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# How Drishti fits together

Drishti is a platform for any domain: live, explainable analytics on the data you already have, with screens written in one grammar
(Rachana, drawn by Elements) and everything specific to a field brought by a module (reference, external, news and market data are the
modules that ship). A short tour for someone new to it: an architect, a developer, an administrator. One idea per section, one picture per
idea, one small real example each. The long references are linked at the end; this page only shows how the pieces connect.
Also as a [PDF](HOW_IT_FITS.pdf).

## The house

![The street: the Drishti Finance, Drishti Public Sector and Drishti All houses (distributions) stand side by side on one long foundation, the kernel, whose utilities are lakes and connectors (water), compute engines (power), Rachana and BI (common language and tools), security and the cluster. Rooms are modules; market data is the same room in Finance and All. Each house has one front door, its console, with Health by the door; pipes from the foundation are data bindings. A new room, a .dmod package, slides in like a Linux driver](docs/how-it-fits/house-street.svg)

Think of Drishti as a street of houses built on one foundation:

| In the house | In Drishti |
|---|---|
| **the foundation and its utilities** (water, power, a common language, locks, the estate's grid) | **the kernel**: lakes and connectors, compute engines, Rachana and BI, security, the cluster |
| **a house** | **a distribution** (Drishti Finance, Drishti Public Sector; Drishti All is the show home with every room) |
| **a room** | **a module** (external data, news and events, reference data); **market data** is one room shared by every house that needs it |
| **the front door** | **the console**, one per house |
| **a shelf** | **a workspace** (a lens): it arranges the books, never locks them; one book can stand on two shelves |
| **a book** | **a screen** (a page, a dashboard, a Sutra) |
| **a pipe** | **a data binding**: which connector brings each kind of data into the rooms |
| **the buildings on the estate** | **placement**: which nodes of the cluster run which part of a module |
| **a renovation with a permit** | **a deploy**: planned, approved by a second administrator, then done on every placed node together |
| **the manager's office** | **Admin** |
| **the dashboard by the door** | **Health** |
| **the keys** | **access rights** (who may enter which room and read which book) |

**The rule: every function has one room, every room one door, every setting one switch on one wall.** A command word belongs to
exactly one module; the module is reached through one console; each setting is switched in one place (its file and its Admin page),
never in two.

**The Linux parallel.** The same idea in software everyone knows:

| Drishti | Linux (and Tomcat) |
|---|---|
| the kernel | the Linux kernel |
| a module (`.dmod`) | a driver (`.ko`), built apart and checked against the kernel it loads into |
| a first-party module | an in-tree driver, shipped with the kernel's own source |
| a third-party module | an out-of-tree driver |
| a distribution | a distro: one kernel, a chosen set of packages, its own name |
| the `modules/` drop-in folder | Tomcat's `webapps/`: drop a package in and it deploys |
| the console | the desktop you sign in to |

## Contents

1. [The three building blocks](#1-the-three-building-blocks)
2. [A request's journey](#2-a-requests-journey)
3. [Modules](#3-modules)
4. [Data: bindings](#4-data-bindings)
5. [Where things run: placement](#5-where-things-run-placement)
6. [A module's life](#6-a-modules-life)
7. [Distributions (white label)](#7-distributions-white-label)
8. [The files and how they relate](#8-the-files-and-how-they-relate)
9. [Where to read more](#9-where-to-read-more)

## 1. The three building blocks

![The three building blocks: people use a console; the console calls one or many kernel nodes as the person; modules plug a console part into the console and a server part into the kernel; the kernel reads the site's lakes and sources through bindings and connectors](docs/how-it-fits/building-blocks.svg)

| Block | In one line | What it holds |
|---|---|---|
| **The kernel** | the server (Java 21, Spring Boot); one node or a cluster of many | connectors and lakes, data loads, Rachana (the one grammar), the pivot, BI and aggregation engines, Explain, the access registry, audit, the cluster (Drishti\*net) and placement; it runs the **server part** of each module |
| **The console** | the UI tier, in front of one kernel or a whole cluster | the shell (header, lenses, themes, Home, Help, search), Drishti Elements and the Sutra renderer, the BI and pivot screens, Admin; it shows the **console part** of each module under `/m/<id>/` |
| **Modules** | `.dmod` packages, built apart from both | an industry: packs, compute, functions (command words), lenses, pages, Help |

The kernel knows no industry: it has no idea what a country, a curve or a gene is. Modules bring that knowledge. The four that ship:

| Module | Brings |
|---|---|
| `reference-data` | parties, legal entities (GLEIF), books, desks, calendars: the shared base the other modules refer to |
| `market-data` | prices, curves, volatilities and FX; correlations and betas computed from them |
| `external-data` | economies, central banks, national statistics, the OECD, development indicators, US listed companies (SEC EDGAR), funds and ETFs |
| `news-and-events` | news, official press releases and the GDELT event stream |

A field of your own, or a whole application of one field, is another module (or several) built the same way; it is documented in its own repository.

**Example.** `WDI WDI-CAN <GO>` is typed into a console and answered by the `external-data` module running inside a kernel, from the
development indicators loaded into a lake.

## 2. A request's journey

![A request's journey in eight steps: the person types WDI WDI-CAN on the console; the console calls the kernel as the person; any node takes the call; placement forwards it to a node where external-data runs; the module checks access; the page asks for kinds, which bindings map to the development-store connector; the connector reads the worldlake Delta tables; the answer returns](docs/how-it-fits/request-journey.svg)

1. **Person → console.** An analyst types `WDI WDI-CAN <GO>` on the console.
2. **Console → kernel.** The console knows `WDI` belongs to external-data and is offered in this distribution and lens. It opens the page
   `/world-development/development-profile/WDI-CAN` and calls its kernel entry node **as that person** (the kernel decides what the person may
   see, never the console).
3. **Any node.** Any kernel node of the cluster may take the call; it need not be the one that serves it.
4. **Placement.** If external-data is not placed on this node, the call is **forwarded once** to a node where it is placed and up. The answer's
   `X-Drishti-Placement` header names the node that ran it. A node never serves a part it is not placed for.
5. **Module.** The kernel checks that the module is on, the function is on and the person may use it, and writes the audit line.
6. **Bindings.** The page asks for a **kind** (`development-profile`), never for a database. The kernel's bindings say which connector serves it.
7. **Connector → lake.** The connector (`development-store`, a Delta connector) reads the table of the lake (`worldlake`).
8. **Answer.** The figures, with how each was calculated (Explain), go back the same way; the console draws them with Drishti Elements.

## 3. Modules

![Inside a .dmod: module.yaml, the META-INF/DMOD.MF hash list, java/ and lib/ jars, packs, data/needs.yaml, console/plugin.yaml and docs, never connectors or credentials. A module's classes are looked up in the JDK and the kernel's shared libraries first, then its own lib/, then the server's lib/ folder; every other kernel class is hidden](docs/how-it-fits/module-inside.svg)

**What a `.dmod` is.** A zip with a fixed layout that anyone can produce:

| Entry | Holds |
|---|---|
| `module.yaml` | the manifest: id, version, origin, the kernel range it needs, the modules it requires, the kinds it provides, its functions, engines, packs, API prefix, console plugin |
| `META-INF/DMOD.MF` | the SHA-256 of every file; one changed byte refuses the whole module |
| `java/` and `lib/` | the module's own jars, and the third-party jars it carries (listed under `java.lib`) |
| `packs/<pack>/` | its packs: `pack.yaml`, the contracts of its kinds, Sutras (screens in YAML), samples, guides |
| `data/needs.yaml` | the kinds it reads, which are required and which optional |
| `console/plugin.yaml` | its console part: pages, menus, command words, Home cards |
| `docs/` | its README, Help sections, guides and tutorials |

**What a `.dmod` never holds:** a connector, a host name, a URL of a data source, a user name or a password. The packer refuses them.

**Checked before anything runs.** The kernel verifies the hash list and the manifest and runs fourteen conformance checks (C1–C14: no kernel
internals, declared jars only, contracts for its kinds, nothing leaked after unloading, and the rest). A refused module is absent, never half
loaded.

**First-party and third-party.**

- A **first-party** module is the product's own (the four above). Its claim is **verified, never trusted**:
  the server jar carries `first-party.yaml`, the id and hash-list hash of each, and only a module that matches counts as first-party.
- Only a first-party module may carry a **kernel-internals allowance** (`kernel-internals:` in its manifest): a short list of kernel
  packages it may still reach, which only ever shrinks. A module with an allowance loads only on the **exact kernel build**
  it was packed for (*built for kernel X, this is Y: install the matching module*).
- A **third-party** module (a vendor's, or an application in its own repository) uses the public kernel API only and loads on any kernel inside its
  `kernel` range.

**Where a module's classes come from**, in this order:

1. **The JDK, the kernel API and the shared libraries** (Spring, Jackson, SLF4J, Arrow …): always asked first, never replaced by a module.
2. **The module's own jars** (`java/`, `lib/`): private to it, so two modules may carry two versions of one library.
3. **The server's `lib/ext/` folder** (`drishti.lib.path`, default `<home>/lib/ext`): jars the site adds for everyone (a JDBC driver, a connector plugin, a company library), kept on an upgrade; `<home>/lib` itself holds Drishti's own jar.

Every other kernel class is hidden from a module, except a verified first-party module's allowance.

**The Linux parallel, in detail** (the table is in [The house](#the-house)): the driver's `vermagic` here is the module's kernel range,
or the exact build for an allowance; the server's `lib/` folder is Tomcat's `lib/` (shared jars).

### Inside one house: rooms, shelves and books

![The cutaway: one house, Drishti Finance, in cross-section. Its rooms are modules (external data, news and events, market data); the external data room is opened to show shelves (workspaces) holding books (screens: the fund page, dashboards, forms, Sutras), one book on two shelves; the front door is the console with the keys (access rights) and Health beside it; Admin is the manager's office; pipes (bindings) run from the kernel's module interface up into the rooms; the kernel's layers are Rachana and BI, compute, security, lakes and connectors and the cluster; a deploy is a renovation with a four-eyes permit; and a panel gives the Linux parallel](docs/how-it-fits/house-cutaway.svg)

A module (a room) brings its **screens** (books): pages, dashboards, forms and Sutras, in its packs and its console part. A
**workspace** (a lens, a shelf) only arranges screens for one kind of person; it never owns or locks them, so the fund page stands on
the Markets shelf and the World shelf at once. A screen gets its data through the room's **bindings** (pipes) from the kernel, and the
person sees it only with the **keys**: the access rights checked on every call.

**Example.** `external-data-1.0.0.dmod` says `origin: first-party`, `requires: optional reference-data`, the functions `WRLD`, `ECON`, `WDI`, `CBNK`, `USEQ`, `FUND` and
others, and the packs `world-economy`, `world-development`, `central-banks`, `national-statistics`, `oecd`, `us-equities` and `funds`. A third-party
module says `origin: third-party` and brings its own readers, kinds and visuals.

## 4. Data: bindings

![How a kind finds its data: a module lists the kinds it needs; the kernel tries the site's binding in config/bindings.yaml, the distribution's default from a pack's routes, a lake that holds the kind by convention, the demo lake while demo is on, and otherwise marks it UNBOUND](docs/how-it-fits/bindings.svg)

A module says **what** data it needs (kinds); the site decides **where** it comes from. That decision is a **binding**, one per kind,
shared by every module that needs the kind, in `config/bindings.yaml`:

```yaml
format: 1
bindings:
  development-profile:
    read: [development-store]                 # a Delta connector on the worldlake lake (config/connectors/<name>.yaml), in read order
  fx-spot:
    read: [market-store-eu, market-store-us]  # two connectors
    union: true                               # rows from both: one store
    live: fx-kafka                            # live changes from a Kafka connector
  economy:
    write: { lake: worldlake, table: world.economy }   # where a produced kind is written
  ir-curve:
    demo: true                                # the demo lake's samples, on purpose
```

A binding names connectors and lakes only. Hosts, URLs and credentials stay in the connector files and the secret store, and no module
ever sees them.

**How a kind finds its data**, first hit wins:

| # | Source | State |
|---|---|---|
| 1 | the site's binding in `config/bindings.yaml` | `BOUND` |
| 2 | the distribution's default (a pack's `routes:`) | `BOUND` |
| 3 | a configured lake that holds the contract's `binding-hint` table | `AUTO` (confirm it) |
| 4 | the demo lake, only while demo is on | `DEMO` |
| 5 | nothing | `UNBOUND` |

A bound kind with no load inside its contract's cadence is `STALE`; one whose source breaks the contract is `MISMATCH` (treated as unbound);
a kind a module computes itself is `COMPUTED` and never bound.

**Gated functions explain themselves.** When a **required** kind is unbound, only the functions that need it switch off, and they say why:
the page is *World development needs data: development-profile is not bound* with links to Admin → Data bindings and Help, the API answers
`409 DRS-1035` with the need, the command line says the same words. The rest of the module keeps working. An optional kind that is
unbound only hides its features.

**Changing a binding**: Admin → Data bindings or the file; one administrator proposes, a second approves; it applies without a restart.

## 5. Where things run: placement

![Where things run: placement.yaml places the sample module's api part on nodes tagged web, its heavy compute part on one node tagged heavy, and its feeds on main and b with one owner; drishti-c holds nothing of it and forwards calls once to a placed node](docs/how-it-fits/placement.svg)

On a cluster, `config/placement.yaml` says which nodes run each **part** of a module. The module's manifest declares its parts and their
**resource class** (`light`, `heavy` with its memory, `feed`, `singleton`); the site decides where they go, by node name or by node tag
(`tags:` in `config/net/node.yaml`). A module that declares no parts has one, `api`, light.

```yaml
format: 1
modules:
  sample:
    parts:
      api:     { roles: [web] }                     # every node tagged web
      compute: { roles: [heavy], max-nodes: 1 }     # heavy: one node at most
      feeds:   { nodes: [drishti-main, drishti-b] } # one runner, elected among these two
```

- **Not listed, not run.** A third-party module or part that the file does not name runs nowhere (*not placed*). A first-party module the
  file does not name runs on every node, as it always has.
- **Singletons run once.** A `feed` or `singleton` part has exactly one owner: the first live placed node by name. When it stops, the next
  placed node takes over, never one outside the placement.
- **Heavy work does not spread by accident.** A heavy part over its `max-nodes`, or on every node without `allow-all: true`, is refused
  (`DRS-1030`).
- **Forwarding.** A node where a part is not placed forwards the call once, for the same person, to a placed node that is up. With none up,
  the call answers `503 DRS-1032` (*unavailable*, not *absent*: nothing saved is touched).
- **Changing it**: Admin → Cluster → Modules: one administrator plans, a second applies; every member takes it at once, without a restart.

On a single node (no cluster) every part runs on that node: a module the file does not name is placed there by default, and Health
notes *single node: placed here*.

## 6. A module's life

![A module's life: built with Maven or drishti.py module pack into a checked .dmod; deployed by uploading it once, planning, approval by a second administrator, then staging on every placed node before all activate together; a failure rolls every node back and an upgrade rolls node by node; on one node a .dmod dropped into the modules folder auto-deploys; a development folder loads unverified on a developer's own server; unloading keeps saved work](docs/how-it-fits/lifecycle.svg)

**Build, three ways, one packer.** The same packer and the same fourteen checks, reached from:

| Way | For | Command |
|---|---|---|
| Maven | a project made from the archetype `drishti-module-archetype` | `mvn verify` → `target/dmod/<id>-<version>.dmod` |
| The command line, any build | Gradle, Bazel, a script, a plain folder | `python3 tools/drishti.py module pack <folder>`, then `module verify --conformance` and `module inspect` |
| The command line | Linux, macOS and Windows with Java and Python only | `python3 tools/drishti.py module pack <folder>`, `module check`, `module inspect` |

**Install: a file and a restart.** Copy the `.dmod` into the modules folder beside the server's jar and restart the server: the boot verifies the
package (its hash list, the kernel range, the licence), unpacks it once and loads it. To upgrade, replace the file; to remove a module, take the file
out. A cluster does the same on each node, one node after another, while the others serve; nothing is uploaded, planned, applied or copied from one node
to another, and a module is never unloaded while the server runs.

**Development folders.** With `drishti.modules.dev` a developer's own server loads a module's build folder unpacked, unverified; Health marks
it *development (unverified)*. It is refused in a cluster and under the production profile.

**"Needs module X".** Switched off or not installed, a module's API answers `404 DRS-1025` and its pages say it is not available. Saved
Sutras, reports, dashboards, baskets, searches and alert rules that use it are **kept**, marked *needs module X*; the module back,
they work again.

## 7. Distributions (white label)

![One build, several products: one kernel build, one console build and the module packages make Drishti Finance, Drishti Public Sector, Drishti All and the bare kernel, each from one distribution file; two consoles, Finance on 17480 and Public Sector on 17481, can run over one cluster](docs/how-it-fits/distributions.svg)

A **distribution** is one file that turns the kernel into a product: its modules, brand, theme, lenses, menus, Home and Help. One kernel
build and one console build make all of them.

| Distribution | For | Modules | Start |
|---|---|---|---|
| **Drishti Finance** | investment and research analysts, economists | external-data, news-and-events, market-data, reference-data | `python tools/drishti.py start all --distribution finance` |
| **Drishti Public Sector** | public-sector analysts and economists | external-data, news-and-events | `python tools/drishti.py start all --distribution public-sector` |
| **Drishti Kernel** | a bare kernel to build an application on | none | `python tools/drishti.py start all --distribution kernel` |
| **Drishti All** | developers, QA, demos; the default | every module | `python tools/drishti.py start all` |

`config/distributions/drishti.<app>.yaml`, abridged:

```yaml
format: 1
distribution: drishti.finance
brand:
  product: Drishti Finance
  tagline: Companies, funds, markets and economies. One grammar.
theme: { tokens: light, mode: light, density: comfortable }
modules:
  - { id: external-data,   required: true }
  - { id: news-and-events, required: true }
  - { id: market-data,     required: true }
  - { id: reference-data,  required: true }
lenses:
  offered: [markets, world]
  default: markets
home:
  cards: [USEQ AAPL, FUND SPY, ECON CAN, NEWS rates]
docs: { title: Drishti Finance Help }
```

What a distribution leaves out **does not exist in it**: not on the command line, in menus, Home, Help or the catalogue the AI reads.
`WDI` typed in a distribution without external-data answers *DRS-4023 WDI is not in this distribution*.

- **Choosing one**: `--distribution <name|path>` on `tools/drishti.py start all`, `start server` and `start console`, else
  `DRISHTI_DISTRIBUTION`, else `drishti.distribution`. On Windows: `py -3.13 tools\drishti.py start all --distribution finance`.
- **Two consoles over one cluster**: a console started with its own distribution keeps it whatever the servers run. A stack file's
  `consoles:` list (`{ name: finance, port: 17480, distribution: finance }`, `{ name: public, port: 17481, distribution: public-sector }`) gives
  Drishti Finance and Drishti Public Sector side by side over the same kernels.
- **Your own brand**: copy a shipped file to a new `drishti.acme.yaml` beside it in `config/distributions`, change `distribution:`, `brand:`, `theme:`,
  `modules:`, `lenses:`, `menus:`, `home:` and `docs:`, and start with `--distribution acme`. A distribution names modules; it never
  contains code, connectors or credentials, and it cannot widen the licence. Admin → White label shows every distribution side by side.

## 8. The files and how they relate

![How the files relate: a distribution file lists module ids; each id is a .dmod whose module.yaml names its packs, contracts, data needs and console plugin, with DMOD.MF hashing every file and first-party.yaml verifying the product's own; active.yaml picks the version, config/modules switches it, engine files switch its engines, placement.yaml puts its parts on nodes from node.yaml; the kinds it needs are mapped by bindings.yaml to connectors, which point at lakes; application.yaml picks the distribution and the folders](docs/how-it-fits/files-map.svg)

### 8.1 Every file, in one table

Who writes it, when it is read, what it decides and where an administrator sees it.

| File | Written by | Read | Decides | Admin page |
|---|---|---|---|---|
| **Inside a `.dmod`** | | | | |
| `module.yaml` | the module author | at verification and load; by the distribution reader | id, version, origin, kernel range, required modules, kinds, functions, engines, packs, API prefix, parts, the allowance | Modules (detail), `module inspect` |
| `META-INF/DMOD.MF` | the packer | at every verification, on every node | the SHA-256 of every file in the package | Modules (verify report) |
| `content.yaml` | the module author | **at pack time only**, by the packer | which repository files (packs without their connector templates, lenses, tutorials) go into the package | none |
| `packs/<pack>/pack.yaml` | the module author | when packs load | the pack's kinds and Sutras; its `routes:` are the distribution's default bindings | Packs |
| `packs/<pack>/contracts/*.contract.yaml` | the module author | when packs load; at binding checks | a kind's fields, key, cadence and `binding-hint` | Data bindings (state) |
| `data/needs.yaml` | the module author | at load; at every binding resolution | the kinds the module needs, required or optional | Data bindings |
| `console/plugin.yaml` | the module author | by the console when the module is active | the module's pages, menus, command words, Home cards | Modules |
| **The product** | | | | |
| `first-party.yaml` (beside the packages in the modules folder) | the product build (`packaging/dist`) | at verification | which modules are the product's own (id + hash-list hash), so which may use an allowance | Health, `module inspect` (origin) |
| `config/distributions/drishti.<name>.yaml` | the product; a site for its own brand | at start, by the kernel and the console | brand, theme, modules, lenses, menus, Home, Help title | White label (read only) |
| `config/distributions/kernel.yaml` | the product | at start | the kernel's own packs, words and menus, in every distribution | White label |
| **The site** | | | | |
| `config/bindings.yaml` | the data administrator (four eyes) | at start, then re-read (`drishti.bindings.refresh-seconds`, 30) | which connectors or lake table serve each kind | Data bindings |
| `config/placement.yaml` | the cluster administrator (plan, then a second applies) | at start; at once on apply, on every member | which nodes run each part of each module | Cluster → Modules |
| `config/modules/<id>.yaml` | the administrator | at start | the module's on/off switch (`drishti.modules.<id>.enabled` wins over it) | Modules (switch off / on) |
| `config/connectors/*.yaml` | the data administrator; pack templates are the base layer, read in memory (the server writes no connector file) | watched; a change applies without a restart | a source: plugin, settings, lake; credentials only as secret references | Connectors |
| `config/lakes/*.yaml` | the data administrator | with the connectors that use the lake | a lake's format, root and tables | Lakes |
| `config/engines/*.yaml` | the product's defaults; the administrator | at start; the switch from the Admin page | each compute engine on or off, and its settings | Engines |
| `config/net/node.yaml` | the administrator of each node | watched | this node's name, real address, tags (the `roles:` placement matches) | Cluster → Files |
| `deploy/stack/stack.yaml` | the operator | by `tools/drishti.py start cluster` | the nodes to start, their ports and heaps, the consoles and each one's distribution | `tools/drishti.py status` |
| `application.yaml` and settings | the operator | at start | `drishti.distribution`; `drishti.modules.home` (the `.dmod` folder), `drishti.modules.dev`; `drishti.lib.path` (shared jars); `drishti.module.<id>.*` (a module's own settings) | Configuration (Help → Configuration) |

### 8.2 How they point at each other

- A **distribution** lists **module ids** → each id resolves to an installed **`.dmod`**, and the modules folder holds one version of it.
- **`first-party.yaml`** verifies the module's origin against its **`DMOD.MF`**, which hashes every file; only then may the
  **`module.yaml`** allowance be used.
- **`module.yaml`** names its **packs** (whose **contracts** define the kinds), its **`data/needs.yaml`** and its **`console/plugin.yaml`**.
- The kinds in **`needs.yaml`** are mapped by **`bindings.yaml`** to **connectors** (or, unbound, by a pack's `routes:` default), and each
  connector names its **lake**.
- **`placement.yaml`** names the **parts** declared in `module.yaml` and puts them on **nodes** known by their **`node.yaml`** names and
  tags (in a local cluster, the **stack file** creates those nodes).
- **`config/modules/<id>.yaml`** switches the module, and **`config/engines/*.yaml`** switches each engine it declares.
- **`application.yaml`** chooses the distribution and the folders everything else is found in.

### 8.3 One trace: `WDI WDI-CAN` in Drishti Public Sector

Every file the request touches, from start to answer:

| # | File | What it contributes |
|---|---|---|
| 1 | `deploy/stack/stack.yaml` or `tools/drishti.py start all --distribution public-sector` | starts the server and a console with the distribution `public-sector` |
| 2 | `config/distributions/drishti.public-sector.yaml` (+ `kernel.yaml`) | brand *Drishti Public Sector*, modules `external-data` and `news-and-events`, the World lens |
| 3 | `<home>/modules/external-data-1.0.0.dmod` | the package the modules folder holds; the server makes its module host from the packages at every start |
| 4 | `META-INF/DMOD.MF` + `first-party.yaml` | the package is intact and is the product's own |
| 5 | `config/modules/external-data.yaml` | `enabled: true` |
| 6 | external-data's `module.yaml` | function `WDI`; the pack `world-development` |
| 7 | external-data's `console/plugin.yaml` | the console's `wdi` page (path `/world-development/development-profile/{id}`, function `WDI`) |
| 8 | external-data's `data/needs.yaml` | the kinds it reads, among them `development-profile` |
| 9 | `packs/world-development/contracts/development-profile.contract.yaml` | the kind's key, cadence and `binding-hint` |
| 10 | `config/bindings.yaml`, else the pack's `routes:` | `development-profile` → the connector `development-store` |
| 11 | the pack's `connectors:` template, read in memory (no file is written; `config/connectors/development-store.yaml` would override it) | plugin `delta`, lake `worldlake` |
| 12 | `config/lakes/worldlake.yaml` | format `delta`, root `<data folder>/delta/worldlake`, the tables |
| 13 | `config/placement.yaml` | external-data is first-party: not named, so it runs on every node; named, only where placed (others forward) |

The answer goes back through the kernel to the console, which draws it; Explain on any figure shows how it was calculated.

### 8.4 Configuration map: one switch, one home

Every setting has one home, and every switch one job. When two places seem to say the same thing, the one on the left decides what
exists and the next ones only narrow it.

| Question | The one home | Not here |
|---|---|---|
| What exists in this product? (modules, their packs, commands, menus, Help, engines; the brand; the feature presets) | the **distribution**: `config/distributions/drishti.<name>.yaml`; the feature switches each preset sets: `config/distributions/kernel.yaml` `features:` | a lens; the console's settings |
| Is a module on at this site? | the **module switch**: `config/modules/<id>.yaml` (`drishti.modules.<id>.enabled`), Admin → Modules | the distribution (it only lists the module) |
| Does a compute engine run on this server? | the **engine switch**: `config/engines/<id>.yaml`, Admin → Engines | the distribution (it can only say off: the engine's module is not in it) |
| A module's commands and menus | its **manifest**: `module.yaml` `functions:` and `console.menus` (drawn only while the module is active) | the console's sitemap (`drishti-console/config/sitemap.yaml` holds the kernel's pages only) |
| How a role's screens are arranged (starting Home, menu order, default screens) | a **lens**: `config/lenses/<module>/<lens>.yaml`, a workspace that never hides anything | anything that decides what exists |
| Who may read what | roles, entitlements and masks (Admin → Roles, Access) | lenses, distributions |

## 9. Where to read more

| To understand | Read |
|---|---|
| the full design of the kernel, modules, loading, data needs, placement and the distribution file | [KERNEL_AND_MODULES.md](docs/architecture/KERNEL_AND_MODULES.md) |
| each distribution, what is shared, and how to start it | [DISTRIBUTIONS.md](docs/architecture/KERNEL_AND_MODULES.md) |
| building a module: the SDK, the archetype, the three ways to pack, a module step by step | [DEVELOPER_GUIDE.md section 1.6](docs/guides/DEVELOPER_GUIDE.md#16-the-module-sdk) |
| modules on or off, the `modules/` and `lib/` folders, data bindings, white label, Admin → Modules | [ADMIN_GUIDE.md section 22](docs/guides/ADMIN_GUIDE.md#22-modules-on-or-off) to [section 25](docs/guides/ADMIN_GUIDE.md#25-modules) |
| several servers as one, placement and installing across a cluster | [CLUSTER_GUIDE.md section 1.9](docs/guides/CLUSTER_GUIDE.md#19-module-placement) and [1.10](docs/guides/CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster) |
| lakes, connectors and the bindings file in detail | [DATA_LAKE_GUIDE.md, Data bindings](docs/guides/DATA_LAKE_GUIDE.md#61-data-bindings) |
| installing, starting and checking each part on Windows, Linux and macOS | [DEPLOYMENT_AND_QA_GUIDE.md](docs/DEPLOYMENT_AND_QA_GUIDE.md) |
| every setting | [CONFIGURATION.md](docs/admin/CONFIGURATION.md) |

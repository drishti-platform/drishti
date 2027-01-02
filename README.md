<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

<p align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="drishti-console/web/static/img/drishti_logo-on-dark.svg">
  <img src="drishti-console/web/static/img/drishti_logo-on-light.svg" alt="Drishti" width="420">
</picture></p>

# Drishti

> Part of **Drishti 2027.1**, limited availability (internal and partner sites): [release page](https://github.com/drishti-platform/drishti-platform/releases) · [known limitations](https://github.com/drishti-platform/drishti/blob/main/docs/KNOWN_LIMITATIONS.md).

**Any data. Any domain. One grammar.**

*Your data is a treasury;* **Drishti is its sentinel.**

## What Drishti is

**Live, explainable analytics on the data you already have.** Drishti connects to data where it lives (Delta and Iceberg lakes,
files, databases, streams) and keeps it in one lake. It aggregates on demand for any scope, from everything down to a hand-picked
handful of rows, and explains every figure: where it came from, how it was calculated and why it moved. Screens, reports and
dashboards are described, not coded, in one grammar, and served to many users at once with roles, masks, four eyes and an audit trail,
on one machine or a cluster. Drishti never invents a number: it shows what its sources supply and says exactly what is missing.

**Visual analytics and GenUI from the same parts.** Screens are written in **Rachana**'s Sutra language and painted by **Elements**,
plain JavaScript libraries for a grid with a pivot, charts, maps, forms, linked views and live tables. Together they give BI-style
dashboards and reports, and they make GenUI safe: an AI assistant writes a Sutra through MCP tools, Rachana checks and compiles it,
Elements draws it, with no generated code to trust. **Rūpaka**, the BI and GenBI product, is a module on this framework. The same
parts work outside Drishti: Rachana and Elements in your own Flask or FastAPI application (the GenUI kit ships with Rachana), Lake as a
Delta and Iceberg library in Java or Python, Tools as shared Java utilities.

**Your own files.** A person can add a file from a source root the administrator has opened, see its columns and a typed preview, and
declare it as a personal table (or a shared one, with the permission to do so). It is read in place and shows up in the table
catalogue beside the lake's tables; the details are in the [data lake guide](docs/guides/DATA_LAKE_GUIDE.md).

**Ask.** Type a question on the command line (`ask <question>`) and the answer opens as a generated board that you can keep and save as a Sutra
through the four-eyes proposals flow. It runs only where GenUI and an AI model are switched on, and only when you press Enter.

Everything specific to a field comes as a **module**: its data shapes, measures, screens and rules. Reference data, external data,
news and events, and market data are the modules that ship with the framework; a field of your own is a new module (or a whole
application beside the framework), not a new product. An administrator adds and removes modules on a running single server and grants
them to roles; each person decides which of the modules they may use are in their own Drishti (**My modules**, the module switcher in the top bar, the command word `MODULE`). A cluster
installs a module as a file on every node and restarts the nodes one at a time. Each person lands on their role's **Home** after
signing in: the key figures, the panels and the items that need them, from one template, a Home for each role; they can pick a layout, pin, hide, reorder, snooze
or view as another role. The console has ten older themes and a Simple theme in a light and a dark form; on a phone the top bar is one slim row.

## Sample uses

**Economies and public-sector data.** Development indicators, forecasts, central banks, national statistics and the OECD arrive from the
public sources they come from into one lake. A person opens a country, a series or a news item by its command word and the answer opens to
where it came from and how it was calculated.

**Markets.** Curves, volatilities, FX, equity, credit and commodity data, US listed companies and the largest funds sit in one lake beside
the news and events about them, each figure explained in the same way.

Your own field works the same way: a module brings its data shapes, command words, screens and engines, and the framework runs them.
A whole application of one field is its own repository with its own documents and its own release, built on one exact release of this framework and installed into a framework
folder with its own `tools/app.py`; none is part of this repository.

**Compute that stays on the server.** Every figure is computed in Java on the server; Python is used where a person's own code or a library is the right tool, and always behind the same rules (who is asking, what they may see, an audit line):

- **Functions a pack declares** (`pack.yaml`, `python: functions:`): Python functions in one catalogue with the engines' declared functions, called from a Sutra expression, a Java engine or another function, as the person asking; large inputs reach a worker as mapped files, read in place, and a function's own memory limit, retry and switch-off rules are described in the [operations guide](docs/guides/OPERATIONS_GUIDE.md) (Admin → Compute shows the table).
- **Frames** ([Drishti Math](https://github.com/drishti-platform/drishti-math)): a table entry's `steps:` in a Sutra is run as one plan over the tables the person may read, on the Java engine or on Polars (`compute.frames.engine`), also on files larger than memory; the answer is the same on both ([developer guide](docs/guides/DEVELOPER_GUIDE.md#table-steps-over-the-data-protocol)).
- **Kept engine builds**: an engine's kept image is built from rows that stream to disk (a build holds a small fraction of the heap it needed) and builds queue for a slot, so a second open waits and says so instead of failing ([operations guide](docs/guides/OPERATIONS_GUIDE.md), [benchmark](docs/admin/BENCHMARK.md#88-engine-streamed-build)).
- **Live feeds from MCP tools**: a live table can follow a SAJHA streaming tool, through the same gateway, policy and audit as every MCP call; off is a state a page shows as one chip, never an error ([admin guide](docs/guides/ADMIN_GUIDE.md)).
- **Data out**: Arrow Flight serves tables and answers to any Arrow client, TLS always on, off as shipped (`config/engines/flight.yaml`; [integration guide](docs/guides/INTEGRATION_GUIDE.md)).

It is built from four parts:

| Block | What it is |
|---|---|
| **Kernel** | the server (Java 25, Spring Boot), domain-free: connectors and lakes, Rachana (screens written as short YAML Sutras in one grammar), the table layer and the pivot, Explain, the cluster, audit; it is carved into capability jars under `capabilities/` and keeps every other part running ([MICROKERNEL.md](docs/architecture/MICROKERNEL.md)) |
| **Console** | the web tier (Python, FastAPI) in front of one kernel or a cluster; it draws what the server decides and speaks to the server through its API |
| **Engines** | computations delivered as JARs built against a JDK-only API, or written in Python and named in a module's `module.yaml` with no Java at all, started, suspended and removed without touching the kernel, with the functions packs declare and a frame engine on Polars behind the same worker pools; each has its own switch (`config/engines/<engine>.yaml`) and a memory slice of one engines pool ([MEMORY_AND_STATE.md](docs/architecture/MEMORY_AND_STATE.md)). The platform engines (capacity, indicators, query and Python) are a product of their own, `drishti-engines`, and ship in `lib/engines`; an application adds its own |
| **Modules** | `.dmod` packages that bring a field (reference, external, news and market data are the stock four); a module declares the data it needs and never brings connectors or credentials, ships its own guides (shown in Help) and passes the conformance checks C1 to C19 (`tools/drishti.py module check`); module ids are lower-case letters, digits and underscores; they are written against the kernel API and built with the Module SDK (both in the drishti-api repository) ([KERNEL_AND_MODULES.md](docs/architecture/KERNEL_AND_MODULES.md)) |

One build makes several products, the **distributions**: Drishti Finance, Drishti Public Sector, Drishti All and the bare kernel.
How the pieces fit, one picture per idea: [HOW_IT_FITS.md](HOW_IT_FITS.md) ([PDF](HOW_IT_FITS.pdf)).

```
WDI WDI-CAN <GO>                               →  a country's development indicators, with the world map by GDP per head
ECON CAN <GO>                                  →  an economy: indicators, forecasts, the central bank
USEQ AAPL <GO>                                 →  a listed company: filings, facts, prices
CRV USD-SOFR <GO>                              →  a curve from the market_data pack
NEWS rates <GO>                                →  the news and events about a topic
PIVOT <GO>                                     →  any table or measure as a pivot, every total computed from its own members
```

## Compatibility

This is **release s16** of Drishti (tag v2.9.11.i_16; the version number is in [.mvn/maven.config](.mvn/maven.config)). It goes with Drishti API 1.4.0, Rachana 1.13.0, Drishti Elements 5.3.0, Drishti Lake 0.11.4, Drishti Math 0.4.0,
Drishti AI 0.10.4, Drishti Platform Engines 0.7.2 and, if you use it, Drishti Events 0.1.0. What is new for its reader:

- **One scheduler** for everything the server does on a clock, with an Admin **Jobs** page (schedule, next run, last runs, Run now, Pause, Resume, Skip next);
  scheduled reports and subscriptions are sent once in a cluster on one database.
- **Complete applications** (Rachana 1.13): long jobs with progress, file uploads, server notices, bulk saves, line items, drag and reorder, links between applications.
- **Drishti Elements 5.3**: job progress, a bulk save bar, an upload list, a rows field and dragging in tables, grids, ladders and trees.
- **A Home that offers only what the person may run**, tables a module declares `rows: open` read by everyone, and a switched-off connector no longer marks its module degraded.
- **Live lookup** of one quote or one name's headlines: off as shipped, internal use only.

It is the domain-free framework (its version is the `revision` in `.mvn/maven.config`; `pom.xml` carries the pins). It is built from products that live in their own
repositories under [github.com/drishti-platform](https://github.com/drishti-platform): Rachana (the Sutra language), Drishti Elements (JavaScript libraries), Drishti Lake,
Drishti Tools, Drishti Math (maths, statistics and frames), Drishti API (module API, engine API and kit, HTTP spec, Python SDK), Drishti AI (optional add-on: providers, guards, MCP client),
Drishti Platform Engines and the GenUI sample. The index repository's
[COMPATIBILITY.md](https://github.com/drishti-platform/drishti-platform/blob/main/COMPATIBILITY.md) (and `platform.yaml`) is the one home of the versions that go together,
with the applications; the history is in [RELEASE_NOTES.md](RELEASE_NOTES.md) and [CHANGELOG.md](CHANGELOG.md).

## What is in this repository

| Folder | What it holds |
|---|---|
| `kernel/` | the server, its identity, registry, packs and module runtime, and the engine host |
| `capabilities/` | the server's capabilities as jars of their own: analytics, API, cluster, collaboration, entitlements, GenUI, items, lake access, links, live tables (with the MCP feeds and frame queries), model layer, module host, pivot, Rachana host |
| `compute/` | the compute libraries: the workers and the function catalogue (`drishti-compute`), Rachana, tables, inference |
| `modules/` | the `.dmod` modules (external_data, market_data, news_and_events, reference_data) with their packs |
| `plugins/` | the connector plugins, `plugins/drishti-plugin-*/` (activemq, cassandra, duckdb, iceberg-external, jdbc, kafka, lake, mongodb, rabbitmq, redis, s3), each with its README; their jars are packed into the server jar |
| `drishti-console/` | the web console (Python), its launchers and its tests ([README](drishti-console/README.md)) |
| `tools/` | the one command line, `tools/drishti.py`, the launcher table and the checks |
| `config/` | settings, profiles, distributions, packs, lakes, feeds, lenses and the Python lock file |
| `lake/`, `net/`, `packaging/`, `testing/`, `examples/` | the lake layer, Drishti\*net (the cluster), packaging, test kits and samples |
| `vendor/` | Drishti Elements, vendored at `vendor/drishti-elements/<version>/` (the pinned release tree the console serves) |
| `docs/` | guides, tutorials, architecture ([index](docs/README.md)) |
| `deploy/` | the stack and AWS deployment |
| `lib/` | the server jar, the engine JARs (`lib/engines`) and the pinned Lake wheel |
| `run-configs/` | the IntelliJ launchers (the PyCharm ones are in `drishti-console/run-configs/`) |
| `data/` | committed test data |

Counts from the file system are in [By the numbers](#by-the-numbers).

## Requirements

- **JDK 25.**
- **Python 3.13** that you prepare: a dedicated one, a virtual environment you made yourself, or the system's (not Debian/Ubuntu's own, which is externally managed). Drishti never makes an
  environment and never installs a package; `setup` only checks.
- 20 GB of free disk.
- Windows: `py -3.13 tools\drishti.py ...`. Linux and macOS: `python3.13 tools/drishti.py ...`. The examples below use Linux.

## Quick path (development and demo)

1. **Get the code.** Unzip the platform source zip and the wheel pack (into `$DRISHTI_WHEELS`), or run the index repository's `clone_all.py`.
   A new user follows the platform's `START_HERE_<OS>.pdf`.
2. **Build.** Platform: `python3.13 build_all.py --skip-tests` (IntelliJ: **IntelliJ-platform-build**, then **platform-clean-install**).
   Drishti alone, with the products already installed: `./mvnw -B clean package -DskipTests`, which builds the server jar into `lib/`
   **and** the modules into `modules/`.
3. **Install the libraries** with two pip commands from `drishti-console`, offline from the unzipped wheel pack, then check the machine with
   `tools/drishti.py setup` (it ends with "Drishti is ready."): [Deployment and QA guide, 1.2](docs/DEPLOYMENT_AND_QA_GUIDE.md#12-what-to-install-per-operating-system) and [1.6](docs/DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup).
4. **Run:**

   ```bash
   python3.13 tools/drishti.py lake demo --engine java     # the demo lake
   python3.13 tools/drishti.py start all --demo            # server :18480, console :17480
   python3.13 tools/drishti.py doctor --acceptance         # signs in and runs the acceptance checks of the installed distribution
   python3.13 tools/drishti.py stop all
   ```

Open <http://127.0.0.1:17480> while it runs. Every step with the output you should see:
[DEPLOYMENT_AND_QA_GUIDE.md](docs/DEPLOYMENT_AND_QA_GUIDE.md).

## Production

Production is Linux and installs from a **binary package** (the server, the modules, the console, the tools and the pinned Python
libraries; nothing is built on the host). One layout serves every site: each release unpacked beside the others in
`/opt/drishti/releases/<version>` (read only) with its own Python, the running one named by `current` and the last by `previous`, the
site's settings and Admin changes in the site folder `/etc/drishti` (`drishti.site.dir`), and everything Drishti writes in its own data
folder. `drishti.profile=production` refuses an unsafe start and says why; an upgrade switches one link and a rollback switches it back.
The console runs as its own deployable and speaks to the server only through its versioned API.

## IDE launchers

Each IDE opens its own project and sees its own launchers, generated from one table (`tools/launch/launchers.yaml`):

| IDE and project | Folder | Groups |
|---|---|---|
| IntelliJ IDEA, open `drishti` | `run-configs/` | IntelliJ-drishti-build, IntelliJ-drishti-run, IntelliJ-drishti-test |
| PyCharm, open `drishti/drishti-console` | `drishti-console/run-configs/` | PyCharm-console-setup, PyCharm-console-data, PyCharm-console-run, PyCharm-console-check |
| VS Code, open `drishti.code-workspace` | the same launchers as tasks | |

`python3.13 tools/drishti.py launchers --list` prints every launcher and the command it runs; `launchers --run "<name>"` runs it.
Details: [IDE_GUIDE.md](docs/guides/IDE_GUIDE.md).

## Where to read next

| You want to | Read |
|---|---|
| install and verify, Windows, Linux, macOS | [DEPLOYMENT_AND_QA_GUIDE.md](docs/DEPLOYMENT_AND_QA_GUIDE.md); the platform's `START_HERE_<OS>.pdf` |
| change the code | [QUICKSTART_DEVELOPERS.md](docs/QUICKSTART_DEVELOPERS.md), [IDE_GUIDE.md](docs/guides/IDE_GUIDE.md), [DEVELOPER_GUIDE.md](docs/guides/DEVELOPER_GUIDE.md) |
| run on Linux in production (install from the binary package, upgrade, roll back) | [OPERATIONS_GUIDE.md](docs/guides/OPERATIONS_GUIDE.md#production-deployment-linux), the rules it keeps: [PRODUCTION_STANDARD.md](docs/admin/PRODUCTION_STANDARD.md) |
| load your own data (a page per load type, the upload page, the table catalogue) | [DATA_LAKE_GUIDE.md](docs/guides/DATA_LAKE_GUIDE.md), [TABLE_CATALOGUE.md](docs/admin/TABLE_CATALOGUE.md) |
| find every command and option | [CLI_REFERENCE.md](docs/guides/CLI_REFERENCE.md) |
| find every setting | [CONFIGURATION.md](docs/admin/CONFIGURATION.md) |
| use the console | [USER_GUIDE.md](docs/guides/USER_GUIDE.md), [tutorials](docs/tutorials/README.md) |
| write a page as a Sutra (arguments, page chrome, groups, overlays, row actions) | [VIEWS_GUIDE.md](docs/guides/VIEWS_GUIDE.md) |
| build reports and pivots | [BI guides](docs/guides/rupaka/README.md) |
| let people ask in words, give an agent a token, and how entity links open Drishti pages | [GENUI_GUIDE.md](docs/guides/GENUI_GUIDE.md) |
| build a pack or a screen | [BUILD_GUIDE.md](docs/guides/BUILD_GUIDE.md) |
| write a module (manifest, ids, conformance, who may use it) | [DEVELOPER_GUIDE.md section 1.6f](docs/guides/DEVELOPER_GUIDE.md#16f-authoring-a-module-ids-manifest-keys-who-may-use-it), [KERNEL_AND_MODULES.md](docs/architecture/KERNEL_AND_MODULES.md) |
| add or remove a module, grant it to roles | [ADMIN_GUIDE.md section 22](docs/guides/ADMIN_GUIDE.md#22-modules-on-or-off) |
| understand the kernel, its parts, switches and memory | [MICROKERNEL.md](docs/architecture/MICROKERNEL.md), [SWITCHES.md](docs/architecture/SWITCHES.md), [MEMORY_AND_STATE.md](docs/architecture/MEMORY_AND_STATE.md) |
| write an engine | [ENGINE_DEVELOPER_GUIDE.md](docs/guides/ENGINE_DEVELOPER_GUIDE.md) |
| learn by doing: your Home, switches and connector edits | [tutorial 26](docs/tutorials/26-your-home.md), [tutorial 27](docs/tutorials/27-switches-and-connector-edits.md) |
| everything else | [docs/README.md](docs/README.md) |

The main documents also come as PDFs: [Deploy and verify](docs/DEPLOYMENT_AND_QA_GUIDE.pdf), [Windows walkthrough](docs/WINDOWS_DEPLOYMENT.pdf), [developer quickstart](docs/QUICKSTART_DEVELOPERS.pdf) and [how it fits](HOW_IT_FITS.pdf): the documents handed to someone who has no running Drishti yet. Every other guide is read in Help, and `python3 tools/docs/md_to_pdf.py docs/X.md out.pdf` makes a PDF of any one.

## By the numbers

<!-- code-volume:begin -->

*Measured 2026-12-31 from the files the repository tracks (`python3 tools/docs/code_volume.py`; sample data and vendored libraries not counted).*

| Language | Lines | Files |
|---|---|---|
| Java, product | 368k | 1,925 |
| Java, tests | 196k | 1,248 |
| Python, product (console, tools, loaders, feeds) | 155k | 762 |
| Python, tests | 131k | 797 |
| JavaScript, product (console and its own Elements libraries) | 216k | 968 |
| JavaScript, tests | 1.0k | 10 |
| CSS | 19k | 175 |
| HTML (templates and pages) | 35k | 318 |
| YAML: configuration, Sutras, data contracts | 86k | 1,018 |
| Markdown: guides, tutorials, design | 274k | 696 |

About **793k lines of product code** and **328k lines of tests** (41% of the product code), with **274k lines of documentation**.

| What | Count |
|---|---|
| Maven modules | 37 in 9 subject folders: `compute/`, `examples/`, `kernel/`, `lake/`, `modules/`, `net/`, `packaging/`, `plugins/`, `testing/` |
| Modules (`.dmod`) | 4: external_data, market_data, news_and_events, reference_data |
| Lenses | 5: world, markets, publicsector, cio, oversight |
| Functions a module declares | 85 (37 external_data, 21 market_data, 10 news_and_events, 17 reference_data); every other command word is the kernel's |
| Console routes | 639 |
| Server REST handlers | 774 |
| Drishti's own Elements libraries (Drishti Elements itself: vendored) | 1 libraries, 10 ES modules |
| Domain packs | 13: external_data 7, market_data 1, news_and_events 3, reference_data 2 |
| Sutras in the shipped packs | 87 |
| Connectors | 11 plugins (a driver or native library each) and 11 built-in types |
| Feeds | 13 |
| Lake files | 6 |
| Test files | 1,866: Java 1151, console 325, browser 155, tools 229, JavaScript 6 |
| Documents under docs/ | 620 (21 guides, 24 tutorials) |

<!-- code-volume:end -->

## Legal

Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.

This software is **proprietary and confidential**. Copying, use, modification, distribution or
disclosure without the express prior written permission of the copyright holder is prohibited.
See [LICENSE](LICENSE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md), which also lists the third-party sample data (IMF, Yahoo Finance, Google News) and how to refresh or remove it.

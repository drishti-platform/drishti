<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

<p align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="drishti-console/web/static/img/drishti_logo-on-dark.svg">
  <img src="drishti-console/web/static/img/drishti_logo-on-light.svg" alt="Drishti framework mark: a ring and core with an orbit and three satellites" width="140">
</picture></p>

# Drishti

**Any data. Any domain. One grammar.**

*Your data is a treasury;* **Drishti is its sentinel.**

## What Drishti is

**Live, explainable analytics on the data you already have.** Drishti connects to data where it lives (Delta and Iceberg lakes,
files, databases, streams) and keeps it in one lake. It aggregates on demand for any scope, from everything down to a hand-picked
handful of rows, and explains every figure: where it came from, how it was calculated and why it moved. Screens, reports and
dashboards are described, not coded, in one grammar, and served to many users at once with roles, masks, four eyes and an audit trail,
on one machine or a cluster. Drishti never invents a number: it shows what its sources supply and says exactly what is missing.

**Visual analytics and GenUI from the same parts.** Screens are written in **Rachana**'s Sutra language and painted by **Elements**,
plain JavaScript libraries for a grid with a pivot, charts, maps, forms and live tables. Together they give BI-style dashboards and
reports, and they make GenUI safe: an AI assistant writes a Sutra through MCP tools, Rachana checks and compiles it, Elements draws it,
with no generated code to trust. The same parts work outside Drishti: Rachana and Elements in your own Flask or FastAPI application
([IN_YOUR_APP](https://github.com/drishti-platform/drishti-rachana/blob/v1.5.0-i9d-SNAPSHOT/docs/IN_YOUR_APP.md#rachana-and-elements-in-your-own-flask-or-fastapi-application); the GenUI kit ships with Rachana),
Lake as a Delta and Iceberg library in Java or Python, Tools as shared Java utilities.

**Ask.** Type a question on the command line (`ask <question>`) and the answer opens as a generated board that you can keep and save as a Sutra
through the four-eyes proposals flow. It runs only where GenUI and an AI model are switched on, and only when you press Enter.

Everything specific to a field comes as a **module**: its data shapes, measures, screens and rules. Banking risk, trading systems, reference data,
external data, news and events, market data and genomics are modules today; a new field is a new module, not a new product. Each person lands on their role's **Home** after
signing in: the key figures, the panels and the items that need them, from one template for twelve roles; they can pick a layout, pin, hide, reorder, snooze
or view as another role.

## Sample uses

**Banking risk.** Trades and positions arrive from the trading systems a bank already runs (Endur, Calypso, Murex and others, each
through its own source module) into one lake. Drishti computes VaR and expected shortfall by historical simulation for any scope, from
the whole bank down to an ad-hoc set of trades, plus exposure and a pre-deal check of a trade against its limits. Every figure opens to
its contributors, its scenarios and how it was calculated, and a playground lets a user rebuild it step by step in a spreadsheet.
Pricing and simulation engines deliver the trade-grain inputs; Drishti never prices.

**Genomics.** A sample module built with the Module SDK alone and run with no finance at all, which shows the platform carries no
domain of its own. It reads VCF files into variants, samples, genes and cohorts, and its screens include a GWAS Manhattan plot, gene
lollipops, an oncoprint across a cohort and a protein-engineering workbench, all written as Sutras on Elements. Its data is synthetic.

Other modules work the same way: market data, trading systems, and economic and public-sector data from sources such as the World Bank and FRED.

It is built from four parts:

| Block | What it is |
|---|---|
| **Kernel** | the server (Java 21, Spring Boot), domain-free: connectors and lakes, Rachana (screens written as short YAML Sutras in one grammar), the pivot and BI engines, Explain, the cluster, audit; it keeps every other part running ([MICROKERNEL.md](docs/architecture/MICROKERNEL.md)) |
| **Console** | the web tier (Python, FastAPI) in front of one kernel or a cluster; it draws what the server decides |
| **Engines** | computations delivered as JARs built against a JDK-only API, started, suspended and removed without touching the kernel; each has its own switch (`config/engines/<engine>.yaml`) and a memory slice of one engines pool ([MEMORY_AND_STATE.md](docs/architecture/MEMORY_AND_STATE.md)). Seven ship in `lib/engines`: Drishti Risk's market-risk and CCR, and five platform engines (capacity, genomics workbench, indicators, query, Python) |
| **Modules** | signed `.dmod` packages that bring an industry (banking, trading systems, reference, external and news data, market data, genomics); a module declares the data it needs and never brings connectors or credentials |

One build makes several products, the **distributions**: Drishti Risk, Drishti Finance, Drishti Genomics (a sample) and Drishti All.
How the pieces fit, one picture per idea: [HOW_IT_FITS.md](HOW_IT_FITS.md) ([PDF](HOW_IT_FITS.pdf)).

```
VAR BANK <GO>                                  →  VaR and ES of the bank, down the hierarchy to a trade, contributions that add up
EXP CPTY:CP-ALDERSHOT <GO>                     →  exposure from the simulator's paths: EE, PFE, EPE, EEPE
PREDEAL CP-ALDERSHOT LIKE 1000001 250M <GO>    →  approve, refer or decline a new trade against the limit and its buckets
FRSA BANK <GO>                                 →  FRTB-SA capital: SBM, DRC and RRAO, by class and bucket
SIMM <GO>                                      →  initial margin per netting set, to collect and to post
PIVOT <GO>                                     →  any table or measure as a pivot, every total computed from its own members
WDI WDI-CAN <GO>                               →  a country's development indicators, with the world map by GDP per head
```

## Version and pins

This is the **i9d** integration branch, built after **v2.9.11.i_9c** and not yet released. The products it is built from, with the versions that go together (the pins are in `pom.xml`; Rachana and Elements are
development states until they are tagged, see [I9D_DEV_PINS.md](docs/plans/I9D_DEV_PINS.md); the history is in [RELEASE_NOTES.md](RELEASE_NOTES.md) and [CHANGELOG.md](CHANGELOG.md)):

| Product | Version |
|---|---|
| Rachana (the Sutra language, language level 1.4) | 1.5.0-i9d-SNAPSHOT |
| Drishti Elements (JavaScript libraries) | 3.6.0-dev |
| Drishti Lake | 0.9.3 |
| Drishti Tools | 1.1.0 |
| Drishti Engine (engine API and kit) | 0.1.3 |
| Drishti Risk (market-risk and CCR engines) | 0.2.3 |
| Drishti Engines (the five platform engines) | 0.1.0 |

## What is in this repository

| Folder | What it holds |
|---|---|
| `kernel/` | the server, its API, identity, registry, packs runtime and the module runtime (11 Maven modules) |
| `compute/` | the compute libraries: Rachana, tables, BI compute, inference |
| `modules/` | the 7 `.dmod` modules (banking, external-data, genomics, market-data, news-and-events, reference-data, trading-systems with its six source-system packs: Calypso, Endur, ICI, Murex, SwapOne, WSS) with their 25 packs |
| `plugins/` | the 13 connector plugins, `plugins/drishti-plugin-*/` (activemq, aerospike, cassandra, delta, duckdb, iceberg, iceberg-external, jdbc, kafka, mongodb, rabbitmq, redis, s3), each with its README; their jars are packed into the server jar |
| `drishti-console/` | the web console (Python), its launchers and its tests ([README](drishti-console/README.md)) |
| `tools/` | the one command line, `tools/drishti.py`, the launcher table and the checks |
| `config/` | settings, profiles, distributions, packs, lakes, feeds, lenses and the Python lock file |
| `lake/`, `net/`, `drishti-sdk/`, `packaging/`, `testing/`, `examples/` | the lake layer, Drishti\*net (the cluster), the Module SDK, packaging, test kits and sample clients |
| `docs/` | guides, tutorials, architecture ([index](docs/README.md)) |
| `deploy/` | the stack and AWS deployment |
| `lib/` | the server jar, the engine JARs (`lib/engines`) and the pinned Lake wheel |
| `run-configs/` | the IntelliJ launchers (the PyCharm ones are in `drishti-console/run-configs/`) |
| `data/` | committed test data |

Counts from the file system are in [By the numbers](#by-the-numbers). Drishti is built on products that live in their own repositories
under [github.com/drishti-platform](https://github.com/drishti-platform): drishti-tools, drishti-rachana (the language), drishti-lake,
drishti-elements (the JavaScript libraries), drishti-engine, drishti-engines and drishti-risk. The versions that go together are stated in the index repository's COMPATIBILITY.md.

## Requirements

- **JDK 21.**
- **Python 3.13** that you prepare: a dedicated one, a virtual environment you made yourself, or the system's (not Debian/Ubuntu's own, which is externally managed). Drishti never makes an
  environment and never installs a package; `setup` only checks.
- 20 GB of free disk.
- Windows: `py -3.13 tools\drishti.py ...`. Linux and macOS: `python3.13 tools/drishti.py ...`. The examples below use Linux.

## Quick path (development and demo)

1. **Get the code.** Unzip the platform source zip and the wheel pack (into `~/drishti-wheels`), or run the platform's `clone_all.py`.
   A new user follows the platform's `START_HERE_<OS>.pdf`.
2. **Build.** Platform: `python3.13 build_all.py --skip-tests` (IntelliJ: **IntelliJ-platform-build**, then **platform-clean-install**).
   Drishti alone, with the products already installed: `./mvnw -B clean package -DskipTests`, which builds the server jar into `lib/`
   **and** the modules into `modules/`.
3. **Install the libraries** with two pip commands from `drishti-console`, offline from the unzipped wheel pack, then check the machine with
   `tools/drishti.py setup` (it ends with "Drishti is ready."): [Deployment and QA guide, 1.2](docs/DEPLOYMENT_AND_QA_GUIDE.md#12-what-to-install-per-operating-system) and [1.6](docs/DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup).
4. **Run:**

   ```bash
   python3.13 tools/drishti.py lake demo --engine java     # the demo lake, about 15 minutes
   python3.13 tools/drishti.py start all --demo            # server :18480, console :17480
   python3.13 tools/drishti.py doctor --acceptance         # signs in, asks VAR BANK: VaR 167,372,692, ES 210,131,972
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
| use the console | [USER_GUIDE.md](docs/guides/USER_GUIDE.md), [tutorials](docs/tutorials/README.md) |
| write a page as a Sutra (arguments, page chrome, groups, overlays, row actions) | [VIEWS_GUIDE.md](docs/guides/VIEWS_GUIDE.md) |
| let people ask in words, give an agent a token, and how entity links open Drishti pages | [GENUI_GUIDE.md](docs/guides/GENUI_GUIDE.md) |
| build a pack, a screen or a module | [BUILD_GUIDE.md](docs/guides/BUILD_GUIDE.md) |
| understand the kernel, its parts, switches and memory | [MICROKERNEL.md](docs/architecture/MICROKERNEL.md), [SWITCHES.md](docs/architecture/SWITCHES.md), [MEMORY_AND_STATE.md](docs/architecture/MEMORY_AND_STATE.md) |
| write an engine | [ENGINE_DEVELOPER_GUIDE.md](docs/guides/ENGINE_DEVELOPER_GUIDE.md) |
| learn by doing: your Home, switches and connector edits | [tutorial 26](docs/tutorials/26-your-home.md), [tutorial 27](docs/tutorials/27-switches-and-connector-edits.md) |
| everything else | [docs/README.md](docs/README.md) |

The main documents also come as PDFs: [Deploy and verify](docs/DEPLOYMENT_AND_QA_GUIDE.pdf), [developer quickstart](docs/QUICKSTART_DEVELOPERS.pdf) and [how it fits](HOW_IT_FITS.pdf): the documents handed to someone who has no running Drishti yet. Every other guide is read in Help, and `python3 tools/docs/md_to_pdf.py docs/X.md out.pdf` makes a PDF of any one.

## By the numbers

<!-- code-volume:begin -->

*Measured 2026-12-04 from the files the repository tracks (`python3 tools/docs/code_volume.py`; sample data and vendored libraries not counted).*

| Language | Lines | Files |
|---|---|---|
| Java, product | 445k | 2,226 |
| Java, tests | 201k | 1,258 |
| Python, product (console, tools, loaders, feeds) | 165k | 831 |
| Python, tests | 127k | 781 |
| JavaScript, product (console and its own Elements libraries) | 57k | 265 |
| JavaScript, tests | 1.1k | 8 |
| CSS | 11k | 98 |
| HTML (templates and pages) | 42k | 378 |
| YAML: configuration, Sutras, data contracts | 141k | 1,840 |
| Markdown: guides, tutorials, design | 234k | 292 |

About **719k lines of product code** and **329k lines of tests** (46% of the product code), with **234k lines of documentation**.

| What | Count |
|---|---|
| Maven modules | 47 in 10 subject folders: `compute/`, `drishti-sdk/`, `examples/`, `kernel/`, `lake/`, `modules/`, `net/`, `packaging/`, `plugins/`, `testing/` |
| Modules (`.dmod`) | 7: banking, external-data, genomics, market-data, news-and-events, reference-data, trading-systems |
| Lenses | 12: world, markets, publicsector, research, cio, oversight, risk, trading, market, cro, mr-cube, ccr-cube |
| Functions a module declares | 142 (44 banking, 37 external-data, 6 genomics, 23 market-data, 10 news-and-events, 17 reference-data, 5 trading-systems); every other command word is the kernel's |
| Console routes | 660 |
| Server REST handlers | 889 |
| Drishti's own Elements libraries (Drishti Elements itself: vendored) | 2 libraries, 19 ES modules |
| Domain packs | 25: banking 2, external-data 7, genomics 3, market-data 1, news-and-events 3, reference-data 2, trading-systems 7 |
| Sutras in the shipped packs | 270 |
| Connectors | 13 plugins (a driver or native library each) and 9 built-in types |
| Feeds | 15 |
| Lake files | 10 |
| Test files | 1,852: Java 1151, console 307, browser 190, tools 197, JavaScript 7 |
| Documents under docs/ | 195 (25 guides, 21 tutorials) |

<!-- code-volume:end -->

## Legal

Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.

This software is **proprietary and confidential**. Copying, use, modification, distribution or
disclosure without the express prior written permission of the copyright holder is prohibited.
See [LICENSE](LICENSE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md), which also lists the third-party sample data (IMF, Yahoo Finance, Google News) and how to refresh or remove it.

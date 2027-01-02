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

# Command line

For pack authors, data engineers and the people who run Drishti: everything you do with Drishti from a
terminal, a scheduler or a CI job. It explains the one command-line program, `tools/drishti.py`, installs it, connects it to a
server, and then takes every command group in turn with real examples: Sutras and packs, your JSON Lines into a
lake, the lake builder for large exports, the server and its connectors, views and history, designs and approvals, BI, the
engines, the store loaders, the generators and the developer tools. It ends with recipes, the JSON formats, the exit codes and a
troubleshooting table. Every command also prints its own options: `drishti.py <group> <command> --help`.

Scheduling these tools, lake maintenance, the console pages that run them and sizing a large load are in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md). The console's own command line (the mnemonics you type in the browser, such as
`CRV CRV-USD-OIS`) is a different thing: every one of its commands is in [COMMAND_CATALOG.md](COMMAND_CATALOG.md).

All the data in this guide is invented or public, and every example runs on a fresh clone as it is: the files are the committed test data
under `data/testdata/` (for example the interest-rate curves `data/testdata/market_data/ir-curve/`, one gzipped JSON Lines file a
business day, 28 curves each, and the world economies `data/testdata/world-economy/economy/`), the interpreter is the one you run Drishti with
(`python3`; `py` on Windows), its libraries installed by you from the offline wheel pack with the two pip commands (`python tools/drishti.py setup` only checks them), and the commands run from the repository root. Scratch output (`lake`, `lake2`, `data/build/...`) goes into the clone; delete it
afterwards.

## Contents

1. [What it is](#1-what-it-is)
2. [Install and prerequisites](#2-install-and-prerequisites)
3. [Connecting to a server: URL, tokens and permissions](#3-connecting-to-a-server-url-tokens-and-permissions)
4. [`sutra`: shape, design, gen, lint, test, preview](#4-sutra-shape-design-gen-lint-test-preview)
5. [`pack`: make, new, regenerate, diff, catalogue, i18n, check, about-check, bundle, verify, deploy, rollback, publish, keygen, install](#5-pack-make-new-regenerate-diff-catalogue-i18n-check-about-check-bundle-verify-deploy-rollback-publish-keygen-install)
6. [`data`: profile, ingest and load](#6-data-profile-ingest-and-load)
7. [`lake`: a large JSON export into a Delta lake](#7-lake-a-large-json-export-into-a-delta-lake)
8. [`server`: health and packs](#8-server-health-and-packs)
   - [`setup`, `build jar`, `start`, `stop` and `status`](#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti)
9. [`connector` and `net`](#9-connector-and-net)
10. [`view`, `history` and `convert`](#10-view-history-and-convert)
11. [`design`: the Screen Designer over REST](#11-design-the-screen-designer-over-rest)
12. [`bi` and `tables`](#12-bi-and-tables)
13. [The pivot engine: `pivot`](#13-the-pivot-engine-pivot)
14. [`compute`, `contract` and `feed`](#14-compute-contract-and-feed)
15. [Store loaders: `data load`](#15-store-loaders-data-load)
16. [Generators: `tools/packgen`, `tools/samplegen`, `tools/realdata`](#16-generators-toolspackgen-toolssamplegen-toolsrealdata)
17. [Developer tools](#17-developer-tools)
18. [Recipes](#18-recipes)
19. [JSON output, exit codes and troubleshooting](#19-json-output-exit-codes-and-troubleshooting)
20. [The command line: the box in the top bar](#20-the-command-line-the-box-in-the-top-bar)

## 1. What it is

`tools/drishti.py` is a thin, honest front door. It adds no new engine: each command either runs something that already exists
(the Java `sutra` and `tables` tools in the server's jar, the lake builder, the generators and loaders under `tools/`) or calls a
REST endpoint the server already has. What it adds is one place to look, one `--help` per command
(`drishti.py <group> --help` lists a group's commands, `<group> <command> --help` every option with examples), one set of exit
codes and, where it helps scripts, `--json`.

| Group | Commands | Runs | Section |
|---|---|---|---|
| `sutra` | `shape`, `design`, `lint`, `test`, `preview`, `gen` | the Java tool in the exec jar; `tools/sutragen.py` (JDK 25) | [4](#4-sutra-shape-design-gen-lint-test-preview) |
| `pack` | `make`, `new`, `regenerate`, `diff`, `catalogue`, `i18n`, `check`, `about-check`, `bundle`, `verify`, `deploy`, `rollback`, `publish`, `keygen`, `install` | `tools/packgen/pack_from_jsonl.py`, the Java tool, `tools/packreg/packreg.py`; REST for `install` | [5](#5-pack-make-new-regenerate-diff-catalogue-i18n-check-about-check-bundle-verify-deploy-rollback-publish-keygen-install) |
| `data` | `profile`, `ingest`, `load`, `landed`, `loads`, `get` | `tools/ingest_jsonl.py`, `tools/storeload.py`; REST for `landed`, `loads`, `get` | [6](#6-data-profile-ingest-and-load) |
| `dataload` | `status`, `run`, `retry`, `ready`, `undo` (the data inbox) | REST | [6](#dataload-the-data-inbox) |
| `testdata` | `capture-market` | internet (no server) | [6](#testdata-capture-market-the-market-snapshot-for-offline-demos) |
| `lake` | `build`, `scan`, `status`, `publish`, `demo`, `show`, `check`, `maintain`, `undo`, `memory` | `tools/lake/`; the server jar's writer and parallel loader | [7](#7-lake-a-large-json-export-into-a-delta-lake) |
| `server`, `admin` | `server health`, `caches`, `packs`, `commands`, `smoke`, `engines`, `blas`; `admin capacity` (also `admin engines`, `admin blas`) | REST `/api/v1/admin/...` (an administrator) | [8](#8-server-health-and-packs) |
| `hot` | `status`, `load`, `pin`, `unpin`, `delete`, `schedules`, `health` | REST `/api/v1/admin/hot` (an administrator, audited) | [8](#hot-the-hot-memory) |
| `doctor` | `drishti.py doctor` | this machine, and with `--server` the server | [8](#doctor-is-this-machine-ready) |
| `doors` | `doors [--json FILE]` | the console and the server | [8](#doors-every-way-into-every-module-opens) |
| `upgrade` | `check <new-release-dir>` | read-only: the new release's folder, Python pins and libraries, site settings keys and modules against the running release | [8](#upgrade-check-before-switching-to-a-new-release) |
| `connector` | `list`, `get`, `apply`, `delete`, `test`, `plugins`, `enable`, `disable`, `reset`, `history` | REST (Admin → Connectors) | [9](#connector-list-get-apply-delete-test-plugins-enable-disable-reset-history) |
| `net` | `list`, `check`, `add-peer`, `set`, `members` | the `config/net/` folder; REST for `members` | [9](#net-drishtinets-confignet-folder) |
| `view`, `history`, `convert` | `view get`, `view explain`; `history KIND ID`; `convert FILE` | REST; `tools/convertcmd.py` | [10](#10-view-history-and-convert) |
| `design` | `list`, `create`, `get`, `save`, `check`, `autodesign`, `propose`, `proposals`, `export`, `import`, `bind`, `delete` | REST `/api/v1/builder/designs` | [11](#11-design-the-screen-designer-over-rest) |
| `approvals`, `change`, `edits` | `approvals` list, show, approve, reject, withdraw, ask; `change` propose, submit, list, show, history; `edits status` | REST | [11](#approvals-the-one-approvals-queue) |
| `bi`, `tables` | `bi workspace`, `catalogue`, `expr`, `migrate`, `sql`, `model`, `mq`, `transform`, `item`, `dataset`, `runs`, `statement`; `tables` list, check, preview, lineage, offer, migrate | REST; the Java `tables` tool | [12](#12-bi-and-tables) |
| `pivot` | the pivot engine | REST | [13](#13-the-pivot-engine-pivot) |
| `compute`, `contract`, `feed` | reactive connectors; data contracts; the data feeds | REST; `tools/contracts.py`; `tools/loaders/common/` | [14](#14-compute-contract-and-feed) |
| `quality`, `issues` | `quality` state, results, rules, run, hold, holds, release; `issues` list, show, open, acknowledge, resolve, waive, reopen, assign | REST `/api/v1/quality`, `/api/v1/issues` | [14](#quality-and-issues-data-quality-data-holds-and-data-issues) |
| `docs` | `docs generate [--check]`, `docs shots` | `tools/docs/generate.py`; `tools/docs/screenshots.py` (Playwright) | [17](#docs-generate-every-generated-document); [17](#docs-shots-screenshots) |
| `gate` | `gate static [--only JOB] [--logs DIR]` | `tools/drillkit/gate_static.py` | [17](#gate-static-the-drills-static-gate-in-a-lane) |
| `settings` | `settings rename FILE [--write]` | `tools/bi_names/settings_rename.py` | [17](#settings-rename-a-settings-file-with-the-old-bi-names) |
| `calc` | `calc install` (Calc's Python runtime) | `tools/calcruntime.py` | [17](#17-developer-tools) |
| `completion` | `completion bash`, `zsh`, `powershell` | the command tree | [2](#shell-completion) |
| `setup`, `build`, `start`, `stop`, `status`, `launchers` | `setup [drishti\|libs]`; `build jar\|modules\|all\|sdk`; `start` and `stop` `server\|console\|all\|cluster`; `status`; `launchers` | this machine and the processes started from the data folder | [8](#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti) |
| `module` | `module pack`, `verify`, `check`, `inspect`, `visual`, `list`, `add`, `remove`, `status`, `run` | the server jar's module tool; REST for `add`, `remove`, `status` | [5](#module-pack-module-verify-module-check-module-inspect-module-visual-a-module-package-without-maven) |
| `node`, `cluster` | `node drain\|undrain\|status\|wait-ready`; `cluster roll` | REST of one server; the rolling-upgrade runner | [17](#17-developer-tools) |

Concepts used throughout (each is explained in its own guide; this one only links to them):

- A **pack** is a folder: `pack.yaml`, Sutras, samples, tests, help text.
  [BUILD_GUIDE.md](BUILD_GUIDE.md).
- A **Sutra** is the YAML that says how one kind of document is shown. [BUILD_GUIDE.md](BUILD_GUIDE.md#11-what-a-sutra-is-and-when-one-applies).
- A **design** is a Sutra in progress in the Screen Designer, with its samples and its history of edits.
  [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench).
- A **dated store** is where a pack reads documents *per business date*: a Delta lake or the file connector's
  `<root>/<domain>/<date>/<kind>.jsonl` files.
- A pack becomes known to a running server in **four ways**: its folder is copied into the packs folder the server watches (`pack deploy`, `pack make`'s `pack/<name>`: the server checks it and loads it by itself, no restart), the server is started with it in `DRISHTI_PACKS` (a restart),
  an administrator loads it in **Admin → Packs** (at once), or it is installed from a registry.
  `server packs load` and `pack install` are the command-line forms of the last two. A module `pack new` writes is loaded from the server's modules folder instead (`--deploy`).
  [BUILD_GUIDE.md#292-loading-a-pack-while-the-server-runs](BUILD_GUIDE.md#292-loading-a-pack-while-the-server-runs) has the rules.

### Which tool for which job

The browser column names the console page that runs the same engine; those pages are described in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md).

| You want to | In a browser | In a terminal or a scheduler |
|---|---|---|
| Turn a large JSON export (an array or JSON Lines, gzipped or not) into a Delta lake a pack reads | Admin → Data loads → **Load a file into a lake** (`/admin/lakes`) | `drishti.py lake build` |
| Load millions of JSON Lines rows into Delta or Iceberg, from a folder or S3, on every core | | `drishti.py lake build --engine java`, or the loader on its own ([7.13](#713-the-parallel-lake-loader)) |
| See what an export holds and which fields make a good id, date and classifier | the same page, step 2 | `drishti.py lake scan`, `drishti.py data profile` |
| Make a pack from schema files or JSON | Build → **New pack** (`/build/pack/designer`) | `drishti.py pack make`, `drishti.py pack new` |
| Check a pack in CI | | `drishti.py pack check --junit` |
| Ship a pack to a server | Admin → Packs → Deploy | `drishti.py pack bundle`, `pack deploy`, `server packs deploy` |
| Tell the server that a batch landed | the Lakes page does it after a build | `drishti.py data landed`, or `lake build --signal` |
| Take a day of a dataset out as a file | Views → Export data (`EXPORT <GO>`): columns, filter lines, Download | `drishti.py data get <dataset> --date D --columns ... --where ...` |
| Change where a connector reads | Admin → **Connectors** | `drishti.py connector apply` |
| Install or uninstall a pack, connector or BI file safely | Admin → **Artifacts** | `drishti.py server packs`, `connector delete` |
| Keep a lake small and fast | | `drishti.py lake maintain` (on a timer) |
| Load the demo data into Postgres, DuckDB, MongoDB, Redis, Aerospike, Cassandra, Iceberg, files or Delta | | `drishti.py data load` |
| Check a machine before a demo | Admin → **Health** | `drishti.py doctor`, `drishti.py server smoke` |
| Check that every module opens, for every kind of person | Admin → **Modules** → Doors | `drishti.py doors` |
| Run the server's linear algebra on the bundled OpenBLAS or on the pure-Java path, live (the `openblas` engine, off as shipped: `config/engines/openblas.yaml`) | Admin → **Engines** → Linear algebra: OpenBLAS | `drishti.py server blas status`, `server blas java --reason ...`, `server blas native --reason ...` (also as `admin blas`) |
| Make, check or remove the AWS side of the S3 Tables or Delta Lake on S3 connector (bucket, namespace or prefix, IAM policy) | | `deploy/aws/s3-tables/s3-tables.sh`, `deploy/aws/delta-s3/delta-s3.sh` (`.ps1` on Windows; [7.14](#714-the-aws-connectors-tool-scripts-s3-tables-and-delta-lake-on-s3)) |
| See or check the shape of a command's data (its data contract), or draft the contract of a new kind | | `drishti.py contract list`, `contract show`, `contract check`, `contract docs`, `contract bootstrap` |
| Pin the Python libraries code people write may use on the server's compute pool `python` (every file's sha256, for `pip --require-hashes`) | | `python tools/python_lock.py config/compute/locks/python.in --out config/compute/locks/python.lock` ([ARCHITECTURE.md section 29.1](../architecture/ARCHITECTURE.md#291-one-python-runtime)) |
| Keep a test or test tool away from the live stack and its settings (used by the test harness itself, never run by hand) | | `tools/liveports.py` (no test connects to the live stack's ports), `tools/testenv.py` (the one environment scrub of the tests), `tools/testneeds.py` (refuses a run whose selected tests miss an input, [TEST_HARNESS.md](../architecture/TEST_HARNESS.md)) |

Use the page for a one-off file, a first look at new data, or when you want to see each choice before it is made. Use the command
line for anything that repeats, runs at night, or lives in a pipeline: it has exit codes, a lock, a log line and a JSON summary,
and it is the same engine the page runs.

### Quickest path: `pack make`

You have a folder of JSON Lines (or one file). **One command** turns it into **one folder you take and deploy**: the pack with its
Sutras, the data in a Delta lake partitioned by business date, a checksummed bundle, a server configuration, start scripts and a
`README.txt` with your real values filled in.

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 tools/drishti.py pack make data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz \
    --kind ir-curve --match CURVE_TYPE --name curves
```

The input here is the committed test data: the 28 interest-rate curves of the first business day ([data/testdata/README.md](../../data/testdata/README.md));
put your own folder of JSON Lines (or one file, `.jsonl`, `.jsonl.gz` or a `.json` array) in its place.

| Option | Meaning |
|---|---|
| `INPUT...` | folder(s) of `*.jsonl` and/or file(s) (required) |
| `--kind KIND` | the kind of every document, e.g. `ir-curve` (required) |
| `--match COL[,COL]` | the column(s) whose values split the kind: **one Sutra per value** (required) |
| `--name NAME` | the pack name, lower case, digits and `-` (required) |
| `--key FIELD` | the id field. Default: **detected**: a field present and unique in every document, `<KIND>_ID`, `<kind>Id` or `id` first; it prints what it chose and why, and **refuses** (naming `--key`) when none is unique |
| `--date FIELD` | the business-date field. Default: **detected**: a date-valued field present in at least 95% of the documents, one named like a business date first (`BUSINESS_DATE`, `AS_OF`, `DATE`, `VALUATION_DATE`, in any case); else the date field with the fewest distinct dates, **which may not be a business date at all**: check the `date:` line it prints and pass `--date`. None found: no data folder, the pack serves its samples |
| `--title`, `--version` | the pack title; the version (default `1.0.0`) |
| `--store delta\|files` | the dated store: `delta` (default) or the File connector's files |
| `--out DIR` | the folder to create (default `data/build/<name>-<version>`, under `DRISHTI_DATA_DIR`); `--force` replaces it |
| `--fallback` / `--no-fallback` | a catch-all Sutra for documents matching no group (default on) |

What it makes (everything the server needs is in this one folder):

```text
data/build/curves-1.0.0/
├── README.txt                  step by step: what is inside, deploy, verify, LIFT DATA FROM DELTA, update, roll back, troubleshooting
├── pack/curves/                pack.yaml, sutras/, tests/, samples/, config/about.yaml, README.md
├── data/delta/curves/ir-curve/ the documents, one Delta table, partitioned by business_date=YYYY-MM-DD   (data/files/ with --store files)
├── bundle/                     curves-1.0.0.tar.gz  +  .sha256     (the pack alone, for `pack deploy`)
├── config/drishti-site.yaml    a server configuration overlay (packs on; the data root explained)
└── MANIFEST.json               counts per date, the chosen key and date, tool versions, checksums
```

It ends by running `pack check` and `pack verify` on what it made and prints a summary and the next command. Open `README.txt`:
deploying is "copy `pack/curves` into the server's packs folder (or `drishti.packs.installed-dir`), copy `data/delta` to its lake
root or set `DRISHTI_DELTA_ROOT`, switch the pack on with `DRISHTI_PACKS`". New days later:
`data ingest --from new-days --pack data/build/curves-1.0.0/pack/curves --lake <the lake>`. The details are in
[section 5](#pack-make-everything-in-one-folder) and [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#812-pack-make-one-folder-to-deploy).

Run the program from the repository root, or from anywhere with its path, with the Python you run Drishti with (its libraries,
PyYAML, deltalake and pyarrow among them, installed with the two pip commands; `setup` checks them). Many examples write
`python3 tools/drishti.py`: any Python 3.11+ with PyYAML runs every command that does not write a Delta lake; `drishti.py` in the
output is the same program.

**`drishti.py --help`** (captured on a fresh clone)

```text
usage: drishti.py [-h] GROUP ...

drishti: one command line for building, checking, loading and shipping Drishti packs and Sutras.

positional arguments:
  GROUP
    sutra       The Sutra tool: shape, design, lint, test, preview (Java) and
                gen (one Sutra per group of JSON Lines)
    module      Modules: pack a folder into a reproducible .dmod, verify a
                package and run the conformance checks C1-C18, inspect one;
                run one module alone (the server jar's own packer and
                verifier)
    pack        Packs: generate from JSON Lines, check in CI, find missing
                help text, publish and install
    data        Data: ingest your own JSON Lines into a lake or files store;
                load the demo data into any store
    server      A running server over REST: health and pack management
                (administrator)
    connector   Connectors over REST (Admin -> Connectors): list, get, apply a
                YAML file, test, enable, delete (administrator; a token needs
                packs:admin)
    net         Drishti*net's config/net/ folder: list, check, add a peer, set
                a setting (local files); members of a running server
    design      Screen Designer designs over REST: create, edit, check,
                propose, ship (anyone may design; a proposal is decided in
                approvals)
    docs        Documentation tooling
    doctor      doctor: is this machine ready (Java, jar, Python, directories,
                ports, and with --server the token)
    bi          Business intelligence (Rupaka) over REST: workspaces and the
                catalogue, as the token's user sees them (a write needs the
                bi:write scope)
    history     history: one entity over business days (a table newest first,
                changed cells marked *)
    convert     convert: CSV, a JSON array or a folder of .json files into
                JSON Lines (one object a line)
    compute     compute: reactive connectors (ask for a computed kind, cancel,
                send an event, sandboxes)
    change      change: write-back (propose a change, submit a form's draft,
                list, history; decide in approvals)
    edits       edits: Admin -> Edits (where the edit log lives, lanes,
                warnings, connector writes)
    approvals   approvals: the one queue of four-eyes items (list, show,
                approve, reject, withdraw, ask)
    pivot       pivot: any table as a pivot computed by the server:
                run, estimate, export, saved views
    admin       Administration over REST (administrators): the capacity
                planner, the compute engines
    cluster     A cluster's operations: the rolling upgrade
    dataload    dataload status|run|retry|ready|undo: the data inbox (files
                dropped in <data>/dataload/inbox, loaded into the lake)
    feed        feed list|run|status|schedule: pull external data (GLEIF, SEC,
                IMF, ...) and load it into the lakes
    calc        calc install: the Python runtime of Calc (Pyodide), pinned and
                verified, served by the console itself
    contract    contract: the data contract of every command (list, show,
                check, docs, bootstrap)
    tables      Virtual tables and models: list, check, preview, lineage,
                offer
    view        A rendered entity view in the terminal, as the caller's token
                sees it (masks apply)
    setup       setup [drishti|libs]: prepare this machine and CHECK the
                libraries of the Python you run Drishti with (setup installs
                nothing and makes no virtual environment)
    build       build jar|modules|all|sdk: the server jar (copied into
                <home>/lib) and the modules (packages in <home>/modules), with
                Maven, never install
    start       start server|console|all|cluster: start Drishti (Java 25, the
                jar of <home>/lib, logs and pid files under the data folder)
    stop        stop server|console|all|cluster: stop by the pid files only
                (never by name)
    node        node drain|undrain|status|wait-ready: one server's drain
                before a stop and its readiness (CLUSTER_GUIDE.md 4.6)
    launchers   launchers [--check|--machine|--list|--run NAME]: the IDE
                launchers and IDE_GUIDE section 4 from
                tools/launch/launchers.yaml; this machine's JVM arguments
                files
    upgrade     upgrade check <new-release-dir>: read-only; what to do before
                switching to a new release (Python pins, settings keys,
                modules)
    status      status: the resolved home, data, modules and java; then every
                process started with drishti.py start
    lake        Delta lakes: build one from a large JSON export (memory flat,
                safe to re-run), scan an export, status, maintain
    testdata    The committed test data (data/testdata): capture the news-and-
                markets pack's real market snapshot for offline demos
    completion  completion: print a shell completion script (bash, zsh,
                powershell)

options:
  -h, --help    show this help message and exit

    python3 tools/drishti.py <group> <command> [options]          (Windows: py tools\drishti.py ...; the one Python, its libraries from setup)

Groups: setup (prepare this machine), build (jar: the server jar into <home>/lib), start, stop and status (server, console, all, cluster;
every OS, by pid files), sutra (the Java `sutra` tool, plus `sutra gen`), module (pack a folder; verify, check, inspect a .dmod with the server jar's verifier; deploy, plan, apply, list, remove, disable, enable, upgrade, run), pack (make, new, regenerate, diff, catalogue, i18n, check, about-check, bundle, verify, deploy, rollback,
publish, keygen, install), data (profile and ingest your own JSON Lines or watch a drop folder, load the demo data), server (health, packs, smoke),
lake (build a Delta lake from a large JSON export, scan, status, maintain), feed (pull external data into the lakes: list, run, status, schedule), testdata (capture-market: a real offline snapshot), view (get, explain), history (an entity over business days), doctor, completion, design (the Screen Designer's designs over
REST: create, save, check, propose, approve, export, import, bind) and docs (screenshots).
Needs Python 3.11+ (3.13 is what the wheel packs target) and PyYAML; deltalake and pyarrow only for `--store delta` ingests. The guide with every command,
recipes and real output is docs/guides/CLI_REFERENCE.md.

Exit codes: 0 ok, 1 problems found (a failing check, a server that said no, an unreachable server), 2 usage (a bad option,
a missing file or jar). Commands that talk to a server read it from --server, DRISHTI_SERVER or the settings file
(console.backend.url, or a profile's server.port); none named: they refuse, there is no default server. The token comes from
DRISHTI_TOKEN or --token-file and is never printed.
```

## 2. Install and prerequisites

| You need | For | How to check |
|---|---|---|
| Python 3.11 or newer (the release is tested on 3.13) | everything | `python3 --version` |
| PyYAML | `pack`, `data ingest`, `design create --from-sutra` | `python3 -c "import yaml"` |
| `deltalake` and `pyarrow` | `data ingest --store delta`, `pack make`, `pack new --source-for --load` | only when you write a Delta lake |
| JDK 25 | `sutra`, `pack new`, `pack check`, `pack about-check` | `java -version` (the tool prefers `drishti.java.home` of the settings file, then `JAVA_HOME`, then `/usr/lib/jvm/java-25-openjdk-amd64`, then `java`) |
| the exec jar `lib/drishti-server-<version>-exec.jar` | the same | `python tools/drishti.py build jar` (Maven builds it and installs it into `<home>/lib`), or pass `--jar` for a one-off run |
| `openssl` | `pack keygen` | `openssl version` |
| Playwright | `docs shots` | see [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) |

The program uses only the standard library plus PyYAML. It imports `deltalake` and `pyarrow` **only** when a command writes
a Delta lake, so a machine without them runs everything else.

**The one Python.** `setup` only CHECKS the libraries of the Python you run Drishti with (the system's, a dedicated one, or a virtual environment you made yourself; Drishti makes none) and installs nothing: you install them yourself with two pip commands (Windows `py -3.13`, Linux and macOS `python3.13`), from the offline wheel pack unzipped into `$DRISHTI_WHEELS` (Windows `$DRISHTI_WHEELS`), in `drishti-console`: `-m pip install --no-index --find-links <wheel folder> -r requirements.txt`, then the same with `-r ../config/compute/locks/python.lock` (Windows `..\config\compute\locks\python.lock`); [DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup) shows both per system. The IDE launchers use the project interpreter, the same
Python ([Running the tools from PyCharm](#running-the-tools-from-pycharm-and-the-java-sutra-from-intellij)):

```bash
python3 tools/drishti.py setup            # Windows: py -3.13 tools\drishti.py setup
python3 tools/drishti.py --help
```

Run the program from the repository root, or from anywhere with its path, with that Python. Many examples write `python3 tools/drishti.py`: any Python 3.11+ with PyYAML runs every command that
does not write a Delta lake; `drishti.py` in the output is the same program. The shell tools under `tools/` are bash; the Python commands (`tools/drishti.py`, `drishti.py cluster roll`) run on every system.

The Java commands (`sutra`, `pack check`, `tables` and Drishti Lake's loader) run from the server's exec jar, found as `--jar`,
then the newest `lib/drishti-server-*-exec.jar` of the install (`<home>/lib`; make it with `python tools/drishti.py build jar`).

**Environment variables** the program reads:

- `JAVA_HOME`: the JDK that runs it (default `/usr/lib/jvm/java-25-openjdk-amd64`, then `java` on the `PATH`).
- `DRISHTI_SERVER`: the server's base URL (else the settings file's `console.backend.url` or a profile's `server.port`; none: a command
  that needs a server refuses, there is no default server).
- `DRISHTI_TOKEN`: the bearer token (never printed; default none).
- `DRISHTI_USER`: the user name sent when the server has sign-in off (default none).

The Java commands run **from the repository root** (the engine reads `./config/packs` and `./sutras` relative to it), so every path
you give is made absolute first: use paths relative to *your* current directory as you normally would.

### Shell completion

`drishti.py completion bash|zsh|powershell` prints a completion script generated from the command tree (groups, commands,
options, the choices of options that have them, files for options that take a value, and the folders of `config/packs/` for `--pack`),
so it is always current. Install:

```bash
# bash: for this shell, or save the output as ~/.local/share/bash-completion/completions/drishti.py
source <(python3 tools/drishti.py completion bash)
# zsh: in ~/.zshrc (uses bashcompinit)
source <(python3 tools/drishti.py completion zsh)
# PowerShell: add this line to $PROFILE
python tools/drishti.py completion powershell | Out-String | Invoke-Expression
```

The script is registered for the names `drishti.py` and `drishti`, so an alias or a symlink called `drishti` completes too.

```
$ python3 tools/drishti.py completion bash | head -n 3
# bash completion for drishti.py: generated by `drishti.py completion bash`
#   source <(drishti.py completion bash)         or save it as ~/.local/share/bash-completion/completions/drishti.py
_drishti_complete() {
```

## 3. Connecting to a server: URL, tokens and permissions

Commands in `server`, `design` and `pack install` call a running server over REST.

```bash
export DRISHTI_SERVER=http://localhost:18480        # or --server URL on each command
export DRISHTI_TOKEN=...                            # or --token-file /path/to/file
python3 tools/drishti.py server health
```

The token comes from `--token-file` (the file's text, trimmed), else the `DRISHTI_TOKEN` environment variable. It is sent as
`Authorization: Bearer <token>` and **never printed**, not even in an error.

| The server | What to send |
|---|---|
| sign-in **off** (the default for local development) | nothing, or `--user NAME` (header `X-Drishti-User`) to be a named user. Every role is granted. |
| sign-in **on** | a **signed token** whose `sub` is you and whose `roles` carry what you need; see [API_REFERENCE.md](API_REFERENCE.md) (the Security section and section 28, personal API tokens). |

**Personal API tokens (`drk_…`, from My account → API tokens) read by default, and write only with a scope.** A token made
without scopes only reads: it is enough for `server health`, `server packs list`, `design list|get|proposals` and
`pack install --list`. To let a tool, a CI job or a GitOps pipeline change things, make the token with the scopes it needs
and nothing more (least privilege). On **My account → API tokens** tick the scopes, set **Days** (a token with a write scope
must expire: 90 days at most by default) and copy the secret once:

| Scope | Opens | Also needs the user to hold |
|---|---|---|
| `read` (always) | everything you may read | nothing |
| `design:write` | `design create\|save\|check\|autodesign\|import\|delete\|bind\|propose` (the Designs and Studio writes) | a role with `author` |
| `design:approve` | `approvals approve\|reject sutra` | a role with `approve` (or admin), and never your own proposal with four-eyes on |
| `approve` | `approvals approve\|reject\|withdraw` for every kind your roles let you decide (report sign-offs, stress windows and compute packages stay a person's) | the kind's own rules |
| `packs:admin` | `server packs load\|unload\|on\|off`, `pack install` | the admin role |
| `loads:write` | `data landed` | a role that opens the kind (or the admin role) |

A token never exceeds its user: the server checks the scope **and** the roles the user holds at the moment of each call, so
a scope on an author's token does not make them an approver, and a disabled or deleted user's tokens stop at once. A token can
never make tokens, manage users or change personal and collaboration state. Every write done with a token is in the audit log
(`token-write`, with the token id and never the secret; refused attempts are `token-denied`). Use it in CI like this:

```bash
# one token per pipeline, scope design:write only, 30 days; stored as a CI secret, never in the repository
echo "$DRISHTI_CI_TOKEN" > "$RUNNER_TEMP/drishti.tok"
drishti design propose my-design --server https://drishti.example.org:18480 --token-file "$RUNNER_TEMP/drishti.tok"
```

Without the scope the server answers `403 DRS-5002 this token lacks the scope design:write`. Rotate by making a new token
and revoking the old one. A signed token ([API_REFERENCE.md section 28](API_REFERENCE.md#28-personal-api-tokens)) works too.

**Permissions follow the screens.** The command line asks the same endpoints the screens do, so it can do exactly what you
could do there and nothing more:

| Command | Who may |
|---|---|
| `design list\|create\|get\|save\|check\|autodesign\|export\|import\|delete` | any user (your own designs) |
| `design propose` | a user who may save: a role with `author`, and the server's `drishti.rachana.studio-save: true` (`DRISHTI_STUDIO_SAVE`) |
| `design proposals` | any user |
| `approvals approve\|reject sutra` | a role with `approve` (or an administrator); with sign-in on and four-eyes on (the default) not your own proposal |
| `design bind` | a user, when the server has file binding on (a development directory per user) |
| `server health`, `server packs ...`, `pack install` | an administrator |

A refusal is exit code 1 with the server's own words, for example `the server said 403 DRS-5002: ...`.

## 4. `sutra`: shape, design, gen, lint, test, preview

`sutra shape|design|lint|test|preview` run the **Java tool** in the exec jar (`java -jar ... sutra <command>`) with your
arguments; its output, its `--junit` report and its exit code (0 ok, 1 problems, 2 usage) come straight through. What each
does, `expect.yaml`, `tests/<sutra>/` and CI are [below](#testing-sutras-expectyaml-the-tests-convention-and-ci).
Options this program does not know are passed on to the Java tool unchanged.

`sutra design` keeps samples in the pack it drafts; `--anonymise` replaces names, ids and amounts in them (the default for data without
`--schema`), `--no-anonymise` keeps them as read. The data loaded is never changed. `pack make` takes the same pair.

**Lint a pack** (the shipped help-desk example; it prints the Sutra's absolute path, shortened here). The pack the command line names is loaded with
the packs `DRISHTI_PACKS` names (and the packs it extends), never with the packs an administrator added to the server in this folder
(`<data dir>/packs/added.yaml`; set `DRISHTI_PACKS_OVERLAY` to use another list):

```bash
python3 tools/drishti.py sutra lint docs/guides/examples/pack/helpdesk
```

```text
ok      docs/guides/examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml
```

A field a Sutra shows without a glossary entry in `config/about.yaml` is a warning (DRS-2047), not an error, so the exit code stays 0. With
only the `AGE_HOURS` and `PRIORITY` entries the same command adds lines such as:

```text
docs/guides/examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml:15 warning DRS-2047 field 'ASSIGNEE' is shown but has no glossary entry (kinds.ticket.glossary in config/about.yaml, or a vocabulary entry)
docs/guides/examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml:15 warning DRS-2047 field 'HISTORY.EVENT' is shown but has no glossary entry (kinds.ticket.glossary in config/about.yaml, or a vocabulary entry)
```

**Lint every pack at once:** `sutra lint config/packs` takes the whole packs root. Each pack is read with its own fragments under
its namespace (`<pack>/<name>@1` resolves, beside the UI kit's `config/ui-kit/` fragments), each pack's `tests/` folder is
skipped and each pack's `history:` block is checked. `--docs` adds the docstring warnings (`DRS-2055`).

`--strict` turns those DRS-2045 to 2047 help warnings into failures (exit 1). `sutra test <pack>` renders every Sutra against
its `tests/<sutra>/` samples and checks `expect.yaml`; `--junit report.xml` writes a JUnit file; `sutra preview <pack> --out
build/html` writes an HTML snapshot per sample.

**Infer a shape** (a JSON Schema with Drishti's role annotations) and **draft a Sutra** from sample documents (a folder of JSON
files, one document each: here the help-desk example's test tickets):

```bash
python3 tools/drishti.py sutra shape docs/guides/examples/pack/helpdesk/tests/ticket
python3 tools/drishti.py sutra design docs/guides/examples/pack/helpdesk/tests/ticket --kind ticket
```

```text
{
  "$schema" : "https://json-schema.org/draft/2020-12/schema",
  "type" : "object",
  "properties" : {
    "TICKET_ID" : {
      "type" : "string",
      "x-drishti" : {
        "role" : "link",
        "reason" : "field 'TICKET_ID' refers to ticket in the packs' catalogue",
        "kind" : "ticket"
      }
    },
    "SUBJECT" : {
      "type" : "string"
    },
    "STATUS" : {
      "type" : "string",
      "x-drishti" : {
        "role" : "status",
        "reason" : "named 'STATUS' with 2 distinct value(s)"
...
  "required" : [ "TICKET_ID", "SUBJECT", "STATUS", "PRIORITY", "ASSIGNEE", "CLIENT", "CLIENT_NAME", "AGE_HOURS", "HISTORY", "_meta" ],
  "x-drishti" : {
    "samples" : 2
  }
}
```

```text
rachana: 1
sutra: ticket-auto
version: 1
description: Drafted by auto-design from 2 samples. Edit freely.
match: { kind: ticket, priority: 1 }
title: { pill: "Ticket · ${$.PRIORITY}", id: "$.TICKET_ID", with: "link($.CLIENT, 'client')" }
strip:
  - { label: "Status", bind: "$.STATUS", tone: "status" }
  - { label: "Client name", bind: "$.CLIENT_NAME" }
  - { label: "Age (h)", bind: "$.AGE_HOURS", fmt: "age0", emphasis: true }
  - { label: "Generation", bind: "$._meta.generation", fmt: "pct0" }
panels:
  - id: details
    kind: kv
    title: "Details"
    key: "F2"
...
  - id: history
    kind: timeline
    title: "History"
    key: "F3"
    rows: "$.HISTORY"
    date: "DATE"
    label: "EVENT"
...
```

A draft is a start, not a screen: here the id was read as a link to a ticket, so the title shows the word `ticket` and links the id;
change it to `id: $.TICKET_ID` before you keep it.

`sutra design --each DIR` drafts one Sutra per subfolder of samples in a single run (`<out>/<subfolder>.sutra.yaml`; the
kind is `--kind`, else the folder's one-line `kind` file, else the folder name).

### `sutra gen`: one Sutra per group of JSON Lines

`sutra gen` (`tools/sutragen.py`) reads folders or files of JSON Lines, splits each kind into groups by the fields you name
with `--match`, drafts one Sutra per group in one Java run, writes samples for each, and lints the result.

On the 213 world economies of the test data (one file, one document each), one run splits them by income group:

```bash
python3 tools/drishti.py sutra gen data/testdata/world-economy/economy \
    --kind economy --key ECONOMY_ID --match INCOME_NAME --out data/build/sutras
```

It reads 213 documents of one kind, finds four groups (`INCOME_NAME` is High income for 84 economies, Upper middle income for 59,
Lower middle income for 47 and Low income for 23), drafts the four Sutras in one Java run, prints one line per group (kind, group,
documents, samples, the Sutra's name) and lints what it wrote. Each Sutra is `data/build/sutras/<kind>/<kind>-<group>.v1.sutra.yaml` with its `where` clause, and `data/build/sutras/tests/<sutra>/cases.jsonl`
holds samples drawn from the group (with `--date FIELD`, across the dates of that field; these economies carry no business-date field, their business date is the
file's day). The `--out` folder is created when missing; it must not hold files of yours. A per-kind form names the field for each kind when
one run reads several kinds: `--key economy=ECONOMY_ID,region=REGION_ID`. The generator is described in
[BUILD_GUIDE.md](BUILD_GUIDE.md#11-what-a-sutra-is-and-when-one-applies); `--fallback` also writes a `<kind>-default` Sutra for documents no group matches.

Other options of `sutra gen`: `--name-prefix P` (a prefix on every Sutra name), `-r`/`--recursive` (read `*.jsonl` in subfolders too),
`--tests-dir DIR` (put the samples there instead of `<out>/tests`) and `--no-lint`.

#### Many groups in many files: one command, one Sutra per group

A common case: a folder of JSON Lines files where every line is a document of one kind with a unique id and a field that classifies it,
with the classes mixed across files in any way. **One run does it all**: `sutra gen` reads every file, groups the documents by
the `--match` field across all of them, and writes **one Sutra per distinct value**. There is no need to split the
files by class or to run the command once per class.

```bash
python3 tools/drishti.py sutra gen data/testdata/world-economy/economy \
    --kind economy --key ECONOMY_ID --match INCOME_NAME --out data/build/sutras
```

Two things decide whether it does what you expect:

1. **The kind comes from the file name** unless you say otherwise. `economy.jsonl` is kind `economy`; the test data's
   `economy.2026-11-27.jsonl.gz` is kind `economy` too (the name's first part, the load rules' table), and the per-kind form
   `--key economy=ECONOMY_ID` applies to it. When the files of a folder carry another prefix than the kind you mean, pass **`--kind economy`**; then the plain forms `--key ECONOMY_ID` and
   `--match INCOME_NAME` are enough. (Loader envelope lines carry their own `kind` and need no `--kind`.)
2. **Use the field name exactly as it is in the data** (`INCOME_NAME`, `income_name` and `incomeName` are three different fields). A
   misspelt match field puts every document in one group without the field, so you would get a single Sutra; add
   `--skip-missing` to leave out documents that lack a match field instead.

What comes out, for the four income groups of the world economies:

| Output | Where |
|---|---|
| 4 Sutras, each with `match: { kind: economy, where: "$.INCOME_NAME == 'Low income'", priority: 10 }` and the title id `$.ECONOMY_ID` | `data/build/sutras/economy/economy-<group>.v1.sutra.yaml` |
| up to 5 sample documents per Sutra (`--samples N`; chosen deterministically, across dates with `--date`) | `data/build/sutras/tests/<sutra>/cases.jsonl` (cases `sample-1` ...) |
| a lint of everything written | exit code 1 if any Sutra has a problem |

Options that help here: `--fallback` adds a low-priority `economy-default` Sutra so a value that appears later still
gets a designed screen (rather than an inferred one); `--min-docs N` skips groups with fewer documents;
`--date BUSINESS_DATE` (your data's business-date field) picks samples across business dates, newest first; several match fields
(`--match INCOME_NAME,REGION_NAME`) give one Sutra per combination. To get a whole pack (kinds, mnemonics, tests, About
skeleton, a binding and a `.dmod`) instead of Sutra files only, use `pack new` with the same options
([below](#pack-new-a-content-module-from-json-lines)).

It needs the built server jar (`./mvnw package -DskipTests`) and a JDK 25: all groups are designed in one Java run.

### A Sutra of an unsupported language level

A Sutra names its language level in its first key, `rachana:` (`rachana: 1` names the major only and reads at the oldest level of the
major). The tools read at every level the runtime implements, 1.2 up to the newest; a Sutra that
declares an earlier level (`rachana: 1.0` or `rachana: 1.1`) is refused with `DRS-2009`, whose words name the tool that moves it:
Rachana's `rachana upgrade`. Move a Sutra and the fragments it uses together, then `sutra lint` reads it here.

### Testing Sutras: `expect.yaml`, the tests convention and CI

The workbench checks a screen against your sample files as you type. The `sutra` command runs **exactly the same engine** (the Sutra checker, the sample checker behind the Tests tab, the shape
extractor, auto-design and the view pipeline) without a browser and without a web server, so a pack author gets the same answer in CI. Run it through the command line program, or the server jar:

```
python3 tools/drishti.py sutra <command> <path>... [options]
java -jar lib/drishti-server-<version>-exec.jar sutra <command> <path>... [options]
```

| Command | Takes | Does |
|---|---|---|
| `lint` | a pack folder, the packs root (`config/packs`: every pack, each with its own fragments), a folder of Sutras or one `.sutra.yaml` | parses and checks every Sutra (with its blocks expanded); problems print with file, line and DRS code; `--strict` makes the help warnings (`DRS-2045` to `DRS-2047`) fail the run; `--docs` adds the docstring warnings (`DRS-2055`, a Sutra or block without a complete `doc:`; never fails the run) |
| `test` | the same | renders each Sutra against its samples, checks `expect.yaml`, and reports the help coverage of the fields it shows |
| `preview` | the same | renders the samples; with `--out dir` writes one HTML snapshot per Sutra and sample |
| `shape` | JSON sample files or a folder | infers the JSON Schema with roles (to the console, or `--out dir/shape.json`) |
| `design` | JSON sample files or a folder | drafts a Sutra with auto-design (`--kind economy` names it; `--out dir` writes `economy.sutra.yaml`) |
| `design --each` | a folder of subfolders of samples | one draft per subfolder in one run (`<out>/<subfolder>.sutra.yaml`; kind: `--kind`, else the subfolder's `kind` file, else its name) |
| `gen` | folders or files of JSON Lines | `tools/sutragen.py`: one Sutra per group of documents, with samples ([below](#drafting-many-sutras-from-json-lines)) |

Options: `--junit file` writes a JUnit XML report (on every path, including a usage error, so a CI report step always finds the file); `--out dir`; `--samples path` (repeatable) to use those JSON
files instead of the Sutra's own samples; `--kind name` for a drafted Sutra; `--strict` for `lint`. **Exit codes:** `0` everything passed (a Sutra without samples is reported as skipped); `1` problems
(a Sutra that does not parse, a panel in error, an expectation not met, an unreadable or invalid sample, which is a failed test case and never a pass); `2` usage (an unknown command or option, a path
that does not exist, an unknown key in `expect.yaml`).

What it prints (a Sutra with a mistake, then a pack's own tests):

```text
$ python3 tools/drishti.py sutra lint counterparty-mine/
PROBLEM counterparty-mine/counterparty-mine.v1.sutra.yaml
counterparty-mine/counterparty-mine.v1.sutra.yaml:7 DRS-2021 unknown panel kind 'chart'; expected one of kv, table, tabs, line, area, hbar, ladder, links, status, provenance, markdown, gauge, surface, waterfall, histogram, scatter, candlestick, graph, timeline, pivot, metric, map
$ echo $?
1

```

`sutra test modules/market_data/packs/market_data` renders each Sutra against the samples in its pack's `tests/` folder and prints the help coverage of the fields each shows, then one `ok`, `skip` or `PROBLEM` line per Sutra with its sample count.

#### The tests convention

```
modules/<module>/packs/<pack>/
  sutras/.../region.v1.sutra.yaml
  tests/region/               <- one folder per Sutra, named by the Sutra's name (the `sutra:` line)
    cases.jsonl               <- the cases, one a line: {"case": "REGN-SAS", "document": {...}}; the kind comes from the Sutra's `match.kind`
    expect.yaml               <- optional
  tests/help-coverage.txt     <- optional: a floor of help coverage per Sutra (region=0.9), never lowered
```

A Sutra's cases are **one file, `cases.jsonl`, one case a line** (`{"case": "<name>", "document": {...}}`;
[DATA_GUIDE.md](DATA_GUIDE.md#2-data-formats-json-lines-is-the-standard)); each case is reported by its name. A line that is not such an object is a failed case
(`cases.jsonl:3: a case is one line {"case": ...`). **The older layout, one `<name>.json` file per case, is deprecated**: it is still read,
with `warning: <folder>: one .json file per case is deprecated ...` on standard error; `drishti.py convert` does not write cases, so convert a folder by hand or regenerate it. Other `.jsonl` files in the folder
are plain documents, one a line (reported as `file.jsonl:1`, `file.jsonl:2`...). Without a `tests/<sutra>/` folder, a Sutra file is tested
against the `.json` beside it with the same name (that is how the documented examples work). The world-economy pack's `tests/region/expect.yaml`:

```yaml
noErrors: true            # no panel in an error state on any sample (the default)
nonEmpty: [governmentTypes]  # these panels must render with data on every sample
help: { about: true }     # the About this page text renders for every sample
```

The keys: `noErrors`, `nonEmpty` (panel ids), `samples` (per case: `REGN-SAS: { nonEmpty: [governmentTypes] }`) and `help` (`coverage`: the share, 0 to 1, of the fields the Sutra shows that must
have a glossary entry; `about: true`: the page text renders). Any other key is a usage error (exit 2), so a typo cannot silently pass. The workbench's *pack fragment export* writes this layout, so an
exported fragment passes `sutra test` unchanged. Choose samples like a tester: a rich document, a thin one that lacks the optional parts, and one with an empty list; `nonEmpty` then names the panels
that must never silently vanish. For a kind with sub types, take the samples from a server (`curl … /entities/<kind>/<id>/raw`, the `data`), one per sub type.

#### Drafting many Sutras from JSON Lines

`sutra design --each <dir>` drafts one Sutra per immediate subfolder of `<dir>` that holds `.json` or `.jsonl` samples, in one JVM (a JVM start costs about 5 s). `sutra gen` (`tools/sutragen.py`) builds on it: it
splits JSON Lines files into groups by the values of the `--match` fields, writes each group's samples, calls `design --each` once, edits the name, description, `match` line and title id, writes
`tests/<sutra>/cases.jsonl` (cases `sample-1` ...), and runs `sutra lint`. On the 28 curves of one day of the committed test data, split by currency and curve type:

```bash
mkdir -p /tmp/gen && zcat data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz > /tmp/gen/ir-curve.jsonl
python3 tools/drishti.py sutra gen /tmp/gen --kind ir-curve --key CURVE_ID \
    --match CURRENCY,CURVE_TYPE --date AS_OF --fallback --out /tmp/genout
```

It finds 28 groups of one curve each (seven currencies by four curve types), drafts the 28 Sutras and one `ir-curve-default` Sutra
for the whole kind, and lints them. `/tmp/genout/ir-curve/ir-curve-usd-government.v1.sutra.yaml` begins
`match: { kind: ir-curve, where: "$.CURRENCY == 'USD' && $.CURVE_TYPE == 'Government'", priority: 10 }`: a draft to edit, not a finished screen. Remove `/tmp/gen` and `/tmp/genout` when you
are done. The whole workflow, including a complete pack and loading the data, is in [Generating a pack from JSON Lines](BUILD_GUIDE.md#10-a-pack-from-json-lines-pack-new).

#### In CI

```sh
python3 tools/drishti.py sutra lint config/packs/my-pack --strict
python3 tools/drishti.py sutra test config/packs/my-pack --junit target/sutra-tests.xml
python3 tools/drishti.py sutra preview config/packs/my-pack --out target/snapshots   # attach as build artifacts
```

Publish `sutra-tests.xml` with your CI's JUnit report step. A Sutra whose panels read other entities with `source:` needs those entities' packs enabled for the run: set
`DRISHTI_PACKS=core,market_data` (the same setting as the server) in the job. The command keeps nothing: its identity, governance and design data live in a temporary folder that is removed
when it ends, and no port is opened.

`sutra test docs/guides/examples` passes with the packs its examples read enabled; an example whose panels read another entity fails with a line saying that entity was `not found`, which means the pack holding that entity is not enabled. `sutra test modules/<module>/packs/<pack>` reports `skip (no samples)` for a Sutra with no `tests/<sutra>/` folder; that is not a failure.

**Limits.** The CLI keeps the server's input limits: a file over `drishti.builder.max-file-mb` (5 MB by default) is refused with one line that names it, text that is not UTF-8 says so, an engine that
cannot start (for example a pack that is not found: set `DRISHTI_PACKS_DIR`) ends with `sutra: ...` and exit `1`, never a stack trace. `--kind` is a name (letters, digits, `.`, `_`, `-`, up to 64),
not a path. `test` looks for `tests/<sutra>/` only inside the paths you gave it.

**In this repository**, `SutraCliTest` runs `sutra test` over every shipped pack that has a `tests/` folder and over the documented examples,
so the Maven build fails when a Sutra change breaks a pack's own tests. Add a `tests/<sutra>/` folder with one or two sample documents and an `expect.yaml` to any pack to put its Sutra under the same
guard.

### The headless Sutra tool

`sutra lint|test|preview|shape|design` is the Java tool behind `drishti.py sutra` (section 4): it needs no running server and is what CI runs.
It writes nothing to the site it runs in, even from the repository folder beside a running server: the engine starts with a scratch data
folder made for the command and deleted after it (identity database, content store, caches, derived pages, temp files; its JVM temp
folder is `DRISHTI_TMP_DIR`, else a fresh folder in the system temp folder), the packs' connector templates are read in memory (nothing
in `config/connectors/`), and the demo ticker, hot reload, compute workers, write-back and
Drishti*net are off. The site's lakes (`DRISHTI_DELTA_ROOT`, `DRISHTI_ICEBERG_ROOT`, `DRISHTI_FILES_ROOT`, `DRISHTI_FEEDS`, each
defaulting under `DRISHTI_DATA_DIR` or `data/`) and its added and installed packs are still read. The `tests/<sutra>/` convention, `expect.yaml`, the exit codes and
CI wiring are also in section 15 of the [Sutra developer guide](BUILD_GUIDE.md#24-testing-expectyaml-sutra-lint-sutra-test-and-pack-check); the workbench's own use of the same command is in
[RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#326-the-command-line-and-ci).

## 5. `pack`: make, new, regenerate, diff, catalogue, i18n, check, about-check, bundle, verify, deploy, rollback, publish, keygen, install

| Command | What it does | In the console |
|---|---|---|
| `pack make` | JSON Lines (or `--schema`) in, ONE deployable folder out: the pack, Delta data, a bundle, server config, run scripts | Create → New pack |
| `pack new` | JSON Lines in, a content module out: the pack, the data binding, a checked `.dmod` (`--load` writes the files store, `--deploy` installs it) | Create → New pack |
| `pack regenerate` | new data, new Sutras, none of your edits lost | |
| `pack diff` | what changed between two versions of a pack, and what breaks | |
| `pack catalogue` | a readable catalogue (Markdown or HTML) for business review | |
| `pack i18n` | `pack i18n export` / `pack i18n import`: translate the About text through a spreadsheet | |
| `pack check` | `sutra lint` + `sutra test` + help coverage, JUnit for CI | |
| `pack about-check` | fields the Sutras show that the About text does not explain | |
| `pack bundle` / `pack verify` / `pack deploy` / `pack rollback` | a versioned, checksummed archive; verify offline; copy into a packs folder atomically; put the previous one back | Admin → Packs → Deploy |
| `pack publish` / `pack keygen` / `pack install` | sign into a registry (`tools/packreg/packreg.py`); make a key; install from the registry on a server | Admin → Packs |

The console's Pack designer (Create → New pack) runs the same code as the job `tools/packgen/designer_job.py` (`analyse` and `finalize` over a workspace folder); you do not start it by hand.

`pack check` belongs in CI (exit `1` fails the build; `--junit DIR` for the report); `pack deploy` is idempotent (the same bundle twice
changes nothing) and keeps the replaced version for `pack rollback`. Schema files to a pack: [BUILD_GUIDE.md](BUILD_GUIDE.md#8-the-pack-designer-create--new-pack).

### `sutra design --schema` and `pack make --schema`

Both take **JSON Schema** (draft 2020-12 or 07, JSON or YAML) and run the rules of [Schema to pack](BUILD_GUIDE.md#8-the-pack-designer-create--new-pack): kind, key, links, labels, formats, match column, strip, About text,
tests. `sutra design --schema FILE... [--kind K] [--out DIR]` prints the Sutras (or writes `<out>/<kind>/<name>.v1.sutra.yaml` and `<out>/tests/`); `pack make --schema FILE|DIR... [DATA] --name N`
writes the same folder as `pack make` below, for many kinds, with synthetic samples (named `sample-synthetic-N.json`) where no real documents are given. A JSON Lines file or folder after `--schema` is data.
Flags: `--key`, `--date`, `--match` (as `kind=FIELD`; `--match none`), `--mnemonic`, `--strip N`, `--count N` (design) / `--samples N` (make), `--code`, `--description`, `--connector`, `--yes` (never ask which
field is the key). The example schemas are in `docs/guides/examples/schemas/`; real output is in [Schema to pack](BUILD_GUIDE.md#86-the-command-line).

### `pack make`: everything in one folder

`pack make` is `pack new` + `data ingest` + `pack check` + `pack bundle` + `pack verify` in one run, writing a single
folder (the tree and the options are in [Quickest path](#quickest-path-pack-make) at the top). It adds no logic of its own to
those tools (`tools/packmake.py` only chooses the key and the date, lays the folder out and writes `README.txt`,
`config/drishti-site.yaml` and `MANIFEST.json`).

```text
$ python3 tools/drishti.py pack make data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz --kind ir-curve --match CURVE_TYPE --name curves
read 28 ir-curve document(s)
key:   CURVE_ID  (an id-like name, present and unique in all 28 documents)
date:  AS_OF  (date-valued, named like a business date, 1 distinct date(s))
28 documents, 1 kind(s), 4 group(s)
drafting 4 Sutra(s) with one `sutra design --each` run ...
kind            group                                          docs samples  sutra
ir-curve        CURVE_TYPE=Cross-currency basis                   7       5  ir-curve-cross-currency-basis
ir-curve        CURVE_TYPE=Discount (OIS)                         7       5  ir-curve-discount-ois
ir-curve        CURVE_TYPE=Government                             7       5  ir-curve-government
ir-curve        CURVE_TYPE=Projection                             7       5  ir-curve-projection
ir-curve        (all)                                            28       5  ir-curve-default
...
== pack bundle
...
== pack verify
  checksums ok / schema ok / server ok / sutra ok
verified

pack make: data/build/curves-1.0.0
  5 Sutra group(s) for 28 ir-curve document(s), 1 date(s) in data/delta; pack check passed, pack verify passed
next: read data/build/curves-1.0.0/README.txt; for a new server  DRISHTI_HOME=<install> ...
```

Read the `date:` line. `pack make` takes the date from the field named like a business date (`AS_OF` here); when no field is, it takes the
date-valued field with the fewest distinct dates, which may not be a business date at all, and when no field holds a date it writes no dated store (the pack serves its samples). For a snapshot
whose file is one business day and carries no date field, build the lake with [`lake build --as-of`](#7-lake-a-large-json-export-into-a-delta-lake) (or the demo lakes, `drishti.py lake demo`) and use
`pack make` for the pack alone; for documents that carry their business date, pass `--date` with that field.

Try it without touching anything of yours: `export DRISHTI_DELTA_ROOT=<this folder>/data/delta`, then `python3 tools/drishti.py start server --packs curves --server-arg=--drishti.packs.dir=<this folder>/pack` (the lines of step 3 of its `README.txt`), then
`curl 'http://localhost:18974/api/v1/views/ir-curve/<an id>?asOf=<a date>'`. Documents of another day are added with `data ingest`
(add `--mode overwrite-dates` to replace a day you load again; the default `append` adds) into the same `data/delta`. Exit codes: 0 made and both checks passed, 1 made but a check failed
(the folder is still written), 2 usage (no unique key, a missing field, `--out` exists without `--force`).

### `pack new`: a content module from JSON Lines

Reads every record of every file and writes a **content module**, `modules/<name>/` (or `--out`): `module.yaml`, the pack
`packs/<name>/` (`pack.yaml`, a contract per kind, one Sutra per kind or `--match` combination, `tests/<sutra>/` with `expect.yaml`,
`samples/`, `config/about.yaml` with `TODO` text for you to fill in, `README.md`), the data it needs, console routes and docs. It then
runs `sutra lint` and `sutra test`, packs the folder into `dist/<name>-<version>.dmod` with the one packager and runs its checks.
The module carries no connector: the kinds are **bound** in the site's `config/bindings.yaml` (with a file connector on the data's
folder, or the one `--connector` names; `--site` chooses the config folder, `--no-binding` leaves the site alone).

| Option | Meaning |
|---|---|
| `INPUT...` | files (`.jsonl`, `.jsonl.gz`, `.ndjson`, `.json` arrays) and folders of them (required) |
| `--name NAME` | the module and pack name (required): lower-case letters, digits and `_`, **no hyphen** |
| `--kind KIND` | the kind of every document (default: the file's name) |
| `--key FIELD`, `--date FIELD`, `--match FIELD[,FIELD]` | the id field, the business-date field and the fields whose values split a kind into Sutras (`kind=FIELD,...` per kind); what is not given is inferred and printed with the reason |
| `--dry-run` | print the plan (kinds, combinations, id check, dates, binding) and write nothing |
| `--load` | write the documents into the files store the connector reads, `<files root>/<name>/<date>/<kind>.jsonl` |
| `--files-root DIR` | the file connector's root (default: the input folder itself when it is laid out `<domain>/<date>/<kind>.jsonl`, else the data folder's files store) |
| `--deploy`, `--modules-dir DIR` | copy the checked `.dmod` into the server's modules folder; restart the server to load it |
| `--out DIR`, `--force` | where the module is written; replace a folder that exists |

**What a generated Sutra holds** (the server's auto-designer, one rule set for `pack new`, `pack make` and Build's auto-design): a
title with the id and, where the document names another entity, a link to it; a strip of key figures in the order
of `drishti.builder.key-figures` (name patterns for currency, side, amount, value, quantity, date, maturity, status and grouping; a
figure missing at the top is read from the first record of a list, `first($.POINTS).QUOTE`); **Details**, every top-level field
with a value grouped the way a ticket groups it (identity, product, parties, dates, amounts; links open their entity, a list of plain
values reads as one line); a **nested object** as its own section; a **list of records holding lists** as tabs, each with its terms, a chart (a profile or amounts by date), a table opening to the inner list and a chart of
the inner list's dated values, plus every record's list in one schedule; a **list of dated amounts** (events, payments)
as a table with totals, a ladder of the amounts by date and a timeline; F7 and F8 open the linked entities. Formats come from the field
names and values (dates, amounts, rates as percentages, prices to four places); fields blank in the samples are left out, and a field
blank in some records and a number or a date in others is typed by its values. [BUILD_GUIDE §10](BUILD_GUIDE.md#10-a-pack-from-json-lines-pack-new)
has the rules.

Try it without touching the site's bindings:

```bash
python3 tools/drishti.py pack new data/testdata/world-economy/economy/economy.2026-11-27.jsonl.gz --name economies \
    --title "Economies" --kind economy --key ECONOMY_ID --match INCOME_NAME --dry-run
```

`economy` is a kind a shipped module already provides, so the plan says so and a real run stops until you give `--kind-prefix economies-`
(or `--allow-shared-kinds`, for a server without that module).

**More `pack new` options** (`pack regenerate` also takes `--pack-domain`, `--catalog-samples`, `--sample-part-mb`, `--sutra-edits`,
`--name-prefix` and `--recursive`):

| Option | Does |
|---|---|
| `--pack-domain D` | the domain the pack serves (`pack.yaml` `domain:`) |
| `--name-prefix P`, `-r`/`--recursive` | a prefix on every Sutra name; read `*.jsonl` in subfolders too |
| `--catalog-samples N`, `--sample-part-mb MB` | documents per kind kept in `samples/` (25); split a samples file above this size (50) |
| `--sutra-edits FILE` | JSON `{sutra name: YAML}`: these texts replace the drafted Sutras before lint and test |
| `--binding-plan FILE`, `--no-binding` | write the binding as a proposal for Admin → Data bindings, or write no binding and no connector file |
| `--dist DIR` | where the `.dmod` is written (`dist/`) |
| `--shared-table DOMAIN.TABLE`, `--own-table DOMAIN.TABLE`, `--lake-name NAME` | with `--source-for`: rows in a table several systems share, or the system's own table, and the lake read (`main`) |
| `--map-edits FILE`, `--map-out FILE` | with `--source-for`: JSON fixes to the proposed field map; write the proposal too |
| `--write-back`, `--inbox-match GLOB` | with `--source-for`: add the blotter's write-back to the live listener; the inbox rule's file-name pattern |

**The `ingest:` block.** `pack new` records which field is each kind's id and which is its business date in the pack's `pack.yaml`:

```yaml
ingest:
  ir-curve:
    key: CURVE_ID
    date: AS_OF
```

It is an optional **tooling key**: `data ingest --pack` and `pack check` read it, the server ignores it (it is listed in the
key table of [BUILD_GUIDE.md](BUILD_GUIDE.md)). Delete it and the pack loads exactly the same.

**Bulk recipe: a folder of files to a deployed module, unattended.** For a folder of JSON Lines files (any number, any size, `-r` for
subfolders) `pack new` writes a content module (a `.dmod`), binds its kinds, loads the documents and installs the module in one command:

```bash
python3 tools/drishti.py pack new /data/incoming --name curves --kind-prefix curves- \
    --key CURVE_ID --match CURVE_TYPE,CURRENCY --workers 4 \
    --files-root /data/files --load --deploy --modules-dir /srv/drishti/data/modules
```

- **Every record of every file is read** (no sampling), so a combination of the match fields held by one row at the end of the last
  file still gets its Sutra. `--workers N` reads files in parallel; `--dry-run` prints the plan (kinds, combinations and the Sutra each
  becomes, the id check, the business dates from the file names, the binding) and writes nothing.
- **`--kind-prefix`** puts a prefix before every kind (`ir-curve` becomes `curves-ir-curve`). A server that has a product module providing the same kind
  refuses a module that claims it; `pack new` lists such kinds in the plan and stops unless you prefix them (or pass `--allow-shared-kinds`
  for a server without that module).
- **Child kinds**: an array of records (`POINTS`) becomes a kind of its own (one row per element, its own id, a `CURVE_ID` link to its
  parent, its own Sutra, BI tables and a model in the site's `tables/`) when it has at least `--child-min-avg N` elements on average (2; `0`
  for none), or as `--child POINTS,FORWARDS` (`kind=POINTS;kind2=none`, `none`) says; the plan lists them, `--load` writes their rows beside the
  parent's ([BUILD_GUIDE section 8.1.4](BUILD_GUIDE.md#814-child-tables-an-array-of-records-as-a-kind-of-its-own)).
- **`--load`** writes the documents under `--files-root` as `<name>/<business date>/<kind>.jsonl` (the date comes from the file name,
  `ir-curve.2026-07-08.jsonl.gz`), and the generated file connector names that root as an absolute path. **`--deploy`** copies the checked
  `.dmod` into `--modules-dir` (the server's modules folder); restart the server to load it (a cluster: every node, one after another).
- Measured on one machine: 60 files, 300,000 rows, 26 Sutras (one of them for a combination of a single row): about 35 s for the
  generation and the 15 checks of the `.dmod`; 6 files, 20,000 rows, one rare row: 33 s in all (generation, load, checks, deploy), and
  the server showed the module and opened the rare row's screen (`GET /api/v1/views/<kind>/<id>`, HTTP 200) after a restart.

### `pack check`: lint + test + help coverage, for CI

For each pack: `sutra lint` (with `--strict`: help warnings fail), then `sutra test` (renders every sample, checks `expect.yaml`
and reports help coverage per Sutra), and a check of the pack.yaml tooling keys: the `ingest:` block names real kinds with a `key` and a `date`, and the `form:` section (the search form of each kind, see [BUILD_GUIDE.md](BUILD_GUIDE.md#46-form-the-search-form-of-a-kind)) is valid: a path that is not a path, an unknown
`type`, an operator the type lacks, a duplicate field, `values` on a field that is not an `enum` or a kind the pack does not have is reported with the kind and the field, and fails the run:

```text
pack.yaml form.ir-curve.fields[2] (ten-y): type 'money' is not one of text, number, amount, date, enum, id, bool
pack.yaml form.ir-curve.fields[0] (index): operator 'between' does not suit type text (allowed: equals, contains, starts, regex)
```

The examples of this section, and of `pack about-check`, `pack catalogue`, `pack i18n` and `data ingest` below, use a pack folder
`data/build/curves-demo` made from the test data's curves:

```bash
python3 tools/drishti.py pack make data/testdata/market_data/ir-curve --kind ir-curve --key CURVE_ID --date AS_OF \
    --match CURVE_TYPE --name curves-demo --out data/build/curves-make
cp -r data/build/curves-make/pack/curves-demo data/build/curves-demo
```

```bash
python3 tools/drishti.py pack check data/build/curves-demo --junit data/build/reports
```

```text
== curves-demo: sutra lint: exit 0
data/build/curves-demo/sutras/ir-curve/ir-curve-government.v1.sutra.yaml:1 warning DRS-2047 field 'POINTS.ZERO_RATE' is shown but has no glossary entry (kinds.ir-curve.gl...
...
data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml:1 warning DRS-2047 field 'POINTS.DF' is shown but has no glossary entry (kinds.ir-curve.glossary...
== curves-demo: sutra test: exit 0
     ir-curve-cross-currency-basis: help coverage 9/15 (60%)
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-cross-currency-basis.v1.sutra.yaml (5 samples)
     ir-curve-discount-ois: help coverage 9/15 (60%)
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-discount-ois.v1.sutra.yaml (5 samples)
     ir-curve-government: help coverage 9/15 (60%)
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-government.v1.sutra.yaml (5 samples)
     ir-curve-projection: help coverage 9/15 (60%)
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml (5 samples)
```

The exit code is 0 here; with `--strict` the generated pack's unexplained fields fail the run:

```bash
python3 tools/drishti.py pack check data/build/curves-demo --strict --tail 3
```

```text
== curves-demo: sutra lint --strict: exit 1
data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml:1 warning DRS-2047 field 'POINTS.QUOTE' is shown but has no glossary entry (kinds.ir-curve.glossa...
data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml:1 warning DRS-2047 field 'POINTS.ZERO_RATE' is shown but has no glossary entry (kinds.ir-curve.gl...
data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml:1 warning DRS-2047 field 'POINTS.DF' is shown but has no glossary entry (kinds.ir-curve.glossary...
== curves-demo: sutra test: exit 0
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-government.v1.sutra.yaml (5 samples)
     ir-curve-projection: help coverage 9/15 (60%)
ok   data/build/curves-demo/sutras/ir-curve/ir-curve-projection.v1.sutra.yaml (5 samples)
```

`--junit DIR` writes `DIR/<pack>-lint.xml` and `DIR/<pack>-test.xml` (here `data/build/reports/curves-demo-lint.xml` and
`curves-demo-test.xml`), which any CI shows as test results.

### `pack about-check`: fields shown without help text

Lists, per Sutra, the fields it shows that `config/about.yaml` does not explain (the DRS-2047 warnings of `sutra lint`), and the
`TODO` placeholders `pack new` left in `config/about.yaml`. Exit 1 when a field is unexplained; with `--strict` a `TODO` counts too.

```bash
python3 tools/drishti.py pack about-check data/build/curves-demo
```

```text
== curves-demo: 24 field(s) shown without glossary text in 4 Sutra(s); 10 placeholder TODO text(s) in config/about.yaml
  ir-curve-cross-currency-basis.v1: POINTS.TENOR, POINTS.MATURITY, POINTS.INSTRUMENT, POINTS.QUOTE, POINTS.ZERO_RATE, POINTS.DF
  ir-curve-discount-ois.v1: POINTS.TENOR, POINTS.MATURITY, POINTS.INSTRUMENT, POINTS.QUOTE, POINTS.ZERO_RATE, POINTS.DF
  ir-curve-government.v1: POINTS.TENOR, POINTS.MATURITY, POINTS.INSTRUMENT, POINTS.QUOTE, POINTS.ZERO_RATE, POINTS.DF
  ir-curve-projection.v1: POINTS.TENOR, POINTS.MATURITY, POINTS.INSTRUMENT, POINTS.QUOTE, POINTS.ZERO_RATE, POINTS.DF
  TODO: ir-curve, ir-curve.CURVE_TYPE, ir-curve.INDEX, ir-curve.TEN_Y, ir-curve.SLOPE_2S_10S, ir-curve.AS_OF, ir-curve.BUILT_AT, ir-curve.CURRENCY, ir-curve.INTERPOLATION, ir-curve.DAY_COUNT
24 gap(s): add glossary entries under kinds.<kind>.glossary (or vocabulary) in config/about.yaml; see PACK_DEVELOPER_GUIDE.
(exit 1)
```

Fix each by adding the field under `kinds.<kind>.glossary` (or a pack-wide `vocabulary` entry) in `config/about.yaml`; the
format is in [BUILD_GUIDE.md](BUILD_GUIDE.md).

### `pack regenerate`: new data, new Sutras, none of your edits lost

A generated pack is a starting point you then edit (About text, labels, priorities). When the data grows (a new product type, a new
field), `pack regenerate` generates again and **three-way merges** the result into your pack. `pack new` and `pack make` store what
they generated in `<pack>/generated/` (a `.base` copy of every generated file and the options used); that copy is the *base*, your
pack is *ours*, the fresh generation is *theirs* (`tools/packregen.py`). Commit `generated/` with the pack; the bundle leaves it out.

| Situation | What happens |
|---|---|
| only the new generation changed a file | `refresh`: the file is replaced |
| only you changed it | `keep`: your edit stays |
| a group or file that is new | `add` |
| no longer generated, you never edited it | `remove`; edited: `stale`, kept and listed |
| both changed, in different places | `merge`: a line-level three-way merge (difflib), written |
| both changed the same lines | `conflict`: both texts in the file between conflict markers (`<<<<<<< yours (the pack)`, `=======`, `>>>>>>> regenerated from the new data`), exit 1 |
| you deleted a file the generator still makes | `deleted`: it stays deleted |
| no `generated/` (a pack made without it) | nothing is merged: differing files are `no-baseline` (kept, exit 1), new files are added |

A worked run on the test data: a pack made from the first day's curves, two hand edits (the `ir-curve-government` Sutra's
priority set to 15, the About sentence of the kind written), then the data grows: the second day's file joins it.

```bash
python3 tools/drishti.py pack new data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz --name mb \
    --kind ir-curve --match CURVE_TYPE --key CURVE_ID --out data/build/mb
python3 tools/drishti.py pack regenerate data/build/mb data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz \
    data/testdata/market_data/ir-curve/ir-curve.2026-07-09.jsonl.gz --dry-run
```

`--dry-run` prints the plan, a line per file with what would happen to it (`refresh`, `keep`, `merge`, `add`, `conflict`), and a
summary, and writes nothing. Here the priority edit is kept and the About edit is merged with the regenerated skeleton. Without `--dry-run` the same plan is written, then
`generated/` is replaced by what was just generated (not by the merged result, so the next run still sees your edits as yours). A real
conflict, here the generator now writes `priority: 20` (`--priority 20`) on the line you changed to 15, leaves both texts in the file
between conflict markers, ends with `attention: 1 file(s) need you (search for '<<<<<<<'), then  drishti.py pack check data/build/mb` and exits 1:

```text
5:<<<<<<< yours (the pack)
6-match: { kind: ir-curve, where: "$.CURVE_TYPE == 'Government'", priority: 15 }
```

Options not given on the command line (`--key`, `--date`, `--match`, `--priority`, `--samples`, `--version`...) are taken from the
ones the pack was generated with. The command takes the same options as `pack new` (it writes no data: use `data ingest` for the
lake) plus `--dry-run` and `--json`. It needs the jar like `pack new`, because it lints and tests the regenerated pack in a scratch
folder first. Exit codes: 0 merged cleanly, 1 conflicts (or `no-baseline` files), 2 usage.

### `pack diff`: what changed between two versions, and what breaks

The same pack, bundled before the second day joined it (`pack bundle data/build/mb --out data/build/dist`), against the folder
after `pack regenerate ... --priority 20 --version 1.1.0` (no hand edits this time, so no conflict):

```bash
python3 tools/drishti.py pack diff data/build/dist/mb-1.0.0.tar.gz data/build/mb
```

It prints `pack diff: mb 1.0.0 -> mb 1.1.0`, then a section per level (`SELECTION`, `CHANGE`) with a line per finding, for example
`screen selection changes   ir-curve-government   priority 10 -> 20`, and ends with a summary line (`summary: <n> selection, <m> change  (fail-on breaking: ok)`) and exit 0.

A pack with conflict markers still in it cannot be diffed (`drishti: ...: while scanning a simple key`, exit 2): resolve them first.

`OLD` and `NEW` are pack folders, `pack make` output folders or bundles (`.tar.gz`). Findings have four levels: **breaking** (a kind or
a mnemonic removed or renamed: monitors, workspaces and alerts name them), **selection** (a Sutra added or removed, its match `where`,
`kind` or `priority` changed: other documents get other screens), **layout** (`connectors`, `routes`, `ingest`, `columns` of
`pack.yaml`: the data layout) and **change** (Sutra content, About text, glossary, panel notes, version). `--unified` adds the unified
diff of each changed Sutra; `--fail-on breaking|any|none` (default `breaking`) decides the exit code (1 when a finding of that level
exists); `--json` prints `{counts, findings: [{level, what, name, detail}], failed}`. Use it in CI before `pack deploy`.

### `pack catalogue`: a readable catalogue for business review

```text
$ python3 tools/drishti.py pack catalogue data/build/curves-demo --out data/build/catalogue
pack catalogue: 1 kind(s), 4 Sutra(s) -> data/build/catalogue/catalogue.md
```

The page (or `catalogue.md` with the default `--format md`; `--format html` writes `index.html`) lists, per kind, the About sentence and
mnemonic, the glossary (term, meaning, unit, sign, notes, values) and the fields the Sutras show that no entry explains yet; then every
Sutra with what it shows (description, key figures, panels with their kind and title) and the rule that selects it. The start of the
Markdown:

```text
# Curves demo

Pack `curves-demo` version 1.0.0. Generated from ir-curve by tools/packgen/pack_from_jsonl.py.

1 kind(s), 4 Sutra(s). Text in `${...}` is filled in from the document when a screen is shown.

## Ir curve (`ir-curve`, mnemonic IC)

TODO: one sentence about a ir-curve, e.g. ${$.CURVE_ID}.

### Fields and glossary

| Field | Term | Meaning | Unit | Sign, notes |
|---|---|---|---|---|
| AS_OF | AS_OF | TODO: what this field means. |  |  |
| BUILT_AT | BUILT_AT | TODO: what this field means. |  |  |
...

Shown but not yet explained: `CURVE_ID`

### Screens for ir-curve

#### ir-curve-cross-currency-basis

Sutra for ir-curve documents where CURVE_TYPE=Cross-currency basis.

- **Selected when:** `$.CURVE_TYPE == 'Cross-currency basis'`, priority 10
- **Key figures:** Curve type, Index, Ten y, Slope 2s 10s, As of, Built at
- **Panels:** Details (kv), Points (ladder), Forwards (line), How this view was built (provenance), Linked entities (links)
```

`--shots` runs `sutra preview` over the pack (needs the jar) and links each Sutra's HTML snapshots from `previews/`. About text not yet
written shows as its `TODO` placeholder, so the catalogue doubles as a review checklist.

### `pack i18n`: translate the About text through a spreadsheet

```text
$ python3 tools/drishti.py pack i18n export data/build/curves-demo --lang fr --out data/build/fr.csv
pack i18n export: 20 texts of curves-demo -> data/build/fr.csv  (0 already translated, 20 to do)
next: fill the 'translation' column, then  drishti.py pack i18n import data/build/curves-demo data/build/fr.csv --lang fr

$ python3 tools/drishti.py pack i18n import data/build/curves-demo data/build/fr.csv --lang fr
pack i18n import: 0 of 20 texts -> data/build/curves-demo/config/about.fr.yaml
  missing (shown in English): 20
    kinds/ir-curve/title
    kinds/ir-curve/about
    kinds/ir-curve/glossary/AS_OF/term
    kinds/ir-curve/glossary/AS_OF/means
    ...
    ... and 12 more
(exit 0)
```

(Imported before any translation was filled in: every text is missing, which is a warning, so the exit code is 0; an extra key or a
`${...}` expression changed in a translation is an error, exit 1.)

`export` writes a CSV with the columns `key`, `source` (the English text) and `translation` (prefilled from an existing
`config/about.<lang>.yaml`). Keys are `/`-separated paths: `kinds/<kind>/title`, `.../about`, `.../glossary/<field>/<term|means|unit|sign|note>`,
`.../glossary/<field>/values/<value>`, `.../panels/<panel>/about` and `vocabulary/<term>/...`. Keep every `${...}` expression as it is. `import`
writes `config/about.<lang>.yaml`, the overlay the server merges over `about.yaml` key by key (the same kind of file the markets-pack pack ships
as `about.fr.yaml`); what is written is read back and must give exactly the imported keys. It reports **missing** keys (they show in
English; an error only with `--strict`), **extra** keys (not in `about.yaml`: an error), a **changed source** column (the English text
changed since the export) and translations whose `${...}` expressions differ from the English (an error). `--dry-run` writes nothing.
Exit codes: 0 ok, 1 problems, 2 usage (bad `--lang`, no `about.yaml`).

### `pack bundle`, `pack verify`, `pack deploy`, `pack rollback`: artifacts you ship by copying

The offline path: no server API and no token. Full guide with real output, promotion, CI, Docker and Windows:
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#8-deploy-promote-and-roll-back-by-copying).

```bash
drishti.py pack bundle modules/market_data/packs/market_data --out dist   # market_data-1.0.0.tar.gz + .sha256 + .manifest.json (runs pack check first)
drishti.py pack verify dist/market_data-1.0.0.tar.gz                      # sha256, manifest checksums, schema, server version, sutra lint + test
drishti.py pack deploy dist/market_data-1.0.0.tar.gz --to /opt/drishti/packs --backup /opt/drishti/backups [--dry-run]
drishti.py pack rollback market_data --to /opt/drishti/packs --backup /opt/drishti/backups [--version 1.0.0]
# real output of each: OPERATIONS_GUIDE.md sections 3 to 5 and 10
```

`pack bundle` also takes `--no-check` (skip the `pack check` that runs first), `--requires-server VERSION` (the minimum server version written into the manifest; default this checkout's) and `--json`.
`pack verify` also takes a folder (drift check of a deployed pack) and `--no-sutra` (no Java), `--server-version V`, `--json`.
`pack deploy` copies to a temporary sibling, swaps by rename and keeps the previous version in the backup folder; it never
touches a running server. `pack verify --registry R --publisher P --public-key K` is still the registry check below.
Exit codes: 0 ok, 1 not verified or refused, 2 usage.

### `pack publish`, `pack keygen`, `pack verify --registry`: the registry (tools/packreg)

A registry is a folder (or a web location) of signed pack archives. `keygen` makes an Ed25519 key, `publish` zips a pack,
signs it and adds it, `verify` re-checks a registry against a publisher's public key.

```bash
python3 tools/drishti.py pack keygen --out data/build/keys/me.pem
python3 tools/drishti.py pack publish data/build/curves-demo --registry data/build/registry \
    --key data/build/keys/me.pem --publisher me
```

```text
private key: data/build/keys/me.pem (keep it secret; it signs packs)
public key:  MCowBQYDK2VwAyEAaCsj0I61FgZt234CuN6tg+juf4VrdSiinu2kgDgYXJ0=
servers trust it with:  drishti.packs.registry.trusted-keys.<publisher>: <public key>
```

```text
published curves-demo 1.0.0 (53987 bytes, sha256 d0c68128a431…) signed by me
```

(Your key, and so the public key and the checksum, differ: a new key pair is made each time.)

A server trusts a publisher by being configured with the public key
(`drishti.packs.registry.trusted-keys.<publisher>`); see [BUILD_GUIDE.md](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which).

### `pack install`: install from the registry on a running server

`pack install --list` shows what the server's registry offers; `pack install NAME VERSION` installs (or upgrades to) that
version after the server's checks, then loads it. Administrator only; needs a signed token (not a personal one).

```text
registry:   (not configured)
```

(Here the scratch server has no registry configured; with one, each row shows the version, whether the publisher is trusted, and
the installed and loaded versions.)

### `production profile`: the engine pins and certificates of a production site

```bash
python3 tools/drishti.py production profile --site <site settings folder> --kit <engine build>/target/kit --module dist/price-0.2.0.dmod
python3 tools/drishti.py production profile --site <site settings folder> --check
```

The command is `tools/production_profile.py`, loaded by `drishti.py`; it is not run on its own.

Writes `<site>/engines/<id>.yaml` with each installed engine's version and SHA-384, copies the kit certificate beside each engine JAR (a Python engine's into `<site>/engines/`), then checks every pin as the server does and names each engine that would be blocked (`ENG-1011`, `ENG-1012`) with the reason. `--home`, `--engines` (the engine folder, default `lib/engines`), `--kit` and `--module` are repeatable where a site has several; `--check` writes nothing; `--json`; `--kit-major`. Exit: 0 all pinned and certified, 1 an engine would be blocked, 2 usage.

### `module pack`, `module verify`, `module check`, `module inspect`, `module visual`: a module package without Maven

`pack` turns a module folder (`module.yaml` at its root, its jar under `java/` or given with `--jar`) into `<out>/<id>-<version>.dmod` and
its `.sha256`. It is the one packer, `module pack` of the server jar (`ModuleCli`, the same Java the Maven build runs; `java -jar
lib/drishti-server-<version>-exec.jar module pack …` does exactly what this command does), and the package is reproducible, the same
bytes on every run (`module.yaml` first and stored, every other entry sorted by name, every entry timed 1980-01-01 00:00, mode 0644, the hash
list `META-INF/DMOD.MF` last). `--jar` may be given more than once (a jar is placed by the name `module.yaml` gives in `java.jars` or
`java.lib`; the first unnamed one is the module's own); `--out` defaults to `<module>/target/dmod`. A first-party module with a
`kernel-internals:` allowance is stamped with one kernel build: `--kernel-build BUILD`, or `--kernel-jar FILE` (the server jar whose
`build-info.properties` says it), by default the build of the server jar that packs.

`verify` is the one verifier, `ModuleCli` inside the same server jar (`<Drishti folder>/lib`, made by `build jar`; `--jar` names another): it
checks a `.dmod` against the package rules and this kernel's API ranges (the hash list, no executables, the licence, the data needs, the origin
and the kernel-internals allowance), and with `--conformance` runs the checks C1–C18 (`--modules-path DIR[,DIR]` names the folders the modules it requires are looked for in; `--project DIR` gives C10 the Java sources, the modules it requires
come from the packages beside it, `--with FILE` adds more packages to take them from, `--first-party FILE` and `--kernel-build ID` the list and build to check against; `--json` prints the verdict). On a
folder `verify --manifest-only [--id ID] [--version V]` reads the manifest only. `check` is `verify --conformance`; `inspect` says what a
package is and whether its files match its hash list; `visual FOLDER --id ID --name NAME` adds a visual kind to a module folder. Exit 0 verified,
1 refused or a check failed, 2 usage. `verify` never packs a folder; `pack` takes a folder, never a package.

```bash
python3 tools/drishti.py module pack build/greet --jar build/libs/greet.jar --out dist
python3 tools/drishti.py module verify dist/greet-0.1.0.dmod --conformance --project .
python3 tools/drishti.py module inspect dist/greet-0.1.0.dmod
```

Exit: 0 done (every check passed), 1 a check failed or the module was refused, 2 usage.

The server jar's `module` command has four more verbs, the ones the Maven build and the launchers run (`java -jar lib/drishti-server-<version>-exec.jar module …`):

| Verb | What it does |
|---|---|
| `first-party FOLDER [--out FILE]` | writes `first-party.yaml` for every `.dmod` in a folder: id, version and the SHA-256 of its `META-INF/DMOD.MF`, under the licence header of the nearest `config/license-header.txt` above it |
| `fresh MODULES [--kernel-jar JAR]` | the packages of a modules folder against their module folders, by content, never by time (a changed, new or removed file; with `--kernel-jar`, a package stamped for another kernel build); one line each with the command that mends it, exit 1 when there is one. `start server`, `start cluster` and the test sessions ask it |
| `install DMODS --into MODULES [--only ID,ID]` | the packages of a folder into an install's modules folder, each through a `.part` file and one replace, an older version of the same module removed, then `first-party.yaml` of that folder |
| `install-jar JAR --into LIB` | the server's exec jar into an install's `lib/` the same way, any other `drishti-server-*-exec.jar` there removed; `lib/ext` is never touched |

**`module kit PATH`** runs the engine kit on a module's Python engines (`engines.python` in `module.yaml`): every case and the laws, one
certificate an engine. `PATH` is a module folder or a `.dmod`. `--cases DIR` (default `tests/kit` of the folder; a `.dmod` holds none),
`--id ENGINE` (one engine), `--out DIR` (default `target/kit`), `--jar` and `--java` as for the other Java commands.

`module verify` and `module check` of a module **folder** first apply the review rules of its browser Python functions
([DEVELOPER_GUIDE.md section 1.6g](DEVELOPER_GUIDE.md#16g-browser-functions-in-python-preview-off-as-shipped)): a breaking declaration or file prints one
`browser.python:` line each and exits 1.

### `module list`, `module add`, `module remove`, `module status` and `module run`: the module set, and one module alone

A module is a file an operator puts into a module folder; the **module set** says which of those files are part of this installation.
`add`, `remove` and `status` work on the module set of a running server (they ask the server, an administrator holding the permission
`modules:install`; every administrator holds it unless the site narrows it, [ADMIN_GUIDE.md section 22.4](ADMIN_GUIDE.md#224-adding-and-removing-a-module)).

```bash
python3 tools/drishti.py module list                           # the .dmod files of the modules folder: module, version, size, hash
python3 tools/drishti.py module list --loaded --json           # the server's own list (an administrator): loaded or on, and why not
python3 tools/drishti.py module list --available               # the packages in the server's module folders that the set does not name
python3 tools/drishti.py module add acme --reason "the desk opens in March"
python3 tools/drishti.py module add /opt/drishti/staging/acme-1.2.0.dmod --reason "new build" --entitle risk,ops
python3 tools/drishti.py module remove acme --reason "the desk closed"
python3 tools/drishti.py module status                         # every module: its state on every node, the problems, the proposals waiting
python3 tools/drishti.py module status acme --json
python3 tools/drishti.py module run dist/greeter-1.0.0.dmod    # the kernel's thin jar with this module only, on a free port
python3 tools/drishti.py module app-add limit-review.export.json --module modules/acme   # an approved GenUI application into a module folder
python3 tools/drishti.py module app-add jobs.export.json --kernel kernel/apps              # an application of the core into its folder
```

| Command | What it does | Exit |
|---|---|---|
| `module add ID\|FILE --reason "..."` | adds an available package (by its id, as `list --available` shows) or a `.dmod` on the machine the server runs on (by its absolute path; nothing is uploaded). `--entitle admins` (default) `\|everyone\|role,role` says who may use it at once; `--go-without NODE` (repeatable) is accepted and has no effect (a cluster refuses `add`) | 0 done or proposed, 1 the server said no, 2 usage |
| `module remove ID --reason "..."` | removes a module; refused for the core and for a module another installed module requires (the words name them). Data, bindings and saved work stay | as above |
| `module status [ID]` | the modules x nodes table (`loaded`, `staged`, `leaving`, `absent`, `stale`, ...), the problems, and the proposals waiting for a second administrator | 0, 1 |
| `module app-add EXPORT --module FOLDER` (or `--kernel FOLDER`) | puts an approved GenUI application into a module folder (with `--kernel`, an application of the core into `<FOLDER>/<app>/`, replaced whole, no manifest): the export (the answer of `POST /api/v1/genui/apps/{app}/versions/{version}/export`, saved as a file) is written to `apps/<app>/` (replaced whole) and `apps:` of `module.yaml` names it; then `module pack` packs it ([GENUI_GUIDE.md section 14](GENUI_GUIDE.md#14-promotion-an-application-in-a-module)). No server is asked (`tools/genui_promote.py`) | 0 done, 1 refused (the reason is printed), 2 usage |
| `module list --available` | packages the module set does not name: module, version, bytes, short hash, what it requires, file; a package that does not read is listed with why it cannot be added | 0, 1 |

`python3 tools/genui_local_eval.py --tasks FILE --split heldout --server https://HOST:PORT --out FILE` runs the local model's held-out
application tasks through a measuring server and writes the result file the ship rule of `POST /api/v1/genui/local-app` reads (`--replay FOLDER`
scores kept answers with no server; `--report FILE` writes the rows for docs/admin/BENCHMARK.md; the token is read from `DRISHTI_TOKEN`, never printed).

A reason is required for `add` and `remove` (exit 2, no call is made without one); it is kept in the audit log. On a **production**
installation (`drishti.profile: production`, or `drishti.modules.four-eyes: on`) an add or a remove does not run: it is a proposal in the
Approvals inbox (kind `module`), and the command prints its id and the command that decides it
(`python3 tools/drishti.py approvals approve module <id>`, by a second administrator holding `modules:install`; never the person who
proposed it). On a cluster the server answers `409 DRS-1033` in words and changes nothing (`start cluster --app` is refused likewise). Where the server cannot add or remove a module while it runs, it answers `503 DRS-1032` *not available on this server (it has no module set service: no override store or no module node)* and nothing changes; the file in the modules folder and a restart of each node stay the way to install, and `module list`,
`module list --available` and `module status` work either way. The API behind these commands is
[API_REFERENCE.md "Admin → Modules"](API_REFERENCE.md#admin--modules-admin-modules2).

`module list` is a file operation: it reads `--modules-dir` (default `$DRISHTI_MODULES_HOME`, else `<Drishti folder>/modules`) and needs no
server; `--loaded` asks the server instead. `module run` is the developer's loop:

It lays out a run folder (the package alone in its own modules folder, every part placed on this node; `--dir` keeps it, otherwise it
is removed on exit) and starts the newest `lib/drishti-server-*-exec.jar` (or `--jar`) on a free port (never 18480) with
`--drishti.modules.home` naming that folder; `--dry-run` prints the command. Unknown options are passed to the server. To install a
module on a server, copy its `.dmod` into the server's modules folder (beside the jar) and restart it; on a cluster, into every node's,
one node after another. Admin → Modules lists what each server booted. The commands live in `tools/modulecli.py`.

## 6. `data`: profile, ingest and load

### `data profile`: what is in your JSON Lines

Before `pack make`, look at the data. `data profile` (`tools/dataprofile.py`) reads the files once, a document at a time, and reports
per kind (the file name, or `--kind`): the document count; every field (dotted path; `[]` marks array elements, e.g.
`sensitivities[].bucket`) with its types, coverage, distinct values and examples; and the candidates for the three choices `pack make`
needs. Memory is bounded: `--max-distinct` (default 10,000) values are tracked per field; beyond it the distinct count reads
`>=10000` and the field cannot be a key or a match column.

```text
$ python3 tools/drishti.py data profile data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz --kind ir-curve
data profile: 1 file(s), 28 document(s), 1 kind(s)

== ir-curve: 28 document(s), 24 field(s)
  field                type            cover  distinct  examples
  CURVE_ID             string           100%        28  CRV-AUD-BASIS, CRV-AUD-GOVT, CRV-AUD-OIS
  CURRENCY             string           100%         7  AUD, CAD, CHF
  CURVE_TYPE           string           100%         4  Cross-currency basis, Government, Discount (OIS)
  INDEX                string           100%         7  AONIA, CORRA, SARON
  TEN_Y                number           100%        28  0.038427, 0.037027, 0.038227
  SLOPE_2S_10S         number           100%         7  46.3, 47.0, 49.9
  AS_OF                string           100%         1  2026-07-08
  POINTS               array            100%         0  
  POINTS[].TENOR       string           100%        12  1M, 3M, 6M
  POINTS[].MATURITY    string           100%        12  2026-08-06, 2026-10-02, 2027-01-04
  POINTS[].INSTRUMENT  string           100%        17  Deposit / future, Basis swap, ACGB benchmark
  POINTS[].QUOTE       number           100%       333  0.032815, 0.032867, 0.032902
  POINTS[].ZERO_RATE   number           100%       334  3.2869, 3.303, 3.3232
  POINTS[].DF          number           100%       336  0.997264, 0.991777, 0.983521
  FORWARDS             array            100%         0  
  FORWARDS[].TENOR     string           100%         8  1Y, 2Y, 3Y
  FORWARDS[].RATE      number           100%       224  3.4391, 3.6496, 3.9768
  INTERPOLATION        string           100%         1  Log-linear on discount factors
  DAY_COUNT            string           100%         1  ACT/365F
  CALENDAR             string           100%         4  CAL-GBLO, CAL-USNY, CAL-EUTA
  FIXING_INDEX         string           100%         7  FIX-AONIA, FIX-CORRA, FIX-SARON
  BUILT_AT             string           100%         1  2026-07-08T18:02:41Z
  SOURCES              array            100%         0  
  SOURCES[]            string           100%         2  Broker composite, Exchange settlements

  key candidates (present and unique everywhere):
    CURVE_ID                     exact     present in all 28 documents, 28 different values
    TEN_Y                        exact     present in all 28 documents, 28 different values
  date candidates (ISO dates in at least 95% of the documents):
    AS_OF                        1 date(s) 2026-07-08 .. 2026-07-08, coverage 100%
    BUILT_AT                     1 date(s) 2026-07-08 .. 2026-07-08, coverage 100%
  match candidates (split the kind into screens; score 0..1):
    CURRENCY                     0.525  coverage 100%, 7 values over 28 documents (average 4.0 per value, evenness 1.00; largest group AUD = 4)
    INDEX                        0.525  coverage 100%, 7 values over 28 documents (average 4.0 per value, evenness 1.00; largest group AONIA = 4)
    FIXING_INDEX                 0.525  coverage 100%, 7 values over 28 documents (average 4.0 per value, evenness 1.00; largest group FIX-AONIA = 4)
    CURVE_TYPE                   0.493  coverage 100%, 4 values over 28 documents (average 7.0 per value, evenness 1.00; largest group Cross-currency basis = 7); name suggests a category
    CALENDAR                     0.423  coverage 100%, 4 values over 28 documents (average 7.0 per value, evenness 0.98; largest group CAL-GBLO = 8)
    CURVE_ID                     0.000  coverage 100%, 28 values over 28 documents (average 1.0 per value, evenness 1.00; largest group CRV-AUD-BASIS = 1)
  suggested:
    python3 tools/drishti.py pack make data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz --kind ir-curve --match CURRENCY --key CURVE_ID --date AS_OF --name ir-curve-pack
```

Here `AS_OF` (one date in the file, the snapshot's business day) is the right business date and `CURVE_TYPE` a good match column;
`BUILT_AT`, the time the curve was built, also parses as a date but is not the business date. A file whose rows carry no business date at all
offers no date candidate (see the `pack make` note above).

A **key** is a scalar present in every document with a different value in each (`exact` while the values fit in `--max-distinct`,
`probable` beyond; id-like names first). A **date** is a field whose every value is an ISO date, present in at least 95% of the
documents. A **match** column splits the kind into screens; the score (0 to 1) is `coverage x (1 - distinct/documents) x min(1,
average group size/5) x min(1, distinct/8) x (0.5 + 0.5 x evenness)`, times 1.15 when the name ends in type, class, category, kind,
family, product, segment, region or status, times 0.9 per nesting level; each line says why. It is a ranking, not a decision: here
`CURRENCY` gives 7 screens, `CURVE_TYPE` 4 and `CALENDAR` 4, and you choose. `--json` prints every field and
candidate; exit 0, or 2 when nothing could be read.

### `data ingest`: your JSON Lines into a lake or files

`data ingest` (`tools/ingest_jsonl.py`) writes JSON Lines documents into the dated store a pack reads. Inputs are folders of
`*.jsonl` or single files, repeatable with `--from`. With `--pack` the domain, the columns promoted in the lake and the key field come
from the pack's `pack.yaml` (including the `ingest:` block); without it give `--domain` (and `--key`, `--columns`). Each file goes under
its business date by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)): `--as-of`, else its `.ready` file's
`business-date:`, else the date in its name (`ir-curve.2026-07-08.jsonl`, kind `ir-curve`), else the business today; the run says which, in
`lake build`'s words (*ir-curve.2026-07-08.jsonl: business date 2026-07-08 from the file name*). `--date FIELD` (or the pack's ingest
`date`) is optional: it names the field the documents carry their own date in, and rows that say another date are only counted.

`--mode append` (the default, on every store) adds the documents; `overwrite-dates` replaces only the dates in your input, so
re-running a day is safe (a whole-table replace is refused in the same words on every store). Documents without a date or id are counted and left out, never silently dropped.

`--store iceberg --lake DIR` writes Apache Iceberg tables instead of Delta ones (the same rows and promoted columns, by Drishti's Iceberg loader
in the server's exec jar; `--jar`, `--java`, `--iceberg-set KEY=VALUE`); `--mode` means the same as for Delta (`append`, or `overwrite-dates` to replace the dates in the input). A pack's child kinds (arrays of records, [BUILD_GUIDE section 8.1.4](BUILD_GUIDE.md#814-child-tables-an-array-of-records-as-a-kind-of-its-own))
are written beside their parent in all three stores.

**The business date from outside.** Each file is one kind and one business date: `--as-of`, else its `.ready` file's `business-date:`,
else its name's date (`ir-curve.2026-07-08.jsonl`: kind `ir-curve`, 2026-07-08), else the business today. A document's own date field never
decides; documents whose own date differs are loaded and counted (*1 row of ir-curve.2026-07-08.jsonl carried another date in BUILT_AT; loaded
under 2026-07-08*). `--date-from name` refuses a file whose name carries no date. `--mode` defaults to `append`. `lake build` and the data
inbox follow the same rules ([DATA_GUIDE.md section 2.8](DATA_GUIDE.md#28-feeds-the-table-and-business-date-of-a-file)).

The curves of the test data into the files store of the `curves-demo` pack made [above](#pack-check-lint--test--help-coverage-for-ci)
(its `ingest:` block gives the key `CURVE_ID` and the date `AS_OF`; `--kind` because the file names are not kinds):

```bash
# look first
python3 tools/drishti.py data ingest --from data/testdata/market_data/ir-curve --kind ir-curve \
    --pack data/build/curves-demo --store files --root data/build/files2 --dry-run
```

```text
kind                business date        rows   (dry run)
ir-curve            2026-07-08             28
ir-curve            2026-07-09             28
...
ir-curve            2026-09-30             28
total rows: 1680
```

```bash
python3 tools/drishti.py data ingest --from data/testdata/market_data/ir-curve --kind ir-curve \
    --pack data/build/curves-demo --store files --root data/build/files2
```

```text
  ir-curve 2026-07-08: 28 rows -> data/build/files2/curves-demo/2026-07-08/ir-curve.jsonl
  ir-curve 2026-07-09: 28 rows -> data/build/files2/curves-demo/2026-07-09/ir-curve.jsonl
  ...
  ir-curve 2026-09-30: 28 rows -> data/build/files2/curves-demo/2026-09-30/ir-curve.jsonl
kind                business date        rows
ir-curve            2026-07-08             28
...
ir-curve            2026-09-30             28
total rows: 1680
```

For Delta (`--store delta --lake DIR`, the default store) the console's interpreter has `deltalake` and `pyarrow` already.

`data ingest` and `data profile` take `-r`/`--recursive` to read the subfolders of a folder too.

### `data ingest --watch`: a drop folder that feeds the lake

Instead of `--from`, point `--watch` at a folder where files arrive (an export job, an SFTP drop). The watcher polls for
`*.jsonl`, waits until a file has stopped growing (size and mtime unchanged for `--stable-seconds`, default 2, so a file still being
written is never read), ingests each file **once** with the options you gave (`--pack` or `--domain`, `--store`, `--lake` or
`--root`...), and writes a state file (path, size, mtime, sha256) **only after the ingest succeeded**: a crash re-ingests the file
that was in flight and never skips one. A file whose content later changes (another sha256) is ingested again; one that was only
touched is not. A file that fails (a bad option, a full disk) is left where it is, logged, and tried again when it changes or on
the next run; bad lines are logged and make `--once` exit 1.

| Option | Meaning |
|---|---|
| `--watch DIR` | the drop folder (`-r` also looks in subfolders) |
| `--once` | one pass and exit, for cron; exit 1 if any file failed or had bad lines |
| `--interval S` | seconds between passes when watching (default 10) |
| `--stable-seconds S` | how long a file must stay unchanged before it is read (default 2) |
| `--done-dir DIR` | move each finished file here (a name clash gets a timestamp); without it the file stays and the state file marks it |
| `--state FILE` | the state file (default `<lake or files root>/.drishti-ingest-state.json`) |

The default mode of a watcher is `append` (each file is a new batch); use `--mode overwrite-dates` when every file holds complete
days, so a corrected file replaces its dates instead of adding to them. Real output:

```bash
python3 tools/drishti.py data ingest --watch drop --once --domain demo --key id --store files --root files --done-dir done
2026-10-05T16:44:48 INFO  watching drop for *.jsonl (mode append, state files/.drishti-ingest-state.json)
2026-10-05T16:44:48 INFO  new file reading.2026-10-05.jsonl (72 bytes): ingesting
2026-10-05T16:44:48 INFO  reading.2026-10-05.jsonl: 2 row(s) ingested
2026-10-05T16:44:48 INFO  reading.2026-10-05.jsonl: moved to done/reading.2026-10-05.jsonl
2026-10-05T16:44:48 INFO  pass finished: 1 file(s) ingested, 0 with problems
```

Cron: `*/5 * * * * cd /opt/drishti && python3 tools/drishti.py data ingest --watch /data/drop --once --pack config/packs/curves --lake /data/delta --done-dir /data/done`.
As a service run it without `--once`; Ctrl-C stops it cleanly.

### `data landed` and `data loads`: tell the server a batch landed

Your ETL loads the data; Drishti reads it where it lives. When a batch is in place, **one call** makes the server refresh what it caches, check
the data is readable for the date, evaluate the alert rules on it and tell the people the pack names. See
[DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed) for the concepts, the API, expectations and late data, and recipes (Airflow, cron, DishtaYantra).

```
drishti.py data landed --pack P --kind K --date D [--status ready|failed] [--rows N] [--rejected N]
                       [--batch ID] [--source S] [--note TEXT] [--json]
drishti.py data loads  --pack P [--kind K] [--date D] [--status ready|failed] [--limit N] [--expectations] [--json]
```

`--date` is `yyyy-MM-dd`, or `today` / `yesterday`. The same pack, kind, date and batch announced twice is recorded once (safe to retry). Exit
`1` when a `ready` load is **not verified** (the data is not readable for that date) or the server refuses it; `0` otherwise. It needs an
administrator, or a personal token with the `loads:write` scope (`403 DRS-5002 this token lacks the scope loads:write` otherwise).

```
$ python tools/drishti.py data landed --pack market_data --kind fx-spot --date 2026-10-05 --rows 840 --rejected 0 --batch eod-20261005-1
fx-spot for 2026-10-05 loaded: 840 rows, 0 rejected; 0 alerts fired
  load muwrjavp-5  status ready  verified verified  attempt 1
  record  ok      recorded
  refresh ok      caches dropped: demo, file
  verify  ok      80 fx-spot entities on 2026-10-05
  alerts  ok      0 alerts fired
  smoke   ok      opened 2 of 2 sample entities
  notices ok      1 person told
$ python tools/drishti.py data loads --pack market_data --limit 2 --expectations
received             kind              date        status        rows    rej  verified  alerts told  batch / source
2026-10-06 14:17:28  fx-spot           2026-10-05  ready          840      0  verified       0    1  eod-20261005-1
...
expectations:
  2026-10-06  fx-spot           by 23:59 America/New_York    failed
```

> `data ingest`, `data ingest --watch` and `pack make` stage data for a demo, a small team or a proof of concept. They are **not** a production
> ETL: in production your own ETL loads the store and ends by calling `data landed`.

### `data get`: a dataset as `.jsonl.gz` (Export data)

Export data (`EXPORT <GO>`) from a terminal: a dataset's rows on a date, the columns you choose and filter lines joined by AND, streamed to
a `.jsonl.gz` file (never held whole), as the token's user sees them. The rules (operators, masks, internal-only datasets, pushdown, the
audit) are in [DATA_GUIDE.md](DATA_GUIDE.md#6-export-data-download-a-dataset).

```
drishti.py data get [--json]                                    the datasets you may download: pack, format, dates held
drishti.py data get DATASET [--date D] [--columns A,B,C] [--where "LINE"]... [-o|--output FILE | -o -] [--count [--json]] [--wait]
```

- `--date` is `yyyy-MM-dd` (or `today` / `yesterday`), one the dataset holds; without it, its latest date.
- `--columns` comma-separated; without it, every column you may see (a masked column is left out).
- `--where` once per line: `"CURRENCY = USD"`, `"CURVE_TYPE != Projection"`, `"CURVE_TYPE in Government,Projection"`, `"INDEX contains SO"`,
  `"CALENDAR starts CAL-US"`, `"TEN_Y > 0.04"`, `"SLOPE_2S_10S < 0"`, `"SLOPE_2S_10S between 40 and 50"`, `"INTERPOLATION is empty"`,
  `"CALENDAR is not empty"`.
- `-o` the file (default `<dataset>_<date>.jsonl.gz`; `-` writes to standard output). The file appears only when the download is
  complete (it is written as `<file>.part` first); a refusal leaves no file.
- `--count` prints the selection in words, the SQL-like line, the row count and the estimated size, and downloads nothing.
- `--wait`: when the server is busy (`503 DRS-9503`, busy protection) the download waits the server's `Retry-After` and starts again by
  itself, three times at most, saying so in the server's words. `DRISHTI_WAIT_BUSY=1` does the same for every command
  ([OPERATIONS_GUIDE.md section 14.7](OPERATIONS_GUIDE.md#147-busy-protection-refuse-politely-never-fall-over)).

```
$ python tools/drishti.py data get ir-curve --date 2026-09-30 --columns CURVE_ID,CURVE_TYPE,CURRENCY,TEN_Y \
      --where "CURRENCY = USD" --where "CURVE_TYPE in Government,Projection" --where "TEN_Y > 0.03" --count
From ir-curve on 2026-09-30: 4 columns, rows where CURRENCY is USD, CURVE_TYPE is one of Government or Projection, and TEN_Y is greater than 0.03.
SELECT CURVE_ID, CURVE_TYPE, CURRENCY, TEN_Y
FROM ir-curve  -- 2026-09-30
WHERE CURRENCY = 'USD' AND CURVE_TYPE IN ('Government', 'Projection') AND TEN_Y > 0.03
rows <n> of <m>; about <b> bytes as .jsonl.gz; pushed down to the connector
$ python tools/drishti.py data get ir-curve --date 2026-09-30 --columns CURVE_ID,CURVE_TYPE,CURRENCY,TEN_Y \
      --where "CURRENCY = USD" --where "CURVE_TYPE in Government,Projection" --where "TEN_Y > 0.03"
ir-curve_2026-09-30.jsonl.gz: <b> bytes. From ir-curve on 2026-09-30: 4 columns, rows where CURRENCY is USD, ...
```

Exit `0`, `1` when the server refuses (an internal-only dataset where it is refused: `403 DRS-5002`; a date the dataset does not hold:
`400 DRS-4003`; a line it cannot read: `400 DRS-5001`; the server busy and no `--wait`, or still busy after three tries: `503 DRS-9503`),
`2` for a usage error. Every download is audited on the server.

### `testdata capture-market`: the market snapshot for offline demos

On a machine with internet, captures the news-and-markets pack's real quotes (the twenty companies, a year of daily bars) and
headlines (the companies and the fifteen topics) with the pack's two Python sources (`modules/news_and_events/python/quotes.py` and
`headlines.py`; no server), two seconds apart with backoff on 429, into
`data/testdata/news-and-markets/{quote,news}/<kind>.<date>.jsonl.gz` (`quote.2026-10-18.jsonl.gz`); `lake demo` then builds them into the tables `news-store`
serves offline (`DRISHTI_OFFLINE=true`). `--dry-run` lists the 91 ids without fetching. Everything else:
[data/testdata/README.md](../../data/testdata/README.md#the-market-snapshot-news-and-markets-offline).

```bash
python3 tools/drishti.py testdata capture-market
```

### `data roots`, `inspect`, `declare`, `tables`, `refresh`, `drop`: declared tables (preview)

Tables over files under an approved source root, as the token's user (the server checks `sources:declare:<root>` and the path; its refusals name no
server path). Outside the 1.0 promise. The design and the steps are in [DATA_GUIDE.md](DATA_GUIDE.md#declared-tables-point-at-a-file-preview).
The commands are registered by `tools/declaredcli.py` (the `data` group's declared-table part).

```
drishti.py data roots [--json]                                      the source roots you may declare under
drishti.py data inspect ROOT PATH [--rows N] [--json]               the columns found and a typed preview
drishti.py data declare NAME ROOT PATH [--type COLUMN=TYPE]... [--says WORDS] [--replace] [--shared] [--json]
drishti.py data tables [NAME] [--rows N] [--shared] [--json]        your declared tables and the shared ones; with a NAME its first rows
drishti.py data refresh NAME [--accept] [--shared] [--json]         read the file again; the drift in words
drishti.py data drop NAME [--shared] [--json]                       delete the declaration (the file is never touched)
```

### `data load`: the demo data, at three sizes

`data load --store <store>` builds the **demo data of the installed modules** in that store (`tools/storeload.py`): each installed pack's own samples as a history of business days, and the rows of any module that brings its own generator (`<module>/data/demo/rows.py --out DIR --days N --as-of DATE [--trades N]`, run with `DRISHTI_FRAMEWORK` set to this framework's folder, which writes `*.tar` files of `<table>/<YYYY-MM-DD>/` folders ending on the business day `--as-of`). `--trades N` is served by such a module alone; with none installed it is refused in words. Stores: `delta`,
`files`, `postgres`, `duckdb`, `iceberg`, `mongodb`, `redis`, `aerospike`, `cassandra`. A relative root or database means what it means
where you type the command. Each store's own options are in [section 15](#15-store-loaders-data-load); an option the store does not
take is refused (exit 2).

```bash
python3 tools/drishti.py data load --store files data/demo-files
```

`--dry-run` prints each step (the generators with the Python that runs `drishti.py`, the loader as a main class of the server jar in
`<home>/lib`, through the one Java of every tool) and runs nothing. The generators write under the data folder (`DRISHTI_DATA_DIR`, else
the repository's `data/`, which is not tracked) and never rewrite the shipped packs' samples. Each loader's heap is
`DRISHTI_LOADER_HEAP` (default `4g`). Its input is loader rows by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)):
the generators write tars of `<kind>/<YYYY-MM-DD>/` folders under `data/build/loader-rows/`, removed after the
load, and the loader files each row under its folder's date and says so.


**Which loader when.** `data ingest` is for a demo or a small team: use [`lake build`](#7-lake-a-large-json-export-into-a-delta-lake) instead for JSON
arrays, large files, classifier partitions or a lock and a run summary, and `data ingest --store files` for the File connector. The
store loaders `data load` runs are listed in [section 15](#15-store-loaders-data-load). From cron, `data ingest --watch DIR --once`
is a drop folder polled every few minutes (exit `1` when a file failed); `data landed` is the last step of any ETL job that loads a
store itself.

### `dataload`: the data inbox

The data inbox from the command line ([DATA_GUIDE.md section 7](DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load): files
dropped in a folder, loaded by the server; module `tools/dataloadcli.py`). Administrators; a token needs `loads:write` for `run`, `ready`,
`retry` and `undo`.

| Command | What it does |
|---|---|
| `dataload status [--json]` | the inbox on or off, the node, the next cycle, the folder lock's holder; every file waiting and why (ready, not stable yet, no `.ready` yet, refused at the next cycle), markers without a file; the failed files with their reasons; the last cycles (done, skipped and why, failed) with their files' outcomes and notices |
| `dataload run` | Load now: a cycle starts at once; while a run still loads none starts and it says *skipped: run 20261103T150000Z-drishti-main still loading (12 min)* (runs never overlap). `--wait` waits for the cycle and prints each file's outcome, rows and rejects with their reasons: exit 0 all loaded, 2 loaded with rejected rows, 1 a file failed (`--wait-seconds`, default 3600) |
| `dataload retry FILE` | a failed file and its `.ready` back into the inbox (an empty `.ready` when it had none); the next cycle, or `run`, loads it |
| `dataload ready --file F \| --inbox NAME [--table T --lake L --date D --mode append\|replace-date --key K --hold] [--new-table --pack P --kind K] [--check] [--push] [--yes-replace]` | Uploads a file (or takes one in `inbox/`), prints its exact `.ready`; `--check` prints the checks, `--push` pushes it (a refusal stops it, exit 1). `--yes-replace` says yes to a replace of rows already in the table. The token comes from the environment. Same endpoints as Admin → Data loads → Upload ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md) section 3.5) |
| `dataload undo LOAD [--lake NAME] [--yes]` | removes one load's rows from the lake it went to, found in the ledger |

```bash
python3 tools/drishti.py dataload status
python3 tools/drishti.py dataload run
python3 tools/drishti.py dataload retry ir-curve-2026-07-08.jsonl.gz
```

Exit codes: `0` done, `1` the server said no (a file that is not in `failed/`), `2` usage, `3` the inbox is off on every server (`DRS-1020`).

## 7. `lake`: a large JSON export into a Delta lake

| Command | What it does |
|---|---|
| `lake build` | a JSON export of any size into a Delta (or Iceberg) table, as a stream, with a lock, a log line and a summary (this section) |
| `lake scan` | what an export holds, and which fields make a good id, date and classifier ([7.1](#71-look-first-lake-scan)) |
| `lake status` | a lake's tables, its lock and its last runs ([7.7](#77-exit-codes-the-lock-the-log-and-the-summary)) |
| `lake publish` | a built day committed into a Delta table in S3 ([7.11](#711-lake-publish-a-built-day-into-a-delta-table-in-s3)) |
| `lake demo` | every demo lake from the committed test data ([7.10](#710-the-demo-lakes-lake-demo)) |
| `lake show`, `lake check` | the lakes and tables as the server reads them; connectors that name known lakes and lake files that match the disk |
| `lake maintain` | keeps a lake small and fast, on a timer ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md)) |
| `lake undo` | one load's rows removed by its load id ([DATA_LAKE_GUIDE.md section 5.5](DATA_LAKE_GUIDE.md#55-undo-a-load)) |
| `lake delete` | whole business dates removed from one table, one commit, then the server told ([7.15](#715-lake-delete-whole-business-dates-out-of-a-table)) |
| `lake memory` | the in-memory lake's stores, jobs and refills (`status`, `jobs`, `refill`; [the in-memory store](stores/memory.md)) |

The commands above are built from these scripts in `tools/lake/`; a person runs a command, and the script is the file to read when one does not behave:

| Script | What it is |
|---|---|
| `tools/lake/lakewheel.py` | finds the pinned Drishti Lake Python wheel (`lib/lake-wheel.pin`, the wheel in `lib/wheels`, or `LAKE_PYTHON` for development), checks its SHA-256 and puts it on the path; `python tools/lake/lakewheel.py` checks the install |
| `tools/sdkwheel.py` | the same for the Drishti API's Python wheel (`drishti-client`, the SDK `drishti_sdk`; `lib/api-wheel.pin`, or `DRISHTI_API_HOME`'s `python` folder for development, only when the variable is set); `python tools/sdkwheel.py` checks the install |
| `tools/wheelpin.py` | the one finder both use: the pin's version and SHA-256, never the newest file, no pip install |
| `tools/lake/deltaread.py` | how the Python tools read a Delta table's rows: through Delta Kernel, the reader the server uses |
| `tools/lake/hostdates.py` | Drishti's half of the business-date rule: the calendar day of a moment and the date of a load input (the rest of the rule is the Lake wheel's) |
| `tools/lake/storelakes.py` | the lake files of a demo stack that lives on one store (Delta, Iceberg, files, PostgreSQL, Aerospike): the committed `config/lakes` with `demo.yaml` made a lake of that store |
| `tools/lake/ownership.py` | the record of the tables `lake build` made (`_drishti-lake/tables-built.json`), so maintenance touches only those |
| `tools/lake/maintain.py` | `lake maintain` for Delta: retention, relayout, compaction, checkpoint and vacuum, through Drishti Lake's `LakeMaintain` |
| `tools/lake/maintain_iceberg.py` | the same steps for an Iceberg lake, each one Iceberg commit |
| `tools/lake/maintain_rows.py` | row retention (`retention: {ttl, on, max-rows}`) as a step of `lake maintain` |
| `tools/lake/maintapi.py` | the server's lake maintenance entry: a verb, a JSON request, a JSON answer (settings, schedules, due schedules, a run), started as a supervised job by `server/lakes/maintain`; not a command to type |
| `tools/lake/maintconfig.py` | the maintenance YAML (`lake maintain --config`, Admin -> Lakes) and the history of runs |
| `tools/lake/maintschedule.py` | what the schedules last did and the `after-build` event, for the server's lake maintenance (a timed schedule's cron text is read and fired by Drishti Jobs) |
| `tools/lake/samplefeed.py` | the file connector's sample feed (`<data>/feeds/fixing.jsonl`, the rate fixing series `FIX SOFR-HISTORY` opens), written by `lake demo` beside the lake |

`drishti.py lake build` reads an export of any size (a JSON array, pretty-printed or on one line, JSON Lines, either gzipped, one
file or a folder of them, or a `.zip`, `.tar.gz`, `.tgz` or `.tar` archive of them) **as a stream**, and writes it as a Delta table
the Delta connector reads:

* one row per document: `id` (`--key`, a dotted path), `doc` (the **whole** document as JSON: nested arrays such as `POINTS[]` and
  `FORWARDS[]` stay inside it, as the Sutras expect), `business_date` (each file's: `--as-of`, else its `.ready` file's
  `business-date:`, else its name's date, `ir-curve.2026-07-08.jsonl.gz`, else the business today; a document's own `--date` field is only
  counted when it differs: [DATA_GUIDE.md section 2.8](DATA_GUIDE.md#28-feeds-the-table-and-business-date-of-a-file));
* partitioned by `business_date` and then any number of **classifier** columns (`--partition-by CURRENCY[,CURVE_TYPE...]`, up to
  four), as Hive folders `business_date=2026-10-16/CURRENCY=USD/`;
* **promoted** columns (`--promote INDEX,CURVE_TYPE,TEN_Y`): real columns a reader filters on without parsing the
  document (DOUBLE when every value is a number, else STRING);
* at `<lake>/<domain>/<kind>/`, the folder a Delta connector with `root: <lake>` and `domain: <domain>` reads for that kind.

**With a lake file** (`--lake NAME`, a lake of `config/lakes/`: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)) the table's place, partitions, promoted
columns, vectors, id, date, latest-by and load mode come from the file, read by the one lake reader (`tools/lake/lakeconfig.py` runs
lake-io's `LakesCli`). A pack's own recommended entries (its `pack.yaml` `lake:` block) and its templates' `lake: demo` and `lake-tables:` are read and written by `tools/packlake.py`, the one module the pack generators and every tool that reads a template's layout share. A `--partition-by`, `--promote`, `--vector` or `--key` that says otherwise is refused, naming both; a kind
the file has no entry for is refused. `--lake-root DIR` writes the same layout under another folder (a scratch or test lake). `--lake DIR`
alone (a folder, no lake file): the options and the pack decide. A table whose lake file says `load-mode: append` is written by the parallel
loader only (`--engine java --batch-id ID`: the batch recorded in each date's commit, never appended twice); the Python path refuses it.

```bash
python3 tools/drishti.py lake build --from drop/ir-curve.2026-10-28.jsonl.gz --as-of 2026-10-28 --pack modules/market_data/packs/market_data \
    --kind ir-curve --lake demo                          # the table's place, partitions and promoted columns, as config/lakes/demo.yaml says
python3 tools/drishti.py lake show                       # every lake and table as the server reads them
python3 tools/drishti.py lake check                      # connectors name known lakes; lake files match the tables on disk
```

Memory stays flat: documents are decoded one at a time, staged on disk per business date and partition, and written in batches
bounded by rows (`--batch-rows`, 50,000) and bytes (`--batch-mb`, 128). The staged rows, and the Java writer's own temporary
files, go in a folder beside the lake (never the system temp folder), removed when the run ends. Sizing a large load: [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md).

**Archives.** An archive is read in place, its JSON Lines members in name order, by the rule every loader shares
([DATA_GUIDE.md section 2.7](DATA_GUIDE.md#27-archives-zip-and-tarballs)): other members are skipped with a note; a build writes one
table, so an archive's folders, if it has any, must all be that table's name (`--table`, else the kind), and any other folder is
refused and named; an archive that breaks Lake's archive rule is refused whole before a row is read ([LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md#rules-that-apply-to-every-load)). A reject names its member:
`curves.zip!/part-2.jsonl:14`.
`tools/samplegen/load_rows.py --rows` takes a tar of lake rows, a `<table>/<YYYY-MM-DD>/` folder per table and date.

### 7.1 Look first: lake scan

`lake scan` reads the export as a stream and lists every field (dotted paths to depth 3; arrays are counted, not entered), how
often it is present, its types and most frequent values, then suggests an id, a business date and classifiers:

```
$ python3 tools/drishti.py lake scan data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz
documents: 28
field                              present  distinct  types / most frequent values
CURVE_ID                                28        28  text  CRV-AUD-BASIS(1), CRV-AUD-GOVT(1), CRV-AUD-OIS(1), CRV-AUD-PROJ(1)
CURRENCY                                28         7  text  AUD(4), CAD(4), CHF(4), EUR(4)
CURVE_TYPE                              28         4  text  Cross-currency basis(7), Government(7), Discount (OIS)(7), Projection(7)
INDEX                                   28         7  text  AONIA(4), CORRA(4), SARON(4), ESTR(4)
TEN_Y                                   28        28  number  0.038427(1), 0.037027(1), 0.038227(1), 0.038827(1)
SLOPE_2S_10S                            28         7  number  46.3(4), 47.0(4), 49.9(4), 41.6(4)
AS_OF                                   28         1  text  2026-07-08(28)
POINTS                                  28         0  array  
FORWARDS                                28         0  array  
INTERPOLATION                           28         1  text  Log-linear on discount factors(28)
DAY_COUNT                               28         1  text  ACT/365F(28)
CALENDAR                                28         4  text  CAL-GBLO(8), CAL-USNY(8), CAL-EUTA(8), CAL-JPTO(4)
FIXING_INDEX                            28         7  text  FIX-AONIA(4), FIX-CORRA(4), FIX-SARON(4), FIX-ESTR(4)
BUILT_AT                                28         1  text  2026-07-08T18:02:41Z(28)
SOURCES                                 28         0  array  
suggested --key CURVE_ID   --partition-by: CURVE_TYPE, CURRENCY, CALENDAR   the rows' date field: AS_OF (counted only: the business date is the file name's or --as-of)
```

A blank value is shown as `()` with its count. The id is a field present in (nearly) every document with every value different;
the rows' date field ranks names such as *business*, *cob*, *as of* and *snapshot* first, and is only reported: a load takes its
business date from outside the rows ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)), the file's name
(`ir-curve.2026-07-08`) or `--as-of`; the classifiers are text fields rarely blank with 2 to 40 values, *product* and *type* first.
The walk-through below uses `--as-of` for another day, 2026-09-22.

### 7.2 The first load

```
$ python3 tools/drishti.py lake build --from data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz \
    --kind ir-curve --key CURVE_ID --as-of 2026-09-22 --partition-by CURRENCY --promote INDEX,CURVE_TYPE,TEN_Y \
    --lake lake --domain market
engine: java-loader (the parallel lake loader (the default engine))
business date  CURRENCY               rows
2026-09-22     AUD                      4
2026-09-22     CAD                      4
2026-09-22     CHF                      4
2026-09-22     EUR                      4
2026-09-22     GBP                      4
2026-09-22     JPY                      4
2026-09-22     USD                      4
documents read: 28, rows written: 28, rejected: 0
  business date 2026-09-22 from the command line: ir-curve.2026-07-08.jsonl.gz
summary: lake/_drishti-lake/runs/<run>.json
<time> lake-build ok exit=0 run=<run> domain=market kind=ir-curve engine=java-loader mode=append rows=28 rejected=0 dates=1 partitions=7 seconds=<s>
```

The last line is **the** log line of the run (also appended to `<lake>/_drishti-lake/runs.log`): one line per run, whatever
happened, for a scheduler's log and for `grep`. `--dry-run` reads and counts and writes nothing; `-q` prints only the log line;
`--json` prints the whole summary. With the server jar built (a fresh clone after step 2 of the quick start) the builder picks
Drishti's own writer; without it, `deltalake` (section 7.6).

The run also leaves `<data>/bi-store/lake-rebuilt.json` (it was given no `--signal`): a server started afterwards clears the BI columns and
rollups it had read from a lake, so it never answers from the data before this build; `--no-stamp` leaves none (section 7.8).

### 7.3 The next day, with rejects

The next day's file holds that day's 28 curves. Two bad lines added at its end show what a reject looks like:

```
$ (zcat data/testdata/market_data/ir-curve/ir-curve.2026-07-09.jsonl.gz; echo '{"CURRENCY": "USD"}'; echo 'not json') | gzip > day2.jsonl.gz
$ python3 tools/drishti.py lake build --from day2.jsonl.gz --kind ir-curve --key CURVE_ID --as-of 2026-09-23 --partition-by CURRENCY \
    --promote INDEX,CURVE_TYPE,TEN_Y --lake lake --domain market
engine: java-loader (the parallel lake loader (the default engine))
business date  CURRENCY               rows
2026-09-23     AUD                      4
2026-09-23     CAD                      4
2026-09-23     CHF                      4
2026-09-23     EUR                      4
2026-09-23     GBP                      4
2026-09-23     JPY                      4
2026-09-23     USD                      4
documents read: 30, rows written: 28, rejected: 2
  rejected 1: no id (field 'CURVE_ID' is missing or empty)
  rejected 1: not JSON (<the parser's words>)
    e.g. day2.jsonl.gz:29: no id (field 'CURVE_ID' is missing or empty)
    e.g. day2.jsonl.gz:30: not JSON (<the parser's words>)
  business date 2026-09-23 from the command line: day2.jsonl.gz
summary: lake/_drishti-lake/runs/<run>.json
<time> lake-build partial exit=2 run=<run> domain=market kind=ir-curve engine=java-loader mode=append rows=28 rejected=2 dates=1 partitions=7 seconds=<s>
```

A reject never stops the run: it is counted per reason, the first 50 are kept with where they were (`file:line` for JSON Lines,
`file[n]` for an element of an array), and the run exits `2` so a scheduler can tell "loaded, look at the rejects" from "all
good". The reasons: not JSON, not a JSON object, no id, an id that is an object, no business date, a date that is not a date
(ISO dates and date-times, `yyyymmdd` as text or a number are dates).

**Duplicates: one rule for both paths.** When the same record (the same id on the same business date) appears more than once in
one load, **the latest wins**: the copy with the latest `COMPUTED_AT` is kept (`--latest-by FIELD` or the pack's `ingest.<kind>.latest-by`
names another ISO-timestamp field; `--latest-by ''` turns it off); without one, or on a tie, **the last one read** is kept, in one
deterministic order: the input files sorted by their path (whatever order `--from` names them; `day.jsonl` sorts before
`day.jsonl.gz`), then line order. A copy with a timestamp beats one without. The other copies are dropped and **counted**:
`duplicates` (per date) in the summary, with up to ten `duplicateExamples` (`date`, `kept` and `dropped` as `file:line`), and a line
each on the console. Duplicates **never fail a load** and do not change the exit code; `accepted` still counts every valid document,
`rows` counts what was written. The parallel loader (section 7.13) applies the identical rule, so both paths write the same table.
The timestamp is ISO-8601 text (a date, or a date-time with optional seconds, fraction and offset; no offset is UTC); any other value
counts as none.

### 7.4 Re-running a day: `--mode overwrite-dates` replaces that day only

The default mode adds the rows, so the same file run twice gives its rows twice. `--mode overwrite-dates` makes a re-run safe:

```
$ python3 tools/drishti.py lake build --from data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz ... --lake lake --domain market --mode overwrite-dates -q
<time> lake-build ok exit=0 run=<run> domain=market kind=ir-curve engine=java-loader mode=overwrite-dates rows=28 rejected=0 dates=1 partitions=7 seconds=<s>
$ find lake -maxdepth 4 -type d | sort
lake
lake/_drishti-lake
lake/_drishti-lake/runs
lake/market
lake/market/ir-curve
lake/market/ir-curve/business_date=2026-09-22
lake/market/ir-curve/business_date=2026-09-22/CURRENCY=AUD
...
lake/market/ir-curve/business_date=2026-09-22/CURRENCY=USD
lake/market/ir-curve/business_date=2026-09-23
lake/market/ir-curve/business_date=2026-09-23/CURRENCY=AUD
...
lake/market/ir-curve/business_date=2026-09-23/CURRENCY=USD
lake/market/ir-curve/_delta_log
```

| `--mode` | What a run does to the dates in its input | Re-run safe |
|---|---|---|
| `append` (the default without a lake file) | adds the rows | no: a re-run adds them again |
| `overwrite-dates` | replaces every partition of each business date present; every other date is kept | yes |
| `overwrite-partitions` | replaces only the (date, classifier values) present: a file per currency per day replaces only its own currency | yes |

With `--lake NAME` (a lake file of `config/lakes/`) a run without `--mode` takes the mode of the table's entry: `overwrite-dates`, or `append` when the entry says `load-mode: append`; a `.ready` file's `mode:` and `--mode` win. `--format iceberg` writes `overwrite-dates` only.

A table keeps the partitioning it was created with; a run that asks for another fails before reading anything:

```
$ ... lake build --from data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz --kind ir-curve --key CURVE_ID --as-of 2026-09-22 --partition-by CALENDAR --lake lake --domain market
lake build: lake/market/ir-curve is partitioned by [business_date, CURRENCY], this load by [business_date, CALENDAR] (give the table's partition-by, or write a new table)
engine: java-loader (the parallel lake loader (the default engine))
summary: lake/_drishti-lake/runs/<run>.json
<time> lake-build failed exit=1 run=<run> domain=market kind=ir-curve engine=java-loader mode=append seconds=<s> error="lake/market/ir-curve is partitioned by [business_date, CURRENCY], this load by [business_date, CALENDAR] (give the table's partition-by, or write a new table)"
```

### 7.5 Iceberg instead of Delta: `--format iceberg`

Delta is the default format of `lake build` and of every pack. `--format iceberg` writes the same staged rows into an Apache Iceberg
table `<lake>/<domain>/<table>` with Drishti's Iceberg loader (in the server's exec jar; `LAKE_CLASSPATH` in development):
the documents, the promoted columns and the vector columns (`--vector NAME`: `list<double>`) exactly as for Delta. Only
`overwrite-dates` (each business date of the input replaces that date in one Iceberg commit); `--partition-by` columns are kept as
columns, the table being partitioned by business date alone. `--lake s3://bucket/prefix` writes to S3 (staged in a local scratch
folder, no run record in the lake), and `--iceberg-set KEY=VALUE` (repeatable) passes any loader setting (`s3.region`, or a REST catalog
such as AWS Glue: `catalog=rest`, `uri=…`, `warehouse=…`, `catalog.rest.signing-name=glue`). The build record makes the table Drishti's
to maintain ([OPERATIONS_GUIDE.md › Lake maintenance: Admin → Lakes → Maintain and `lake maintain`, section 16.3](OPERATIONS_GUIDE.md#163-iceberg-lakes)).

```bash
python3 tools/drishti.py lake build --from data/testdata/market_data/ir-curve/ --pack modules/market_data/packs/market_data \
    --kind ir-curve --lake data/iceberg --format iceberg
```

### 7.6 The lake writers: `--engine`

`lake build` and `lake demo` take `--engine` with the choices `auto` (the default: the parallel Java loader first), `deltalake` and `java` (the loader required: it fails when the jar is missing); the first line of the
output says which ran and why.

| Value | What writes the table |
|---|---|
| `java` | the parallel lake loader, Drishti Lake's Java loader started from the server's exec jar: every stage multi-threaded, memory bounded, one commit per business date, Delta or Iceberg, from a folder or `s3://` (section 7.13) |
| `deltalake` | the Python path (Drishti Lake's `drishti_lake` and the `deltalake` package), for a machine without the jar |
| `auto` (default) | the parallel Java loader when the exec jar (or `LAKE_CLASSPATH`) carries it, else `deltalake`, in both `lake build` and `lake demo`. `lake build` goes straight to the Python-side engines for an input that is not JSON Lines or a `--mode` other than `overwrite-dates` or `append`. When the jar is missing the first line names the jar looked for (for example `<home>/lib/drishti-server-*-exec.jar (no jar matches)`) and the engine it fell back to |

All of them write the same table and obey the same rules and guards (the business date of a file, replace and append, the future-date, zone and drop
guards, one archive rule): they are written once, in Lake's [LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md) and [PYTHON.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/PYTHON.md). The Delta protocol itself
is Lake's ([the Delta store](stores/delta.md#9-features-and-limits)).

### 7.7 Exit codes, the lock, the log and the summary

| Exit | Meaning | What a scheduler should do |
|---|---|---|
| `0` | written, nothing rejected (and, with `--signal`, the server was told) | nothing |
| `2` | written, but some documents were rejected, or the data-load signal failed | alert someone to read the summary's `rejects` (or re-send the signal: `drishti.py data landed`) |
| `1` | failed: nothing was committed for the table (a bad option, an unreadable file, another partitioning, the engine failed) | alert; fix and re-run (safe) |
| `3` | another load of the same table is running (or `lake maintain` holds the lake) | try again later; never kill the other run |

**The lock.** One load per **table** at a time; loads of different tables of one lake run side by side (the curves and the FX rates
as they land, under one root). A load takes a shared lock on `<lake>/_drishti-lake/lock` and an exclusive one on
`<lake>/_drishti-lake/locks/<domain>/<table>.lock`; `lake maintain` takes the lake's lock exclusively, so it waits for every load
and no load starts while it runs. The operating system releases a lock when the process ends, so a run that crashed or was killed
never blocks the next one; the table's lock file names the holder. On Windows, whose file locks have no shared mode, a load takes
the whole lake (loads there run one after another). A second load of the same table, started while the first still runs, ends with exit 3 and this log line


```
<time> lake-build locked exit=3 run=<run> domain=market kind=ir-curve mode=append seconds=<s> error="table market/ir-curve is locked by {\"pid\": <pid>, \"host\": \"<host>\", \"since\": \"<time>\"}"
```

and the curves and the FX rates loaded side by side into one lake finish independently, each with its own log line:

```
<time> lake-build ok exit=0 run=<run> domain=market kind=ir-curve engine=java-loader mode=append rows=28 rejected=0 dates=1 partitions=7 seconds=<s>
<time> lake-build ok exit=0 run=<run> domain=market kind=fx-spot engine=java-loader mode=append rows=<n> rejected=0 dates=1 partitions=<p> seconds=<s>
```

**The log and the summary.** Every run appends its log line to `<lake>/_drishti-lake/runs.log` and writes its summary to
`<lake>/_drishti-lake/runs/<run>.json` and `<lake>/_drishti-lake/last-run.json` (and `--summary FILE`). Staged rows go to
`<lake>/_drishti-lake/staging/<run>/` while the run lasts and are removed after it (`--keep-staging` keeps them); a crashed run's are
removed by the next run, which holds the lock. With `--lake NAME` (a lake of `config/lakes/`) a run refused before its table is known (a `--partition-by` that contradicts the lake file, a kind it has no entry for, a lake file that cannot be read) keeps its summary in the lake's own folder (`--lake-root`, else the root of the lake file) or, when that is not known, under `<data>/lakes/<name>/_drishti-lake/`: never in a folder of the current directory. A summary (the run of 7.3, with the run id, timings, sizes and the loader's throughput and memory figures elided; every key the run has is not listed):

```json
{
 "run": "<run>",
 "startedAt": "<time>",
 "status": "partial",
 "dryRun": false,
 "mode": "append",
 "modeFrom": "the load rules' default",
 "pack": null,
 "domain": "market",
 "kind": "ir-curve",
 "key": "CURVE_ID",
 "promote": ["INDEX", "CURVE_TYPE", "TEN_Y"],
 "partitionBy": ["CURRENCY"],
 "date": null,
 "asOf": "2026-09-23",
 "table": "lake/market/ir-curve",
 "format": "delta",
 "engine": "java-loader",
 "engineWhy": "the parallel lake loader (the default engine)",
 "rows": {"2026-09-23": 28},
 "partitions": [
  {"date": "2026-09-23", "values": {"CURRENCY": "AUD"}, "rows": 4},
  {"date": "2026-09-23", "values": {"CURRENCY": "CAD"}, "rows": 4}
 ],
 "documents": 30, "accepted": 28, "rejected": 2,
 "rejects": {
  "byReason": {"no id (field 'CURVE_ID' is missing or empty)": 1, "not JSON (<the parser's words>)": 1},
  "first": [{"where": "day2.jsonl.gz:29", "reason": "no id (field 'CURVE_ID' is missing or empty)"},
            {"where": "day2.jsonl.gz:30", "reason": "not JSON (<the parser's words>)"}],
  "file": "<lake>/_drishti-lake/staging/market--ir-curve/<run>/rejects.jsonl"
 },
 "duplicates": {}, "duplicateExamples": [], "latestBy": "COMPUTED_AT",
 "files": [{"file": "<path>/day2.jsonl.gz", "bytes": "…", "compression": "gzip"}],
 "fileDates": [{"file": "day2.jsonl.gz", "date": "2026-09-23", "source": "given", "dateText": "2026-09-23 from the command line", "rows": 30, "otherDateRows": 0}],
 "commit": {"commits": 1, "dates": {"2026-09-23": {"version": 1, "files": "…", "rows": 28, "bytes": "…"}}, "files": "…"},
 "columns": {"partition": ["CURRENCY"], "types": {"id": "string", "doc": "string", "business_date": "date", "CURRENCY": "string", "INDEX": "string", "CURVE_TYPE": "string", "TEN_Y": "double", "_load_id": "string", "_source_file": "string"}},
 "timings": {"readSeconds": "…", "writeSeconds": "…", "totalSeconds": "…"},
 "exitCode": 2,
 "peakMemoryMb": "…"
}
```

`lake status` reads them back, lists the lake's tables and says whether a run holds the lock now:

```
$ python3 tools/drishti.py lake status --lake lake
tables (1):
  table            rows  files  size  partitions      dates  latest date  last build
  market/ir-curve  56    <n>    <s>   14 (CURRENCY)   2      2026-09-23   <time>
lock: free
runs (<n> logged, last <n>):
  <the log line of each run, oldest first>
last run: ok (exit 0), summary lake/_drishti-lake/last-run.json
```

### 7.8 A pack, a connector and the data-load signal

With `--pack DIR` the builder takes from the pack's `pack.yaml` what it declares: the lake and the table of its Delta connector (`settings.lake` and
`settings.lake-tables`, or `settings.domain` and `settings.layout.<kind>.columns` for a connector that names a lake folder), and the key, date and flattened
fields of its `ingest:` block (written by `pack make` and `pack new`, so `--key` may be left out). Options on the command line win.

```yaml
# modules/market_data/packs/market_data/pack.yaml (the parts lake build reads; one Delta connector for the pack's kinds)
connectors:
  market-store:
    plugin: delta
    kinds: [ir-curve, repo-curve, fx-spot, ...]
    settings:
      lake: demo
      lake-tables: market.ir-curve,market.repo-curve,market.fx-spot,...
```

The connector names the lake `demo` and one table per kind (`market.ir-curve` is the table `market/ir-curve` in `config/lakes/demo.yaml`),
so a run for the kind `ir-curve` takes its table, its id and its promoted columns from the lake file. As a dry run, which reads and counts and
writes nothing (the summary says `"status": "dry-run"` and the 28 documents):

```bash
python3 tools/drishti.py lake build --from data/testdata/market_data/ir-curve/ir-curve.2026-07-08.jsonl.gz \
    --pack modules/market_data/packs/market_data --kind ir-curve --as-of 2026-09-22 --lake demo --dry-run --json
```

In production the same run names the real lake and tells the server (the ETL's last step):

```bash
python3 tools/drishti.py lake build --from /srv/drop/ir-curve.2026-10-16.json.gz --pack modules/market_data/packs/market_data --kind ir-curve \
    --key CURVE_ID --as-of 2026-10-16 --partition-by CURRENCY --lake /srv/drishti/delta \
    --signal http://drishti.internal:18480 --token-file /etc/drishti/loads.token
```

The connector reads the lake once its file says so (Admin → Connectors, or `drishti.py connector apply market-store.yaml`):

```yaml
# config/connectors/market-store.yaml (a site's own connector file; yours to edit)
plugin: delta
settings:
  lake: demo
  lake-tables: market.ir-curve,market.fx-spot
```

`--signal URL` then tells **that** server (it is never a default) that each business date landed: `POST /api/v1/packs/{pack}/loads`
with the rows, the rejects and the run as the batch id, so the server refreshes, verifies, checks its expectations and alerts, and
tells people ([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)). The pack's name comes from `--pack`, or `--pack-name` without a pack folder. The
token needs the `loads:write` scope; it is read from `--token-file` or `DRISHTI_TOKEN` and never printed or written to the summary.
A signal that fails leaves the data written and makes the run exit `2`. Without `--signal`, or when it fails, the run leaves
`<bi-store>/lake-rebuilt.json` (the BI store: `DRISHTI_ITEMS_STORE`, else `<data>/bi-store`), so the server's next start clears the BI columns
and rollups it read from the lakes; a running server also notices a rebuilt date by itself (its Delta files changed) and reads it again.
`--no-stamp` leaves no stamp.

### 7.9 The same in the browser

Admin → Data loads → **Load a file into a lake** ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md)) runs this builder on the console's machine with the choices made on
the page, then binds the lake to the pack's connector and sends the signal as the administrator who started it.

### 7.10 The demo lakes: lake demo

`drishti.py lake demo` (run configuration **Drishti: build demo lakes**) is `lake build` run for every dataset and business day of the
committed test data, `data/testdata`: the shipped packs' tables under `data/delta/demo` (the demo lake's own folder), the sixty days moved to end on today's
business date (`--as-of data` keeps the files' own dates), the connector files checked, the next steps printed. `--only PREFIX` builds
some datasets, `--keep-other-dates` keeps a dated table's other business dates (each date written is replaced) instead of
rebuilding the table, `--lake DIR` another folder (the connector files then point there), `--with-real FILE[,FILE]` adds real extracts to the
local lake only. The sample feed the `file` connector serves (`feeds/`) and the staging go to the server's data folder: `--data-dir DIR`, else
`DRISHTI_DATA_DIR`, else the folder holding the lakes' `delta/` folder (`--lake /srv/data/delta/demo`: `/srv/data`), else `data/`, so a
server on another data folder finds its feeds (`make_data.py --data-dir DIR` does the same). It then tells the server the lakes changed: the data-load signal for every table and date to `--server` (default
`DRISHTI_SERVER`, then the settings file's; a token with `loads:write` from `--token-file` or `DRISHTI_TOKEN`), or, with no server
named, the stamp of section 7.8 (no server is ever told by default); `--no-signal` does neither, and `--signal-once` tells each table once, for its newest date, instead of
each table and date (a running server reads the older dates again by itself). The
summary says how many signals the server took, how many it **refused** (an HTTP error; the token hint only for 401 and 403) and how
many it **did not answer** within 30 s (busy, not a refusal), and how long the signals took beside the build. Everything about the data and the five-step quick start is in [data/testdata/README.md](../../data/testdata/README.md).

**More test data in the same build.** `--add-testdata FOLDER|MODULE` (repeatable) builds another test data folder's datasets together with
`--testdata`, never instead of it. The value is a folder holding a `testdata.yaml`, or the id of an installed module that ships a `testdata/`
folder; so `lake demo --add-testdata <module>` builds the framework's test data and the module's own lakes in one run. A dated dataset needs
the same business dates as the base test data; two datasets that fill the same pack, kind and connector are refused. `--as-of today` ends the
lake on the server's fixed business today (`DRISHTI_BUSINESS_TODAY`, else `drishti.business-date.today`) when one is set, so the lake and the
server agree on today.

`drishti.py testdata capture-market` refreshes the committed market snapshot that `lake demo` builds for offline demos
(`data/testdata/news-and-markets/{quote,news}`): it fetches the twenty companies'
quotes with a year of daily history (`--range`) and the companies' and topics' headlines with the pack's Python sources,
politely (`--delay`); `--only quote|news` takes one of the two, `--dry-run` says what it would fetch. It needs internet;
the snapshot it writes is real data from Yahoo Finance and Google News, for internal demos only.

Further options:

| Command | Options |
|---|---|
| `lake build` | `-r`/`--recursive` (subfolders too), `-q`/`--quiet` (the one log line only), `-v`/`--verbose` (progress on standard error); `lake scan` takes `--recursive` too |
| `lake demo` | `--lake-name NAME` (the lake file that gives each table its layout, `demo`), `--connectors-dir DIR`, `--jobs N` (datasets at once), `--memory-mb MB` (the loaders' heaps together), `--exposure demo\|ten-thousand\|committed` (how the generated datasets are made), `-q` |
| `lake demo-all` | `lake demo`, then your own system's files: `--endur-dir DIR` or `--source-dir DIR` (with `--system`), `--files-only`, `--keep-synthetic` (`--keep-synthetic-endur`), `--connectors-dir DIR` |
| `lake check` | `--connectors-dir DIR` |
| `testdata capture-market` | `-q`/`--quiet` |

`lake publish --no-check-files` (next section) skips the check that every file is in the target.

A nightly `lake build` from cron or a systemd timer, safe re-runs and what a scheduler does with each exit code are in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md).

`tools/lake/stack_parity.py` proves that the one source plugin gives the same data over both stores: the same demo load is built into
Delta and into Iceberg (`lake demo --store all=iceberg`), a server is started over each, and every table and business date is compared by
its row count and the SHA-256 of its sorted rows (with `--var`, a module's risk answer is compared bit for bit, and against the last release's with
`--baseline`). Exit 0 means the checksums are equal; the first difference is printed and the run stops there.

### 7.11 lake publish: a built day into a Delta table in S3

`lake build` writes tables on local disk or a network file system (EFS) only: its lock, its staging and Drishti's Java writer are
local. A lake in Amazon S3 is loaded in two steps: `lake build` into a fresh scratch lake, then the scratch table's data files are
copied to the S3 table's folder (`aws s3 sync`, without `_delta_log/`) and `lake publish` commits them:

```bash
python3 tools/drishti.py lake publish --from /scratch/run-1/market/ir-curve \
    --to s3://acme-drishti-prod-lake/lake/market/ir-curve --dates 2026-10-20 --storage-option AWS_REGION=eu-west-2
lake publish: ok exit=0 published <n> file(s), <bytes> bytes, dates 2026-10-20 to s3://acme-drishti-prod-lake/lake/market/ir-curve version=<v>
```

It reads the scratch table's log (paths, sizes, partition values, row counts, the id and promoted-column statistics), checks that
every file is in the target with its size, and makes **one** commit: with `--mode overwrite-dates` (the default) the dates' old
files are removed and the new ones added, so a reader sees the old day or the new day; `overwrite-partitions` replaces only the
partitions carried; `append` adds. A new table is created with the scratch table's schema, partitioning and statistics columns, a
checkpoint every `--checkpoint-interval` (10) commits, and `--log-retention-days` (30) and `--deleted-file-retention-days` (7).
Commits use S3 conditional writes (deltalake 1.x; no DynamoDB lock) and retry a lost race `--commit-retries` (20) times;
`AWS_S3_ALLOW_UNSAFE_RENAME=true` is refused. A day whose columns differ from the table's is refused, naming the columns.
`--dry-run` checks everything and commits nothing; `--list-files` prints the data files the publish needs; `--signal` sends the
data-load signal as `lake build` does. Exit: 0 ok, 1 failure (nothing committed), 2 committed but the signal failed, 3 nothing to
publish for the dates asked.

`deploy/aws/delta-lake/load-day.sh` runs the three steps per table under a per-table lock; the whole AWS setup, sizing past 200 TB
and the runbooks are [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#13-the-delta-lake-in-s3-at-scale). Tested by `tools/lake/test_publish.py` (a local
folder stands in for S3) and on S3 simulators by `tools/lake/test_s3_simulators.py` (section 7.12). With `--storage-option
AWS_ENDPOINT_URL=…` (MinIO, an S3-compatible store) the file check goes to that endpoint with those keys, as the commit does.

### 7.12 The S3 tests: S3Mock, moto and MinIO

`tools/lake/s3sim.py` starts the S3 simulators (moto, MinIO) for these tests.

Three S3 simulators, none needing Docker. Each suite prints which conditional writes its simulator covered
(`[S3 conditional writes] …: create-only covered, update-if-match covered, delete-if-match covered, racing writers …`) and skips,
with the reason, what the simulator does not honour.

| Simulator | What it tests | Runs on |
|---|---|---|
| Adobe S3Mock 4.12.4, in the test JVM (Maven test dependency) | the content store's S3 contract; the Iceberg native engine's table on S3 | Linux and Windows |
| moto 5.2.3 (`moto[server]`, pure Python, started with the tests' own Python) | Delta on S3 through deltalake's storage options; `lake publish` on S3 (new table, a day restated, a missing file refused, three publishes at once) | Linux and Windows |
| the MinIO server binary | all of the above, the most faithful | Linux only: skipped on Windows, offline, or when no binary can be had |

```bash
# Java: the content store and the Iceberg table on S3Mock (and MinIO when it can run)
./mvnw -q -pl :drishti-identity,plugins/drishti-plugin-lake -am test \
  -Dtest='S3ContentStoreTest,S3MockContentStoreTest,MinioContentStoreTest,NativeOnS3SimulatorTest' -Dsurefire.failIfNoSpecifiedTests=false
# Python: moto (once, into the Python you test with: python3 -m pip install "moto[server]==5.2.3")
python3 -m unittest -v tools/lake/test_s3_simulators.py
```

On Windows: `mvnw.cmd` and `py` instead (see the QA guide). MinIO: give the tests a binary
with `DRISHTI_MINIO_BIN=/path/to/minio` or put one in `tools/cache/minio/` (git-ignored); MinIO serves no community
binaries, so the default download answers `410 Gone` and the MinIO tests skip saying so. The drill runs all three (the Java ones in its
verify, the Python one with uv).

### 7.13 The parallel lake loader

The **parallel lake loader** (`--engine java`, and what `--engine auto`, the default of `lake build` and `lake demo`, tries first; module `lake-load`, in the server's exec jar) is made for loads the Python path cannot carry (very large exports: tens of GB of JSON Lines). It does the whole build in Java: readers, parsers and writers
on every core, memory bounded by `memory.budget-mb` whatever the input's size (rows that do not fit are sorted and spilled to disk), Delta
or Iceberg, from a folder or `s3://`, **one commit per business date**. It writes exactly the tables `lake build` writes (the same
documents byte for byte, columns and vectors; the connectors read them unchanged). The design, the memory model and
the sizing: [DATA_ARCHITECTURE.md section 10](../architecture/DATA_ARCHITECTURE.md#10-the-parallel-lake-loader-lake-load). `tools/lake/javaload.py` is `lake build`'s side of it.

The Python tools read a Delta table's rows through Drishti Lake's read API ([READ.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/READ.md)), whatever the table's features.

**Through lake build** (the lock, the run log, the summary, the signal as always):

```bash
python3 tools/drishti.py lake build --engine java --from /data/curves/2026-10-28/ --as-of 2026-10-28 --pack modules/market_data/packs/market_data --kind ir-curve \
    --key CURVE_ID --mode overwrite-dates --lake /var/lib/drishti/delta \
    --loader-set memory.budget-mb=16384 --loader-set memory.spill-dir=/mnt/nvme/spill
```

**The loader is the default** (`--engine auto` tries it first when the exec jar carries it; `--engine java` requires it and fails without it; the same command line otherwise).

**Through a lake file**: `target.lake: <name>` and `target.kind` (and `target.table` where a kind has several tables) take the table's
location, partitions, promoted columns, vectors, id, date, latest-by, file layout and load mode from `config/lakes/<name>.yaml` (the
folder: `-Dlake.lakes.dir` or `LAKE_LAKES_DIR`); a key of the load file that says otherwise is refused with both named.
`load-mode: append` in the lake file (or `target.mode: append`) adds the rows instead of replacing the dates, and needs
`target.batch-id`: the batch is recorded in each date's commit and a batch already committed for a date is skipped, never appended twice
([DATA_LAKE_GUIDE.md section 5.3](DATA_LAKE_GUIDE.md#53-modes-replace-and-append)).

**On its own** (a scheduler, a container, a machine without the console's Python):

```bash
java -Xmx40g -Djava.io.tmpdir=/mnt/nvme/tmp -Dloader.main=com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli \
    -jar lib/drishti-server-<version>-exec.jar load --config /etc/drishti/load-curves.yaml
# development: java -cp <the module's class path> com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli load --config load.yaml
```

```powershell
# Windows (PowerShell; Java only, no .exe)
java -Xmx8g "-Djava.io.tmpdir=C:\drishti\data\tmp\server" "-Dloader.main=com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli" `
    -jar C:\drishti\kernel\drishti-server\target\drishti-server-<version>-exec.jar load --config C:\drishti\load-curves.yaml
```

Options: `--config FILE`, `--set key.path=value` (repeatable; overrides the file), `--summary FILE`, `--progress FILE`, `--dry-run`
(read and count only), `--dataset NAME` (`source.dataset`), `--no-lock`, `--no-run-log`, `--json` (the summary on standard output), `-q`. Exit codes as section 7.7: `0`,
`2` (rejects), `1` (failed: no date that was not committed changed), `3` (locked). A local lake gets the run log and summary under
`<lake>/_drishti-lake` and the lock of section 7.7.

**Every key** (YAML or JSON; `${ENV}` and `${ENV:-default}` are expanded; an unknown key is refused with the list of the section's keys):

| Key | Default | Meaning |
|---|---|---|
| `source.files` | (required) | a file, a folder (its `*.jsonl`, `*.ndjson`, `*.json`, `*.gz`, `*.zst` and archives `*.zip`, `*.tar.gz`, `*.tgz`, `*.tar`), or a glob (`/data/curves/*.jsonl.gz`, `C:\curves\cob-*.jsonl`, `**` for any depth; on S3 in the last segment: `s3://bucket/curves/2026-10-28/*.jsonl.gz`); a list for several. An archive is read in place by the archive rule ([DATA_GUIDE.md section 2.7](DATA_GUIDE.md#27-archives-zip-and-tarballs)): its JSON Lines members in name order, one reader taking the archive in one pass |
| `source.dataset` | the archive's name | an archive without folders is one dataset named after the file (`ir-curve.tar.gz` → `ir-curve`); this names it instead (`--dataset NAME`) |
| `source.archive.max-mb`, `max-ratio`, `max-members` | `lake.archive.*` | the archive caps; the rule and the defaults are Lake's ([LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md#rules-that-apply-to-every-load)) |
| `source.archive.validate` | `rows` | with several datasets: `rows` reads and checks every dataset (a dry run) before the first commit, so one that would fail stops the run with nothing loaded; `structure` checks the archives' listing only |
| `datasets` | none | the datasets an archive's folders may hold, each loaded into its own table `<lake>/<domain>/<name>` (its `target.kind` the name): a list (`[ir-curve, fx-spot]`) or a mapping of name to its own `source:`, `target:` and `rejects:` keys over the file's. A folder (or a folderless archive's name) not listed is refused, every one named; without `datasets:` an archive's folders must all be the one table's. Each dataset's summary, manifest, progress and rejects files get its name (`summary-ir-curve.json`); `report.summary` is the run's, every dataset in it; the run prints each dataset's rows, files and version |
| `source.recursive` | `false` | a folder's subfolders too |
| `source.storage-options` | none | S3: `region`, `endpoint`, `path-style`, `read-block-kb`, `tls.*`, `proxy.*`. Credentials only from the AWS default chain (environment, profile, instance or task role); a key here is refused |
| `source.format` | `jsonl` | JSON Lines (the data standard); `.gz` and `.zst` decompressed as streams, multi-member gzip included |
| `source.pack`, `source.connector` | none | a pack folder (as `--pack`): the connector's domain and table, `layout.<kind>.columns`, `vectors`, `flatten`, `ingest.<kind>.key` and `date`; the keys below win |
| `source.id` | `id` (or the pack's) | the id field (`--key`), a dotted path |
| `source.as-of` | none | one business date for every file of the input; else each file's: its `.ready` file's `business-date:`, its name's date (`<table>.<YYYY-MM-DD>.jsonl.gz`), the business today; a tar's members their folders' ([DATA_GUIDE.md section 2.8](DATA_GUIDE.md#28-feeds-the-table-and-business-date-of-a-file)) |
| `source.date` | the pack's | a row's own date field: never the partition, only counted when it differs from its file's date (`fileDates`, `otherDateRows`, `dateNotes` in the summary) |
| `--as-of`, `--table`, `--pack`, `--kind`, `--mode`, `--key`, `--date-from`, `--plan`, `--run-id` | | the command line's options over the file: `source.as-of`, `target.table`, `source.pack`, `target.kind`, `target.mode` (`append`, the default, or `replace`), `source.id`, `source.date-from`, a dry run; `--run-id` gives the run's id (its rows' `_load_id` is `<run-id>.<n>`; the data inbox passes one for every table of an archive) |
| `source.date-from` | `auto` | `auto` as above; `name`: a file whose name carries no date (and no `as-of`, no `.ready` date) refuses the load |
| `source.promote` | the pack's | fields kept as columns (`layout.<kind>.columns`) |
| `source.vectors` (`vector`) | the pack's | list-of-numbers fields as `list<double>` columns, the document keeping a `{"$vector": …}` marker |
| `source.flatten` | the pack's | `NAME: POINTS[0].QUOTE`: fields added to the document and promoted |
| `source.partition-by` | none | Delta partition folders after `business_date` (Iceberg: keep them as `promote`) |
| `source.latest-by` | `COMPUTED_AT` (or the pack's `ingest.<kind>.latest-by`) | duplicates (one id twice on one date): the copy with the latest of this ISO timestamp is kept, else the last read (files sorted by path, then line order); the others dropped and counted (`duplicates`, `duplicateExamples`), never a failure; `''` keeps the last read. The same rule as lake build's Python path (section 7.3) |
| `target.format` | `delta` | `delta` or `iceberg` (Iceberg written by Drishti Lake's loader: no Hadoop) |
| `target.lake`, `target.domain`, `target.kind`, `target.table` | (lake, domain, kind) | the table `<domain>/<table or kind>` under the root of lake file `<lake>`; `lake` is the name of a lake file |
| `target.path` | none | the table's location instead of the four above |
| `target.storage-options` | `source.storage-options` | the target's S3 options |
| `target.mode` | `append`, else the lake file's entry | `append`: each date's rows are added, one commit per date; `replace-date` (also `replace`, `overwrite-dates`): each business date of the input replaced in one commit; `overwrite-partitions`: only the partitions the input brings replaced |
| `target.properties` | none | Delta table properties for a new table (`delta.logRetentionDuration`, …) |
| `target.iceberg` | none | Iceberg catalog settings as the connector's: `catalog: rest`, `uri`, `warehouse`, `token: ${ICEBERG_TOKEN}` (a secret only as `${VAR}`) |
| `target.layout.sort-by` | the pack's `layout.<kind>.sort-by`, else `[LEGAL_ENTITY, DESK, id]` | the order of each date's rows (those of the fields the rows promote; `id` the row id); `[id]` is lake build's order |
| `target.layout.file-size-mb` | `256` | Parquet files of about this size |
| `target.layout.shard-aligned` | `true` | also a new file where `LEGAL_ENTITY`/`DESK` (the sort fields before the id) change, once a file holds a quarter of its size |
| `target.layout.row-group-mb` | the format's | Parquet row groups (Delta: `LAKE_PARQUET_ROW_GROUP_KB`, 256 KB; Iceberg: the table's, 1 MB) |
| `target.layout.compression` | the format's | `snappy` (Delta), `zstd` (Iceberg) |
| `target.layout.vector-compression` | `zstd` | the vector column's codec |
| `target.layout.byte-stream-split` | `true` | the vector column BYTE_STREAM_SPLIT encoded (ZSTD packs it far better) |
| `parallel.readers` | the cores | files (or ranges) read at once; never more files open than this |
| `parallel.parsers` | the cores | parser threads |
| `parallel.writers` | 8 (at most the cores) | writer threads (key ranges written at once) |
| `parallel.split-mb` | `256` | a plain file larger than this is read as byte ranges in parallel (ranged GETs on S3) |
| `parallel.queue-mb` | 15 % of the budget | lines read but not parsed yet (back-pressure) |
| `memory.budget-mb` | half of `-Xmx` | everything the load holds: the queue, the sort buffers, the writers |
| `memory.sort-buffer-mb` | 55 % of the budget | the parsers' rows before they are sorted and spilled |
| `memory.spill-dir` | `java.io.tmpdir` | where sorted runs spill (local disk, EBS, Fargate ephemeral storage); removed however the load ends |
| `memory.check-spill-space` | `true` | stop before reading when the spill folder has less free space than the estimate |
| `rejects.file` | none | every reject as a JSON line: `where` (`file:line`), `reason`, `line` |
| `rejects.max-pct` | `100` | more of the documents rejected than this: nothing is written, exit 1 |
| `rejects.keep` | `50` | rejects kept in the summary |
| `report.summary` | `<lake>/_drishti-lake/runs/<run>.json` | the JSON summary (lake build's keys, plus `throughput` per stage and `memory`) |
| `report.manifest` | beside the summary | the load manifest: per date and file, rows and the first and last sort key ([DATA_ARCHITECTURE.md section 10.6](../architecture/DATA_ARCHITECTURE.md#106-shard-aligned-layout-and-the-load-manifest)) |
| `report.progress` | none | a JSON file rewritten twice a second (phase, bytes, documents, rejects, dates) |
| `report.run-log`, `report.dry-run`, `lock` | `true`, `false`, `true` | as `--no-run-log`, `--dry-run`, `--no-lock` |

**Local folder to S3, Delta** (the day's curves, the pack's layout):

```yaml
source:
  files: /data/curves/2026-10-28/*.jsonl.gz
  pack: modules/market_data/packs/market_data
  id: CURVE_ID
  as-of: 2026-10-28                       # the day's folder: its business date, given (a row's own date is only counted)
target:
  format: delta
  lake: s3://acme-lake/delta
  domain: market
  kind: ir-curve                          # the table s3://acme-lake/delta/market/ir-curve
  mode: replace-date                          # the date replaced on a re-run (append is the default)
  storage-options: {region: us-east-1}
  layout: {sort-by: [CURRENCY, id], file-size-mb: 256, shard-aligned: true}
parallel: {writers: 16}
memory: {budget-mb: 32768, spill-dir: /mnt/nvme/spill}
rejects: {file: /var/log/drishti/rejects-2026-10-28.jsonl, max-pct: 1}
```

**S3 to S3, Iceberg** (MinIO here; on AWS leave out `endpoint` and `path-style`):

```yaml
source:
  files: s3://landing/curves/2026-10-28/*.jsonl.zst
  storage-options: {region: us-east-1, endpoint: '${MINIO_ENDPOINT}', path-style: true}
  id: CURVE_ID
  as-of: 2026-10-28
  promote: [CURRENCY, CURVE_TYPE, INDEX]
target:
  format: iceberg
  lake: s3://acme-lake/iceberg
  domain: market
  kind: ir-curve
memory: {budget-mb: 8192, spill-dir: /scratch}
```

**A REST catalog** (AWS Glue's Iceberg endpoint): add `target.iceberg: {catalog: rest, uri: 'https://glue.us-east-1.amazonaws.com/iceberg',
warehouse: '<account id>', catalog.rest.signing-name: glue}` (the domain is the namespace).

**An archive with a folder per dataset** (`bundle.tar.gz` holding `ir-curve/2026-10-28/…jsonl.gz` and `fx-spot/2026-10-28/…jsonl`: each
table folder its own table, each date folder its business date ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo) section 5.2);
every dataset read and checked before the first commit; a folder not listed under `datasets:` refuses the run):

```yaml
source:
  files: /landing/2026-10-28/bundle.tar.gz
  id: id
target:
  lake: /var/lib/drishti/delta
  domain: market
datasets:
  ir-curve: {}                            # market/ir-curve
  fx-spot: {source: {id: PAIR}}           # market/fx-spot, its own id field
```

It ends with a line per dataset:

```
datasets: 2
  fx-spot              <rows> rows  <files> file(s)  version <v>  (ok)
  ir-curve             <rows> rows  <files> file(s)  versions <v> to <w>  (ok)
```

**On Windows** (`C:\drishti\load-curves.yaml`; paths in single quotes keep their backslashes):

```yaml
source:
  files: 'C:\drishti-private\curves\ir-curve.2026-10-28.jsonl.gz'      # dated by its name
  pack: 'C:\drishti\modules\market_data\packs\market_data'
  id: CURVE_ID
target:
  format: delta
  lake: 'C:\drishti\data\delta'
  kind: ir-curve
memory: {budget-mb: 4096, spill-dir: 'C:\drishti\data\tmp\spill'}
```

A run prints the table it writes and each date's rows, `documents read`, `rows written` and `rejected`, a line per stage (threads, time, throughput),
the memory line (budget, peak heap, spilled), the summary and manifest paths and, last, the run's log line; `-q` leaves only that last line. A load this
small is mostly JVM start-up; warm rates are in [DATA_ARCHITECTURE.md section 10](../architecture/DATA_ARCHITECTURE.md#10-the-parallel-lake-loader-lake-load).

The tests: Drishti Lake's `lake-load` tests (its repository) (equality with the Python path on both formats, through the connectors; one commit a
date; a stopped load; S3 on S3Mock, a zip and a .tgz on S3 included; gz, multi-member gz, many gz, zstd, byte ranges, 1 vs many threads,
a tiny budget: identical tables; the 10K throughput; `ArchivesTest`: the shared archive cases, datasets, refusals) and
`python3 -m pytest tools/lake/test_javaload.py`.

### 7.14 The AWS connectors' tool scripts: S3 Tables and Delta Lake on S3

Two Python scripts make, check and remove the AWS resources of the two AWS connectors, with `boto3` (no AWS CLI, so Windows works the
same); `.sh` and `.ps1` wrappers start them with the Python you run Drishti with (`DRISHTI_PYTHON`, else `python3`; `py` on Windows):

| Script | Connector | `create` | `check` | `remove` |
|---|---|---|---|---|
| `deploy/aws/s3-tables/s3-tables.sh` (`.ps1`) | `iceberg` with `catalog: s3tables` ([ICEBERG_CONNECTOR.md section 20](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#aws-s3-tables)) | the table bucket, a namespace, the policy `drishti-s3tables-<bucket>` | the resources, then one table read end to end through the Iceberg REST endpoint signed as Drishti signs it, its metadata, manifests and first data file | the namespace and the policy; tables with `--delete-tables`, the bucket with `--delete-bucket` |
| `deploy/aws/delta-s3/delta-s3.sh` (`.ps1`) | `delta` with `root: s3://<bucket>/<prefix>` ([DELTA_CONNECTOR.md section 17](../../plugins/drishti-plugin-lake/README.md#delta-lake-on-aws-s3)) | a private, encrypted bucket, the prefix, the policy `drishti-delta-s3-<bucket>` | the resources, then one table read end to end: the log replayed from its last checkpoint, the first live file's footer and first row group | the policy; the prefix's objects with `--purge`, the bucket with `--delete-bucket` |

Each also has `policy` (the IAM document printed, no AWS call). Every command takes `--region` and `--profile` (else `AWS_REGION`
and `AWS_PROFILE`), `--env FILE` and `--dry-run`; a removal needs `--yes`. Credentials come from the AWS default chain and are never
printed. Exit codes: 0 done or the check passed, 1 a step failed (named), 2 usage.

```bash
deploy/aws/s3-tables/s3-tables.sh create --bucket drishti-<app> --namespace market --role drishti-server --dry-run
deploy/aws/delta-s3/delta-s3.sh check --bucket acme-drishti-lake --prefix delta --table market/ir-curve
```

Their tests need no AWS account (`python -m pytest -q -p no:cacheprovider deploy/aws/s3-tables deploy/aws/delta-s3`: botocore's
Stubber, an in-memory S3, Delta tables written by the deltalake package). They have not been run against AWS (no AWS account is
available to the build). The guides: [`docs/guides/CLUSTER_GUIDE.md`](CLUSTER_GUIDE.md#deployawss3-tables-the-s3-tables-connectors-aws-resources)
and [`docs/guides/CLUSTER_GUIDE.md`](CLUSTER_GUIDE.md#deployawsdelta-s3-the-delta-lake-on-s3-connectors-aws-resources).

### 7.15 lake delete: whole business dates out of a table

```text
drishti.py lake delete --lake NAME|DIR (--kind KIND | --table DOMAIN/TABLE) (--date YYYY-MM-DD ... | --from YYYY-MM-DD --to YYYY-MM-DD)
                       [--format delta|iceberg|files] [--dry-run] [--yes] [--json]
                       [--server URL] [--token-file FILE] [--user NAME] [--no-signal] [--pack NAME] [--jar FILE] [--java FILE]
```

| Option | Meaning |
|---|---|
| `--lake` | a lake of `config/lakes/` by its name (`demo`, where its lake file says), or the lake's folder |
| `--kind` / `--table` | the table: the pack's table of the kind (`ir-curve` is `market/ir-curve`), or its path in the lake |
| `--date` | a business date to delete; repeatable, or comma separated. A date the table does not hold is refused, nothing deleted |
| `--from`, `--to` | every date of the table in the range, both ends included (one end alone: open on the other side) |
| `--format` | the table's store; default: read from the table on disk (a `_delta_log`, Iceberg `metadata/`, or day files) |
| `--dry-run` | the rows per date it would delete, and the dates the table keeps; nothing changed |
| `--yes` | no question (scripts); without it, the table's name must be typed; without a terminal and without `--yes`, refused |
| `--server`, `--token-file`, `--user` | the server told (default `DRISHTI_SERVER`; the token `DRISHTI_TOKEN`, with `loads:write`): one data-load signal with status `deleted` per date |
| `--no-signal` | tell no server (a running server notices within its version check, 30 s) |
| `--pack` | the pack for the signal when no pack has the kind |

```bash
python3 tools/drishti.py lake delete --lake demo --kind ir-curve --date 2026-11-16 --dry-run
python3 tools/drishti.py lake delete --lake demo --kind ir-curve --date 2026-11-16 --server http://localhost:18480 --yes
python3 tools/drishti.py lake delete --lake data/delta/demo --table market/ir-curve --from 2026-10-01 --to 2026-10-03 --no-signal
```

```text
deleted market/ir-curve 2026-11-16: <rows> rows
market/ir-curve keeps <n> business dates (newest <date>)
one commit, version <v> (the files stay for time travel until the table's vacuum)
  signal 2026-11-16: sent: the server dropped the date
run <run> logged in data/delta/demo/_drishti-lake/runs.log
```

The dates are removed by the lake loader's `LakeRetention --dates` (the writer of row retention and undo): one Delta commit, one Iceberg
partition delete, or the files store's day files. What the server does with the signal, how to bring a date back, and why `lake undo`
cannot: [DATA_LAKE_GUIDE.md section 5.8](DATA_LAKE_GUIDE.md#58-delete-business-dates). Exit codes: 0 deleted (or a dry run), 1 refused
or failed (nothing changed), 2 deleted but the signal failed, 3 another run holds the table's lock. The tests: `tools/lake/test_delete.py`,
`DeleteDatesParityTest` (lake-load: the three stores) and `LoadsApiTest` (the signal).

## 8. `server`: health and packs

The Admin pages of a running server from the terminal (an administrator; a personal token needs the scope each write names):

| Command | What it does | In the console |
|---|---|---|
| `server health` | the server's health, every source's state; exit `1` unless OK | Admin → Health |
| `server caches [list\|purge NAME\|all]` | what the engine and each connector hold; drop a cache | Admin → Caches |
| `admin capacity` | the single-node capacity planner, evaluated (`--live` with this server's figures), or its formula workbook | Admin → Capacity |
| `server packs list\|load\|unload\|on\|off\|deploy\|history\|rollback\|datasource` | packs on a running server | Admin → Packs |
| `server commands list\|off\|on\|history` | the commands of Functions (`FUNC`) switched on or off | Functions |
| `server engines list\|show\|on\|off\|history` (also `admin engines`) | the compute engines on or off | Admin → Engines |
| `server blas status\|java\|native` (also `admin blas`) | The linear algebra of the engines on the bundled OpenBLAS or the pure-Java path, live | Admin → Engines → Linear algebra |
| `server smoke` | opens sample views of every kind on two dates; exit `1` on any failure | |
| `doctor` | is this machine ready (no server needed); one row per installed module that declares `python.host-requires`: the node's Python has the libraries, or the exact pip command to run yourself (never run for you) | Admin → Health |

`server smoke --json` every few minutes is a cheap synthetic monitor (exit `1` pages someone), and `server health` fits a load
balancer's check script.

### `server health`

```bash
python3 tools/drishti.py server health
```

On the quick-start server (the demo lakes, sign-in on, the token in `DRISHTI_TOKEN`), with a connector file of [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors) that points
at a folder this machine does not have (counts and times elided):

```text
status DEGRADED  version <version>  java 25.0.5.1  uptime <n>s
packs <n>  sources <n> (degraded 0, down 1)  packs with problems 1  failed to start 0
  orders-lake                 DOWN      DOWN: no directory /srv/lake/orders
  macro-store                 UP        UP (engine: native)
  market-store                UP        UP (engine: native)
  news-store                  UP        UP (engine: native)
  reference-store             UP        UP (engine: native)
  ...
(exit 1)
```

The other sources are the packs' own, all `UP`.

The exit code is 1 unless the status is `UP` (here a source is down, so `DEGRADED`). `--json` prints the server's own
`GET /api/v1/admin/health` document.

### `server caches`

`server caches` (or `server caches list`) prints the memory and disk totals, then one line per cache (also BI's
and pack access) with where it lives and its size against its limit, the same as **Admin → Caches**
(`GET /api/v1/admin/caches`); `--json` prints the server's document. `server caches --dates NAME` lists the business dates a
cache holds (open or on disk, size, data versions, digest); `server caches purge NAME --date 2026-09-29` purges one date only,
and `--cluster` purges on every live member too. `server caches
purge NAME` drops one: for a Delta connector its entries in the shared memory caches, its document cache on disk, its id map files
and the parsed Parquet footers; for a derived connector (`macro-groupings`) its grouped pages, the latest date rebuilt from the lake at
once while the old pages serve. `purge all` drops every cache. Everything purged is rebuilt from the data at the next read, so a
purge is safe at any time; it needs an administrator and is written to the audit log.

```bash
python3 tools/drishti.py server caches purge macro-groupings
python3 tools/drishti.py server caches purge <name> --date 2026-09-29 --cluster
```

### `hot`: the hot memory from a terminal

`hot` is **Admin → Caches → Hot memory** over REST (`/api/v1/admin/hot`); it needs an administrator and every change is written to the
audit log. `hot status` lists what is hot, one line per entry: module, target, business date, variant, tier (resident or mapped) and size,
filtered by `--module`, `--target`, `--date` and `--variant`. `hot load --target T --date D` warms a date now (`--variant`, and
`--tier resident|mapped` to choose the tier), or at the instant given by `--at` (ISO-8601, UTC). `hot pin --target T --date D` keeps a
date resident and `hot unpin` releases the pin. `hot delete` removes entries and needs a filter or `--all`. `hot schedules` lists the
scheduled loads and `hot health` prints the hot memory's health (the same as the Health page). `--json` prints the server's document.

```bash
python3 tools/drishti.py hot status --module <module> --date 2026-12-17
python3 tools/drishti.py hot load --target <target> --date 2026-12-17 --tier resident
python3 tools/drishti.py hot pin --target <target> --date 2026-12-17
python3 tools/drishti.py hot delete --target <target> --date 2026-12-10
```

### `admin capacity`: Admin → Capacity from a terminal

`admin capacity` is **Admin → Capacity** from a terminal ([OPERATIONS_GUIDE.md 14.6](OPERATIONS_GUIDE.md#146-admin--capacity-today-against-the-plan)): it reads the planner the server serves (`GET /api/v1/admin/capacity`, administrators) and evaluates it here with the evaluator the workbook is checked with, then prints the answers (`-Xmx`, the collector, RAM, disk, cores), the warnings that are not OK, the YAML block of the settings for `./application.local.yaml` and the whole JVM command line. `--set Name=value` changes any input by its workbook name (repeat it); `--live` puts this server's measured figures into the inputs and prints them (`GET /api/v1/admin/capacity/live`); `--all` prints every result line band by band; `--json` the inputs, the live figures and every result. `--xlsx FILE` downloads the formula workbook instead (`--inputs plan`, `live` or `both`), audited on the server as `capacity-workbook-downloaded`.

```bash
python3 tools/drishti.py admin capacity --set HotDates=12 --set Collector=ZGC
python3 tools/drishti.py admin capacity --live
python3 tools/drishti.py admin capacity --xlsx capacity.xlsx --inputs both
```

### `server packs`: list, load, unload, on and off

`server packs list|load|unload|on|off` manage packs. **load** and **unload** edit the overlay file
(`data/packs/added.yaml`) after the server checks the pack the same way it does at start, then put the pack to use at once, with no restart;
**on**/**off** switch a loaded pack for users without a restart. Unloading only works for packs an administrator loaded
(packs in `DRISHTI_PACKS` stay).

```bash
python3 tools/drishti.py server packs list
```

```text
pack                 version  loaded  on   added  kinds
core                 1.0.0    yes     yes         10
gleif                1.0.0    yes     yes         5
market_data          1.0.0    yes     yes         22
world-economy        1.0.0    yes     yes         13
news-and-markets     1.0.0    yes     yes         4
...
curves               1.0.0    yes     yes  yes    1
(exit 0)
```

The stock packs come from `DRISHTI_PACKS`; `curves` was **added** by an administrator and is in the overlay file.

```bash
python3 tools/drishti.py server packs load curves       # POST /api/v1/admin/packs/curves/load
python3 tools/drishti.py server packs off  curves       # PUT  /api/v1/admin/packs/curves  {"enabled": false}
```

### `server commands`, `server engines` and `server blas`: the administrator's switches

`server commands list|off|on|history` (`list --off`: only those switched off) are the administrator's switches of Functions (`FUNC`) from the terminal: commands, or with
`--pack` whole packs, on or off for everyone, each change with `--reason`
([ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)). As the admin
endpoints are never for a personal token, it runs as an administrator's signed token, or where sign-in is off with `--user`.
`server engines list|show|on|off|history` (also `admin engines`) switches a compute engine on or off for this instance (`on` and `off` need
`--reason` and take `--node ID`; `on --with-needs` also turns on what the engine needs, `off --with-dependents` what needs it; `show
--sources` lists the sources, `list --cluster` every node), and
`server blas status|java|native` (also `admin blas`) runs the engines' linear algebra
on the bundled OpenBLAS or on the pure-Java path, live

### `server smoke`: does the server serve what it should

One command that opens real views: health `UP`; each pack (`--pack`, repeatable; default every enabled pack) loaded and enabled;
no Sutra problems (the list the Admin pages show); then, for every kind of those packs, `--ids N` sample ids (from the search API)
opened on the latest business date and on `--dates N - 1` earlier ones, each expected to answer 200 with at least one panel that has
content. Prints a table (timings per view) or `--json`; exit 1 on any failure. A view that does not exist on an *earlier* date is
a skip, not a failure. The pack list is the administrator's API; with a read-only token pass `--kind K` instead.

```
$ python3 tools/drishti.py server smoke --pack core --ids 1 --dates 2
OK   health                      status UP
OK   pack core                   loaded, enabled, v1.0.0, 10 kinds, no Sutra problems

kind                  id                        date        panels  empty  ms       result
counterparty          CP-ALDERSHOT              <date>      <n>     0      <ms>     OK
counterparty          CP-ALDERSHOT              <date>      <n>     0      <ms>     OK
...

<n> views, p50 <ms>, max <ms>
smoke: passed
```

### `upgrade check`: before switching to a new release

`python3 tools/drishti.py --settings /etc/drishti/prod.ini upgrade check /opt/drishti/releases/<new> --python /opt/drishti/python/<new>/bin/python3.13`
(run it with the **new** release's tools; `--current <folder>` names the running release when the settings do not; `--json` for a script).
It reads, and never writes, installs, starts or stops anything:

| Line | Meaning |
|---|---|
| the release folder is complete | `drishti-console/requirements.txt`, `config/compute/locks/python.lock`, `lib/lake-wheel.pin`, `tools/`, `modules/` are there |
| the Python pins | the new release's pins against the running release's: unchanged (one Python may serve both) or changed (the new release needs a Python of its own; the running one is never touched) |
| `[FAIL]` the Python is the running release's | the new pins would change libraries under the running console: make another prefix |
| `[FAIL]` a library is missing or at the wrong version | the pip commands are printed for you to run; Drishti never runs them |
| site settings keys | a key of your settings files that the new release's `CONFIGURATION.md` does not list: if the release dropped it, the server refuses to start and names the replacement; fix it before the switch |
| modules | modules the new release lacks (switch them off first) or adds (off until you switch them on) |

Exit 0: nothing blocks the switch (the `[TODO]` lines are confirmations); 1: at least one `[FAIL]`. The whole procedure:
[OPERATIONS_GUIDE.md, Upgrades and rollback](OPERATIONS_GUIDE.md#18-upgrades-and-rollback).

### `doors`: does every module open

`python3 tools/drishti.py doors [--console URL] [--server URL] [--role NAME] [--measure M ...] [--json FILE]` opens every door the
running stack offers (each module's landing, Home, lens, menu entries, Home cards, command words, playgrounds and Help), as the
administrator, a person with an ordinary role and a person entitled to no module. The addresses default to the ports of the settings.
The script is `tools/doors_check.py` (its Help rows: `tools/doors_help.py`); run directly it also takes `--people`, `--keep` and
`--hot <module>` (which switches that module off and on: a test stack only). Exit 1 on any red. What is checked:
[KERNEL_AND_MODULES.md, Doors](../architecture/KERNEL_AND_MODULES.md).

### `doctor`: is this machine ready

**`doctor --acceptance`** is the end-to-end proof the release workflow and the launcher **Drishti: check acceptance** run once the demo
stack is up: it signs in to the console (`--console URL`, default `http://127.0.0.1:<console.server.port, else 17480>`) as the development
administrator and runs the acceptance checks the installed distribution or application supplies (a framework-only install runs the stock check);
`--wait SECONDS` waits for the console; `--expect CHECK=VALUE` (repeatable) names a figure to find instead of the declared one, by the name the check prints; exit 0 only when every check passes. `--server URL` names the server it checks (default the settings files' `server.port`, else 18480). It signs in as the development administrator only on a demo stack: `--profile demo`, or a server whose `/public/about` says `"profile": "demo"` (started with `--demo`); otherwise it stops with one `[FAIL]` and the command that fixes it. Its calls never go through a proxy.

Green, yellow and red lines, each with a fix; exit 1 on any red. It checks Java (on `JAVA_HOME` or the PATH, 25 or newer, vendor),
the server jar (and its version), Python and the optional libraries (`pyyaml`, `deltalake`, `pyarrow`, with install hints), the
repository layout (`config/packs/`), the directories you configured (`DRISHTI_DELTA_ROOT`, `DRISHTI_FILES_ROOT`,
`DRISHTI_PACKS_INSTALLED`, `DRISHTI_PACKS_DIR`: readable, writable), and ports 18480 and 17480 (override with `DRISHTI_DOCTOR_PORTS=18971:server,17971:console` to check other ports instead; free, or in use by Drishti; only a
GET of `/actuator/health` on localhost, nothing is killed or changed). With `--server` it also checks reachability, the version
and whether the token is accepted, with the exact id, scopes and expiry of the token the call used (`GET /api/v1/me/token`; a signed-in session has none).

```
$ python3 tools/drishti.py doctor --server http://localhost:18971
GREEN  java                    /usr/lib/jvm/java-25-openjdk-amd64/bin/java: Java 25.0 (Ubuntu)
GREEN  server jar              <your folder>/lib/drishti-server-<version>-exec.jar (version <version>)
GREEN  python                  /usr/bin/python3: Python 3.14.4
GREEN  python pyyaml           installed
YELLOW python deltalake        not installed (needed for data ingest --store delta)
                               fix: python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt   (in drishti-console; Drishti installs nothing)
YELLOW python pyarrow          not installed (needed for data ingest --store delta)
                               fix: python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt   (in drishti-console; Drishti installs nothing)
GREEN  repo packs/                    <your folder>/modules/<module>/packs
GREEN  configured directories  none of DRISHTI_DELTA_ROOT, DRISHTI_FILES_ROOT, DRISHTI_PACKS_INSTALLED is set
GREEN  port 18971              in use by Drishti: status UP
GREEN  port 17971              free (the default console port)
YELLOW server                  http://localhost:18971: version <version>, java 25.0.5.1, status DEGRADED
YELLOW token                   none given: calls run anonymously or as --user
                               fix: set DRISHTI_TOKEN or --token-file (My account, API tokens)
doctor: 0 red, 5 yellow
```

**Waiting for the server to be ready.** `doctor --acceptance --wait SECONDS` waits, after it has signed in, for the server to say it is ready
before any check reads data: Spring's readiness, this node's gates and no connector still starting. The server names what it waits for
(`ready`, `readyWaitingFor`, `connectorsStarting` of `GET /api/v1/admin/health`); a server not ready when the time is up fails the run with
those words.

### `doors`: every way into every module opens

```bash
python3 tools/drishti.py doors                                    # the running stack of this checkout
python3 tools/drishti.py doors --json doors.json --measure VAR     # the whole table to a file, and one more PLAY <MEASURE>
```

Opens every door of every installed module (its landing, Home, View as, layouts, lens, menu entries, Home cards, command words and
playgrounds) as the administrator, an ordinary role and a person with no role, and exits 1 on any red. The other two people are short-lived
check accounts that it makes and removes, so it needs `DRISHTI_TOKEN_SECRET`; without it it runs as the administrator alone and changes
nothing. `--console URL` and `--server URL` name the stack, `--role ROLE` the ordinary person's role. `doctor --acceptance` runs it as the
step *module doors*. What counts as a red is in [KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md).

### `server packs deploy`, `history`, `rollback` and `datasource`

Admin → Packs from the terminal ([the whole story with pictures: OPERATIONS_GUIDE.md, section 9](OPERATIONS_GUIDE.md#9-admin--packs-deploy-an-archive-history-and-roll-back)).
You need an administrator; a personal API token needs the **packs:admin** scope. The archive carries the pack only, never data.

**`server packs deploy ARCHIVE [--preview] [--accept-breaking] [--sha256 HEX] [--signature-file F --publisher P] [--wait SECONDS]`**
uploads the `.tar.gz` (or `.zip`) as the raw request body and prints what the server checked (archive, checksum, signature, unpack safety, `pack.yaml`,
manifest and every file's checksum, the server version it needs, Sutra lint and tests, the packs it extends) and the **preview**: the difference from the
running version at four levels, breaking first. A `.sha256` file beside the archive (`pack bundle` writes it) is sent too, so the server checks it arrived intact.

- `--preview` stops there and discards the upload: nothing changes.
- Without it the pack is deployed: the replaced version is kept, the new version is put to use at once (no restart) and the old files are put back if it cannot be used. A **breaking** change
  (a kind or mnemonic removed or renamed) makes the command print the preview and exit 1 until you add `--accept-breaking`.
- `--wait N` waits up to N seconds for the server to answer again after the restart (exit 1 if it does not).
- Exit: 0 deployed or previewed; 1 refused by a check, breaking changes not accepted, or the server not back; 2 usage (no such file).
- `--json` prints `{verification, result}`; the verification is the server's own answer ([API_REFERENCE.md](API_REFERENCE.md#220-deploying-a-pack-archive-and-the-packs-connectors)).

```text
$ python3 tools/drishti.py server packs deploy dist/helpdesk-0.2.0.tar.gz
archive helpdesk-0.2.0.tar.gz (5819 bytes, sha256 aee6b807bb8149e8...)
  ok    archive         5819 bytes, sha256 aee6b807bb8149e8...
  ok    checksum        matches the sha256 you gave
  warn  signature       not signed; sign it with a publisher key listed in drishti.packs.registry.trusted-keys to prove where it came from
  ok    unpack          21 files, 18 KB; no path leaves the pack folder, no links
  ok    pack.yaml       helpdesk 0.2.0
  ok    manifest        20 files listed; every checksum matches; nothing unlisted
  ok    server version  needs >=1.0.0, this is <version>
  ok    sutra lint      1 Sutra file(s) passed
  ok    sutra test      1 Sutra file(s) passed
  ok    dependencies    extends no other pack

Preview: helpdesk 0.1.0 (loaded) -> 0.2.0 (newer)
  BREAKING (2)   <- monitors, workspaces, alerts or saved links may stop working
    kind removed               agent-load   monitors, workspaces and alerts that name it stop working
    mnemonic removed           LOAD   kind agent-load
  CHANGE (1)
    version                    helpdesk   0.1.0 -> 0.2.0
  summary: 2 breaking, 1 change

not deployed: 2 breaking change(s); read them above, then run again with --accept-breaking
$ python3 tools/drishti.py server packs deploy dist/helpdesk-0.2.0.tar.gz --accept-breaking --wait 90
...
deployed helpdesk 0.2.0 (replacing 0.1.0): Applied now; no restart.
the server is back
```

**`server packs history [--pack P] [--limit N]`** lists deployments, rollbacks and reverted attempts, newest first, and the versions kept for a rollback;
**`server packs rollback NAME [--version V]`** puts a kept version back (`--version shipped`: the copy that ships with the server; none: the newest kept).

```text
$ python3 tools/drishti.py server packs history
  when (UTC)           action  pack      version  replaced  by
  -------------------  ------  --------  -------  --------  ---------
  2026-10-05 21:45:22  deploy  helpdesk  0.2.0    0.1.0     anonymous
  2026-10-05 21:45:13  deploy  helpdesk  0.1.0              anonymous
  kept for rollback, helpdesk: 0.1.0
$ python3 tools/drishti.py server packs rollback helpdesk --version 0.1.0
rolled helpdesk back to 0.1.0 (replacing 0.2.0): Applied now; no restart.
```

**`server packs datasource get PACK`** is the pack's connectors, **read only**: which connectors the pack names, the state of each, the plugin, the kinds
this pack takes from it and what defines it (a file in the connector folder, the pack's own template, the server's configuration, or nothing). A pack names its
connectors and routes its kinds to them; the settings belong to the site, in one YAML file per connector in `config/connectors/`, and are changed with the
[`connector` commands](#connector-list-get-apply-delete-test-plugins-enable-disable-reset-history) below or in Admin → Connectors. More: [OPERATIONS_GUIDE.md, 6.6](OPERATIONS_GUIDE.md#66-connectors-where-a-pack-reads-its-data).
Exit: 0 every connector the pack names is configured; **1 while one is not** (or the server refused); 2 usage.

```text
$ python3 tools/drishti.py server packs datasource get curves
connectors of curves   [files in /srv/drishti/config/connectors; change them with `drishti.py connector ...`]
  connector       state           plugin  kinds from this pack  defined by          problems
  --------------  --------------  ------  --------------------  ------------------  ----------------------------------------
  curves-files    running         file    ir-curve              file
  curves-archive  not configured          ir-curve-archive      nothing defines it  connector curves-archive is not configured
  curves-archive is not configured: create it with `drishti.py connector apply curves-archive.yaml` or in Admin -> Connectors
[exit 1]
```

### `setup`, `build jar`, `start`, `stop` and `status`: install, build, run and stop Drishti

One command, `tools/drishti.py`, prepares the machine, builds the server jar, and starts, stops and shows the server, the console and a
cluster. It is the same on Linux, macOS and Windows; on Windows write `py -3.13 tools\drishti.py ...` and backslash paths. The
settings file goes **before** the command: `python tools/drishti.py --settings <settings folder>/dev.ini start all --demo`; with no
`--settings`, every command but `setup` takes `<settings folder>/dev.ini` (Windows `<settings folder>\dev.ini`) by itself when that
file names this checkout as `drishti.home` (another copy's file is never taken), so `python tools/drishti.py start all --demo` is enough. A
**profile** goes before the command too: `--profile NAME` adds the install's `config/profiles/<NAME>.ini` (`demo`, `samples`, `qa`) after the settings files, so it
wins over them (`python tools/drishti.py --settings <settings folder>/dev.ini --profile qa start all`: the QA pair on 18580 and 17580;
`--demo` is `--profile demo`). **The trust rule**: with no `--settings`, a `DRISHTI_HOME`, `DRISHTI_DATA_DIR`, `DRISHTI_MODULES_HOME`,
`DRISHTI_LIB_PATH` or `DRISHTI_TMP_DIR` naming a folder outside this checkout (an old `setx`) is ignored by every command, in one `[WARN]`
line; a settings file named with `--settings` may point anywhere. One exception: **`DRISHTI_MODULES_HOME` set alone** (no other of these
variables names a folder outside this checkout) is how you name the modules folder without a settings file; it is used, with one
`[NOTE]` line, and the command groups of its modules (`cli:` in `module.yaml`) are there. **`start` makes no data folder**: before setup it stops with
`[FAIL] this checkout is not set up ... Fix: <the setup line>`; `--demo` with no demo lake built stops with the `lake demo` line; `start
all` checks the console's Python and both ports before the server starts, and gives the console the server's loopback address. Every
failure is one `[FAIL] <what>: <why>. Fix: <command>` line (an unexpected one names a log file with the details; no traceback), and every
printed command is pasteable: the running interpreter (`py -3.13` on Windows), quoted paths. Setup ends with `Drishti is ready.` or
`Drishti is NOT ready: N to fix (above).`. The tools' `--server` default follows the files too (`console.backend.url`, else a profile's `server.port`).

**Settings layering and an application (`--app`).** `--app NAME` goes before the command and names the layered settings of one application
on this install: `python tools/drishti.py --app acme start server` reads, from the folder the environment variable `DRISHTI_ENVS` names
(an absolute folder; there is no default), `base.ini` (the install's own settings: framework folder, data folder, ports, Python, database),
then `acme.ini` (the application's: its distribution, its module and engine folders, its own settings), then `secrets.ini` (secrets only,
optional); a later file wins, and a `--profile` file comes after them. With no `--app` and no `--settings` nothing changes (the `dev.ini` rule
above). `--app` and `--settings` both name files, so they are refused together. Refusals say what is wrong: `DRISHTI_ENVS is not set`, `base.ini
is missing` (copy `config/settings.examples/base.ini` there), `acme.ini is missing ... Fix: run python tools/app.py install in the acme
folder`, and a name that is reserved (`base`, `console`, `secrets`, `dev`, `prod`, `test`) or not a module id. **An application writes only its own
file**: its installer (`tools/app.py install` in its folder) writes `<settings folder>/<app>.ini`, with the whole `drishti.modules.home` list
(the framework's folder, then its own), `drishti.engine-lib.path` (the engine folders, a list the same way) and `drishti.distribution`, as absolute paths. It never writes `base.ini`,
`secrets.ini`, another application's file or any folder of the framework; a key that belongs to the install (`drishti.home`, `drishti.data.dir`,
`server.*`, `console.*`, ...) or is a secret is refused with the file it belongs in. Removing an application is deleting its folder and its
`<app>.ini`. The code is the Python SDK's `drishti_sdk.settings` (`layered`, `write_app`), from the pinned wheel (`tools/sdkwheel.py`).

**The roots.** One order for every root, as on the Java side: an explicit option, else the settings file, else the environment, else this
checkout. The install folder (`DRISHTI_HOME`) is `--home`, else `drishti.home` of the settings file, else `DRISHTI_HOME`, else the
folder `tools/drishti.py` lives in; a named one must be an absolute path (a relative one is refused as relative); `--home` naming another
folder is refused, a settings file or `DRISHTI_HOME` naming one is a WARNING and the tools' own folder is used. The data folder is `--data-dir`, else `drishti.data.dir` of the settings file, else `DRISHTI_DATA_DIR`, else
`<home>/data`; the modules folder is `DRISHTI_MODULES_HOME`, else `drishti.modules.home` of the settings file, else `<home>/modules` (the module command
groups of `drishti.py` come from the same folder); its `run/` (pid files), `logs/` and `tmp/` hold what a started process leaves. Drishti's own server jar (exactly one; `start` refuses two) is in
`<home>/lib`; the site's jars (JDBC drivers, connector plugins) are in `<home>/lib/ext` (`drishti.lib.path`, `DRISHTI_LIB_PATH`), kept on an upgrade. **Java** is found in one order:
`--java FILE`, `--java-home`, `drishti.java.home` of the settings file, `DRISHTI_JAVA_HOME`, `JAVA_HOME`, `java` on the `PATH`; a Java older than 25 is refused.

**`drishti.py setup`** prepares the machine and is safe to repeat. It has two parts and a command for each:

| Command | What it does |
|---|---|
| `setup` | the Drishti part, then the check of the libraries of the Python running it |
| the Drishti part | checks the Python and Java 25, makes the data folder's layout (`run/ logs/ tmp/ dumps/ delta/ dataload/`), copies `config/settings.examples/dev.ini` to `<settings folder>/dev.ini` with its paths filled in (one whose `drishti.home` names this checkout is kept as it is, also when its data folder is elsewhere: setup then makes nothing there unless `--data-dir` is passed; one whose `drishti.home` names another folder, or that names none and a folder outside this checkout, is moved into a dated folder, `<settings folder>/replaced-YYYY-MM-DD-HHMM`, and a fresh one written; `--check` says what it would move), writes the IDE server launchers' JVM options (`<settings folder>/jvm-<profile>.args`; one that differs is moved into the same dated folder: setup never overwrites a file (it adds only `drishti.python`, once, to a kept `dev.ini`) and makes no folder outside this checkout, the settings folder and an explicit `--data-dir`; a `DRISHTI_*` folder variable naming another folder is a WARNING and never used), checks the server jar and the modules |
| the library check | the libraries of the Python running setup: the pinned Lake wheel first, then `drishti-console/requirements.txt` and `config/compute/locks/python.lock`, checked name by name; **nothing is installed**. Missing or wrong: one `[FAIL] libraries` line naming them and the pip command to run (exit 1); all in order: `[  ok] libraries` and the closing line "Drishti is ready." |

Drishti never makes a virtual environment: the Python is yours (the system's, a dedicated one, or a virtual environment you made yourself; run setup with it, or name it in `drishti.python`).
**Drishti never installs Python packages**: not `setup`, not `start`, not the server's compute environments (they run with `drishti.python` as it is; a missing library is an error naming it and the pip command). The command is yours: you install them yourself with the two pip commands above. The settings file, `drishti.python` and the JVM argument files are written in either case. An operating system's own Python (PEP 668, *EXTERNALLY-MANAGED*, as Debian's and
Ubuntu's `python3`) is one `[FAIL]` line, *this Python is managed by the operating system: run setup with a Python you prepared for Drishti ... your own
virtual environment is fine*, and pip
never runs (never `--break-system-packages`); a wheel pack built for another Python version (`cp313` wheels on a 3.14) is one `[FAIL]` line
naming both versions. The **next steps** list `start` only when no `[FAIL]` or `[todo]` remains: until then the
fixes come first, then `setup` again.

The check covers both `drishti-console/requirements.txt` and `config/compute/locks/python.lock` (the server's compute pool checks its interpreter against the lock; a missing pin names its file; the two files must agree on every pin) and prints the missing list as one `py -3.13 -m pip install name==ver ...` line.

`--check` changes nothing; it verifies the libraries name by name (every requirement's installed version against its
spec, the Lake wheel against `lib/lake-wheel.pin`) and names what is missing or wrong (exit 1). The Python setup ran with is written into the settings file as `drishti.python` (`dev.ini`; with `--settings <file>` that file, and no `dev.ini` is made;
a value naming another Python that is there is kept; one naming a missing file is replaced, and setup says so): `start console`, the cluster and the feed schedules run it, and the server uses it for its Python
work wherever that work's own setting is blank ([CONFIGURATION.md](../admin/CONFIGURATION.md): `drishti.python`; `DRISHTI_PYTHON` overrides it). On
Windows pip uses the Windows certificate store (pip's `truststore`), so it works behind a company proxy as Maven does.

| Option | Meaning |
|---|---|
| `--check` | only report, change nothing; exit 1 when something needs doing |
| `--home HOME`, `--data-dir DIR` | the install and data folders to use |
| `--envs-dir DIR` | the settings folder (default: the folder `DRISHTI_ENVS` names, else the folder `drishti-envs` in the user's home folder) |
| `--java-home DIR` | the JDK to check |
| `--wheels FOLDER` | the unzipped offline wheel pack, only to name it in the printed pip commands (default `DRISHTI_WHEELS`, else the folder `drishti-wheels` in the user's home folder) |
| `--system` | accepted for old command lines and ignored: setup always uses the Python you run it with |

**`build jar|modules|all`** refuses in one line while a server of this install runs (from an IDE, a terminal or `start`): *stop the server
first: pid N on port P runs the jar and the modules this build replaces* (Windows keeps a running jar locked). **`build jar`** runs one Maven command, `clean package -DskipTests -pl :drishti-app -am` (never `install`), with the install's Maven
wrapper; the build itself installs the server's exec jar into `<home>/lib` (`-Ddrishti.home.lib`), where every start finds it, replacing
any other server jar there (`lib/ext` is never touched). Options: `--java-home DIR`, `--offline` (Maven `-o`), `--maven-repo DIR` (`-Dmaven.repo.local`; default `DRISHTI_LOCAL_MAVEN_REPO`, else Maven's own), `--engines-home DIR` (the `drishti-platform-engines` checkout; default `DRISHTI_ENGINES_HOME`), `--no-copy`
(`-Ddrishti.install.skip=true`: the jar stays in `kernel/drishti-server/target`), `--dry-run` (print the Maven command, build nothing). It
says which modules are missing or stale for the new jar.

**`build sdk`**: the Module SDK folder `<home>/sdk` (`repo/`, a Maven file repository with every Drishti artifact a module build asks for: the kernel API, `drishti-module-parent`, the archetype and the pinned Drishti products; `settings.xml` naming it by absolute path; `drishti-module-parent/pom.xml`), so a module is built from it with no Drishti source ([DEVELOPER_GUIDE.md section 1.6](DEVELOPER_GUIDE.md#16-the-module-sdk)). Maven runs `package`, never `install`. `--framework` writes every reactor artifact with the test-jars as well (the lockstep tier for an application; [section 1.6](DEVELOPER_GUIDE.md#16-the-module-sdk)). Options: `--java-home DIR`, `--offline`, `--maven-repo DIR`, `--no-maven` (assemble from the jars and poms an earlier build left in `target/`), `--out DIR` (write the SDK folder there instead of `<home>/sdk`), `--framework`, `--dry-run`.

A checkout or lane worktree has no `sdk/` until this command has run on it: an application's `tools/app.py` (`check`, `it`, `drill`) reads `<framework>/sdk/settings.xml` and stops with this command named when it is missing. In a lane run `python tools/drishti.py build sdk --framework --offline --maven-repo <the lane's m2>` once after `build jar` (the batch set does the same as its `sdk` step); `sdk/` is generated, never copied from another checkout.

**`build modules [ID ...]`** and **`build all`**: the server jar holds no module; each is a package `<id>-<version>.dmod` in `<home>/modules` with `first-party.yaml` beside them. Each is one Maven command (no Python runs in it): `build modules` is `clean package -DskipTests -pl :drishti-modules -am -Pmodules-only` (the packages stamped for the jar already in `<home>/lib`; no new jar, and no platform engine is installed, so no engines checkout is needed), `build all` is `clean package -DskipTests -pl :drishti-app,:drishti-modules -am` (the jar and the packages, everything stamped for the jar it builds). `packaging/dist` packs every module with the one packer (`module pack`), runs the conformance checks of the modules with a server part, and installs the packages into `<home>/modules` (`-Ddrishti.home.modules`): each through a `.part` file and one replace, an older file of the same module removed, then `first-party.yaml`; `build all` installs the jar into `lib/` too. Named ids install only those packages (`-Ddrishti.modules.ids=a,b`). Options: `--java-home DIR`, `--offline`, `--maven-repo DIR`, `--engines-home DIR`, `--dry-run`, `--no-copy` (`-Ddrishti.install.skip=true`: nothing installed; the jar stays in `kernel/drishti-server/target`, the packages in `packaging/dist/target/dmod`). IntelliJ IDEA runs `build all` and `build modules` as the Maven configurations **Drishti: build all** and **Drishti: build modules** ([IDE_GUIDE.md](IDE_GUIDE.md#13-the-maven-build-launchers)). A package whose module folder changed, or that is stamped for another jar, is *stale*: `start server`, `start cluster` and a test session refuse it, naming the module and the command.

**`start server|console|all|cluster`** and **`stop server|console|all|cluster`**:

| Command | What it does |
|---|---|
| `start server` | the server, alone or as a cluster node (with no settings file, neither `--settings` nor `<settings folder>/dev.ini` of this checkout, and no `--data-dir`, it refuses with the `setup` line, even when a data folder is there): temp folder, memory settings and logs under the data folder, waits for health, prints the LAN address |
| `start console` | the console on the one Python (`DRISHTI_PYTHON`, else `drishti.python` of the settings file, else the Python running `drishti.py`), pointed at `--server`; waits for `/healthz`. It never makes an environment or installs anything: a Python lacking the console's libraries is refused with the list and the pip command, before anything is made (`start all` asks before the server starts) |
| `start all` | one server and one console on this machine, in the background |
| `start cluster` | a cluster on one machine from a cluster file (`--cluster FILE`, default `deploy/stack/stack.yaml`): the nodes, then the console; or only the nodes named (`console` names the console). `--host IP`, `--port NODE=PORT` (repeatable) and `--console-port [NAME=]PORT` set the address and ports: command line > environment (`DRISHTI_STACK_HOST`, `DRISHTI_STACK_PORT_<NODE>`, `DRISHTI_STACK_CONSOLE_PORT`) > the cluster file > default; give `stop` and `status` the same |
| `stop server`, `stop console`, `stop all`, `stop cluster` | stop by the pid file only, never by name: graceful first, forced after `--timeout` |

Options of `start server`, `start console` and `start all`:

| Option | Meaning |
|---|---|
| `--home`, `--data-dir`, `--java-home` | the roots and the JDK, as above (`start console` has no `--java-home`) |
| `--env-file FILE` | `KEY=VALUE` lines put into the process's environment; secrets stay off the command line and are never printed |
| `--demo` | the demo profile, `config/profiles/demo.ini` (the offline demo on the lakes; the file **Drishti: run server (demo)** names), with development secrets and the `drishti-dev-admin` account: not for production |
| `--distribution NAME` | `finance`, `public-sector`, `kernel`, `all` or a file path (`DRISHTI_DISTRIBUTION`). A file is the server's, which compiles it: `start all` gives it to the server alone and the console follows; `start console` takes a name only ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md)) |
| `--background` | detach: log and pid file under `logs/` and `run/` |
| `--port PORT` | the server's port (default `DRISHTI_PORT`, else `server.port` of the settings files, else 18480); the console's (default `DRISHTI_CONSOLE_PORT`, else `console.server.port`, else 17480). `start all` has `--server-port` and `--console-port` (same order) |
| `--host IP` | `start console`: the address it listens on (default `DRISHTI_CONSOLE_HOST`, else `console.server.host` of the settings files, else every interface) |
| `--heap SIZE` | the server's `-Xmx` (default `drishti.launch.heap` of the settings files: 4g in the demo profile; else 2g) |
| `--jar FILE` | a server jar for one run (default the newest in `<home>/lib`) |
| `--packs LIST`, `--lake-root DIR` | the packs to load (beats a profile's `drishti.packs.enabled`; default `DRISHTI_PACKS`, else the packs of the modules that are on), the Delta root (`DRISHTI_DELTA_ROOT`) |
| `--iceberg`, `--iceberg-root DIR` | serve the stores from Iceberg tables: the connectors folder is `config/connectors.examples/iceberg` (settings only; nothing is written); the tables' root (`DRISHTI_ICEBERG_ROOT`) |
| `--java-opt FLAG`, `--server-arg ARG`, `--workdir DIR` | one more JVM flag, one more server argument (both repeatable); the server's working folder |
| `--wait SECONDS` | how long to wait for the health answer (server 300, console 90) |
| `--node NODE`, `--node-dir DIR`, `--node-data DIR`, `--seed HOST:PORT`, `--advertise IP` | a cluster node: its id (pid, log and temp folder are named after it), its Drishti\*net folder, its own data folder, a member to join through, the address it advertises (default `DRISHTI_ADVERTISE_HOST`, else this machine's real address, never a loopback one). Their other defaults: `DRISHTI_NET_DIR`, `DRISHTI_NODE_DATA`, `DRISHTI_NET_SEED` (comma-separated); a node's inputs have no settings-file key |
| `--server URLS` | `start console`: the server, or a cluster's entry nodes, comma-separated (default `DRISHTI_SERVER`, else this machine's LAN address and port 18480; none under the production profile) |
| `--name NAME` | `start console`: a name when several consoles run from one data folder (`run/console-<name>.pid`) (start makes no environment; `setup` checks the libraries) |

`stop` takes `--data-dir`, `--env-file` and `--timeout SECONDS`; `stop server` takes `--node NODE` and `--all-nodes` (every server pid
file of the data folder), `stop console` takes `--name NAME`, `stop all` takes `--all-nodes`, `stop cluster` takes `--cluster FILE` and node
names. Exit codes of `start`: 0 ok, 1 failed, 2 a wrong option, 3 already running or the port in use.

**`drishti.py status`** shows pid, state, port, health answer, distribution and LAN address of every process started from the data
folder, and every server or console of this install started elsewhere (an IDE's launcher, by hand) as `server (elsewhere)`, found by its
command line, its port from the settings files it names; `--cluster FILE` adds the members each node sees and the console's servers. Options: `--home`, `--data-dir` (repeatable),
`--env-file`, `--cluster`. Exit 0 when every process found runs and answers (or none was started), 1 when one is not running or not
answering.

**`drishti.py launchers`** writes the IDE launchers (into each project's own `run-configs/`: IntelliJ's (`drishti`: the Maven builds and the Remote JVM Debug attaches to a server, folders `IntelliJ-drishti-build`, `-run`, `-test`) and PyCharm's (`drishti-console/run-configs/`: the Python ones, each calling `tools/ide_launch.py`, which reads the settings folder from the environment variable `DRISHTI_ENVS`; `PyCharm-console-setup`, `-data`, `-run`, `-check`); no `.idea` is in the source; every Python launcher runs on the project interpreter you choose) and the tables of IDE_GUIDE section 4
from one table, `tools/launch/launchers.yaml`; the files are committed. `launchers --check` changes nothing and exits 1 naming each file
that differs (the drill's gate runs it). `launchers --machine` writes this machine's `<settings folder>/jvm-<profile>.args`, the JVM options
of the deployment files: `serverstart.jvm_flags`, the function `start server` runs, with the data folder of `dev.ini` and the profile.
`launchers --list` prints every committed launcher by group with the exact command it runs and its working folder (Maven: `mvnw` + goals; Python: the one
Python (`DRISHTI_PYTHON`, else `drishti.python`, else the running Python) + script + parameters; JAR Application: `java` + VM options, `@` files included,
+ `-jar` + arguments; Remote JVM Debug: `attach-debugger host:port`, listed and never run), read from the `run-configs/*.run.xml` files themselves. `launchers --run "<name>"` (the whole name or a prefix that names one launcher,
e.g. `--run "Drishti: run server (demo)"`) runs exactly that command in that folder with the launcher's environment variables, streams the output and returns
the exit code; an unknown or ambiguous name is one `[FAIL] launcher "<x>": <why>. Fix: <the --list command>` (exit 1). A launcher that asks for a value in the IDE (the file of **Drishti: run loader (file into the lake)**) takes it from `--input`, e.g.
`launchers --run "Drishti: run loader" --input C:\data\curves.jsonl`.

```
python tools/drishti.py setup                                                        # once per machine
python tools/drishti.py build all                                                    # the server jar into <home>/lib, the module packages into <home>/modules
python tools/drishti.py --settings <settings folder>/dev.ini start all --demo           # server, then console
python tools/drishti.py status
python tools/drishti.py stop all
python tools/drishti.py start cluster --cluster deploy/stack/stack.yaml drishti-b console
```

### `hot`: the hot memory

`drishti.py hot <command>` calls the node's hot-memory routes (`/api/v1/admin/hot`) as an administrator; each answer is the API's JSON, printed as it is, and every change is audited. What the tiers are, the
settings and the Admin page are [OPERATIONS_GUIDE.md section 7.7](OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates). Server URL and token follow section 3.

| Command | Does | Options |
|---|---|---|
| `hot status` | one row per entry (module, target, date, variant, state, tier, pinned, bytes, leases, readers, stamp) and each target's warm-up progress | `--module`, `--target`, `--date`, `--variant` |
| `hot window` | a target's window, newest first: built, building, failed (why, retried when), waiting, on request | `--target` |
| `hot load` | warm a date now (joins a build in flight), or at an instant | `--target` and `--date` (required), `--variant`, `--tier mapped\|resident` (default `mapped`), `--at 2026-12-31T22:00:00Z` (a UTC instant: schedule it) |
| `hot pin`, `hot unpin` | keep a date (every variant) in a tier, outside the roll and the clean-up; release it | `--target`, `--date` (required); `pin`: `--tier resident\|mapped` (default `resident`) |
| `hot delete` | delete hot files only, never the lake; a file being read is marked and goes when its last reader leaves | at least one of `--module`, `--target`, `--date`, `--variant`, or `--all` (without one the command exits 2) |
| `hot schedules`, `hot health` | the scheduled loads; UP, DEGRADED or DOWN with the reasons | |

```
python tools/drishti.py hot status --target var --date 2026-11-30
python tools/drishti.py hot load --target var --date 2026-12-31 --tier resident --at 2026-12-31T22:00:00Z
python tools/drishti.py hot pin --target var --date 2026-11-30
python tools/drishti.py hot delete --date 2026-10-30
```

## 9. `connector` and `net`

### `connector`: list, get, apply, delete, test, plugins, enable, disable, reset, history

Admin → Connectors from the terminal ([the model, the file format and every store's example: DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)).
A **connector** is one YAML file in the connector folder (`config/connectors/`, `drishti.sources.connectors-dir`), and **the file name is the connector's name**.
Packs only name the connectors they read through. You need an administrator; a personal API token needs the **`packs:admin`** scope. All commands take the usual
`--server`, `--token-file`, `--user`, `--timeout` and `--json` (machine-readable output). Exit: **0** done; **1** refused by the server (with the `DRS-` code) or, for `test`, the
connector does not work; **2** usage (no such file, unknown option). The server applies a change to that one connector without a restart.

| Command | Does | Options |
|---|---|---|
| `connector list` | every connector: where it is defined, plugin, kinds, state, which packs use it, problems | `--origin file\|pack\|application\|admin`, `--status running\|disabled\|failed\|idle\|not_loaded` |
| `connector get NAME` | the effective settings (credentials masked), the file's path, kinds, state and **version** (the ETag) | `--yaml` prints only the file's text |
| `connector apply FILE` | create or change a connector from a YAML file; the name is the file name without `.yaml` | `--name N` (override), `--if-match V` (the version you expect; default: read it now), `--test-first` (try the settings on the real source and apply only if they work), `--confirm` (go ahead although it switches off a connector packs use) |
| `connector delete NAME` | switch the connector off and hide it (no file is removed: the answer names the file or pack that still defines it, for you to remove); a connector only an Admin edit defines is gone with it | `--if-match V`, `--confirm` |
| `connector test [NAME]` | start a throwaway instance on the saved settings, or the settings of `--file`, ask it what it holds, close it; exit 1 when it fails | `--file F` |
| `connector plugins [NAME]` | the installed plugins; with a name, the settings that plugin reads (type, default, required, secret) | |
| `connector enable NAME`, `disable NAME` | switch on or off, keeping the rest of the file | `--confirm` |
| `connector reset NAME` | withdraw the Admin override: the pack's template and your site file decide again (the withdrawn text is kept in the history) | |
| `connector history NAME` | the kept earlier texts of the Admin override (restore them in the page or with `POST .../restore/{id}`) | |
| `connector export NAME` | print the Admin override as YAML; the tool writes a file only where you say | `--effective` (the merged connector instead), `--out F` |

`apply` reads the connector's current version and sends it as `If-Match`, so it is safe in a GitOps job: someone else's edit in between makes the job fail with
`DRS-5032` instead of being overwritten. A new connector needs no version. A literal credential in the file is refused with `DRS-5031`; write `${ENV_VAR}` or `file:/path`.

```text
$ python3 tools/drishti.py connector list
<n> connector(s) in <repo>/config/connectors   (watching: WATCHING)
  name               origin  plugin    kinds                                                        state           used by            problems
  -----------------  ------  --------  -----------------------------------------------------------  --------------  -----------------  --------
  civic-store        file    delta     jurisdiction,party,office-holder +3                          running         world-economy
  ecb-estr-feed      file    feed      rate-fixing                                                  disabled        market_data
  ecb-fx-feed        file    feed      fx-spot                                                      disabled        market_data
  fred-feed          file    feed      rate-fixing                                                  disabled        market_data
  macro-store        file    delta     economy,macro-indicator,economic-forecast +4                 running         world-economy
  market-store       file    delta     ir-curve,repo-curve,fx-spot +17                              running         market_data
  news-feed-store    file    delta     news,quote                                                   running         news-and-markets
  news-store         file    delta     news-topic,listed-company,news,quote                         running         news-and-markets
  nyfed-sofr-feed    file    feed      rate-fixing                                                  disabled        market_data
  reference-store    file    delta     counterparty,counterparty-group,issuer +7                    running         core
  us-treasury-feed   file    feed      ir-curve                                                     disabled        market_data
  ...
```

(A few rows of a stock install after `lake demo`; the feeds ship disabled.) The `origin` is `file` (a file in the folder), `pack` (a
pack's template that has no file yet) or `application` (the deprecated `drishti.sources.connectors` of the server's own configuration, then flagged
`deprecated` under the table).

```text
$ python3 tools/drishti.py connector get site-curves
connector site-curves   origin file   plugin file   running   version 3e4b312691e95f5c
  file /srv/drishti/config/connectors/site-curves.yaml
  kinds ir-curve
  settings (credentials masked):
  setting        value
  -------------  ---------------------
  root           /srv/site/lake
  lookback-days  10
$ python3 tools/drishti.py connector get site-curves --yaml
# A site connector: no pack suggests it.
plugin: file
kinds: [ir-curve]
description: Curves from the site's drop folder
settings:
  root: /srv/site/lake
  lookback-days: '10'
```

```text
$ python3 tools/drishti.py connector plugins
  plugin     tls  settings
  ---------  ---  --------
  derived         0
  demo            7
  file            12
  delta           26
  aerospike  yes  26
  redis      yes  36
  mongodb    yes  31
  iceberg         23
  duckdb          17
  feed       yes  19
  kafka      yes  22
  activemq   yes  18
  rabbitmq   yes  19
  s3         yes  23
  rest       yes  17
  jdbc       yes  32
$ python3 tools/drishti.py connector plugins file
plugin file
  setting            type                default    what it is
  -----------------  --------  --------  -------    ------------------------------------------------------------------------------
  root               path      required             Folder of documents
  domain             string                         Domain
  id-field           string                         Field holding the entity id
  rescan-seconds     int                            Rescan interval
  lookback-days      int                            Days of history to index
  max-load-rows      int                            Documents to load at most
  max-document-mb    int                            Largest document
  max-nesting-depth  int                            Deepest nesting
  index-cache-mb     int                            Index cache size
  source-name        string                         The name documents carry as their provenance (default: the connector's name)
  mode.*             string                         Per-kind read mode (mode.<kind>)
  stale-after        duration                       Mark the source stale when it has received nothing for this long (15m, 2h, 1d)
```

`test` reports whether the source is reachable, its health and how long it took, then per kind the newest business dates and how many entities the source holds
(`≥` marks a count that hit the search cap). A failure is explained in words, with a hint for TLS and network errors, and exits 1:

```text
$ python3 tools/drishti.py connector test site-curves
site-curves (file): reachable, health UP, 7 ms
  kind      business date  rows  note
  --------  -------------  ----  ----
  ir-curve  2026-10-05     28
  ir-curve  2026-10-02     28
$ python3 tools/drishti.py connector test ledger-db
ledger-db (jdbc): PROBLEM: DOWN: Connection to 127.0.0.1:59997 refused. Check that the hostname and port are correct and that the postmaster is accepting TCP/IP connections. (reconnecting)
  note: kinds: kind 'ledger-entry' is not owned by a loaded pack (loaded: bond, book, calendar, cap-vol-surface, ccp, central-bank, clearing-account, commodity, and 66 more)
[exit 1]
```

Applying a file. The first file below holds a literal password and is refused before anything is written; with a reference it is accepted, and applying it
again with a changed value says which settings changed:

```text
$ python3 tools/drishti.py connector apply orders-lake.yaml
drishti: the server said 422 DRS-5031: DRS-5031 the connector is not valid: settings.password: a credential is never written into a connector file; use an environment reference such as ${PASSWORD} or a file: reference such as file:/run/secrets/password
[exit 1]
$ python3 tools/drishti.py connector apply orders-lake.yaml --test-first
applied orders-lake: running; changed (new connector), root; version 3694fd093d970a61
$ python3 tools/drishti.py connector get orders-lake
connector orders-lake   origin file   plugin file   running   version 3694fd093d970a61
  file /srv/drishti/config/connectors/orders-lake.yaml
  kinds ir-curve
  settings (credentials masked):
  setting  value
  -------  -----
  root     /tmp
$ python3 tools/drishti.py connector apply orders-lake.yaml
applied orders-lake: running; changed lookback-days; version 3ec110fbdf22d988
$ python3 tools/drishti.py connector history orders-lake
  version             kept at                         bytes
  ------------------  ------------------------------  -----
  20261010T140558502  2026-10-10T14:05:58.501804365Z  90
```

Switching off or deleting a connector packs use asks first (`DRS-5032`, exit 1) and goes ahead with `--confirm`; a connector a pack's template suggests is never deleted:

```text
$ python3 tools/drishti.py connector disable market-store
drishti: the server said 409 DRS-5032: DRS-5032 disabling connector 'market-store' would stop serving pack market_data (ir-curve, repo-curve, fx-spot, ...); repeat with confirm=true to go ahead
[exit 1]
$ python3 tools/drishti.py connector disable market-store --confirm
market-store is off (disabled)
$ python3 tools/drishti.py connector enable market-store
market-store is on (running)
$ python3 tools/drishti.py connector delete market-store
drishti: the server said 409 DRS-5032: DRS-5032 connector 'market-store' is named by pack market_data's template, so it is not deleted: reset it to the pack's default, or disable it
[exit 1]
$ python3 tools/drishti.py connector delete orders-lake
orders-lake is switched off and hidden; /srv/drishti/config/connectors/orders-lake.yaml still defines it: remove that file to remove the connector for good
```

`connector reset NAME` prints `NAME is back to the pack's default (running)` and keeps your previous text in `connector history`. With `--json` every command prints
the server's answer unchanged. Errors: `DRS-5031` invalid (422), `DRS-5032` stale version, existing file without `--if-match`, or in use without `--confirm`
(409), `DRS-5033` no such connector (404); see [API_REFERENCE.md](API_REFERENCE.md#222-connectors-apiv1adminconnectors).

**Try a connector file before you apply it.** `connector test --file F` starts a throwaway instance on the server with that file's
settings and saves nothing. The lake of [section 7](#7-lake-a-large-json-export-into-a-delta-lake), tried as a connector:

```
$ cat tools-curves.yaml
plugin: delta
description: the curves of the command-line guide (lake build)
kinds: [ir-curve]
settings:
  root: <repo>/lake
  domain: market
$ python3 tools/drishti.py connector test --file tools-curves.yaml --server http://127.0.0.1:19590
tools-curves (delta): reachable, health UP (engine: native), <ms> ms
  kind      business date  rows  note
  --------  -------------  ----  ----
  ir-curve  2026-09-23     28
  ir-curve  2026-09-22     28
```

Applying that file would add a second connector serving `ir-curve` beside the market-data pack's `market-store`; to read the lake in place of the
demo lake, edit that connector's settings instead (Admin → Connectors, or `connector get market-store --yaml`, edit, `connector apply`).

### `net`: Drishti*net's config/net/ folder

`drishti.py net list | check | add-peer | set` work on the folder of Drishti*net's files ([CLUSTER_GUIDE.md section 1](CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)) on this machine, with no
server needed: they check every file as the server does (the same rules, the same line numbers) and refuse to write a file the server would
refuse. `net members` reads the member table of a running server. The folder is `--dir`, else `DRISHTI_NET_DIR`, else `./config/net` (the server's
`drishti.net.dir`); a write is atomic and keeps the previous text under `<data dir>/net/history/` (`--data-dir`, else `DRISHTI_DATA_DIR`, else
`./data`), and a running server picks it up by itself. The cluster key is only ever written as a reference; a key in clear is refused.

| Command | What it does |
|---|---|
| `net list [--json]` | The files (in force, refused, absent), whether the cluster is on, this node's address, tags and key state, the seeds |
| `net check [FILE ...] [--json]` | Checks every file (or those named); exit 1 when one would be refused, with each problem's file, line and setting |
| `net add-peer NAME URL [--tags a,b]` | Writes `peers/NAME.yaml`, a seed (`URL` is `host:port` or an address) |
| `net set KEY [VALUE]` | Changes one setting: `node.enabled true`, `node.tags region:emea,tier:batch`, `gossip.interval 2s`, `access.roles.analyst.nodes n-a,region:emea`, `peers.drishti-a.url http://host:port`; an empty value removes it |
| `net members` | The member table of a running server (`GET /api/v1/net/members`; an administrator's token) |

Real output, on an empty folder:

```text
$ drishti.py net list
config/net at <your folder>/config/net: Drishti*net is off (a single server, as without the cluster)
  node.yaml     absent (defaults)
  gossip.yaml   absent (defaults)
  routing.yaml  absent (defaults)
  access.yaml   absent (defaults)

$ drishti.py net set node.enabled true
drishti: node.yaml was not written: enabled: true needs the cluster key: secret: ${DRISHTI_NET_SECRET} with the variable set (at least 32 bytes)
  error   node.yaml  secret: enabled: true needs the cluster key: secret: ${DRISHTI_NET_SECRET} with the variable set (at least 32 bytes)
(exit 1)

$ drishti.py net set node.secret '${DRISHTI_NET_SECRET}'
wrote <your folder>/config/net/node.yaml
$ drishti.py net set node.advertise-url http://127.0.0.1:18784
drishti: node.yaml was not written: 'http://127.0.0.1:18784' is a loopback or wildcard address (loopback): the address this node advertises must be an address other machines can call (this machine's address is 192.168.1.20: use http://192.168.1.20:18784); or leave advertise-url out and the node advertises that address with its port
  error   node.yaml:3  advertise-url: 'http://127.0.0.1:18784' is a loopback or wildcard address (loopback): [the same message]
(exit 1)
$ drishti.py net set node.advertise-url http://192.168.1.20:18784
wrote <your folder>/config/net/node.yaml
$ drishti.py net set node.tags region:emea,tier:batch
wrote <your folder>/config/net/node.yaml
$ export DRISHTI_NET_SECRET=...            # at least 32 bytes, from your secret store
$ drishti.py net set node.enabled true
wrote <your folder>/config/net/node.yaml
$ drishti.py net add-peer drishti-a 192.168.1.20:18783 --tags region:emea
wrote <your folder>/config/net/peers/drishti-a.yaml

$ drishti.py net check
3 file(s) checked in <your folder>/config/net: 1 error(s); those files would be refused
  error   gossip.yaml:1  fanout: 'lots' is not a whole number
(exit 1)
```

Members advertise only a real address ([CLUSTER_GUIDE.md section 2](CLUSTER_GUIDE.md#2-a-cluster-of-three)): `localhost`, `127.x.x.x`, `::1`,
`0.0.0.0` and `::` are refused in `advertise-url` and in a seed's URL, and the message names this machine's address. `advertise-url` may be
left out: the node then advertises this machine's primary IPv4 address with the server's port (Admin → Cluster → Members shows it as *detected*).

The file `net set` wrote:

```yaml
# config/net/node.yaml (Drishti*net, docs/guides/OPERATIONS_GUIDE.md)
secret: ${DRISHTI_NET_SECRET}
advertise-url: http://192.168.1.20:18784
tags:
- region:emea
- tier:batch
enabled: true
```

Exit: 0 done, 1 refused or a file has an error, 2 usage (a bad peer name, a key that names no file).

## 10. `view`, `history` and `convert`

### `view get` and `view explain`: a view in the terminal

`view get KIND/ID [--date D] [--table|--json]` prints the strip and every panel as text tables (key/value fields, tables and ladders, timelines,
waterfalls and bars, series summarised as first/last/min/max, graphs and links); `--json` prints the server's view unchanged.
`view explain KIND/ID [--date D] [--panel ID]` prints the About answer: what you are looking at, the glossary of every field
shown, where the data came from, and why this layout (the Sutra that matched and the match trace). Both are the **caller's**
view: field masks and entitlements of your token apply exactly as in the browser.

```
$ python3 tools/drishti.py view get economy/ECON-CAN
$ python3 tools/drishti.py view get economy/ECON-CAN --date 2026-11-27 --json
$ python3 tools/drishti.py view explain economy/ECON-CAN
$ python3 tools/drishti.py view explain economy/ECON-CAN --panel <panel id>
```

`view get` prints the title line, the strip as a `Key figures` table, then every panel under its title with, in brackets, its kind, id and
key. `view explain` prints `What you are looking at`, the `Glossary` of the fields shown, `Where the data came from` (source, generation, fetch and
update times, health), `Why this layout` (the Sutra that matched and the match trace) and the `Next:` keys.

### `history`: an entity over time

`drishti.py history KIND ID` prints one row per business day the entity has data, newest first, a changed cell marked `*`: the same
answer as the console's history page (`EQ EQ-CSCA 30 <GO>`, [USER_GUIDE › History](USER_GUIDE.md#history-an-entity-over-time)),
read from `GET /api/v1/history/{kind}/{id}` with your token, so masks apply.

```text
drishti.py history equity EQ-CSCA --days 30                       the last 30 business days with data (the default)
drishti.py history equity EQ-CSCA --range 3M --fields PRICE,CHANGE_1D
drishti.py history equity EQ-CSCA --from 2026-09-01 --to 2026-09-30 --diff
drishti.py history equity EQ-CSCA --days 30 --changes-only --json
drishti.py history equity EQ-CSCA --days 30 --csv > eq-csca.csv
drishti.py history equity EQ-CSCA --days 30 --jsonl > eq-csca.jsonl  # a day a line, keyed as the CSV's header
```

| Option | Does |
|---|---|
| `--days N` | the last N business days on which the entity has data |
| `--range R` | a calendar range: `30D`, `2W`, `3M`, `1Y`, `YTD`, `MTD`, `QTD` |
| `--from D`, `--to D` | between two business dates (`--to` defaults to the latest) |
| `--fields A,B` | only these top-level fields |
| `--known-at T` | the history as it was known at an instant (stores with time travel: Delta, Iceberg) |
| `--diff` | each day's changes against the day before, listed after the table |
| `--changes-only` | only the days on which something changed |
| `--json`, `--csv`, `--jsonl` | the server's answer as JSON; the table as CSV (UTF-8 with a BOM, CRLF, formulas kept as text); the table as JSON Lines (a day a line, the CSV's column names, numbers as numbers) |

`drishti.py history equity EQ-CSCA --days 30 --changes-only` prints a header line (the mnemonic and id, `HISTORY`, the date range, how many days have data and how
many of them changed), the title line, a table with one row per day newest first (a changed cell marked `*`), and ends with `<m> of <n> days changed`. `⟲2` marks a day the store kept two versions of (the latest shown); `•••` is a field masked for you. Exit codes: 0; 1 when the server
refused (the code and its message on standard error) or some days could not be read (`partial`); 2 for usage.

### `convert`: CSV, a JSON array or a folder of `.json` files into JSON Lines

JSON Lines is Drishti's data format ([DATA_GUIDE.md](DATA_GUIDE.md#2-data-formats-json-lines-is-the-standard)), and no connector reads CSV. `drishti.py convert FILE` (`tools/convertcmd.py`) turns what you have into JSON Lines, one object a line, streaming (a large
JSON array is never read whole):

```text
drishti.py convert curves.csv                          curves.jsonl: one line per CSV row, cells typed (numbers, true/false; empty: null)
drishti.py convert curves.json --out curves.jsonl.gz     a JSON array: one line per element (one object: one line); .gz gzips
drishti.py convert data/feeds/notes                    notes.jsonl beside the folder: one line per <id>.json, the file name as "id"
drishti.py convert data/feeds/fixing/SOFR-HISTORY.csv --rows-document --out data/feeds/fixing.jsonl
                                                       one line {"id": "SOFR-HISTORY", "rows": [...]}: the file connector's reading of a
                                                       CSV feed file, so FIX SOFR-HISTORY opens the same document
drishti.py convert big.json --out -                    to standard output
drishti.py convert ir-curve.tar.gz                    ir-curve.jsonl: an archive's JSON Lines, its members in name order
drishti.py convert curves.zip --dataset ir-curve      ir-curve.jsonl: the archive's one dataset, named
drishti.py convert bundle.zip                          bundle/ir-curve.jsonl, bundle/fx-spot.jsonl: one file per folder (each a dataset)
```

| Option | Does |
|---|---|
| `--out FILE` | where to write (default: the input's name with `.jsonl`; a folder: `<folder>.jsonl` beside it; `-`: standard output) |
| `--rows-document` | a CSV file becomes one line, `{"id": <file name>, "rows": [...]}`, as the file connector serves a CSV feed file |
| `--force` | replace an existing output file |
| `--dataset NAME` | an archive without folders: the name of its one dataset, so of the output (default: the archive's name, `ir-curve.tar.gz` → `ir-curve.jsonl`) |

An archive (`.zip`, `.tar.gz`, `.tgz`, `.tar`) is read by the loaders' archive rule ([DATA_GUIDE.md section 2.7](DATA_GUIDE.md#27-archives-zip-and-tarballs)):
without folders, its JSON Lines members become one file; with folders one level deep, one file per folder in the folder `--out` names
(default: the archive's name beside it); other members are skipped with a note, and an unsafe or mixed archive is refused.

`drishti.py convert data/feeds/fixing/SOFR-HISTORY.csv --rows-document --out data/feeds/fixing.jsonl` prints
`data/feeds/fixing.jsonl: 1 lines from data/feeds/fixing/SOFR-HISTORY.csv`. A line that cannot be read stops the run and names it
(`bad.ndjson:2: ...`); nothing is written then. Exit codes: 0 converted; 1 a file could not be read or the output exists (without
`--force`); 2 usage or no such file.

## 11. `design`: the Screen Designer over REST

The same designs the **Build** workbench shows, from a terminal or a pipeline: create one from samples and/or a Sutra file,
check it against every sample, save edits made in your editor, send it for review, and let an approver decide. Everything the
screens do about review is in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#322-saving-and-proposing); the endpoints are in
[API_REFERENCE.md](API_REFERENCE.md).

`design create --notes "TEXT"` keeps a note on the design.

| Command | Does | Endpoint |
|---|---|---|
| `design list` | your designs | `GET /api/v1/builder/designs` |
| `design create` | a design from `--samples` (files or folders of `.json`) and/or `--from-sutra FILE` or `--base name@version`; `--autodesign` drafts a Sutra from the samples | `POST /designs`, `/designs/{id}/samples`, `/designs/{id}/autodesign` |
| `design get ID` | summary; `--yaml` prints only the Sutra; `-o FILE` writes it | `GET /designs/{id}` |
| `design save ID FILE` | replaces the Sutra with a file (a new revision) | `PATCH /designs/{id}` |
| `design check ID` | runs it against every sample; exit 1 on any problem | `POST /designs/{id}/check` |
| `design autodesign ID` | drafts a Sutra from the samples | `POST /designs/{id}/autodesign` |
| `design propose ID` | sends it for review (governance on), or saves it (off) | `POST /designs/{id}/propose` |
| `design proposals` | proposals, `--status pending` | `GET /api/v1/sutras/proposals` |
| `approvals approve\|reject sutra PROPOSAL` | decides it in the one queue (`--comment`; a rejection needs one) | `POST /api/v1/approvals/sutra/{id}/approve\|reject` |
| `design export ID -o f.zip` | the design as a pack-fragment zip | `GET /designs/{id}/export` |
| `design import f.zip` | zip of a pack folder (or Sutras, tests, samples) as designs | `POST /designs/import` |
| `design bind [ID]` | with no id: is file binding on; with `--file F` / `--sync` / `--save` / `--unbind` | `GET /designs/binding`, `POST /designs/{id}/bind\|sync\|save-file`, `DELETE .../bind` |
| `design delete ID` | deletes one | `DELETE /designs/{id}` |

**Create, check, hand over.** Against the quick-start server (sign-in on, `DRISHTI_STUDIO_SAVE=true`, the development administrator's
token in `DRISHTI_TOKEN`), with a country document of the Sutra examples as the sample:

```bash
export DRISHTI_SERVER=http://localhost:18480
python3 tools/drishti.py design create --name country-demo --kind economy --samples docs/guides/examples/map.json --autodesign
python3 tools/drishti.py design list
python3 tools/drishti.py design check bdc51fed0ce7
python3 tools/drishti.py design propose bdc51fed0ce7 --note "first cut"
python3 tools/drishti.py design proposals
python3 tools/drishti.py approvals reject sutra P-000002 --comment "not this time"      # or: approvals approve sutra P-000002 --comment "looks right"
```

```text
created bdc51fed0ce7  country-demo  kind country-brief  status draft  rev 1
  samples: map.json
bdc51fed0ce7  country-demo                country-brief draft     rev 1   1 sample(s)
...
check of rev 1: all samples ok
proposed: proposal P-000002 for country-brief-auto v1 is pending; an approver decides it
P-000002  country-brief-auto v1  pending  by drishti-dev-admin
P-000001  counterparty-mine v1  withdrawn  by drishti-dev-admin
sutra P-000002  REJECTED
```

`design list` also lists your other designs (the drafts of **Create → New pack** are designs too); the ids and proposal numbers are your
own. `approvals approve sutra` answers the same way (`sutra P-000002  APPROVED`) and puts the Sutra live: on a
shared server, reject or delete what you only tried (`design delete bdc51fed0ce7`).

(`design check` exits 1 and lists each failing sample when something does not render.)

A rejection without a comment is refused before it is sent (and the server would refuse it too):

```text
$ python3 tools/drishti.py approvals reject sutra P-000001
drishti: say why it is rejected: --comment "..."      (exit 2)
```

**Ship a design as a pack fragment** and take it somewhere else:

```bash
python3 tools/drishti.py design export f0bc597072b6 -o country-fragment.zip
python3 tools/drishti.py design import country-fragment.zip        # on another server, or into your own designs
```

**Work in your editor** (file binding): `design bind ID --file my.sutra.yaml` binds the design to a file in your server-side
development directory, `design bind ID --sync` reads the file (an editor save becomes a step of the design),
`design bind ID --save` writes the Sutra back. `design bind` with no id says whether binding is on:

```text
$ python3 tools/drishti.py design bind
binding off; development directory: dev-sutras/anonymous
```

### `approvals`: the one Approvals queue

The one Approvals queue from the terminal (`tools/approvalscli.py`; [USER_GUIDE.md › Approvals](USER_GUIDE.md#approvals), the API
[API_REFERENCE.md › Approvals](API_REFERENCE.md#13-approvals-apiv1approvals)), as the caller: every four-eyes kind is decided here (`sutra`,
`change`, `bi`, `compute`, `function`). A token needs the kind's scope (`edit`, `design:approve`, `bi:approve`,
`pivot:approve`) or `approve`; compute packages and questions are a person's, never a token's.

- `approvals list [--box inbox|sent|done|all] [--group data|screens|access] [--kind KIND]`: waiting for you (the default), sent by you,
  decided, or everything; due-soon items first (marked `!`), then the newest.
- `approvals show KIND ID`: what changes, its effect if approved, the rules, the questions and what you may do.
- `approvals approve|reject|withdraw KIND ID [--comment TEXT] [--param NAME=VALUE ...]`: decide (a reason is required to reject; never your
  own) or withdraw your own. `--param` carries what a kind needs: `scope=group:region` (a pivot function),
  `force=true` or `applyRenames=true` (a BI item).
- `approvals ask KIND ID TEXT`: a question on the item (or an answer); the maker is told.

Exit codes are `0`, `1` (the server said no) and `2` (usage; a rejection without `--comment` is refused before it is sent).

```bash
python3 tools/drishti.py approvals list
python3 tools/drishti.py approvals show sutra P-000042
python3 tools/drishti.py approvals approve function asha:wsum@1 --comment reviewed --param scope=group:region
python3 tools/drishti.py approvals ask change chg-01M5V6GM7NCKSR506RQ86M7YVV "Which ticket?"
```

### `change` and `edits`: write-back

Write-back from the terminal (`tools/changecli.py`, [ARCHITECTURE.md › 31 Collaboration, write-back and approvals](../architecture/ARCHITECTURE.md#31-collaboration-write-back-and-approvals),
[USER_GUIDE.md › Submitting a change](USER_GUIDE.md#submitting-a-change)), as the caller's token (it needs the `edit` scope):

- `change propose --kind KIND --id ID --set FIELD=VALUE [...] [--from FIELD=VALUE ...] [--reason TEXT] [--sutra S --panel P] [--date YYYY-MM-DD] [--override]`
  proposes a change to a record's fields: the same request as a form's Submit. A field must be editable by a Sutra's form with `save:`;
  `--from` is the value you saw (a field that moved since is conflicted, never written over).
- `change submit DRAFT [--reason TEXT]` submits one of your form drafts (`d-...`): one change per record.
- `change list [--state awaiting|queued|applied|refused|conflicted|rejected|withdrawn] [--kind] [--entity] [--mine]` lists changes, newest first.
- `change show CHANGE` shows one change (exit `1` when it was refused, conflicted or rejected).
- `approvals approve change CHANGE [--comment TEXT]`, `approvals reject change CHANGE --comment TEXT`, `approvals withdraw change CHANGE`:
  decide (an approver, never your own change) or withdraw your own while it awaits approval.
- `change history KIND ID` lists a record's changes from the edit log and its version.
- `edits status` shows Admin → Record edits: where the edit log lives and why, the lanes, warnings, unconfirmed source commands and each
  connector's `writes:` (administrators).

Exit codes are `0`, `1` (refused, conflicted, or the server said no) and `2` (usage).

```bash
python3 tools/drishti.py change propose --kind counterparty --id CP-ALDERSHOT --set RATING=A+ --from RATING=AA- --reason "rating review"
python3 tools/drishti.py change list --state awaiting
python3 tools/drishti.py approvals approve change chg-01M5V6GM7NCKSR506RQ86M7YVV --comment "ticket 4411"
python3 tools/drishti.py edits status
```

## 12. `bi` and `tables`

### `bi`: workspaces and the catalogue (Rupaka)

Business intelligence over REST ([README.md](rupaka/README.md), [API_REFERENCE.md](API_REFERENCE.md#3-business-intelligence-apiv1bi)), as the token's user sees it: the
server shows only what that person may open. Reads need no scope; `publish` needs a token with `bi:write` (and the user the `bi-author` power and the member role).

```
drishti.py bi workspace list|get [ID]                      the workspaces you may open; one with its members and items ('me' is your personal one)
drishti.py bi catalogue list [--q T] [--kind K] [--workspace W] [--owner O] [--endorsement E] [--tag T] [--sort use|date|title] [--fresh DAYS] [--limit N]
drishti.py bi catalogue get ID [--body]                    one item (--body also prints its YAML)
drishti.py bi catalogue publish ID [--note TEXT]           publish the draft as the next version
drishti.py bi formula "FORMULA"                            a measure formula to Rachana; names what it cannot convert (exit 2 then)
```

All take `--json`, `--server`, `--token-file` and `--user` like the other REST commands. With a review-required workspace, `publish` answers `403 DRS-9002`; propose
and approve in the BI page. The output looks like this:

```
$ drishti.py bi workspace list
id                            role          items  name
u-cat-7fd6                    admin             0  My workspace  [personal]
shipped                       viewer            2  Shipped content
$ drishti.py bi catalogue list
id                            kind    endorsed  status    ver  title
file:report:region-economics  report  promoted  published v1   Region economics  (Shipped content)
file:report:world-economics   report  promoted  published v1   World economics  (Shipped content)
2 item(s)

$ drishti.py bi catalogue publish bi-27def70913 --note x
drishti: the server said 403 DRS-9002: DRS-9002 cat does not hold the bi-author power (an administrator grants it on a role)
```

`drishti.py pack check` also refuses a pack that defines a mnemonic named `BI`, `RUPAKA`, `FORM`, `FUNC`, `WHAT`, `DATAMAP`, `DATA`, `EXPORT`, `MODULE`, `ADMIN` or `LOOKUP` (reserved command words).

### `bi expr`, `bi sql`: the BI languages

Rachana, BI's expression language ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#rachana-el-expressions); the functions in [FUNCTIONS.md](FUNCTIONS.md)),
and Drishti SQL over REST, as the token's user (the server owns the one parser of each; [API_REFERENCE.md](API_REFERENCE.md#6-expressions-apiv1biexpr)). Reads
need no scope.

```
drishti.py bi expr functions [--scope row|rule|aggregate]                 the function catalogue, by family
drishti.py bi expr validate EXPR [--scope S] [--model M] [--alias A]       check one expression as you see the model; exit 1 on an error
drishti.py bi sql "SELECT ..." --model M [--explain] [--format table|json|csv|jsonl] [--file F]   Drishti SQL over a model
```

BI reads tables and models of the table layer and Rachana only; a dataset or model file in an older form is refused where it is read (`DRS-9196`).

```bash
python3 tools/drishti.py bi expr validate "sum(economies.GDP_USD_BN) / count(economies)" --model world-economics
python3 tools/drishti.py tables check
```

Captured, with a lower-case name the second time (the model's columns are the packs' UPPER_SNAKE names):

```
valid  (del2, aggregate scope, type decimal)
INVALID  (del2, aggregate scope, type any)
  error   DRS-9152  at 4-24: no field 'economies.gdp_usd_bn'; did you mean economies.GDP_USD_BN?
```

The expressions themselves: [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions). In the
console the migration's state is on Admin → **BI** (items that could not be converted, with why).

### `bi model`, `bi mq`: models and model queries

What the model designer and a report's visuals do, over REST as the token's user (the server checks every model and answers every query with your row
rules and masks; [TABLES_AND_MODELS.md, Models and datasets for reports, section 1](rupaka/TABLES_AND_MODELS.md#1-models-and-datasets-what-a-report-reads)). Reads need no scope.

```
drishti.py bi model list [--kind model|implicit|compat]          the models and datasets you may read, with the name@major a query uses
drishti.py bi model describe REF                                 a model as you see it: fields with type, meaning, display name, folder, format, masks; measures; perspectives
drishti.py bi model check FILE                                   the server's Check of a model or dataset YAML; exit 1 on an error (the safeguard's findings listed)
drishti.py bi model consumers REF                                what reads the model: reports, boards, alerts, notebooks, datasets
drishti.py bi mq FILE                                            ask one model query written as YAML or JSON
drishti.py bi mq --model REF --select F,... --measures M,... [--define "Name=DEL"]... [--where field=value]... [--sort[=-]BY]... [--limit N] [--as-of DATE]
```

`REF` is `name@major` (`world-economics@1`), a model item id or `table:<name>` (a dataset's implicit model). `bi mq --define` adds a measure of this query
only, in DEL (`--define "Other GDP=calc(sum(economies.GDP_USD_BN), where=economies.INCOME_NAME != 'High income')" --measures "Other GDP"`), as a report's own measure travels. `--sort BY`
sorts by a field or measure, `--sort=-BY` descending (the `=` keeps the minus from reading as an option), repeatable: `--sort=-Economies --limit 3` is the top three. The answer is
a table with its plan, its as-of date and the columns masked for you; `--json` prints the server's answer as it is.

### `bi transform`: a Transform's inputs as you, and the snippets

What the Transform editor's inputs and snippets picker do (`tools/bitransform.py`, loaded by `drishti.py`; [NOTEBOOK_AND_PYTHON.md › Data prep: the Transform editor](rupaka/NOTEBOOK_AND_PYTHON.md#5-data-prep-the-transform-editor)). `input`
asks the server, as the token's user, for each input of a Python dataset (`POST /api/v1/bi/python/input`: a model query, or a pack kind read through a
connector) and prints its rows, what is masked for you and a short profile of every column; `snippets` and `snippet` read the console's library
(`drishti-console/config/prep-snippets.yaml`, no server) and print the step a snippet makes, each value written as a literal.

```
drishti.py bi transform input FILE [--input NAME] [--limit N] [--as-of DATE] [--rows N] [--json]   each input of FILE.dataset.yaml as you
drishti.py bi transform snippets [--json]                                                     the data-prep snippets
drishti.py bi transform snippet ID [NAME=VALUE ...] [--inputs a,b]                              one step (a list: a,b; a mapping: from:to,from:to)
```

For example, one snippet's step:

```text
$ python3 tools/drishti.py bi transform snippet filter-values column=INCOME_NAME values='Low income' keep=false
# step: Filter rows by values (INCOME_NAME)
df = df[df['INCOME_NAME'].isin(['Low income']) == False].reset_index(drop=True)
```

The steps themselves run on the server's compute pool (the editor's step-by-step run, and the dataset when it is read); save the drafts with `bi item new`.

### `bi item`, `bi dataset`: items from files, tests and refresh

What My workspace's **New item**, the item page's **Edit**, **Check**'s expected values and a dataset page's **Refresh now** do, over REST as the token's
user. A write needs the `bi:write` scope and the `bi-author` power; the server checks every text and decides who may do what.

```
drishti.py bi item new WORKSPACE FILE [--kind K] [--title T] [--audience ROLE,...]   a draft from a YAML file; the kind is read from the file name (x.model.yaml)
drishti.py bi item save ID FILE [--message M]                                       a new saved state of the draft (the history shows the message)
drishti.py bi item tests ID [--role R]                                              run the item's expected values (tests:) as you or a role you hold; exit 1 on a failure
drishti.py bi dataset refresh ID [--now] [--wait S]                                 the refresh state; --now refreshes and waits until it ends (a rachana 2 dataset: through the models that read it)
```

Publishing is `bi catalogue publish ID` (above). For a dataset file `economies.dataset.yaml` in a workspace of yours:

```text
$ python3 tools/drishti.py bi item new <workspace> economies.dataset.yaml
$ python3 tools/drishti.py bi dataset refresh <item id> --now
$ python3 tools/drishti.py bi item tests <item id>
```

`bi item new` prints the item's id, kind and title and that it is a draft; `bi dataset refresh --now` the schedule and the last run; `bi item tests` one `pass` or `fail` line per expected value and, last, `<n> passed, <m> failed` (exit 1 on a failure).


### `bi runs`, `bi mq --async`, `bi sql --async`: BI runs

`drishti.py bi runs list|get|submit|estimate|wait|result|cancel|rerun|export|share|unshare|promote|keep|schedule|schedules|storage|suggestions` does what the BI
Runs tab does (sharing, schedules, CSV and Excel export, and for a bi-admin the rollup suggestions), as the token's user (`tools/biruns.py`); `bi mq` and `bi sql` take `--async [--wait 2s] [--yes]`.

`bi runs submit` and `estimate` take one question: `--mq FILE` (a model query), `--sql TEXT --model NAME`, or `--report ID --page P --visual V`
(with `--state FILE` for its slicers and drill path); `submit` adds `--wait`, `--yes` and `--title`. Examples, exit codes and output: [LIVE_REPORTS_AND_BOARDS.md section 3.12](rupaka/LIVE_REPORTS_AND_BOARDS.md#312-on-the-command-line)
and [section 12 of this guide](#12-bi-and-tables).

### `bi statement`

A report's statement pages ([REPORT_FILE_FORMAT_STATEMENTS.md › Reports: the YAML, the visuals and how they behave, section 4](rupaka/REPORT_FILE_FORMAT_STATEMENTS.md#4-statements-paginated-reports-page-exact-one-per-reader)) made for the token's user, with their own masks and row rules: what the BI Studio's Paper
tab previews and a subscription mails.

```
drishti.py bi statement preview REPORT|--file F [--page P] [--date D] [--param NAME=VALUE ...]   the pages: count, paper, period, each page's header and footer
drishti.py bi statement file REPORT|--file F [--format pdf|xlsx|jsonl] [-o OUT] [--page P] [--date D] [--param NAME=VALUE ...]   the PDF (page-exact), the Excel workbook or the rows as JSON Lines
```

`REPORT` is the report's id (`file:report:<name>` for a shipped file); `--file` sends a draft's YAML (a BI author). `--date` is the statement's date: its
`period` is worked out from it. `--param` gives a parameter of the report's model (a field parameter's choice, a what-if value). For example:

```text
$ python3 tools/drishti.py bi statement preview <report id> --date 2026-10-08
<title>: <n> pages, A4 portrait, <period>, <m> rows
  page 1: <header> ...  <footer> | Page 1 of <n>  (<k> cells)
  page 2: <header> ...  <footer> | Page 2 of <n>  (<k> cells)
$ python3 tools/drishti.py bi statement file <report id> --date 2026-10-08 -o statement.pdf
wrote statement.pdf (<bytes> bytes)
```

A table that stops at `drishti.distribution.statements.max-rows` (10,000) is named on a `cut:` line by both commands, as the PDF's note
above the table says it, so a script can tell a whole statement from a cut one:

```text
$ python3 tools/drishti.py bi statement file <report id> -o full.pdf
wrote full.pdf (<bytes> bytes)
  cut: <table>: The first 10,000 rows only: the table goes on (drishti.distribution.statements.max-rows).
```

A date no data covers is named on a `hint:` line by both commands (the preview's `hint`, the file's `X-Statement-Hint`), as the designer shows it beside
the page count: the dates the statement read and the nearest dates with data. Counts read in the singular for one (*1 page*, *1 row*, *1 cell*):

```text
$ python3 tools/drishti.py bi statement preview <report id> --date 9999-12-31
<title>: 2 pages, A4 portrait, December 9999, <m> rows
  hint: No data is held for 9999-12-31, the date this December 9999 statement reads: every band is empty. The nearest date with data is <date> (before). Choose a date the data covers.
  page 1: <header> ...  <footer> | Page 1 of 2  (1 cell)
  page 2: <header> ...  <footer> | Page 2 of 2  (1 cell)
$ python3 tools/drishti.py bi statement file <report id> --date 9999-12-31 -o empty.pdf
wrote empty.pdf (<bytes> bytes)
  hint: No data is held for 9999-12-31, the date this December 9999 statement reads: every band is empty. The nearest date with data is <date> (before). Choose a date the data covers.
```

### `tables`: virtual tables and models

The table layer's definitions under `config/tables` (`tools/tablescli.py`; [TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md)): listed, checked, previewed over sample documents,
traced, and BI's datasets and models migrated into them. The commands run in Java from the server's exec jar
(`java -jar drishti-server-*-exec.jar tables ...`) without starting a server and write nothing under the data folder; paths are read from
the folder you run them in (`--root` for another catalogue folder). Every command takes `--json`.

```
drishti.py tables list                                              every table and model: source, grain, columns, materialisation
drishti.py tables check [--sample TABLE=FILE.jsonl]... [--stored NAME,...]   every definition and the catalogue; exit 1 on an error
drishti.py tables preview TABLE --sample FILE.jsonl [--related TABLE=FILE.jsonl]... [--fx FILE.jsonl] [--limit N]
                                                                    the table's first rows over sample documents (JSONL, .gz too);
                                                                    related() reads another table's sample, fx() spot rates (PAIR_NAME, MID)
drishti.py tables lineage NAME                                      who uses a table or a model
drishti.py tables offer NAME --sample FILE.jsonl (--kind KIND | --lake LAKE --table TABLE) [--grain '$.LIST[*]'] [--write]
                                                                    the flat virtual table offered for a new table, columns from a sample
```

## 13. The pivot engine: `pivot`

Every figure the command prints is the server's, computed for the token's user with their masks; the terminal only displays it.

### `pivot`: the pivot engine

The pivot engine as the token's user sees it (`tools/pivotcli.py`; [PIVOT.md](rupaka/PIVOT.md)); every figure is the server's:

- `pivot sources`: the tables you may pivot. `pivot fields SOURCE [--date]`: its fields with their types, its own measures,
  the built-in functions, what is masked for you.
- `pivot run`: a view's answer, the rows as shown (indented by level, `+` on a closed member), every column's figures and the totals. The
  view is `--view owner/name` (a saved one), `--json-view FILE` (the API's JSON), or flags: `--source`, `--date`, `--rows A,B` (a date
  groups as `AS_OF:month`), `--cols`, `--values "sum(X)"` (repeatable), `--filter FIELD=V1,V2`, `--open DIM=V[/DIM=V]` (a node
  opened, lazily computed), `--level N`, `--top FIELD=N`. `--csv FILE` writes the grid; `--json` the whole answer. `--exact` asks
  every sketch exactly (exact on request); `--approximate` answers distinct counts and percentiles by their sketches at any size and
  chooses a level's top N by a count with a Space-Saving summary; `--no-rollups` reads the table even when a rollup covers the view; the
  line `computed as:` says how the answer was computed
  ([PIVOT_SCALE_AND_CUBES.md section 2](rupaka/PIVOT_SCALE_AND_CUBES.md#2-the-screens-switches-exact-or--progressive-rollups)).
- `pivot live start [view flags] [--approximate]`: a live pivot (its id, the node that holds it, how it is kept current);
  `pivot live list` (yours: recomputes, unchanged checks, streaming or not); `pivot live stop ID`
  ([PIVOT_SCALE_AND_CUBES.md section 3](rupaka/PIVOT_SCALE_AND_CUBES.md#3-live-pivots)).
- `pivot comments OWNER/NAME [--cell DIM=V,...] [--open]`: a saved view's cell comments; `--add TEXT --cell DIM=V,... [--measure M]`
  adds one (`--cell '*'`: the grand total); `--resolve ID`, `--reopen ID`, `--delete ID` (its author or the view's owner)
  ([PIVOT_SCALE_AND_CUBES.md section 4](rupaka/PIVOT_SCALE_AND_CUBES.md#4-cell-comments)).
- `pivot estimate`: what the view reads before it runs.
- `pivot export --format xlsx|csv|arrow [--what pivot|rows|definition] [--cell DIM=V,...] -o FILE`: the Excel workbook with its outline
  and `SUM` formulas only where a figure adds up and a Provenance sheet; CSV; Arrow; a cell's rows; the view as YAML. Audited.
- `pivot views`; `pivot save NAME [view flags] [--share role:analyst]`.
- `pivot functions list`; `pivot functions test FILE --sample ROWS.csv [--group COL]` (the harness's checks and the states part by part;
  exit 1 when it fails); `pivot functions save FILE --sample ROWS.csv`; `pivot functions submit|approve|revoke owner/name@v [--reason]
  [--scope everyone|group:NAME]` (`tools/pivotfncli.py`; a function file is YAML or JSON: `name, language, code, entry, inputs, kind`).
- `pivot explain [view flags] --cell DIM=V [--other-cell DIM=V | --from DATE --to DATE] --by FIELD [--order member|size]
  [--price P --quantity Q]`: the steps, the residual and the difference.
- `pivot whatif [view flags] [--exclude FIELD=V1,V2] [--scale FIELD=X@DIM=V] [--set FIELD=X@DIM=V] [--add-json ROWS.json]`: the cells
  that change, what-if minus original.
- `pivot run`, `live`, `estimate`, `export`, `save`, `explain`, `whatif` and `mr` take `--option KEY=V` (repeatable), a provider option of the
  source (for a risk source: `scope`, `horizon`, `method`, `confidence`, `esConfidence`, `set`, `ccy`). `pivot mr ladder` takes `--grid NAME`;
  `pivot mr whatif` takes `--copy TRADE` and `--factor F` (default -1: unwind).
- `pivot mr headline|cell|versions|explain|ladder|heat|whatif`: the lens of a cube a domain application brings (`/api/v1/risk/mr`): the view's headline, a
  cell's figures and versions, its explanation, a ladder, a heat map and a what-if; the application's guide names the sources it serves.
- `pivot rollups list` (the rollups, their rows, version and last refresh, and the advice); `pivot rollups define ID --source S --grain
  INCOME_NAME --functions "sum(GDP_USD_BN)" [--functions ...] [--dates latest|all]`, `pivot rollups refresh ID [--date]`,
  `pivot rollups remove ID` (administrators; audited).

```bash
python3 tools/drishti.py pivot fields economy
python3 tools/drishti.py pivot run --source economy --rows REGION_NAME,INCOME_NAME --values "count()" --values "sum(GDP_USD_BN)" --open "REGION_NAME=East Asia & Pacific"
python3 tools/drishti.py pivot export --view asha/regions --format xlsx -o regions.xlsx
python3 tools/drishti.py pivot functions test wsum.yaml --sample rows.csv --group REGION_NAME
python3 tools/drishti.py pivot live start --view asha/regions
python3 tools/drishti.py pivot comments asha/regions --cell "INCOME_NAME=Low income" --add "checked with the team" --measure "sum(GDP_USD_BN)"
python3 tools/drishti.py pivot explain --source economy --rows INCOME_NAME --values "sum(GDP_USD_BN)" --cell "INCOME_NAME=High income" --other-cell "INCOME_NAME=Low income" --by REGION_NAME
```

## 14. `compute`, `contract` and `feed`

### `compute`: reactive connectors

Reactive connectors from the terminal (`tools/computecli.py`, [REACTIVE_CONNECTOR.md](../connectors/types/reactive/README.md#the-http-api)), as
the caller's token:
- `compute run CONNECTOR KIND ID [--param NAME=VALUE ...] [--wait MS] [--date YYYY-MM-DD]` asks for a computed kind. It prints the answer, or
  `computing` with the request id when the result is not ready within `--wait` (default 5000 ms).
- `compute cancel REQUEST` cancels one of the caller's requests.
- `compute event TYPE ID [--kind] [--entity] [--date] [--payload NAME=VALUE ...] [--watermark LANE=SEQ ...]` sends an event to the
  connectors' triggers (`write-back`, `live`, `data-version`, `schedule`). Administrators only; an id already processed is ignored.
- `compute sandboxes` lists the caller's what-if sandboxes.
- `compute reactive` shows Admin's view of the reactive connectors: kinds, engine, cache, computations and latency.
- `compute functions [--json]` lists the functions that packs declare (administrators): one row each with its pool, state (on, or off with the words why), calls, failures, p95 and last error.
  `compute functions clear REF --reason WHY` switches a function that was switched off on again (REF as `compute-demo/path-sum@1`); `compute functions check PACK --reason WHY` runs a pack's package check again. Both are audited with the reason ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md)).

Examples:

```text
drishti.py compute run <connector> <kind> <id> --param NAME=VALUE     the answer: state, request id, headline fields, stamp
drishti.py compute run <connector> <kind> <id> --wait 15000 --json    the whole answer
drishti.py compute cancel <request id>
drishti.py compute event write-back <change id> --kind <kind> --entity <id> --payload NAME=VALUE --watermark L3=12
drishti.py compute sandboxes
drishti.py compute reactive
drishti.py compute functions
drishti.py compute functions clear <pack>/<function>@<version> --reason <why>
```

```text
<kind> <id>~NAME=VALUE  REFUSED  (<request id>)
  NAME for <connector> is VALUE: it must be at least <min> and at most <max>
```

Exit codes: 0 (`ready`, `computing` or `stale`); 1 when the answer is `failed` or `refused`, or the server said no; 2 for usage.

### `contract`: data contracts and the command catalog

The data contract of every command (`tools/contracts.py`, also run on its own as `python3 tools/contracts.py ...`;
[docs/contracts/README.md section 16](../contracts/README.md#16-contracts-of-every-command)). Each mnemonic's contract is
`modules/<module>/packs/<pack>/contracts/<kind>.contract.yaml`, checked against `tools/contracts.schema.json`. No server is needed.
- `contract list` prints every command with its kind, pack, class, status and the number of points still to review.
- `contract show economy` prints one contract (by command or kind; `--json` as JSON).
- `contract check` fails when a command has no contract, a contract is invalid or no longer matches its pack (identity, id pattern,
  links, the decisions in `tools/contracts.policy.yaml`) and its samples and test data (fields added or gone, a required field empty,
  a value outside an enum, a changed type). `--no-data` skips the data and takes a second.
- `contract docs` writes `docs/contracts/packs/<pack>.md` and the index `docs/contracts/packs/README.md`; `--check` fails when they are stale; `--repo DIR` names the repository a module's paths are written from.
- `contract bootstrap KIND` drafts a contract from the pack, its samples and test data, its `config/about.yaml` glossary and its Sutras,
  and prints it; `--write` saves it (`--force` replaces one that exists), `--all` drafts every command without one. What the draft infers
  rather than reads is listed under `review` for a person to confirm.

Exit codes are `0`, `1` (a problem found, or the contract exists) and `2` (usage). `--packs DIR` and `--testdata DIR` point at other folders.

```bash
python3 tools/drishti.py contract show economy
python3 tools/drishti.py contract check
python3 tools/drishti.py contract bootstrap my-kind --write && python3 tools/drishti.py contract docs
```

**The command catalog.** `python3 tools/command_catalog.py` writes [COMMAND_CATALOG.md](COMMAND_CATALOG.md): every command of the command
line with what it does and an example, from the packs, their contracts and `tools/commands.builtin.yaml` (the command line's own words and
forms). `--check` fails when it is stale; a console test runs the same check.

### `quality` and `issues`: data quality, data holds and data issues

The checks of a kind's contract, its data holds and the issues failed checks open (`tools/qualitycli.py`, [DATA_QUALITY.md](DATA_QUALITY.md)),
as the caller's token (a token that acts needs the scope `quality:write`):
- `quality state KIND DATE` prints the state of a kind on a date (passed, warned, failed, held, checking, not-checked) with its counts and
  holds; the exit code is 1 when the date is held or failed, so a job can wait on it.
- `quality results KIND DATE` prints the newest result of every rule; `quality rules KIND` prints the rules, the site's changes to them and
  any problem compiling them.
- `quality run KIND DATE` checks the date again (the permission `quality:run`).
- `quality hold KIND DATE --reason WHY` places a data hold by hand (`quality:hold`); `quality holds [--kind KIND] [--all]` lists them;
  `quality release ID --reason WHY` releases one (`quality:release`; with four-eyes on, it asks for approval in `approvals`).
- `issues list [--state open|acknowledged|resolved|waived|live] [--kind KIND] [--mine]`, `issues show ID` and `issues open KIND DATE --title T
  [--severity warn|hold]`; `issues acknowledge ID`, `issues resolve ID`, `issues waive ID` and `issues reopen ID` (each with `--reason WHY`) and `issues assign ID --to USER` act on one
  (`issues:manage`; `waive --until DATE` ends the waiver on a date).

### Drishti Elements

Drishti Elements (the JavaScript libraries the console draws with) is a separate project vendored at a pinned version; its own
`tools/elements/cli.py pack|dist` builds a packed pair of files or the release tree
([installing.md](https://github.com/drishti-platform/drishti-elements/blob/main/docs/topics/installing.md)). Drishti has no `elements` command; how the console
holds the pin and how to move it: [THIN_CONSOLE_DESIGN.md](../architecture/THIN_CONSOLE_DESIGN.md).

### `feed`: the data feeds

drishti-feeds, the data feeds that pull external data and load it into the lakes (the loaders' READMEs: [tools/loaders/README.md](../../tools/loaders/README.md); `tools/loaders/common/`, one file a feed in `config/feeds/`;
the guide [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)). The pull is Python; the load is `lake build` (the parallel loader by default) or the data
inbox. `python tools/drishti.py feed run <feed>` runs it on every system; cron, systemd and Task Scheduler run it with the one Python (`drishti.python` of the settings file, its full path; `DRISHTI_PYTHON` overrides).

- `feed list [--json]`: every feed: its lake, load route, schedule, licence (internal only or not) and datasets.
- `feed run <feed>|--all [--date D | --since D] [--load java|python|inbox|none] [--lake L] [--dry-run] [--snapshot [--internal-ok]]
  [--offline] [--set NAME=VALUE] [--config DIR] [--inbox DIR] [--data-dir DIR] [--lake-root DIR] [--jar FILE] [--java FILE] [--signal URL --token-file FILE] [--json] [-- SOURCE ARGS]`: pull (incrementally, from the feed's state), write
  `<data>/datafeeds/<feed>/<date>/<table>.<date>.jsonl.gz` with a manifest, load into the feed's lake, replacing the dates it brings; one
  log line and one ledger line (`<data>/datafeeds/ledger.jsonl`) per run. `--snapshot` refreshes the committed demo snapshot in
  `data/testdata` instead. Exit codes: 0 ok, 1 failed, 2 refused, 3 locked, 4 partial.
- `feed status [<feed>] [--runs N] [--json]`: per feed the last run, the last success, rows, duration and failures (exit 1 when a
  feed's last run failed).
- `feed schedule --cron | --systemd | --windows [<feed> ...] [--log-dir DIR] [--root DIR]`: ready-to-use daily entries, one per enabled
  feed (`--root`: the Drishti folder on the machine that will run them).

```bash
python3 tools/drishti.py feed list
python3 tools/drishti.py feed run gleif --dry-run
python3 tools/drishti.py feed run --all
python3 tools/drishti.py feed schedule --cron
```

## 15. Store loaders: `data load`

`python tools/drishti.py data load --store <store> [target ...] [options]` (`tools/storeload.py`) writes the
installed modules' demo data into one
store, **in the layout that store's connector reads at scale**. The generators run with the Python that runs `drishti.py`; the
loader is a main class of the server jar in `<home>/lib` (`-Dloader.main`), started with the one Java of every tool (`--java`,
`drishti.java.home`, `DRISHTI_JAVA_HOME`, `JAVA_HOME`, the PATH; `--jar` names another jar) at the heap `DRISHTI_LOADER_HEAP` (default
`4g`). It runs the same on Windows, Linux and macOS.

| Store | Targets (defaults) | Store and layout | Its own options | Retention |
|---|---|---|---|---|
| `delta` | root (`DRISHTI_DELTA_ROOT`, else `<data>/delta/demo`) | Delta Lake, the demo lake, the pack's layout (no Java) | none | `drishti.py lake maintain` |
| `files` | root (`<data>/files`) | the File connector's JSON Lines, `<root>/<domain>/<yyyy-MM-dd>/<kind>.jsonl`, each file replaced whole | | delete old day folders |
| `postgres` | root `postgresql://host:port/database/schema` (`DRISHTI_PG_ROOT`, else `postgresql://localhost:5432/drishti/demo`) | a PostgreSQL lake: tables `<domain>__<table>` partitioned by business date, written by Drishti Lake's one loader (`samplegen/load_rows.py --format postgres`, one load a table, each business day replaced) | `--user`, `--password-env` (the NAME of the variable that holds the password), `--set k=v` (the loader's `target.database` keys: `tls.enabled=true`, `pool.size=8`) | `drishti.py lake retention` |
| `duckdb` | database (`DRISHTI_DUCKDB_PATH`, else `<data>/duckdb/drishti.duckdb`) | one DuckDB file, written beside and renamed over the old one; the samples with `--recreate` | `--memory-limit`, `--parsers`, `--threads` | `--keep-days N` |
| `iceberg` | root (`<data>/iceberg`, or `s3a://…`) | Apache Iceberg tables (a folder or a REST catalog); written by Drishti Lake's one loader (`samplegen/load_rows.py --format iceberg`, one load a table, each business day replaced), no Hadoop | `--catalog`, `--uri`, `--warehouse`, `--credential`, `--token`, `--set k=v` (the loader's settings) | the loader's own date rule |
| `mongodb` | URI (`mongodb://localhost:27017`), database (`drishti`) | MongoDB, a collection per domain, zstd, the `day_ids` index | `--doc-format string\|bson`, `--batch`, `--in-flight` | `--keep-days N` or `--ttl-days N` |
| `redis` | URI (`redis://localhost:6379`) | Redis, a compressed document per entity per day, each day replaced atomically (`--merge` adds instead) | `--codec`, `--level`, `--chunk-rows`, `--in-flight`, `--threads`, `--keep-replaced-seconds`, `--cluster`, `--publish`, `--retrain`, `--replace`, `--merge` | `--ttl-days N` |
| `aerospike` | root (`aerospike://localhost:3000/test`, or `$DRISHTI_AEROSPIKE_ROOT`) | an Aerospike lake (a set per table, a record per row), written by Drishti Lake's one loader (`samplegen/load_rows.py --format aerospike`, one load a table, each business day replaced) | `--user`, `--password-env`, `--set k=v` (`tls.enabled=true`, `tls-name=..`, `accept-ap-risk=true`) | |
| `cassandra` | contact points (`localhost:9042`), datacenter (`datacenter1`) | Apache Cassandra or ScyllaDB, a keyspace per domain, a partition per day per bucket, each day under a new generation (appears whole) | `--create` (makes the tables; without it the CQL is printed), `--create-keyspace RF`, `--keyspace`, `--buckets`, `--in-flight`, `--batch-rows`, `--consistency`, `--username`, `--password`, `--setting k=v` | `--ttl-days N` or `--keep-days N` |

Every store but `delta` also takes the date guard's `--future-days N` and `--zone Z`, and every one but `files`, `iceberg`, `postgres` and `aerospike` the
retention guard's `--max-drop-share F` and `--force-drop`. A failed step ends the command with exit 1 and the line
`data load <store>: the load did not finish: see the line above`; the loader rows are removed either way.

```bash
python tools/drishti.py data load --store duckdb /tmp/demo.duckdb
python tools/drishti.py data load --store cassandra localhost:9042 datacenter1 --create --create-keyspace 1
python tools/drishti.py data load --store files /tmp/demo-files --dry-run
```

**Dates.** The generators write loader rows as tars of `<kind>/<YYYY-MM-DD>/` folders under `<data folder>/build/loader-rows/`
(removed after the load), and every loader files each row under its folder's date, or a plain file's (`--as-of`, its `.ready` file,
its name, the business today), never the row's own `date`, which it only counts when it differs: the load rules of
[DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo), the same as `lake build`'s.

**Scheduling.** The loaders apply Lake's guards ([LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md#rules-that-apply-to-every-load): future dates, the zone, the drop share) and replace each day they reach in one step, so a nightly cron entry
that re-runs is safe; the details are in `tools/storeload.py`. The connectors' guides are listed in [DATA_GUIDE.md section 8](../guides/DATA_GUIDE.md#8-connectors).

## 16. Generators: `tools/packgen`, `tools/samplegen`, `tools/realdata`

| Tool | What it makes |
|---|---|
| `tools/packgen/pack_from_jsonl.py` | the engine of `drishti.py pack new`: a complete pack from a folder of JSON Lines |
| `tools/packgen/module_from_jsonl.py` | `drishti.py pack new` as a content module: the plan, the binding, the load, the checked `.dmod`, `--deploy` |
| `tools/packgen/packprofile.py` | reads every record of the files (parallel with `--workers`): kinds, fields, combinations, dates, id check |
| `tools/packgen/childkinds.py` | child kinds: an array of records as a kind of its own (the plan, the one explode the full pass and the loader share, the BI tables and model relating it to its parent) |
| `tools/contracts.py` | the data contract of every command (`drishti.py contract`, [section 14](#contract-data-contracts-and-the-command-catalog)): drafts one from a pack and its data, checks them all, writes `docs/contracts/packs`; the schema `tools/contracts.schema.json` and the policy decisions `tools/contracts.policy.yaml` beside it |
| `tools/knowledge.py` | the Knowledge pages' glossaries (`docs/knowledge/`): writes each page's terms and the home's A to Z from `docs/knowledge/glossary.yaml`; `--check` fails when a page differs or the glossary is invalid (`tools/test_knowledge_pages.py`) |
| `tools/tmpguard.py` | gives each test session a private temp folder, removed at the end (`tools/conftest.py` and the console tests' `conftest.py` install it); `DRISHTI_TMP_STRICT=1` fails a session that leaves its own paths in `/tmp` |
| `tools/lane_servers.py` | one Drishti server and console per test lane, shared by every pytest worker: the first worker starts them under a lock, the others attach through a state file, a watchdog stops them when no worker is left (`DRILL_TEST_SERVER_HEAP`, default 12g); docs/architecture/TEST_HARNESS.md section 3.32 |
| `tools/lane_profile.py` | the one configuration of the drill's shared test servers (its profiles: environment, command-line settings, config folders, the seeded test users); a test never adds settings of its own; docs/architecture/TEST_HARNESS.md section 3.32 |
| `tools/packgen/module_readme.py` | a module's `docs/README.md`, generated whole from its `module.yaml` and its `docs/about.yaml` (`front`, `body`); `--all --check` fails on a stale one |
| `tools/packgen/readme.py` | a pack's `README.md` (the README standard, [BUILD_GUIDE.md Part IV](BUILD_GUIDE.md#303-the-readme-standard)) for a pack without a generator of its own; `--all --check` fails on any pack whose README is missing, stale or breaks the standard |
| `tools/packgen/common/guide_data.py` | every pack guide's *Data contracts* and *Data retrieval* sections (from the contracts and `data_retrieval.yaml`; the pack generators call it); run alone it writes the generated block of the news-and-markets guide; `--check` fails when they are stale ([BUILD_GUIDE.md Part IV](BUILD_GUIDE.md#303-the-readme-standard)) |
| `tools/connector_readmes.py` | the settings tables of every connector README (from `plugin-settings.yaml`) and the file tables of the template folders' READMEs; `--check` fails when one is stale ([DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#1014-the-readme-standard-for-connectors)) |
| `tools/packgen/world/make.py` (the halves `economics/make.py`, `politics/make.py`) with `tools/realdata/realdata.py` | the world-economy pack from real public data (World Bank, IMF; internal demos only) |
| `tools/testdata/sample_docs.py` | **The data samples** ([docs/contracts/packs/README.md](../contracts/packs/README.md)): one page per data type of `data/testdata`, each with a real record pretty-printed as JSON, long arrays folded, one record per sub-type (a curve type, say), every field explained from the kind's data contract, the fields only other rows have, and a checklist for the production query; the index groups them by what the source produces and lists the kinds Drishti computes. Reads every row of the test data (four worker processes, about 25 s). `--check` fails when a page is stale; `audit` compares every contract with all its committed rows (fields missing from the contract, required fields null, types and enums that differ). `tools/test_sample_docs.py` runs both. |
| `tools/convertcmd.py` (`drishti.py convert FILE`) | CSV (deprecated input), a JSON array or a folder of per-entity `.json` files into JSON Lines ([section 10](#convert-csv-a-json-array-or-a-folder-of-json-files-into-json-lines)) |
| `tools/samplegen/lake.py`, `tools/samplegen/load_rows.py` | one pack's sample history as dated JSONL loader rows (`<name>-history.tar`, `<name>-restated.tar`), and the loader that puts such rows into Delta ([DATA_GUIDE.md](DATA_GUIDE.md#2-data-formats-json-lines-is-the-standard)) |
| `tools/lake/loaderows.py` | `lake build`'s loader rows: the files of a folder or archive as the Java loader reads them (from the server's exec jar; `LAKE_CLASSPATH` names another) |
| `tools/demonames.py` | the names a site uses in the demo data (`config/demo/names.yaml`): the mapping `lake demo --names` and `lake demo-all --names` apply as they load, and the generators as they write samples |
| `tools/packgen/source_module.py` | `drishti.py pack new --source-for <kind> --system <SYSTEM>`: a source-system pack of the kind's module (connectors, field map, inbox rule, an example role) from a sample file |
| `tools/packgen/sourcemap.py` | proposes the native-to-canonical field map of a source system from a sample file (used by `source_module.py`) |
| `tools/packgen/swapone_synth.py`, `tools/packgen/comswap_synth.py`, `tools/packgen/note_synth.py` | synthetic trade files of three shapes with invented names, to show and test `--source-for` and the generic pack generator |
| `tools/packgen/<application>/make_docs.py`, `make_packs.py`, `make_sutras.py` | the generators of a domain application's packs, Sutras and guides, kept with the application's repository |
| `tools/packgen/trades/make_trades.py` and the other generators under `tools/packgen/` | a domain application's synthetic trades and inputs, kept with the application's repository |
| `tools/engines_home.py` | where the drishti-platform-engines checkout is: `DRISHTI_ENGINES_HOME`, default the sibling folder `drishti-platform-engines` (imported by the tools that read the engines checkout and its Python worker package) |
| `tools/api_home.py` | where the drishti-api checkout is: `DRISHTI_API_HOME`, default the sibling folder `drishti-api` (imported by the tools that read the API checkout) |
| `tools/distmerge.py` | merges an application's distribution into the site's (`tools/app.py install`): a first install starts from the base the file names, a later one keeps the site's edits and adds the new modules and lenses; a repeat install changes nothing |
| `tools/packs_to_modules.py` | the one-off that moved the first-party packs into their modules and rewrites every path naming them (idempotent) |
| `tools/bench/scale.sh`, `tools/bench/pinning.sh` | the scale benchmark per store and size, and the virtual-thread pinning check (Java 25, with a JFR recording); they start and stop their own servers by process id |

The examples in this guide read the committed test data (`data/testdata`); it holds
the same bytes on every Python version and machine.

## 17. Developer tools

| Tool | What it is for |
|---|---|
| `tools/drill.sh` | "Drill it" ([DEVELOPER_GUIDE.md section 2.6](DEVELOPER_GUIDE.md#26-the-drill-toolsdrillsh)): first a gate of a few minutes (licence headers, the generated documents and data that must be current, the docs and help console tests, the quick file checks (every test marked `static`), and one Java 25 build of the working tree with Javadoc, doclint and Spotless that runs only the rule tests), stopping at its first failure; then at once the console suite in a browser lane (handed out by test on as many workers as the memory available holds, its memory sampled, files over the 300 s per-file budget flagged; [TEST_HARNESS.md](../architecture/TEST_HARNESS.md)) and an other lane (by file), each longest first, the Python tool tests in two lanes (every `tools/**/test_*.py` and `tests/` folder, found rather than listed, one pytest process a file, a failed file listed after all have run), and the Java lanes (`java-core` and `java-it`, the Java 25 verify, each in a copy of the committed tree), and the containers lane (both images built and booted on the host network beside the browser lane: health, a golden answer through the API, four console pages; every Testcontainers test after the browser lane only when the diff since the last release touches the Dockerfiles, the JDK, native code or a module with container tests, or with `DRILL_CONTAINERS=full`; `tools/drillkit/container_smoke.py`); failed console tests run once more file by file (flakes logged, `tools/drill-known.txt` lists accepted failures); a check that the tests left no file under `config/` and wrote nothing to the data folder (a server running from the repository turns the data check into a listed warning); then push develop, merge into main, push main; nothing is pushed unless all pass. `--docs` for a docs-only change, `--no-push` to verify only, `--keep-going` to see every failure, `--gate` for the gate alone, `--affected [--base REF]` for only what a diff can reach (a builder's iterations). **Fix drills:** `--fix` runs the gate and then only the lanes that have not passed at an ancestor of HEAD or that the commits since their last pass can reach (each lane's last pass is kept in `<data>/drill/lanes-state.json`; a path no rule names reaches every lane; a console lane that failed in some files runs those files and the files the fix reaches); it never skips a lane the commits touch, and pushes like a full drill when everything it ran passed. `--lanes browser,java` runs the gate and those lanes only, to verify (no push). A gate that passed at this commit with a clean tree is not run again (`--regate` forces it); `--staged` runs the browser lane alone and then the others. The release drill is the full one (`--full`). Once per release wave. |
| `tools/drillkit/drill_plan.py` | the drill's console planner: `lanes` (the browser lane holds every file that drives a browser or uses the scratch ports, the other lane the rest; each longest first from `data/drill/durations.json`), `merge` (a run's per-file seconds into the durations), `rerun` (each failed test once more, file by file, under a time limit of twice the file's recorded time and at least ten minutes; every outcome reported; known failures from `tools/drill-known.txt` accepted), `workers` (the browser lane's workers from the memory available, the CPU threads and the scratch ports' limit of 12), `budget` (the browser files of a run over the 300 s per-file budget; `tools/drill-budgets.txt` lists the files allowed over it with their reasons), `static` (the quick file checks the gate runs: the console files with a test marked `static`, or `--kind tools` the tools files marked so) |
| `tools/drillkit/gate_static.py` | the drill gate's static part, for a lane: `gate_static.py commands` (the generated-content checks the drill runs) and `run` (`drishti.py gate static`, above) |
| `tools/drillkit/drill_monitor.py` | what a test run holds in memory: `watch` samples, every few seconds, the server JVMs, other JVMs, Chromium processes, consoles and pytest processes (count and resident memory) and the machine's available memory into a CSV (`--under PID` for one lane); `summary` prints the peaks. The drill samples its browser lane into `data/drill/monitor-browser.csv` |
| `tools/drillkit/drill_timings.py` | the drill's pytest plugin (`-p drill_timings`): the seconds each test file took, written to the file `DRILL_TIMINGS_OUT` names when the session ends |
| `tools/drill-known.txt` | the console tests the drill accepts when they fail: one line each, its pytest id, a `\|` and the reason; reported at the end of the lane, never hidden |
| `drishti.py admin capacity-workbook` | reads the planner's one file, `kernel/drishti-server/src/main/resources/capacity/planner.yaml`, and writes the single-node sizing planner workbook `docs/architecture/Drishti-Sizing-Planner.xlsx` (inputs, results with the settings and JVM arguments, coefficients, explanation: [CLUSTER_GUIDE.md section 15.5](CLUSTER_GUIDE.md#155-the-sizing-planner)), the server's workbook template (`kernel/drishti-server/src/main/resources/capacity/template/`, for Admin → Capacity's download) and the shared test vectors (`kernel/drishti-server/src/test/resources/capacity/test-vectors.json`); `--check` exits 1 when any of them is not a fresh build; PyYAML |
| `tools/capacitycli.py` | `drishti.py admin capacity`: Admin → Capacity from a terminal, the server's planner evaluated with `admin capacity-workbook`'s evaluator (`--live`, `--set Name=value`, `--all`, `--xlsx FILE --inputs plan\|live\|both`): [section 8](#admin-capacity-admin--capacity-from-a-terminal) |
| `tools/domain_strings.py` | the domain boundaries' rule 4 ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md) section 4): counts the domain names (command words, engine ids, connectors, API and console paths, packages) in the core's code against `tools/domain_strings_allowed.yaml`, which only shrinks; `--write` lowers the list after names moved into the module (a quick file check in the drill: `tools/test_domain_strings.py`) |
| `tools/repo_checks.py` | this repository's own checks of a branch: test tags, the settings catalogue, the domain boundary, the Java format, the release kit's tree checks and commit hygiene, each the repository's or the kit's own script. Before a merge or a push run the one command, the index repository's `python3 drill/prepush.py --drishti <checkout> --release <label>` (its `drill/README.md`), which runs these beside the drill's gate; alone: `--release <label>` takes `origin/<label>/develop` as the base, `--base` another, `--skip` leaves a check out; exit 1 when any check failed |
| `tools/domain_boundary.py` | the guards that the framework's tree knows no domain (G14 to G18): each finds today's violations against `tools/domain_boundary.baseline`, which only shrinks |
| `tools/sdk_harness.py` | the SDK's start harness (`start-check`): boots an install with one module or none and checks what came up; shipped in `<home>/sdk/harness/` by `drishti.py build sdk`, so a module's author tests it with no framework source |
| `tools/version.py` | the product version from its one home, `.mvn/maven.config`: `python3 tools/version.py` prints it (`<version>`), `--tag` the release tag (`v<version>`, an i-step written `i_<n>`), `--check <tag>` fails when a tag is not the version's; every tool that names the version reads it here |
| `tools/code_cap.py` | the one line cap of a code file (`CODE_LINE_CAP`, 2,500): the Python guards import it and the Java `SourceFileSizeTest` reads it; a documentation page has its own cap |
| `tools/console_boundary.py` | the console-boundary guard (CB1, eight rules): counts how far the console and the framework reach into each other, against `tools/console_boundary.baseline`, which only shrinks; `--write` lowers the baseline |
| `tools/api_surface.py` | the published HTTP surface of API 1.0: `--write` writes drishti-api's `spec/http/surface-1.0.txt` from the routes `HttpSurfaceGuardTest` found (`kernel/drishti-server/target/http-surface/routes.txt`), keeping every line and giving a new route its stability; `--check` fails when a stable route is gone or a route has no line |
| `tools/hostlibs.py` | the host libraries the installed modules declare (`python.host-requires` of `module.yaml`): does the node's one Python have them |
| `tools/servicecred.py` | the console's service credential, for the tools that read the server's module-naming public answers |
| `tools/testlimits.py` | the hard time limit on every Python test (60 s; browser tests 120 s) |
| `tools/resolved.py` | where every pack, module and connector is, as the server's resolver says (`java -jar <server jar> resolve --json`, no server running): the tools and generators ask it, never a folder of their own; the answer is kept under `<data>/tmp/resolved/` until an input changes (the packs and modules folders, the switch files, the connectors, the override folders of `drishti.overrides.dir`) |
| `tools/packgen/elements_range.py` | the Elements API range a module is built for (`>=<major>.<minor> <<major+1>` of the pinned Drishti Elements, the folder under `vendor/drishti-elements/` at the repository root): the pack generators write it into a module's `elements:` |
| `tools/duplicates.py` | the copy-paste detector (PMD CPD through `tools/cpd/pom.xml`, 100 tokens) over Java, JavaScript and Python, excluding tests, generated files, `static/vendor`, `render/1.2.0` and `web/embed`; fails if a language has more duplicated lines than `tools/cpd/baseline.txt` (the gate runs it); `--report [N]` lists the biggest groups, `--write` lowers the baseline, never raising it |
| `tools/code_volume.py` | lines of Java main and test, console Python and console JavaScript per release tag from git; `--write` replaces the table in [BENCHMARK.md](../admin/BENCHMARK.md#9-code-volume-by-release) |
| `tools/license_headers.py` | checks (exit `1` naming the files) or, with `--fix`, inserts the copyright header in every source file |
| `tools/render_sheet.py` | builds the renderer's stylesheet and integrity record from the shared CSS (`--check` fails when they are stale) |
| `tools/make_icons.py` | the console's favicon and app icons from the logo mark |
| `python tools/drishti.py calc install` (`tools/calcruntime.py`; `--tarball FILE` offline, `--dest DIR`, `--cache DIR`, `--force`) | installs the pinned, checksummed Pyodide runtime Calc serves from its own origin (no CDN); standard library only, so the console's Docker image runs it alone as `python tools/calcruntime.py` |
| `tools/docs/screenshots.py` | regenerates the guides' screenshots (Playwright, scratch ports); `drishti.py docs shots` runs it |
| `tools/rachana/md_to_yaml.py` | converts Markdown Sutras into YAML Sutras |
| `tools/packreg/packreg.py` | the signed pack registry behind `pack publish`, `pack keygen` and `pack install` |
| `tools/drishti.py setup`, `build jar`, `start`, `stop`, `status` | preparing the machine, building the server jar, and starting, stopping and showing the server, its cluster nodes and the console on Windows, Linux and macOS ([above](#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti); [DEPLOYMENT_AND_QA_GUIDE.md › section 7](../DEPLOYMENT_AND_QA_GUIDE.md#7-start-the-server-and-the-console)) |
| `drishti.py cluster roll` (`python tools/drishti.py cluster roll --inventory my-cluster.yaml --version X [--dry-run]`, any system; needs PyYAML, which the console's environment has) | the rolling upgrade runner: a cluster upgraded one node at a time from an inventory (`deploy/rolling.example.yaml`), BI and data-serving, coordinators, owners zone by zone, then the consoles; each drained, waited for until safe to stop, stopped, upgraded, started and waited for until ready, on VMs or ECS; `--dry-run`, `--from`, `--only` ([CLUSTER_GUIDE.md section 8.2](CLUSTER_GUIDE.md#82-rolling-upgrades)) |
| `drishti.py node` (`tools/launch/nodecmd.py`) | one server's drain before a stop and its readiness: `drain [--wait S]`, `undrain`, `status`, `wait-ready` (`--server`, else `--port`, else `DRISHTI_SERVER`, else `DRISHTI_PORT`, else the settings files', else `http://localhost:18480`; the token `DRISHTI_DRAIN_TOKEN`). The server drains itself on a stop (`drishti.node.drain.on-stop`), so the service unit and the images need no hook ([OPERATIONS_GUIDE.md section 5.3](OPERATIONS_GUIDE.md#53-running-as-services-systemd)) |
| `tools/smoke.py` | the engine of `drishti.py server smoke` |
| `tools/entitypath.py` | the one way the tools name an entity in a server path: an id with `/` or `\` (or `.`, `..`, `~`) goes in the query as `id` with `~` in the path (`smoke`, `view`, `history`, `change history`) |
| `tools/javacmd.py` | `java_cmd()`: the one helper every Python launcher of a JVM uses, so each java it starts gets `-Djava.io.tmpdir=` (native libraries unpack in Drishti's own temp folder, not `/tmp`); a guard test fails on a tool that starts java without it ([CONFIGURATION.md](../admin/CONFIGURATION.md)) |
| `tools/module_layout.py` | the one module layout read in Python: `lists()` gives the names a module's top may hold (the .dmod content, then what only builds it), from `module-layout.yaml` in the kernel's API jar, the list the packer and the server read too ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md) section 8.10); `leftovers()` names what under `modules/` is no part of it (an older checkout's build folders), which `drishti.py setup` reports and never deletes |
| `tools/fwsettings.py` | `--settings /abs/a.ini[,/abs/b.ini]` before a `drishti.py` command: the settings files read with the server's rules (the format itself in the Python SDK's `drishti_sdk.settings`, from the pinned wheel and shared with the console), the launch roots they name put into the tools' environment, and the files passed to every JVM the command starts as `-Ddrishti.settings.file` ([DEPLOYMENT_AND_QA_GUIDE.md › The settings file](../DEPLOYMENT_AND_QA_GUIDE.md#51-the-settings-file)) |
| `tools/clitable.py` | `money()` and `table()`: how the command line prints a figure and a table. |
| `tools/settings_catalogue.py`, `tools/settings_sources.py` | the one configuration document: `settings_catalogue.py` writes every setting of every kind into [CONFIGURATION.md](../admin/CONFIGURATION.md) (and the console's Help → Configuration) from the files themselves, with `tools/settings_schemas.yaml` for the content files; `--check` (in the drill) fails when the document is not current or a key has no meaning; `settings_sources.py` holds its readers (a commented YAML's keys and comments, the connector settings catalogue, the shared `tls.*` and `proxy.*` specs) |
| `tools/under_construction.py` | the under-construction registry's document: writes [UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md) from `config/under-construction.yaml` (what depends on unbuilt work, where it shows, the release that builds it, hidden or *Under construction*, the screenshots to retake); `--check` fails when the document is stale or a place it names does not exist |
| `tools/docs/guide_data.py` (with `tools/docs/guide_data.yaml`) | the guides' data sections: per guide (each guide that reads data) every dataset the feature reads, what it is for (written in the spec), whether it is required, its sample files under `data/testdata`, and links to its two homes, never a copy: its data contract (the pack's contract page and its `<kind>.contract.yaml`, with the key and the field counts) and its example (the data-sample section `docs/contracts/samples/<domain>.md#<table>`, a real record with every field explained). Written between `<!-- guide-data:begin <id> -->` and `<!-- guide-data:end -->`; text outside the markers is never touched. `--check` (a static test, so in the drill's gate checks) fails when a section is stale, a kind has no contract, a sample glob matches no file, a sample folder has no data-sample section, or a link names a heading the guide does not have. To change a section, edit the spec and run `python3 tools/docs/guide_data.py`. |
| `tools/docs/code_volume.py` | the README's *By the numbers* section from the files git tracks: lines and files by language, rounded, and what the product holds (Maven and domain modules, lenses, functions, console routes, server REST handlers, Elements libraries and their ES modules, packs by domain, Sutras, connector plugins, feeds, lake files, test files by kind, documents), counted, dated; `--check` fails when a line count is more than 10% off (the drill's gate); `--compare <tag>` prints the console's screen code against the Elements libraries' at a tag and now; run in each release's preparation |
| `tools/api_docs.py` (with `tools/api_docs.yaml`) | the Java and Python API references **Help → Developer** serves, generated at build time and never committed (see [API references](#api-references) below): `check-java`, `check-python` and `check` (in the drill), `build [--maven] [--out DIR]`, `zip [--to FILE]` |

```
$ python3 tools/license_headers.py
$ echo $?
0
```


### `settings rename`: a settings file with the old BI names

The BI names cleanup moved the analytics, item and model settings from `drishti.bi.*` to `drishti.analytics.*`, `drishti.items.*` and
`drishti.model.*`, the console's `bi.live.*`, `bi.notebook.*`, `bi.transform.*` and `bi.board.*` to `rupaka.*`, and their environment variables
(`DRISHTI_ITEMS_DIR`, `DRISHTI_ANALYTICS_NODE`, `DRISHTI_ANALYTICS_QUERY_STORE_DIR` ...) to `DRISHTI_ITEMS_*`, `DRISHTI_ANALYTICS_*` and `DRISHTI_RUPAKA_*`. A site that
still sets an old name is refused at start with the new name. This command renames a settings file for you:

```bash
python3 tools/drishti.py settings rename <settings-file>            # print the file with the new names
python3 tools/drishti.py settings rename <settings-file> --write    # replace it (the old file stays as base.ini.before-rename)
```

Exit 1 means a line needs a hand edit: a nested `bi:` block of a YAML file, or the retired `drishti.bi.enabled` / `bi.enabled` /
`DRISHTI_BI_ENABLED`, which has no successor (Rupaka is on or off with its module, Admin, Modules). Rupaka's own keys (`drishti.rupaka.ai.*`,
`drishti.rupaka.report.*` ...) are not renamed yet.

### `docs generate`: every generated document

One command runs every documentation generator, in the order that is right (a page that lists other pages comes after them): the
settings catalogue (`CONFIGURATION.md`), the under-construction page, the command catalogue, the data contracts' pages, the CSV formats,
the feed pages, the glossaries, the pack, module and connector READMEs, the IDE launchers and their guide table, the guides' data
sections, the pinned Rachana and Elements documents under `docs/products/` (copied from the product clones at the pinned tags; Help shows them offline), the Help map and the corpus tables. Run it after changing a pack, a setting, a contract, a mapping or a registry.

```bash
python3 tools/drishti.py docs generate                       # write every generated document
python3 tools/drishti.py docs generate --check               # write nothing; exit 1 naming each stale document and the command that fixes it
python3 tools/drishti.py docs generate --only CONFIGURATION   # the generators whose name contains the text (repeatable)
```

It reads the built server jar (`build jar`). CI and the drill run `--check`; the list of generators is `tools/docs/generate.py`
(`GENERATORS`), the one place a new generator is added, and `tools/test_docs_generated.py` checks each of them.

### `docs shots`: screenshots

`docs shots` regenerates the screenshots of the guides (Playwright, against a scratch server and console on their own ports,
never the usual ones): `--list` shows the pictures, `--guide NAME` and `--only FRAGMENT` narrow it.

### `gate static`: the drill's static gate in a lane

`gate static` runs, in the checkout you stand in and with no drill environment, the static part of what `tools/drill.sh --gate` runs: the
generated-content checks (licence headers, `CONFIGURATION.md`, the data contracts and their pages, the API documentation of the Python side, every
`tools/packgen/*/make.py --check`), every test marked `static` (the console's in one pytest session, each tools file in a process of its own) and the
console's docs and help tests. A lane runs it before it merges; the drill takes its list of generated-content checks from the same place
(`tools/drillkit/gate_static.py commands`), so the two cannot differ.

```bash
python3 tools/drishti.py gate static                 # every part, about 90 seconds on a few cores
python3 tools/drishti.py gate static --only checks   # one job: static (generated content), checks (tests marked static) or docs
```

Each part's result is one line, a failed part's last lines follow, and its whole log is under `--logs` (default `$TMPDIR/drishti-gate-static`); exit 1
when any part failed. It needs the built server jar in `lib/` (`build jar`; exit 2 and the command to run without one) and the checkouts the
checks read beside this folder: `drishti-rachana`, `drishti-api`, `drishti-ai`, `drishti-platform-engines`, `drishti-rupaka`
and `drishti-tools`, each at the branch this one is built against (the generated Sutras carry the newest Rachana language level).

### API references

The Java and Python API references are built from the code and served by the console at **Help → Developer** (`/help/developer`),
beside the server's REST API (OpenAPI) and the renderer's TypeScript API. `tools/api_docs.yaml` lists what is documented: the Java modules
`drishti-api` (the plugin and connector SPI), `drishti-compute` (the shard machinery) and `drishti-server` (`ShardedMeasure`), each naming
its packages in its `pom.xml` (`drishti.apidocs.packages`), and the Python surfaces (the compute worker package, BI Python items, `drishti.py`
and its client library, the pack and test-data generator helpers).

```bash
./mvnw -o -P api-docs -pl :drishti-api,:drishti-compute,:drishti-server -am process-classes   # Javadoc with doclint, into <module>/target/reports/apidocs
python3 tools/api_docs.py check            # every public Java member and Python function, class and method documented (exit 1 naming them)
python3 tools/api_docs.py build --maven    # both references into drishti-console/web/apidocs/<version>/ (the Maven step included)
python3 tools/api_docs.py zip              # drishti-console/web/apidocs/drishti-api-reference-<version>.zip, for the GitHub release
```

* **Doclint**: the `api-docs` profile runs Javadoc right after a documented module compiles, with `-Xdoclint:all,-missing` and warnings
  failing the build, so a broken `{@link}`, bad HTML or a malformed tag stops it there. It adds a few seconds to a build. The drill's
  Java 25 verify runs with the profile.
* **Undocumented members**: `check-java` reads the built Javadoc and names each public or protected type, member or package without a
  comment; `check-python` reads each Python module without importing it and names each public function, class or method without a
  docstring or a type hint on a parameter or the return (a module's `__all__` says what is public).
* **Output**: one folder per version under `help.api_docs_dir` (default `drishti-console/web/apidocs`, never committed), with `index.html`,
  `manifest.json`, `java/<module>/` and `python/`; self-contained (scripts, styles and the search index are files beside the pages). pdoc
  runs from the interpreter when it has it, else through `uv` at the version `tools/api_docs.yaml` pins.

### Where each command lives

`tools/drishti.py` is one program; its groups are in [section 1](#1-what-it-is). The command tree (every group, command and option) is built in `tools/drishti_parser.py`, the commands
themselves in `tools/drishti.py` and the group modules it registers (`datacli.py`, `pivotfncli.py`, ...), each file under the
2,500-line cap.

The group modules live beside it and are not run on their own: `tools/authoring.py` (`data profile`, `pack regenerate|diff|catalogue|i18n`),
`tools/dataprofile.py`, `tools/packmake.py`, `tools/packregen.py`, `tools/packdiff.py`, `tools/packcatalogue.py`, `tools/packi18n.py`,
`tools/packform.py` (the `form:` section a pack check reads), `tools/schemapack.py` (`--schema`), `tools/sutragen.py` (`sutra gen`),
`tools/ingest_jsonl.py` and `tools/ingest_watch.py` (`data ingest`), `tools/packbundle.py` (`pack bundle|verify|deploy|rollback`),
`tools/serverpacks.py`, `tools/serverconnectors.py`, `tools/servernet.py` (`net`), `tools/hostaddr.py` (this machine's real address for Drishti*net members), `tools/matrix_oracles.py` (the three checks of the first-run tests: files written, output lines, no network), `drishti.py lake demo-all` (every demo lake start to finish: `lake demo` over all sixty days, then your own files one per date, `--dry-run` to look first), `tools/smoke.py`, `tools/doctor.py`, `tools/viewcmd.py`, `tools/completion.py`,
`tools/approvalscli.py` (`approvals`), `tools/bilang.py`, `tools/bimodel.py`, `tools/biitem.py`, `tools/bistatement.py` (`bi statement preview|file`), `tools/historycmd.py` (`history`), `tools/datacli.py` (`data get`), and `tools/lake/cli.py` with `tools/lake/build.py`, `tools/lake/scan.py`,
`tools/lake/jsonstream.py`, `tools/lake/stage.py`, `tools/lake/writers.py`, `tools/lake/childload.py` (child kinds in `lake build`: each array the pack declares is built as a table of its own after its parent), `tools/test_child_parity.py` (child tables give the same rows in Delta, Iceberg and files), `tools/lake/demo.py` (`lake demo`), `tools/lake/undo.py` (`lake undo`), `tools/lake/delete.py` (`lake delete`), `tools/lake/feedroute.py` (a feed file paired with its `.ready` file and routed to a pack and kind), `tools/lake/feedfiles.py` (our own generators' dated feed files, by the load rules), `tools/lake/memory_cli.py` (`lake memory status|jobs|refill`), `tools/enginescli.py` (`server engines list|show|on|off|history`), `tools/dataloadcli.py` (`dataload status|run|retry`), `tools/lake/memory_caps.py` (the launchers' direct-memory limit from the stores' caps), `tools/lake/compare_lakes.py` (two Delta lakes compared table by table, partition by partition, by row counts from their logs: `compare_lakes.py LAKE_A LAKE_B [--out result.json]`, exit 1 on any difference), `tools/lake/stores.py` (the `--store` values and the Iceberg root of `lake demo` / `lake demo-all --store all=iceberg`, which builds every table straight into the lake's one format; no Delta-to-Iceberg copy) and `tools/lake/laketables.py` (the tables `lake status` lists). `tools/connector_upgrade_fixture.py` is not a `drishti.py` group: it writes connector files from templates, the fixture of the connector upgrade drill (`ConnectorUpgradeTest`, [DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors) "Upgrades").

### Running the tools from PyCharm (and the Java `sutra` from IntelliJ)

Run and debug the tools from PyCharm, and the Java `sutra` from IntelliJ IDEA: [IDE_GUIDE.md › Run and debug the command-line tools](IDE_GUIDE.md#7-run-and-debug-the-command-line-tools).

## 18. Recipes

### 18.1 JSONL folder or file to a pack, a lake or files, a running server and a live view

You have JSON Lines: one file per kind (`ir-curve.jsonl`), or a file mixing kinds with an envelope
`{"kind": "...", "doc": {...}}`, or (as here) files named by day with `--kind`; every document has an id and a business date. The example
takes the test data's interest-rate curves as a module of their own. Its kind is `demo-curve`: a kind name is unique across the loaded
packs, and [`ir-curve`](../contracts/packs/market_data.md#example-market_data-ir-curve) ([contract](../contracts/packs/market_data.md#crv-interest-rate-curve-ir-curve)) is market-data's.

```bash
# 1. look first: the plan (kinds, Sutras, id check, dates, binding); nothing is written
python3 tools/drishti.py pack new data/testdata/market_data/ir-curve --name curves_demo --title "Curves demo" \
    --kind demo-curve --key CURVE_ID --date AS_OF --match CURVE_TYPE --dry-run

# 2. write the module, bind it, load the documents into the files store and install the checked .dmod
python3 tools/drishti.py pack new data/testdata/market_data/ir-curve --name curves_demo --title "Curves demo" \
    --kind demo-curve --key CURVE_ID --date AS_OF --match CURVE_TYPE --files-root data/files --load --deploy

# 3. check the pack, and list the help text still to write
python3 tools/drishti.py pack check modules/curves_demo/packs/curves_demo
python3 tools/drishti.py pack about-check modules/curves_demo/packs/curves_demo
```

Then restart the server ([`stop` and `start`](#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti)), open the console, type `DC CRV-USD-OIS`
and press Enter (`DC` is the mnemonic `pack new` chose, the kind's initials; see the module's `docs/README.md`), and pick a business date in
the top bar: each date you loaded has its documents. The same from a shell:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" "$DRISHTI_SERVER/api/v1/views/demo-curve/CRV-USD-OIS?asOf=2026-09-30" | head -c 300
```

New documents tomorrow: `data ingest --from new-day/ --kind demo-curve --pack modules/curves_demo/packs/curves_demo --store files --root data/files`; add
`--mode overwrite-dates` to replace only the dates in the input (the default adds). To take the module away again, remove it
(`module remove curves_demo`), and delete its bindings and its connector file (`config/bindings.yaml`, `config/connectors/curves_demo-files.yaml`).

**Other ways a pack becomes known** to a server (the registry is [18.4](#184-registry-publish-and-install)): start with `DRISHTI_PACKS=...` and a
restart, copy the pack folder into the watched packs folder (`drishti.packs.dir`, loaded within seconds), `server packs load` or **Admin → Packs → Load**
(a pack that is on disk; no restart, remembered in `data/packs/added.yaml`), or install from a registry. See
[BUILD_GUIDE.md#292-loading-a-pack-while-the-server-runs](BUILD_GUIDE.md#292-loading-a-pack-while-the-server-runs).

### 18.2 A CI pipeline: lint, test, JUnit

```bash
set -e
python3 tools/drishti.py pack check config/packs/my-pack --strict --junit data/build/reports  # exit 1 fails the job
python3 tools/drishti.py pack check config/packs/my-pack --json > data/build/pack-check.json  # for a dashboard
```

A GitHub Actions job (the jar is built once and reused):

```yaml
- uses: actions/setup-java@v4
  with: { distribution: temurin, java-version: 25 }
- run: ./mvnw -B -q -DskipTests package    # the jar and the modules
- uses: actions/setup-python@v5
  with: { python-version: "3.13" }
- run: python -m pip install pyyaml    # a CI runner you control; Drishti itself never installs
- run: python tools/drishti.py pack check config/packs/my-pack --strict --junit build/reports
- uses: actions/upload-artifact@v4
  if: always()
  with: { name: pack-reports, path: build/reports }
```

`--strict` also makes a field that is shown but unexplained a failure, so help text cannot rot. `build/reports/<pack>-test.xml`
is a standard JUnit file: one test case per Sutra and sample.

### 18.3 GitOps: create, propose, approve

A design is made and checked by anyone, reviewed by an approver, and only then live. From a pipeline or a terminal:

```bash
# the author (a role with `author`, on a server with DRISHTI_STUDIO_SAVE=true)
python3 tools/drishti.py design create --name curve-government --from-sutra sutras/ir-curve/ir-curve-government.v1.sutra.yaml \
    --samples tests/ir-curve-government --json | jq -r .id > design-id.txt
python3 tools/drishti.py design check "$(cat design-id.txt)"                       # exit 1 stops the pipeline
python3 tools/drishti.py design propose "$(cat design-id.txt)" --note "curve strip: add TEN_Y"

# the approver (a role with `approve`; with four-eyes on, not the author)
python3 tools/drishti.py design proposals --status pending
python3 tools/drishti.py approvals approve sutra P-000042 --comment "checked against 5 samples"
```

With review off (`drishti.governance.enabled: false`) `design propose` saves the Sutra live straight away.

### 18.4 Registry: publish and install

```bash
python3 tools/drishti.py pack keygen --out keys/me.pem                      # once; keep the private key secret
python3 tools/drishti.py pack publish config/packs/my-pack --registry /srv/registry --key keys/me.pem --publisher me
# the server trusts the publisher (drishti.packs.registry.trusted-keys.me = the public key keygen printed), then:
python3 tools/drishti.py pack install --list
python3 tools/drishti.py pack install my-pack 1.0.0
```

### 18.5 Demo data

```bash
python3 tools/drishti.py data load --store files                                   # the demo data of the shipped packs, into the file store
python3 tools/drishti.py data load --store delta                                   # the same, into the demo Delta lake
```

Each store's options are in [section 15](#15-store-loaders-data-load).

## 19. JSON output, exit codes and troubleshooting

### JSON output formats

`--json` is available where a machine reader makes sense. Output is one pretty-printed JSON document on stdout; diagnostics
stay on stderr.

| Command | Shape |
|---|---|
| `pack check --json` | `{ok, packs: [{pack, path, steps: {lint: {exit, output, error}, test: {...}}, packYaml: [problems], ok}]}` (`output` is the step's text, lines joined) |
| `pack about-check --json` | `{ok, strict, gaps, packs: [{pack, sutras: {<sutra>: {missing: [fields], other: [warnings]}}, todo: [...], gaps, lintExit}]}` |
| `pack publish --json` | `{published, pack, registry, publisher}` |
| `server health --json`, `server packs list --json`, `pack install [--list] --json` | the server's own JSON |
| every `design ... --json` | the server's own JSON (`design export` prints `{file, bytes}`) |

On the help-desk example pack (`docs/guides/examples/pack/helpdesk`, fully explained):

```text
$ python3 tools/drishti.py pack check docs/guides/examples/pack/helpdesk --json
{
  "ok": true,
  "packs": [
    {
      "pack": "helpdesk",
      "path": "docs/guides/examples/pack/helpdesk",
      "steps": {
        "lint": {
          "exit": 0,
          "output": "ok      docs/guides/examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml",
          "error": ""
        },
        "test": {
          "exit": 0,
          "output": "     ticket: help coverage 8/8 (100%)\nok   docs/guides/examples/pack/helpdesk/sutras/ticket.v1.sutra.yaml (2 samples)",
          "error": ""
        }
      },
      "packYaml": [],
      "ok": true
    }
  ]
}
```

```text
$ python3 tools/drishti.py pack about-check docs/guides/examples/pack/helpdesk --json
{
  "ok": true,
  "strict": false,
  "gaps": 0,
  "packs": [
    {
      "pack": "helpdesk",
      "sutras": {},
      "todo": [],
      "gaps": 0,
      "lintExit": 0
    }
  ]
}
```

On a generated pack (the `curves-demo` of section 5) `about-check --json` has `"ok": false`, `"gaps": 24` and, per Sutra,
`{"missing": ["POINTS.TENOR", ...], "other": []}`.

`design check --json` is the server's matrix, for example `{"ok": true, "samples": [{"name": "sample-1.json", "layout":
"Sutra country-brief-auto v1", "status": "ok"}, ...], "panels": [...], "rev": 1}`.

### Exit codes

| Code | Meaning | Examples |
|---|---|---|
| **0** | ok | a clean lint; a design that checks; a server whose health is `UP`; a `connector apply` that was saved |
| **1** | problems found | a failing lint or test; `--strict` warnings; an unexplained field (`about-check`); a design with a failing sample; the server refused (401, 403, 404, 400...); the server cannot be reached; `server health` not `UP`; `server smoke` with a failing view or pack; `doctor` with a red line; `connector test` that cannot reach the source; `server packs datasource get` while a connector is not configured; a `connector` change refused (`DRS-5031`, `5032`, `5033`); `data ingest --watch --once` with a failed file |
| **2** | usage | a missing or unknown option or file (a `view` reference that is not KIND/ID); the exec jar not found; PyYAML or `deltalake` not installed; `--load` without `--server`; a pack folder without `pack.yaml` |

The Java `sutra` commands keep their own 0/1/2 and pass them through.

Some commands add codes of their own, each named in its section:

| Command | Adds |
|---|---|
| `lake build`, `lake publish`, the parallel loader | `2` written but with rejects (or the data-load signal failed); `3` another run holds the table's or the lake's lock (`lake publish`: nothing to publish for the dates asked); [7.7](#77-exit-codes-the-lock-the-log-and-the-summary) |
| `dataload` | `3` the inbox is off on every server |
| `feed run` | `2` refused, `3` locked, `4` partial |
| `bi runs wait` | `3` failed, `4` cancelled, `5` the `--timeout` passed; `bi runs submit` `2` on a large question without `--yes` |
| `pack make` | `1` made but a check failed (the folder is still written) |

### Troubleshooting

| You see | Why | Do |
|---|---|---|
| `no server jar in <home>/lib: run python tools/drishti.py build jar` | the Java commands need the exec jar | `python tools/drishti.py build jar` |
| `drishti: jar not found: ...` | `--jar` names a missing file | fix the path |
| `drishti: cannot run java: ...; pass --java or set drishti.java.home in the settings file` | no JDK found | set `drishti.java.home` in your settings file (or `JAVA_HOME`) to a JDK 25 |
| `drishti: PyYAML is not installed ...` | the Python you run Drishti with lacks its libraries | the pip command above for that Python (`setup` then checks; Drishti installs nothing) |
| `drishti: deltalake is not installed in this Python ...` | a Delta write needs them | install the libraries with the pip commands `setup` prints (it only checks; Drishti installs nothing), or use `--store files` |
| `drishti: cannot reach http://localhost:18480: [Errno 111] Connection refused; is the server running?` | nothing listens there | start the server; check `--server` / `DRISHTI_SERVER`; the port is `DRISHTI_PORT` |
| `drishti: the server said 401 ...: (no or bad token: set DRISHTI_TOKEN or --token-file)` | sign-in is on and the token is missing, expired or unsigned | send a signed token ([section 3](#3-connecting-to-a-server-url-tokens-and-permissions)) |
| `the server said 403 DRS-5002: DRS-5002 API tokens only read` | a personal `drk_` token on a write | use a signed token, or sign-in off with `--user` |
| `the server said 403 DRS-5002: DRS-5002 saving from the workbench is disabled (drishti.rachana.studio-save)` | `design propose` while saving is off | start the server with `DRISHTI_STUDIO_SAVE=true` |
| `the server said 403 DRS-5002 ...` on `server packs ...` or `pack install` | you are not an administrator | use an administrator's token |
| `the server said 404 DRS-5006: DRS-5006 no design 'x'` | a wrong or someone else's design id | `design list` |
| `the server said 400 DRS-5001: DRS-5001 say why the proposal is rejected` | a rejection needs a reason | add `--comment` |
| `the server said 400 ...: cannot load 'x': ...` | the pack on disk fails the server's start-up check | run `pack check` on it; the message names the problem |
| `<dir> exists; pass --force to replace it` | the output folder is not empty | `--force`, or another `--out` |
| `--load needs --lake <the lake's Delta root> (or DRISHTI_DELTA_ROOT)` | `pack new --source-for --load` has no lake | add `--lake` |
| `pack.yaml ingest: 'x' is not one of the pack's kinds` / `ingest.ir-curve: needs key: <field> and date: <field>` | a hand-edited `ingest:` block | fix it as in [section 5](#pack-new-a-content-module-from-json-lines) |
| `drishti: <path> is not a pack folder (no pack.yaml)` | `pack check` needs a pack folder | pass the folder with `pack.yaml` |
| `sutra lint` shows `DRS-2047 field 'x' is shown but has no glossary entry` | a field has no help text | `pack about-check`, then `config/about.yaml` |
| a view says `DRS-1001 <pack>-store holds ir-curve for <date> and does not list ir-curve/<id>` | the document is not in the store for that business date | pick a date you ingested; check with `data ingest --dry-run` |

## 20. The command line (the box in the top bar)

The command line is the box beside the brand in the top bar. Press `/` anywhere to jump to it.

### 20.1 The form of a command

```text
<MNEMONIC> <ID> <GO>
```

- The **mnemonic** names a kind of entity: `CRV` is an interest rate curve, `CPTY` a counterparty, `ECON` an economy.
- The **id** names one entity of that kind: `CRV-USD-OIS`.
- `<GO>` means "press Enter".

Examples:

```text
CRV CRV-USD-OIS      the USD SOFR discount curve
CPTY CP-NORTHBRIDGE  a counterparty
EQ EQ-CSCA           an equity
FX FX-AUDUSD         an FX spot rate
ECON ECON-USA        an economy (world-economy)
```

**A bare id** works when its shape tells Drishti the kind. Type `CRV-USD-OIS` and press Enter: it opens
the same curve as `CRV CRV-USD-OIS`.

**Case** never matters: `crv crv-usd-ois` opens `CRV-USD-OIS`.

**One match opens; several give a pick list.** If what you typed names exactly one entity, it opens. If it
names several (`CRV CRV-USD-`, the start of an id), you get a table to pick from. See
[Pick lists](USER_GUIDE.md#pick-lists-when-a-command-names-several-entities).

**A range after the id shows the entity over time.** `EQ EQ-CSCA 30` opens the equity's
[History](USER_GUIDE.md#history-an-entity-over-time): one row per business day it has data, the last 30 such days.

```text
EQ EQ-CSCA 30            the last 30 business days on which the equity has data
EQ EQ-CSCA 3M             the last 3 months (also 30D, 2W, 1Y): every business day in the span that has data
FX FX-AUDUSD YTD          since 1 January (also MTD, QTD)
CRV CRV-USD-SOFR FROM 2026-09-01 TO 2026-09-30
EQ EQ-CSCA 30 DIFF       only what changed, day by day
```

The range is always the last words, never the first word after the mnemonic: `EQ 30` still opens equity `30`, and an id that really
contains the words (`BOND UST 2030`) opens the entity. A search (`EQ SECTOR=Airlines 30`, `EQ EQ-C* 30`) stays a search. A prefix that names
several equities (`EQ EQ-C 30`) gives the pick list, and each of its rows opens that equity's history. Aliases keep the range:
`MYEQ 30` is `EQ EQ-CSCA 30`.

Mnemonics come from the packs that are switched on. Every command, with what it does and an example, is in
[COMMAND_CATALOG.md](COMMAND_CATALOG.md); the packs themselves are in [BUILD_GUIDE.md](BUILD_GUIDE.md#311-the-packs-that-ship). The most used ones, from the stock packs:

| Mnemonic | Kind | Example |
|---|---|---|
| `CPTY` | counterparty | `CPTY CP-NORTHBRIDGE` |
| `CRV` | interest rate curve | `CRV CRV-USD-OIS` |
| `FXV` | FX volatility surface | `FXV FXV-AUDUSD` |
| `EQ` | equity | `EQ EQ-CSCA` |
| `ECON` | economy | `ECON ECON-USA` |

### 20.2 Reserved words

Some words are keywords of the console itself, not mnemonics of a pack, and no pack may define a mnemonic with
their name: `ADMIN`, `BI`, `DATA`, `DATAMAP`, `EXPORT`, `FORM`, `FUNC`, `MODULE`, `RUPAKA` and `WHAT`. They work in any case, and the ones below have type-ahead (`DATA` is an alias of `EXPORT`).

| Type | You get | More |
|---|---|---|
| `WHAT <GO>` | Knowledge, the home of the [Knowledge pages](#203-knowledge-what-the-words-mean): what the words of your data mean and how the data connects | `WHAT interest rate curve <GO>`, `WHAT issuer <GO>`, `WHAT LEI <GO>` open the term's glossary entry (its long name or a synonym works too, any case); other words (`WHAT who owns a company <GO>`) search the Knowledge pages. The type-ahead lists the terms as you type |
| `FUNC <GO>` | Functions, `/func`: every command you can use, by pack, with what it does and an example ([ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)) | `FUNC curve <GO>` opens it filtered (every word must appear in a command's code, title, description or its pack); `FUNC market_data` lists one pack's commands. Click a command to open it with its example, a pack to open its search form |
| `DATAMAP <GO>` | the [data map](#205-the-data-map), `/datamap`: every kind of data your packs hold, how much of it there is, and how the kinds join | `DATAMAP ir-curve <GO>` opens it on one kind (its name, mnemonic or label: `DATAMAP CPTY`), `DATAMAP organisation` or `DATAMAP market_data` on one domain; other words fill its Find box |
| `EXPORT <GO>` | the [Export data](#206-export-data), `/data`: every dataset you may open, its format and the dates it holds; download a day as `.jsonl.gz` | `EXPORT ir-curve 2026-09-30 <GO>` opens it on a dataset (its kind or its command: `EXPORT CRV`) and a date; other words fill its Filter box |
| `FORM <GO>` | the forms home, `/forms` | `FORM market_data <GO>` opens the market-data pack's search form, `FORM market_data ir-curve <GO>` its form for interest rate curves ([Search with a form](USER_GUIDE.md#search-with-a-form-form-pack)) |
| `BI <GO>` | the Build home, `/build` (`/bi` opens it too; only with the `bi` power; otherwise the terminal says what is missing) | `BI WORKSPACE`, `BI CATALOGUE`, `BI SETTINGS`, `BI <report-or-board>` ([README.md](rupaka/README.md)) |
| `RUPAKA <GO>` | the same as `BI` | everything that works after `BI` works after `RUPAKA` |

A pack's code typed alone (`MKT <GO>`) opens that pack's overview ([A pack at a glance](#2010-a-pack-at-a-glance)). Anything else
that is not a command but reads as words (`government curves in USD`) is offered as a question
([Asking in plain words](USER_GUIDE.md#asking-in-plain-words)).

### 20.3 Knowledge: what the words mean

*See what your data hasn't told you yet.* The **Knowledge** section at the top of the help centre has one page per domain:
[Entities and ownership](../knowledge/data.md#2-entities-and-ownership),
[Market data](../knowledge/data.md#1-market-data), [Data and contracts](../knowledge/data.md#3-data-and-contracts),
[Economies](../knowledge/world.md#2-economies) and [Companies, funds and ETFs](../knowledge/world.md#1-companies-funds-and-etfs). Each says what the domain is in plain words, gives a glossary with the command that shows each
term, draws how the kinds connect (with their id conventions), works an example through on the demo data, lists ready-made questions to
ask your data, and clears up the common confusions.
The [Knowledge home](../knowledge/README.md) lists every term A to Z.

Reach it three ways: `WHAT <GO>` (or `WHAT <term> <GO>` for one entry), **Create → Learn → Knowledge** or **Help → Knowledge**, and
the **What does this mean?** link on a data page. F1 and **?** open the page's help.

### 20.5 The data map

**Views → Data map** (`/datamap`, or `DATAMAP <GO>`) shows every kind of data your packs hold, how much of it there is on the business
date, and how the kinds join. Nothing on it is drawn by hand; it is inferred each time from what is loaded:

- **Domains and kinds** come from the packs switched on for you: each pack's kinds, titled by their data contracts
  (`modules/<module>/packs/<pack>/contracts/<kind>.contract.yaml`). A kind whose contract says `class: computed`
  is drawn as a **diamond** (a stored kind is a square): it is computed on demand and never stored, so it has no count.
- **Joins** are what the contracts declare: their `links:`, their fields' `link:` and the fields a pack's `graph.fields` names (a field that holds another kind's ids).
  Each join is **checked against the data**: the server reads the field over the kind's rows (as columns where the lake keeps
  them so, else from the documents; at most 20,000 rows a kind, `drishti.datamap.max-rows`) and counts how many of the ids name an
  entity that exists, so a join reads *<n> of <n> ids match (100%)*. A join under 95% is a **finding**, listed above the map,
  drawn thin, its kind badged in the warning colour: the contract promises a link the data does not keep.
- **Counts** are read from the lake when you open the page (the server keeps them for the business date for 15 minutes,
  `drishti.datamap.ttl`). The first visit of a day may say *Counting and checking the data*: the map fills in as the server goes.
- **Positions** come from an automatic layout (the map is a Drishti Elements graph, drishti-graph): each domain a frame, its kinds in
  a grid, the most joined first. **Layered** draws the joins as a lineage DAG instead (what refers to what, top to bottom);
  force, radial and circular are there too, and the layout you pick is in the address (`layout=layered`).

Two views share one selection, the domain chips and the **Find** box (a kind, a mnemonic or a field: `LEI`, `CURRENCY`); the view
and the selection are in the address, so a link opens the same picture.

- **Map** (the default): click a kind to light its joins and dim the rest. The side panel shows its join fields with their coverage,
  the kinds that join to it, the commands that open it (its example from Functions, its search form) and its *Data contract*, its pack's
  guide and its *WHAT* entry. Double-click a kind to open it directly; Esc clears the selection. The wheel zooms, a drag pans, the
  minimap moves the view, the arrow keys walk from a kind to the kinds it joins, and ▦ lists every kind with what it joins to and what
  joins to it (the text alternative). Find marks the kinds that match and dims the rest.
- **Cards**: one card per domain with its largest counts. Open one for a table of its kinds with their counts, joins (→ to, ← from,
  with the field) and the command that opens each, **Comes from** (the pack README's sources) and **Crosses into** (the other domains
  its joins reach, and through which fields).



Domains follow `drishti-console/config/datamap.yaml`, which is presentation only: their names, their order and which packs they hold
(and, rarely, a kind to draw dashed that its contract does not mark computed). A pack the file does not name appears as a domain of its
own under its pack title, with its kinds and joins, with no configuration at all.

### 20.6 Export data

**Views → Export data** (`/data`, or `EXPORT <GO>`; `DATA` works too) lists every data source and its datasets, and downloads a day of one of them as JSON Lines,
gzip-compressed (`.jsonl.gz`). It is **download only**: it never shows the rows in a grid. `EXPORT <dataset> [date] <GO>` opens it on
that dataset and date (`EXPORT ir-curve 2026-09-30`; the dataset's command works too: `EXPORT CRV 2026-09-30`).

- **The list** (left): the datasets you may open, grouped by pack, each with its **format** (Delta, Iceberg, JSON Lines, Database ...)
  and the number of **dates** it holds. *internal only* marks a dataset whose source's terms restrict reuse (the IMF figures, the Yahoo
  prices, the news headlines); where the edition or the server refuses them, they stay listed but cannot be downloaded. *not dated*
  marks a source that holds current rows only: its download is those rows. Type in **Filter** to narrow the list.
- **The dataset** (right): its source (connector and table), format, the dates it holds and its column count, with links to its data
  contract, Knowledge and `DATAMAP`. A column masked for you is left out and counted (*1 masked for you, left out*).
- **Date**: a month calendar with the dates that hold data filled; only those can be picked (or choose one in the list under it).
- **Columns**: every column as a chip, all ticked by default; *all* and *none*; the count (*9 of 21*).
- **Filter lines**: *attribute · operator · value*, as many as you need, every line joined by AND. The operators are **equals**,
  **not equals**, **one of** (values separated by commas: OR within one attribute), **contains**, **starts with**, **greater than**,
  **less than**, **between** (two values, both included), **is empty** and **is not empty**. Numbers compare as numbers, everything
  else as text; *contains* and *starts with* ignore case. It is deliberately not SQL: no joins, no grouping, no expressions.
- **Your selection**: the selection read back in plain words (*From ir-curve on 2026-09-30: 4 columns, rows where CURRENCY is USD, and TEN_Y is greater than 0.03.*) and as a SQL-like line, for reference only (it cannot be edited or run). Under it, how
  the rows are read: *pushed down* when the connector filters as it reads its columns (Delta Lake and Iceberg tables whose columns are
  promoted), else filtered on the way as the rows stream.
- **Download**: the **row count before you download** (*<n> of <m> on the date*) and the estimated size; **Download
  ir-curve_2026-09-30.jsonl.gz**; **Copy link**; and the same download as a [`drishti.py data get`](CLI_REFERENCE.md#data-get-a-dataset-as-jsonlgz-export-data)
  command. A selection that matches no row shows 0 and leaves Download off.

The selection lives in the address (`/data?kind=ir-curve&date=2026-09-30&columns=CURVE_ID,CURRENCY,TEN_Y&where=CURRENCY+%3D+USD`),
so a link is the selection: whoever opens it sees the same choice, through their own entitlements and masks. The download is streamed from
the connector and never held whole, on the server or in the console, so a dataset of any size downloads; each line is one row with the
chosen columns in order. Every download is audited (who, the dataset, the date, the selection and the rows written: Admin → Audit,
action `data.download`). On a phone the list and the facts show; choosing and downloading are for a larger screen.

The word (`EXPORT`, and its alias `DATA`) and the page follow the edition (`commands.words.DATA` switches both, `features.data`) and the site (`features.data` in the console,
`drishti.data-view.enabled` on the server); [DATA_GUIDE.md](DATA_GUIDE.md#6-export-data-download-a-dataset) has the API, the rules for
masks, internal-only datasets and pushdown, and the settings.

### 20.7 Suggestions as you type

The command line suggests as you type, in a dropdown. The dropdown holds up to
**25 suggestions** and scrolls when there are more than fit.

| You have typed | You see |
|---|---|
| nothing (click in the box) | the entities you opened recently, marked `recent ·` |
| `E` | mnemonics that start with E (`ECON` Economy, `EQ` Equity, `EQX` Equity index, …), then recent entities |
| `CRV ` (with a space) | curves: `CRV-AUD-BASIS`, `CRV-AUD-GOVT`, … |
| `CRV CRV-USD-` | curves whose id starts that way: `CRV-USD-BASIS`, `CRV-USD-GOVT`, … |
| `CRV govt` | curves whose id or title contains it: `CRV-AUD-GOVT`, `CRV-CAD-GOVT`, … |
| `XYZ Q` | `No matches for "XYZ Q"` |
| `B`, `BI` (with the `bi` power) | the `BI` keyword, then `BI ` lists *Catalogue*, *My workspace* and the published reports whose id or title match |
| `FORM `, then `FORM mar` | the packs you may open that have a form, then (after a space) their kinds: `FORM market_data ir-curve` |

Each suggestion shows the mnemonic, the id (the letters you typed are highlighted) and a subtitle, the entity's view title. If your role sees some
fields masked ([Masked fields](USER_GUIDE.md#masked-fields)), the subtitle is the title as you see it (a masked part reads `•••`), and typing a masked value
finds nothing through it.

| Key in the command line | Does |
|---|---|
| `↓` / `↑` | Highlight the next / previous suggestion (the list scrolls with you) |
| `Tab` | Copy the highlighted suggestion into the box (the first one if none is highlighted). For an entity the box then reads `CPTY CP-NORTHBRIDGE <GO>`; for a mnemonic it reads `CRV ` and the dropdown refreshes |
| `Enter` | With a suggestion highlighted: open it straight away. With none highlighted: run what you typed as a command (it opens one entity or a pick list) |
| `Esc` | Close the dropdown |

Worked example:

1. Press `/` and type `CPTY alder`.
2. The dropdown shows one line: `CPTY  CP-ALDERSHOT  Counterparty · Aldershot Pension Trust`. Press `↓` to
   highlight it.
3. Press `Tab`: the box now reads `CPTY CP-ALDERSHOT <GO>`.
4. Press `Enter`: the counterparty opens.

Without steps 2 and 3, pressing `Enter` on `CPTY alder` gives the same result: the command names one
counterparty, so it opens at once.

The number of suggestions is a server setting (`drishti.commands.suggest-limit`, environment
`DRISHTI_SUGGEST_LIMIT`, default 25). A program can ask for a different number, up to 50:
`curl -s 'http://localhost:18480/api/v1/command/suggest?q=CRV%20CRV-U&limit=50'`.

### 20.8 Earlier commands and your own aliases

- **History.** Press `↑` in the empty command line to bring back your last command, again for the one before (up to
  50); `↓` goes forward. The server keeps your history, so it follows you to another browser. Only commands that
  could be read are kept.
- **Aliases.** On **My account → Aliases**, give a command a short word: `MYCRV` for `CRV CRV-USD-OIS`, or `GOVT`
  for `CRV CURVE_TYPE=Government`. Typing `MYCRV` then does the same as the command; anything you add after
  the word is kept (`MYCRV F3`). A mnemonic or a pack code cannot be an alias. The same through the API:
  `GET` / `PUT /api/v1/command/aliases` and `GET /api/v1/command/history`.
- **A range that cannot be read.** After an id, what reads as a range but is none answers with its code and what to type, on the
  terminal page: `EQ EQ-CSCA 0` gives *DRS-4022 a history of 0 days is empty: ask for 1 or more (EQ EQ-CSCA 30)*; `-5`, `1.5M`,
  `3X`, `30.`, `1e3`, `FROM yesterday`, `FROM 2026-02-30`, `FROM 2026-10-01 TO` (*TO needs a date*), `TO 2026-10-01` (*TO follows
  FROM*), `DIFF DIFF`, a bare `DIFF`, `DIFF 30` (*DIFF follows a range: EQ EQ-CSCA 30 DIFF*) and two ranges (`30 30`) are `DRS-4022`
  too, and a number of days past the limit (`99999`) is `DRS-4021`. The same after a bare id (`EQ-CSCA -5`, `EQ-CSCA since yesterday`).
  Full-width digits are read as digits (`３0` is `30`). It never opens today's view as if the range was not typed, nor a search that
  drops the id. A lone word after the mnemonic stays an id, never a range (`EQ 0` looks up the id `0`).

### 20.9 When a command does not work

| You see | Meaning | What to do |
|---|---|---|
| `DRS-4001 cannot read command 'XYZ CRV-USD-OIS'; type <MNEMONIC> <ID> <GO> with a mnemonic such as BOOK, CPTY, CRV, …` on the terminal page (the mnemonics are those of the packs loaded) | The first word is not a mnemonic, and the text is not an id any pack recognises | Type the first letter and pick from the suggestions; check the pack is switched on ([Domain packs](USER_GUIDE.md#domain-packs-choosing-what-you-see)) |
| A page headed *Pick a curve* that says `0 of 0 curves match` and *Nothing matches.* | The mnemonic is fine, but no curve's id starts with what you typed (`CRV CRV-ZZZ`) and no title contains it | Type less of the id (`CRV CRV-U`) and pick from the list |
| `DRS-1001 no source holds ir-curve/CRV-ZZZ-OIS` | You opened an address such as `/v/ir-curve/CRV-ZZZ-OIS` directly, and no source has that id | Check the id; use the command line to find it |
| `DRS-4004 'XYZ' is neither a mnemonic nor a kind; type it alone to see suggestions` | A pick list or search started with an unknown word | Type the first letter and pick a mnemonic |
| `DRS-4004 no equity has a field 'sectr'; did you mean SECTOR?` | A pick list or search names a field the kind does not have (case does not matter, spelling does) | Use the name it suggests |
| `DRS-4004 limit must be a whole number from 1 to 1000, not '0'` | `limit` outside its range | A number from 1 to 1000 |
| `DRS-5002 <you> may not open ir-curve entities` | Your roles, or the packs you have switched on, do not include that kind | Switch the pack on in the box menu; otherwise ask an administrator |
| `DRS-4023 the command <MNEMONIC> (<kind>) is not part of the edition '<edition>'`, and under it *You are inside the <lens> lens, which does not include <kind>: leave the lens (Views → Leave) or choose an entity it shows* | You opened an entity (a link, a bookmark, a shared view) whose kind the lens you are inside leaves out. The id is right: the lens hides it, for you only | **Views → Leave <lens>** shows everything your roles open again; or open something the lens shows. On a server that runs an edition (not a lens) the line says so, and an administrator can add the command |
| A page that says **<command title> is not active on this server**, *Off since <date>* | An administrator turned the command off for everyone (on Functions, `FUNC`, [ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)). It is not active anywhere: typed, by its page, in search and type-ahead (it is not suggested), in exports and AI; a link to it on another page is struck through and says *not active*, and a panel that reads it says *not active (turned off by an administrator)* | Ask an administrator if you need it; an open page follows when it is turned on again |

### 20.10 A pack at a glance

Type a pack's code alone, for example `MKT <GO>`, to see what the market-data pack holds: each kind with its mnemonic
(`CRV`, `FXV`, `IRV`, …), how many there are, an example you can open, and the fields its pick list shows. Click a
mnemonic to list that kind. Below the kinds, **What the pack holds** gives the pack README's summary, its data sources (with
any internal-only flag) and, folded, its *Data structures*: each kind's id rule, fields with an example and a description, and
nested structures by path, for the kinds you may open only. Every pack has a code (`CORE`, `MKT`, `WRLD`,
`NWMK`, … see [BUILD_GUIDE.md](BUILD_GUIDE.md#316-pack-codes)); the pack's name (`market_data`) works too.

## 21. Running the tools from PyCharm (and the Java `sutra` from IntelliJ)

Run and debug the tools from PyCharm, and the Java `sutra` from IntelliJ IDEA: [IDE_GUIDE.md › Run and debug the command-line tools](IDE_GUIDE.md#7-run-and-debug-the-command-line-tools).

## 22. Tools that run from their own script

These run from `tools/`, beside the `drishti.py` commands, and each one's header says what it needs.

| Tool | What it does |
|---|---|
| `python3 tools/drishti.py lake entries` | the same as `tools/lake/catalogue_entries.py` below, as a command: writes the table entry of every table of a lake file that has none (`--write`), so each table is bound by its explicit `uri:` (docs/admin/TABLE_CATALOGUE.md, *Binding a bank's lake*) |
| `tools/lake/catalogue_entries.py [--lakes-dir DIR] [--write]` | prints, or with `--write` writes, `uri: ${lake.root}/<path>` for every table of the lake files in DIR that has no `uri:` |
| `tools/build_demo_lakes.py` | every demo lake from start to finish in one command (the lake build for each pack, the connector files pointed at the lake); `drishti.py lake demo-all` is the same run |
| `tools/module_catalogue.py [ROOT]` | prints, as YAML, the catalogue of the shipped content that a module move must not change: each pack's kinds, words, connectors and lake tables (read from files, no jar) |
| `tools/rolling.py` | the rolling-upgrade runner: a cluster upgraded one node at a time with no downtime, on VMs or on ECS ([CLUSTER_GUIDE.md section 8.2](CLUSTER_GUIDE.md#82-rolling-upgrades)) |
| `tools/sizing_planner.py` | the single-node sizing planner workbook (`drishti.py admin capacity-workbook` runs it; [CLUSTER_GUIDE.md section 15](CLUSTER_GUIDE.md#15-sizing-memory-cpu-and-disk)) |

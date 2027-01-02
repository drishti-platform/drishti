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

# Install and operate

The operator's guide to Drishti: get it onto a machine and running (part one, sections 2 to 4), then install it for other people,
configure it, deploy and promote packs and roll them back, keep it safe, watch it, size it, maintain its lakes, back it up and
upgrade it, and what to do when something goes wrong (four runbooks, the troubleshooting tables and the error codes). Where a
command prints something, the text after **You should see** is what a healthy system prints. It does not teach the product: the first
quarter of an hour in it is [tutorial 1, Part A](../tutorials/01-first-15-minutes.md#part-a--install-start-and-look-around), and running it for a team is
the [deployment and QA guide](../DEPLOYMENT_AND_QA_GUIDE.md). Every setting is in [CONFIGURATION.md](../admin/CONFIGURATION.md); this
guide names the ones a task needs. Several servers acting as one, sizing and tuning are in [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md);
users, roles, editions and the engine switches in [ADMIN_GUIDE.md](ADMIN_GUIDE.md).

## Contents

1. [What you are running](#1-what-you-are-running)
2. [Install and run on one machine](#2-install-and-run-on-one-machine)
3. [Other ways to build and run: Maven, IntelliJ IDEA and PyCharm](#3-other-ways-to-build-and-run-maven-intellij-idea-and-pycharm)
4. [Drishti on Windows](#4-drishti-on-windows)
5. [Install for other people: the layout, services and containers](#5-install-for-other-people-the-layout-services-and-containers)
6. [Configure](#6-configure)
7. [Data stores, lakes and feeds](#7-data-stores-lakes-and-feeds)
8. [Deploy, promote and roll back by copying](#8-deploy-promote-and-roll-back-by-copying)
9. [Admin → Packs: deploy an archive, history and roll back](#9-admin--packs-deploy-an-archive-history-and-roll-back)
10. [Admin → Artifacts: install and uninstall safely](#10-admin--artifacts-install-and-uninstall-safely)
11. [Security checklist](#11-security-checklist)
12. [Collaboration, reports and people's data](#12-collaboration-reports-and-peoples-data)
13. [Monitoring and health](#13-monitoring-and-health)
14. [Memory, caches and capacity](#14-memory-caches-and-capacity)
15. [Compute workers](#15-compute-workers)
16. [Lake maintenance and scheduling](#16-lake-maintenance-and-scheduling)
17. [Backups and restore](#17-backups-and-restore)
18. [Upgrades and rollback](#18-upgrades-and-rollback)
19. [Several servers](#19-several-servers)
20. [Runbooks](#20-runbooks)
21. [Troubleshooting](#21-troubleshooting)
22. [Error codes](#22-error-codes)

## 1. What you are running

Drishti is a data viewer you drive from the keyboard, like a market-data terminal: a short **command** (`CRV CRV-USD-OIS <GO>`: a
**mnemonic**, then the **identifier** of one thing, then Enter) opens a full screen of figures, tables and charts. It is two
processes, and users only ever talk to the console:

```
 browser ──HTTPS──▶ reverse proxy ──HTTP──▶ console (FastAPI, :17480) ──HTTP──▶ server (Spring Boot, :18480) ──▶ your sources
                                             sessions, pages, live channel        views, live streams, users,        Delta Lake, PostgreSQL,
                                                                                  Sutras, packs, governance          Aerospike, Kafka, ActiveMQ,
                                                                                                                     RabbitMQ, S3, files, REST, feeds
```

| Process | Default port | Health check | Metrics | Started by |
|---|---|---|---|---|
| **server** (`drishti-server`, Spring Boot, Java 25 only): reads the sources, lays out each screen, answers BI, pushes live updates | 18480 | `/actuator/health/liveness`, `/actuator/health/readiness` | `/actuator/prometheus` | `tools/drishti.py start server` (Windows `py -3.13 tools\drishti.py start server`), a service unit, or an IDE run configuration |
| **console** (FastAPI on uvicorn, Python): the web pages; it computes nothing itself | 17480 | `/healthz`, `/readyz` | none | `tools/drishti.py start console`, or `drishti-console/run_drishti_web.py` |

Subjects come as **packs**. Thirteen ship in `modules/` and load by default: `core` (shared reference kinds) and `gleif` (legal entities) in
reference_data, `market_data` (curves, surfaces, FX, fixings), `world-economy`, `world-development`, `national-statistics`, `oecd`,
`central-banks`, `funds` and `us-equities` in external_data, and `news-and-markets`, `official-news` and `gdelt-events` in news_and_events. A
pack loads the packs it builds on. Every field is written in UPPER_SNAKE (`CURVE_ID`, `TICKER`), as the source systems name them. The
example packs live in `examples/packs/` and load only when you ask ([BUILD_GUIDE.md](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which)).

Things worth knowing before you plan an installation:

- **Neither process keeps session state in memory that matters.** The console's session is a signed cookie naming a session the
  server keeps, so any console serves any user. Several of each can run behind a load balancer when the servers share their `data/`
  folders and Sutra folders ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).
- **The server never takes a folder from the directory it starts in.** Three launch roots are named outright: the install folder
  (`drishti.home`, `DRISHTI_HOME`), the data folder (`drishti.data.dir`, `DRISHTI_DATA_DIR`) and the modules (`drishti.modules.home`,
  `DRISHTI_MODULES_HOME`, else `<home>/modules`); every other folder sits under them. `tools/drishti.py start server`, the service unit, the images
  and the IDE run configurations name them, or the settings file does ([DEPLOYMENT_AND_QA_GUIDE.md › The settings file](../DEPLOYMENT_AND_QA_GUIDE.md#51-the-settings-file)).
  A missing or unnamed root stops the start with one message naming the setting ([CONFIGURATION.md › Launch roots](../admin/CONFIGURATION.md#launch-roots)).
- **The console finds its files from its own folder**: `drishti-console/config/application.yaml`, and its `packs.dir` and
  `help.docs_dir` under the Drishti folder above it.
- **With security off (the development default) the server trusts every caller**: anyone who reaches port 18480 is an administrator.
  In a shared installation turn security on ([section 11](#11-security-checklist)) and never expose 18480 to users.

Two ways to run it on your own machine give the same result: **IntelliJ IDEA (and PyCharm) with no terminal** ([IDE_GUIDE.md](IDE_GUIDE.md)), or **`tools/drishti.py`** (`setup`, `build jar`, `start`, `stop`, `status`)
([section 2](#2-install-and-run-on-one-machine)).

## 2. Install and run on one machine

**The step-by-step install, on Windows, Linux and macOS, with what you should see at each step, has one home:
[DEPLOYMENT_AND_QA_GUIDE.md](../DEPLOYMENT_AND_QA_GUIDE.md)** (prerequisites, the release, the settings file, the demo lake, the start and
stop scripts with every option, the IDE, upgrading an older install, verification). This section keeps what an operator needs beyond it.
From a clean platform folder the install takes about 30 minutes on a laptop (the products, then Drishti's jar and modules), plus the demo lake ([2.4](#24-build-the-demo-lakes)).

### 2.1 Prerequisites

| Tool | Version | Why | Check with |
|---|---|---|---|
| OpenJDK | **25**, 64-bit, a JDK (not only a JRE); Drishti does not start on an older Java | builds and runs the server | `java -version`, `javac -version` |
| Python | **3.13** (what CI tests and the images run); older Pythons are not tested and the wheel packs are built for 3.13 only. This row is the one statement of the Python version | the console and the command-line tools | `python3 --version` |
| The offline wheel pack | the release's (`drishti-wheels-*.zip`), unzipped into `$DRISHTI_WHEELS` | you install the libraries from it into the Python you run Drishti with two pip commands (`requirements.txt`, then `config/compute/locks/python.lock`; [DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup)), with no package index; `setup` only checks them | `python tools/drishti.py setup --check` |
| git | any | downloads the code | `git --version` |
| Docker | optional | containers, the PostgreSQL/Kafka/Aerospike extras, some tests | `docker --version` |
| Disk | a few GB, plus the lakes (the demo lakes: 4.2 GB), each Kafka disk cache (up to `disk-cache.max-gb`, 10 GB) and each ActiveMQ or RabbitMQ state store (`state.max-gb`, 10 GB; plan about twice that, on an SSD) | | |
| Memory | 2 GB of heap for the samples, 4 GB for the demo lakes; [section 14](#14-memory-caches-and-capacity) says what grows | | |

On Ubuntu or Debian:

```bash
sudo apt install openjdk-25-jdk git curl             # any JDK 25 works
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64  # in every terminal you use for Drishti (or in ~/.bashrc)
export PATH="$JAVA_HOME/bin:$PATH"
java -version
```

You should see a line that starts with `openjdk version "25.`. Drishti refuses any other Java. You do **not** need Maven:
the repository has its own (`./mvnw`, Maven 3.9.12).

### 2.2 Download and build the server

Drishti builds on the products (tools, Rachana, Lake, Drishti Math, the API and Drishti AI) and copies the engine JARs of Drishti Engines into `lib/engines`, so a clone of `drishti` alone is not enough. Get the whole platform (the source zip, or
`clone_all.py --release <release>`) and build it as [QUICKSTART_DEVELOPERS.md](../QUICKSTART_DEVELOPERS.md) sections 1 and 2 say (the one home). Then, in the platform folder
and in the `drishti` folder:

```bash
python3 build_all.py --release <release> --skip-tests    # platform folder: the products, then Drishti's jar and modules (Windows: py -3.13 build_all.py ...)
cd drishti
python3 tools/drishti.py build all        # Drishti alone again: Maven clean package of the server and the modules; the exec jar goes into lib/, the .dmod packages into modules/
ls lib/*-exec.jar modules/*.dmod
```

The clone already holds the test data the demo lakes are built from, `data/testdata/` (about 140 MB of `.jsonl.gz`, the one committed
folder under `data/`), and the modules (`modules/`), which the server needs.

The first build downloads its libraries and takes several minutes; later builds about a minute (`--offline` builds without the network).
`build all` builds the server jar and the modules, and the server will not start without the modules (`build jar` alone builds only the jar and says which modules are missing; `./mvnw -B clean package -DskipTests` is the same as `build all`; `./mvnw -B clean verify` also runs every test). You should see `lib/drishti-server-<version>-exec.jar`.
Always build with `clean`: without it `target/` keeps older jars, and the server Dockerfile's `COPY` refuses several files. If the build
stops with `Drishti needs Java 25 … Maven is running on Java …`, `JAVA_HOME` is older than 25: go back to 2.1.

### 2.3 The console's Python

**One Python, yours.** One Python serves the console, the command-line tools (`tools/drishti.py`) and the lake builder: the Python
you run Drishti with (the system's, a dedicated one, or a virtual environment you made yourself). You install its libraries from the offline wheel pack with two pip commands, and `setup` only checks them (Drishti never runs pip, and makes no virtual environment):

Unzip the release's wheel pack into `$DRISHTI_WHEELS` once (setup finds it by itself), run the two pip commands and `drishti.py setup`
([DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup); setup ends with "Drishti is ready."), then:

```bash
python3 -c "import drishti_lake, pyarrow, yaml, fastapi; print('ok')"
```

You should see `ok`. Setup writes this Python's full path into `<settings folder>/dev.ini` as `drishti.python`: `start console`, the
cluster and the feed schedules run it (`DRISHTI_PYTHON` overrides). `start` never makes an environment, never installs anything and
refuses a Python that lacks a library, naming it and the pip command. Developers install `drishti-console/requirements-test.txt` the same way.

- **Python in BI** (python visuals, Python-driven tables, the Notebook's Python cells) runs on the **server's compute pool** `python`, in a
  strict sandbox (Linux only), never in the console. The interpreter must carry exactly the libraries of
  `config/compute/locks/python.lock`; `setup` checks the lock too (you install it with the second pip command above, never Drishti), so the one Python can be it:

  `drishti.py setup --check` names the lock's libraries one by one; then:

  ```bash
  export DRISHTI_COMPUTE_ENABLED=true                          # before starting the server (it runs drishti.python)
  ```

  Without it everything else works, and each Python run says why it does not ([section 15](#15-compute-workers)).
- **Calc** (Python in the browser on a view) needs its runtime once: `python tools/drishti.py calc install` (about 340 MB, cached; any
  system). Without it a Calc panel stays dead ([USER_GUIDE.md](rupaka/CALC.md) has the offline way).

### 2.4 Build the demo lakes

The demo lakes are what the packs read: one Delta table per dataset, sixty business days, from the committed test data. The command,
its Windows form, the Java loader (`--engine java`) and the output to expect:
[DEPLOYMENT_AND_QA_GUIDE.md › Build the demo lake](../DEPLOYMENT_AND_QA_GUIDE.md#6-build-the-demo-lake):

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java
```

Measured: about 15 minutes and 4.2 GB for sixty days. What it does:

- **Sixty business days ending on today's business date** (New York; on a weekend or holiday the day before): the test data's own days
  are moved, with the documents' own dates (`AS_OF`, `VALUATION_DATE`, `RUN_DATE`, `SOURCE_UPDATE_TIME`), so every page opens on data.
  `--as-of data` keeps the test data's dates; `--as-of 2026-10-30` ends on any date.
- **One table per dataset under `data/delta/demo/<domain>/<kind>/`**, partitioned by business date.
- **Tells the server**: a running server gets the data-load signal for every table and date (`--server URL`, default `DRISHTI_SERVER`
  then `http://localhost:18480`; with sign-in on, a token with the `loads:write` scope in `--token-file` or `DRISHTI_TOKEN`). With no
  server it leaves `data/bi-store/lake-rebuilt.json`, and the next start clears the BI store's columns and rollups. `--no-signal` skips
  both. Running it again later is safe either way.
- **Checks the connectors**: the modules' templates read the demo lake's root, `${DRISHTI_DELTA_ROOT:<data>/delta/demo}`; with the
  default lake every connector says *already reads … (its template)* and nothing is written.

`--lake DIR` builds elsewhere (then it writes, for each connector that reads the demo lake, a small override in `config/connectors/`
naming its template and only `settings.root`; with `DRISHTI_DELTA_ROOT=DIR` set for `lake demo` and the server's
`--lake-root DIR` instead, nothing is written to `config/`),
`--only market_data/,world-economy/` builds some datasets, `--with-real FILE` adds a local real extract to your local lake only (never to
`data/testdata`); every option: `drishti.py lake demo --help`. **Skip it** and the server still starts: the packs' samples answer for
today, and a past date says *No data held for <date>*.

### 2.5 Start the server

**On the demo lakes, with sign-in**: the demo profile, `config/profiles/demo.ini`, the one file that describes the demo; the run
configuration **Drishti: run server (demo)** names the same file, so both start the same server:

```bash
cd $DRISHTI_HOME
python tools/drishti.py --settings <settings folder>/dev.ini start server --demo        # Windows: py -3.13 tools\drishti.py --settings <settings folder>\dev.ini start server --demo
```

`--demo` adds that profile after your settings file and gives the development secrets where none is set; without it, name your own
settings (or an `--env-file` for the secrets). Every key of the profile: [CONFIGURATION.md › Profiles](../admin/CONFIGURATION.md#profiles-configprofilesini). Every option of
the script, where its pid, log and temporary files go and its errors:
[DEPLOYMENT_AND_QA_GUIDE.md › section 7](../DEPLOYMENT_AND_QA_GUIDE.md#7-start-the-server-and-the-console). The plain `java -jar` line,
for a service manager, is in [5.3](#53-running-as-services-systemd): it needs `DRISHTI_HOME`, `DRISHTI_DATA_DIR` and the modules named.

| Setting | Meaning |
|---|---|
| `-Djava.io.tmpdir=<data>/tmp/server` (the script sets it) | Java's temporary folder: DuckDB, RocksDB and CatBoost unpack their native libraries there (DuckDB 60 MB a start), not in `/tmp`, and the server removes stale copies at start. Only the command line moves it (or `JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=…`); without it the server warns in its log and on Admin → Health |
| [`DRISHTI_PACKS`](../admin/CONFIGURATION.md#every-placeholder) (`drishti.packs.enabled`) | the packs to load, comma-separated; a pack's parents load with it and a pack that `includes` others brings them (`market_data` brings `core`); `-name` switches a pack off (`default,-funds`). Unset (`default`): the packs of every module that is on (every shipped pack is on by default); the word `default` may stand in a list (`default,my-pack`) |
| `DRISHTI_STUDIO_SAVE=true` | lets the Build workbench save Sutras (the view layouts); only in authoring environments |
| `DRISHTI_SECURITY_ENABLED=true` | sign-in on: every call needs a token. Off by default |
| [`DRISHTI_TOKEN_SECRET`](../admin/CONFIGURATION.md#every-placeholder) | the secret the server and the console share to sign tokens, at least 32 bytes. The value above is the development secret: never on a shared machine |
| [`DRISHTI_SEED_ADMIN`](../admin/CONFIGURATION.md#every-placeholder), `_USERNAME`, `_PASSWORD` | at the first start with no users, create this administrator (the values above are also the defaults) |
| [`DRISHTI_LIB_PATH`](../admin/CONFIGURATION.md#every-placeholder) | the site's jars: connectors, JDBC drivers (the server's lib folder; default `<home>/lib/ext`, kept on an upgrade; `<home>/lib` itself holds only Drishti's own jar, which an upgrade replaces, and the start refuses more than one Drishti server jar there) |
| [`DRISHTI_EXTERNAL_LIB`](../admin/CONFIGURATION.md#every-placeholder) | the console's extra Python modules (`external_lib/python`) |
| `DRISHTI_DEMO_ENABLED=false` | the demo source (the packs' samples, ticking) off, so every page reads the lakes; on (the default) a sample answers before the lake for an id both hold, and [the reports tutorial, Part F](rupaka/LIVE_REPORTS_AND_BOARDS.md#part-f--live-bi-and-boards)'s live tiles need it |

The script adds `-XX:+UseCompactObjectHeaders` (about 10% less heap). In the foreground the
server logs to the terminal (`--background`: `<data>/logs/server.log`). After a few seconds you should see `Started DrishtiApplication in … seconds` (after a `lake demo` with no
server running, first a line saying the BI store's columns and rollups were cleared). Check from a second terminal (the health address
is open even with sign-in on):

```bash
curl -s localhost:18480/actuator/health
curl -s localhost:18480/api/v1/modules | python3 -c 'import json,sys; print([m["id"] for m in json.load(sys.stdin)["modules"]])'
```

You should see `{"status":"UP","groups":["liveness","readiness"]}`, then the modules loaded (with sign-in on the second call answers
`401 DRS-5010 missing bearer token` until you send a token, [2.8](#28-a-personal-api-token-for-the-command-line)). The server reads every
connector from the modules' templates and **writes no connector file**; a site points one elsewhere with an override
([6.6](#66-connectors-where-a-pack-reads-its-data)).

### 2.6 Start the console

`python tools/drishti.py start console --demo --server http://<this machine's address>:18480` (Windows `py -3.13 tools\drishti.py …`; the run configuration
**Drishti: run console**). With sign-in on, the console needs the server's token secret; `--demo` gives both the same development secrets, an
`--env-file` gives your own:

```bash
# what --demo sets for the console (never on a shared machine)
DRISHTI_TOKEN_SECRET=drishti-dev-only-token-secret-change-me-0123456789
DRISHTI_AUTH_ENABLED=true
DRISHTI_SESSION_SECRET=drishti-dev-only-session-secret-change-me-0123456789
DRISHTI_SECURE_COOKIE=false        # only for plain http on your own machine
```

You should see
`INFO:     Uvicorn running on http://0.0.0.0:17480`, then a line for each of the console's four worker processes
([5.6](#56-the-consoles-worker-processes)). **The two must match**: a console without `DRISHTI_TOKEN_SECRET` against a server with sign-in on
reads nothing (its log says `business date unavailable: DRS-5010 missing bearer token`). Open **http://localhost:17480** and click
**Open the terminal**, or go straight to **http://localhost:17480/t**. The console listens on every interface: from another machine open
`http://<this machine's address>:17480`.

### 2.7 Sign in, change the admin password, first views

With sign-in on you are sent to **Sign in**. The first start with no users created the development administrator
`drishti-dev-admin` / `drishti-dev-admin123`. Sign in, click your name in the top bar (**My account**, `/account`), and under **Change
password** type the current password and a new one twice (at least 10 characters, letters and digits). Until you do, Admin → Users warns
that the development password is in use. Five wrong passwords lock an account for 15 minutes. With sign-in off you act as the development
user *Ash* with every role. In production give your own `DRISHTI_SEED_USERNAME`/`DRISHTI_SEED_PASSWORD` for the first
start, then remove them (as the Docker setup does; `DRISHTI_SEED_ADMIN=false` on an empty store leaves no administrator), and long random secrets ([section 11](#11-security-checklist)).

**Admin** in the top bar opens the administration pages, one tab each (*Users*, *Roles*, *API tokens*, *Who looked at what*, *Audit log*, *Packs*, *Connectors*, *Data bindings*,
*Data loads*, *Lakes*, *Installed items*, *Configuration*, *Modules*, *Engines*, *Cluster*, *Collaboration*, *Embedded views*, *Health*, *Caches*,
*Capacity*, *BI settings* and the others of [ADMIN_GUIDE.md section 29](ADMIN_GUIDE.md#29-the-admin-pages-at-a-glance)). Users and roles: [ADMIN_GUIDE.md](ADMIN_GUIDE.md).

Type `CRV CRV-USD-OIS` in the command line and press Enter: the USD OIS curve, its tenors and its chart. Other pages to try:
`ECON CAN` (an economy), `FX FX-EURUSD`, `FXV FXV-EURUSD`, and `/bi` (the shipped BI reports over the sixty days). On a curve pick the first
of the sixty dates, then **Compare** with the last. `DRS-4001` means the
mnemonic is unknown (is its pack loaded?); `DRS-1001 no source holds …` that the id does not exist. Using the console:
[USER_GUIDE.md](USER_GUIDE.md) and [the tutorials](../tutorials/README.md).

### 2.8 A personal API token for the command line

Scripts, notebooks, Excel and `tools/drishti.py` call the server with a **personal API token**:

- **In the console:** your name → **My account** → **API tokens**: a name, how many days, the scopes it may write with (none: it only
  reads; `loads:write` announces data loads, `bi:write` edits BI items, `packs:admin` manages packs and connectors, …), **Create**. The
  secret (`drk_<id>_<secret>`) is shown **once**.
- **Over the API** (with a session token): `POST /api/v1/me/tokens` with `{"name": "laptop", "days": 30, "scopes": []}` answers `201`
  with the record and its `secret` ([API_REFERENCE.md](API_REFERENCE.md#28-personal-api-tokens)).

Keep it in a file only you can read, never on the command line, and check it:

```bash
umask 077; printf '%s' 'drk_…' > <token file>        # the secret you copied
python3 tools/drishti.py doctor --server http://localhost:18480 --token-file <token file>
python3 tools/drishti.py view get ir-curve/CRV-USD-OIS --server http://localhost:18480 --token-file <token file>
```

You should see, at the end of `doctor`, `GREEN  token  accepted; this token '…' acts as drishti-dev-admin: scopes read, …` and
`doctor: 0 red, 0 yellow`; `view get` prints the view as the token's user sees it (masks apply). `DRISHTI_TOKEN` (the secret) and
`DRISHTI_SERVER` (the base URL) work instead of the two options. A read-only token refuses any change (`403 DRS-5002 API tokens only
read`); a token with a write scope must expire (at most `writeMaxDays`, 90). Revoke it on the same page. Every command:
[CLI_REFERENCE.md](CLI_REFERENCE.md).

### 2.9 Stopping and starting again

`python tools/drishti.py stop all` (Windows `py -3.13 tools\drishti.py stop all`), `Ctrl+C` in a foreground terminal, or the red square in the IDE stops it; start again as
in 2.5 and 2.6 (no rebuild unless the code changed; monitors, alerts, workspaces and settings are kept in the data folder). New demo data: run 2.4 again, with
the server running or not. A stop while a BI refresh runs waits for it (at most 10 seconds) so its result is saved. The start order does not matter ([5.2](#52-first-start-by-hand-and-check-it-works)). Three servers as one
cluster with a console, on this machine: `python tools/drishti.py start cluster` ([Cluster guide 2.1](CLUSTER_GUIDE.md#deploystack-a-ready-made-local-drishtinet-cluster),
[CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).

### 2.10 Where Drishti keeps things

Nothing Drishti writes is hidden (no dot-folders of its own), and everything it writes at run time is under **one data folder**,
`<drishti>/data` unless `drishti.data.dir` (the settings file, `--data-dir`, `DRISHTI_DATA_DIR`) names another. What to back up is in [section 17](#17-backups-and-restore).

| Folder | What is in it |
|---|---|
| `data/testdata/` | the committed test data of the demo lakes (the only committed folder) |
| `data/delta/` | the lakes, each in its own folder: `demo/` (`DRISHTI_DELTA_ROOT` moves it), `<lake>/` any other, a lake's `_drishti-lake/` holds its build log, lock and build records |
| `data/bi-store/` | the BI store: Parquet columns and rollups read from the lakes (`DRISHTI_ITEMS_STORE`) |
| `data/connectors/` | `generated/`: markers of an earlier release, read only. Admin's connector edits and their history are in the Drishti database (`drishti_override`, `drishti_override_log`); the server writes no connector file |
| `data/modules/` | modules installed from a `.dmod` (`installed/`) |
| `data/nodes/` | a cluster node's Drishti\*net folder and data when started with `start server --node` |
| `data/run/`, `data/logs/`, `data/dumps/` | the scripts' pid files, the logs, heap dumps |
| `data/identity/` | users, roles, tokens and the audit log (`drishti.db`, SQLite) |
| `data/fstore/` | the content store: designs, collaboration, audit, embed apps, pack switches, proposals, load history, BI items |
| `data/packs/` | `added.yaml` (packs loaded or switched off at run time), `installed/` (deployed archives), `deploy-history.jsonl` |
| `data/feeds/`, `data/loads/`, `data/governance/`, `data/collab/`, `data/reports/` | the file connector's feeds, data-load history, Sutra proposals, collaboration files, report output |
| `data/cache/`, `data/derived/`, `data/index/` | the connectors' disk caches (id maps, documents, Kafka), the grouped pages, the type-ahead index segments: all rebuilt from the sources |
| `data/tmp/` | `server/drishti-<pid>` and `console/drishti-console-<pid>` (removed on a clean stop); `server` is also the JVM's temporary folder; `maven` (`./mvnw`), `drill` (the release drill) |
| `data/net/` | Drishti\*net, when it is on: `node-id`, `peers.json`, `history/` |
| `data/dataload/`, `data/lakes/`, `data/compute/`, `data/uninstalled/` | the data inbox, lake maintenance's file and history, the compute workers' environments and scratch, uninstalled artifacts |
| `data/qa/`, `data/build/`, `data/drill/` | the QA profile's own data, tool output, the drill's logs |

The repository itself holds code and configuration: `modules/` (each module's packs, connector templates, Sutras, help), `config/` (the
kernel's packs, lakes, module switches, lenses, engines, BI files, the example settings files; `config/connectors/` only for a site's own
overrides), `bin/`, `run-configs/` (the IDE launchers), `docs/`, `tools/`, `external_lib/`.

## 3. Other ways to build and run: Maven, IntelliJ IDEA and PyCharm

### 3.1 With Maven installed on the system

The poms enforce only the Java version (`[25,26)`); the wrapper pins **Maven 3.9.12** (`.mvn/wrapper/maven-wrapper.properties`), so use
3.9.x. The enforcer checks the JVM Maven runs on: set `JAVA_HOME` first.

```bash
mvn -v                                  # "Apache Maven 3.9.…" and "Java version: 25.…"
mvn -q clean package -DskipTests        # build (add -o to work offline once $DRISHTI_LOCAL_MAVEN_REPO is filled)
mvn -q clean verify                     # build, every test and every rule
mvn -q clean package -DskipTests -pl :drishti-app,:drishti-modules -am    # the server jar and the modules (the server needs both)
```

### 3.2 IntelliJ IDEA: open, build, run and debug the server

Opening the project, the run configurations, running and debugging the server: [IDE_GUIDE.md](IDE_GUIDE.md#12-open-the-root-pomxml-in-intellij-idea).

### 3.3 PyCharm: run and debug the console

The console and the tools in PyCharm: [IDE_GUIDE.md](IDE_GUIDE.md#23-pycharm-open-drishtidrishti-console) and [IDE_GUIDE.md section 3.6](IDE_GUIDE.md#36-debug-the-console-pycharm).

### 3.4 Running the tests from the IDEs

[IDE_GUIDE.md › Run the tests from the IDE](IDE_GUIDE.md#38-run-the-tests-from-the-ides).

### 3.5 The QA profile, end to end (no terminal)

The QA profile walked end to end in the IDEs, with no terminal: [IDE_GUIDE.md › The QA profile, end to end](IDE_GUIDE.md#39-the-qa-profile-end-to-end).

## 4. Drishti on Windows

Drishti runs natively on Windows 10 and 11 and Windows Server 2019 or later: no WSL, no Docker, no Hadoop. The Delta and Iceberg connectors read
through Drishti Lake (Java's own file access for local disks, the AWS SDK for S3), so Hadoop's `winutils.exe` is never needed
([the Delta reader](../../plugins/drishti-plugin-lake/README.md#the-reader-drishti-lake),
[the Iceberg reader](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#the-reader-and-caches)). The `windows` CI job builds, tests and starts the
server on `windows-latest`. No `.exe` beyond Java and Python is needed.

### 4.1 Install Java and Python

| Tool | Install with | Check with |
|---|---|---|
| JDK 25 (Temurin or any OpenJDK) | `winget install EclipseAdoptium.Temurin.25.JDK`, or the MSI from adoptium.net | `java -version` |
| Python 3.13 | `winget install Python.Python.3.13`, or python.org (tick *Add python.exe to PATH*) | `python --version` |
| the offline wheel pack | unzip the release's `drishti-wheels-*.zip` into `$DRISHTI_WHEELS`; then `cd "<drishti>\drishti-console"` and `py -3.13 -m pip install --no-index --find-links "$DRISHTI_WHEELS" -r requirements.txt` and again with `-r ..\config\compute\locks\python.lock` | `py -3.13 tools\drishti.py setup --check` |
| git (to build from source) | `winget install Git.Git` | `git --version` |

The Java Drishti runs with need not be the default one: `tools\drishti.py` takes its folder as `--java-home`, or from `DRISHTI_JAVA_HOME`, then `JAVA_HOME`, then `java` on the `PATH`:

```powershell
$env:DRISHTI_JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.1-hotspot'   # your JDK folder
```

### 4.2 Get the server: build it, or copy it

```powershell
# in the platform folder (the source zip, or clone_all.py; see QUICKSTART_DEVELOPERS.md sections 1 and 2)
$env:JAVA_HOME = $env:DRISHTI_JAVA_HOME
py -3.13 build_all.py --release <release> --skip-tests     # the products, then Drishti's jar AND modules
cd drishti
dir lib\*-exec.jar, modules\*.dmod
```

The Delta connector's tests: `.\mvnw.cmd -q verify -pl :drishti-lake-host,plugins/drishti-plugin-lake -am`; the Iceberg ones:
`.\mvnw.cmd -q verify -pl :drishti-lake-host,plugins/drishti-plugin-lake -am` (Docker tests skip). Drishti Lake's own tests run in its repository.

**Or copy** a release built elsewhere (Java bytecode is the same everywhere) into a folder such as `C:\drishti`: what goes in it is listed
in [DEPLOYMENT_AND_QA_GUIDE.md › Get the release](../DEPLOYMENT_AND_QA_GUIDE.md#4-get-the-release) (the jar in `lib\`, `modules\`, `config\`,
`drishti-console\`, `tools\`, `data\testdata\`). `tools\drishti.py` works from the folder it lives in and finds the server jar in
its `lib\` (one jar there; `py -3.13 tools\drishti.py build jar` puts a freshly built one in it).

### 4.3 The demo lakes, the server and the console

```powershell
py -3.13 tools\drishti.py setup                                                 # Java 25, the data folder, dev.ini; checks this Python's libraries (installed by your pip command above)
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake demo --engine java
py -3.13 tools\drishti.py start server --packs market_data --background
py -3.13 tools\drishti.py start console --background
py -3.13 tools\drishti.py status                                                # both running, UP, with their LAN addresses
py -3.13 tools\drishti.py stop all
```

`lake demo` writes the same tables as on Linux, with Drishti's Java loader (no Hadoop, no `.exe`). The one command `tools\drishti.py` is the same on Windows, Linux and macOS
(`py` here, `python` there): `start server` checks that Java is 25, adds
`-XX:+UseCompactObjectHeaders`, and `--demo` sets the demo's settings with its development secrets; `setup` checks
the libraries of the Python you run it with (you install them from the wheel pack with pip) and `start console` runs that Python, never making an environment or installing anything.
Every option ([CLI_REFERENCE.md](CLI_REFERENCE.md#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti)), where the pid, log and
temporary files go, the exit codes and the errors: [DEPLOYMENT_AND_QA_GUIDE.md › section 7](../DEPLOYMENT_AND_QA_GUIDE.md#7-start-the-server-and-the-console).
Admin → Health then lists each lake connector as `UP (engine: native)`. From IntelliJ IDEA
instead of the command: [IDE_GUIDE.md](IDE_GUIDE.md).

**Iceberg tables on Windows** run on the same reader. `py -3.13 tools\drishti.py lake build --format iceberg` loads them, then
`py -3.13 tools\drishti.py start server --iceberg` (settings only: the connectors folder is `config/connectors.examples/iceberg` and the
warehouse `<data>/iceberg`; nothing is copied into `config/`). On Linux and macOS the same is `python tools/drishti.py lake build --format iceberg --lake ./data/iceberg ...`.

### 4.4 What works differently on Windows

| What | Why | Instead |
|---|---|---|
| Local paths | | `C:\lakes\drishti`, `\\fileserver\lakes`, `file:/C:/lakes`, paths with spaces all work; S3 with the connector's `s3.*` settings |
| Replacing a DuckDB file while the server reads it | Windows cannot rename over an open file | load a new file and switch the connector's `path`, or stop the server first |
| `tools\drill.sh`, `tools\bench\*.sh` (internal test tooling) | they need bash | `tools\drishti.py` for starting and stopping the server and console, lakes (`lake demo --engine java`), packs, loads (`data load --store <store>`) and feeds (`drishti.py feed run <feed>`), `tools\cluster roll` for upgrades; the Python tools run as they are; or Git Bash or WSL |
| `docker compose` (`deploy\`) | Linux containers | Docker Desktop runs them; the jar runs natively |
| Python in BI, compute in fork mode | the strict sandbox needs Linux | stays off on Windows, with that reason ([section 15](#15-compute-workers)) |

The Aerospike, Cassandra, PostgreSQL, Kafka, RabbitMQ, ActiveMQ, Redis, MongoDB, S3 and REST connectors are network clients and work
unchanged (`python tools/drishti.py data load --store cassandra` loads the demo data into Cassandra, on Windows too). Windows problems: [21.1](#211-building-and-starting).

## 5. Install for other people: the layout, services and containers

This installs both processes under `/opt/drishti` on a Linux host; adjust the paths to taste. Work through the
[security checklist](#11-security-checklist) before anyone else uses it.

### 5.1 Lay out the installation

```bash
./mvnw -q clean package -DskipTests                       # from a checkout; `python tools/drishti.py build jar` copies the exec jar into lib/
sudo useradd --system --home /opt/drishti drishti
sudo mkdir -p /opt/drishti/data /opt/drishti/sutras /opt/drishti/lib
sudo cp lib/drishti-server-<version>-exec.jar /opt/drishti/lib/   # the one server jar: every tool and the unit find it in <home>/lib
sudo cp -r bin modules config drishti-console docs tools /opt/drishti/
sudo cp LICENSE CHANGELOG.md RELEASE_NOTES.md THIRD-PARTY-NOTICES.md /opt/drishti/   # the help centre shows them
sudo chown -R drishti:drishti /opt/drishti
cd /opt/drishti
(cd drishti-console && sudo python3.13 -m pip install --no-index --find-links /opt/drishti-wheels -r requirements.txt -r ../config/compute/locks/python.lock)   # your two pip commands: the libraries into the machine's Python 3.13, offline; no venv
sudo -u drishti python3.13 tools/drishti.py setup   # checks them
```

```
/opt/drishti/
├── lib/                         the server jar (drishti-server-<version>-exec.jar, replaced on an upgrade); lib/ext: your jars
├── bin/                         a README (every command is tools/drishti.py)
├── tools/                       drishti.py: setup, start, stop, status and the rest of the command line
├── modules/                     the modules: their packs, connector templates, Sutras (DRISHTI_MODULES_HOME)
├── config/
│   ├── packs/                   the kernel's packs; the packs of each module are in modules/
│   ├── connectors/              only your own overrides of a template, when any (DRISHTI_CONNECTORS_DIR)
│   ├── engines/                 one file per compute engine (DRISHTI_ENGINES_DIR)
│   └── bi/                      BI files: reports/, python/, notebooks/ (DRISHTI_ITEMS_DIR); tables and models in config/tables/
├── sutras/                      your own Sutras (drishti.rachana.dirs, default ./sutras)
├── data/                        everything the server writes (DRISHTI_DATA_DIR, section 2.10)
├── docs/                        rendered by the console's help centre
└── drishti-console/
    ├── run_drishti_web.py
    └── config/application.yaml  console settings; overrides in config/application.local.yaml
```

### 5.2 First start by hand, and check it works

```bash
cd /opt/drishti
sudo -u drishti env DRISHTI_PACKS=market_data,world-economy python3 /opt/drishti/tools/drishti.py start server --data-dir /opt/drishti/data
# a second terminal
sudo -u drishti python3 /opt/drishti/tools/drishti.py start console --server http://<this machine's address>:18480
```

On the very first start the server warns `Created development admin 'drishti-dev-admin' with the default password. Change it before any
shared use.` Then:

```bash
curl -s localhost:18480/actuator/health      # {"status":"UP","groups":["liveness","readiness"]}
curl -s localhost:18480/actuator/info        # {"build":{"artifact":"drishti-server",…,"version":"<version>",…}}
curl -s localhost:17480/healthz              # {"status":"UP"}
```

Open `http://localhost:17480`, type `CRV CRV-USD-OIS` and press Enter: the USD OIS curve appears (from the
demo lake of [2.4](#24-build-the-demo-lakes), built into `/opt/drishti/data/delta/demo`). The console's `/healthz` says only that the console answers (liveness); `/readyz` also asks the
server: `{"status":"UP","server":"reachable"}`, or `503` with `"server":"unreachable"`. Point a load balancer's readiness check at
`/readyz` and a restart policy at `/healthz`.

**Start order does not matter, and a restart is noticed.** The console asks each server every `backend.check_seconds` (5), logs
`server http://... unreachable: ...` and `server ... reachable again after 42 s` once each, shows the state on Admin → Health (*Console
watch*) and answers `GET /healthz/backend` (`reachable`, `since`, `lastError`, `version`). While the server is down a page already open
keeps what it shows; the first call that fails shows a bar, *Server not reachable, retrying...*, with **Retry now**, checking every 2 s up
to 30 s; when it is back the bar says *Connected again* and a failed page reloads by itself (never one with unsaved edits: it offers
**Reload**).

### 5.3 Running as services (systemd)

One layout and one pair of units serve every Linux server: the release under `/opt/drishti/releases/<version>` with the `current` link, the
site's files in `/etc/drishti`, the data in `/srv/drishti/data`. The units are `deploy/systemd/prod/drishti-server.service` and
`deploy/systemd/prod/drishti-console.service`, printed in full in
[Production deployment (Linux), section 6](#6-run-as-services-systemd) with the environment files they read; copy them from there. What a
service needs to know:

- **The stop drains first**: on systemd's SIGTERM the server drains itself (`drishti.node.drain.on-stop`; in a cluster its work moves to
  other members, readiness turns `OUT_OF_SERVICE`) and waits until it is safe to stop, at most `DRISHTI_DRAIN_WAIT` seconds, then shuts
  down gracefully (running requests finish, up to 30 s; exit 143 is a normal stop). No token is needed: the server drains itself. A single
  server is safe to stop at once.
- **The heap**: without `-Xmx` the JVM takes a quarter of the machine. Sizing it (the dates kept open) is in
  [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md); budget the machine for `-Xmx` plus about 1 GB, and more for the page cache of mapped files.
- `MALLOC_ARENA_MAX=2`, `-XX:MaxDirectMemorySize=256m` and `-XX:TrimNativeHeapInterval=60000` keep resident memory near `-Xmx` plus 0.4 GB
  over days; `-Djdk.nio.maxCachedBufferSize=262144`, the heap dump, the GC log and native memory tracking are explained in
  [14.3](#143-direct-memory-and-the-diagnostics-of-a-long-run). Every launcher Drishti ships sets them. `ExecStartPre` makes the log and dump
  folders: the JVM does not start when the GC log's folder is missing.

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now drishti-server drishti-console
systemctl status drishti-server --no-pager | head -3      # Active: active (running)
journalctl -u drishti-server -f                            # the log
```

**Readiness means ready**: it is `DOWN` (`503`) while an engine opens its newest business date (the check opens it),
while the node joins a cluster or builds a shard it owns, and `OUT_OF_SERVICE` while it is drained; `/actuator/health/liveness` says
whether the process is up. `python tools/drishti.py node wait-ready` waits for it. Lake maintenance and the lake build run as further units
([section 16](#16-lake-maintenance-and-scheduling)).

### 5.4 Docker Compose

`deploy/docker/compose.yaml` runs the server and the console as two containers, as a non-root user (uid 10001), with health checks. The
server image runs generational ZGC with `-XX:MaxRAMPercentage=75` and the native memory settings of 5.3: leave about 1 GB of the container's
limit above the heap.

```bash
./mvnw -q clean package -DskipTests
docker build -f deploy/docker/server.Dockerfile  -t drishti-server:<version> .   # eclipse-temurin:25-jre; --build-arg BASE_IMAGE=eclipse-temurin:25-jre for Java 25
docker build -f deploy/docker/console.Dockerfile -t drishti-console:<version> .
```

The server image holds the server jar in `lib/` (the install layout: every tool finds the jar in `<home>/lib`), `modules/`,
`lib/server.args` (the generated JVM options) and the configuration it reads (`config/packs`, `lenses`, `ui-kit`, `alerts`, `distributions`, `engines`, `lakes`,
`modules`, `store`), with `DRISHTI_HOME=/opt/drishti`. **In a container the image is immutable** (root-owned; on ECS a read-only root file
system): the site's jars (JDBC drivers, connector plugins) live on the data volume, `DRISHTI_LIB_PATH=/opt/drishti/data/lib`, which every
image and the ECS task definition set; put a driver there, not in `<home>/lib/ext`, and restart. The console image holds the console, `docs/`, `config/packs/` and the licence and release
files, so the help centre works offline. The compose file refuses to start without two secrets and the first administrator; it has no
default password and never creates the development admin. Put them in `deploy/.env` (never commit it), `chmod 600`:

```bash
cat > deploy/.env <<EOF
DRISHTI_TOKEN_SECRET=$(openssl rand -hex 32)
DRISHTI_SESSION_SECRET=$(openssl rand -hex 32)
DRISHTI_ADMIN_USER=your-name
DRISHTI_ADMIN_PASSWORD=$(openssl rand -base64 18)
DRISHTI_PACKS=market_data,world-economy
EOF
chmod 600 deploy/.env
docker compose --env-file deploy/.env -f deploy/docker/compose.yaml up -d
docker compose --env-file deploy/.env -f deploy/docker/compose.yaml ps
```

You should see both services `running`, and after about 30 seconds `(healthy)`. A missing value stops it with `required variable
DRISHTI_TOKEN_SECRET is missing a value`. `openssl rand -hex 32` (64 characters) satisfies both minimums. Sign in at
`http://localhost:17480` as `DRISHTI_ADMIN_USER` (at least 10 characters, a letter and a digit) and create the others in Admin → Users. For a
quick try on your own machine, `docker compose -f deploy/docker/compose.yaml up -d --build` with the four variables exported does the same
(`down` stops it).

What `compose.yaml` sets: sign-in on (`DRISHTI_SECURITY_ENABLED`, `DRISHTI_AUTH_ENABLED`), the shared secrets, the seeded administrator,
`DRISHTI_METRICS_TOKEN` (empty: only an admin token reads `/actuator`), the server on `127.0.0.1:18480` only, `DRISHTI_PACKS`, the
volumes `../sutras` → `/opt/drishti/sutras` (read-only), `../data/feeds` → `/opt/drishti/data/feeds` (read-only) and the named volume
`drishti-identity` → `/opt/drishti/data/identity`, and the console's `DRISHTI_SERVER=http://server:18480`. Before you rely on it, add:

1. **A volume for governance** (Sutra proposals and their history), else they are lost when the container is recreated:
   `- drishti-governance:/opt/drishti/data/governance` (and `drishti-governance: {}` under `volumes:`); likewise the content store
   (`data/fstore`).
2. **The lake**: mount it read-only at the demo lake's root, `- /srv/lake:/opt/drishti/data/delta/demo:ro`, or set `DRISHTI_DELTA_ROOT` to an
   `s3a://` location ([7.2](#72-local-disk-or-object-storage)). Without it the lake views say *No data available*.
3. **The Kafka disk cache**, with a stream connector: a volume on `/opt/drishti/data/cache` sized above `DRISHTI_STREAM_CACHE_GB`.
4. **TLS**: the console's cookies are `Secure`, sent only over HTTPS (and to `http://localhost`): put a proxy in front
   ([11.3](#113-tls-and-the-reverse-proxy)). For a plain-HTTP test from another machine add `DRISHTI_SECURE_COOKIE: "false"` and remove it after.
5. **Port 18480**: in production remove the `127.0.0.1:18480:18480` line; only the console reaches the server, over the compose network.
6. **The demo source**: `DRISHTI_DEMO_ENABLED: "false"` once your packs read your own stores.

### 5.5 Kubernetes, ECS and mounted packs

The image ships the packs it was built with. Provide yours without rebuilding by mounting a folder as the **installed** packs folder
(searched before the shipped ones) and deploying into it on the host ([8.4](#84-deploy-by-copying)):

```yaml
# compose.yaml (service drishti-server)
environment:
  DRISHTI_PACKS: market_data,my-pack
volumes:
  - /srv/drishti/packs:/opt/drishti/data/packs/installed:ro      # filled by `pack deploy --to /srv/drishti/packs`
  - /srv/lake:/opt/drishti/data/delta/demo:ro
```

The server watches the folder and loads a copied pack by itself (`:ro` is fine: it only reads); `docker compose restart server` is needed
only to put it in `DRISHTI_PACKS` for every start. On **Kubernetes** an init container copies the checked bundle in:

```yaml
spec:
  volumes:
    - { name: packs, emptyDir: {} }
  initContainers:
    - name: packs
      image: registry.example.com/drishti-packs:1.0.1        # FROM busybox; COPY my-pack-1.0.1.tar.gz* /bundles/
      command: ["sh", "-c", "cd /bundles && sha256sum -c my-pack-1.0.1.tar.gz.sha256 && tar -xzf my-pack-1.0.1.tar.gz -C /packs"]
      volumeMounts: [{ name: packs, mountPath: /packs }]
  containers:
    - name: drishti-server
      env: [{ name: DRISHTI_PACKS, value: "market_data,world-economy" }, { name: DRISHTI_PACKS_DIR, value: "/packs" }]
      volumeMounts: [{ name: packs, mountPath: /packs, readOnly: true }]
```

A damaged artifact makes the pod fail to start; rolling back is rolling the pod spec back to the previous bundle tag. `DRISHTI_*` settings go
in a ConfigMap or Secret; a lake is a read-only PersistentVolume or `s3a://`. Use `/healthz` for the console's liveness probe and `/readyz`
for its readiness probe, and the server's liveness (never readiness) for a restart check. Amazon ECS with EFS and S3:
[CLUSTER_GUIDE.md](CLUSTER_GUIDE.md).

### 5.6 The console's worker processes

The console runs **4 worker processes** on its port (`server.workers`, `DRISHTI_CONSOLE_WORKERS`): one Python process uses one core and serves
about 40 pages a second, so several share the load (4 workers: entity pages p50 53 ms at 10 users). Nothing a request needs lives in one
process only: a live page's later calls are passed to the worker that holds its stream, over a loopback port each worker opens (with a key
the launcher makes). `DRISHTI_CONSOLE_WORKERS=1` runs a single process (a small machine, a debugger); give more on a machine with cores and
many users. A stop closes open live streams after `server.shutdown_seconds` (5); pages say *Disconnected* and reconnect by themselves.
Consoles on several hosts relay to each other (`DRISHTI_CONSOLE_RELAY_ACROSS_HOSTS=true`, one `DRISHTI_CONSOLE_RELAY_KEY`, ports 17490 to
17493 open between them), so a load balancer needs no sticky sessions ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).

### 5.6a Sizing the console's connections to the server

The console keeps a pool of connections to the server (`backend.pool_size`, default 512). The pool belongs to each console **process** and each server: the console runs `server.workers` processes (4 by default, [5.6](#56-the-consoles-worker-processes)), each with its own pool. Ordinary page calls take one only for the moment of the call. A live view keeps one open for as long as it is open:

- one per open browser, for alerts;
- one per followed visual of each open live report, and one per live report for its tick;
- one while a run card or the Runs tab is open;
- one per live view, monitor or live pivot.

A browser holds at most 32 live subscriptions (`live.max_subscriptions`). Size the pool to the people you expect at the busiest time. People spread over the processes, not always evenly, so size each process with a margin and do not divide exactly by the number of processes:

`pool_size` at least **people × (1 + the live visuals each has open) + 16**

For example, 30 people with 6 live visuals each need 30 × 7 + 16 = 226, so the default holds. Above 512, set a larger `backend.pool_size`. Every stream also takes one file descriptor in its console process towards the server, and every browser connection one more, so the open-files limit, which is also per process, must be at least 4096 (section 11.1, item 0).

**On Windows**, a console with several processes (`server.workers` above 1; the default is 4) can watch about 512 sockets per process (a limit built into Python's `select`), browser connections included. Plan for at most about 250 live pages per process. Set `backend.pool_size` to 200, or run one process (`server.workers: 1`).

At the limit every page, sign-in included, waits for a connection up to `backend.timeout_seconds` (15 seconds by default; some pages give up sooner) and then fails with `DRS-1004`. Nothing is lost, and it clears when tabs are closed.

### 5.7 The console as its own deployable

The console (`drishti-console`, Python) is a program of its own: it holds its templates, its static files and its own configuration, and it reaches the
server **only by the server's published API** (`/api/v1`, `/public`). It reads no folder of the server (its config, lakes, identity database,
modules or data folder), so it runs on a **separate host** that holds nothing of the server, or as **several instances behind a load balancer**. A guard test
(`drishti-console/tests/test_console_boundary_guard.py`) keeps it so.

**What a console host needs**

| Need | What |
|---|---|
| Python | 3.13 you prepared yourself (Drishti installs nothing); the libraries of `drishti-console/requirements.txt`, from the wheel pack (§2.3) |
| Files | the `drishti-console/` folder, and the `docs/` folder beside it (the pages Help renders); the binary package carries both, and `python tools/drishti.py start console` runs from it |
| Settings | the console's own: `backend.url` (`DRISHTI_SERVER`), or `backend.urls` for a cluster (`DRISHTI_SERVERS`), `server.port`, `server.workers`, `auth.token_secret` (the server's `drishti.security.secret`), `DRISHTI_SESSION_SECRET`; a site file `config/application.local.yaml` for the rest ([CONFIGURATION.md](../admin/CONFIGURATION.md)) |
| State | its own folder `<data dir>/console` (the server list it learned, user stamps, the hosted module parts it fetched) and its temp folder; both can be lost, nothing is kept there that the server does not hold |
| Start | `python3.13 tools/drishti.py start console --server https://drishti-a:18480` (or `drishti-console/run_drishti_web.py`) |

**Start-up handshake.** Before the console opens its port it asks the server's API version (`GET /api/v1/version`). A server outside the console's
supported range stops the start with one line (`[FAIL] the server at … speaks API 2.0, newer than this console supports …`); a server that is not up yet
is not a refusal (start order does not matter). See [API_REFERENCE.md](API_REFERENCE.md#1-conventions), *The API's version*. Upgrade the servers and the
consoles of one release together; a console may be older or newer by minor versions inside its range.

**Several instances.** Nothing a request needs lives in one process only (nothing per person in the process: the session is a signed cookie the server
verifies, every per-person cache is rebuilt from the server and dropped when the server's stamp changes). So any instance may take any request:

- the same `DRISHTI_SESSION_SECRET`, `auth.token_secret` and `DRISHTI_CONSOLE_RELAY_KEY` on every instance (from the secret store);
- **sticky sessions are not needed** when the instances relay to each other: `DRISHTI_CONSOLE_RELAY_ACROSS_HOSTS=true`, ports 17490 to 17493 open between
  the console hosts only (a live page's stream is held by one worker; its later calls are passed on, [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#74-no-sticky-sessions-the-console-relay));
- **without the relay across hosts, the balancer must be sticky** (by source address or a cookie of its own) for the live pages and the pack wizard's job calls
  only; every other page needs no stickiness;
- the balancer probes `GET /readyz` (`200` when the server is reachable and speaks a compatible API, else `503`) and `GET /healthz`.

## 6. Configure

Every setting of every kind, with its type, default, environment variable, meaning and whether a change needs a restart, is in one
document: [CONFIGURATION.md](../admin/CONFIGURATION.md) (also Help → Configuration in the console). This section says where settings come
from and how to change them safely.

### 6.1 Where settings come from

**The server** reads `application.yaml` inside the jar, then the compute engines' files (`config/engines/<engine>.yaml`, the jar's copy then
yours), then `<drishti.home>/application.local.yaml`, then the packs overlay `<data>/packs/added.yaml` (written by the server; do not edit it). A
value written `${NAME:default}` is the variable `NAME` if set, else the default ([CONFIGURATION.md](../admin/CONFIGURATION.md#placeholders-namedefault)).
Environment variables and `--key=value` arguments win over every file. **The settings files** (`-Ddrishti.settings.file=/abs/a.ini[,/abs/b.ini]`,
`tools/drishti.py --settings`) become system properties at the very start, so they beat the environment and the YAML, and an explicit
`-D` or argument beats them; their format, sections and examples are in
[DEPLOYMENT_AND_QA_GUIDE.md › The settings file](../DEPLOYMENT_AND_QA_GUIDE.md#51-the-settings-file) and
[CONFIGURATION.md](../admin/CONFIGURATION.md#the-settings-file--ddrishtisettingsfile). Variables are read at start: change one and restart. Any setting
without a variable of its own can be set from the environment with Spring's relaxed names (upper case; dots and dashes become underscores;
dashes inside a word dropped):

```bash
DRISHTI_LIVE_MAXSTREAMS=40000                 # drishti.live.max-streams
DRISHTI_SOURCES_FETCHTIMEOUT=3s               # drishti.sources.fetch-timeout
SERVER_ADDRESS=127.0.0.1                      # bind the server to loopback only
LOGGING_LEVEL_COM_ASH_DRISHTI=DEBUG           # log level for Drishti's own classes
```

A site file of your own, read **in addition** to the bundled defaults:

| You want | Command |
|---|---|
| one site file | `java -jar … --spring.config.additional-location=file:/etc/drishti/site.yaml` (or `SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/drishti/site.yaml`) |
| several, later ones win | `--spring.config.additional-location=file:/etc/drishti/site.yaml,file:/etc/drishti/secrets.yaml` |
| a folder of files | `--spring.config.additional-location=file:/etc/drishti/conf.d/` (end it with `/`) |
| a profile of your own | `--spring.profiles.active=prod --spring.config.additional-location=file:/etc/drishti/` reads `/etc/drishti/application-prod.yaml` too |
| **replace** the defaults (rare) | `--spring.config.location=classpath:/application.yaml,file:/etc/drishti/site.yaml` (keep the bundled file in the list) |

**Never** write `--spring.config.location=file:/etc/drishti/site.yaml` alone: it drops every Drishti default (the server came up on Spring's
port 8080). Do not set one key in both `application.local.yaml` and an added file. A site file holds only what you change:

```yaml
# /etc/drishti/site.yaml
server:
  port: 18481
drishti:
  packs:
    enabled: market_data,world-economy
  rachana:
    studio-save: true
```

Connectors are not configured here: each comes from its module's template, and a site changes one with an override file or a
`[connector.<name>]` section of the settings file ([6.6](#66-connectors-where-a-pack-reads-its-data)).

**The console** reads `drishti-console/config/application.yaml`, then `drishti-console/config/application.local.yaml` (git-ignored), then
the `console.` keys of the settings files given with `--settings` (`[console.backend]` `url=` is its `backend.url`; it reads no other
key of them, so the server's and the console's settings share one file), then the environment, then arguments; later wins:

```bash
# 1. a local file: the same keys as application.yaml, only what you change
cat > drishti-console/config/application.local.yaml <<'YAML'
server:
  port: 17481
backend:
  url: http://127.0.0.1:18481
YAML
# 2. environment variables: DRISHTI_CONSOLE__<SECTION>__<KEY>, or the named variables the YAML uses
DRISHTI_CONSOLE__BACKEND__URL=http://127.0.0.1:18481 DRISHTI_CONSOLE_PORT=17481 python3 drishti-console/run_drishti_web.py
# 3. arguments: --key.subkey=value
python3 drishti-console/run_drishti_web.py --server.port=17481 --backend.url=http://127.0.0.1:18481
```

To keep several configurations, keep several local files and copy the one you want into place, or set the environment per shell.

**The settings an operator sets first** (each in [CONFIGURATION.md](../admin/CONFIGURATION.md)): on the server `DRISHTI_PORT`,
`DRISHTI_SECURITY_ENABLED`, `DRISHTI_TOKEN_SECRET`, `DRISHTI_OIDC_*`, `DRISHTI_PACKS`, `DRISHTI_DATA_DIR`, `DRISHTI_DELTA_ROOT`,
`DRISHTI_DEMO_ENABLED`, `DRISHTI_CALENDAR` (the holiday calendar of the default business date: `USNY`, `GBLO`, `EUTA`, `JPTO`, `CATO`, or
joint such as `USNY+GBLO`), `DRISHTI_STUDIO_SAVE`, `DRISHTI_SUTRA_REVIEW`, `DRISHTI_SUTRA_FOUR_EYES`, `DRISHTI_SEED_*`,
`DRISHTI_IDENTITY_DB_URL` (SQLite by default, or `jdbc:postgresql://...`), `DRISHTI_METRICS_TOKEN`; on the console `DRISHTI_CONSOLE_HOST`
(every interface by default; `127.0.0.1` behind a proxy on the same host), `DRISHTI_CONSOLE_PORT`, `DRISHTI_SERVER`,
`DRISHTI_AUTH_ENABLED`, `DRISHTI_SESSION_SECRET`, `DRISHTI_TOKEN_SECRET`, `DRISHTI_SECURE_COOKIE`, `DRISHTI_OIDC_*`.

### 6.2 Admin → Configuration: the configuration editor

**Admin → Configuration** (`/admin/configuration`, administrators) is every setting of CONFIGURATION.md in three tiers, a tab each:
**Everyday** (what a business lead changes: the lenses offered, the console's feature switches),
**Admin** (security, connectors, lakes, engines, retention, paths, branding) and **Expert** (pools, caches, buffers, timeouts, threads,
sharding, native code, admission). Each row shows the key and its variable, its meaning, its area, whether a change needs a restart, the
**value in effect** on this server (or console) and **where it came from** (`default`, `file`, `override`, `env`, `argument`), its default and its tier.
The search box takes a key, a variable or words of a meaning. Secrets are never shown (`••••`) and cannot be changed here.

**A change is a proposal, never a live write.** *Propose a change* asks for the value and a reason; the proposal waits under *Waiting for
approval*, its proposer may *Withdraw* it, and only a **second administrator** may *Approve* or *Reject* it (one change waiting per key). On
approval the change is a **row of the database** (`drishti_override`, scope `setting`, the table the connector edits use): no file is written,
neither the server's nor the console's `application.local.yaml`. The value in effect is the file's value replaced by the row in memory
(below the environment variables and `--arguments`, which still win; [CONFIGURATION.md, Precedence](../admin/CONFIGURATION.md#precedence)),
and the *In effect* column says `override` for it. A setting that needs a restart takes effect at the next start; the rows are shared by every
node of a Drishti*net cluster with the switches. **Reset** proposes withdrawing a setting's row (the file's value in force again) and **Earlier
values** proposes putting an earlier value back (every value an approval or a reset made is kept, the newest 50 per setting, `drishti.overrides.keep`);
both are proposals like any change: they are asked for with a reason, apply only when a second administrator approves them (never the one who asked) and are audited. Every step is audited. Settings of other files (connectors, packs, editions, the cluster folder, the content store) say *in its
file*: they are changed on their own screens. The API is `/api/v1/admin/settings/proposals` ([API_REFERENCE.md](API_REFERENCE.md)).

**The Admin screens' forms** are drawn by one form component, so they behave alike: a field's problem is said in words under it and nothing
is sent until it is fixed; a date is the business-date picker; a box left unticked is saved as **off**; in the connector editor a credential
is masked and must be a `${ENV_VAR}` or `file:` reference. The server checks every change again: who may do what is decided there.

### 6.3 Choosing packs

`DRISHTI_PACKS` is a comma-separated list of pack names (the pack folders of `modules/<module>/packs/`). Unset, it is every shipped pack (thirteen). Enabling a pack enables the packs it `extends`.
The example packs (`finance`, `compute-demo` and others) are
under `examples/packs/`: `DRISHTI_PACKS_EXTRA_DIRS=examples/packs` lets you name one. Packs new users get until an administrator changes
them: `DRISHTI_DEFAULT_PACKS` (empty: every installed pack).

**Changing packs while the server runs.** The packs folder is watched (`DRISHTI_PACKS_WATCH`, default `auto`): copy a pack folder in and it is
checked and loaded; edit a `pack.yaml`, `about.yaml` or Sutra and it is checked and swapped in; delete a folder and the pack is unloaded; none
of it restarts the server. Copy a pack in under a dot name and rename it when the copy is done, so a half-copied pack is never looked at.
Admin → Packs **Load** and **Unload**, archive deploys and registry installs take the same path. Everything a pack contributes (kinds,
mnemonics, Sutras, roles, the link graph, search columns and pivots, formats, semantic hints, About pages, kind routes, demo sample folders) is
built first and swapped in together or not at all. A bad edit keeps the last good version running and shows on Admin → Packs and Health
(DEGRADED); a refused pack is retried by itself ([13.8](#138-retries-what-failed-is-tried-again-by-itself)).

**Sample packs.** `news-and-markets` is marked `sample: true`. Once your own packs exist set
`DRISHTI_PACKS_SAMPLES=developers` (only authors and administrators see them) or `hidden` (unloaded, connectors stopped), or press **Hide
samples from business users** in Admin → Packs (saved in `data/packs/samples-mode`, which overrides the variable).

### 6.4 What changes live, and what needs a restart

Drishti is meant to run for months. Anything you can write as a file or set on an Admin page is noticed while the server runs:

| Artifact | Where | How a change is noticed | On a bad edit |
|---|---|---|---|
| **Packs** and what they contribute | `config/packs/`, `data/packs/installed/` | the folder is watched (`drishti.packs.watch`, poll every 5 s), debounced | the last good version keeps running; the problem on the pack's row and Health, audited (`pack-problem`); retried |
| **Sutras** (`*.sutra.yaml`) | pack `sutras/`, the site's Sutra folders | watched, within about a second | that Sutra's previous version stays; listed at `/api/v1/sutras/problems` and on Health |
| **Connector files** | `config/connectors/` | watched (`drishti.sources.connectors-watch`, poll 5 s); only that connector restarts | the last good configuration keeps running; the file is listed |
| **AI provider and MCP server files** (server and console) | `config/ai/`, `config/mcp/` | watched (`drishti.ai.watch`, `drishti.mcp.watch`; the console looks every `ai.poll_seconds`) | listed with its reason in `GET /api/v1/admin/ai`; the others load; retried |
| **BI files** | `config/rupaka/`, `config/tables/` | watched (`drishti.items.watch`: `auto`, `poll`, `off`; every 5 s) | the last good version stays; listed in Admin → BI settings and Health (`bi`) |
| **Engine files** | `config/engines/` | watched ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)) | refused with the reason |
| **Admin switches**: packs on/off, sample mode, roles and users, tokens, embedded applications, collaboration settings | the identity database and `data/` | at once | refused at save |
| **Data loads** (expectations, who is told) | the pack's `loads:` and the Data loads page's overrides | read at each use | refused at save |
| **Console catalogues**: the help library, workspace templates | the console's `config/` | rebuilt when a pack's version or `help.yaml` changes; else read per request | reported on that page |

On a shared network folder where file events do not arrive, use `poll`. What does **not** change live: `application.yaml` and the
environment of either process (ports, TLS, the token secret, OIDC, the identity database, `drishti.packs.enabled`, security and limits); a
pack named in `drishti.packs.enabled` (it cannot be unloaded from Admin, and deleting its folder stops the next start); `${NAME}` values
inside connector files (the file is live, the variable is read at start); new plugin jars in the lib folder (`drishti.lib.path`); chat bridge URLs
and secrets and embedded applications declared in configuration; Python and Java code.

### 6.5 Engines, modules and editions

- **Compute engines** (the pivot engine, the capacity, indicators and Python engines, the in-memory lake, the data inbox, Flight, OpenBLAS) are
  switched on or off per server in **Admin → Engines** (an entry of the switch ledger); the engine's file holds its settings:
  [ADMIN_GUIDE.md](ADMIN_GUIDE.md), the ledger itself in [SWITCHES.md](../architecture/SWITCHES.md).
- **Modules.** Drishti runs as a core plus modules; four ship in `modules/`: **market_data**, **reference_data**,
  **external_data** (the world-economy, public-sector, us-equities and funds packs: [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md))
  and **news_and_events**. A module is
  on when its jar is in the server, it is licensed (`config/access/licence.yaml`; none: the development licence, every module) and enabled
  (Admin → Modules or `POST /api/v1/admin/modules` record it in the switch ledger for the whole cluster, above the default in
  `config/modules/<module>.yaml`, which the server never writes; `drishti.modules.<module>.enabled` or `DRISHTI_MODULES_<MODULE>_ENABLED` given at launch
  wins), and every module it needs is on. A module's lenses, functions and packs follow the switch at once; its code loads or leaves at the next start, and
  `GET /api/v1/admin/modules` says `restartNeeded: true` until then ([SWITCHES.md](../architecture/SWITCHES.md)). A module that is
  off is gone on the server and in the console: its API answers `404 DRS-1025`, its engines show *not installed*, its packs, connectors, BI
  folders (`config/rupaka/reports/<module>/`, `config/tables/<module>/`), lenses, help, pages, menus, words and static files are not offered. A single
  function (command word) is turned off for everyone (`404 DRS-1026`). Check and switch:

  ```bash
  curl -s -H "Authorization: Bearer $TOKEN" http://localhost:18480/api/v1/admin/modules | jq '.modules[] | {id, on, reason, loaded}'
  curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' http://localhost:18480/api/v1/admin/modules \
    -d '{"module": "news_and_events", "enabled": false, "reason": "a site without news"}'
  DRISHTI_MODULES_NEWS_AND_EVENTS_ENABLED=false java -jar lib/drishti-server-*-exec.jar     # off for one run
  ```

- **A module that fails at run time.** The server watches the calls it makes into a module's code (its routes, kinds, functions, extensions,
  vocabulary and AI tools). An exception is the module's own business and never counts; an error of the Java runtime does (a class that does
  not link, a stack overflow, out of memory). `drishti.modules.guard.faults` of them (default 3) within `drishti.modules.guard.window`
  (60 s) take that surface of the module out: its routes answer `503 DRS-1050` with the time of the next trial, **Health** shows the module
  DEGRADED (some surface out) or DOWN (every surface), and **Admin → Modules** shows a red cell and a problem of kind `failed`. Every other
  module and the server's readiness are untouched. The module comes back by itself: after `drishti.modules.guard.cool-down` (5 min) one
  call is tried, and if it ends without an error the surface answers again. To bring it back at once, shut the module down and start it
  from its lifecycle (`POST /api/v1/admin/modules/<name>/lifecycle/shutdown`, then `/start`) or restart the server. A switch-off works as
  always: the module is off from the next start, and the failed state is not kept across a restart.
- **Distributions and lenses.** `drishti.distribution: finance` (`DRISHTI_DISTRIBUTION=finance`, or `--distribution finance`) on every server
  of a cluster, then a restart, runs Drishti Finance: its packs only (others `DRS-1017`), its commands (others `DRS-4023`), menus, help,
  Admin pages and brand; check with `curl -s http://<server>/public/about` (`"edition": {"name": "drishti.finance", ...}`). A lens is a
  workspace each person opens for their own session; it arranges and hides nothing: [ADMIN_GUIDE.md](ADMIN_GUIDE.md).

#### Engine JARs: where they live, upgrade and rollback

The release carries **three engine JARs** in its engine lib folder, `releases/<version>/lib/engines`
(`<home>/lib/engines` on a single machine; `drishti.engine-lib.path`), the three platform engines of Drishti Engines: `capacity`, `indicators` and `python`. A module that
brings engines of its own installs them beside these (see that application's guide); two JARs for one engine block it (`ENG-1006`). A release carries the
set it was tested with, so installing a release installs its engines. Each engine has its own `config/engines/<engine>.yaml` and switch (Admin → Engines);
`python` follows `compute.enabled` (off as shipped). **Upgrade**: the release switch of [section 18](#18-upgrades-and-rollback) moves the engine JARs with
the release; an engine JAR is read at start only, so a node picks up a new one at its next start. **Rollback**: switch the release link back (the
previous release's JARs come with it). A JAR copied into `lib/ext` is not loaded; Admin → Health says where it belongs. Check an
installation: Admin → Engines shows each engine's JAR, state and card.

- **Answers cache.** The host keeps one answer cache for every engine: Admin → Caches, `engines.answers`, sized by
  `drishti.engine-lib.answers-mb` (the heap tier; empty, as shipped: the larger of 40 MB and 5 % of the heap) and `drishti.engine-lib.answers-mapped-mb` (the files
  larger answers are read from in place; empty, as shipped: 13 times the heap tier, at most a quarter of what the data folder's disk has free at the start, never under
  1024 MB). Raise `answers-mb` when the prepared dates times the groups of viewers with row limits grow: each keeps an index of its own. That page shows the bytes held
  against the limit, where both limits come from (`limits`, also in the start log), the files (`mappedBytes` against `mappedLimitBytes`) and, for each engine,
  `oversized`: answers too heavy to keep, computed again at every ask. An answer is kept under the stamp of the data it read, so a load makes the next ask compute
  again and nothing stale is served; its hits, misses and bytes are on that page ([ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md)).
- **Python worker processes have one cap.** `drishti.python-workers-max` (64; 0: none) covers every compute pool, every hosted engine and the pivot
  functions: a set that does not fit is cut down to what is left, and one with nothing left is off in words (`ENG-7001`, naming the setting).
- **An engine's ask runs on a thread of its own instance** and the caller leaves at its deadline (`ENG-5011`); `limits.stuck-requests` (default 2)
  asks that did not stop after cancel and interrupt quarantine the engine (`ENG-5026`); a full ask pool is `ENG-5001`. Admin → Engines shows the state.

### 6.6 Connectors: where a pack reads its data

A pack does not carry connection settings: it **names** the connectors it reads through (`connectors:` in `pack.yaml`) and says which answers
each kind (`routes:`). A **connector** is a **template** shipped by a module (a file of a source module's `connectors/` folder, such as
`modules/<module>/connectors/`, or an entry of a pack's `connectors:` section: the plugin, a Delta lake, JSON Lines files, a database…,
and its settings), read where it is, with a site's **override** over it when there is one: a
file in `config/connectors/` (`DRISHTI_CONNECTORS_DIR`) named after the connector that holds only the keys it changes, or a
`[connector.<name>]` section of the settings file. The reference, with an
example for every store, is [DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors).

```
pack.yaml (market_data)           the template market-store (the pack's connectors:)   the system behind it
kinds: [ir-curve, ...]            plugin: delta, lake: demo, its settings
connectors: {market-store: ...}   ──►  config/connectors/market-store.yaml (optional):    a Delta lake, a database,
routes: {ir-curve: market-store}        template: market-store, settings: {root: /srv/lakes/market}   a Kafka topic, ...
```

- **Nobody but you writes a file.** The server reads the templates where they are and writes no connector file at start, reload or
  deploy: `config/connectors/` stays empty until a site needs an override. An override inherits every key of its template and changes
  only those it names (a key set to `null` removes the inherited one). A connector is never set by a property: `enabled: false` in
  an override file (`config/connectors/market-store.yaml`) switches a template's connector off.
- **Changing it, live.** Edit the file, use **Admin → Connectors** or the terminal; the server applies it to that connector only (reads in
  flight get `connectors-drain`, 3 s; a new file starts a connector, a deleted one stops it). What you save in Admin is kept in the database over your file (the server
  never writes a connector file), every earlier text with it, and can be restored from the page. A variable a file refers to still needs a restart.

  ```bash
  python3 tools/drishti.py connector get market-store --yaml > market-store.yaml        # edit root: ...
  python3 tools/drishti.py connector apply market-store.yaml --test-first              # test, then save and apply (If-Match: fails if someone changed it meanwhile)
  python3 tools/drishti.py connector history market-store
  ```

- **Admin → Connectors** (`/admin/connectors`) lists every connector with origin, plugin, kinds, status, who uses it and when it changed.
  **New connector** and **Edit** open a form from the plugin's declared settings, a YAML tab, **Test connection** (a throwaway instance lists
  per kind the newest dates and how many entities the source holds; nothing that runs changes) and **History**. Save writes atomically and
  refuses a stale edit (*changed since you read it*). Several packs may share a connector: the page **asks before you disable or delete** one
  packs use (`DRS-5032` over the API until `confirm=true`); a templated connector is never deleted (it would come back): **Reset to pack default**
  or disable it. **Admin → Packs → Data source** is a read-only view of one pack's connectors with **Edit** and **Create** links.

- **A bad file** (bad YAML, an unknown top-level key, a `name:` that differs from the file name, a credential in clear, an unset `${VARIABLE}`
  without a default, a plugin not installed) stops neither the server nor the connector: the last good configuration keeps running, and the
  problem is in the log, in Admin → Health (`connectors.badFiles`) and on the Connectors page.
- **A connector the pack names but nobody defined**: the pack loads, its kinds answer `DRS-1011`, Health shows `connectorsNotConfigured`, and
  Data source marks it **not configured** with a **Create** link pre-filled from the template. `drishti.py server packs datasource get <pack>`
  shows the same and exits 1 while one is missing.
- **Credentials**: a setting whose name says it is one (`password`, `secret`, `token`, `api-key`, `access-key`, `private-key`, `credential`)
  can only be `${LAKE_PASSWORD}` or `file:/run/secrets/lake-password`; a plain value or a password inside a URL is refused (`DRS-5031`). The
  folder holds no secret, so it can live in version control.
- **Connector layers**: the server reads each connector as its template (a pack's or a module's, read where it is) with the site's
  override over it (`config/connectors/<name>.yaml`, only the changed keys) and writes no connector file at start, reload or deploy. A
  file an earlier release generated and nobody edited is superseded and listed in Health as *safe to delete*; an edited one is an override
  ([DATA_GUIDE.md section 9](DATA_GUIDE.md#connector-layers)).
- **Archives carry names and templates only**: a pack archive never carries a site's settings; its deploy preview lists the connectors the site
  lacks and a **Create connectors** step writes them from the templates ([9.1](#91-deploy-an-archive)).

## 7. Data stores, lakes and feeds

The packs read one store per data domain (`reference`, `market`, `macro`, `news` and so on: the folders of `config/lakes/demo.yaml`). Delta Lake is the
default. Drishti is not an ingestion engine: in production **your own ETL** loads the lake, the files or the database, and its last step tells
Drishti the batch landed ([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)); the tools below are for staging, small setups
and large one-off loads.

### 7.1 The lakes' folders

Every lake has its own folder under `<data>/delta`: the demo lake `data/delta/demo` (`config/lakes/demo.yaml`), a lake the data inbox creates
for a load that names it `data/delta/<lake>` (`newslake`, `worldlake`, `regulators`, `capitalmarket`, `referencelake`). A lake file may name any other root. The layout is
`<root>/<domain>/<kind>/business_date=YYYY-MM-DD/`. Load your own data with your ETL, or `drishti.py lake build` for a large JSON export
([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [16.4](#164-sizing-a-large-load)).
`python3 tools/drishti.py lake status --lake data/delta/demo` lists a lake's tables; Admin → Lakes shows them.

A lake shipped tables a site's own connector reads that `config/lakes/demo.yaml` has no entry for get that one entry added at the start (in
the file's style, every other line kept byte for byte, the log naming the file): `git diff config/lakes` shows what a site's start added.

### 7.2 Local disk or object storage

A Delta connector's `root` without a scheme is a local folder; `s3a://bucket/lake` is Amazon S3 or any S3-compatible store (MinIO, Ceph),
read with only the AWS SDK modules it needs. Dates, time travel, reverse lookups and search work the same on both. One variable moves every
pack's lake connectors:

```bash
DRISHTI_DELTA_ROOT=s3a://acme-lake/lake java -Djava.io.tmpdir=data/tmp/server -jar drishti-server.jar
```

Credentials then come from the AWS default chain (environment, profile, instance role). For a region, an endpoint or keys, give the connector
its own settings in `config/connectors/market-store.yaml`:

```yaml
plugin: delta
settings:
  root: s3a://acme-lake/lake
  domain: market
  s3.region: us-east-1                          # or s3.access-key / s3.secret-key as ${ENV} references
  # s3.endpoint: https://minio.example.org     # for S3-compatible stores
  # hadoop.fs.s3a.connection.maximum: "200"     # any Hadoop S3A setting, prefixed hadoop.
```

Every Delta setting: [the Delta connector](../../plugins/drishti-plugin-lake/README.md). Lake maintenance uses `s3://` for the same bucket.
**Sizing**: a laid-out table takes about 1.7 KB per document per business day (1,000,000 documents a day: 1.6 GB a day, 35 GB a month, 2.8 TB
for seven years); the server's memory does not grow with history (it keeps the days in use and bounded caches,
[section 14](#14-memory-caches-and-capacity)). Millions of documents a day: [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md).

### 7.3 PostgreSQL, Aerospike and Kafka

`deploy/docker/compose.data.yaml` starts PostgreSQL 18, a one-node Kafka 3.9 broker and Aerospike Community Edition (ports `DRISHTI_PG_PORT`,
`DRISHTI_KAFKA_PORT`, `DRISHTI_AEROSPIKE_PORT`; its PostgreSQL user and password `drishti`, bound to `127.0.0.1` only: a shared database needs
its own):

```bash
docker compose -f deploy/docker/compose.data.yaml up -d
python tools/drishti.py data load --store postgres postgresql://localhost:5432/drishti/lake_drishti --user drishti --password-env DRISHTI_PG_PASSWORD
python tools/drishti.py data load --store aerospike aerospike://localhost:3000/test
```

Point the connectors at a store by copying the example files for it from `config/connectors.examples/<store>/` into `config/connectors/` (a PostgreSQL or Aerospike lake also needs its lake file from `config/lakes.examples/<store>/` in `config/lakes/`) (a file
of the template's name is an override of it; [DATA_GUIDE.md section 9](DATA_GUIDE.md#911-where-connectors-are-defined)).
The example files read their location and credentials from `DRISHTI_PG_URL`, `DRISHTI_PG_USER`, `DRISHTI_PG_PASSWORD`,
`DRISHTI_AEROSPIKE_HOSTS` and `DRISHTI_AEROSPIKE_NAMESPACE`.

**Aerospike at scale, and retention.** An Aerospike lake is one namespace: a set `<domain>__<table>` per table (a record per row), and the sets
`_lake_log`, `_lake_segments` and `_lake_checkpoints` beside them. No record expires; the rows leave a table through the lake's row retention
(`retention:` in the lake file, `drishti.py lake maintain`), and the sweep removes what no version lists. A bulk load:

```bash
python tools/drishti.py data load --store aerospike aerospike://localhost:3000/test --trades 10000 --days 3
```

Size the namespace for rows × days kept (`asinfo -v sets/test/<set>`). A cluster of several nodes in the default AP mode is refused unless the
lake file says `accept-ap-risk: true` ([the Aerospike store](stores/aerospike.md)). Drishti's memory does not grow
with the days kept.

### 7.4 Public feeds

The `market_data` pack has five public feeds, each off until switched on and refreshed every 60 minutes: `DRISHTI_FEED_NYFED_SOFR=true`
(`nyfed-sofr-feed`, rate fixings), `DRISHTI_FEED_ECB_ESTR=true` (`ecb-estr-feed`), `DRISHTI_FEED_ECB_FX=true` (`ecb-fx-feed`, FX spots),
`DRISHTI_FEED_US_TREASURY=true` (`us-treasury-feed`, the curve) and `DRISHTI_FEED_FRED=true` (`fred-feed`; needs `FRED_API_KEY`, series from
`DRISHTI_FRED_SERIES`, default `DGS10,DFF`). Each needs internet access (or a proxy). A feed that fails keeps its last good data and shows as down
on Admin → Health; the rest keeps working. Daily public-data feeds of other packs (`drishti.py feed run`) are in [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md).

### 7.5 The data inbox: its folders, disk and retention

The data inbox ([DATA_GUIDE.md](DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load)) is an engine, off as shipped
(`config/engines/dataload.yaml`). Its folder, `drishti.dataload.dir` (`<data>/dataload`):

| Folder | Holds | Kept |
|---|---|---|
| `inbox/` | files waiting, their `.ready` markers, `ready.all` | until loaded |
| `inprocess/<run>/` | the files one run claimed, while they load | emptied by the run; a stopped server's run is finished at the next cycle |
| `outbox/<day>/<run>/` | loaded files, markers, reports, the loader's logs and summaries | `keep-outbox-days` (30) |
| `failed/<day>/<run>/` | files that could not load, with `<file>.failed.json` | the same |
| `ledger/ledger-<yyyy-MM>.jsonl` | one line per step of every file; the SHA-256 that finds a file dropped again | for ever (small) |
| `inbox.lock` | the run that holds the inbox: run id, node, process, heartbeat | while a run loads |

- **One file system** for the whole folder (claiming and moving are renames). On a shared folder (EFS, NFS) give one node `owner: true`; a lock
  whose heartbeat is older than three intervals is taken over (logged).
- **Disk**: room for `keep-outbox-days` of input; busy protection's disk floor skips a cycle when the disk is nearly full.
- **Memory**: each load is a separate Java process with `loader-heap` (4g) and `nice` 10, one table after another; the server's heap is never used.
  A run stopped by `load-timeout` (2h) sends its files back to the inbox.
- **Runs never overlap** (a cycle due while one loads is recorded as skipped), and **stopping the server** mid-run is safe: the next cycle puts
  claimed files back, completes a load that committed and sends the signals not sent.
- `drishti.py dataload status` (or `GET /api/v1/admin/dataload`) shows what waits, what failed and why, and the last cycles; Admin → Data loads →
  Inbox draws the same, with Retry and Load now ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#31-the-data-inbox)).

### 7.6 The in-memory lake: memory-only feeds

Feeds that may not be saved on a disk are held in memory stores (`drishti.lake.memory.*`, the engine `memory-lake`; set one up with
[the in-memory store](stores/memory.md)):

| Task | How |
|---|---|
| See the stores and tables | Admin → Lakes, *Held in memory only*; `drishti.py lake memory status` (`--json`) |
| See the jobs' runs | `drishti.py lake memory jobs --table <t>`; `GET /api/v1/admin/lakes/memory/jobs` |
| Refill a table now | `drishti.py lake memory refill <table>` (audited `lake.memory.refill`) |
| Start the server | the shipped launchers raise `-XX:MaxDirectMemorySize` by the stores' caps (`tools/lake/memory_caps.py`, or `DRISHTI_LAKE_MEMORY_MB` for Docker and ECS); a unit file of your own adds it |
| After a restart | the stores are empty by design; the warm-up refills them in `warm-up` order; screens say *refilling* meanwhile |
| A store is full | Health amber, the run `refused`, the table at its previous version: raise `max-mb` (restart), unpin tables, or lower `keep-versions` |
| Health red | a pinned table empty after the warm-up (see `jobs`), or the direct-memory limit below the caps |
| The host | no swap (or encrypted swap), no heap dump unless to a RAM disk, no JFR at launch, the temporary folder on a RAM disk: each a host check on Health |
| A cluster | `memory-stores: [<store>]` in the owner's `config/net/node.yaml`; the other nodes forward ([the in-memory store](stores/memory.md#2-where-it-can-live)) |

Nothing of a memory-only connector is written to the data folder; a scheduled report, a share's picture or e-mail and an Ask about its pages are
refused (`DRS-5219`); DuckDB does not spill on such a server; logs and audit carry ids and counts only. A user's download from Export data is the
one way out, audited.

### 7.7 Hot memory: resident, mapped and cold dates

The hot memory keeps the newest business dates of the tables people read as **one file per date, mapped into memory**, so a screen, a
risk measure or a Python worker reads them without going to the lake. It is one service on each node (`drishti.hot.*`,
[CONFIGURATION.md](../admin/CONFIGURATION.md#hot-memory-drishtihot)); the same service sits under every store (Delta, Iceberg,
PostgreSQL, Aerospike) and under the modules' own files, and a reader never says which tier answered.

| Tier | What it is | Which dates |
|---|---|---|
| **Resident** | the date's file, mapped, every page read once and, where the system allows, locked in RAM | the newest `resident-dates` (5) dates the table **holds**, and pinned dates |
| **Mapped** | the same file, mapped; the operating system keeps or drops its pages | the next dates, up to `window-dates` (15, the resident ones included), and pinned dates |
| **Cold** | no file: the answer is read through the lake | everything older, and every date while hot memory is off |

A date moves between resident and mapped by changing the state of the same file; no bytes move. The window counts the dates a table holds, newest first, so
weekends and holidays never take a slot. A date older than the window is read through the lake and leaves no file. A pin keeps a date (every variant of it) in its tier, outside the roll and the clean-up.

**What is hot.** Each lake table read through the lake source plugin is a target named `lake-<connector>-<kind>`; its file is an Arrow
IPC file of the date's columns (`arrow-day-1`: the same bytes on every store, vector columns as fixed-size lists in the type the table holds). A module registers
its own targets (for example `var` and `exposure`, over its own files; a reporting currency's or a shard's book is a *variant* of its date). A table is a target from
the start of the server when a module's target is built from it, when its own setting says so (`drishti.hot.target.<name>.enabled: true`) or when it was hot before the restart; any other table
becomes one when it is first read in bulk. The window of every target is built ahead on low-priority threads, the newest date first: after the start, after each load and at `warmup.at`, the tables before the modules' files.
A request never waits behind that work. A module's file for a date outside the window is built when the module opens that date, and goes with the next clean-up once nobody reads it. Each target can be set on its own:
`drishti.hot.target.<name>.enabled`, `.resident-dates` and `.window-dates` win over what the module declares, which wins over the node's values. With `window-dates: 0` nothing is built ahead, and the
books built on request are closed at each roll of the window (the next request maps the same file again). Files are
under `drishti.hot.dir` (default `<data folder>/hot/<node>`) as `<module>/<target>/<date>/[<variant>/]<format>-<digest>.hot`: visible names and an
explicit root. The server refuses to start when that folder is, holds or lies inside a lake root, the data tmp folder or the id-map folder.

**One folder, one server.** Each node has its own data folder. `<node>` is the node's name: `drishti.net.node-id` when set, else the host name and the port. A node finds its own
files again after a restart. While a server runs it holds an exclusive lock on `hot.lock` in its folder; a second server on the same folder, on
this machine or in the same process, is refused at start with the folder, its owner (node, process, since when) and the setting to change. The lock ends with the process, also after a crash, so
nothing has to be removed by hand. Where the host name changes at every start (containers), set `drishti.net.node-id` (`DRISHTI_NET_NODE_ID`), or each start
begins with an empty folder and leaves the last one behind.

**What reads cold, and says why.** A date is never refused for its size: each column is mapped on its own, and only a column whose buffer is over 1.9 GB
is read cold while the others stay hot. The vectors of a date are held in memory while its file is written: when they need more than a quarter of the server's heap, the
column that does not fit is not read in, its reads go cold, and the file is written again once the server has the heap for it. The reason is in words in the target's last error (Admin and `hot status`) and in the health reasons.

**A column that is cold for its size.** Nothing is wrong with the figures: every answer is right. What reads that column goes to the lake, so it is slower: the first answer of a
date, and the first one after a load, takes longer; later ones come from the date once it is open. The reason is shown for as long as such a date is in the window; the health is DEGRADED only when you can change it:

| The reason says | Health | What to do |
|---|---|---|
| the vectors of its date need more than a quarter of the heap | DEGRADED | Give the server the heap the reason names (where it is set for each way to start: the first table of [section 14](#14-memory-caches-and-capacity)) and restart it: it writes the file again with the column in it. As a rule, the heap is 4 × 8 bytes × the date's rows × the length of a vector, over all vector columns of the table: 200,000 trades with 509 scenarios need about 3.1 GB |
| the column needs more than one mapping holds (1.9 GB) | UP, the reason shown as a note | Nothing: no setting changes it, and more heap does not help. About 490,000 trades with 509 scenarios is the most one column holds; a larger one is read from the lake |

A table that carries rows deleted in place on any of its dates (Delta deletion vectors, Iceberg delete files: what Spark, Databricks or Flink write for a delete, an update or a merge),
an effective table (a row only when an entity changes), a time-travel read (`known_at` or a version) and a memory lake (`mem://`) read cold by design; a memory lake's
connector status says *memory lake: not managed*, because its tables are already in memory and no file is written for it.

A table with such deletes is not used by hot memory on any of its dates, and the server log names it once. Every read leaves the deleted rows out, and is slower. A calculation
over a whole date's vectors does not read such a table: one row deleted in place on any date refuses it on every date of the table, with `DRS-1003` and the reason, and never gives a
figure that still has the deleted rows. To use the table again, write the deletes into its data files with the tool that made them (Delta: `REORG TABLE ... APPLY (PURGE)`; Iceberg:
`rewrite_data_files` with the option `delete-file-threshold` set to 1, since by default a file with few deleted rows is left as it is).

**Where a problem shows.** A problem of the whole node (Java not open to Arrow, the resident limit, a read with no scope) shows in Admin "Hot memory", in the metric
`drishti.hot.health`, and as DEGRADED on the connectors and modules that have hot targets; a problem of one target shows on the connector or module that owns it, and no other.

#### The life of a date

1. **Warm-up** of a table's newest `window-dates` dates, newest first: when the table is first read, after a start (for the tables that were targets before), at `warmup.at` (06:00 in the
   business calendar's zone with up to 60 s of delay per node, or at once after a start if the day's run was missed), when its load is ready (`warmup.after-load`), and when a freshness check
   finds another newest date. It runs in the background: the server answers before it and during it. Files of an earlier run whose inputs are unchanged are mapped again, not built. Every trigger
   ends in the same single-flight build per target and date, so the second trigger of a morning does nothing. A request that needs a date whose build still waits its turn has it built at
   once, ahead of the warm-up. When the store cannot say which dates it holds, the window stays as it is.
   **Bounded, and people first:** at most `warmup.threads` (2) warm-up builds run at once, and a warm-up build does not start while a build a person (or an administrator's
   Load) waits for runs. **A failed build is said once** (one log line with its reason, and the target's line in health until the date is built or leaves the window) and is **not
   retried in a loop:** the warm-up builds that date again only after `warmup.retry-after` (1h), whatever triggers come meanwhile; a person's request and Load build it at once.
   A module may build some dates of its window only when asked (VaR on a cluster without sharding: each date is built ahead by one member); the window lists them as *on request*.
   **On a Drishti\*net member the warm-up waits for the cluster:** it starts once the node has joined, the members it joined with (its seeds, the members saved before a restart) are back,
   and its list of members has stayed the same for `warmup.cluster-settle` (10s; at most 12 times that, at least 2 minutes, is waited), so each member knows which dates are its own before it builds any, and each date is built once in the cluster. When a member joins or leaves, every window rolls again
   once the members have settled: the dates of a member that left are built by the member they now fall to. A load that is ready before the start waits for it.
   A module's work done once per cluster at start waits for the same moment and runs on the member that builds the date ahead (VaR's official capture of the newest date).
2. **What is served is always the table's current data.** Every read compares what the date's file was made from with what the table holds of that date, in the snapshot
   this node knows (looked at again every `refresh-seconds`, and at once on a load signal). When they differ, whoever wrote the table and whether or not Drishti was told, the file is not read:
   the read goes to the lake, no request waits, and the date's file is made again in the background, once however many ask. If that fails, the date stays cold, the reason is in the target's last error, and it is tried
   again at the next check, or by a read after a minute. **A date that changes all the time gets little from hot memory:** after each change its first reads come from the lake until the new
   file is there. A newest date that takes an intraday batch every minute is therefore mostly read cold; the older dates stay hot.
   A change of a table's columns alone (renamed, dropped or given another type, with no new data file) is seen by hot memory, but it is no new version of a date: engines go on with what they have read. Restart the servers
   and purge `engines.kept` (Admin → Caches) after such a change.
3. **Freshness** (`freshness.interval`, 15 minutes, and on a load-ready event) is about speed only: it has the new file ready before somebody asks. Each entry's day stamps are compared with the store's. Unchanged: the *checked* time moves.
   Changed: only that date is rebuilt, ahead of the dates that are only being warmed, and swapped in one step (a request in flight finishes on the old file), the *refreshed* time and the *as of* stamp move, one audit line names the
   table and the reason, and one `hot.refreshed` event is published. A store that cannot be asked leaves the entry served and marked *unchecked since*; health is
   DEGRADED after two missed checks.
4. **Live boards.** When a hot date is rebuilt because its table changed, the node tells the boards, reports and alerts that read that table: each one re-answers for that
   date only (a board showing other dates is left alone) and gets the new answer once, under the live-redraw limits. Nothing is configured for this; with hot memory off
   nothing is sent and the boards follow the table's own load signal as before.
5. **Clean-up** (at start and every `cleanup.interval`, 1 h; **hot files only, never the lake**): the `building/*.part` files of no running build; a file of a date that has a
   newer file, once nobody reads it; a file of a date outside the window older than `cleanup.grace` (1 d) and not pinned; and the disk budget
   (`disk.max-gb`, `disk.min-free-pct`), least recently used first, never a pinned or a read file. Every delete goes through one guarded function that resolves the real path
   and refuses anything not strictly inside `drishti.hot.dir` (a `..`, a link into a lake, the folder itself), and each is an audit line. A name that fits no known shape is
   reported, not deleted. Disk full while building: the part file is deleted, one sweep runs, one retry, then the date is served cold and health is DEGRADED; a request never fails for the lack of a hot file.
6. **Readers.** Every API request runs in a *reader scope*; a hot date read in it is counted as its reader and given back when the request ends (a streamed answer's scope ends with the
   stream). A replaced or deleted file is unmapped only after its last reader has left, never by a timer, so a long answer is never cut and no page is read after it is unmapped. Admin and `hot status` show per entry the
   readers and the oldest reader's scope and age. `drishti.hot.strict-scopes` turns a read with no scope from *counted, warned once per call site, health DEGRADED* into *refused*;
   tests and drill servers set it on.

**Switched off** (`drishti.hot.enabled: false`): every table is read through the lake and no file is written for it; nothing is warmed, resident or checked. A module that computes on its own file
(its book) builds it when it opens a date and drops it when its last reader leaves; a file of an earlier run is not used. Files that an earlier run left stay until you delete
the hot folder while the server is stopped. Health is UP and says that the hot memory is switched off.

Hot files are **node-local**: in a cluster each node warms, checks and cleans its own shard's files; none is shared or copied.
They hold unfiltered data keyed by module, target, date and digest. A role's masks and row limits are applied by the kernel above the file, per request,
so no user is part of any key; the status is for administrators only because file names reveal targets and dates.

#### Resident mode, `ulimit -l` and the Java flags

`drishti.hot.resident.mode` is `auto` by default: **lock** where the JVM and the operating system allow it, else **touch**; health names the mode in force.

| Mode | What it does | What it needs |
|---|---|---|
| `lock` | locks the resident pages in RAM (`mlock` through the foreign-function API, found at run time) so the system cannot drop them | Java 22 or later, and a memory-lock limit that covers `resident.max-mb`; Java 25 prints a restricted-methods warning unless the server starts with `--enable-native-access=ALL-UNNAMED` |
| `touch` | reads every page at promotion; a keeper re-reads them every `resident.retouch` (60 s) | nothing; works in containers |
| `off` | resident behaves as mapped | |

For production with `lock`, raise the process's memory-lock limit to at least `resident.max-mb` plus headroom before the server starts. Check it with `ulimit -l` in the
service's shell (kilobytes; `unlimited` is fine). Set `LimitMEMLOCK=` in the systemd unit (or a `memlock` line in `/etc/security/limits.conf`); in Docker `--ulimit memlock=-1:-1`
and, where the runtime requires it, `--cap-add IPC_LOCK`; in ECS the `memlock` entry of the task definition's `ulimits`. The server reads its own limit at start (Linux; a process with
the capability `CAP_IPC_LOCK` has none) and compares it with `resident.max-mb`. When the limit is below it, `lock` is refused at start in
words and `auto` falls back to `touch` with the reason in health: at the first refused lock the whole node changes to `touch` until its next start, the locks already taken are released and those dates stay resident. Where the limit cannot be read (no `/proc`), an explicit `lock` that the system refuses later leaves
that date mapped, and health is DEGRADED with the reason. The Java heap never holds a copy and never grows with the hot memory;
`resident.max-mb` caps the resident bytes (above it the oldest unpinned resident date is demoted to mapped and health is DEGRADED with the numbers).

The server needs `--add-opens=java.base/java.nio=ALL-UNNAMED` to map its files for zero-copy reads (the shipped launchers, the Docker image and the units of section 5 carry it). Without it the
server still runs, every read is cold, and health says so in words. Add it to any JVM options you write by hand.

#### Working with it

| Task | Admin → Caches → Hot memory | Command line | API |
|---|---|---|---|
| See what is hot | the memory bar (resident plus mapped against the budget), the tier cards (mode, entries, disk, newest check) and the grid: module, target, date, variant, tier, size, leases, readers, as of, refreshed, checked, pin | `drishti.py hot status [--module M] [--target T] [--date D] [--variant V]` | `GET /api/v1/admin/hot` (`/budgets`, `/health`, `/schedules`) |
| Warm a date now | **Load…** (target, date, variant) | `drishti.py hot load --target T --date D [--variant V] [--tier mapped\|resident]` | `POST /api/v1/admin/hot/load?target=&date=` |
| Warm a date later (a month-end, a regulator date) | **Load…** with *Schedule at* (a UTC instant) | `drishti.py hot load --target T --date D --tier resident --at 2026-12-31T22:00:00Z` | the same with `at=` |
| Keep a date | **Pin** / **Unpin** on its row | `drishti.py hot pin --target T --date D [--tier resident\|mapped]`, `hot unpin` | `POST .../pin`, `.../unpin` |
| Remove files | **Evict** a row, or **Delete matching** the filter | `drishti.py hot delete --date D [--module M] [--target T] [--variant V]` (a filter or `--all` is required) | `DELETE /api/v1/admin/hot?date=&module=&target=&variant=&all=` |
| See a target's window | the **Window** table when the filter names a target: per date its tier and state (*built*, *building*, *failed* with why and the next try, *waiting*, *on request*, *cold*) | `drishti.py hot window --target T` | `GET /api/v1/admin/hot/window?target=` |
| Health, schedules | the health line | `drishti.py hot health`, `hot schedules` | `GET .../health`, `.../schedules` |

Every command is the administrator's and every change is audited with its target, date and variant. A file a request is reading is **marked** and removed when its last reader leaves; the answer
says *marked*, not *deleted*. The page, the command line and the Python class `drishti_lake.hot.Hot` (`status`, `load`, `pin`, `unpin`, `delete`, `schedules`, `health`; the Python guide of
Drishti Lake) all call these routes, and a read never names a tier.

**Walk-through: keep the month-end ready.**

1. *Settings.* In `application.local.yaml` (or the environment) set the window and leave the rest at its default:

   ```yaml
   drishti:
     hot:
       window-dates: 20          # DRISHTI_HOT_WINDOW_DATES
       resident-dates: 5
       resident:
         mode: auto              # lock where allowed, else touch
       warmup:
         at: "05:30"
   ```

   Restart; the log names the hot folder and the resident mode in force.
2. *Pin it.* In Admin → Caches → Hot memory press **Pin** on the month-end row of target `var`, or
   `python tools/drishti.py hot pin --target var --date 2026-11-30 --tier resident`.
3. *Check.* `python tools/drishti.py hot status --target var --date 2026-11-30` shows the row with `pinned: true`, `tier: RESIDENT` and the stamp (`asOf`, `refreshedAt`, `checkedAt`).
4. *Undo.* **Unpin**, or `hot unpin`: the date leaves the resident tier at the next roll and its file at the first clean-up past the grace.

**Health and metrics.** `GET /api/v1/admin/hot/health` and the node's health give UP when every enabled target has its window warm and checked within two intervals (with a note when
`auto` uses touch: *resident mode touch (lock not used: the memory-lock limit (ulimit -l) is 64 MB and drishti.hot.resident.max-mb needs 2048 MB)*);
DEGRADED with the reasons in words: a date whose last build failed, by target, with how much of the window is warm (*lake-delta-trade: 12 of 15 dates warm; 2026-12-16: … (and 2 more)*), until it is built or
leaves the window; *unchecked since …* for a store that cannot be asked; *no freshness check has ended since …* when nothing is being checked; a date kept out of the resident tier; `--add-opens` missing; reads with no reader scope. A reason goes when its cause is gone; DOWN only when the hot folder is unusable (reads still go cold). It is part of the lake plugin's health and of
each module's health for its own targets, and it never stops the start. `/actuator/prometheus` carries the `drishti.hot.*` series per tier and target.

**Troubleshooting.**

| You see | Why | Do |
|---|---|---|
| every read is cold, health says `--add-opens` | the JVM was started without the flag | add `--add-opens=java.base/java.nio=ALL-UNNAMED` |
| resident mode `touch` although `lock` was asked | the memory-lock limit or the Java version forbids it (the reason is in health) | raise the limit (above), or keep `touch` |
| the server refuses to start: the hot folder *is in use by node …* | another running server has the same folder (the same `drishti.hot.dir`, or the same node name on one data folder) | give this server its own `drishti.hot.dir`, or each node its own `drishti.net.node-id`; or stop the process named |
| the server refuses to start: the hot folder *overlaps* | `drishti.hot.dir` overlaps a lake root, the tmp folder or the id-map folder | point it at a folder of its own on local disk |
| a date or a column reads cold | a column over 1.9 GB, a table with deletes, an effective table, time travel, a memory lake | the reason is in the target's last error; the last four are by design |
| health: *unchecked since …* | the store could not be asked | restore the store; the entry is still served |
| a deleted file is still listed | a request is reading it (*marked*) | it goes when the reader leaves; a reader that never ends is shown with its scope and age |

Benchmarks of the tiers: [BENCHMARK.md](../admin/BENCHMARK.md). The design: [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#13-the-hot-memory-and-the-source-plugin).

#### The Hot memory tab (Admin > Caches > Hot memory)

The same actions as `python tools/drishti.py hot ...`, drawn from `/api/v1/admin/hot` (the console calls the server's routes and nothing else; admin
role only; every action is audited). The page shows the **memory bar** (resident and mapped bytes against the off-heap budget), the **budgets**
line (`drishti.hot` resident bytes, disk cap in GB and the free-space floor, from `/api/v1/admin/hot/budgets`), one card per tier, the entries
(with pin, unpin and evict on each row), the schedules waiting to run and the health with its reasons. **Load...** opens a form: the target,
the business date, an optional variant and, to schedule the load instead of running it now, **Schedule at** (a UTC instant such as
`2026-12-31T22:00:00Z`). Everything works from the keyboard: Enter on **Load...** opens the form and puts the cursor in it, Enter in a field
loads, Escape closes the form and returns to the button; every row action is a button reached with Tab. On a phone the cards and the form stack and
the table scrolls inside its own frame.

## 8. Deploy, promote and roll back by copying

Everything you build for Drishti (a pack, a Sutra, an about file, a lake) is a **plain file or folder**, so getting it onto a server is a
**copy**: no server API, no token, no running server. The commands are `tools/drishti.py`'s ([CLI_REFERENCE.md](CLI_REFERENCE.md)); the machine that
builds and verifies needs Python 3.13 and PyYAML (install it with pip; `python tools/drishti.py setup` checks it), the target only a shell (`tar` and
`cp` do by hand what `pack deploy` does). With a running server and an administrator's login, [section 9](#9-admin--packs-deploy-an-archive-history-and-roll-back)
does the same from the browser, with checks on the server and automatic undo.

### 8.1 The artifacts, and how the server notices each

| Artifact | Made by | Goes to | The server notices |
|---|---|---|---|
| **Pack bundle** `<name>-<version>.tar.gz` (+ `.sha256`): one pack, versioned, with a manifest of every file's checksum | `pack bundle` | unpacked by `pack deploy` into the packs folder: `drishti.packs.dir` (`DRISHTI_PACKS_DIR`, `./config/packs`) or `drishti.packs.installed-dir` (`./data/packs/installed`, searched first) | the watcher checks and loads the copied folder after it has been quiet for 750 ms, and records it in `data/packs/added.yaml`; one that does not check out is not loaded (Admin → Packs and Health say why) and is retried; a new version is swapped in, a bad one keeps the last good running. With `drishti.packs.watch: off` only Admin → Packs → **Load** acts |
| **Pack folder** `modules/<module>/packs/<name>/` (what git holds) | you, `pack new` | the same places | the same |
| **Sutra files** `*.sutra.yaml` | `sutra design`, `sutra gen`, the Screen Designer | `<pack>/sutras/`, or the site Sutra folder | hot reload (250 ms debounce): an invalid file is reported, the last good version stays live |
| **`config/about.yaml`** (+ `about.<lang>.yaml`, `help.yaml`, `formats.yaml`) | you | `<pack>/config/` | with the pack's reload |
| **Delta lake** `<root>/<domain>/<kind>/business_date=…/` | your ETL, `lake build`, `data ingest --lake` | `DRISHTI_DELTA_ROOT` or `s3a://…` | the connector re-reads the table version every `refresh-seconds` (10) and on a data-load signal |
| **Files root** `<root>/<domain>/<date>/<kind>.jsonl` | `data ingest --store files` | `DRISHTI_FILES_ROOT` (`./data/files`) | rescanned every `rescan-seconds` (30) |
| **Settings** | you | the environment file, a ConfigMap, `application.local.yaml` | restart |

A **bundle carries the pack only**: data changes daily and can be terabytes, so it is deployed separately (8.7). A running server is never
touched by `pack deploy`: copy during the day, switch at the moment you choose.

### 8.2 Make a bundle

```bash
python3 tools/drishti.py pack bundle modules/market_data/packs/market_data --out dist
```

```text
== market_data: sutra lint: exit 0
== market_data: sutra test: exit 0
bundled market_data 1.0.0: 428 files
  dist/market_data-1.0.0.tar.gz
  sha256 bd505178b12aa7c25c6cdab0ba8280e3c749bc050906280ba61e2a6bb6c5f901
```

It runs `pack check` first (`--no-check` skips it), so a pack that does not lint and test never becomes an artifact. You get
`dist/market_data-1.0.0.tar.gz` (copy **this**), its `.sha256` (keep it beside the archive) and `market_data-1.0.0.manifest.json` (the manifest, also
inside the archive as `market_data/MANIFEST.json`): `pack` and `version` from `pack.yaml` (**bump `version` for every release**), `title`,
`extends`, `kinds`, `requiresServer` (the lowest server version, default this checkout's; `--requires-server 1.14.0` to say lower),
`generator`, `data` (the pack's `ingest:` block and connector names: the layout the data must have) and `files` (each with its SHA-256 and
size). The archive is **reproducible** (no timestamps, owners or machine paths; `.git`, `__pycache__` and editor files left out): the same
content gives the same bytes.

### 8.3 Verify a bundle, offline

```bash
python3 tools/drishti.py pack verify dist/market_data-1.0.0.tar.gz
```

```text
verify dist/market_data-1.0.0.tar.gz: market_data 1.0.0
  checksums ok
  schema    ok
  server    ok
  sutra     ok
verified
```

| Check | Fails when |
|---|---|
| (first) the archive's SHA-256 against its `.sha256`; unsafe entries (links, `..`, absolute paths) | the file changed after bundling or was damaged in transfer: `drishti: market_data-1.0.0.tar.gz: sha256 does not match …` before anything is unpacked |
| `checksums`: every manifest file present with its checksum, **no unlisted file**, `pack.yaml` agrees | a file was edited, added or removed after bundling |
| `schema`: `pack`, `version`, list-shaped `kinds` and `extends`, a `sutras/` folder, the `ingest:` block | `pack.yaml` is malformed |
| `server`: `requiresServer` against `--server-version` (default this checkout's) | the target is older than the bundle needs |
| `sutra`: `sutra lint` and `sutra test` on the unpacked content (needs Java 25 and the exec jar; `--no-sutra` skips) | a Sutra does not parse or a test fails |

`pack verify` also takes a **folder**, which finds drift in a deployed pack (`pack verify prod/packs/market_data --no-sutra` after a hand edit says
`checksums FAILED - checksum mismatch: pack.yaml`, `NOT verified`, exit 1). `--json` gives a machine-readable report; exit codes 0 verified, 1
not verified, 2 usage. The `.sha256` protects against damage and accidents; through an untrusted store publish the pack signed instead
(`pack publish`, `verify --registry`; [8.11](#811-permissions-ownership-and-registry-keys)).

### 8.4 Deploy by copying

```bash
python3 tools/drishti.py pack deploy dist/market_data-1.0.0.tar.gz --to /opt/drishti/packs --backup /opt/drishti/backups --no-sutra
```

```text
verified
deployed market_data 1.0.0 to /opt/drishti/packs/market_data; previous 1.0.0 kept at /opt/drishti/backups/market_data-1.0.0-20261017T214051_360916
next: a running server watches its packs folder (drishti.packs.watch): it checks the copied pack and loads it by itself within seconds, no restart; …
```

It verifies; copies into a temporary sibling `.market_data.incoming-<pid>` (same file system, so the last step is a rename; a dot folder is ignored by
the server); checks the copy against the manifest; moves the current `market_data/` to the backup folder as `<name>-<version>-<UTC stamp>`; renames the
new folder into place; and puts the old one back if that rename fails. A reader never sees a half-copied pack and the previous version is never
lost. Options: `--to DIR` (the packs folder, or `installed-dir` to override a shipped pack of the same name), `--backup DIR` (default
`<to>/previous-versions`; keep it outside the packs folder if that is mounted into containers), `--dry-run` (`dry run: would copy market_data 1.0.0 to
prod/packs/market_data (a new pack)`), and `--no-sutra`, `--server-version V`, `--strict`, `--json` as for verify. A failed verification copies nothing
(exit 1).

**Remote machines**: `pack deploy` writes the local disk. Copy the artifact and run it there, or verify here and `rsync -a` the verified folder:

```bash
scp dist/market_data-1.0.1.tar.gz* ops@prod1:/srv/drishti/incoming/
ssh ops@prod1 'python3 /srv/drishti/tools/drishti.py pack deploy /srv/drishti/incoming/market_data-1.0.1.tar.gz --to /srv/drishti/packs --backup /srv/drishti/backups --no-sutra'
```

**By hand, no tool at all** (only `tar` and `sha256sum` on the server):

```bash
cd /srv/drishti/incoming
sha256sum -c market_data-1.0.1.tar.gz.sha256                            # market_data-1.0.1.tar.gz: OK
mkdir -p ../stage && tar -xzf market_data-1.0.1.tar.gz -C ../stage      # outside the packs folder
mv ../packs/market_data ../backups/market_data-1.0.0                        # keep the old one (skip on a first deploy)
mv ../stage/market_data ../packs/market_data                                # the rename is the switch (same file system)
rmdir ../stage
```

`MANIFEST.json` stays inside the deployed folder, so `pack verify <folder>` can check it at any time.

### 8.5 Promote dev → test → prod: the same bundle

What you tested is what you ship: build once, on CI, and copy the same file through the stages.

```text
git (modules/market_data/packs/market_data, tag v1.0.1)
   │  CI: pack check, pack bundle
   ▼
market_data-1.0.1.tar.gz + .sha256        ← built ONCE, stored as a CI artifact
   │  pack deploy                  │  pack deploy                  │  pack deploy
   ▼                               ▼                               ▼
 dev server                     test server                     prod server
```

1. **Never rebuild per environment**: `sha256sum market_data-1.0.1.tar.gz` prints the same on every machine, and `pack verify` checks it.
2. **Differences between environments live in configuration**, never in the pack: `DRISHTI_PACKS`, `DRISHTI_DELTA_ROOT`, connector files,
   secrets in the environment file.
3. Promote by **copying the artifact** (a shared folder, an artifact store, `scp`).
4. Deploy to test, run the checks of [8.8](#88-check-it-after-a-deploy), then deploy the identical file to prod.
5. Record what runs where: `ls <packs>/*/MANIFEST.json` or `pack verify <folder>` shows each pack's name and version.

### 8.6 Sutra files, about.yaml and design exports

Sutras made by `sutra design`, `sutra gen` or the Screen Designer are ordinary files: copy them into a pack's `sutras/<folder>/`, and a running
server hot-reloads them ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#hot-reload-the-workbench-and-governance)). `drishti.py design export <id> -o
design.zip` writes a zip of a design's Sutra and samples: put the `.sutra.yaml` in the pack in git, then the next bundle. `config/about.yaml` goes
into `<pack>/config/`; check it first with `pack about-check modules/<module>/packs/<name>`. Prefer shipping a Sutra change as a **new bundle** (a
version, a checksum, a rollback); hot-copy is for emergencies, and `pack verify <deployed folder>` reports the drift until you redeploy:

```bash
cp new-curve.sutra.yaml /opt/drishti/packs/market_data/sutras/       # live within a second or two
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print([(p['name'],p['sutraProblems']) for p in json.load(sys.stdin)['packs']])"
```

### 8.7 Data: a Delta lake or a files root

Never write into the folder the server reads while it is half-finished: write elsewhere, then make it appear in one step.

- **Files root** (`<root>/<domain>/<business-date>/<kind>.jsonl`; the connector lists folders every 30 s):

  ```bash
  python3 tools/drishti.py data ingest --from new-day.jsonl --pack modules/market_data/packs/market_data --store files --root /srv/stage/files
  cp -r /srv/stage/files/market_data/2026-10-05 /srv/drishti/files/market_data/.2026-10-05.part     # a dot name the connector skips
  mv /srv/drishti/files/market_data/.2026-10-05.part /srv/drishti/files/market_data/2026-10-05      # the rename is atomic
  ```

  A single file: write `<kind>.jsonl.tmp` and `mv` it into place ([the file connector](../../docs/connectors/types/file/README.md)). A whole
  root: build `files.new/`, then `mv files files.old && mv files.new files`; keep `files.old` for rollback.
- **Delta lake**: a new commit is atomic, so `lake build` or `data ingest --lake` into the live lake is the normal daily route. To copy a finished
  lake or partitions, copy **the Parquet files first and `_delta_log/` last** (the log makes files visible):
  `rsync -a stage/market/ir-curve/ live/market/ir-curve/ --exclude _delta_log && rsync -a stage/market/ir-curve/_delta_log/ live/market/ir-curve/_delta_log/`
  (for `s3a://` the same order with `aws s3 sync`). A whole lake: `mv lake lake.old && mv lake.new lake`. Keep times when copying (`cp -p`,
  `rsync -t`): *known at* reads them.

### 8.8 Check it after a deploy

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/health | python3 -c "
import json,sys
for p in json.load(sys.stdin)['packs']: print(p['name'], p['version'], p['status'], 'problems:', p['sutraProblems'], 'down:', p['connectorsDown'])"
python3 tools/drishti.py server health          # exit 1 unless OK
python3 tools/drishti.py server packs list
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:18480/api/v1/packs
```

In the console: Admin → Packs (each pack's loaded and installed version and status), Admin → Health (`sutraProblems`, connectors down), About
(the loaded packs); then run a command of the pack at `/t`. Pass: the version you shipped, `status` OK, no Sutra problem, no connector down.

### 8.9 Roll back

```bash
python3 tools/drishti.py pack rollback market_data --to /opt/drishti/packs --backup /opt/drishti/backups
```

```text
restored market_data 1.0.0 from /opt/drishti/backups/market_data-1.0.0-20261017T214051_360916; the 1.0.0 it replaced is kept at /opt/drishti/backups/market_data-1.0.0-20261017T214051_738374
```

It puts back the **newest** backup (`--version 1.0.0` picks one), keeps the version it replaced (a rollback is itself undoable) and swaps in one
rename; the watcher reloads it (restart only with `drishti.packs.watch: off`). By hand: `mv packs/market_data backups/market-data-bad && mv
backups/market_data-1.0.0-… packs/market_data`. Data rolls back with `mv files files.new && mv files.old files`, or for Delta with `RESTORE` or time
travel on the table.

### 8.10 Git as the source of truth, and a CI example

Keep `modules/<module>/packs/<name>/` in git with the version bump; a release is a tag, and `git checkout v1.0.1 && pack bundle` gives the same
bytes. Never edit a deployed folder: change git, build, deploy. A GitHub Actions job (adapt it to any CI):

```yaml
name: bundle-pack
on: { push: { tags: ["v*"] } }
jobs:
  bundle:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 25 }
      - uses: actions/setup-python@v5
        with: { python-version: "3.13" }
      - run: python -m pip install pyyaml
      - run: ./mvnw -q -DskipTests package -pl :drishti-app -am        # the exec jar that lint and test use
      - run: python tools/drishti.py pack check modules/market_data/packs/market_data --strict --junit build/reports
      - run: python tools/drishti.py pack bundle modules/market_data/packs/market_data --out dist
      - run: python tools/drishti.py pack verify dist/market_data-*.tar.gz
      - uses: actions/upload-artifact@v4
        with: { name: market_data-bundle, path: "dist/market_data-*" }
```

A deploy job (or a person) downloads `market_data-bundle` and runs `pack deploy` per environment, in order.

### 8.11 Permissions, ownership and registry keys

- The server only **reads** pack folders and data. Make the deployed tree owned by the deploying user and readable by the service account:
  `chown -R deploy:drishti /opt/drishti/packs && chmod -R g+rX,o-rwx /opt/drishti/packs`. The archive records no owners; run `pack deploy` with
  the same umask every time (`umask 027`). Folders need `x` for the service account; backups should not be readable by others.
- `data/packs/` (the overlay and installed packs) is the one place the service account needs write access (Admin → Packs → Load writes
  `added.yaml`). Do not run `pack deploy` as the server's own user against a folder the registry installer also writes.
- **Pack registry keys.** The private key that signs packs (`tools/packreg/packreg.py keygen`) is the registry's one secret: keep it off servers,
  in your secret store, for release managers only. Servers hold public keys only (`drishti.packs.registry.trusted-keys`). To rotate: make a new
  key, add its public key to every server, republish the packs with it, remove the old key. To stop trusting a publisher at once, remove its key:
  installed packs keep working, nothing new from it installs.

### 8.12 `pack make`: one folder to deploy

When you start from JSON Lines, **one command makes every artifact** in one folder:

```bash
python3 tools/drishti.py pack make my-data.2026-07-08.jsonl.gz \
    --kind my-kind --match MY_TYPE --name my-pack
```

The folder (`data/build/my-pack-1.0.0/`) holds the pack (`pack/my-pack/`: copy it into the packs folder), the data (`data/delta/`: copy it to the
lake root or point `DRISHTI_DELTA_ROOT` at it), the bundle (`bundle/`, already verified), a configuration overlay, a
`MANIFEST.json`, and a `README.txt` with the deploy, verify, update and rollback steps filled in with your kind, ids and dates
([CLI_REFERENCE.md](CLI_REFERENCE.md#quickest-path-pack-make); `--date` names your business-date field). From **JSON Schema**, `pack make --schema` makes
the same folder, and **Create → New pack** (`/build/pack/designer`) the same bundle in the browser (it profiles every file in the browser, proposes
kinds, ids, business dates and one Sutra per type, and previews them), then hands it to Admin → Packs → Deploy an archive
([BUILD_GUIDE.md](BUILD_GUIDE.md#8-the-pack-designer-create--new-pack)). Schemas alone give a pack that serves its samples.

### 8.13 Windows

The tools are the same in PowerShell; keep the packs folder and the backup folder on the **same drive** so the swap is a rename:

```powershell
py -3.13 tools\drishti.py pack bundle modules\market_data\packs\market_data --out dist
py -3.13 tools\drishti.py pack deploy dist\market_data-1.0.1.tar.gz --to D:\drishti\packs --backup D:\drishti\backups
Get-FileHash dist\market_data-1.0.1.tar.gz -Algorithm SHA256     # compare with the .sha256 file
tar -xzf dist\market_data-1.0.1.tar.gz -C D:\drishti\stage       # tar.exe ships with Windows 10+; then move the folder into the packs folder
```

An antivirus or an open Explorer window on a pack folder can block the rename (*Access is denied*): close it and retry; the old version is put back
automatically.

## 9. Admin → Packs: deploy an archive, history and roll back

With the server running and an administrator signed in, the same archive deploys from the browser (or the terminal), and you get four things a
copy does not: the server **checks the archive first**, shows **what it changes** from the running version (breaking changes marked), **keeps the
version it replaces** for a one-click rollback, and **puts the old files back by itself** if it cannot start with the new ones. The archive is the
pack only, never data; settings: [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtipacksdeploy); endpoints:
[API_REFERENCE.md](API_REFERENCE.md#220-deploying-a-pack-archive-and-the-packs-connectors).

### 9.1 Deploy an archive

1. Build and verify the bundle ([8.2](#82-make-a-bundle), [8.3](#83-verify-a-bundle-offline)).
2. **Admin → Packs → Deploy an archive**: choose the `.tar.gz` (or `.zip`, or drop it on the box) and press **Upload and check**. Nothing changes
   yet. Each check shows OK, NOTE or FAIL; any FAIL refuses the archive.

   ![Deploy an archive: the checks the server ran on the upload](img/deploy/01-deploy-checks.jpg)

   | Check | Refused when |
   |---|---|
   | **archive**: size and SHA-256 (against a `.sha256` the CLI sends, or `--sha256`) | over `drishti.packs.deploy.max-archive-mb` (HTTP 413, before it is read); the checksum differs |
   | **signature**: an Ed25519 signature by a publisher in `drishti.packs.registry.trusted-keys` | it does not verify or the publisher is not trusted; with `require-signature: true`, no signature |
   | **unpack**: plain files and folders only, at most `max-files` and `max-unpacked-mb` | an absolute path, `..`, a link, device or special file (a zip slip or zip bomb) |
   | **pack.yaml**, **manifest**: names, every listed file with its SHA-256 and size, nothing unlisted, the same pack and version | a changed, missing or extra file; no manifest (unless `require-manifest: false`) |
   | **server version** | this server is older than `requiresServer` |
   | **sutra lint**, **sutra test** | any problem, the first ones named |
   | **dependencies**: each pack it `extends` loaded or on disk | a missing parent: deploy that pack first |

3. Read **What it changes**, the same comparison as `drishti.py pack diff`, against the version **running** (or on disk): **breaking** (a kind or
   mnemonic removed or renamed: monitors, workspaces, alerts and links name them; tick *I have read the breaking changes*, API
   `acceptBreaking=true`), **selection** (a Sutra added, removed or its `match` changed), **layout** (connectors, routes, ingest or columns: check
   the data source), **change** (Sutra content, about text). A version the same as or older than the running one is flagged and allowed. The
   preview also lists connectors the pack names that this site lacks; **Create connectors** writes them from the templates.

   ![The preview: breaking changes boxed, the rest listed by level](img/deploy/02-deploy-preview.jpg)

4. **Deploy**. The server swaps the files into `drishti.packs.installed-dir` (which wins over `config/packs/`), keeps the previous version under
   `previous-versions/<pack>/<version>-<time>`, checks all loaded packs with the new one and puts it to use **at once, with no restart**. If the
   check fails or the server cannot start with the new files, the old files are put back and the history says *reverted*; users stay signed in.

   ![The pack row after a deploy](img/deploy/04-pack-row.jpg)

### 9.2 History and roll back

**Admin → Packs → History and roll back** lists every deployment, rollback and reverted attempt (when, pack, version, the version it replaced,
who) and the versions kept; **Roll back to this** puts one back the same safe way, and is itself undoable. `drishti.packs.deploy.keep-versions`
(5) are kept per pack. A pack first deployed over a shipped copy also offers **shipped with the server** (removes the installed copy). Rollback
restores **files only**: data and connector files stay as they are. The history is `data/packs/deploy-history.jsonl`; every step is audited
(`pack-upload-checked`, `pack-deployed`, `pack-rolled-back`).

![Kept versions, and the history of what was deployed](img/deploy/03-history-rollback.jpg)

### 9.3 The same from the terminal

```bash
python3 tools/drishti.py server packs deploy dist/my-pack-1.1.0.tar.gz --preview   # checks and changes; discards the upload
python3 tools/drishti.py server packs deploy dist/my-pack-1.1.0.tar.gz --accept-breaking --wait 60
python3 tools/drishti.py server packs history --pack my-pack
python3 tools/drishti.py server packs rollback my-pack --version 1.0.0              # or --version shipped
```

With a breaking change it prints the preview and exits 1 until `--accept-breaking`. A personal API token needs the **packs:admin** scope (and its
user the admin role) ([CLI_REFERENCE.md](CLI_REFERENCE.md#server-packs-deploy-history-rollback-and-datasource)).

| | Copy (described in [section 8](#8-deploy-promote-and-roll-back-by-copying)) | Admin → Packs / `server packs deploy` |
|---|---|---|
| Needs a running server and a login | no | yes (administrator; `packs:admin` for a token) |
| Checks before anything changes | `pack verify` on your machine | the server's checks, on the server |
| Shows what changes | `pack diff` | the same, in the page, against what runs |
| Previous version kept | `previous-versions/` beside the packs | under the installed folder, N kept, listed |
| Restart | you | in place, with automatic undo |
| Audit | the file system | audit rows and the history file |

### 9.4 If a deploy goes wrong

| You see | Do |
|---|---|
| *checksum mismatch: sutras/x.sutra.yaml*, `sha256 does not match …`, `file not in the manifest` | the archive changed or a deployed pack was edited by hand: copy it again with a checksum-preserving tool; put the change in git and ship a new bundle |
| *unsafe path in the archive*, `unsafe entry` | a hand-made archive: rebuild it with `pack bundle` |
| *no MANIFEST.json* | built with plain `tar`/`zip`: use `pack bundle` (or `require-manifest: false`, not recommended) |
| *the archive needs server >=X* | upgrade the server first, or rebuild with `--requires-server` if you know it is compatible |
| *extends X, which is neither loaded nor on disk* | deploy or load the parent first |
| HTTP 413 | over `max-archive-mb` (and the console's `packs.deploy_max_mb`): archives carry no data, so a big one usually has data in it |
| `the pack fails pack check` | run `pack check modules/<module>/packs/<name>` and fix it |
| `no drishti-server-*-exec.jar` | run `python tools/drishti.py build jar`, or `--no-sutra` on a target without Java |
| history says *reverted* | the server could not start with the new files: read the server log at that time; fix and redeploy |
| deployed, but the old content is served | the watcher waits for the copy to be quiet (`drishti.packs.reload-debounce`, 750 ms), the watch is `off`, or the new version was refused: look at the pack's row; with `watch: off` use Load/Unload or restart |
| deployed, but the pack is not in Admin → Packs | `--to` is not the folder the server watches, or the pack does not check out (Load shows why) |
| `PermissionError` | the target or backup folder is not writable by you ([8.11](#811-permissions-ownership-and-registry-keys)) |
| new data does not show, or a partition appears half-loaded | wait for the refresh; the layout must match the pack's `ingest:`; copy under a dot name and rename, `_delta_log` last |

## 10. Admin → Artifacts: install and uninstall safely

Everything an administrator installs is a file or folder the server watches: **packs** (`config/packs`, `data/packs/installed`),
**connector files** (`config/connectors`) and the **shipped BI files** (tables and models in `config/tables/<module>`; reports, boards, notebooks
and Python items in `config/rupaka`). **Admin → Artifacts** (`/admin/artifacts`, administrators only) lists them all, says what depends on each before
you touch it, and offers a way out that cannot lose anything: **disable** (keep it, switch it off) or **uninstall** (switch it off and hide it; the file stays
for you to remove, and only what Drishti keeps itself goes to an archive you can restore from). The same dialog opens from **Admin → Packs** (*Uninstall…* on each pack), **Admin → Connectors** and **Admin → BI** (*Shipped
files*). Files you add, edit or delete by hand are still picked up; this page is the careful way.

### 10.1 The list and the impact

![Admin, Artifacts: the Installed tab with kind, status, origin, version and modified time; Disable and Uninstall on each row](img/artifacts/01-list.jpg)

One row per artifact: **Name** (a link to its own page), **Kind** (`pack`, `connector`, or for BI `table`, `model`, `report`, `board`,
`notebook`, `python`), **Status** (`on`, `disabled`, `not loaded`, `problem`), **Origin** (`shipped`, `archive` from a deploy or the registry,
`file`, `ui` saved from the console, `template` written from a pack's template, `application` defined only in the server's configuration),
**Version** (a pack's `version:`; `v1`, `v2`... for a BI file), **Modified** and **Problems** (a pack refused at load, a connector file that does
not parse or whose connection is down, a BI file that does not parse). The filter box (`/`) searches name, title and problems.

Before it offers Uninstall the page asks the server **what would stop working**: a count and the first 25 names per kind of dependant.

| You ask about | It lists |
|---|---|
| **A pack** | packs that extend it; connectors only it uses; BI tables that read its kinds and the models, reports and boards over them; saved searches, monitors, alert rules, measure alerts, subscriptions, workspaces and saved pivots, layouts and reports naming its kinds; shares of its kinds; embed hosts on its kinds |
| **A connector** | the packs that read through it and the kinds each sends; BI tables that scan it and what is over them; saved documents, shares and embed hosts on its kinds; whether a pack's template would write it back |
| **A BI file** | the BI files that name it and what names those, down to six steps; measure alerts, alert rules, subscriptions, workspaces and saved views naming it; embed hosts on the kinds a dataset reads |

It reads references, not free text: a BI file names another by `dataset:`, `report:`, `board:`, `notebook:`, `python:`, `transform:`,
`connector:` or `kind:`; a saved document by the values of its reference keys (`kind`, `entity`, `ref`, `path`, `dataset`, `report`…). Items in other
people's workspaces count (drafts are marked). It is a safeguard for the person about to click: a script that calls a view is not something the
server can see.

### 10.2 Disable, uninstall, restore

**Disable** keeps the artifact where it is and switches it off; it is the way out whenever something depends on it:

| Artifact | Disable does | Enable |
|---|---|---|
| Pack | switches it off for everyone (Admin → Packs → Switch off): its kinds, mnemonics and views disappear; the folder stays. A pack that enabled packs extend is refused unless you tick *Also disable the packs that build on it* (`409 DRS-5041`) | switches it on, and what it builds on |
| Connector | an entry of the switch ledger (the file is not rewritten; its `enabled` decides only while the ledger has no entry); a templated connector can be disabled though not uninstalled | switched on again |
| BI file | hides it from the catalogue (the file stays; the list is `data/admin/bi-hidden.txt`); reports on a hidden dataset cannot run it | shows it again |

![The dialog after Disable instead was refused because lab-child builds on lab-base: the box to switch the packs that build on it off too, and the server's answer, DRS-5041](img/artifacts/03-disabled.jpg)

![The list after disabling lab-base and lab-child: both packs show status disabled and an Enable button](img/artifacts/03b-disabled-list.jpg)

**Uninstall…** first asks for the impact. With nothing depending on it, it offers **Uninstall**. **Drishti never moves, rewrites or deletes your files**
(a connector file, a pack folder of the site's folders, a BI or table file of the site): Uninstall **switches the artifact off and hides it**
(a pack is switched off, a connector is hidden by an override and switched off in the switch ledger, a BI file joins the hidden list) and the answer names
the file or folder that still defines it: *`<name>` is switched off and hidden; `<path>` still defines it: remove that file to remove it for good*.
Remove it yourself when you want it gone; **Enable** brings back one you have not removed. What Drishti keeps itself is moved to
`data/uninstalled/<timestamp>-<kind>-<name>/` (`payload/` exactly as it was, and `uninstalled.json`: who, when, what depended on it, where it came
from; setting `drishti.admin.uninstalled-dir`): a pack deployed from an archive (`data/packs/installed`) and a BI file uploaded here
(`data/admin/bi-uploads`, setting `drishti.admin.bi-uploads-dir`). With dependants, **Uninstall is not
offered**: the dialog lists them and offers **Disable instead**, and the server refuses the call too (`409 DRS-5041`). To **take the dependants
along**, tick *Also disable or uninstall what depends on it* and **type the artifact's name** (else `422 DRS-5043`): packs that extend it are
uninstalled (deepest first), connectors only it uses disabled, dependent BI files hidden; people's own saved items stay and say so when opened.
A connector a pack's template names can only be disabled or reset, and a pack named in `DRISHTI_PACKS` cannot be uninstalled here (take it out of
the setting and restart, or disable it): both `DRS-5044`. A connector defined only in `application.yaml` has no file: disable it.

![Uninstall with nothing depending on it: the dialog says so and that the artifact goes to the archive and can be restored](img/artifacts/04-uninstall-unused.jpg)

**The Uninstalled tab**: **Restore** moves an archive back where it came from (always a folder Drishti keeps; an archive of one of your own
files is refused with the path to copy it back from yourself) and the watchers pick it up; if the name exists again it is refused
(`409 DRS-5042`) unless you choose **replace** and type the name (the one in the way is archived first). What was switched off with it stays off
until you **Enable** it. **Delete permanently** removes an archive for good (type its name). **Retention**: archives older than
`drishti.admin.uninstalled-keep` (30 days; `0` keeps them) are removed once a day, each audited; back up `data/uninstalled` with `data/` to keep
them longer. Keep `data/uninstalled` and `data/packs/installed` on the same disk so an uninstall is one atomic move.

![The Uninstalled tab: the archive of scratch-conn with who uninstalled it, when and what depended on it, and Restore and Delete permanently](img/artifacts/05-uninstalled.jpg)

### 10.3 Install

The *Install* section has three cards: **a pack** (links to Admin → Packs → Deploy an archive, [9.1](#91-deploy-an-archive)); **a connector**
(Admin → Connectors → New connector, tested before it is saved); **a BI file** named `<name>.<kind>.yaml` (`table`, `model`, `report`, `board`,
`notebook`, `python`): **nothing is written yet**, the server checks the name, UTF-8 text up to `drishti.admin.bi-upload-max-bytes` (1 MiB), YAML
with a mapping at the top, the file's own key against its name, and the readers' and parsers' errors (warnings do not stop it). If a file of that
name exists the card lists what depends on it; placing it then needs *Replace* and the name typed, and the old file is archived first. The file is
placed atomically (a table or model in `config/tables/<module>/`) and appears in the catalogue at once. A dataset file in BI's old form
(`<name>.dataset.yaml`) is refused with `DRS-9196`: write it as a table and a model and upload those.

![The BI file card after choosing a file: what the server found in it, and the button to place it](img/artifacts/06-rupaka-upload.jpg)

At phone width the list keeps Disable and Uninstall on each row, and the dialogs' choices become full-width buttons.

![Admin, Artifacts at phone width: the list with Disable and Uninstall on each row](img/artifacts/07-phone.jpg)

![Admin, Artifacts at phone width: the dialog for a pack with nothing depending on it, Keep it as it is and Uninstall as full-width buttons](img/artifacts/08-phone-dialog.jpg)

### 10.4 The audit trail, the API and the codes

Every action and every refusal is an audit event (subject `<kind>:<name>`): `artifact-disabled`, `artifact-enabled`, `artifact-uninstalled`,
`artifact-restored`, `artifact-purged`, `artifact-pruned` (the daily job, actor `system`), `artifact-installed` and `artifact-refused` (what and why):

```text
artifact-disabled     pack:lab-base  impact: Packs that extend it (1), Connectors only it uses (1), BI tables (1), BI reports (1); choice: with dependants; result: off, kept on disk; also off: [lab-child]
artifact-uninstalled  connector:scratch-conn  impact: nothing depends on it; choice: alone; result: switched off and hidden; the operator's file is untouched
```

The endpoints are under `/api/v1/admin/artifacts` ([API_REFERENCE.md](API_REFERENCE.md#223-administration-artifacts-apiv1adminartifacts)): the list, `impact`,
`disable`, `enable`, `uninstall` (`cascade`, `confirm`), `uninstalled`, `restore`, delete, and `bi/check` (the dry run of a BI upload). **A personal
API token never reaches them** (`drishti.security.token-never`): they are for an administrator at the console (or `curl` with the session
cookie). The codes: `DRS-5040` (404: no such artifact or archive), `DRS-5041` (409: it has dependants; the answer carries the impact),
`DRS-5042` (409: the name exists; choose replace), `DRS-5043` (422: type the name), `DRS-5044` (422: does not apply: a templated connector, a
configured pack, a connector with no file, an invalid BI file). A session, for example:

```text
$ curl -s -X POST .../uninstall -d '{"kind":"pack","name":"lab-base"}'
{ "status": 409, "code": "DRS-5041", "detail": "DRS-5041 pack 'lab-base' has dependants: Packs that extend it (1), …; disable it instead, or choose to take the dependants along" }
$ curl -s -X POST .../disable -d '{"kind":"pack","name":"lab-base","cascade":true}'
{ "ok": true, "note": "switched off; kept on disk", "also": ["lab-child"] }
$ curl -s -X POST .../uninstalled/20261012T142658-connector-scratch-conn/restore -d '{}'
{ "ok": true, "note": "restored to connectors/scratch-conn.yaml", "replaced": false }
```

| You see | Meaning and the first thing to do |
|---|---|
| *Uninstall* is not offered; the dialog says *in use* | read the list; **Disable instead**, or take the dependants along with the name typed |
| The pack is still listed after Uninstall | another loaded pack extends it: uninstall that first (or take the dependants along) |
| An archive is missing | it was older than `uninstalled-keep`: the audit log has an `artifact-pruned` event |
| A BI report is blank after its dataset was disabled | **Enable** the dataset again |
| *administrators only* | only an administrator may use the page; a token cannot |

## 11. Security checklist

The rules a production server must meet, and the checks that enforce them, are in [PRODUCTION_STANDARD.md](../admin/PRODUCTION_STANDARD.md): set `drishti.profile=production` and the server and the console refuse to start while any is broken. Under it the first administrator ([2.7](#27-sign-in-change-the-admin-password-first-views)) also needs `DRISHTI_SEED_ADMIN=true` (the safe default is off) with your own `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD`.

Work through this for every shared installation. Each item says how to check it.

### 11.1 The checklist

Size the console's connection pool and its open files before go-live ([5.6a](#56a-sizing-the-consoles-connections-to-the-server)):

0. **Console open-files limit at least 4096** The shipped console service file already sets it (`LimitNOFILE=65536`); check it only if you start the console another way (a shell: `ulimit -n 4096` or more before the start; your own service: `LimitNOFILE=4096` or more). Check on the running console: `grep 'Max open files' /proc/<console pid>/limits` shows the soft and hard limit (both 4096 or more), and `systemctl show <console service> -p LimitNOFILE` shows the service's.

1. **Server security on.** `DRISHTI_SECURITY_ENABLED=true` and `DRISHTI_TOKEN_SECRET` at least 32 bytes. Check: `curl -s
   localhost:18480/api/v1/sources` answers `{"title":"unauthenticated","status":401,"code":"DRS-5010","detail":"missing bearer token"}`.
2. **Console sign-in on.** `DRISHTI_AUTH_ENABLED=true`, `DRISHTI_SESSION_SECRET` at least 32 characters, the same `DRISHTI_TOKEN_SECRET` as the
   server. Check: a private window opening the console goes to the sign-in page. Disabling or demoting someone takes effect within
   `auth.recheck_seconds` (10); signing out ends the session on the server.
3. **The development admin is gone.** Compose never creates it. Elsewhere sign in as `drishti-dev-admin`, create your own admin, change or
   disable the development one. In production give `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD` for the first start (the first
   administrator), then remove the two lines ([2.7](#27-sign-in-change-the-admin-password-first-views));
   never `DRISHTI_SEED_ADMIN=false` on an empty store, which then has no administrator at all. Check:
   no default-password warning; `/api/v1/admin/status` reports `"defaultAdminPasswordInUse": false`.
4. **Single sign-on (optional).** `DRISHTI_OIDC_ENABLED=true`, `DRISHTI_OIDC_ISSUER` (https) and `DRISHTI_OIDC_CLIENT_ID` on both processes,
   `DRISHTI_OIDC_CLIENT_SECRET` and `DRISHTI_OIDC_REDIRECT_URI` on the console, and the group-to-role map `drishti.security.oidc.role-map` on the
   server ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)).
5. **Roles and masks.** Review `drishti.security.roles` and what the packs add; keep `drishti.security.redact` listing every field that roles
   without raw access must not see (they read `•••` everywhere: views, search, type-ahead, alerts; a mask hides only the field it names,
   [CONFIGURATION.md](../admin/CONFIGURATION.md#field-masks)).
6. **Authoring.** `DRISHTI_STUDIO_SAVE=false` except in an authoring environment; keep `DRISHTI_SUTRA_REVIEW=true` and
   `DRISHTI_SUTRA_FOUR_EYES=true` so every change is approved by a second person.
7. **Demo source off**: `DRISHTI_DEMO_ENABLED=false`.
8. **Network.** Only the proxy reaches the console; only the console reaches the server's `/api`; only monitoring reaches `/actuator`;
   `SERVER_ADDRESS=127.0.0.1` when they share a host; `docker compose ps` shows no `0.0.0.0:18480`.
9. **TLS** at the proxy, `DRISHTI_SECURE_COOKIE` left `true` ([11.3](#113-tls-and-the-reverse-proxy)).
10. **Secrets** only in a `0600` environment file or your secret store, never in `application.yaml`, an image or a repository. No password in a
    sample is one to keep (`DRISHTI_PG_PASSWORD`, `DRISHTI_SEED_PASSWORD`); `DRISHTI_METRICS_TOKEN` long and random.
11. **The token secret** protected and rotated as a master key (11.2).
12. **Backups** ([section 17](#17-backups-and-restore)), **lake maintenance** scheduled ([section 16](#16-lake-maintenance-and-scheduling)),
    **monitoring** scraping with the metrics token and alerts set ([section 13](#13-monitoring-and-health)).
13. **Business intelligence**, if used: `drishti.analytics.query.store-dir` (`DRISHTI_ITEMS_STORE`) on a local disk with room for the dates in use (it can
    be deleted and rebuilt), `drishti.analytics.query.memory-limit` (768MB) and `threads` inside the host's memory next to the heap, the query limits
    left on (`timeout`, `max-rows`, `max-concurrent`), `config/rupaka` in version control, `drishti.bi.poc.enabled` left `false`. Check: `GET
    /api/v1/bi/engine` as a `bi-admin` shows the limits; `GET /api/v1/bi/poc/bench` answers `404`.
14. **AI and MCP stay off unless wanted** (`drishti.ai.enabled`, `drishti.mcp.enabled`): switch them on only with provider files in `config/ai`
    whose keys are `${ENV}` references, the policy limits set (`drishti.ai.policy`: `per-user-per-day`, `cost-per-user-per-day`,
    `mask-redacted: true`) and an outbound proxy if the host needs one ([DATA_GUIDE.md section 10](DATA_GUIDE.md#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers)).
    Check: `GET /api/v1/admin/ai` shows `enabled` as intended and `keySet` per provider, never a key.
15. **Embedding stays off unless wanted** (`drishti.embed.enabled`): each host application registered with exact origins
    (`allow-wildcard-origins` stays `false`), the narrowest scopes and kinds, and a secret kept by its backend only. Check: Admin → Embedded views
    lists only the applications you expect.

### 11.2 The token secret is a master key

`DRISHTI_TOKEN_SECRET` signs every token the console hands the server (HS256), and the server accepts **any token signed with it**: whoever holds
it can mint a token for any user name, with any role, `admin` included, without the console or a sign-in. Treat it like a database root password.

- **Protect it.** `openssl rand -hex 32`; a `0600` environment file or a secret store on the two hosts that need it; never in `application.yaml`,
  an image, a repository, a chat or a ticket; never shared across environments. Keep the server's `/api` unreachable except from the console, so a
  leaked token cannot be used from elsewhere.
- **Rotate it** on a schedule (every 90 days is common), when someone who knew it leaves, and at once on any suspicion: generate a new value, put
  it in both environments, restart both together. Every token signed with the old one stops working: users sign in again; a client that minted its
  own tokens needs the new secret. Personal API tokens (`drk_...`) are not signed with it and keep working: revoke them in **Admin → API tokens** if
  the leak could have reached them. There is no overlap window: plan the restart for a quiet moment.
- **Limit the damage.** Tokens expire (the console mints short ones), a leaked secret does not; after a suspected leak review **Admin → Audit
  log**, where actions are recorded under the user name in the token, even a made-up one.
- **Avoid sharing it further.** Single sign-on moves who may sign in to your identity provider; a reading client uses a personal API token (one
  real user, read-only, revoked on its own); machine access goes through a gateway that authenticates the caller and mints nothing. A secret per
  environment and a vault that hands it to both processes at start are the practical hardening.

### 11.3 TLS and the reverse proxy

Terminate TLS at a reverse proxy in front of the **console**; users never need the server.

| Path | Expose to users? | Why |
|---|---|---|
| console `:17480`, everything | yes, through the proxy | the whole user interface and its live channel |
| server `:18480/api/v1/...` | no | the console calls it; with security off it trusts anyone |
| server `:18480/actuator/...` | no; monitoring only | with security on only `/actuator/health` is open; the rest needs an admin token or `DRISHTI_METRICS_TOKEN`. `MANAGEMENT_SERVER_PORT=18481` serves it on its own port |
| server `:18480/api/docs`, `/api/docs/ui` | no (developers) | the OpenAPI description and Swagger UI; with security on, any user's token |

**Live updates through a proxy.** Each browser holds one long-lived Server-Sent Events connection to the console (`/api/channel`), shared by all its
tabs. The proxy must **not buffer** (the console sends `X-Accel-Buffering: no`), its **read timeout** must be well above the 15-second heartbeat, and
it must use HTTP/1.1 to the console. An nginx example:

```nginx
server {
    listen 443 ssl http2;
    server_name drishti.example.org;
    ssl_certificate     /etc/ssl/drishti/fullchain.pem;
    ssl_certificate_key /etc/ssl/drishti/privkey.pem;

    location / {
        proxy_pass         http://127.0.0.1:17480;
        proxy_http_version 1.1;
        proxy_set_header   Host              $host;
        proxy_set_header   X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header   X-Forwarded-Proto $scheme;
        proxy_set_header   Connection        "";
        proxy_buffering    off;          # live updates
        proxy_read_timeout 1h;           # long-lived event streams
    }
}

server {
    listen 80;
    server_name drishti.example.org;
    return 301 https://$host$request_uri;
}
```

Check from outside: `curl -sI https://drishti.example.org/healthz | head -1` shows `HTTP/2 200`.

**At a URL sub-path** (`https://intranet.example.org/drishti/`, the console sharing a host with other applications): set the console's
`server.base_path` (`DRISHTI_CONSOLE_BASE_PATH=/drishti`, [CONFIGURATION.md](../admin/CONFIGURATION.md#the-consoles-url-sub-path-serverbase_path))
and restart it. The proxy may forward the path as it is (`proxy_pass http://127.0.0.1:17480;`) or strip the prefix
(`proxy_pass http://127.0.0.1:17480/;`): the console accepts both, and every link, script, API call, live stream, redirect and cookie it
sends names `/drishti/...` (cookies get `Path=/drishti`, so they never reach the host's other applications).

```nginx
    location /drishti/ {
        proxy_pass         http://127.0.0.1:17480;     # the path as it is; the console takes /drishti off itself
        proxy_http_version 1.1;
        proxy_set_header   Host              $host;
        proxy_set_header   X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header   X-Forwarded-Proto $scheme;
        proxy_set_header   Connection        "";
        proxy_buffering    off;
        proxy_read_timeout 1h;
    }
```

Check: `curl -sI https://intranet.example.org/drishti/login | head -1` shows `HTTP/2 200`, and the page source has
`<meta name="drishti-base" content="/drishti">`. The console still answers on its own port without the prefix (`http://host:17480/login`), so the
health checks need no change.

- **Cookies** are `Secure` by default: keep `DRISHTI_SECURE_COOKIE` unset once TLS is in place. The session cookie is `HttpOnly`,
  `SameSite=Lax` and holds only a signed reference to a session the server keeps.
- **Cross-site requests.** The console refuses a `POST`, `PUT`, `PATCH` or `DELETE` whose `Origin` (or `Referer`) is not the console itself
  (`403 DRS-5002`), and JSON not sent as `application/json` (`415`). It compares with the `Host` header, so keep `proxy_set_header Host $host;`; if
  your proxy changes the host, list the public origin in `auth.allowed_origins` (`[https://drishti.example.org]`) in
  `drishti-console/config/application.local.yaml`.
- **Compressed pages and secrets.** The console gzips its pages and answers, except those that carry a token, ticket, client secret or signed
  address: they are sent `Cache-Control: no-store, no-transform`, and `no-transform` is never compressed. A proxy in front must honour
  it too. The console puts no CSRF token in its pages (it checks `Origin`). If one is ever added, it is masked per response (the token XOR a fresh
  random pad, sent with the pad), or the page that carries it is sent `no-transform`.
- **Content security policy** is strict and set by the console (`script-src 'self'`, no inline scripts or styles): do not add or loosen one at the
  proxy. Every asset is vendored, so the console works with no internet access.
- **Single sign-on** behind a proxy: set `DRISHTI_OIDC_REDIRECT_URI=https://drishti.example.org/auth/oidc/callback` and register exactly that URL
  with the identity provider (otherwise the console may build `http://127.0.0.1:17480/...`).

**The second site of GenUI code panels.** Only when `drishti.genui.layers` includes `code`: code panels run in a frame of their own site, so
they need a second https host name that is not the console's, pointed at the console, with its own certificate
(`drishti.genui.sandbox.origin`; the console's public origins in `drishti.genui.sandbox.console.origin`). The console serves only the frame
path on that host. The proxy passes the `Host` header of that site through unchanged, and nothing else of the console is reachable by it. The
frame carries no cookie. Health row `genui.sandbox` says whether the sandbox can run and why not; while it cannot, code panels are refused and
the rest of the application works ([GENUI_GUIDE.md section 13](GENUI_GUIDE.md#13-applications-a-folder-of-pages-versions-review)).

### 11.4 What leaves the server: Ask, the access log and AI

- **The access log.** Every answered read is a row in `drishti_access` (about 150 bytes): 200 people opening 300 views a day add about 60,000
  rows a day, 5.4 million over the default 90 days (1 to 2 GB on PostgreSQL with indexes). For heavier use put the identity database on
  PostgreSQL or shorten `drishti.access-log.keep-days`. If writes fall behind, events queue in memory (`drishti.access-log.queue`, 100,000) and
  beyond that are dropped and counted (Admin → Access shows it). To keep it longer, export it on a schedule (`GET
  /api/v1/admin/access?from=…&limit=5000`) before it is pruned.
- ***Ask about this page*** is off by default; on, it sends text to the model endpoint you configure. With `values: labels-only` (the default) the
  prompt holds the page's labels, the glossary, the pack's guide text and the question, no value; with `values: shown` also the page's sentence
  with the figures the asking user may see. A masked field is never in it. The model gets no tools; document values are marked untrusted data.
  The question is written to the access log (action `ask`) unless `log-questions: false`; answers only with `log-answers: true`. The model, endpoint
  and key are a provider file (`config/ai/<name>.yaml`, the key as `${ENV}`; [ADMIN_GUIDE.md › 27 AI: model providers and MCP servers](ADMIN_GUIDE.md#27-ai-model-providers-and-mcp-servers)); an endpoint you do not control sees every
  question. If it is down the drawer says so (`DRS-4008`).

## 12. Collaboration, reports and people's data

### 12.1 Scheduled reports

People schedule searches delivered as CSV ([USER_GUIDE.md](USER_GUIDE.md#scheduled-reports)). Files go to `DRISHTI_REPORTS_DIR` (`./data/reports`),
one folder per user and report; nothing prunes it (`find data/reports -mtime +30 -delete`). Allowed webhooks are the URL prefixes in
`drishti.reports.webhooks` (empty: none). With several servers on one identity database set `DRISHTI_REPORTS_ENABLED=false` on all but one, or
each report runs once per server. Audited: `report.save`, `report.run` (`ok` or `failed`), `report.delete`; a failing report does not affect
Health (its owner sees the error on the Reports page).

### 12.2 Collaboration email and the outbox

Shares can be emailed ([ARCHITECTURE.md §31](../architecture/ARCHITECTURE.md#31-collaboration-write-back-and-approvals)). Off until all three are set (the server refuses to start with email
on and sign-in off): `drishti.security.enabled: true`, `drishti.collab.console-url` and an SMTP server:

```bash
export DRISHTI_CONSOLE_URL=https://drishti.example.com
export DRISHTI_MAIL_FROM=drishti@example.com
export SPRING_MAIL_HOST=smtp.example.com SPRING_MAIL_PORT=587 SPRING_MAIL_USERNAME=drishti SPRING_MAIL_PASSWORD=...
export SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=true
export SPRING_MAIL_PROPERTIES_MAIL_SMTP_CONNECTIONTIMEOUT=10000 SPRING_MAIL_PROPERTIES_MAIL_SMTP_TIMEOUT=10000
export DRISHTI_COLLAB_EMAIL_ENABLED=true
```

Then `POST /api/v1/admin/collab/mail-test` mails the signed-in administrator (or `503 DRS-7012` with the SMTP reason). **What is sent**: one message
per person a share reaches who has an address (`User.email`, set by an administrator or the identity provider) and has not turned share mail off:
the sender, the kind and id, the panel and date, the note as that person may read it (masked values `•••`) and the link. A pack whose identifiers are
sensitive sets `drishti.collab.packs.<pack>.email.content: link-only`. The message is built when sent, so a person whose role was removed gets
nothing (*cancelled*). Notices for one person inside `email.coalesce-window` (10 s) go as one digest; nobody is mailed about their own shares, nor
more than `limits.mails-per-recipient-per-hour`.

**The outbox.** The row is written in the share's own transaction; a worker on each server (`outbox.enabled`) claims due rows under a lease, so
several servers never send one twice. A failure retries after `outbox.backoff`, doubling to `outbox.max-backoff`; an SMTP refusal (5xx, a malformed
address) or the `outbox.max-attempts`th failure makes a **dead letter**; sent rows go after `outbox.keep-sent-days`. A mail-server outage needs no
action: rows wait and go out when it returns.

```bash
curl -s -H "Authorization: Bearer $ADMIN" 'http://localhost:18480/api/v1/admin/collab/outbox?state=dead'        # counts and rows
curl -s -X POST -H "Authorization: Bearer $ADMIN" http://localhost:18480/api/v1/admin/collab/outbox/42/retry   # send a dead letter again
```

Rows show recipient, template, share, attempts, next attempt and last error, never the message; `state` is `pending`, `sending`, `sent`, `dead` or
`cancelled`. Alert on `drishti.collab.outbox{state="dead"} > 0` and on a growing `pending`. The causes of a mail that never arrives:
[21.5](#215-sharing-email-and-chat).

### 12.3 Retention, legal holds and the compliance export

Nothing in the collaboration record is destroyed by default (`retention.keep-days: 0`); comments are never deleted by their authors or moderators
(retract and hide change what readers see; every revision stays). Everything here is also on **Admin → Collaboration** (`/admin/collab`: holds,
the export, verify, the retention dry run, the mail outbox with *Send again* and a test mail).

**Retention.** Days in `application.yaml`, most specific first: `drishti.collab.retention.kinds.<kind>`, `drishti.collab.packs.<pack>.retention-days`,
`retention.keep-days`. A daily job removes whole threads whose last activity, and shares whose creation, is older (one audit event each,
`collab.purge.thread` with the thread's final hash, `collab.purge.share`), never what a legal hold covers. Look first:

```bash
curl -s -X POST -H "Authorization: Bearer $ADMIN" 'http://localhost:18480/api/v1/admin/collab/retention/run?dryRun=true'
# {"dryRun":true,"threadsPurged":12,"sharesPurged":30,"threadsHeld":2,"sharesHeld":1}   "held" = past retention but kept by a hold
```

**Legal holds** need the `compliance` power (an administrator is not enough). A hold has a scope (`entity` = kind and id, `kind`, `user` =
everything the person wrote, sent or received, `thread`, or `all`), a reason and an optional date range; place and release are audited:

```bash
curl -s -X POST -H "Authorization: Bearer $COMPLIANCE" -H 'Content-Type: application/json' http://localhost:18480/api/v1/admin/collab/holds \
  -d '{"scope":"entity","kind":"economy","id":"CAN","from":"2026-09-01","to":"2026-09-30","reason":"case 4411"}'
curl -s -H "Authorization: Bearer $COMPLIANCE" 'http://localhost:18480/api/v1/admin/collab/holds?active=true'
curl -s -X DELETE -H "Authorization: Bearer $COMPLIANCE" http://localhost:18480/api/v1/admin/collab/holds/7     # release
```

An administrator's permanent removal of a thread (`DELETE /admin/collab/threads/{id}`) answers `423 DRS-7010` while a hold covers it.

**The export (eDiscovery)** is a job: ask, poll, download once.

```bash
curl -s -X POST -H "Authorization: Bearer $COMPLIANCE" -H 'Content-Type: application/json' http://localhost:18480/api/v1/admin/collab/exports \
  -d '{"from":"2026-09-30","to":"2026-09-30","kind":"economy","id":"CAN"}'          # 202 {"id":"…","state":"queued"}
curl -s -H "Authorization: Bearer $COMPLIANCE" http://localhost:18480/api/v1/admin/collab/exports/ID          # state: queued|running|done|failed
curl -s -H "Authorization: Bearer $COMPLIANCE" -o export.zip http://localhost:18480/api/v1/admin/collab/exports/ID/download
```

Filters: `from`/`to`, `kind`, `id`, `user`, `includeShares`, `includeThreads`. The zip holds `shares.jsonl`, `threads.jsonl` (every revision,
**unscrubbed**: this is the record), `chains.jsonl` (each thread's first and last hash and whether its chain verified), `holds.jsonl`,
`inbox.jsonl`, `outbox.jsonl` (delivery rows, never a body), `README.txt` and `manifest.json` (filters, who, when, counts, version, and the SHA-256,
size and lines of every file). One export runs at a time per server (a queue of 8); only the person who asked downloads it, once; it is deleted then
or after `export-keep`, and a restart forgets an unfinished job. **Keep the manifest and `chains.jsonl` in the firm's archive**: a later export that
disagrees on a thread's hashes proves history was rewritten (evidence, not prevention).

**Verify.** `GET /admin/collab/verify?thread=th_…` recomputes one chain, checks the live rows against their revisions and the head against its
seal (`{ok, steps, firstHash, lastHash, problem}`); without `thread` it checks every thread and share in bounded memory, plus the holds and the audit
trail, and lists the failures (capped by `maxProblems`), naming the revision that changed.

**Where the record lives** (and so what to back up): `drishti.collab.store: content` (the default) keeps threads, shares, inbox, outbox, holds and
seals in the content store (`data/fstore`, the `drishti_content` table or the bucket); `jpa` in the identity database's `drishti_share…`,
`drishti_comment…`, `drishti_collab_hold` tables; `file` (one server) as JSON-lines files under `drishti.collab.dir` (back up all but `exports/`).
A restored store needs no repair: the chains verify against the manifest you kept.

### 12.4 Watermarked snapshots

`drishti.collab.snapshots.enabled` (`false`) lets a sender tick **Include a picture**: the server draws a PNG of the view or panel and attaches it to
the share and, with `email.content: comment`, its email. Read this before turning it on:

- **An image leaves the application's controls**: masked fields are `•••`, but a picture can be forwarded and kept with no rights check. A pack whose
  figures must never leave sets `drishti.collab.packs.<pack>.snapshots.enabled: false` (`403 DRS-7015`).
- **Least privilege**: one picture serves every recipient, so it is drawn for the most restrictive of them; its rights are frozen when the share is
  made, so a redraw can only get more restrictive.
- **Watermark**: the sender, the recipients (a count, or names with `snapshots.recipients: names`), the time, the business date or "live", the
  generation and the link, in a band and tiled diagonally. Each picture produced or served writes an access-log row, action `export`.
- **Resources**: headless, the JDK's logical fonts (a JDK with its font libraries, as the standard images have), bounded by `snapshots.timeout`,
  `max-bytes`, `width` and `max-height`, two at a time, cached for `cache-ttl`. A picture that cannot be made refuses the share (`503 DRS-7016`); a
  digest email carries none.

### 12.5 Chat bridges (Teams, Slack, webhooks)

A bridge posts a share, comment or mention to a chat channel as **a sentence and a link**. The note is written as the role `bridges.render-as` would
read it (the bundled `viewer`, no `raw`: masked values read `•••`); name a raw role there only for a restricted channel. A `link-only` pack's posts
carry no id, panel or note. Posts go through the outbox (retries, dead letters), so an outage delays them and never loses one. Set one up (Teams: a
*Workflows* "post to a channel when a webhook request is received", or an incoming webhook; Slack: an app with an incoming webhook; generic: any
HTTPS endpoint that checks the signature):

```bash
export BRIDGE_ECON_TEAM_URL='https://...the webhook URL...'      # a credential: environment only
export BRIDGE_AUDIT_URL=https://hooks.example/drishti BRIDGE_AUDIT_SECRET=...   # a json bridge also needs a signing secret
```

```yaml
drishti.collab:
  console-url: https://drishti.example.com
  bridges:
    enabled: true
    allow: [https://prod-00.westus.logic.azure.com/, https://hooks.example/]   # the URL must start with one of these; empty = nothing posts
    webhooks:
      - name: econ-team
        format: teams                      # or slack
        url-env: BRIDGE_ECON_TEAM_URL
        routes:
          - { packs: [world-economy], events: [share, comment] }
      - name: audit
        format: json
        url-env: BRIDGE_AUDIT_URL
        secret-env: BRIDGE_AUDIT_SECRET
        routes: [{ kinds: [economy], events: [mention] }]
```

`GET /api/v1/admin/collab/bridges` says per bridge `usable`, or which variable is unset or that the URL is not under `allow`; `POST
/api/v1/admin/collab/bridges/econ-team/test` posts a data-free message (`503 DRS-7013` says why it failed). Route `share` to a channel only when
everyone in it may know a share happened. The **signed webhook** (`format: json`) posts `{schema: "drishti.bridge/1", event, id, product, headline,
kind, entityId, panel, asOf, note, link, at}` with `X-Drishti-Event`, `X-Drishti-Delivery` (the outbox number: drop repeats), `X-Drishti-Timestamp`
and `X-Drishti-Signature: sha256=<hex>`, the HMAC-SHA256 of `<timestamp>.<raw body>`; the receiver recomputes it over the exact bytes, compares in
constant time and rejects an old timestamp. **Limits**: `bridges.per-minute` per bridge, `bridges.timeout`, redirects never followed (use the final
URL), the answer's body never read, the URL and secret never logged. Audit: `collab.bridge.post`, `collab.bridge.dead`, `collab.bridge.test`. A
changed URL or secret needs a restart.

## 13. Monitoring and health

### 13.1 The endpoints

| URL | Auth (security on) | Answers | Use it for |
|---|---|---|---|
| `GET :18480/actuator/health/liveness` | none | `{"status":"UP"}` | restart the process if it fails |
| `GET :18480/actuator/health/readiness` | none | `{"status":"UP"}` | send traffic only when up (the image's health check) |
| `GET :18480/actuator/info` | admin or metrics token | build version and time | which version runs |
| `GET :18480/actuator/prometheus` | `Authorization: Bearer $DRISHTI_METRICS_TOKEN` (or admin) | Prometheus metrics | scraping |
| `GET :18480/api/v1/health/live` | token | live streaming numbers | a quick latency check |
| `GET :18480/api/v1/admin/health` | admin | everything in one answer | **Admin → Health**, deep checks |
| `GET :18480/api/v1/sources` | token | each connector and its health | which source is down |
| `GET :18480/api/v1/sutras/problems` | token | Sutra problems, `{}` when none | broken Sutras |
| `GET :17480/healthz` | none | `{"status":"UP"}` | the console answers (liveness) |
| `GET :17480/readyz` | none | `{"status":"UP","server":"reachable"}`, or `503` | the console reaches the server (readiness) |

With security on, read the token-protected ones through the console's Admin → Health, or from monitoring through the actuator. From a terminal,
`python3 tools/drishti.py server health` (exit 1 unless OK), `server smoke` and `doctor` print the same.

**What readiness waits for.** Readiness is `DOWN` until the node has joined its cluster, each enabled engine's newest date is open, the shards
it owns are built and no connector is still starting, so the reference data a view or a check needs is there before traffic arrives. The wait
for connectors ends after `drishti.node.readiness.connectors-wait-seconds` (120) and then says which are still starting.
`GET :18480/api/v1/admin/health` names the same as `ready`, `readyWaitingFor` and `connectorsStarting`. Each gate can be turned off
(`drishti.node.readiness.joining`, `.engines`, `.shards`, `.connectors`). Never point a restart check at readiness.

### 13.2 Admin → Health

The **Admin → Health** page (`/admin/health`, refreshed by itself) shows the overall status, each connector's state, traffic, latency, connection
pool and last error, each pack's connectors and Sutra problems, the live numbers, **Pages** (per kind of any pack, the views built in the last ten
minutes with p50, p95 and p99, slowest first: the screen to look at when users say a page is slow), **Activity** (requests a minute and their
average time over 30 minutes), **Busy protection** ([14.7](#147-busy-protection-refuse-politely-never-fall-over)), **Disk**, **Alerts**, temporary
folders, retries and the console watch. The data behind it:

```bash
curl -s localhost:18480/api/v1/admin/health | python3 -m json.tool | head -40
```

```json
{
    "status": "UP",
    "summary": { "packsWithProblems": 0, "failedToStart": 0, "sourcesDown": 0, "sourcesDegraded": 0, "sources": 18, "packs": 13 },
    "server": { "version": "…", "uptimeSeconds": 6916, "java": "25.0.4.1", "heapUsedMb": 121, "heapMaxMb": 15640, "threads": 75, "cpus": 24,
                "directUsedBytes": 9437184, "directMaxBytes": 268435456, "directPercent": 3, "directWarning": false, "ioPoolBytes": 8388608,
                "mappedUsedBytes": 46137344, "mappedBuffers": 12, "openFiles": 412, "maxFiles": 1048576, "deletedOpenFiles": 0 },
    "sources": [
        { "name": "market-store", "status": "UP", "health": "UP", "kinds": ["ir-curve", "repo-curve", "fx-spot", "fx-vol-surface"],
          "live": false, "dated": true, "search": true, "lastUpdate": "2026-09-30T21:04:11Z", "staleAfter": null, "stale": false,
          "reads": { "reads": 4, "found": 4, "errors": 0, "lastError": null, "p50Ms": 11.07, "p99Ms": 18.604 }, … },
        …
    ],
    "packs": [ { "name": "market_data", "kinds": 20, "sutras": 20, "sutraProblems": [], "connectorsDown": [],
                 "connectorsOff": ["ecb-estr-feed", "fred-feed"], "status": "UP", … }, … ],
    "sutras": { "hotReload": "WATCHING", "problemFiles": 0 },
    "live": { "frames": 11660, "p50Ms": 0.809, "streams": 0, "p99Ms": 1.198, "topics": 0, "droppedFrames": 0 }
}
```

- **`deployedModules`** lists each module with its state and, under `guard`, one card per surface the module call guard watches: `surface`,
  `state` (`ok`, `failed` or `trying`), `calls`, `faults`, `refused`, `slow`, and when a surface is out, `since`, `until` and the `last`
  error ([6.5](#65-engines-modules-and-editions)).
- **`status`**: `UP`; `DEGRADED` when a source is down, degraded or stale, a connector failed to start (`failedToStart`), a connector file is bad,
  a pack has a problem or the Sutra watcher stopped; `DOWN` when no source is up.
- **`connectors`**: `count`, `failed`, `badFiles` (with the message; the last good configuration keeps running), `watch` (`WATCHING`, `POLLING`,
  `OFF` or `STOPPED: <reason>`: then edits are not picked up until a restart) and `deprecated` (connectors still in `application.yaml`).
- **`sutras.hotReload`**: `WATCHING`, `POLLING` (no file watches left; still picked up), `OFF` (`drishti.rachana.hot-reload: false`) or `STOPPED:
  <reason>` (restart to pick up edits).
- **A source** is `UP`, `DEGRADED` (it serves, but named tables and dates cannot be read, and why, until a read succeeds or the table gets a new
  version) or `DOWN`; `health` is the plugin's own text. `lastUpdate` is when it last received data (null for sources read on demand); `stale` is
  true past its `stale-after`, shown in amber, and views of it show a "behind" banner. A Redis connector is `DOWN` as soon as its connection drops and
  `UP` within a second of Redis answering.
- **A pack** is `DEGRADED` when a Sutra has problems or a connector is down; `connectorsOff` (switched off by configuration) is not a fault.
- **`server`**, what a long run exhausts (the **Memory and files** row): direct memory against its limit (amber from 80%: at 100% every lake read
  fails, [14.3](#143-direct-memory-and-the-diagnostics-of-a-long-run)), mapped files (id maps and other mapped files: outside the heap, resident all the same),
  open files against `ulimit -n`, and descriptors open on deleted files (their disk is not given back until they close). A figure that only rises
  over days is a leak: note it with the time and take `jcmd <pid> VM.native_memory summary`.

#### Stream connectors without their broker: live updates paused

A stream connector (the `kafka`, `activemq` and `rabbitmq` plugins) that is enabled but cannot reach its broker is not failing: the lake snapshot is served and only the live updates wait.

| State on Admin → Connectors / Health | Meaning | Counts as |
|---|---|---|
| **degraded (live updates paused)**, health `DEGRADED: live updates paused: broker not reachable at host:port; retrying` (the same state on Admin → Connectors and Admin → Health) | enabled, settings present, the broker's port does not answer (or answered and was lost) | calm: the connector is up, overall health stays `UP` (no roll-up counts it), readiness `UP`, the module and server start; blotters and record pages serve the snapshot and show the banner *live updates paused* |
| **not configured** | enabled but the setting it cannot run without is missing (`topics`, `destinations`, `queues`) | OK: idle, never an error |
| **down** | the broker answers but the connector fails for another reason (a refused log-in, a TLS fault) | a fault, listed and retried |

The log carries one INFO line when it starts waiting (`broker not reachable at host:port - live updates paused; retrying until it is`) and
one when it connects; the retries between are silent (back-off 1 s doubling to 30 s) and nothing is logged at WARN or ERROR. When the broker
appears the next look finds it and the connector connects, with no restart. A row that says only "live updates paused" is skipped by the node's status and by sweeps.

#### What the health words mean

- **A part** (a connector, pack, engine or module): `UP` (serving), `DEGRADED` (serving, with something impaired, the reason beside it), `SUSPENDED` (held on purpose; new requests are refused) or `DOWN` (not serving).
- **The node**: `UP` (everything serves), `DEGRADED` (something is down, suspended or impaired) or `DOWN` (nothing can serve).
- Admin → Health lists every part in its Components table; the rules are in [LIFECYCLE.md](../architecture/LIFECYCLE.md#7-health-and-stats).

### 13.3 The live numbers

`curl -s localhost:18480/api/v1/health/live` gives `{"streams":0,"topics":0,"frames":11660,"p50Ms":0.809,"p99Ms":1.198}`: open live views, distinct
entities watched, frames sent since start, and the tick-to-frame latency over the last 30 seconds (`drishti.live.window`); the same p99 is in the
console's top bar ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#1-live-updates)).

### 13.4 Prometheus, Grafana and the suggested alerts

```yaml
scrape_configs:
  - job_name: drishti
    metrics_path: /actuator/prometheus
    authorization: { type: Bearer, credentials: "<the DRISHTI_METRICS_TOKEN value>" }
    static_configs: [ { targets: ["drishti-host:18480"] } ]
```

`curl -s -H "Authorization: Bearer $DRISHTI_METRICS_TOKEN" localhost:18480/actuator/prometheus | grep '^drishti_'` lists Drishti's own metrics:
`drishti_view_seconds` (a page's build time, by quantile), `drishti_live_latency_p99_milliseconds`, `drishti_live_streams`, `drishti_live_topics`,
`drishti_live_frames_total`, `drishti_explain_seconds` (an About answer), `drishti_collab_mail_total{outcome}` and `drishti_collab_outbox{state}`,
and with embedding on `drishti_embed_tokens_total`, `drishti_embed_calls_total`, `drishti_embed_refusals_total{code}` and `drishti_embed_streams`
(labelled `app`). Spring's `jvm_*`, `http_server_requests_seconds_*` and `process_*` are there too. Import `deploy/grafana/drishti-dashboard.json`
into Grafana (view p99, views a second, live p99, streams and topics, frames a second, heap).

| Alert | Condition | First look |
|---|---|---|
| Views slow | `drishti_view_seconds{quantile="0.99"} > 0.15` for 5 min | [20.1](#201-source-down-or-slow) |
| Live late | `drishti_live_latency_p99_milliseconds > 40` for 5 min | [20.3](#203-live-latency-high-or-live-views-stop-ticking) |
| Server down | `up{job="drishti"} == 0`, or readiness not `UP` | `journalctl -u drishti-server` |
| A source down | Admin → Health `status` not `UP`, or a source not `UP` in `/api/v1/sources` | [20.1](#201-source-down-or-slow) |
| Broken Sutra | `/api/v1/sutras/problems` not `{}` | [20.2](#202-a-sutra-is-broken-or-an-edit-does-not-show) |
| Heap high | `sum(jvm_memory_used_bytes{area="heap"}) / sum(jvm_memory_max_bytes{area="heap"}) > 0.9` for 10 min | [section 14](#14-memory-caches-and-capacity) |
| Lake maintenance failed | the job exits 1, or an `"event": "failed"` line | the `error` in that line |
| A pool exhausted | `drishti_db_pool_waiting > 0` for 2 min, or `poolsAttention` not empty | [21.6](#216-connectors) |
| A connection held too long | `increase(drishti_db_pool_leaks[1h]) > 0`, or the log line `connection leak suspected` | the stack in that line |
| Message state store cannot write, or full | an ActiveMQ or RabbitMQ connector's health ends `(messages are not acknowledged and come again)`, or `UP (state store over its budget: …)` | free or grow the disk under `state.root`; raise `state.max-gb` |
| Outbox dead letters | `drishti_collab_outbox{state="dead"} > 0` | [12.2](#122-collaboration-email-and-the-outbox) |

### 13.5 Platform metrics and alert rules

Every server samples its caches, memory budget, disk, sources, feeds and loads every `drishti.metrics.sample-interval` (15 s; the disk every
`disk-interval`, 60 s) into gauges exported on `/actuator/prometheus`, and evaluates its own **platform alert rules** against them, with or without
Prometheus. The metrics (one series per cache, pool, folder, source or pack):

| Metric | Labels | Meaning |
|---|---|---|
| `drishti_cache_bytes`, `_limit_bytes`, `_entries`, `drishti_cache_hits_total`, `_misses_total` | `cache`, `owner`, `where` | each cache of Admin → Caches |
| `drishti_memory_budget_bytes`, `_used_bytes`, `drishti_memory_budget_squeezes_total` | `pool` | the one cache budget, and times it was squeezed |
| `drishti_disk_folder_bytes`, `_limit_bytes`, `drishti_disk_free_bytes`, `drishti_disk_guard_bytes` | `folder` | each folder of Health → Disk and its cap; free disk and the guard |
| `drishti_mapped_files`, `drishti_mapped_deleted_files`, `drishti_open_deleted_files`, `drishti_direct_max_bytes` | | (Linux) mappings and descriptors on deleted files; the direct-memory limit |
| `drishti_source_up`, `drishti_source_stale`, `drishti_source_update_age_seconds` | `source` | a connector serving; behind its `stale-after`; seconds since its last data |
| `drishti_feeds_attention`, `drishti_loads_ready_total`, `drishti_loads_last_ready_age_seconds` | `state`, `pack` | expected loads late, missing or failed ([DATA_GUIDE.md](DATA_GUIDE.md#9-the-data-loads-page)); loads ready |
| `drishti_alerts_open` | `severity` | platform alerts open now |
| `drishti_db_pool_max`, `_open`, `_in_use`, `_idle`, `_waiting`, `_longest_borrow_seconds`, `_leaks`, `_timeouts` | `connector`, `type` | each connection pool (the identity database is `connector="identity"`) |

The rules are `config/alerts/platform-alerts.yaml` (`drishti.metrics.alerts.file`, read again when it changes): each names a metric, optional `tags`, a
`divide-by` metric, `aggregate`, `function` (`value`, or `increase` over `window`), `above` or `below`, `for`, `severity` and a `summary`. As shipped:
`cache-near-limit` (95% for an hour), `memory-budget-squeezed` (more than 3 times an hour), `heap-after-gc-high` (85% for 10 minutes),
`direct-memory-high` (80%, critical), `disk-folder-near-cap` / `-at-cap`, `disk-free-near-guard` / `-under-guard` (new dates refused, `DRS-5218`),
`mapped-deleted-files`, `source-down` (5 minutes, critical), `source-stale`, `feeds-need-attention`, `views-slow`, `live-late`, `server-errors`,
`db-pool-waiting` and `member-suspect`. When one opens the server logs it, counts it in `drishti_alerts_open` and tells every enabled user with a
role in `drishti.metrics.alerts.notify-roles` (`admin`) in their inbox, opening **Admin → Health → Alerts**; it closes when the value is back. `GET
/api/v1/admin/alerts` (administrators) has the rules, the open and the recent alerts (`keep`, 200). With Prometheus and Alertmanager load
`deploy/prometheus/drishti-alerts.yaml`: the same rules in PromQL, plus the scrape failing; a site that wants one channel sets `notify-roles` blank.
`drishti.metrics.enabled: false` stops the sampling and the rules.

### 13.6 Connection pools

Admin → Health has a *Connection pool* column per connector (*in use / size, idle, waiting, longest borrow*), the identity database's pool below the
table and a red line when a pool needs attention (`sources[].pool`, `identityPool`, `poolsAttention` in the health answer). Alert on
`drishti_db_pool_waiting > 0` for 2 minutes, `increase(drishti_db_pool_leaks[1h]) > 0`, and `drishti_db_pool_in_use / drishti_db_pool_max > 0.9` for 10
minutes. Sizing them: [14.8](#148-capacity-figures-database-pools-and-bi-scale).

### 13.7 BI runs and BI metrics

**Admin → BI → Runs** (`GET /api/v1/bi/admin/runs`, bi-admin) shows the slots by work class, the run queue, the result store against
`store.max-bytes` (the five largest users), how honest the estimates are, the interactive admission wait p95 over 5 minutes (it should stay in
milliseconds while background runs are busy) and **rollup suggestions** (a question asked as a heavy run `suggest.min-runs` times in
`suggest.window`, with its rollup drafted: *Accept* adds it to the model's draft for review). Results live under `<data>/bi-runs` (back it up or not:
a missing result only makes its run `expired`); settings `config/runs/runs.yaml`. **Admin → BI → BI usage** (`/admin/bi/usage`) sums questions and
SQL per model, the share from the cache, the busiest readers and the Python runner: a model with many questions and few from the cache is the one a
rollup helps.

The BI engine's metrics ([ARCHITECTURE.md §28](../architecture/ARCHITECTURE.md#285-the-query-engine-and-the-plan)): `drishti_bi_query_seconds` (`model`, `layer`),
`drishti_bi_query_rows`, `drishti_bi_cache_requests_total{result}`, `drishti_bi_admission_wait_seconds`, `drishti_bi_refusals_total{code}`,
`drishti_bi_fragment_seconds`, `drishti_bi_sq_active`, `drishti_bi_sq_lag_seconds`, `drishti_bi_sq_mode{mode}`, `drishti_bi_python_seconds`,
`drishti_bi_layer_rebuild_seconds`, and the runs' `drishti.analytics.runs.*`. Alert on `drishti_bi_sq_mode{mode="tick"} > 0` for long (a model over its
maintenance budget), a growing `drishti_bi_refusals_total{code="DRS-9026"}` (a connector failing), and the p95 of `drishti_bi_query_seconds` above
500 ms on the columns layer or 50 ms cached. `GET /api/v1/bi/engine` shows the same live (`admission`, `connectors`, `bus`, `runs`).

### 13.8 Retries: what failed is tried again by itself

Anything that failed to load or lost its connection is tried again without anyone pressing a button, so it works as soon as the cause is fixed:

| Area | What is retried | When |
|---|---|---|
| **Packs** (`drishti.retry.packs.*`) | a pack refused (a clash, a missing `extends`, a bad file) or kept at its last good version | when the packs folder, connector files, the sample switch or the overlay change, **and** on the schedule (needs `drishti.packs.watch` other than `off`) |
| **Connectors** (`drishti.retry.connectors.*`) | a connector that failed to start, and one whose plugin reports `DOWN` (started afresh after a few looks) | on the schedule; a recovered connector serves at once |
| **AI providers**, **MCP servers** (`drishti.retry.ai.*`, `.mcp.*`) | one that cannot be built; an MCP server whose last call failed (closed and connected afresh) | on the schedule |

**The schedule** is exponential backoff with jitter: `initial` 5 s, `factor` 2, `max` 5 min, `jitter` 0.2 (about 5 s, 10 s, 20 s … 300 s). The same
kind of error `permanent-after` (3) times in a row is classed **permanent** and tried once every `max`. `drishti.retry.enabled: false` turns the
timer off; a per-area key overrides (`drishti.retry.mcp.max: 1m`; [CONFIGURATION.md](../admin/CONFIGURATION.md#retry-settings)). Admin → Packs,
Connectors and Health show *failed — next retry in 8 s (attempt 3)* and the last error; `GET /api/v1/admin/retry` returns them all. **Retry
now** (a button, or `POST /api/v1/admin/retry/{packs|connectors|ai|mcp|all}`, `?name=` for one connector; admin role, a token needs `packs:admin`)
tries at once and is audited:

```
$ curl -s -X POST http://localhost:18480/api/v1/admin/retry/packs
{"packs":{"loaded":[],"problems":{"gamma":"kind widget is defined by both pack 'beta' and pack 'gamma' (not loaded)"}},"retry":{ … }}
$ rm -r config/packs/beta                      # the conflict goes; gamma's own folder is untouched
```

The log gets the first failure, then failures 2, 4, 8, … and always the recovery (`RetryBoard : pack 'gamma' recovered after 4 failed
attempt(s)`); the audit log the same events (`pack-retry-failed`, `connector-recovered`, …). Calls to an AI provider or MCP server are always
attempted; the retry keeps `GET /api/v1/admin/ai` honest and reconnects MCP sessions.

### 13.9 Logs

| Process | Where | Notes |
|---|---|---|
| server | standard output (the journal, `docker logs`); with `drishti.logging.file` (`DRISHTI_LOG_FILE`) also that file, rolled at `max-file-mb` (100) and daily, compressed, within `max-total-mb` (1024) and `max-files` (30) | more detail: `LOGGING_LEVEL_COM_ASH_DRISHTI=DEBUG` |
| console | standard output, timestamped | uvicorn at `info`; the access log is off |
| lake maintenance, lake build | standard output; the build also `<lake>/_drishti-lake/runs.log` | one JSON line per table and step |

```bash
journalctl -u drishti-server --since "1 hour ago" --no-pager | grep -E "WARN|ERROR"
docker compose -f deploy/docker/compose.yaml logs --tail 100 server
```

Lines worth knowing: `Started DrishtiApplication` (start-up finished); `Created development admin 'drishti-dev-admin' with the default password`
(first start with no users); `drishti.security.secret must be at least 32 bytes when security is enabled` (the server refused to start);
`auth.session_secret must be at least 32 characters when auth is enabled` (the console refused to start). User actions (sign-ins, user changes, cache
purges, approvals) are in the **audit log**, not the logs: **Admin → Audit log**, or `GET /api/v1/admin/audit?limit=50`.

## 14. Memory, caches and capacity

Nothing grows with the day's data without bound: every cache has a limit you can set. Sizing a server or a cluster for a given load (the heap for
the dates kept open, the planner's formulas, tuning) is in [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md); this section is what an operator watches and changes on one
server.

**The heap defaults** (one table; the server reads its heap in one place and every cache, budget and share is a fraction of it; how the heap, the mapped tier and the temporary folders fit together is in [MEMORY_AND_STATE.md](../architecture/MEMORY_AND_STATE.md)):

| Started by | Default `-Xmx` | Change it with |
|---|---|---|
| `tools/drishti.py start` (and the IDE launchers) | `2g` | `--heap`, or `drishti.launch.heap` in the profile |
| A command of the tools (sutra, module, tables, resolve, lakes) | `1536m` | `DRISHTI_JVM_DEFAULT_HEAP`, or `-Xmx` in the arguments |
| The service unit (`deploy/jvm/server-service.args`) | `4g` | the args file |
| The container (`deploy/docker/ecs/server-entrypoint.sh`) | `8g` | `DRISHTI_HEAP` |
| The stack file (`deploy/stack/stack.yaml`) | per node, `heap:` | the file |

### 14.1 The caches, and Admin → Caches

| Where | Holds | Limit (setting) |
|---|---|---|
| Delta and Iceberg connectors (heap) | days' id maps and promoted columns, recent documents, whole days of small tables | **one memory budget**: connectors that set none share one cache of each, sized from the heap (`id-map-mb` 20%, `columns-cache-mb` 20%, `doc-cache-mb` 5%, `cache-mb` 5%: half the heap in all); one that sets its own keeps it |
| Delta and Iceberg connectors (disk) | id maps memory-mapped (`<data>/cache/<connector>/idmaps`); documents read before (`.../docs`, RocksDB), kept across restarts, keyed by table version | `id-map-disk.*`, `doc-disk-cache.*` ([14.5](#145-disk-caches-per-connector)) |
| Parquet footers | each file's parsed footer | `-Dlake.parquet.footer-cache-mb` (64) |
| Derived connector (grouped pages) | `store: heap`: every page; `store: disk` (a grouped-page connector): each group's totals in memory, members on disk under `<data>/derived/<connector>`, kept across restarts | `max-stream` (100,000) for heap; the disk, 16 dates, for disk |
| Kafka connector | where each entity's latest message is, each id for type-ahead (about 0.4 to 0.5 GB per million entities), recent documents | `cache-mb` (256); `mode: ticks` keeps nothing; `search: false` drops the id index |
| Kafka disk cache | every live message of the day, on local disk (RocksDB, LZ4, oldest files dropped first), one folder per connector | `disk-cache.max-gb` (10), cleared every night at `disk-cache.reset-at` (02:00 New York), `disk-cache.dir` |
| ActiveMQ / RabbitMQ connectors | recent documents; the latest document of every entity on disk (RocksDB, level compaction), synced per `state.durability` (`sync` default, `wal`, `none`); a message it cannot keep is not acknowledged and comes again | `cache-mb` (128); `state.max-gb` (10) under `state.dir` (`./data/state/<connector>`); past it `state.when-full: evict-oldest` (logged, counted in `evicted`) or `warn` |
| Aerospike connector | the kinds' dates, the ids, days of promoted bins | `columns-cache-mb` (1024), kept `columns-seconds` (300) |
| PostgreSQL (a lake, or JDBC query mode) | nothing: every read is a query | `pool-size` (20) |
| Engine | layouts, shape fingerprints, compiled expressions | `drishti.engine.layout-cache-size` (10,000), `fingerprint-cache-size` (100,000), `drishti.rachana.expression-cache-size` (10,000) |
| Live views | the current document of each watched entity | `drishti.live.max-streams` (20,000) |

The heap budget is squeezed first under pressure (`drishti.memory.squeeze-at`, 0.85, halves the connectors' caches), then busy protection makes new
heavy work wait ([14.7](#147-busy-protection-refuse-politely-never-fall-over)). Documents of entities nobody watches are not held. **Disk space**: the
Kafka disk cache never rewrites files, so space comes back when the store passes `max-gb`, at the nightly reset or on a purge (never beyond
`max-gb`); a message-queue state store merges overwritten values away, checks itself every `state.check-seconds` (60) and, with `evict-oldest`,
removes the entities written longest ago down to 90% of its budget: plan about twice `state.max-gb` of disk per connector. A full disk loses no
message: it is not acknowledged and comes again, and health says `DOWN: … (messages are not acknowledged and come again)` meanwhile.

**Admin → Caches** lists **every** cache of the server (the engine's, the connectors', views, BI's, pack access, the mapped id maps), each with where it lives (heap, mapped, disk), its size against its limit, its TTL, oldest entry,
hit rate, freshness and last purge; above them the memory budget and the disk's free space against the guard. A cache with dates has **Dates** and
**Purge a date**; purges run on this server unless **whole cluster** is ticked. A `layoutHitRate` well below 0.99 after warm-up means the data's
shapes vary a lot: raise `layout-cache-size`.

```bash
curl -s localhost:18480/api/v1/admin/caches                       # {"memory":{…},"disk":{…},"caches":[{"name":"engine",…},{"name":"connectors.id-maps",…},…]}
python3 tools/drishti.py server caches purge engine          # or NAME | all; POST /api/v1/admin/caches/{name}/purge, audited cache-purged
```

A purge is always safe: everything is rebuilt from the data at the next read (a Delta connector drops its shared entries, its document cache, its
id-map files and footers; a derived connector its pages, rebuilding the latest date at once while the old pages serve).

### 14.2 Temporary folders

The server's temporary files (DuckDB spill, native libraries, atomic-save scratch, Python transform runs) live in `drishti-<pid>` under
`DRISHTI_TMP_DIR` (`<data>/tmp/server`); the console's (uploads, exports, the static-file cache) in `drishti-console-<pid>` under
`DRISHTI_CONSOLE_TMP_DIR` (`<data>/tmp/console`). Each is removed on a clean stop. A `kill -9` or a power cut leaves the server's one: the next start
leaves it alone and Health lists it for you to delete (the console removes its own leftovers at start). Put the base on a disk with room when DuckDB
spills big queries (`DRISHTI_TMP_DIR=/var/tmp/drishti`), and **start Java with `-Djava.io.tmpdir=<that base>`** (every start command here does):
only the command line moves the folder where DuckDB, RocksDB and CatBoost unpack their native libraries, so without it every unclean stop leaves them
in `/tmp`, whose quota fills. The server also points the JavaCPP library cache at `<base>/javacpp` (`org.bytedeco.javacpp.cachedir`) and turns off its physical-memory cap (`maxPhysicalBytes=0`), once at start. Health lists both folders with their size ([CONFIGURATION.md](../admin/CONFIGURATION.md#temporary-folders-drishtitmp-dir-and-the-consoles-tmp_dir)). The design of the folders: [MEMORY_AND_STATE.md](../architecture/MEMORY_AND_STATE.md).

### 14.3 Direct memory, and the diagnostics of a long run

- **Direct memory.** `-XX:MaxDirectMemorySize=256m` caps the server's off-heap buffers. A channel read into a heap array copies through a
  temporary direct buffer as large as the read, cached on the thread for good unless `jdk.nio.maxCachedBufferSize` is set; many threads reading 8 MB
  column chunks would pin all 256 MB and every lake read would fail with `OutOfMemoryError: Cannot reserve 8192 bytes of direct buffer memory`.
  Drishti's own readers slice heap transfers through a small pool of reusable direct buffers (8 MB in all), and every launcher passes
  `-Djdk.nio.maxCachedBufferSize=262144` so no other library pins more than 256 KB a thread: **set it in any start command of your own**. Kafka
  consumers fetch at most 4 MB (`client.fetch.max.bytes`, `client.max.partition.fetch.bytes` in the connector file raise it). Admin → Health shows
  direct memory against its limit, amber from 80%.
- **Arrow's buffers** (the compute workers' exchange, BI answers as Arrow, Arrow Flight) have their own cap, `-Ddrishti.arrow.max-bytes`; the
  launchers raise `-XX:MaxDirectMemorySize` by Arrow's budget and pass the same figure, from `tools/lake/memory_caps.py` (`--arrow-only`): 512 MB for
  the exchange (`DRISHTI_ARROW_EXCHANGE_MB`) plus Flight's `memory.total-mb` (`DRISHTI_FLIGHT_MEMORY_MB`, 4,096) when its engine is on. The limit is
  256 MB plus the in-memory lake's stores plus Arrow's budget. An ECS task has no Python: set `DRISHTI_ARROW_MB` (and `DRISHTI_LAKE_MEMORY_MB`) to what
  `memory_caps.py --arrow-only` (`--stores-only`) prints ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md#210-operations)). A unit file of your own adds both flags.
- **Diagnostics.** The production launchers (`tools/drishti.py start server` and `deploy/stack` through it, the Docker and ECS images, the unit of [5.3](#53-running-as-services-systemd))
  also start the server with `-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=<folder>/dumps` (a `java_pid<pid>.hprof` about the size of the heap:
  open it in Eclipse MAT or VisualVM; keep room on that disk; at most `drishti.disk.max-dumps`, 2, are kept), a GC log per process rotated at 20 MB with
  five kept (`-Xlog:gc*:file=<logs>/gc-%p.log:…`: whether the heap was filling for hours before a failure), and `-XX:NativeMemoryTracking=summary`
  (`jcmd <pid> VM.native_memory summary`, or `baseline` then `summary.diff scale=MB`; "Other" holds direct buffers). `start server` writes them to
  `<data>/dumps/<node>` and `<data>/logs/gc-server[-<node>]-<pid>.log`, the images to `data/dumps` and `data/logs`. The launcher makes both folders: the JVM does not start when the GC log's folder is missing.
- **Health → Disk** lists every folder Drishti fills (`bi-store`, dumps, `tmp/server`, the connectors' `cache`) with its size
  against its cap and its oldest item, and the free space against the guard: amber at 80% of a cap or under twice the guard, red at the cap or under
  the guard (status `DEGRADED`; a new date that would go under the guard is refused with `DRS-5218`).

### 14.4 The multi-day type-ahead index

Each connector with `index.days` above 1 ([CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiindex--the-multi-day-type-ahead-index)) holds per kind
one dictionary of its distinct ids and one bitmap per day kept.

- **Heap**: about 150 bytes per distinct id plus one bit per id per day (a million ids over ten days: about 150 MB plus 1.2 MB);
  `index.max-memory` (600MB) caps a connector.
- **Disk**: a closed day is about 5 bytes per id (ten days of a million ids: about 50 MB) in `drishti.index.dir` (`DRISHTI_INDEX_DIR`, `./data/index`,
  a local disk kept across restarts); `index.max-disk` (2GB) caps a connector, dropping the oldest days (searches for them fall back to the newest
  day's ids). Days that leave the window, are evicted or reloaded give their disk back at once; files of an earlier run that no longer match, and crash
  leftovers, are deleted at the next start; the folder can be deleted at any time.
- **State**: Admin → Health shows per connector `type-ahead index: 5 days (4 on disk, 0.1 MB), 1,200 ids, 0.3 MB, warm`; `warming (N days to build)`
  means the background build runs (those dates answer from the newest day's ids meanwhile).
- **Reloads**: a data-load signal rebuilds the kept past days, and every `index.reload-every` (10 minutes) each past day is compared with its source
  and rebuilt if it changed. Reload by hand when you cannot wait, when `reload-every` is `0`, or when a past day was restated with no signal: **Admin →
  Connectors → (the connector) → Index** has **Reload** per kind and day, **Reload kind** and **Reload all**; Admin → Health has **Reload index**. One
  reload runs per connector at a time, the old day answers until the new one swaps in, and each is audited.

```text
$ curl -s -X POST $B/admin/connectors/market-store/index/reload -H 'Content-Type: application/json' -d '{"kind":"ir-curve","date":"2026-10-05"}' | jq -c '{queued, reload}'
{"queued":1,"reload":{"running":true,"trigger":"manual","total":1,"done":0,"current":"ir-curve 2026-10-05"}}
```

### 14.5 Disk caches per connector

The Delta and Iceberg connectors keep two caches on local disk, one folder each per connector, both kept across restarts and never the only copy of
anything (delete either and the next reads rebuild it). **The id maps** (`<data>/cache/<connector>/idmaps`): for each table and business date, the
day's ids sorted with the file holding each, so a read opens one file instead of scanning the day; read through a memory map (no heap); Delta keeps
the current and previous version of each table, Iceberg the newest map of each date. **The document cache** (`.../docs`): documents already read, in
a RocksDB per connector, so a second read on the same table version decompresses nothing. Settings, nested or flat, in the connector's file:

```yaml
# config/connectors/market-store.yaml
plugin: delta
settings:
  root: /data/lake
  domain: market
  id-map-disk:
    enabled: true          # false: built in the heap at every start (id-map-mb)
    dir: /fast/drishti/idmaps/market-store   # default <data>/cache/<connector>/idmaps; a local disk, never shared by two servers
    max-gb: 20             # default 5: least recently used maps beyond it are unmapped, then deleted
    idle-release: 30m      # default 30m (at least 5m): a map not read that long is unmapped; its file stays
    ttl: 7d                # default off; at least 24h
  doc-disk-cache:
    enabled: true
    max-gb: 2              # default 1; oldest files first
    ttl: 12h               # default 12h, compacted hourly
    reset-at: "02:00"      # daily clearing, in zone (default America/New_York)
  # flat form: id-map-disk.max-gb: 20
```

**Sizing the id maps: about 75 MB per million ids per table and date.** At 2.3 million ids a day a date's map is about 170 MB, so the default 5 GB
holds about 29 dates of one table; 20 GB about 118. Count every large table and the previous version Delta keeps
for each date reloaded today: raise the cap on a connector that serves long history. Idle maps are released every ten minutes (a release,
not a delete; re-mapping costs a fraction of a millisecond). The cap never evicts a map being read, mapped or read within `idle-release`, written in
the last five minutes, or of a date an engine has open; when one date's map alone is over the cap it is kept and the connector warns once:

```text
WARN  market-store: the id map of ir-curve 2026-10-30 (version 41@1761800000000) is 1.50 GB alone, more than id-map-disk.max-gb (1.00 GB): it is kept
      while in use and the other dates are trimmed; raise id-map-disk.max-gb of market-store to at least 3 GB
```

Leave the **TTL** off unless a folder stays full of dates nobody reads (a dropped map costs a full read of the day's ids later); it counts from the
last use, never drops a connector's latest and previous dates, today's, a date an engine has open or a map being read, and spreads each file's TTL
by ±10%. **Neither cache serves stale data**: both are keyed by the table version (Delta) or the day's fingerprint (Iceberg); a connector looks for a
new version on a data-load signal, else every `refresh-seconds` (10), so after a commit with no signal a read may answer the previous version for up
to that long.

**Reading Admin → Caches to decide**: the connector's row shows `idMapDiskMB` against `idMapDiskMaxGb`, `idMapTtl`, and the maps dropped by reason
(`idMapsEvicted`, `idMapsExpired`, `idMapsReplaced`, `idMapsIdleReleased`); the `connectors.id-maps` row's **Dates** lists every map. Many `evicted
(max-gb)` of dates still read, a warning, or `idMapsInUseOverCap` for long: raise `id-map-disk.max-gb`. A folder full of dates last used weeks ago on
a tight disk: set `ttl` (`7d` or more). A low `docsOnDiskHits` against `docsOnDiskMisses` with `docsOnDiskMB` at its cap: raise `doc-disk-cache.max-gb`.

### 14.6 Admin → Capacity: today against the plan

**Admin → Capacity** (`/admin/capacity`, administrators) answers *are we fine, and for how long?* (it opens there) and *what does a server need?*
(behind **Edit the plan**), both from the single-node planner (`capacity/planner.yaml` in the server's resources; the same formulas as the sizing
workbook, [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)). The planner template is read the first time the page opens (nothing to install or configure; a damaged template stops only this page).

- **The four resources** (heap, RAM, disk, cores), each *room*, *tight*, *short* or *not measured*: the plan's `-Xmx` need against this server's
  `-Xmx`; resident memory with the operating system and the console against the machine; the disk in use against the data folder's disk, with how
  many business days the free space above the guard lasts; the plan's peak requests a second against what the cores answer.
- **Headroom bars** (green, amber past 80%, red short) with a tick where the server is now, each with **Why?** (the sum in words, the formula and
  every figure); **What breaks first**, in a sentence, with its first symptom and fix; **This server now, beside the plan** (rows of the
  newest date, dates open, heap after the last collection, RSS, disk free, people active, requests a second at today's busiest minute, each
  *ok*, *watch* or *act*); **Plan for growth** at ×1, ×1.5, ×2 and ×3 the load; the planner's warnings.
- **Edit the plan**: the inputs (a changed one is yellow; **Reset to defaults**; **Use this server's figures**), the four answers, every result with
  its **Why?**, the settings in three forms (YAML for `application.local.yaml`, the variable, the argument) and the whole JVM command line, each with
  **Copy**. **Download the working (.xlsx)** gives the planner workbook with live Excel formulas, filled with what is on the screen, this server's
  live figures, or both (audited `capacity-workbook-downloaded`).

On a phone the page shows the four states and what breaks first, then the headroom bars; the live table and growth are folded, and
editing the plan, the JVM arguments, the command line, the growth sliders and the download are on a wide screen.

The live figures come from the engines, the JVM (heap after the last collection), the process's `VmRSS` (Linux only), the disk budget and the
request activity; a figure the server cannot tell is left empty, never guessed; the page refreshes every 60 s. The endpoints: `GET
/api/v1/admin/capacity`, `/capacity/live`, `/capacity.xlsx?inputs=plan|live|both&Users=100&…`. From a terminal:

```bash
python3 tools/drishti.py admin capacity                          # the answers, the warnings, the YAML block, the command line
python3 tools/drishti.py admin capacity --live                   # this server's figures through the planner
python3 tools/drishti.py admin capacity --set Users=100 --all
python3 tools/drishti.py admin capacity --xlsx capacity.xlsx --inputs both
```

To calibrate the planner to your servers, change a coefficient in `capacity/planner.yaml` and run `python3 tools/drishti.py admin capacity-workbook` (it rewrites the
workbook, the template and the test vectors; `--check` fails while any is stale).

### 14.7 Busy protection: refuse politely, never fall over

When the server is short of memory or threads, new heavy work waits a moment instead of risking an out-of-memory. Memory counts as short only when
**both** the heap after the last collection that cleaned the old generation is past its level **and** less than `memory-free-min-mb` (768 MB) is left.

| New work | Code when it waits | Waits when | `Retry-After` |
|---|---|---|---|
| a sign-in | `503 DRS-9501` | memory over `memory-refuse-sign-in` (92%) | 45 s |
| opening an engine's date not yet open | `503 DRS-9502` | memory over `memory-refuse-heavy` (85%); the engine's loads full (`load-threads` running, `queued-loads` waiting); the open dates' heap over `open-heap-refuse` (1.2) times their safety net; request handlers full; disk nearly full | 30 s |
| an Export data download | `503 DRS-9503` | memory, request handlers, disk | 30 s |
| a BI run | `503 DRS-9504` | memory, request handlers | 60 s |
| a bulk load of a pack's data | `503 DRS-9505` | memory, request handlers, disk | 120 s |

People already working are never gated (reading an open date, drilling, sorting, exporting what is on screen). An Explain whose **Why it
moved** needs a date not yet open answers everything else (the number, formula, inputs, checks) and marks only that part as waiting, with its
`DRS-9502`, words and `retryAfterSeconds`; the drawer and the full page count it down and ask for it again, as for any busy refusal. A refusal is remembered for its
`Retry-After`, so a crowd gets one answer and one countdown; it lifts sooner when its cause clears. The console says it in place with a ring counting
down, **Try now** and **Cancel**, and tries again by itself three times. The API answers `application/problem+json` with `busy: true`, `work`,
`because` and `retryAfterSeconds`; `drishti.py` waits and retries with `--wait` (on `data get`) or `DRISHTI_WAIT_BUSY=1`; a script should do the same.
The server never forces a stop-the-world collection; it asks for a concurrent cycle at most every 10 s where `-XX:+ExplicitGCInvokesConcurrent` allows.

**Admin → Health, Busy protection** shows the state, each reading as a bar with its warn and wait markers, and the last refusals (also `GET
/api/v1/admin/busy`). **The operator's override**, for an emergency, needs a reason and ends by itself (at most `override-max-minutes`, 240; audited
`busy-override`): **Let everything through** (the server can then run out of memory: for a sign-off that must finish now), **Hold all new heavy work**
(for a planned restart; reading and sign-ins go on) and **Automatic**. From a script, as an administrator in the console: `PUT
/api/v1/admin/busy/override` with `{"mode": "hold", "reason": "planned restart 18:00", "minutes": 30}`. The levels are `drishti.admission.*`
([CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiadmission); `enabled: false` turns the waits off): lower the memory levels on a server that runs
close to its heap with large dates, raise `request-handlers` on a large server of mostly small reads. To prove it on your hardware run the
benchmark's users phase at a small heap with more users than it holds: expect refusals with `Retry-After` and no `OutOfMemoryError`
(BENCHMARK.md).

### 14.8 Capacity figures, database pools and BI scale

- A hosted engine over a large book (a million positions or more) builds each business date once, keeps the file and the finished answers, and can prepare dates ahead. The time one request may take, the dates prepared, the dates kept and the room for answers (`drishti.engine-lib.answers-mb`, `answers-mapped-mb`, `kept-max-gb`) are the engine's and the node's settings; a domain module whose engine serves large books gives its own sizes and checks in its own guide. Admin → Engines, Caches and Hot memory show the result.
- A warm view builds in a few milliseconds (gate: p99 < 50 ms), a cold one in about 14 ms; one topic fans out to 10,000 listeners; live streams are
  capped per server by `drishti.live.max-streams` (20,000); each browser holds one connection to the console. Measured figures:
  [BENCHMARK.md](../admin/BENCHMARK.md).
- File watching shares one operating-system watch service per process: one inotify instance (`fs.inotify.max_user_instances`), one watch per watched
  folder (`fs.inotify.max_user_watches`; raise it when Health says `POLLING`).
- An ActiveMQ or RabbitMQ connector applies one message at a time; with `state.durability: sync` each waits for a disk sync (thousands a second on an
  SSD). Split a heavy feed over several connectors, or use `wal` where losing the last moments before a power loss is acceptable.
- **Database connection pools.** Every database connector, and the identity database on PostgreSQL, has a pool of up to `pool-size` (20;
  [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtidbpool--database-connection-pools)), and the database must accept all of them at once:
  `max_connections >= (the pools of every connector pointing at it + the identity pool + loaders + your own clients) × server instances`. Six
  connectors (120), the identity database (20) and a loader (20) for two servers need 320 plus headroom: PostgreSQL's default 100 is **not** enough
  (the symptom is `FATAL: sorry, too many clients already`). Raise `max_connections`, put PgBouncer (transaction mode) in front, or lower `pool-size`
  or the site default `drishti.db.pool.size`. A pool opens connections only as used; a busy one needs `scan-threads` plus the reads you expect, a
  quiet one 2 to 4. MongoDB, Redis and Aerospike have their own limits (`maxIncomingConnections`, `maxclients`, `proto-fd-max`).
- **BI scale** (`drishti.bi.*`, [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtianalyticsexec--execution-connectors-and-scale)): start with
  `query.max-concurrent` twice the cores, `max-concurrent-per-user` 3 to 4, `exec.per-model-share` 0.5, time limits 30 s interactive and 300 s
  background, `query.memory-limit` half the server's memory (DuckDB spills to the store's scratch), `exec.max-estimated-rows` 200 million,
  `max-fragments` 8 (fewer for a small database), the breaker at 5 failures for 30 s, standing queries `mq.max-subscriptions` 500 and 20 per user. Readers
  with the same effective security share one standing-query group: 500 viewers with 5 distinct securities are 5 evaluations per visual. Any node
  answers any model query; each model's live tables and standing queries have one owner. The 500-viewer load test, against a real server only:
  `./mvnw -pl :drishti-server test -Dtest=ViewersLoadTest -Ddrishti.load.url=http://server:18480 -Ddrishti.load.queries=/path/visuals.jsonl
  -Ddrishti.load.users=rita:…,hana:…` (`-Ddrishti.load.viewers=500 -Ddrishti.load.seconds=120` by default).

### 14.9 Native libraries (BLAS)

Drishti multiplies matrices with **OpenBLAS, bundled** in the server (JavaCPP's `org.bytedeco:openblas`, the Linux and Windows x86-64 builds, about
44 MB of jars, so one artifact runs on both): **nothing is installed on a server**. Where it does not fit the server runs the same sums in **pure
Java**, with the same results (within 1e-12; many-scope sums are exact), only slower; nothing about BLAS can stop the server.

| Platform | BLAS |
|---|---|
| Linux or Windows x86-64, 64-bit Java 25 | **native** when the `openblas` engine is on |
| macOS, Linux or Windows on ARM, any other system; a 32-bit Java; Linux with musl (Alpine) | Java (the shipped images, `eclipse-temurin:25-jre`, have glibc) |

**Off as shipped**: the engine `openblas` (`config/engines/openblas.yaml`) is off, so a server runs the pure-Java kernels and does not load OpenBLAS.
Turn it on per node in Admin → Engines ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)) or `DRISHTI_OPENBLAS_ENABLED=true` after measuring it on your hardware (the
gain depends on how many overlapping sums run at once). OpenBLAS runs
one thread per call (no `OPENBLAS_NUM_THREADS`). The settings: `drishti.native.blas.mode` (`auto`: native where it fits, else Java with a loud
warning; `java`: Java, chosen, silent, and the switch cannot turn it on), `drishti.native.cache-dir` (`<data>/native-cache`, must be writable),
`max-bytes-mb`, `blas.max-call-mb` and `blas.canary-interval` (the self-test against Java, `6h`) ([CONFIGURATION.md](../admin/CONFIGURATION.md)).

**The library is proved in a child process first** (`drishti.native.probe: child`, the default). A fault of a native library ends its process, so the
server never loads OpenBLAS before a short-lived child `java` (the node's one worker supervisor runs it) loaded it, passed the self-test and one
200 x 200 product against Java, and ended normally. A server that finds no verdict for this library, CPU and JVM starts on Java (Health DEGRADED,
"the native library is being checked"), proves the library on one background thread, `drishti-blas-probe`, and then switches to OpenBLAS; a later
start finds the verdict in `<native-cache>/probe-verdict.json` and binds OpenBLAS at once. When the child crashed, timed out or answered wrongly, the
server stays on Java and says so ("the bundled OpenBLAS did not pass its check in a child process (exit 139); Java maths in use"), the same as any
other fallback (the banner, the alert, Health). Nodes of one machine probe one at a time (`<native-cache>/probe.lock`). A new library, CPU model or JVM
is a new key and is proved again; to prove again at once, delete `probe-verdict.json`. `probe: off` binds in the server's process, as before. Switching
the engine on in Admin does the same check first when no verdict fits.

**How to verify**: the start-up log says `BLAS: mode auto, native (bundled OpenBLAS 0.3.26), 1 thread per call` (or `BLAS: mode java, …`); Admin →
Health, *Native libraries*, with every cluster member's binding (`GET /api/v1/admin/health` → `native.blas`); `python3 tools/drishti.py server blas
status`; the metric `drishti_native_blas{path,reason}`. Switch it live from the command line: `server blas java --reason "..."`, `server blas native
--reason "..."` (`--node <id>` for another member). Off is live (calls go to Java; a notice, not a warning); on runs the self-test first and is
refused in words if it fails. **A cluster agrees on one path**: if any member runs on Java, every member sums many scopes on Java (a WARN names the
member), so the figures they combine are the same bits.

**When `auto` falls back to Java** (no bundled build, the cache folder not writable, the library failed to load, the self-test disagreed, a native
call failed): the log has a **WARN banner** `NATIVE BLAS NOT LOADED` with the reason and the fix; Health is **DEGRADED** (never down) and names each
member on Java; a notice stays on Admin → Health and Engines; the platform alert `native-blas-fallback` opens once (`drishti_native_blas_fallback` is 1).
Fix it with a 64-bit Java on Linux or Windows x86-64, a writable `drishti.native.cache-dir`, and the `openblas` and `javacpp` jars in the server's
library folder; or run on Java on purpose with `mode: java`. The native library never runs unguarded: a start-up self-test, argument checks in Java
before every call, a per-call size bound, and any failure or NaN from finite inputs redone on Java with the native path off for the rest of the run.

## 15. Compute workers

Compute workers run Python computations outside the server's JVM: a pool of worker processes per kind of work, the data handed to them as Arrow files
already read and masked as the person who asked, in a locked environment of libraries an administrator approved
([README.md](rupaka/README.md); the module `drishti-compute`). Python people write in BI (python items and visuals,
Python-driven tables, Notebook cells) runs here too, on the pool `python`.

### 15.1 Switch it on

**It is off as shipped**: with `compute.enabled: false` (`config/compute/compute.yaml`) no worker starts and every request is refused with `DRS-9201`
(approvals work either way, so requirements can be reviewed first).

```yaml
# config/compute/compute.yaml
compute:
  enabled: true                 # or DRISHTI_COMPUTE_ENABLED=true
  python: /opt/python3.12/bin/python3   # or DRISHTI_PYTHON; empty: python3 (python on Windows)
```

Restart the server. Its log says `compute: on, node <name>, 1 pool(s): sample 0..4 fork`; **Admin → Python workers** → **Test** on the `sample` pool sums
four numbers on a worker and says which worker answered and how long it took. Everything compute writes is under `<data>/compute/` (`sdk/`, `envs/`
locked environments, `jars/`, `shipped/` wheels and jars, `scratch/` one folder per request, `work/`); nothing goes to the machine's temporary folder.

**The `python` pool** is `isolation: strict`: Linux only (user namespaces and Landlock, kernel 5.13 or later; check with `unshare --user
--map-root-user --net true`), fork mode; on Windows it stays off. Its interpreter must carry exactly the versions of
`config/compute/locks/python.lock` (`DRISHTI_PYTHON` pointing at one, [2.3](#23-the-consoles-python)), or build its locked environment from that lock
(Admin → Python workers → **Build**); the server checks before any run and refuses every run, naming each package, while one differs. To change the
libraries, edit `locks/python.in`, run `python tools/python_lock.py config/compute/locks/python.in --out config/compute/locks/python.lock` on a machine
that reaches the index, and install or build the new versions. `GET /api/v1/bi/python/runtime` and **Admin → BI → BI usage** say whether Python
runs and why not; every run is audited (`python-run`). Size the pool's `workers.max` to the cores you give Python.

### 15.2 Pools, workers and fair scheduling

```yaml
compute:
  pools:
    sample:
      engines: [drishti_engine_python.samples.vectors:VectorEngine]
      environment: { python: "3.12", lock: locks/python.lock, index: site-pypi }   # or: system
      workers: { min: 4, max: 32 }
      memory: 4GB
      cpu-seconds: 300
      timeout: 30s
      timeout-batch: 10m
      recycle-after: 200
      batch-share: 0.25
  nodes:                         # a node's own count, by its Drishti*net id
    drishti-big-1:
      pools:
        sample: { workers: { max: 64 } }
```

Every key: [CONFIGURATION.md](../admin/CONFIGURATION.md#compute-workers-configcomputecomputeyaml). **One request per worker at a time**: concurrency
is the number of workers, and a worker never holds two people's data. Each Python worker costs its interpreter (about 15 MB) plus what its engines
import (60 to 120 MB with numpy and polars); in fork mode children share the parent's pages. Raise `workers.max`, or add Drishti\*net nodes that serve
the same pool. Each pool keeps one queue per class: `interactive` (a person waiting; 256; full: `DRS-9203` busy), `event` (triggers; 10,000) and
`batch` (schedules, fan-outs; 100,000, at most `batch-share` of the workers). Within a class people take turns, at most
`compute.scheduling.max-inflight-per-user` (4) running each. **Fan-out** cuts one input into chunks of `compute.fan-out.chunk-rows` (5000), each an
ordinary request, sent to whichever target has least outstanding work: this node's workers and, with `fan-out.peers: true`, other members serving the
pool (signed, one hop; an unreachable node's chunk runs here); at most twice the total worker count is outstanding.

### 15.3 Limits and the sandbox

| Limit | Fork mode (Linux, macOS) | Warm mode (Windows) |
|---|---|---|
| wall time | the request's child is killed at its budget | the worker is killed and replaced |
| CPU time | `RLIMIT_CPU` on the child | not enforced (wall time is) |
| memory | the worker's parent reads the child's **resident private memory** every 250 ms and kills it above `memory` (`PYT-2072`); `RLIMIT_AS` stays as a far looser backstop (`max(4 x memory, 8 GB)` plus the mapped files) | the worker watches its own private memory every 250 ms and exits with code 86 (the call ends `ENG-7001`); macOS is like Linux but is not verified here |
| network, processes, files | refused by an audit hook: sockets, address lookups, `subprocess`, `os.system`, `os.exec*`, `os.fork`, and writes outside the request's scratch folder | the same |

The memory limit counts anonymous memory only (Linux `RssAnon + RssShmem + VmSwap`, Windows private bytes, macOS `phys_footprint`): the pages of a file a
worker maps do not count, so a pack function may read a store far larger than its `memory`. A pack function's own `memory:` (its manifest) is the limit of that
call when it is lower than the pool's (in both modes, the same way: the host sends it with the call); it never raises the pool's. No cgroup is used on any system. **Files the server hands to
a pack function without a copy** (a P&L matrix file, a result passed to the next call) are opened by the worker before its sandbox closes and stay
read-only; the answer of such a function is kept in `<data>/compute/results/<request id>/` while the server maps it and is deleted when the caller has
done with it, and a folder a killed server left behind is removed at the next start. The mechanism and its security rules are in the engine API
specification, section 5.4.

Workers start with an empty environment (no tokens or credentials; one thread per numeric library). An engine's `print` goes to the server's log;
an engine's own refusal reaches the person in its words, any other failure as "the computation failed (request <id>)" with the traceback in the
server's log only.

### 15.4 Requirements, environments and approval

A connector names the libraries it needs:

```yaml
# config/connectors/my-engine.yaml
plugin: reactive
requires:
  python: { version: "3.12", lock: requires/my-engine.lock, index: shipped }
  plugins: [ { name: drishti-plugin-lake } ]
```

The lock pins every wheel by version and sha256 (`name==version --hash=sha256:...`; ranges and unhashed lines are refused); quote the Python version.
Sources are `shipped` (`<data>/compute/shipped/`), a named index of `compute.indexes` (your mirror; public PyPI only if the site names it) or
`path:<folder>`. Java libraries are checked against their sha256 and scanned for native code (a jar with a `.so`, `.dll` or `.dylib` not marked
`native: true` is refused). **Approval**: a connector or pool whose items are not all approved **stays off** (Admin → Connectors shows *waiting for
approval*); an administrator other than the one who asked approves or rejects with a reason (`compute.approval.roles` can narrow approvers); every
decision is audited, approvals live in the Drishti database so every node sees them, and **Revoke** stops the connectors that need the items at
once. **Environments**: one per lock; the Python libraries are **not installed by Drishti**: workers run with `drishti.python` as it is, the pool checks its interpreter against the lock, and a missing or different library is an error naming it and the pip command for the operator (`python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt` or `python3 -m pip install --require-hashes --no-deps -r config/compute/locks/python.lock`). A new lock is a new approval.

### 15.5 Admin → Python workers, reactive connectors, and when something is wrong

**Admin → Python workers** shows per pool the workers busy, idle and starting here and on other nodes, the queues by class, served, crashed and recycled
counts, latency, **Test** and **Build**; the requests running (**Cancel**); the approval requests; the environments; and the last 200 requests. The
same is `GET /api/v1/admin/compute`; decisions `POST /api/v1/approvals/compute/{id}/approve|reject|revoke` with `{"reason": "..."}`
([API_REFERENCE.md](API_REFERENCE.md)). On Windows pools run in warm mode on the console's Python (the SDK is pure Python) and environments build from
`win_amd64` wheels. Measured on a 24-core workstation: about 3,000 trivial requests a second whatever the worker count (the supervisor's own cost);
real engines grow with the workers ([BENCHMARK.md](../admin/BENCHMARK.md)).

**Functions.** The same page has a **Functions** table: every function of the one catalogue (the Python functions packs declare, and the engines' own) with its
pool, its state (on, or off with the words why), calls, failures, p95 and last error. Two rules run on the Python ones. A **pure** function whose worker
crashed is run once more in the same call (the table counts it under *retried*); a function that is not pure never is. A function whose worker crashed,
passed its limits or ran out of time **three calls in a row** is switched off, with its reason, until an administrator switches it on again or the server
restarts; its own errors (a refused input, a wrong column type) never count. To act: **Switch on again** on its row, or `python tools/drishti.py compute
functions clear '<ref>' --reason '<why>'`; after installing a missing library, **Check packages again** for the pack, or `compute functions check <pack>
--reason '<why>'`. `python tools/drishti.py compute functions [--json]` lists the table. Both actions are audited (`function-clear`, `function-recheck`) with
the reason. Health carries the figure `functions`: one row per pack (UP, or DEGRADED with one reason per function that is off) and the derived `fn-*` pools;
the overall status is DEGRADED while compute is on and a function of a pack is off. With compute off every row is UP: that is not a fault. A function's own
log lines go to the server's log under a logger named after the pack (drishti.fn followed by a dot and the pack name), so a level can be set per pack.

**Engine kept images and builds.** Admin → Health shows the kept folder as the disk row *engines (kept images)*; `GET /api/v1/admin/health` carries the figure `engine-images`: the kept folder, its cap and bytes, the one build queue (running, waiting, the limit and what sets it) and one block per engine; it is DEGRADED only when `drishti.engine-lib.builds.force` is above an engine's memory fit. The meters are `drishti.engines.builds.running`, `.waiting`, `.limit`, `.completed`, `.failed`, `.skips`, `.abandoned`, `.wait.seconds`, `.build.seconds`, and per engine `drishti.engines.kept.disk.bytes`, `.files`, `.leased.bytes`, `.pinned.bytes`, `.scratch.bytes` (the scratch rows of the builds running now), `.deleted`. How the folder, caps, queue and pre-warm work: [ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md#77-kept-images-and-builds).

A **reactive connector** (plugin `reactive`, [REACTIVE_CONNECTOR.md](../connectors/types/reactive/README.md)) computes its kinds when asked, as the
person asking, sending a Python engine's work to `engine.pool` (`engine.split` spreads one request over every worker). A Java engine runs in the
server: Drishti's own always, any other only with `compute.in-process-java: true` after review. `GET /api/v1/admin/compute/reactive` (`drishti.py
compute reactive`) lists each one's kinds, engine, readiness, cache, coalescing and latency. Triggers fire on `POST /api/v1/compute/events`
(administrators and service tokens); loads reach `data-version` triggers by themselves. Audit: `compute.answer`, `compute.failed`, `compute.event`.
The `compute-demo` pack brings two samples ([tutorial 25](../tutorials/25-computed-panels.md)).

| You see | Do |
|---|---|
| `DRS-9201` compute is off | switch it on (15.1) |
| a pool *not ready: waiting for approval*; a connector *waiting for approval* | approve in Admin → Python workers (another administrator than the one who asked) |
| *the pool's Python lacks a library* | install it into `drishti.python` with the pip command the error names; Drishti installs nothing |
| *a file of the environment was changed after it was built* | treat it as tampering: remove the environment folder and build again |
| `DRS-9203` busy; `DRS-9204` over its time budget | wait, raise `workers.max` or the queue, add a node; raise the budget or split the work |
| `failed: ... sandbox refused` | the engine opened a socket, started a process or wrote outside its scratch: it must not |
| Admin → Python workers shows no other nodes | Drishti\*net is off, or the other nodes do not serve the pool in their own `compute.yaml` |
| *Not computed: compute is off on this server* | a reactive connector with a Python engine: switch compute on |
| *… this server allows only Drishti's own Java engines there* | `compute.in-process-java: true`, after reviewing the engine |

## 16. Lake maintenance and scheduling

### 16.1 Lake maintenance: what it does and who owns a table

A lake that is only ever written grows without bound. **Maintenance** does what Drishti's readers cannot do themselves (the server only reads):
retention by business dates, compaction and relayout, checkpoints, vacuum or snapshot expiry, one set of options for Delta, Iceberg and plain
files. It is done by **Drishti Lake's** `lake maintain`; what each step does, its options, and the drop guard that refuses a run that would delete
too much (`max-drop-share`, `force-drop`) are described once, in Lake's [LOADER.md, Maintenance](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md#maintenance-lake-maintain). The settings of a
table are in its lake file ([DATA_LAKE_GUIDE.md section 2.6](DATA_LAKE_GUIDE.md#26-retention-maintenance-time-travel-properties)).

**Who owns a table: whoever writes it.** Drishti maintains only the tables its own `lake build` (or `lake demo`) built, recorded in
`<lake>/_drishti-lake/tables-built.json`. A table with no build record was published by another
system (a vendor feed, another team's Spark job): that system compacts and vacuums it, and Drishti lists it read-only, because doing it too could remove
files the publisher still expects or rewrite files under a reader mid-scan. `lake maintain` refuses a foreign table you name and skips it in a run over
every table; `--force-foreign` overrides with a warning (only with the publisher's agreement; the page never offers it). `lake demo` writes a checkpoint
per table, so the demo lakes need nothing more.

Drishti starts Lake's `lake maintain` from **Admin → Data loads → Lakes → Maintain** in the console and from `drishti.py lake maintain` in a
terminal, cron or a container; both read and write `<data>/lakes/lake-maintenance.yaml` and keep the same history. An Iceberg table is maintained
the same way (16.3). The examples use a small lake with two market tables built by `lake build` and one table another system published
(the table `quotes` of the `vendor` folder).

### 16.2 Maintain from the page or the command line

**The tables.** **Admin → Data loads → Lakes** (`/admin/lakes`; the tables are the lake files' and the server answers for them; the roots maintained are those of the local tables the server lists) lists
every table with its rows, files, size, partitions, business dates, last build and **Maintenance** (its settings, or *Maintained by its publisher: not
built by drishti.py lake build: read only here*, with its box disabled). Tick tables, **Select all**, or **Select a domain**; the line under the table
shows the equivalent command with **Copy**. A table's name opens its page, read from its Delta log alone (it opens at once on millions of rows):
summary, the connectors that read it, business dates with rows and partitions, columns and their roles, its `lake build` runs,
**Commits** (the table's own log: version, time, operation, parameters, metrics, engine; the newest 50), **Protocol** (reader and writer versions
and features; for a store that keeps none, in words), **Properties** (the table's own, such as `delta.appendOnly` and the retention intervals),
and maintenance. The server reads them through Drishti Lake's one table-log API: for Delta from the log through Delta Kernel, for Iceberg from the
snapshots, format version and properties; plain files are not listed there.

```text
$ drishti.py lake status --lake delta
tables (3):
  table                  rows   files  size     partitions  dates  latest date  last build
  vendor/quotes     1      1      669 B    1           1      2026-10-16   2026-10-17 23:51:39Z
  market/repo-curve  3,000  6      64.4 KB  3           3      2026-10-16   2026-10-17 23:51:39Z
  market/ir-curve    3,000  6      64.4 KB  3           3      2026-10-16   2026-10-17 23:51:37Z
lock: free
```

**Dry run.** **Dry run** on the page (in the background) shows per table the files and size **before → after** (marked *estimate*), the dates
**retention would drop**, and what **vacuum would delete**; it changes nothing (it adds a *dry run* line to the history). The same from a terminal:

```bash
drishti.py lake maintain --once --dry-run --tables market/ir-curve --as-of 2026-10-16
drishti.py lake maintain --config deploy/lake-maintenance.yaml --once --dry-run   # any maintenance file
```

One JSON line per table (`{"event": "maintained", "dry_run": true, "table": …, "before": {"files": 6, "mb": 0.06, …}, "retention": {"cutoff":
"2025-10-17", "would_remove_files": 0, …}, "estimate": {…}, "vacuum": {…}}`), then `{"event": "run", "outcome": "ok", …}`. `cutoff` is the oldest
date kept. Without `--config` the command reads `<data>/lakes/lake-maintenance.yaml`.

**Maintain now.** The progress bar counts the tables and names the one in hand. One run at a time per lake (a second is refused, `409 DRS-5032`); each
run takes the lake tool's lock (`<lake>/_drishti-lake/lock`) exclusively, while `lake build` holds it shared, so maintenance waits for every load and no
load starts meanwhile (a locked lake fails with *the lake is locked by …* and nothing changes). **Cancel after this table** never leaves a table half
done. Afterwards each changed table built for a pack sends the **data-load signal** for its latest date (`source: lake maintain`), as the administrator
who ran it (or made the schedule), so readers' caches stay right; the row says *readers told (date)* or why not.

```bash
drishti.py lake maintain --once --tables market/ir-curve,market/repo-curve      # lines add "compact": {"numFilesAdded": 3, "numFilesRemoved": 6}, "checkpoint": 6
drishti.py lake maintain --once --tables vendor/quotes                             # {"event": "refused", …, "reason": "maintained by its publisher: …"}  exit 1
```

Add `--signal http://server:18480` (with `DRISHTI_TOKEN` or `--token-file`) to signal from the command line. `--tables` takes `domain/table`, or
`root|domain/table` when the file lists several lakes; without it every table but foreign ones. A failing table prints `{"event": "failed", "table": …,
"error": …}` and the others go on; exit 0 when all succeeded, 1 when any failed (suits cron and alerting).

**Settings per table.** Tick tables and open **Settings for the selected tables** (one ticked: its values filled in): *Retention (business days)*
(`keep-business-days`), *Target file size (MB)*, *Write a checkpoint*, *Vacuum files unused for (hours)* (below 168 a warning: readers and *known at* may
still use those files); only changed fields are saved. The file holds them; edit it by hand and the page shows your values (it rewrites the file whole:
your comments are not kept, unknown keys are):

```yaml
schedule: {zone: America/New_York}
lakes:
  - root: data/delta/demo          # a local path or s3://bucket/path (the server says s3a:// for the same bucket)
    domains: ["*"]
    keep-business-days: null       # the lake's defaults ...
    compact: true
    checkpoint: true
    vacuum-hours: 168
    max-drop-share: 0.5
    # storage-options: {AWS_REGION: …, AWS_ACCESS_KEY_ID: …, AWS_SECRET_ACCESS_KEY: …, AWS_ENDPOINT_URL: …, AWS_ALLOW_HTTP: "true"}
    tables:                        # ... and per table, over them
      market/ir-curve: {keep-business-days: 260, target-file-mb: 64, checkpoint: true, vacuum-hours: 168}
```

**Schedules.** Tick tables (from one lake), open **Schedules**, name it, and choose **at a time** (tick days and pick the time; the cron text and its plain
words, *Tue–Sat 02:30*, are written as you pick; or type cron, `*/30 * * * *`; in `schedule.zone`) or **after every build of the table** (whether from
the page, the command line or cron). **Pause**, **Resume** and **Delete**. A run missed while the server was stopped runs **once** at its next start
(*catch-up*). Schedules run **on the server**, one place only, as jobs of its scheduler (Drishti Jobs; `GET /api/v1/admin/jobs` lists them as
`host/lake-maintenance-<name>`): a timed schedule fires at its cron time (classic five-field cron: weekday 0 or 7 is Sunday, day and month names, and a
day matching either day-of-month or weekday when both are given). On the day clocks go forward a time in the skipped hour runs once, shifted by the
gap, and a time in the repeated autumn hour runs once, at its first occurrence. Every 30 seconds the scheduler also looks for builds (*after every
build*) and for changes to the file. In a cluster the node that runs them is the first live node by name (when it stops, the next one takes over;
one run, never two); a lake with a run going waits and its schedule starts when that run ends. There is no daemon and no console loop; a terminal or cron runs
`drishti.py lake maintain --once` for a single run, on the same file. A manual run runs on the node the console is connected to; a lake's lock
keeps two nodes' runs apart. The state is `<data>/lakes/maintenance-schedule-state.json`:

```yaml
lakes:
  - root: data/delta/demo
    schedules:
      - {name: nightly, when: "30 2 * * 2,3,4,5,6", tables: [market/ir-curve], paused: false, by: admin, roles: [admin]}
      - {name: after-load, when: after-build, tables: [market/repo-curve], paused: true, by: admin, roles: [admin]}
```

**History.** Every run (dry, manual, scheduled, command line) is in `<data>/lakes/maintenance-history.jsonl` (the last 2,000): when, who or which
schedule, the tables, files and size before → after, the outcome (ok, partial, failed, cancelled), notes and errors. **Maintenance history** on the page
lists the last 50; `drishti.py lake maintain --history` (`--json`, `--limit N`) prints them.

From the command line:

```text
2026-10-17T19:51:57-04:00  ok        run     by ashutosh  2 table(s)  files 12 -> 6  MB 0.12 -> 0.04
2026-10-17T19:51:57-04:00  failed    run     by ashutosh  1 table(s)  files 0 -> 0  MB 0.00 -> 0.00
    vendor/quotes: refused: maintained by its publisher: not built by drishti.py lake build (no build record in _drishti-lake); --force-foreign maintains it anyway
```

**Where it runs.** Maintenance is the server's: the settings, schedules, runs and history are its (`<data>/lakes`, `drishti.data.dir`), started
as a supervised job of the server's own Python (`drishti.python`) over the installation's tools (`drishti.home`, the install folder); the
engine underneath is Drishti Lake's `LakeMaintain`. The console only displays: its routes under `/admin/api/lakes/maintain` pass each call to the
server's API `/api/v1/admin/lakes/maintenance` as the signed-in administrator ([API_REFERENCE.md](API_REFERENCE.md)): `GET` (tables with `owned` and
`settings`, schedules, history, runs going), `POST /runs` (`{tables, dryRun}`; `403 DRS-5002` for a table another system published, `400` for a root
that is not this server's, `409 DRS-5060` while a run is going on that lake), `GET /runs/{id}`, `POST /runs/{id}/cancel`, `PUT /settings`,
`POST /schedules`, `/schedules/pause`, `/schedules/delete`, and `POST /command` (the equivalent `lake maintain` line). Administrators only, every
call; changes and runs are audited. With no tools folder or no usable Python the page says *Lake maintenance is off on the server* and why
(`503 DRS-5062`); nothing else is affected. Only lakes under the server's own disk are maintained, and only tables lake build made.

### 16.3 Iceberg lakes

A lake's tables are maintained as Iceberg tables when the lake says `format: iceberg`, or with `format: auto` (the default) when a table under a local root
is one (`<root>/<domain>/<table>/metadata/*.metadata.json`, as `lake build --format iceberg` writes). The tables list shows each table's **Format**.

Each step is one Iceberg commit (Lake's `lake maintain --format iceberg`, the same run and options as for Delta): **retention** keeps
today and the N business days before it and drops older dates in one metadata-only delete (`max-drop-share` as for Delta); **compaction**
re-lays out the days that drifted; no checkpoint; **vacuum** expires snapshots older than `vacuum-hours` and deletes the files only they used;
**orphans**: the vacuum window also removes the files no snapshot references (Lake never goes under 72 hours; `orphan-hours` is refused at start, naming `vacuum-hours`). A dry
run lists the dates and the orphan files it would remove. Ownership, the lock, schedules and history are as for Delta. A lake on object storage
(`root: s3://bucket/prefix` with `format: iceberg`) is listed by its `metadata/` folders and maintained as above. A lake behind a REST catalog (AWS Glue, `iceberg-settings: {catalog: rest, ...}`) is **refused**
with a clear message, not maintained: maintain it in its catalog's own tools.

`deploy/aws/iceberg/maintain.sh` writes the file for a path-based S3 lake and runs it nightly ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).

### 16.4 Sizing a large load

Measured on a synthetic book (14 KB a deal as pretty-printed JSON), one laptop, local SSD: 10,000 deals (140 MB) load in a few seconds, 13 MB of lake a day.
Throughput, memory and the 2.3M-position sizing of the loader are measured in [BENCHMARK.md](../admin/BENCHMARK.md) and described in Lake's
[LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md).

- **Memory does not grow with the file**: reading holds one document at a time; writing holds one batch plus its Parquet encoding for any number of documents.
- **Disk**: the lake takes about 10% of the pretty-printed input. 300,000 such deals: a 4.2 GB export, about 400 MB of lake per date.
- **Partitions**: each date times each classifier value is a folder; keep classifiers to a few dozen values (`lake scan` shows the counts) and compact.
- **Millions of documents**: the parallel lake loader (`--engine java`) parses and writes on every core with
  memory set by `memory.budget-mb` ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).

**Loading a file from the browser**: Admin → Data loads → **Upload** (`/admin/loads/upload`) is the one way a file reaches a table: the console streams it to
the server's data inbox (`POST /api/v1/admin/dataload/upload`) and the server loads it, for the browser and for `drishti.py dataload ready` alike
([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#35-upload-a-file-and-build-its-ready-admin--data-loads--upload)). The console opens no lake folder: **Admin → Data loads →
Lakes** (`/admin/lakes`) lists the lakes and each table's figures as the server answers (`GET /api/v1/admin/lakes/tables`, a table's page `…/tables/detail`, the run
logs `…/runs`; [API_REFERENCE.md](API_REFERENCE.md)), so it shows the same on a console on another machine. Lake maintenance (Lakes → Maintain) still runs the
install's `tools/` beside the lakes (`builder.tools_dir`) and is offered only on a console that has them.

### 16.5 Scheduling the jobs

**The nightly lake build** (the day's extract at 21:30 on weekdays, after it lands in `/srv/drop`), from cron:

```cron
# m  h  dom mon dow  command
30 21 *   *   1-5  cd /opt/drishti && python3 tools/drishti.py lake build --from /srv/drop/curves-$(date +\%F).json.gz --pack modules/market_data/packs/market_data --kind ir-curve --connector market-store --key CURVE_ID --lake /srv/drishti/delta --as-of $(date +\%F) --signal http://localhost:18480 --token-file /etc/drishti/loads.token -q >> /var/log/drishti/lake-build.log 2>&1
```

Or as a systemd timer (a missed run is caught up after a reboot; `systemctl status` shows the exit code):

```ini
# /etc/systemd/system/drishti-lake-build.service
[Unit]
Description=Drishti lake build (the day's book)
After=network-online.target

[Service]
Type=oneshot
User=drishti
WorkingDirectory=/opt/drishti
ExecStart=/bin/sh -c 'python3 tools/drishti.py lake build --from /srv/drop/curves-$(date +%%F).json.gz --pack modules/market_data/packs/market_data --kind ir-curve --connector market-store --key CURVE_ID --lake /srv/drishti/delta --as-of $(date +%%F) --signal http://localhost:18480 --token-file /etc/drishti/loads.token -q'
# 2 (written with rejects) is not a failure of the unit; alert on it from the summary instead
SuccessExitStatus=2
Environment=DRISHTI_LAKE_HEAP=2g

# /etc/systemd/system/drishti-lake-build.timer
[Unit]
Description=Drishti lake build, weekdays at 21:30

[Timer]
OnCalendar=Mon..Fri 21:30
Persistent=true

[Install]
WantedBy=timers.target
```

```bash
sudo systemctl enable --now drishti-lake-build.timer
journalctl -u drishti-lake-build.service -n 20     # the run's log line
python3 tools/drishti.py lake status --lake /srv/drishti/delta
```

With `overwrite-dates` or `overwrite-partitions` a run can be repeated any number of times: re-run a failed night by hand with the same command. A run
that finds the lock held exits `3` at once: let the scheduler try again (`Restart=on-failure` with `RestartSec=10min`, or the next timer). A watch on a
drop folder is `drishti.py data ingest --watch`; the data inbox does it inside the server ([7.5](#75-the-data-inbox-its-folders-disk-and-retention)).

**Lake maintenance** runs after the night's builds (02:30 after a 21:30 build), on one machine only, next to the writers (it is safe while Drishti
reads; a compaction that races an append makes one of the two commits retry). From cron, or a oneshot service with a timer (`OnCalendar=Tue..Sat 02:30`,
`Persistent=true`), or the daemon as a service:

```cron
30 2 * * 2-6  cd /opt/drishti && python3 tools/drishti.py lake maintain --config /etc/drishti/lake-maintenance.yaml --once >> /var/log/drishti/lake-maintain.log 2>&1
```

```ini
# /etc/systemd/system/drishti-lake.service
[Unit]
Description=Drishti lake maintenance
[Service]
User=drishti
WorkingDirectory=/opt/drishti
ExecStart=/usr/bin/python3 tools/drishti.py lake maintain --config /etc/drishti/lake-maintenance.yaml --once
[Install]
WantedBy=multi-user.target
```

The shipped example configuration is `deploy/lake-maintenance.yaml`. **The scheduling reference**:

| Tool | Exit codes | Lock | Log | Re-run safe |
|---|---|---|---|---|
| `drishti.py lake build` | 0 ok, 2 rejects or signal failed, 1 failed, 3 locked | `<lake>/_drishti-lake/lock` | one line per run to stdout and `<lake>/_drishti-lake/runs.log`; a JSON summary per run | yes with `overwrite-dates` / `overwrite-partitions` |
| `drishti.py lake maintain` | 0 ok, 1 a table failed | the same lock, exclusive: schedule it after the builds, on one machine | one JSON line per table and step | yes |
| `drishti.py data ingest` (`--watch --once`) | 0 ok, 1 a file failed or had bad lines | a state file per lake or files root | stdout | yes with `overwrite-dates` |
| `drishti.py data landed` | 0 ok, 1 not verified or refused | none (the same pack, kind, date and batch twice is recorded once) | stdout or `--json` | yes |
| `drishti.py server smoke` / `server health` | 0 ok, 1 a check failed | none | stdout or `--json` | yes |
| `drishti.py pack check` | 0 passed, 1 failed, 2 usage | none | stdout, JUnit with `--junit` | yes |
| `drishti.py feed run` | 0 ok, 1 failed, 2 refused, 3 locked, 4 partial | `<data>/datafeeds/<feed>/run.lock` | stdout and `<data>/datafeeds/ledger.jsonl` | yes: each date replaced ([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)) |
| `drishti.py data load` | 0 ok, 1 failed, 2 usage | none: one loader per store at a time | stdout | yes (each day replaced in one step) |
| `tools/drill.sh` | 0 all passed | none: one at a time | `data/drill/*.log` | yes |

Rules for all of them: run as a service user that owns the lake or data folder; pass the server explicitly (`--server`, `--signal`); keep tokens in a
file only that user reads (`--token-file`), never on the command line; send standard output to a log file or the journal; alert on a non-zero exit, and
on `2` read the summary before re-running.

### 16.6 The server's own clock: Drishti Jobs

Everything the server does on a clock is a **job** of its one scheduler, Drishti Jobs: there is no other timer inside the server. Outside work keeps
its outside clock: the lake build, `lake maintain --once`, data feeds (`feed run`) and backups stay with cron, systemd or the Task Scheduler (16.5).

**What runs as a job** (`host/<name>`; a module's own jobs are `<module>/<name>`):

| Job | What | Where in a cluster |
|---|---|---|
| `host/hot-tick`, `host/hot-keeper`, `host/hot-warmup` | hot memory: freshness every 30 s and the keeper (one at a time), the daily warm-up at `drishti.hot.warmup.at` plus a fixed per-node delay of 0–59 s, so nodes do not warm together (06:00 shows as, say, 06:00:37) | each node |
| `host/reports-due`, `host/subscriptions-due` | scheduled reports and subscriptions | one node when the nodes share one PostgreSQL identity database, else each node |
| `host/bi-refresh-due`, `host/bi-run-schedules`, `host/bi-run-sweep`, `host/bi-store-trim` | dataset refresh, scheduled runs, their sweep, the result store's trim | each node (scheduled runs claim each run in the store) |
| `host/alerts`, `host/measure-snapshot` | alert evaluation, the home page's measure snapshots | each node |
| `host/data-inbox`, `host/load-expectations` | the data inbox's cycles ([7.5](#75-the-data-inbox-its-folders-disk-and-retention)), the late-load check | each node (the inbox's owner loads) |
| `host/memory-lake-<table>` | an in-memory table's refill by its `every` or `cron` | the node that owns the table's store |
| `host/lake-maintenance-<name>`, `host/lake-maintenance-schedules` | lake maintenance schedules (16.2) | the node that owns the schedules |
| `host/inbox-purge`, `host/collab-purge`, `host/access-log-prune`, `host/edit-log-retention`, `host/upload-retention`, `host/artifact-prune`, `host/quality-housekeeping`, `host/genui-board-sweep`, `host/design-sweep` | retention and clean-up | each node |
| `host/source-<connector>-<n>` | a connector's own refresh or rescan of 30 s or more, or the daily clearing of its disk cache (shorter ones and one-off waits use the scheduler's timer and have no row) | each node that runs the connector |

**The jobs API.** `GET /api/v1/admin/jobs` (administrators only) lists this node's jobs with their schedule, next fire, last run and state;
`GET /api/v1/admin/jobs/{module}/{name}` shows one with its runs. `POST …/{module}/{name}/run` runs it now, `…/pause` and `…/resume` stop and
restart its fires (kept in the switches ledger, so a pause survives a restart), `…/skip-next` skips one fire, and `POST /api/v1/admin/jobs/runs/{id}/cancel`
asks a run to stop. Each is audited (`job-run`, `job-pause`, …). Runs are journalled under `<data>/jobs/journal`; a job that fires more often than
every 5 minutes journals only a change of state (ok to failed and back) and a summary each hour. Budgets and the journal's keep are the
`drishti.jobs.*` settings ([CONFIGURATION.md](../admin/CONFIGURATION.md)). The same list is the published read `kernel.jobs`, and the same actions are
`kernel.jobs.run`, `.pause`, `.resume` and `.skip-next` (a run's cancel is `kernel.job-runs.cancel`, audited `genui.job.cancel` with no reason; the route's cancel audits `job-cancel` with its reason; a job that fires more often than every 5 minutes has no journal row for each run, so neither the read nor this cancel sees its runs: use the route). A run's row carries `seconds`, how long it took once ended. **Admin → Jobs** (`/admin/jobs`, with GenUI on) is the same list as a page: the jobs grouped by module, a job's drawer with its runs and the four actions, a run's cancel on its row ([ADMIN_GUIDE.md section 29.7](ADMIN_GUIDE.md#297-admin--jobs-the-scheduled-jobs)).

**Times and the clock change.** A cron time is read in its zone (a report's site zone, a schedule's `schedule.zone`, the JVM's zone for the in-memory
lake). On the day clocks go forward a fixed time in the skipped hour (02:30 in New York) runs **once**, shifted by the gap (03:30); a fixed time in the
repeated autumn hour (01:30) runs **once**, at its first occurrence. A line that runs every hour runs at each real hour. **Missed fires**: a lake maintenance
schedule runs once at the next start for the fires missed while the server was down (*catch-up*), the start-up catch-ups spaced by
`drishti.jobs.catch-up-stagger`; the other jobs wait for their next fire.

## 17. Backups and restore

The server writes state in a few folders; the console writes nothing that needs keeping. `data/` below is the data folder (`drishti.data.dir`), wherever it is.

| Path | Holds | Back up? | How |
|---|---|---|---|
| `data/identity/` | users, password hashes, roles, the audit log, each user's settings, workspaces, monitors and pins (`drishti.db`, or the PostgreSQL of `DRISHTI_IDENTITY_DB_URL`); with `drishti.collab.store: jpa` the collaboration tables too | **yes, daily** | SQLite: `sqlite3 data/identity/drishti.db ".backup '/backup/drishti/identity.db'"`, safe while running; PostgreSQL: `pg_dump` |
| `data/fstore/` (the content store, `config/store/store.yaml`, `DRISHTI_STORE_ROOT`) | designs, collaboration, audit, embed apps, pack switches, proposals, load history, BI items and runs ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#5-the-content-store-user-content-every-node-reaches)) | **yes** | copy the folder (or back up the `drishti_content` table or the bucket) |
| `data/governance/` | Sutra proposals, approvals, history | **yes, daily** | copy |
| `sutras/` | your own Sutras and what the workbench saves | **yes**, preferably in version control | git, or copy |
| `application.local.yaml`, `drishti-console/config/application.local.yaml`, `/etc/drishti/drishti.env` | your configuration and secrets | **yes**, securely | copy |
| `config/connectors/`, `config/ai/`, `config/mcp/`, `config/net/`, `config/engines/` | connector, AI, MCP, cluster and engine files (no secret in clear) | **yes**, preferably in version control | commit, or copy (written atomically) |
| `config/tables/`, `config/rupaka/` | the table layer's tables and models; reports, boards, notebooks, Python items (published BI items are saved here) | **yes**, in version control | version control, or copy |
| `data/bi/imports/` | what each BI import replaced (*Roll back this import*) | yes, with the folders above | copy |
| `data/packs/` | `installed/`, `added.yaml`, `deploy-history.jsonl`, `samples-mode` | **yes** | copy |
| `data/loads/`, `data/designs/`, `data/collab/` (file store only), `data/reports/` | load history and expectation overrides; old-style designs; collaboration files; report output | yes (reports as you need) | copy |
| `data/net/node-id` | this node's id (keep it, or the node rejoins as a new member); `peers.json` optional | yes | copy |
| `data/state/<connector>/` | ActiveMQ and RabbitMQ connectors' latest document of each entity: the only copy (a queue does not send twice) | yes, if you use them | **with the server stopped** (a copy while it writes is not consistent); or rely on the source to re-send |
| `data/uninstalled/` | uninstalled artifacts, kept `uninstalled-keep` | as long as you want them | copy |
| `data/delta/` | the lakes and the official results (append-only records) | by their owners | your data platform's policy |
| `data/cache/`, `data/derived/`, `data/index/`, `data/bi-store/`, `data/connectors/generated/` | caches and markers | no | rebuilt from the sources |
| `config/packs/` | the packs | no, if they come from the release | keep your own in version control |

### 17.1 A nightly backup

```bash
#!/usr/bin/env bash
# /opt/drishti/backup.sh: keep 14 nightly archives of Drishti's own state.
set -euo pipefail
cd /opt/drishti
stamp=$(date +%Y%m%d-%H%M)
if [ -f data/identity/drishti.db ]; then                      # a consistent copy of the live SQLite database
  sqlite3 data/identity/drishti.db ".backup 'data/identity/backup.db'"
fi
keep=()                                                         # only what exists here
for p in data/fstore data/identity data/governance data/packs data/loads data/designs data/collab sutras config/connectors config/tables config/rupaka config/ai config/mcp application.local.yaml; do
  [ -e "$p" ] && keep+=("$p")
done
tar czf /backup/drishti/drishti-$stamp.tgz --exclude=data/identity/drishti.db* "${keep[@]}"
ls -1t /backup/drishti/drishti-*.tgz | tail -n +15 | xargs -r rm --
```

Run it from cron as the `drishti` user (`30 1 * * * /opt/drishti/backup.sh`) and check an archive with `tar tzf /backup/drishti/drishti-20261001-0130.tgz
| head` (you should see `data/identity/...`, `data/governance/...` and your Sutras). It leaves out `data/state/`: back that up with the server stopped
(`systemctl stop drishti-server`, `tar czf … data/state`, start) in a maintenance window; messages wait in the broker meanwhile.

### 17.2 Restore

1. Stop the server: `sudo systemctl stop drishti-server`.
2. Move the damaged folders aside: `mv data/identity data/identity.broken`.
3. Unpack: `tar xzf /backup/drishti/drishti-20261001-0130.tgz -C /opt/drishti`; with SQLite, `mv data/identity/backup.db data/identity/drishti.db`.
4. `sudo chown -R drishti:drishti /opt/drishti/data` and start the server.
5. Check: sign in as an administrator and open **Admin → Users** and **Admin → Audit log**: the users and recent events are there.

## 18. Upgrades and rollback

1. **Read the release notes** (`RELEASE_NOTES.md`, `CHANGELOG.md`) for changes to configuration or storage.
2. **Back up** ([17.1](#171-a-nightly-backup)) and keep the old jar: `cp drishti-server.jar drishti-server-$(date +%F).jar`.
3. **Build or fetch** the release: `./mvnw -B clean package -DskipTests` (the jar and the modules).
4. **Stop** both: `sudo systemctl stop drishti-console drishti-server` (or `python tools/drishti.py stop all`; Windows `py -3.13 tools\drishti.py stop all`).
5. **Replace** the jar, the engine JARs in `lib/engines` (the pair of this release; `lib/ext` stays), `bin/`, `modules/`, `config/` (keep your own files in it: overrides in `config/connectors/`, module switches you
   changed), `drishti-console/`, `tools/` and `docs/` (keep your settings files and your local files), then
   the two pip commands with the new release's wheel pack **into a Python of its own when the pins changed** (never into the one the running release uses: `python tools/drishti.py upgrade check <new release folder>` says which case it is) ([DEPLOYMENT_AND_QA_GUIDE.md 1.6](../DEPLOYMENT_AND_QA_GUIDE.md#16-the-settings-file-and-drishtipy-setup)), then `python3 tools/drishti.py setup`, which only checks.
   **Coming from a release that generated connector files or installed modules into the data folder**, move that state aside first: the
   list and the commands are in [DEPLOYMENT_AND_QA_GUIDE.md › Upgrading an older install](../DEPLOYMENT_AND_QA_GUIDE.md#41-upgrading-an-older-install-start-from-clean-state).
6. **Start** the server, then the console: servers before consoles, always (a console newer than its server cannot sign anyone in).
7. **Verify**: `curl -s localhost:18480/actuator/info` shows the new `version`, `curl -s localhost:18480/actuator/health/readiness` shows
   `{"status":"UP"}`, Admin → Health shows `UP`, and a view opens.

**On a production Linux machine** keep the releases side by side and switch one link, so that a rollback is the same switch back with the previous Python
untouched: [the production deployment guide, section 11](#11-upgrade-and-rollback) (backups before the switch, the check, the acceptance, the rollback, tried once).

With Docker: build the images with the new tag, change the `image:` tags and run `docker compose --env-file deploy/.env -f deploy/docker/compose.yaml up
-d` (named volumes are kept). **Rollback**: stop, put the old jar (or image tag) back, restore the backup if the new version changed stored data, start.
A cluster is upgraded one node at a time with the rolling upgrade runner, `python tools/drishti.py cluster roll`, servers first and the consoles last
([CLUSTER_GUIDE.md › Rolling upgrades](CLUSTER_GUIDE.md#82-rolling-upgrades)).

**What a start does after an upgrade, by itself**: it writes no connector file. A connector file an older release generated is
superseded by its template and listed in Admin → Health as *safe to delete* (one whose template is gone is not used, `DRS-1046`); an
older release's edits kept in the content store are listed in Health and not applied ([6.6](#66-connectors-where-a-pack-reads-its-data)). BI items in an older form are refused with a message that names the fix ([21.10](#2110-bi-after-an-upgrade)); a demo lake built in the older layout (tables directly under `data/delta/<domain>/`) is not read: delete those folders and run `drishti.py lake build` (it says so).

## 19. Several servers

**Drishti\*net** makes several Drishti servers act as one: each server (a **node**) tells the others by gossip over HTTP which packs, kinds and data it
serves; a request one node cannot answer is answered by another, and a person connected to any node sees the same pages. It is off by default (a server
whose Drishti\*net folder, `DRISHTI_NET_DIR`, has no `node.yaml` saying `enabled: true` is a single server; `start server --node`
makes one under `<data>/nodes/<node>/net`). Nodes advertise a real address (never `localhost` or `0.0.0.0`), share one
key (`DRISHTI_NET_SECRET`), keep their clocks in step, and are watched on **Admin → Cluster**. Setting one up, its files, security, routing, draining, rolling
upgrades, sharding, the console with several servers, sizing and performance tuning, and Drishti on AWS are all in
[CLUSTER_GUIDE.md](CLUSTER_GUIDE.md); the deployment steps, on one machine or three, with the QA checklist, are in
[DEPLOYMENT_AND_QA_GUIDE.md › A cluster of three](../DEPLOYMENT_AND_QA_GUIDE.md#11-a-cluster-of-three); the repository's own three on one
machine are `python tools/drishti.py start cluster` ([Cluster guide 2.1](CLUSTER_GUIDE.md#deploystack-a-ready-made-local-drishtinet-cluster)) and [tutorial 22](../tutorials/22-a-cluster-of-three.md).

## 20. Runbooks

Four runbooks for the incidents an operator meets most; [section 21](#21-troubleshooting) has everything else. Each gives the symptoms, the diagnosis
step by step, the fixes and how to verify. The examples use `http://localhost:18480` for the server and `http://localhost:17480` for the console; with
security on add `-H "Authorization: Bearer $TOKEN"` to server calls (an administrator's token for `/api/v1/admin/*`; [API_REFERENCE.md](API_REFERENCE.md)).

### 20.1 Source down or slow

A *source* is where Drishti reads entities from (a Delta Lake domain, a database, Kafka, a REST service, S3, a feed): a plugin instance, usually a
connector a pack names (the `market_data` pack's `market-store`, in `config/connectors/`). When one
fails the others keep serving; only its kinds are affected.

**Symptoms.** A view shows `DRS-1003` (the source failed) or `DRS-1004` (it timed out); linked entities show *pending* or *missing*; `DRS-1001 no source
holds ir-curve/CRV-USD-OIS` for an entity that exists, or `DRS-1002` (no source for the kind); Admin → Health is `DEGRADED` or `DOWN`; searches say they are
partial; the type-ahead stops suggesting one kind.

**Step 1. Which sources are unhealthy?**

```bash
curl -s http://localhost:18480/api/v1/admin/health | python3 -c '
import json, sys
d = json.load(sys.stdin)
print("status:", d["status"], d["summary"])
print("failed to start:", d["failedToStart"])
for s in d["sources"]:
    if s["status"] != "UP": print(s["status"] + ":", s["name"], s["health"], s["kinds"])
for p in d["packs"]:
    if p["connectorsDown"] or p["connectorsOff"]: print("pack", p["name"], "down:", p["connectorsDown"], "off:", p["connectorsOff"])'
```

On a healthy server you should see `status: UP {…}`, `failed to start: {}` and only connectors that are off by design (`pack market_data down: [] off:
['ecb-fx-feed']`).

| Field | Meaning | Next |
|---|---|---|
| `failedToStart` | `{"<source>": "<reason>"}` for plugins that threw while starting | Step 2 |
| a source `DOWN` | it started but its health check fails now; `health` holds the plugin's reason | Step 3 |
| a source `DEGRADED` | it serves, but `health` names tables and dates it cannot read and why (a Delta date in BROTLI or LZO pages, a truncated Parquet file, a log missing a commit); reads of them fail with `DRS-1003`, searches over them are `partial` | fix the data ([the Delta connector](../../plugins/drishti-plugin-lake/README.md#troubleshooting)) |
| `connectorsDown` of a pack | its connectors that are `DOWN` | Step 3 |
| `connectorsOff` of a pack | connectors not running: switched off (a feed until its `DRISHTI_FEED_…` variable is `true`), idle, or failed to start | Step 2 if you expected it on |

**Idle is not failed.** A plugin enabled without its settings (a Kafka connector without `topics`) stays **idle**: not in `failedToStart`, the status
stays `UP`, and the log says at INFO `source plugin kafka is installed but not configured (kafka needs settings.topics); it stays idle`. Without admin
rights, `GET /api/v1/sources` lists every running source with its `health`, and `failures`.

**Step 2. Why did it fail to start?** `journalctl -u drishti-server --since "1 hour ago" | grep -E "failed to start|failed reading"`: a line such as
`connector market-store failed to start` is followed by the cause (the same reason is in `failedToStart`). A wrong path (a folder that does not exist:
correct `root`, or `DRISHTI_DELTA_ROOT`); a database or broker unreachable (`Connection refused`, an unknown host: start it or correct the URL); wrong
credentials; or switched on without a setting (the message names it).

**Step 3. Down, or only slow?**

1. Time one view of an affected kind:

   ```bash
   curl -s http://localhost:18480/api/v1/views/ir-curve/CRV-USD-OIS | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["timings"], d["provenance"]["source"])'
   ```

   `{'fetch': 0.11, 'layout': 0.14, 'links': 0.16, 'bind': 0.21, 'total': 0.62} market-store` (milliseconds). A `fetch` near 10,000 means reads hit
   `drishti.sources.fetch-timeout` (10 s); `links` near 40 that linked entities hit `drishti.graph.link-budget` (40 ms) and show as *pending*.
2. A failing view: `DRS-1004` (HTTP 504) is a timeout, `DRS-1003` (HTTP 502) a failure; the `detail` names the source and entity.
3. The source's `reads` in Admin → Health, or the log for `<source> failed reading <kind>/<id>`.
4. Try the source outside Drishti: the query in a SQL client, `curl` the REST `base-url`, your Kafka tools on the topic, or list the lake folder (`ls
   ./data/delta/demo/market/ir-curve`).

**Fixes.**

- **The source is down**: bring it back; nothing in Drishti changes. Connectors are retried by themselves with growing waits
  ([13.8](#138-retries-what-failed-is-tried-again-by-itself)); **Retry now** (`POST /api/v1/admin/retry/connectors`) tries at once.
- **A connector failed to start**: correct it in **Admin → Connectors** (**Test connection** gives the reason with a hint) or its file; it restarts by
  itself within seconds. A plugin configured under `drishti.sources.plugins` in `application.yaml` is not retried: correct it and restart.
- **A connector's file has a mistake**: the last good configuration keeps running; Health (`connectors.badFiles`) and the Connectors page give the
  message; fix the file or restore an earlier text from History ([DATA_GUIDE.md section 9](DATA_GUIDE.md#912-health-and-problems)).
- **Healthy but slow**: give it more time in `application.local.yaml`, then restart (raise the link budget only as far as needed: every view with slow
  links waits longer); for lake and stream connectors a bigger `cache-mb` helps too.

  ```yaml
  drishti:
    sources:
      fetch-timeout: 20s       # default 10s
    graph:
      link-budget: 100ms       # default 40ms
  ```
- **Out for a long time**: disable the connector in Admin → Connectors (or `drishti.py connector disable <name>`: an entry of the switch ledger), with no
  restart; views of its kinds then fail at once instead of waiting for timeouts. `DRISHTI_LAKE_ENABLED=false` turns the packs' lake connectors off at start.

**Verify.** Admin → Health shows `status: UP`, `sourcesDown: 0`, `failedToStart: 0` and no `connectorsDown`; `curl -s -o /dev/null -w "%{http_code}\n"
http://localhost:18480/api/v1/views/ir-curve/CRV-USD-OIS` prints `200` with `timings.fetch` well below the timeout; linked entities show values.

### 20.2 A Sutra is broken, or an edit does not show

A *Sutra* lays out the view of a family of entities: one YAML file, `<name>.v<N>.sutra.yaml`, first key `rachana: 1.2`, read from the enabled packs'
`sutras/` folders and the site folder (`drishti.rachana.dirs`, `./sutras`, `DRISHTI_SUTRAS`; the grammar: [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md)).
**An invalid edit never takes a view down**: a changed file is reloaded within about 250 ms (`drishti.rachana.reload-debounce`); if it is invalid the last
good version stays live and the problems are reported with file, line and column. A Sutra that was never valid is not used (inference lays its entities
out).

**Symptoms.** `GET /api/v1/sutras/problems` is not `{}`; after an edit views show the old layout; *How this view was built* shows `inference` only; the log
has `sutra problem` lines; a save in the Build workbench fails with a `DRS-2xxx` message.

**Step 1. List the problems.** `curl -s http://localhost:18480/api/v1/sutras/problems | python3 -m json.tool` gives `{}` or each file with its problems,
for example `{"code": "DRS-2021", "message": "unknown panel kind 'tabel'", "location": {"file": "…/cmd-forward.v1.sutra.yaml", "line": 41, "column":
11}}`; the log has one line per problem (`sutra problem <file>:<line>:<column> <code> <message>`).

| Code | Meaning | Typical fix |
|---|---|---|
| `DRS-2001` | the file cannot be read or parsed (YAML syntax; a tab at the start of a line) | fix indentation (spaces only), quotes or colons at the line |
| `DRS-2004` | a file in a Sutra folder is not a Sutra file: a `.sutra.md` or a plain `.yaml`/`.yml` | convert a `.sutra.md` (below); rename to `<name>.v<N>.sutra.yaml`; move other YAML out |
| `DRS-2009` | `rachana:` is missing, or names a version this server does not read | put `rachana: 1.2` as the first key |
| `DRS-2010`, `DRS-2011`, `DRS-2012` | a required key missing; an unknown key (often a typo); a value of the wrong type | add, correct or quote it |
| `DRS-2020` | a bad name or version, or no site folder to save into | lower-case kebab names, a positive `version`; set `drishti.rachana.dirs` |
| `DRS-2021`, `DRS-2022`, `DRS-2023` | an unknown panel kind; a missing required option; an option the kind does not take | use a kind of RACHANA_REFERENCE.md; add or remove the option |
| `DRS-2024`, `DRS-2025`, `DRS-2026`, `DRS-2027` | a duplicate panel id; a key not F1–F12 or used twice; more than 8 strip figures; `area` not `main` or `right` | correct it |
| `DRS-2028` | the same name and version in two files | raise one `version`, or delete the duplicate |
| `DRS-2032` | the file could not be read at all (nested too deeply); the others load | simplify it |
| `DRS-2033` | a key written twice, a second document after `---`, or a YAML tag | write each key once, one document, no tag |
| `DRS-2101` | an expression does not compile, or is past `max-expression-depth` (200) or `max-expression-length` (10,000) | fix the Rachana-EL; write long sums with `sum(...)` |

<a id="step-1a-a-sutramd-or-plain-yaml-file-drs-2004-drs-2009"></a>**A `.sutra.md` or plain `.yaml` file (`DRS-2004`, `DRS-2009`).** Sutras are
YAML only; convert Markdown Sutras from the repository root (files or folders):

```bash
python3 tools/rachana/md_to_yaml.py sutras --delete
```

It prints one line per file (`sutras/rates/my-swap.v1.sutra.md -> sutras/rates/my-swap.v1.sutra.yaml`), keeps the `sutra` block with its comments,
adds `rachana: 1.2` and turns the prose into `notes:`; without `--delete` the `.md` files stay (and stay reported) while you compare. A file then starts:

```yaml
rachana: 1.2
sutra: my-swap
version: 1
match: { kind: ir-curve, where: "$.currency == 'USD'" }
```

**Step 2. Which version does a view use?** `GET /api/v1/views/ir-curve/CRV-USD-OIS` gives `provenance.layout` (`Sutra cmd-forward v1 + inference`); `GET
/api/v1/sutras` lists each Sutra with `latest`, `versions` and `where`. The old version with the file listed in `problems`: the edit is invalid (step 3).
The old version and no problem: the server never saw the edit: a wrong folder, a pack not enabled (`GET /api/v1/packs`), `drishti.rachana.hot-reload:
false` (changes apply at the next restart), or a save waiting for review (step 4). `inference` only: no Sutra's `match.where` is true for the entity.
Another Sutra's name: one with a higher `priority` (or a more specific `where`) matches first.

**Step 3. Find the error in the Build workbench.** Open the Sutra at the entity
(`http://localhost:17480/studio?sutra=cmd-forward@1&kind=ir-curve&id=CRV-USD-OIS`) and press **Ctrl+Enter** to preview the editor's text against it: problems
are listed by line, a click jumps to one, and nothing changes on the server.

**Step 4. A save is a proposal** with review on (`drishti.governance.enabled`, the default) until an approver approves it (`GET
/api/v1/sutras/proposals`, **Views → Approvals**); with four-eyes on nobody approves their own (`DRS-2007`); a proposal made against a live Sutra that
changed since is stale (`DRS-2006`: reject it and propose again from the live version).

**Fixes.**

- **Fix the file in place** and save; hot reload applies it. **Not in a generated pack**: most shipped packs' Sutras start with `Generated by
  tools/packgen/… Edit the taxonomy, not this file.` A fix there works at once but the next generator run undoes it and the generated-file check fails
  (`pack manifests out of date`): use it only to restore service, then change the generator ([BUILD_GUIDE.md](BUILD_GUIDE.md#301-how-the-shipped-packs-are-generated)).
  To change a generated layout for your site only, save a higher version in the site Sutra folder.
- **Fix it in the Build workbench.** **Save** needs `DRISHTI_STUDIO_SAVE=true` and the `author`, `approver` or `admin` role (`GET
  /api/v1/studio/settings` answers `{"approve":true,"review":true,"save":true}`). It checks the Sutra first, saves into the first site folder
  (`./sutras/<domain>/<name>.v<version>.sutra.yaml`), and cannot overwrite a pack's Sutra under the same name and version (`DRS-2028`): raise `version`.
- **Go back to the last good version**: revert the file in version control; workbench saves have `GET /api/v1/sutras/{name}/history`.

**Verify.** `GET /api/v1/sutras/problems` returns `{}`; the view's provenance names the new version (`Sutra cmd-forward v2 + inference`); the log's latest
`sutras loaded: N names, 0 problem file(s), 1 changed` confirms the reload.

### 20.3 Live latency high, or live views stop ticking

How live updates work is in [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#1-live-updates); the normal numbers in
[BENCHMARK.md](../admin/BENCHMARK.md).

**Symptoms.** `p99Ms` of `GET /api/v1/health/live` stays above 40 for more than a minute (normal: single digits), or the alert on
`drishti_live_latency_p99_milliseconds` fires; values change in bursts or late; the Live button keeps an **amber** ring (*Reconnecting…*) or values stop
while the source ticks; new live views fail with `DRS-5001 too many live streams on this server`.

**Step 1. Read the live counters.** `curl -s http://localhost:18480/api/v1/health/live` on a healthy server: `{"streams":12,"topics":5,"frames":11652,
"p50Ms":0.886,"p99Ms":1.917}`. Both p50 and p99 high (tens of ms): every frame is slow (step 2). p50 low, only p99 high: occasional stalls (step 3). Both
`0.0` while people say views are live: nothing ticks (step 4). `streams` near `drishti.live.max-streams` (20,000): the server is full (fix C).

**Step 2. Why are frames slow?** CPU and heap on Admin → Health (`heapUsedMb` near `heapMaxMb`: fix D; host CPU with `top`). A live frame is a rebuild of
the view, so time one (`GET /api/v1/views/ir-curve/CRV-USD-OIS` → `timings`): a `bind` of tens of milliseconds is a heavy Sutra; `fetch` or `links` near their
budgets a slow source ([20.1](#201-source-down-or-slow)). `drishti_view_seconds{quantile="0.99"}` above 0.040 confirms that views themselves are slow.
Hundreds of distinct entities each ticking fast multiply the work (fixes A, B).

**Step 3. Occasional stalls.** The server should run ZGC (`-XX:+UseZGC`, generational only, as the images do): check with `ps -o args= -C
java | grep drishti-server` (fix D if missing); `jvm_gc_pause_seconds_max` shows the longest recent pause. A burst of first views (a morning start, a
reconnect) shows as `drishti_live_streams` jumping by hundreds and settles within one 30 s window.

**Step 4. Nothing ticks.** Only live sources tick: `GET /api/v1/sources` lists each with `live` and `health` ([20.1](#201-source-down-or-slow)). A picked
past date never streams (the Live button is red with pause bars, the date box amber). Stream straight from the server: `curl -N
http://localhost:18480/api/v1/views/ir-curve/CRV-USD-OIS/stream` shows `event:view`, then `event:frame` lines as the source ticks; only `event:view` and the
response ends: the entity is not live; only `:hb` every 15 s: the source sends nothing (for Kafka, check the topic). `ticking: false` on the demo source
freezes every demo entity.

**Step 5. The browser receives no frames.** Stream through the console as the browser does: `curl -N "http://localhost:17480/api/channel?s=view:ir-curve/CRV-USD-OIS"`
(with sign-in on add `-b "drishti_session=<your cookie>"`) shows `event: channel`, `event: view`, then `event: frame`. Frames from the console but not
through the proxy: the proxy buffers ([11.3](#113-tls-and-the-reverse-proxy)). *Paused while hidden*: the tab was hidden 10 s and gave its subscriptions
back. Several console processes behind a load balancer and further tabs never tick: sessions are not sticky and the hosts do not relay (fix E). One view
`Static` among very many live tabs: it reached `live.max_subscriptions` (32, console).

**Fixes** (a server configuration change needs a restart; live views reconnect by themselves):

- **A. Coalesce more**: `drishti.live.frame: 100ms` in `application.local.yaml` (a busy entity costs at most one frame per interval).
- **B. Make the expensive view cheaper**: open the Sutra named in the provenance in the Build workbench and bind less (fewer columns and rows in large
  tables, simpler expressions).
- **C. Add capacity or cap streams**: another server behind the load balancer, or `--drishti.live.max-streams=5000` (over it, `DRS-5001` and the browser
  retries).
- **D. The JVM**: `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseZGC" java -jar drishti-server-*-exec.jar`.
- **E. Sticky sessions or the relay** for several console processes: `ip_hash;` in nginx's console `upstream`, or the cross-host relay ([5.6](#56-the-consoles-worker-processes)).

**Verify.** Within one 30 s window `p99Ms` is below 40; on a live view the Live button glows without an amber ring and its values change as the source ticks; the metric stays below 40 for the next hour.

### 20.4 Users cannot sign in

How sign-in works: the user types a name and password on the console's `/login`; the console asks the server (`POST /api/v1/auth/login`) with its own
short-lived service token signed with `DRISHTI_TOKEN_SECRET`; the server checks the password, counts failures and locks the account after 5 (for 15
minutes). On success the console opens a session on the server (`POST /api/v1/auth/sessions`) and sets a signed cookie naming it (`drishti_session`,
signed with `DRISHTI_SESSION_SECRET`); on later requests it asks whether the session still stands and who the user is now (cached `auth.recheck_seconds`,
10) and sends a fresh token with the user's current roles. Sessions last 10 hours. With single sign-on the provider replaces the password step. Users,
roles and the audit log: [ADMIN_GUIDE.md](ADMIN_GUIDE.md).

| What the user sees | Most likely cause | Go to |
|---|---|---|
| "Unknown user or wrong password." for one user | a wrong name or password (exact: `drishti-dev-admin`, not `admin`), or the account is disabled | Step 1 |
| "This account is locked after repeated failures." (`DRS-6005`) | 5 failed attempts | Fix A |
| "Unknown user or wrong password." for **everyone** | console and server disagree on `DRISHTI_TOKEN_SECRET`, or the console has none | Step 3 |
| "Sign-in unavailable: backend unreachable: …", or right after a correct password | the console cannot reach the server, or the server could not open a session (an older server, the identity database down) | Step 4 |
| Signed in, but pages fail with `DRS-5010` | tokens refused: secrets differ, or clocks differ by more than 30 s | Step 3 |
| Signed in, then back at sign-in within seconds | the session ended on the server (signed out elsewhere, disabled, deleted, password reset; audit `signed-out`, `sessions-ended`); or the *secure* cookie over plain HTTP to another host name | Step 2; HTTPS, or `DRISHTI_SECURE_COOKIE=false` for a private trial |
| Every page leads to *My account* (`403 DRS-6010`) | a password change is due (first sign-in or after a reset) | change it there |
| A button does nothing: `403 DRS-5002 refused: this request came from another site` | the proxy changes the `Host` header | `auth.allowed_origins` ([11.3](#113-tls-and-the-reverse-proxy)) |
| An entity or link says "no access" / `DRS-5002` | the user's roles lack the kind, or its pack is not theirs or is off | Fix D |
| "Single sign-on is unavailable" or "The sign-in provider said: …" | OIDC configuration or the provider | Step 5 |
| No sign-in page at all, no users or roles apply | security off on the server and sign-in off in the console (`/api/v1/about` says `"securityEnabled": false`): the development default | turn both on with one shared secret ([2.5](#25-start-the-server), [2.6](#26-start-the-console)) |
| The console will not start: "auth.session_secret must be at least 32 characters" | the session secret is short (the server likewise refuses a token secret under 32 bytes) | set `DRISHTI_SESSION_SECRET` |
| No administrator can sign in | all locked out, or passwords lost | Fix E |

**Step 1. Look the user up** in **Admin → Users** (`active`, `locked` or `disabled`) or `GET /api/v1/admin/users`. Not listed: Fix C. Disabled: Fix B (a
disabled user with the right password still sees "Unknown user or wrong password."; the audit log gives the real reason). Locked: Fix A.

**Step 2. Read the audit log** (**Admin → Audit log**, or `GET /api/v1/admin/audit?subject=jdoe&limit=10`): `login-failed` (`unknown user` / `attempt 3`),
`locked` (`attempt 5`), `login-refused` (`locked until …` / `disabled`), `login`, `password-reset`, `sessions-ended` (`1 session(s): disabled`),
`signed-out`. No entries at all for a user who tried: the attempts never reached the server (step 3).

**Step 3. The shared token secret and the clocks.** With security on the server refuses any request without a valid token, the console's own sign-in
check included. Both read `DRISHTI_TOKEN_SECRET`, which must be identical and at least 32 bytes: compare the environment files. The refusal reads
`{"title":"unauthenticated","status":401,"code":"DRS-5010","detail":"bad token signature"}`; other details: `missing bearer token` (the console has no
secret), `token expired` (clock skew), `malformed token`, `unsupported token algorithm`. Tokens live 300 s and 30 s of skew is allowed
(`drishti.security.clock-skew`): `timedatectl | grep -E "synchronized|NTP"` should say `System clock synchronized: yes` on both hosts.

**Step 4. Can the console reach the server?** `curl -s -w ' %{http_code}\n' http://localhost:17480/readyz` calls the server as sign-in does:
`{"status":"UP","server":"reachable"} 200`, or `503` with a `detail` (a refused connection, a timeout, or `bad token signature`: step 3). From the
console's host `curl -s http://localhost:18480/actuator/health/readiness` should say `{"status":"UP"}`; otherwise the server is down or the console points
elsewhere (`DRISHTI_SERVER`).

**Step 5. Single sign-on.** The console's `DRISHTI_OIDC_ENABLED`, `_ISSUER`, `_CLIENT_ID`, `_CLIENT_SECRET`, `_REDIRECT_URI` and the server's
`drishti.security.oidc.*` (same issuer and client id) must agree, and the provider must accept the redirect URI (`<console URL>/auth/oidc/callback`).
"The sign-in provider said: …" quotes the provider's own error. Signed in at the provider but refused by Drishti: none of the user's groups maps to a role
and `default-roles` is empty: map the group in `drishti.security.oidc.role-map`.

**Fixes.**

- **A. Unlock**: a lock ends after 15 minutes (`drishti.identity.lockout`); now: **Reset password** in Admin → Users, which clears the failure count (give
  the new password over a separate channel).
- **B. Enable**: Admin → Users → **Enable**.
- **C. Create the user**: Admin → Users → **New user** with its roles (passwords at least 10 characters, `drishti.identity.min-password-length`).
- **D. Give access to a kind**: the user's roles (Admin → Users) or the role's kinds (Admin → Roles); then the kind's pack must be assigned to the user
  (or among *default packs*), ticked in their own pack menu and **on** in Admin → Packs.
- **E. No administrator can sign in**: a locked one is unlocked after 15 minutes. Otherwise back up the user store ([section 17](#17-backups-and-restore)),
  let the server recreate the development admin (only when the store holds **no** users and `DRISHTI_SEED_ADMIN` is `true`), sign in, change its password
  at once, restore real administrators and set `DRISHTI_SEED_ADMIN` back to `false`. The server refuses to delete, disable or demote the last
  administrator (`DRS-6006`).
- **F. Align the secrets**: the same `DRISHTI_TOKEN_SECRET` (32 or more bytes, `openssl rand -base64 48`) on both, then restart both. Sessions survive a
  console restart as long as `DRISHTI_SESSION_SECRET` does not change.

**Verify.** The user signs in at `/login` and lands on the terminal; an entity their roles allow (`TRD MX-20000001 <GO>`) loads; Admin → Audit shows a
`login` and no new `login-failed`.

## 21. Troubleshooting

Each row says what you see, the cause, and the check or fix. The commands assume the server on `18480` and the console on `17480` on the same machine.

**First checks**, which locate most problems:

```bash
curl -s http://localhost:18480/actuator/health                 # {"status":"UP",…}; "Connection refused": the server is not running or on another port
curl -s http://localhost:17480/healthz                         # {"status":"UP"}: the console process answers
curl -s -w ' %{http_code}\n' http://localhost:17480/readyz     # {"status":"UP","server":"reachable"} 200: the console reaches the server
curl -s http://localhost:18480/api/v1/about | python3 -m json.tool | head -20        # version, java, securityEnabled, Sutras, sources, packs
curl -s http://localhost:18480/api/v1/admin/health | python3 -m json.tool | head -12 # "status": "UP" and a summary of problems (an admin)
```

Both programs log to standard output (`docker compose -f deploy/docker/compose.yaml logs -f server` under Compose).

### 21.1 Building and starting

| You see | Cause | Fix |
|---|---|---|
| `Drishti needs Java 25 … Maven is running on Java N from <folder>` | Maven runs on an older Java (or a JRE: the build needs `javac`) | `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`; `./mvnw -v` must show 25. In IntelliJ: the project SDK, and **Maven → Runner → JRE** *Use Project JDK* |
| `UnsupportedClassVersionError … class file version 69.0` at start | `java` on the PATH is older than 25 | run the jar with a Java 25, or put it first on the PATH |
| `lake demo`: `No module named 'deltalake'` (or `yaml`) | this Python lacks the libraries | `python tools/drishti.py setup` with it (the libraries from the offline wheel pack, [2.3](#23-the-consoles-python)) |
| `Web server failed to start. Port 18480 was already in use.` | another server runs (`ss -ltnp \| grep 18480`) | stop it, or `DRISHTI_PORT=18481` and the console with `DRISHTI_SERVER=http://127.0.0.1:18481` (and `lake demo --server http://localhost:18481`); the console's own `[Errno 98] address already in use`: `DRISHTI_CONSOLE_PORT=17481`. The QA profile's port is 18580 |
| `contract <file> does not parse and is read as no contract` in the server log | a pack's `contracts/<kind>.contract.yaml` is not valid YAML (often an apostrophe inside a single-quoted line) | correct the file (write the apostrophe twice: `''`) and restart; until then that kind shows no titles, fields or links from its contract. Each repository's guard test `test_contracts_parse.py` catches it before a release |
| `pack '…' not found at …/pack.yaml` at start | a typo in `DRISHTI_PACKS`, or its module is off or not in the modules folder | use the pack names exactly; check `DRISHTI_MODULES_HOME` (the `resolved paths:` block) and the module's switch. Other loader messages: `declares pack 'x', expected 'y'` (the folder and `pack:` differ), `packs require each other in a cycle`, `… is defined by both pack 'a' and pack 'b'` |
| A pack you expected is missing | `DRISHTI_PACKS` lists others, or it is a retired example `DRISHTI_PACKS_EXTRA_DIRS` does not name | restart with the list you want, or **Load** in Admin → Packs |
| An old version runs | `target/` holds several jars and `*-exec.jar` runs the oldest | name the jar exactly, or build with `clean`; `/api/v1/about` shows the `version` |
| `the server cannot start: … nothing names its folder`, `… is '…', a relative path`, `… holds no identity database` | a launch root not named, or named relative, or a data folder nobody named | name the roots absolutely: `tools/drishti.py start server` does, the run configurations pass `-Ddrishti.home` and the settings file; a new data folder must be named ([CONFIGURATION.md › Launch roots](../admin/CONFIGURATION.md#launch-roots)) |
| A run configuration fails, is missing, or tests pass in a terminal but fail in the IDE | an IDE set-up issue | [IDE_GUIDE.md › Troubleshooting](IDE_GUIDE.md#6-troubleshooting) |
| `ModuleNotFoundError: No module named 'fastapi'`, or the console stops with *this Python lacks ...* | the console's Python lacks its libraries | `python tools/drishti.py setup` with that Python ([2.3](#23-the-consoles-python)); in PyCharm the project interpreter is that Python |
| `pack make` says no `drishti-server-*-exec.jar`; `lake build: ... pack.yaml: no such file` | the jar is not built; `--pack` is not the folder holding `pack.yaml` | build the jar; `--pack data/qa/packs/<name>/pack/<name>` |
| Smoke or doctor says `401 DRS-5010 missing bearer token` | sign-in is on | make an API token ([2.8](#28-a-personal-api-token-for-the-command-line)) |
| The console cannot be opened from another machine | a firewall, or `DRISHTI_CONSOLE_HOST=127.0.0.1` set somewhere | open 17480 (`sudo ufw allow 17480/tcp`) or unset the variable; open `http://<ip>:17480` (`hostname -I`); turn security on first |
| The log says `sutra hot reload polls the Sutra files` (Health `hotReload: POLLING`) | no inotify watches left (*User limit of inotify watches reached*) | still picked up; to use file events: `echo 'fs.inotify.max_user_watches=524288' \| sudo tee /etc/sysctl.d/60-inotify.conf && sudo sysctl --system`, then restart |
| `NATIVE BLAS NOT LOADED`, Health DEGRADED "BLAS runs on the pure-Java path" | the banner's *Reason*: no bundled build for the platform, a 32-bit JVM, `did not load` (cache folder not writable, jars missing), `self-test failed` | [14.9](#149-native-libraries-blas); `drishti.native.blas.mode: java` to run on Java on purpose |
| A picked date shows today's data, or BI shows nothing for a date | no lake | build the demo lakes ([2.4](#24-build-the-demo-lakes)); the server reads them without a restart |
| `LicenseHeaderTest` fails | a new file has no copyright header | `python3 tools/license_headers.py --fix` |

**On Windows:**

| You see | Do |
|---|---|
| `Drishti runs on Java 25 …; … says: … version "17…` | pass `--java-home` or set `DRISHTI_JAVA_HOME` to a JDK 25 folder |
| Health `DOWN: cannot reach C:\…\data\delta\demo (engine: native)` | no lake there: `tools\drishti.py --settings … lake demo --engine java`, or `--lake-root` |
| Health `DOWN: no Delta tables under …` | the folder has no `<kind>\_delta_log`: check the root and the connector's `domain` |
| `… not abfs://…` (or `gs://`, `hdfs://`) | an Azure, Google Cloud or HDFS lake: the reader reads local disk and S3-compatible storage only |
| Windows Defender slows the first start | it scans the native libraries as they unpack; later starts are faster |

### 21.2 Things that failed to load or lost their connection

Packs, connectors, AI providers and MCP servers that fail are **tried again by themselves** ([13.8](#138-retries-what-failed-is-tried-again-by-itself)),
so most problems clear once the cause is fixed.

| You see | Cause and fix |
|---|---|
| A pack is "not loaded" and the problem names another pack | a kind, mnemonic or role both define: the second is refused. Remove the clash in either pack (or unload the other); it loads by itself, or **Retry now** (`POST /api/v1/admin/retry/packs`). Never retried: `drishti.packs.watch` is `off` |
| A connector is FAILED and "next retry in 5 min" does not change | classed **permanent** (credentials refused or a wrong setting, three times): fix the file (saving restarts the count) or **Retry now** (`POST /api/v1/admin/retry/connectors?name=<connector>`) |
| A connector shows "connection lost" although the store is up | the plugin reports `DOWN`; after three looks it is started afresh; **Test connection** in Admin → Connectors shows the plugin's own message |
| `no free connection in the market-store pool within 10000 ms (20 of 20 in use, 3 waiting, longest borrow 41500 ms)` | every connection was borrowed longer than `pool-connection-timeout` (10 s). A long borrow is a slow query or a database that stopped answering (`pg_stat_activity`; `statement-timeout`, 5 minutes, ends one); many short borrows is load: raise `pool-size` after checking the database's `max_connections` ([14.8](#148-capacity-figures-database-pools-and-bi-scale)); keep `pool-size` at `scan-threads` plus the reads you expect |
| `connection leak suspected in the … pool` | a connection held longer than `pool-leak-threshold` (60 s); the line carries the borrower's stack. A legitimately long statement: raise the threshold for that connector; the same line for short work: the code leaks, report it with the stack |
| An AI provider shows ERROR, an MCP server DOWN | ERROR: it could not be set up (type not installed, an `${ENV}` unset): fix it, or retry it with `POST /api/v1/admin/retry/ai` (`/mcp` for an MCP server). DOWN: the last call failed; it is reconnected on the schedule. With `drishti.ai.watch: off` nothing is retried |
| An AI provider answers `HTTP 401 (authentication failed …)` or 403 | in order: the variable the file names is set **in the server's process** (`GET /api/v1/admin/ai` says `no api key: set GROQ_API_KEY`); the key belongs to the vendor and `base-url`; Azure `auth: entra`: tenant, client id, secret; Bedrock 403: credentials, region or the account's model access; `no AWS credentials`: the SDK's chain found none |
| `rate limited` (HTTP 429) | the vendor's limit for the key: raise it, spread features over two providers, add `retries: 2` to the provider file, or lower Drishti's per-user limits ([ADMIN_GUIDE.md › 27.1.4 Policy](ADMIN_GUIDE.md#2714-policy)); Bedrock `ThrottlingException` is the account's quota |
| "could not be reached" with a private CA, or "the proxy refused the request" | `tls.ca-file` names the CA of the **server's** certificate; mutual TLS adds `tls.cert-file`/`tls.key-file`; a certificate with only a Common Name fails (re-issue with a SAN); behind a proxy `proxy.url`, `proxy.username`, `proxy.password` and `CONNECT` allowed ([DATA_GUIDE.md section 10](DATA_GUIDE.md#1011-troubleshooting)) |
| Too many retry lines in the log | the log has failures 1, 2, 4, 8…; raise `drishti.retry.max` (or per area), or `drishti.retry.enabled: false` |

### 21.3 The console and the server

| You see | Cause | Fix |
|---|---|---|
| Pages say `DRS-5003 backend unreachable`, with a bar *Server not reachable, retrying…* | the console cannot reach the server (not started, restarting) | nothing: the page reloads when it is back. Otherwise start the server, or correct `DRISHTI_SERVER` (`curl -s http://localhost:18480/actuator/health`; Admin → Health, `GET /healthz/backend`) |
| `/readyz` answers 503 `{"status":"DOWN","server":"unreachable","detail":"…"}` while `/healthz` is UP | the console runs but cannot reach the server; the `detail` says why (refused, timeout, bad token) | start the server, point the console at it, same `DRISHTI_TOKEN_SECRET`; it becomes ready by itself. Probes: liveness `/healthz`, readiness `/readyz` |
| The server's readiness is `DOWN` or `OUT_OF_SERVICE` while liveness is UP | joining a cluster, opening an engine's newest date (minutes on a large lake), building a shard it owns, a connector still starting; or drained | usually wait; Admin → Cluster shows what it waits for (`GET /api/v1/admin/node`: `readiness.waitingFor`, `drained`); **Undrain** or restart; a gate you do not want: `drishti.node.readiness.engines: false` (or `.joining`, `.shards`, `.connectors`). Never point a restart check at readiness |
| `ENG-5003` during a first open ("the kept images' disk cannot hold this build") | the disk holding the kept images (Admin → Caches → engines) is too full for the rows of the book being built, which stream to a scratch file beside the image while it builds (about 8 bytes a scenario and row, then the image). Nothing of the build is left. Free space on that disk, lower another folder's cap or purge dates in Admin → Caches, or lower `drishti.disk.min-free-gb` and `drishti.disk.min-free-percent` if the guard is stricter than the disk needs; then ask again |
| `ENG-5025` *preparing … since …: waiting for a build slot: 2nd of 3 (1 building; the limit 1 …); ask again in a few seconds* | the engine's image for that snapshot is queued behind other builds: builds run a few at a time (by cores, by each engine's memory fit and by a cap), first in first out. The engine stays up and is never marked faulted; the place is held for a short time, so a request for the same snapshot takes it again | ask again in a few seconds; the figure `engine-images` in Admin → Health shows running and waiting builds and what sets the limit. To allow more at once, raise the cap (and check the memory fit) instead of retrying faster |
| Pages are empty and the console's log says `DRS-5010 missing bearer token` | the server has sign-in on and the console not | start the console with the variables of [2.6](#26-start-the-console) |
| The Live button has an amber ring (*Reconnecting…*) | the stream dropped (a restart, a blip) or could not open in 10 s; the page keeps working | nothing: it reconnects; an older tab of a previous session: reload it |
| An amber ring after the tab was in the background (*Paused while hidden*) | the tab was hidden 10 s and gave its subscriptions back | show the tab |
| A view says *Static* although it ticks elsewhere, with very many tabs | one browser follows at most `live.max_subscriptions` (32) (`DRS-5003 this browser already follows 32 live subscriptions`) | close live tabs or panes, or raise it (well below `backend.pool_size`) |
| A new tab never loads, or typing gives no suggestions, with several live tabs | old tabs from an earlier console each holding a connection (browsers allow six per site) | hard-refresh old tabs (**Ctrl+Shift+R**); `Drishti.Channel.transport()` in the browser console says `shared-worker`, `leader` or `follower` |
| Charts are blank | the chart library did not load (a proxy, a strict extension) | `curl -s -o /dev/null -w "%{http_code}\n" http://localhost:17480/static/vendor/echarts/echarts.min.js` prints `200`; allow `/static/` through; hard-refresh |
| `400 DRS-5001` "path parameters (;) are not accepted" under `/api` or `/actuator` | the request path is not written plainly (a `;`, an encoded letter or `/`, a `.`, `..` or `//` segment) | send the plain path; encode only characters that are data in a name or id (`urllib.parse.quote(name, safe='')`, `encodeURIComponent`) |
| `/actuator/prometheus` answers 401 (`operational endpoints need an admin token or the metrics token`) or 403 | security on: only `/actuator/health*` is open | start the server with a long random `DRISHTI_METRICS_TOKEN` and give Prometheus the same ([13.4](#134-prometheus-grafana-and-the-suggested-alerts)); `curl -H "Authorization: Bearer $DRISHTI_METRICS_TOKEN"` then gives `200` |
| `/api/docs` answers 401 | with security on it needs any user's token (not the metrics token) | send a user's token, or read [API_REFERENCE.md](API_REFERENCE.md) |
| `API calls return DRS-5010 sign in first` | the session expired (10 hours) | sign in again |
| The console keeps moving between servers | *Console servers* on Admin → Health; the log `server ... set aside after 2 failed requests in a row` | fix the server it leaves; on a flaky network raise `backend.fail_after` ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)) |

### 21.4 Commands, views, dates and search

| You see | Cause | Fix |
|---|---|---|
| `DRS-4001 cannot read command '…'; type <MNEMONIC> <ID> <GO> with a mnemonic such as …` (or *no mnemonics are configured: is a pack loaded?*) | not a known mnemonic, a mnemonic with no id, or an id no pack recognises | `curl -s "http://localhost:18480/api/v1/command/suggest?q=TR"`: an empty list for every prefix means the pack is not enabled or not chosen; type `MNEMONIC ID` |
| *Pick an entity*: "0 of 0 match", "Nothing matches." | no id equals, starts with or is in a title like it | type less (`CRV CRV-U`), or `curl -s -G http://localhost:18480/api/v1/search --data-urlencode 'q=CRV CRV-U limit 5'`; empty for every id: the source is down ([20.1](#201-source-down-or-slow)) or the date has no data |
| `DRS-1001 no source holds ir-curve/NOSUCH` | a view address (bookmark, old link) names an id no source has | correct the id; each pack's guide under Help has examples |
| `DRS-5002 … may not open … entities` | your roles lack the kind, or its pack is not yours or is off | `GET /api/v1/me/packs`; tick the pack in the box menu, or ask for the pack, a role, or the pack switched on ([20.4](#204-users-cannot-sign-in) fix D) |
| I typed an id and got a pick list | the command named the *start* of several ids, or had a word, `*` or a comparison after it | type the whole id, or pick the row (click, or `↓` and `Enter`) |
| The pick list shows only ids, or odd columns | a kind without `columns:` in its pack shows its first plain fields; ids only: no plain top-level fields, or masked | `curl -s -G …/api/v1/search --data-urlencode 'q=LCR limit 1'` shows the `columns`; add `columns:` to the pack ([BUILD_GUIDE.md](BUILD_GUIDE.md#43-columns-the-key-fields-of-a-pick-list)); or name the fields in the command |
| A table shows only 25 rows; ↑ ↓ Enter do nothing | tables page (the choice is remembered per browser); the table has no focus | `›`, `»` or more rows per page; click a row or `Tab` to it |
| Suggestions do not appear | `curl -s "http://localhost:18480/api/v1/command/suggest?q=T"`: a list means the server is fine (refresh the page); empty: no enabled pack has that mnemonic, or every source missed the 30 ms budget | for a custom source declare `search` ([DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#10-connectors-choosing-combining-and-writing-one)) |
| Type-ahead misses a corrected past day | the day was restated with no data-load signal | **Reload** that day ([14.4](#144-the-multi-day-type-ahead-index)) |
| A panel says "No data available" | the document lacks what the panel needs, or another shape ("The data did not have the shape this panel expects": hover for the error) | **F9** shows the raw JSON to compare with the panel's `rows:` path; fix the Sutra ([20.2](#202-a-sutra-is-broken-or-an-edit-does-not-show)) |
| The About drawer says nothing about a number | the pack's `config/about.yaml` has no entry (a mistake is listed in `/api/v1/sutras/problems`, `DRS-2040`–`DRS-2044`) | [BUILD_GUIDE.md](BUILD_GUIDE.md#72-about-text-and-glossary) |
| The Ask box is missing, or says "Ask is unavailable" (`DRS-4008`) | Ask is off (`drishti.explain.ask.enabled` and the pack in `ask.packs`); the endpoint is down, slow or refused the key | the log line `ask failed for …`; [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiexplainask--ask-about-this-page-optional-off-by-default) |
| A linked entity shows `pending` or `missing` | `pending`: it did not arrive within the link budget (40 ms; 1 s through Drishti\*net); `missing`: no source has it | a slow source ([20.1](#201-source-down-or-slow)); open the link for the real error |
| A view does not tick | a picked date (amber) is a static snapshot; or the source does not stream (`provenance.live` false) | press **Live**; ([20.3](#203-live-latency-high-or-live-views-stop-ticking)) |
| "No data held for 2026-08-03: no dated store has … for that date" | no dated store holds the entity that day (history too short) | `ls data/delta/demo/<domain>/<kind>/`; pick a covered date, or `lake demo --as-of 2026-10-30` |
| "Latest data on or before … is from …" | not an error: the newest earlier day | |
| `DRS-4003 business date … is before the history window` / `cannot read business date` | dates go back `drishti.business-date.history` (`P5Y`), as `yyyy-MM-dd` | `GET /api/v1/business-date` shows `earliest`; weekends and holidays roll back |
| "Known at" changes nothing | only versioned sources (Delta, Iceberg) honour it; a lake copied without times lost its history | copy lakes with `cp -p` or `rsync -t` |
| `DRS-1007 <connector> keeps no earlier versions` | *known at* on a store with one version (files, PostgreSQL, Redis…) | clear *known at*, or route the history to Delta or Iceberg |
| `DRS-1001 <connector> holds ir-curve for <date> and does not list …` | the first store in line holds that date and not the entity: it is authoritative | none if intended; else reload that day into it |
| `DRS-4004 cannot read the condition: DRS-2101 unexpected '>' at 8`; `the condition ends early` | a typing error at that position | `= != < <= > >=`, `and`, `or`, `not`, `contains`, `startswith`; single quotes; `250k`, `1.5m`, `2bn`: `CDS where SPREAD_5Y > 100` |
| `DRS-4004 no ir-curve has a field 'nosuchfield'; did you mean …?` | a field no entity of the kind has (case does not matter) | a suggested name, or copy the path from **F9** |
| `DRS-4004 limit must be a whole number from 1 to 1000` | `limit` out of range | a number in range |
| A search returns nothing | a masked field never matches; an optional field is never true where missing | text matching ignores case (`currency = usd` finds `USD`) |
| "… results may be incomplete" | more than 20,000 entities scanned (`drishti.search.max-scan`) or a source slower than 3 s (`drishti.search.budget`) | narrow it, or raise the limits |
| "Incomplete: 1 source could not be read …" | a source failed, timed out or could not list the kind (`"partial": true`, `"failed": [...]`) | follow the reason; Health shows `lastError` ([20.1](#201-source-down-or-slow)) |

### 21.5 Sharing, email and chat

**The email never arrived** (a share reached the bell but not the mailbox):

| Symptom | Check and fix |
|---|---|
| The share answers `503 DRS-7012`, or the dialog offers no email | email is off: it needs `drishti.collab.email.enabled`, `spring.mail.host`, `drishti.collab.console-url` and sign-in on; `GET /api/v1/admin/collab/outbox` shows `available` |
| The server stops at start: "drishti.collab.email.enabled needs drishti.security.enabled" | turn security on, or email off |
| "2 of 8 have no address"; one person never gets mail | an administrator sets the address in Admin → Users; they turned it off (`notify.email.share`) or reached `limits.mails-per-recipient-per-hour` |
| Rows stay `pending` with `attempts` rising and "Could not connect" | the mail server is unreachable: fix host, port, firewall or TLS; set the SMTP timeouts; rows go out by themselves |
| Rows stay `pending` with no attempts | no server dispatches: `outbox.enabled` false everywhere, or started with email off |
| A row is `dead` with `550` or "Invalid Addresses", or after the last attempt | correct the address, then `POST /api/v1/admin/collab/outbox/{seq}/retry`; raise `max-attempts` or `max-backoff` for long outages |
| A row is `cancelled` | by design: the person lost the right, was disabled, or the address is malformed |
| The mail is in spam; it has no id or note | a From your server may send for (SPF/DKIM), `drishti.collab.email.from`; the pack is `link-only` |
| A Teams, Slack or webhook channel gets nothing | `GET /api/v1/admin/collab/bridges` (`status` names an unset variable or a URL not under `bridges.allow`); the route's `packs`, `kinds`, `events`; the bridge's outbox rows |
| A bridge post fails `HTTP 4xx`, or `HTTP 3xx (a redirect)` | the URL is wrong or revoked (make a new webhook, set the variable, restart, retry); use the final URL |
| The chat message shows `•••` | by design: written as `bridges.render-as` would read it |

**A shared link or comment shows other data**: a share pins the date. *You are seeing 29 Sep as known at …, as it was shared* is a versioned source
(**Go live** drops the pin); *this source keeps no earlier versions* (`DRS-1007`) gives the latest for that date; *the data has changed since it was shared*
with **What changed** is an undated or live source; *No data held* means the date never had the data.

**Someone was not notified, or cannot open the share** (the dialog and `POST /api/v1/shares` list who was skipped and why; mentions alike): *may not open
economy views* (their role lacks the kind), *does not have the pack* (assign it; a pack assigned but off is delivered with **Switch on**), *account is
disabled*, *some members may not open …* (a role addressed), no such name in the picker or `DRS-7002` (the directory lists people who share a pack with you;
`drishti.collab.directory.scope: all`), *A shared view you cannot open* (the right was lost after sending), `404` on `/share/sh_…` (not that person's link,
or cut in copying), `429 DRS-7003` (too many in a minute: wait `Retry-After`; `drishti.collab.limits.*`). A thread you cannot see is `DRS-7005`; a comment
past its edit window `DRS-7008`.

**Compliance**: holds, exports or verify answer `403` to an administrator: they need the `compliance` power (`roles.<role>.compliance`). The purge keeps
something older than retention: a hold covers it (the dry run counts `threadsHeld`), or every retention setting is 0 (the default). An export is `failed`
or its download `400`: `GET /admin/collab/exports/{id}` shows why; it downloads once, only by its asker, and is gone after `export-keep` or an interrupting
restart. `verify` reports a chain that *was changed* or *does not follow*: a revision row was edited outside the application: compare with an archived
`chains.jsonl` and restore from backup. A mention reached nobody: only people who may open the kind with its pack assigned are told. A comment shows `•••`:
quote values with `{$.path}` so each reader sees their own.

### 21.6 Connectors

| You see | Cause and fix |
|---|---|
| A connector is idle, not failed (`… installed but not configured …; it stays idle`) | enabled without settings: nothing to do if unused; else give it `settings:` in `config/connectors/<name>.yaml` (applied with no restart) |
| Health DEGRADED with `connectors.badFiles`, or `connector file site-quotes.yaml is not usable; the last good configuration keeps running` | not YAML, a top-level key other than `plugin`, `enabled`, `kinds`, `description`, `settings`, `name`; a `name:` that is not the file name; an unset `${VAR}`; a literal credential. Correct it (applied within `connectors-poll`, 5 s); `drishti.py connector test NAME`; a watch `STOPPED` or `OFF` needs a restart; names are lower-case letters, digits and hyphens |
| A kind answers `DRS-1011` | the pack names a connector with no file: **Create** it ([6.6](#66-connectors-where-a-pack-reads-its-data)) |
| `failedToStart` shows `no plugin named 'null'` or `'x'` | the file has no `plugin:`, or a misspelt one (`postgres` is `jdbc`); an extra plugin's jar goes in the lib folder (`drishti.lib.path`) |
| A connector fails behind a proxy: `HTTP 407 Proxy Authentication Required`, `refused to open a tunnel (CONNECT)`, `cannot connect to the proxy`, `cannot resolve the name … (DNS)` | Admin → Connectors → the connector → **Proxy** shows the proxy in effect and where it came from. From the server's host: `curl -v -x http://proxy:3128 --proxy-user svc:… https://target/` and `curl -v --proxytunnel -x http://proxy:3128 https://target/`. Correct `proxy.username`/`proxy.password`, ask for the target on the allow-list (port 443), correct `proxy.url` (`http://host:port`), add to `proxy.no-proxy` or `proxy: none` ([DATA_GUIDE.md section 10](DATA_GUIDE.md#proxy-11-troubleshooting)) |
| A TLS start-up message (`tls.keystore '…': wrong password`, `tls.key-file '…' does not match the certificate`, `tls.ca-file '…': file not found`), or `DOWN: … PKIX path building failed`, `No subject alternative DNS name matching …` | `openssl s_client -connect host:port -servername host -CAfile ca.pem -verify_hostname host < /dev/null` (`Verification: OK`); put the CA in `tls.ca-file` or `tls.truststore`; re-issue the server's certificate with SANs (last resort `tls.verify-hostname: false`); give client certificate and key for mutual TLS ([DATA_GUIDE.md section 10](DATA_GUIDE.md#108-start-up-checks-and-their-messages); each plugin's README) |
| `tls.* is set but … is not https://` (or `rediss://`, `tls.enabled is not true`) | `tls.*` beside a plain address: change the address (`https://`, `rediss://`, `amqps://`, `ssl://`) or remove the keys. Where a library cannot take a private CA per connector (the REST catalog's own connection) use the JVM truststore, `-Djavax.net.ssl.trustStore=…` |
| PostgreSQL connects but is not verified | the driver's `sslmode=prefer` encrypts without checking: `tls.enabled: true` with `tls.ca-file`, or `sslmode=verify-full` |
| `UP (TLS certificate CN=… (tls.cert-file) expires in 12 days …)` | rotate it and restart the source ([DATA_GUIDE.md section 10.10](DATA_GUIDE.md#1010-rotation)) |
| A Kafka connector skips every message of a topic: `a message in the Confluent wire format could not be read` | set `schema-registry.url` and `schema-registry.basic-auth: ${SR_KEY}:${SR_SECRET}` (Avro and JSON Schema are read; Protobuf is not supported yet) ([the Kafka connector](../../plugins/drishti-plugin-kafka/README.md#schema-registry-and-the-confluent-wire-format)) |
| Kafka `UP (catching up)` / `DOWN: … has no partitions yet` / `DOWN: no connection to the broker (reconnecting)` | wait for the replay (`indexedEntities` grows); create the topic; bring the broker back (`nc -z host port`; advertised listeners): it carries on by itself |
| Live view ticks from samples, not Kafka | `provenance.source` is a sample: `DRISHTI_DEMO_ENABLED=false` |
| ActiveMQ/RabbitMQ `rejected` grows; an old entity will not go | bodies must be JSON with an id (header or `id-field.<destination>`); send a delete (`deleted=true`) or clear the state store with the server stopped |
| ActiveMQ/RabbitMQ `DOWN: … (messages are not acknowledged and come again)`; entities gone without deletes; `UP (state store over its budget …)` | free or grow the disk under `state.root` (it resumes by itself); the store passed `state.max-gb` with `evict-oldest`: raise the budget and disk, or `when-full: warn` |
| Feed `DOWN: ConnectException` / `HttpTimeoutException` | the server's outbound internet or proxy; or `url: file://…` |
| Type-ahead does not offer an id; *Linked entities* is empty | `rest` and `jdbc` query mode cannot search; reverse lookups need `delta`, `jdbc` table mode, `aerospike` (`reverse-index`) or `demo` |
| Health `DOWN: no Delta tables under ./data/delta/demo/<domain>` | `ls data/delta/demo/<domain>/*/_delta_log`: build the lake or set `DRISHTI_DELTA_ROOT` |
| Admin health answers `403` | not an administrator: `/api/v1/sources` works for anyone |

### 21.7 Large loads: timeouts, grouped pages and caches

| You see | Cause and fix |
|---|---|
| "The server is very busy right now", or a panel counting down (`503 DRS-9501` to `DRS-9505`) | busy protection ([14.7](#147-busy-protection-refuse-politely-never-fall-over)): Health → Busy protection shows which reading is past its marker and the last refusals; the log says `busy protection: new ... waits: ...`. A short peak needs nothing; daily: more heap or another member, fewer concurrent heavy jobs, or move the levels; an urgent sign-off: the operator override |
| `DRS-1004` on every page, sign-in included, after the wait (up to `backend.timeout_seconds`, 15 s by default), while the server is healthy | the console's connection pool is full of live views (alerts, followed visuals, monitors) | close tabs, or raise `backend.pool_size` by the rule in [5.6a](#56a-sizing-the-consoles-connections-to-the-server) |
| `DRS-1004 … timed out` opening an entity | one read over `drishti.sources.fetch-timeout` (10 s): the first read of a date on a large lake, large row groups, a network share, an antivirus scanning reads. Open it again (the id map is then held); load with `lake build`; a local SSD excluded from scanning; or raise the timeout, keeping the console's `backend.timeout_seconds` (15) longer |
| A grouped page is slow or times out | its grouped pages are being built (after a load, or the first time: about 45 s a million documents); the log `derived pages <connector> (…): reading every document in one pass` then `built in N s`. Wait; if every restart rebuilds, keep `<data>/derived/<connector>` between runs |
| Health `<connector> DEGRADED: out of memory building the pages`, or `partial: … built from the first 100,000 of …` | `store: heap` did not fit or hit `max-stream`: `store: disk`, or more heap; then **Admin → Caches → Purge** the connector |
| A page over many members lists only 1,000 | not a fault: `max-members` (1,000); every total covers all; search for the rest |
| `documents are not cached on disk (…): reads go on without it` | another process holds the document cache's lock: the previous server still stopping, or a second server on the same data folder. After a restart wait for *documents are cached on disk again*; otherwise give each server its own `DRISHTI_DATA_DIR`, or `doc-disk-cache.enabled: false` |
| A page shows data from before the lake was restored or rewritten | a lake copied back with older versions: **Admin → Caches → Purge** all (`drishti.py server caches purge all`) |
| A temp folder `drishti-<pid>` is left; the temp base fills during a big query | the process was killed: delete it when no such process runs; point `DRISHTI_TMP_DIR` at a disk with room ([14.2](#142-temporary-folders)) |

### 21.8 Studio, Sutras and packs

| You see | Cause and fix |
|---|---|
| Studio's Save (or Submit for review) is disabled | `GET /api/v1/studio/settings` should show `"save": true`: `DRISHTI_STUDIO_SAVE=true` and the `author`, `approver` or `admin` role |
| A Sutra edit has no effect; "line 7 is indented with a tab"; `DRS-2033`; "expression nested deeper than 200 levels"; `.sutra.md` files listed after an upgrade | [20.2](#202-a-sutra-is-broken-or-an-edit-does-not-show) (Health `"sutras": {"hotReload": "WATCHING"}`; `STOPPED` needs a restart) |
| Approving fails with `DRS-2007` or `DRS-2006` | four eyes: ask another approver; stale: reject, re-apply on the live Sutra, submit anew |
| A pack's mnemonics are missing | `GET /api/v1/packs` (enabled?) and the box menu (chosen?); enable it, tick it; an administrator may assign it or switch it on |
| A pack problem in Admin → Health | `curl -s …/api/v1/admin/health \| python3 -c "import json,sys; [print(p['name'], p['status'], p['sutraProblems'], p['connectorsDown']) for p in json.load(sys.stdin)['packs']]"`; Sutras: 20.2; connectors: 20.1 |
| A pack is *off* in Admin → Packs, or its users get `DRS-5002` | an administrator switched it off (*Changed* says when and who; audit `pack-disabled`): **Switch on** (live) |
| A pack says *not loaded* | its folder is there but `DRISHTI_PACKS` did not name it: **Load** (live). *cannot load '<pack>': kind <kind> is defined by both pack '<a>' and pack '<b>'*: it clashes with a loaded pack |
| "Switch off" is greyed, or `'core' is needed by [market_data]; switch those off first` | switch off the dependants first |

### 21.9 Alerts on numbers

An alert's **history** (its edit page, `/alerts/measure/<name>`) says what every look did and why; *Check now* (or `POST /api/v1/alerts/rules/preview`)
says what it reads for you now.

| Symptom | Check and fix |
|---|---|
| It never fires | it is judged on **your** rows: *Check now* shows your number. A field alert fires when its condition **turns** true, on a change of the entity: is it Live and ticking, is the path right (**F9**)? |
| `skipped: masked for you, so it cannot be judged` / `there is no earlier number to compare with yet` / `the earlier number is zero` / `no data yet (…)` / `could not be read: …` | by design / a change alert's first look / use `abs` or a threshold / open the report or dataset: the same message shows; it resumes by itself |
| It fired once and never again; `held back by the cooldown until …` | it is **active** until the number is back inside by the hysteresis, then the cooldown: lower the hysteresis, or Pause then Resume; set `cooldown` |
| An after-load alert does not look; a live alert never looks | another kind (`trigger.kind`), a load not `ready`, `load-delay` not passed ([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)); the source is not live (the preview says `"live": false`) |
| A "no data" alert on a weekend or holiday | it cannot: business days of the server's calendar only; check `by` and the zone |
| `delivered.email` says `skipped: no email address on file` / `retrying: attempt 1 of 4 …` / `failed after 4 attempts` / `failed (permanent)` | an administrator sets the address / nothing (`drishti.retry.alerts.*`) / fix `spring.mail.*` or the address |
| `delivered."webhook:ops"` says `failed (permanent): … allowed-hosts` / `… is not set` / `HTTP 503` (retrying) or `HTTP 403` | add the host to `drishti.notify.webhook.allowed-hosts` (or `webhook.allow-http`) / set the `${ENV}` and restart / check the receiver; it verifies `X-Drishti-Signature` |
| `delivered.sms` says `skipped: no phone number on file` / `HTTP 401`; a text is cut off | `PUT /api/v1/me/phone`; the `${ENV}` credential of `drishti.notify.sms.*`; `sms.max-chars` (160) |
| `delivered.bridge` says `skipped: no bridge route lists the alert event` / `already posted for this alert within its cooldown` | a route with `events: [alert]`; by design one post per cooldown |
| A board tile never notifies, or would tell more than `max-audience` | `notify` needs a threshold of its level, a **published** board, readers; `POST /api/v1/bi/boards/validate`; narrow the audience or raise the setting |
| Several servers all look, or the same person is told twice | `drishti.alerts.enabled=false` on all but one; a tile and a personal alert are different alerts: pause one |

### 21.10 BI after an upgrade

BI reads only tables and models of the table layer, and only Rachana. Nothing is converted at start.

| Symptom | Check and fix |
|---|---|
| A file under `config/rupaka/datasets` or `config/rupaka/models` says `DRS-9196`; Admin → Artifacts refuses a `.dataset.yaml` | BI's old form: write it as a table or a model under `config/tables/` ([TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md)) |
| An expression says `DRS-9100` | not Rachana (`and`, `or`, `None`, `x if c else y`, `&&`, `[Measure]`): rewrite it ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#rachana-el-expressions)) |
| A dataset with `from:` or `derived:` says `DRS-9196` | write it as tables and a model of the layer |
| A bookmark to the dataset wizard or model designer opens Build › Tables & models | those screens are replaced: open the table or model there |

### 21.11 BI: refresh, live, visuals, Python and AI

| You see | Cause and fix |
|---|---|
| A dataset's refresh says `retrying` or `failed` | its layers' rebuild failed (`DRS-9026` a connector not running, a source error): the Refresh section and `GET /api/v1/bi/datasets/{id}/refresh` say why; `retrying` waits `drishti.retry.bi.*`; after `drishti.analytics.refresh.max-attempts` (4) it is `failed` until its next time: `POST …/refresh` once the source is back. `DRS-9010`: an unreadable schedule |
| A dataset never refreshes at its time; a refresh shows `interrupted` or runs at start-up | a **draft**, `drishti.analytics.refresh.enabled` false, the time is in the business-date zone, or `after-load` with no load; the state is in `<BI store>/refresh/state.json` (a missed schedule runs once at start, `catch-up`) |
| A year-to-date or prior-period figure is too small; a running total refused (`DRS-9020`) | time intelligence adds the rows the query read: give the report `dates: { from: … }`; `running(...)` needs the date on the visual's axis and cannot be filtered on |
| A map shows fewer countries | ISO alpha-2/alpha-3 codes or English names only (the visual names the rest, `Not on the map: KY`); regions as ISO 3166-2 (`AU-NSW`); drilled with no regional figures says so |
| A total shows `–` | a measure that does not add up was refused or is masked for you (hover); a matrix needs `subtotals: true` |
| No live indicator; a tile does not update; **Stale**, **Feed failing**, **Disconnected**, **Paused (tab in background)** | the dataset has no `mode: live` table, the channel failed, or `drishti.analytics.live.enabled` false (`GET /api/v1/bi/datasets/{id}/layers`: `live.state`); Stale: nothing heard for 30 s, or the source stopped pushing (`drishti.analytics.live.stale-after`); Feed failing: no running connector serves the kind (`DRS-9026`); Disconnected: reconnects by itself (`DRS-9051`: too many streams) |
| The live table has fewer rows; `pushes: false` and updates every 30 s | `drishti.analytics.live.follow-max` (2,000), `live: { rows }`, `max-rows` (50,000), `live: { age }`; no connector serving the kind pushes: name one that does (`source: { connector: <name>, kind: trade }`), or lower `resync` |
| A page mixing live tables and tables read from the lake shows a new lake load only with the next live update | the lake tables are re-read when the live tables next change | wait for the next live update, or reload the page |
| Intraday P&L updates look late, or are missing | intraday is a preview in this release and not for production use: the Kafka stream is off unless a site turns it on, and files act only when a site loads a batch of run kind `INTRADAY`; end-of-day VaR is not affected | do not rely on intraday figures; use the end-of-day run |
| The server refuses a lake file that says `format: files` | a whole lake on plain files is not supported yet | use `delta` or `iceberg` ([the files layout](stores/files.md)) |
| A masked name is a dash in a chart | the mask is applied in charts as a dash; the name stays hidden | tables and exports show the mask |
| A page stops waiting for a VaR answer on a large date | the console waits one minute (two for some pages) | ask again a little later |
| A visual says Stale, Not updating (`DRS-9181`/`9182`/`9183`), Asked once | the channel dropped; too many standing queries (`drishti.model.mq.max-subscriptions-per-user`) or a past date (a person follows at most 100 distinct questions; the same question on two visuals counts once) |
| A Perspective grid, pivot or chart of an older report is a plain table; `•••` in a column | no BI page loads WebAssembly: change the visual to a `matrix` or a chart; the column is masked for you |
| A board tile says "Not available"; never changes colour | the report or visual is gone or not yours (`GET /api/v1/bi/boards/{id}`: `problems` with `DRS-9052`); `on:` names a column the tile lacks, or the value is masked |
| A python visual, Python dataset or Notebook cell says `DRS-9074` (Run greyed *Off: …*) | Python does not run here, and why: compute off, the pool `python` missing or not strict, no strict sandbox (Windows, no Landlock), the interpreter not carrying the pinned versions, the queue full ([15.1](#151-switch-it-on)); `GET /api/v1/bi/python/runtime` |
| `DRS-9071`, `DRS-9072`, `DRS-9073`, `DRS-9075`; a python measure refused (`DRS-9013`) | the code raised or returned the wrong thing (traceback for `bi-author`); over `timeout`, `memory` or rows (`python-max-seconds`, `python-max-memory-mb`); an unlisted package, network, files or processes (pin it in `locks/python.in` and add it to `drishti.rupaka.report.python-packages`); a frame not matching the declared columns; show the measure in a python visual |
| A Vega-Lite visual says Not drawn, is empty, or "may not load anything from a URL" | the specification uses what drishti-chart does not draw (the message lists each path and what to use, [REPORT_FILE_FORMAT_STATEMENTS.md](rupaka/REPORT_FILE_FORMAT_STATEMENTS.md#16-vega-lite-visuals)); a field not in the rows (`DESK`, not `trade.DESK`); remove `data.url`/`loader` |
| The Notebook's extract is short; a SQL cell is refused (`DRS-9170`, `DRS-9072`) | `rupaka.notebook.max_rows` (10,000) of your rows; SQL is one read-only `SELECT` over the model, at most `sql_max_chars` |
| Calc: `No module named 'drishti_bi'`, `needs JavaScript Promise Integration`, `DRS-9002` | `import drishti_bi` in the cell; `await drishti_bi.query_async(...)`; you need the `bi` power |
| A window function reads `null`; a rank differs by reader; `DRS-9020` *no many-to-one path* | no row before or after; row rules apply first; group by a field every fact reaches, or ask the measures apart ([TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md#13-relationships-and-how-a-question-joins)) |
| A history query is empty or refused; a publish refused (`DRS-9040`) for a rename; *Roll back this import* `DRS-9004` | the live table has not been open long enough (Layers: `samples`); give the column a `path:` so the rename is recognised; an item changed since: export, then a bi-admin rolls back with force |
| A deployed pack's BI items did not appear | the import was held (deploy answer `bi.loaded: false`, audit `pack-bi-held`) or files not named `<name>.<kind>.yaml` |
| A theme or format refused (`DRS-9036`, `DRS-9032`); a Transform input refused (`DRS-9102`, `DRS-9108`) | the designer names the path; pick the kind and fields from the editor's lists |
| A subscription: `no SMTP host`, `retry`, `skipped: no email address`, `after-load` never runs, a PDF with fewer rows | `spring.mail.host` then *Run now*; retried per `drishti.retry.distribution.*`; Admin → Users; it waits for a load that finished ready; PDF draws `pdf-max-rows` (500) |
| Describe a report, Ask the data or Explain does nothing or is refused (`DRS-4017`, `DRS-4018`, `DRS-4020`) | the AI layer is off or you lack `bi-author` (`GET /api/v1/bi/ai/status`); the policy does not list your role for the feature (`drishti.ai.policy.features`); over your limit; the model's answer did not pass the check: rephrase. A subscription's summary needs `drishti.rupaka.ai.values: aggregates` |

### 21.12 Drishti\*net

Cluster set-up and its problems in depth are in [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md); the log names what the cluster does (`net: node ... joined`, `...
is suspect`, `refused a call from ...`) and **Admin → Cluster** shows the members, files and refused calls.

| You see | Fix |
|---|---|
| A node will not join (no members) | Admin → Cluster: *Cluster on*? `node.yaml` refused (the Files tab says why)? `curl -s <seed>/api/v1/net/ping` from the node must answer `401 DRS-5051`. `enabled: true` needs `secret: ${DRISHTI_NET_SECRET}` set in the environment; the seed reachable and enabled |
| `... is a loopback or wildcard address: the address this node advertises must be an address other machines can call` | members advertise a real address (`localhost`, `127.x`, `::1`, `0.0.0.0`, `::` and names resolving to them are refused): use the address the message names, or leave `advertise-url` out |
| `refused a call from ... bad signature`; `signed 75 s away from this node's clock` | the same `DRISHTI_NET_SECRET` on every node (rotate with the previous key accepted first); NTP on every node |
| `DRS-5052 ... cannot be reached now`, `DRS-5053 ... did not answer`; *Your selections were reset ... Pick again.*; a search partial naming a node | the node holding that data is down, drained or slow: Admin → Cluster → Members and Routing; start, rejoin or undrain it; **Remove** a node retired for good |
| Admin → Health says *Last administrator kept* | two administrators removed the last two at once: one was kept (audit `last-admin-kept`); make another administrator first |
| A member flaps between alive and suspect | a slow network or long pauses: raise `suspect-after` (and `dead-after`) in `gossip.yaml`, or fix the pauses |

## 22. Error codes

Every code, with its HTTP status and what it means, is in one table: [API guide, Error code table](API_REFERENCE.md#error-code-table). The Sutra and pack
problem codes (`DRS-2004`, `DRS-2009`–`DRS-2059`) are explained in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#problem-codes). This table keeps only the
codes whose cause or fix needs more than the meaning.

| Code | Cause and fix |
|---|---|
| `DRS-1011` | a kind is routed to a connector that has no file in `config/connectors/` (HTTP 404): the pack names a connector nobody defined, or its file was deleted. Create it in Admin → Connectors (the Create link on Admin → Packs → Data source pre-fills it from the template) or `drishti.py connector apply NAME.yaml`; the pack loads and Health shows `connectorsNotConfigured` |
| `DRS-1012` | history queries: the kind keeps no daily history here (`history: {<kind>: {enabled: false}}`, `drishti.history.enabled` off, or only today's data and no `series:`). Route the kind to a dated store or add `series:` |
| `DRS-1013` | history queries: no data in the range: widen it (for example `CRV CRV-USD-OIS 3M`) or move the date |
| `DRS-1014` | history queries: the connector did not answer within `drishti.history.timeout` (10 s), or `max-concurrent` history requests ran: a shorter range, or raise `timeout` and look at the connector |
| `DRS-1015` | the connector of the kind is restarting (its file changed, a retry) and was not back within 30 s (`503`): Admin → Connectors shows why the start is slow or failed |
| `DRS-1039` | a call into a module's code ended with an error of the Java runtime (HTTP 500: a class that does not link, a stack overflow): that call failed and the module call guard counted it. Repeated faults take the surface out (`DRS-1050`); the module's vendor needs the stack trace in the server log |
| `DRS-1050` | a surface of a module (its routes, kinds, functions, extensions) is out after repeated faults (HTTP 503; the answer names the time of the next trial): wait for the cool-down (`drishti.modules.guard.cool-down`, 5 minutes), or shut the module down and start it again from its lifecycle, or restart the server; the cause is in the log beside the faults |
| `DRS-1016` | a command an administrator turned off (HTTP 403; *<CMD> is not active on this server*): an administrator turns it on again in Functions (`FUNC`, or `drishti.py server commands`); the history says who, when and why |
| `DRS-1017` | a pack refused by the server's edition (HTTP 403): add it to the edition's `packs.enabled`, or `drishti.edition-spec.packs.allow-only: false` ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)) |
| `DRS-1020` | a compute engine runs on no server of the cluster (HTTP 404; its words, menus and pages are gone): its switch is off or it is `blocked` by an engine it needs. Admin → Engines or `drishti.py server engines on <engine> --with-needs --reason ...` ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)) |
| `DRS-4023` | a command the edition or your lens hides (HTTP 404): `FUNC` lists what you can use; an administrator adds it with `drishti.edition-spec.commands.also-allow` ([ADMIN_GUIDE.md](ADMIN_GUIDE.md)) |
| `DRS-2004`, `DRS-2009`–`DRS-2012`, `DRS-2020`–`DRS-2039` | a Sutra file failed a check: [20.2](#202-a-sutra-is-broken-or-an-edit-does-not-show) and [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#problem-codes) |
| `DRS-2057` | an event or source reference is wrong (a panel named in `@panel.event` or a `source:` that does not exist, a cycle, a panel called `parent`, a trigger not supported): `sutra lint` names the panel and line |
| `DRS-2059` | a Sutra's `layout:` does not read (an unknown key, columns off the 12-unit grid, an area or section the picture lacks): [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#layout-the-grid-areas-split-tabs-sections) |
| `DRS-2061` | a pack's `history:` block is wrong (the message names the key); the kind keeps the default history meanwhile: fix it and run `sutra lint <pack-dir>` |
| `DRS-4015` | the AI layer or the MCP client is off: `drishti.ai.enabled` / `drishti.mcp.enabled` and a provider ([ADMIN_GUIDE.md › 27.1 Model providers](ADMIN_GUIDE.md#271-model-providers)) |
| `DRS-4016` | the AI provider or MCP server failed or timed out: `GET /api/v1/admin/ai` shows its health; check its URL, key variable and TLS |
| `DRS-4017` | over the AI rate or cost limit for your user: wait, or an administrator raises the policy limit |
| `DRS-4019` | the model, provider, MCP server or tool named is not configured: check `config/ai/` or `config/mcp/` |
| `DRS-4020` | BI with AI: the model's answer could not be used (a draft that failed the report check after one repair, or not a query): say it more plainly, name the measure, or use a stronger model (`drishti.rupaka.ai.model`) ([GOVERNANCE_AND_AI.md](rupaka/GOVERNANCE_AND_AI.md#1-ai-in-bi-report-from-words-ask-the-data-explain-this-number)) |
| `DRS-4021` | history queries: more business days than `max-days`: narrow it with `FROM … TO …` |
| `DRS-5003` | raised by the console only: it cannot reach the server, a live stream was refused, or a browser is over its live-subscription limit ([21.3](#213-the-console-and-the-server)) |
| `DRS-5218` | not enough free disk to build a date (the guard, `drishti.disk.min-free-percent`, `min-free-gb`): Health → Disk shows which folder holds what; free space, lower a folder's cap or purge a date in Admin → Caches |
| `DRS-5219` | the data is held in memory only by contract, and this would keep it (a scheduled report, a picture or e-mail of a share, a note copying its values, an Ask): download the rows instead ([7.6](#76-the-in-memory-lake-memory-only-feeds)) |
| `DRS-5031` | a connector file or body is not valid (HTTP 422): bad name, unknown plugin or top-level key, a missing setting, a wrong type, a `name:` that is not the file name, or a literal credential (use `${ENV_VAR}` or `file:/path`) ([DATA_GUIDE.md section 9](DATA_GUIDE.md#912-health-and-problems)) |
| `DRS-5032` | a connector change conflicts (HTTP 409): another edit landed since you read it (reload the connector and apply your edit again; the edit is sent with the `ETag` you read), or the change switches off or deletes a connector packs use (read who uses it, then repeat with `?confirm=true` or `--confirm`), or a load or an index reload of the same lake or connector is already running (wait for it) |
| `DRS-5033` | no connector of that name (HTTP 404): `drishti.py connector list`; the file name is the name |
| `DRS-5034` | a connector's `where`, `set` or `map` cannot be used (not a predicate, a map file missing or wrong): the connector is refused at load, the reason on Admin → Connectors (DATA_LAKE_GUIDE.md section 6.2) |
| `DRS-5040` | Admin → Artifacts: no such pack, connector, BI file or archive (an archive older than `uninstalled-keep` is pruned) |
| `DRS-9203` | a compute pool is busy (HTTP 429): try again, or raise `workers.max` or the queue |
| `DRS-9501`–`DRS-9505` | busy protection: a new sign-in, date, download, BI run or bulk load waits (HTTP 503 with `Retry-After`): [14.7](#147-busy-protection-refuse-politely-never-fall-over) |
| `DRS-9304` | the record's lane holds more changes than `lanes.max-lane-depth`: try again in a moment; the draft is kept (HTTP 503) |
| `DRS-7003` | too many shares or directory searches in a minute (HTTP 429): wait the `Retry-After`; `drishti.collab.limits.*` |
| `DRS-7016` | the share's picture could not be made (HTTP 503): over `snapshots.timeout` or `max-bytes`, or the JDK has no font libraries (install fontconfig and freetype): send without a picture, or raise the limit |
| `DRS-8001` | an embedded view or its token request was refused: the embed token is missing, malformed, expired or for another audience, embedding is off, the server's key changed, or a live stream's token expired unrenewed. The host's backend gets a new token (5 minutes); check its `audience` against `drishti.embed.audiences` and the clocks; run the server with a persistent `drishti.embed.signing-key` |
| `DRS-8003` | the host application is unknown or disabled, or its secret or key is wrong (`invalid_client`), or embedding is off: check its id and secret, whether it was disabled or rotated |
| `DRS-8004` | over the embed rate (HTTP 429): `callsPerMinute`/`userCallsPerMinute` on the application, `drishti.embed.limits`; the console's own `embed.rate_per_minute` and `embed.max_streams` |
| `DRS-8006` | the element's contract version is no longer served (HTTP 410, the console): upgrade the element |
| `DRS-9002` | BI: you lack the power (`bi`, `bi-author`, `bi-steward`, `bi-admin`) or the workspace role the action needs (HTTP 403); an administrator grants it in Admin → Roles or BI settings |
| `DRS-9010` | a dataset's YAML is not valid (HTTP 422): the problem names the path; `POST /api/v1/bi/datasets/validate` |
| `DRS-9025` | too many queries at once, for the server or for you (HTTP 429): try again |
| `DRS-9029` | the planner estimated more rows than the query's budget (HTTP 413): a date filter, a rollup's fields, or `options.budget.rows` |
| `DRS-9030` | a report's YAML is not valid (HTTP 422): the designer's YAML tab or `POST /api/v1/bi/reports/validate` names the path |
| `DRS-9031` | a report names a field, measure, hierarchy, page, bookmark or slicer its dataset or report lacks (HTTP 422; usually a dataset that changed under it) |
| `DRS-9040` | publishing would break published reports (HTTP 409; the message lists them): fix the reports, keep the old names beside the new, or a `bi-admin` publishes with `force` ([GOVERNANCE_AND_AI.md](rupaka/GOVERNANCE_AND_AI.md#26-impact-what-breaks-if-i-change-this)) |
| `DRS-9043` | publishing is refused because its `tests:` fail or cannot run: run them with **Check** as the role named, fix the item or the expected value; a `bi-admin` may `force` (audited); `drishti.items.governance.refuse-failing-tests: false` turns the gate off |
| `DRS-9074` | Python does not run on this server now (HTTP 503), and the message says why: [21.11](#2111-bi-refresh-live-visuals-python-and-ai) |
| `DRS-9076` | a Python item's own tests failed, so it is not published (HTTP 422, the console): Check shows each test; fix it, or a bi-admin publishes with `force` |
| `DRS-9077` | a Vega-Lite specification could not be drawn: it names a `url` or a `loader`, or uses a feature drishti-chart does not translate |
| `DRS-9080` | no such BI run, or not one you may see (HTTP 404) |
| `DRS-9081` | too many runs (HTTP 429): `queue.per-user` (5) or the node's `queue.max` (200); wait or cancel one |
| `DRS-9087` | the node that owns the run did not answer (HTTP 503): try later, or *Re-run elsewhere* |
| `DRS-9088` | the run result store is full (HTTP 507): free space or raise `store.max-bytes` |
| `DRS-9100` | an expression in the old syntax (`[Measure]`, `&&`, `c ? a : b`): refused (rewrite it in Rachana, [21.10](#2110-bi-after-an-upgrade)). Also a dataset's structure: an unknown key, no `source:` or two, a name starting `pack.`, a `version:` that is not semver |
| `DRS-9101` | a dataset column: an unknown type, role, aggregate or additivity, `of:` naming no column, a `sum`/`avg` default on text, a query dataset that declares no columns |
| `DRS-9102` | a dataset source the server cannot use (a pack or kind not enabled, a query parameter not `as-of`, `business-date`, `from` or `to`, an unbound `:name`) |
| `DRS-9103` | a time mode the source cannot give (`live` over an array or a query, `history` with no `history:` block, a bad `every`, `age`, `storage` or `as-of`) |
| `DRS-9104` | the grain: a key that is not a column, a query or Python dataset with no `grain:` |
| `DRS-9105` | `extends`: the base is not published, a narrowing dataset with its own `source:` or another column type, `where:` without `extends`, a chain that extends itself |
| `DRS-9106` | a dataset's own security names another table's column (write it in a model), or a mask names no column |
| `DRS-9108` | an input of a Python dataset, or a `model` source's query, is not a model query; or its answer lacks a column the dataset declares (name the column's `path:`) |
| `DRS-9109` | a model reaches itself through a dataset whose source is a model (`model:a -> dataset:x -> model:a`): read it from another model |
| `DRS-9110` | a dataset whose root cannot be traced (no source down its `extends` chain, or a pack kind no enabled pack generates) |
| `DRS-9120` | a data model's structure (a bad name, version, alias, lifecycle, a dataset not published at the range named, a rollup on no alias) |
| `DRS-9127` | an expression that is not DEL v2 or does not fit where it is written (a Python construct, a bare column outside an aggregate in a measure, `x == None`, types that do not mix): `drishti.py bi expr validate` |
| `DRS-9130` | the security safeguard: a role restricted elsewhere in the model would see every row of an unrestricted dataset (409 at publish): give it a rule, or `may-see-all` under the model's `security` (audited) |
| `DRS-9131` | a warning: a model's row rules leave out roles that may read the dataset, so they see no rows of it: add a rule (`where: "true"`) or leave them out on purpose |
| `DRS-9132` | a warning: a measure hidden for some roles reads columns those roles still see: hide the columns too |
| `DRS-9140` | a report and its model do not fit (a `rachana: 2` report names a dataset, both `model:` and `dataset:`, or its own measures without a model): point it at one model |
| `DRS-9150` | a model query's shape (HTTP 422): the `fix` says what to set |
| `DRS-9151` | no model by that name and version you may read (HTTP 404): `GET /api/v1/bi/models` |
| `DRS-9152` | a field, measure, hierarchy or stable id the model lacks (HTTP 422); `fix` names a near match |
| `DRS-9155` | a filter the field's type does not allow, a value of the wrong type, an unknown relative window, a bad `top`, `having`, drill or totals level (HTTP 422) |
| `DRS-9156` | a field, filter or row rule a measure's fact does not reach many-to-one (HTTP 422): group by a field every fact reaches |
| `DRS-9161` | a filter, sort or `top` on a field masked for you (HTTP 403); `fix` offers the dataset's key |
| `DRS-9165` | a calculation group or item the model lacks (HTTP 422): `describe` lists `calcGroups` |
| `DRS-9166` | a filter-context function cannot be planned (HTTP 422): `via=` a relationship id, `parent_of` a hierarchy, `as_of` a fixed date; at most three deep |
| `DRS-9184` | with several Java nodes, the owner of the model's standing queries could not be reached (HTTP 503): retry; check `drishti.analytics.exec.nodes` and the owner's health |
| `DRS-9404` | raised by the console only (HTTP 404): an embedding page asked for an Elements module or script the console does not ship: check the file name and the library version in the `<script>` tag |

## Production deployment (Linux)

How to run Drishti in production: one machine or a cluster, as services under a dedicated user, behind TLS, with secrets in a
protected file, a real database, backups and upgrades. **Production is Linux only; Windows is for demo and QA (DEPLOYMENT_AND_QA_GUIDE.md), never production.** Every command below is exact; where a setting has a
full table, this guide links it instead of repeating it ([CONFIGURATION.md](../admin/CONFIGURATION.md),
[CLI_REFERENCE.md](CLI_REFERENCE.md), [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md), [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md)).
The developer and QA path (clone, demo lake, IDE) is [DEPLOYMENT_AND_QA_GUIDE.md](../DEPLOYMENT_AND_QA_GUIDE.md); **the demo profile is not for
production**: it carries development secrets and the development administrator.

**Conventions.** `<release>` is the release's folder name; `<host>` is the machine's real address (`ip route get 1.1.1.1`, the `src`
address), never `localhost`. Commands that change the machine run as root (`sudo`); the services run as the user `drishti`.

### Quick path

The whole install on one Linux machine, as root, in order. Each line says what you should see; the sections after it give the detail.
`<release>` is the release's folder name, `BASE` is the Python 3.13 of step 1 and `PY` the release's own Python made from it (step 4).

1. **A dedicated Python 3.13** for Drishti alone: `/opt/python3.13/bin/python3.13 --version` says `Python 3.13.<n>` ([section 1](#1-what-you-need)).
   Never the operating system's `python3` and never a Python shared with other work: installing Drishti's pinned libraries **upgrades pandas,
   pyarrow, tzdata and others in that Python**. Drishti never creates an environment or runs pip itself; a virtual environment you make yourself
   from that Python is fine (then `PY` is its `python`).
2. **Java 25 and the folders**: `java -version` says 25; make the user and folders of [section 2](#2-lay-out-the-machine).
3. **Unpack the binary package** into its own release folder (one archive holds the server, the modules, the console, the tools and the Python
   libraries; nothing is built on this machine): `sudo mkdir -p /opt/drishti/releases/<release> && sudo tar -xzf drishti-<release>-linux-x64.tar.gz -C /opt/drishti/releases/<release> --strip-components=1`,
   then `cd /opt/drishti/releases/<release> && sudo $BASE verify_package.py` says **`package verified`** ([section 3](#3-install-a-release)).
4. **Make this release's Python and install the libraries** (offline, from the package's `wheels/` folder): `sudo $BASE -m venv /opt/drishti/python/<release>`,
   link it in (`ln -s`, section 3), then two pip commands, one each, with that Python (`PY`):
   `sudo $PY -m pip install --no-index --find-links wheels -r wheels/requirements.txt` then
   `sudo $PY -m pip install --no-index --find-links wheels -r wheels/python.lock`; both end `Successfully installed ...`
   (or `Requirement already satisfied`). Then make the release `current`: `sudo ln -sfn releases/<release> /opt/drishti/current`.
5. **The data folder**: `sudo -u drishti $PY /opt/drishti/current/drishti/tools/drishti.py setup --data-dir /srv/drishti/data` makes its layout.
6. **Write `/etc/drishti/prod.ini`** ([4.1](#41-the-settings-file)), the secrets ([4.2](#42-the-secrets)) and the environment ([4.5](#45-the-environment-file)).
7. **Check with setup**: `sudo $PY /opt/drishti/current/drishti/tools/drishti.py setup --settings /etc/drishti/prod.ini --wheels /opt/drishti/current/wheels` ends with the line
   **`Drishti is ready.`** Any `[FAIL]` line names its fix: [3.1](#31-what-setup-tells-you). Setup changes nothing in the Python.
8. **Disk**: the data folder's disk has at least 20 GB free (`df -h /srv/drishti/data`), or you lowered `drishti.disk.min-free-gb` in `prod.ini`
   ([2](#2-lay-out-the-machine)); below the guard a date load is refused with 503.
9. **Services**: write the two units ([section 6](#6-run-as-services-systemd)), then `sudo systemctl daemon-reload && sudo systemctl enable --now drishti-server`.
10. **Start and verify**: `curl -s http://127.0.0.1:18480/actuator/health/readiness` says `{"status":"UP"}` (the first start can take minutes), then
    `sudo systemctl enable --now drishti-console` and `curl -s http://127.0.0.1:17480/readyz` says `{"status":"UP","server":"reachable"}`; sign in
    as the first administrator ([section 9](#9-check-it-works)).

### Contents

0. [Quick path](#quick-path)
1. [What you need](#1-what-you-need)
2. [Lay out the machine](#2-lay-out-the-machine)
3. [Install a release](#3-install-a-release)
4. [The settings and secrets](#4-the-settings-and-secrets)
5. [Database](#5-database)
6. [Run as services (systemd)](#6-run-as-services-systemd)
7. [Cluster (more nodes)](#7-cluster-more-nodes)
8. [TLS and the reverse proxy](#8-tls-and-the-reverse-proxy)
9. [Check it works](#9-check-it-works)
10. [Operate: logs, health, backups](#10-operate-logs-health-backups)
11. [Upgrade and rollback](#11-upgrade-and-rollback)
12. [Security checklist](#12-security-checklist)
13. [Troubleshooting](#13-troubleshooting)
14. [Command line reference](#command-line-reference)

### 1. What you need

| Need | Detail |
|---|---|
| **Linux**, 64-bit, systemd | Ubuntu 22.04+ or RHEL 9+ |
| **Java 25** | a 25 runtime: the distribution's `openjdk-25-jre-headless` / `java-25-openjdk-headless` (a JDK also works), or a Temurin 25 `.tar.gz`; `java -version` says 25. It runs the server; nothing is compiled |
| **A Python 3.13 base** | the package's wheels are for Python 3.13. Use the distribution's `python3.13` package where it has one, else build python.org's source once into `/opt/python3.13` (below). The operating system's own `python3` is not used when it is not 3.13, and a distribution's Python refuses `pip install` into itself (PEP 668): Drishti's libraries never go into it |
| **The release** | **the binary package** `drishti-<release>-linux-x64.tar.gz` (and its `.sha256`): the server jar, the module packages (`.dmod`), the console, the operator tools, the config templates, the systemd unit templates, the help documents, the licences, **the pinned Python libraries** (`wheels/`, offline) and `MANIFEST.json` (the versions of Drishti and of its pinned products, the hashes). It is built once per release by the build pipeline from the release's tags (`make_binary.py --release <release> --target linux-x64`), never on this machine: **the host needs no Maven, no compiler, no source and no internet** |
| **A database** | PostgreSQL for a cluster or any shared use ([section 5](#5-database)); SQLite is the default of a single node |
| **Memory** | the server's heap plus about 1 GB, plus RAM for the page cache of the mapped files; the console about 1 GB (4 worker processes). About 4 GB of heap per 400,000 documents a day, 8 GB for a million or more |
| **Disk** | the data folder (lakes if local, caches, logs, dumps): size it with the sizing planner |
| **A reverse proxy** with a certificate | nginx or your load balancer ([section 8](#8-tls-and-the-reverse-proxy)) |
| **NTP** | clocks within 60 seconds on every node of a cluster |

Nothing else is required: no Kafka or other broker, no Docker, no internet. Kafka, AI providers and the public data feeds are optional
and off as shipped; a stream connector whose broker is not there waits and says so, and the rest works.

**The Python 3.13 base** (once per machine, as root; skip the build where the distribution gives you `/usr/bin/python3.13`, and use that
path below in place of `/opt/python3.13/bin/python3.13`):

```bash
# the distribution's -dev packages for ssl, zlib, ffi, sqlite, bz2, lzma and readline first, then:
tar xf Python-3.13.<n>.tgz && cd Python-3.13.<n>
./configure --prefix=/opt/python3.13 --enable-optimizations
make -j"$(nproc)"
sudo make altinstall                        # altinstall: it never replaces the system's python3
/opt/python3.13/bin/python3.13 --version    # Python 3.13.<n>
```

**Never** use `--break-system-packages`. **Drishti never installs Python packages and never makes an environment**: you install the libraries
with the pip commands of [section 3](#3-install-a-release), and `setup` only checks them. The pinned libraries replace what the Python has
(pandas, pyarrow, tzdata and others), so the Python is **dedicated to Drishti**; one in its own prefix carries no `EXTERNALLY-MANAGED` marker.
A virtual environment you make yourself from it works the same (use its `python` wherever this guide says `/opt/python3.13/bin/python3.13`).
Both services run that Python; it is owned by root and read-only to the service user.

**Sizing.** Before a large deployment, plan it: `python3 tools/drishti.py admin capacity-workbook --out <folder>` writes the single-node planner workbook (the
committed copy is `docs/architecture/Drishti-Sizing-Planner.xlsx`), and **Admin → Capacity** compares today against the plan
([CLUSTER_GUIDE.md › Sizing](CLUSTER_GUIDE.md#15-sizing-memory-cpu-and-disk), [OPERATIONS_GUIDE.md › Memory, caches and capacity](OPERATIONS_GUIDE.md#14-memory-caches-and-capacity)).

### 2. Lay out the machine

```text
/opt/drishti/releases/<release>/       one release, unpacked from its binary package (drishti/, wheels/, MANIFEST.json, SHA256SUMS); root-owned, read only to the service user
/opt/drishti/releases/<release>/drishti/   the install folder of that release
/opt/drishti/python/<release>/        the Python of that release (made from the base Python 3.13, its libraries installed by you with the two pip commands; setup only checks)
/opt/drishti/releases/<release>/python  ->  /opt/drishti/python/<release>        (a link you make)
/opt/drishti/current   ->  releases/<release>     the running release: DRISHTI_HOME is /opt/drishti/current/drishti, drishti.python is /opt/drishti/current/python/bin/python3.13
/opt/drishti/previous  ->  releases/<old>         what a rollback switches back to (made by the first upgrade)
/srv/drishti/data/             the data folder (DRISHTI_DATA_DIR): everything Drishti writes; owned by drishti
/etc/drishti/prod.ini          the settings file: folders, lakes, databases, brokers (no secret in it)
/etc/drishti/secrets.ini       optional: passwords of the databases, brokers and lakes, given last (mode 600)
/etc/drishti/secrets.env       the secrets as environment variables (mode 600, root)
/etc/drishti/drishti.env       the non-secret environment of both services (mode 644)
/etc/drishti/release.env       the release's paths: all through /opt/drishti/current, so it never changes on an upgrade
/etc/drishti/server.args       the server's JVM options
/etc/drishti/                  ALSO the site folder (drishti.site.dir): every site file and every Admin change, never the release:
    connectors/                  connector overrides (only the keys a site changes), bindings.yaml, placement.yaml
    engines/                     the engines' switches Admin -> Engines writes (a missing file: the jar's own default)
    modules/, access/            module switches (over the release's shipped ones), licence.yaml, lenses, roles, assignments
    lakes/                       the site's lake files (a lake and the tables it holds, by path)
    ai/, mcp/, bi/               provider and MCP server files; the site's own BI files (read after the release's)
    console/application.local.yaml   the console's own approved settings
    application.local.yaml       the server's approved settings (Admin -> Configuration, four eyes)
```

The release folder is **never written**: root-owned and read only to the service user. Admin writes only to the site folder and the data
folder; a write that would land in the release is refused (`DRS-1038`) with the way out. Resolution is always release defaults, then the
site's files over them, then the secrets in memory ([PRODUCTION_STANDARD.md, Site configuration](../admin/PRODUCTION_STANDARD.md#2-site-configuration)).
The site folder is `/etc/drishti`; give it to the service user (`sudo chown -R drishti:drishti /etc/drishti/{connectors,engines,modules,access,lakes,console}`), and keep `secrets.*` root-owned.

```bash
sudo useradd --system --home-dir /srv/drishti --shell /usr/sbin/nologin drishti
sudo mkdir -p /opt/drishti/releases /opt/drishti/python /srv/drishti/data /etc/drishti/{connectors,engines,modules,access,lakes,console}
sudo chown drishti:drishti /srv/drishti/data
sudo chown -R drishti:drishti /etc/drishti/{connectors,engines,modules,access,lakes,console}   # the site's folders: what Admin writes
sudo chmod 750 /srv/drishti/data
```

What the data folder holds (made by the server as it needs them; `<data>` is `/srv/drishti/data`):

```text
<data>/
  identity/    users, roles, audit, settings (drishti.db: SQLite; unused when the identity database is PostgreSQL)
  fstore/      the content store: designs, collaboration, proposals, load history, BI items
  governance/, packs/, loads/, reports/, net/    state of the server
  delta/       the lakes, when they are local
  cache/, state/, derived/, index/, bi-store/     caches and markers (rebuilt from the sources)
  logs/        server.log, gc-server-<pid>.log
  dumps/       heap dumps (dumps/server)
  tmp/         tmp/server and tmp/console: each process's temporary files, removed on a clean stop
  console/     what the console keeps between runs
  nodes/<node>/net/    a cluster node's Drishti*net folder (section 7)
```

Logs, dumps and temporary files are under the data folder by design, never in the system's `/tmp`. Put the data folder on a file system
with room for the caches and a free-space guard that holds (`drishti.disk.min-free-percent` 10, `drishti.disk.min-free-gb` 20 by
default). Local lakes sit on the data disk or on a mount named in their lake file ([4.3](#43-lakes)); a cluster's are shared.

### 3. Install a release

```bash
# as root. BASE is the Python 3.13 of section 1; each release gets its own Python made from it
BASE=/opt/python3.13/bin/python3.13 ; REL=<release> ; R=/opt/drishti/releases/$REL ; PY=/opt/drishti/python/$REL/bin/python3.13

# 1. check the archive against the checksum published with it, unpack it into its own folder (one folder per release, never over another)
#    and verify every file of it: no build, no Maven, no network
cd /root && sha256sum -c drishti-$REL-linux-x64.tar.gz.sha256
sudo mkdir -p $R && sudo tar -xzf drishti-$REL-linux-x64.tar.gz -C $R --strip-components=1
cd $R && sudo $BASE verify_package.py                                    # "package verified: <n> files"
ls $R/drishti/lib/drishti-server-*-exec.jar                              # exactly one jar (the start refuses two)
ls $R/drishti/modules/*.dmod | head -3                                   # the module packages
cat $R/MANIFEST.json                                                     # the versions of Drishti and of the pinned products, the hashes

# 2. this release's own Python (never shared with a running release whose pins differ), linked into the release; then the libraries
#    from the package's wheels/ folder: two pip commands, one each (the lock file carries hashes, so pip takes it in its own run), offline
sudo $BASE -m venv /opt/drishti/python/$REL && sudo ln -s /opt/drishti/python/$REL $R/python
cd $R
sudo $PY -m pip install --no-index --find-links wheels -r wheels/requirements.txt
sudo $PY -m pip install --no-index --find-links wheels -r wheels/python.lock

# 3. make it the running release, make the data folder's layout (as the service user), write /etc/drishti/prod.ini (4.1) and let setup CHECK
#    everything; it ends with "Drishti is ready." or "Drishti is NOT ready: N to fix"
sudo ln -sfn releases/$REL /opt/drishti/current
sudo -u drishti $PY /opt/drishti/current/drishti/tools/drishti.py setup --data-dir /srv/drishti/data
sudo $PY /opt/drishti/current/drishti/tools/drishti.py setup --settings /etc/drishti/prod.ini --wheels /opt/drishti/current/wheels

# 4. the release is root-owned and not writable by the service user
sudo chown -R root:root $R && sudo chmod -R go-w $R
```

The package holds no source and no site configuration. The host needs only Java 25 and the dedicated Python: no Maven libraries, no mirror. Your own
jars (JDBC drivers, connector plugins) go in `/opt/drishti/releases/<release>/drishti/lib/ext`; copy them from the previous release on an upgrade.
Where the package comes from: the release pipeline builds it once from the release's tags (`make_binary.py --release <release> --target linux-x64`
in the platform's index repository, on a build machine with the JDK and the product repositories; the wheel pack is made on the same machine from
the pinned requirements), publishes the archive with its `.sha256`, and keeps `MANIFEST.json` as the record of what is in it. The same inputs give
the same bytes.

`setup --settings /etc/drishti/prod.ini` reads and keeps your settings file (never moves it), adds `drishti.python` (the Python it ran with:
the one both services and the server's compute work use) and writes no developer settings folder or IDE files in the home of whoever runs
it. `setup --check` changes nothing and only reports (exit 1 when something needs doing). The Python is shared by every release that names
it, and a release whose pins differ changes it for the others: **give each release its own Python** (a second prefix, or a virtual
environment you make yourself), linked into the release as `python` and named once through `current` ([section 11](#11-upgrade-and-rollback)).

#### 3.1 What setup tells you

Setup prints one line per check (`[  ok]`, `[todo]`, `[FAIL]`) and ends with `Drishti is ready.` or `Drishti is NOT ready: N to fix (above)`;
every `[FAIL]` ends with `Fix:`. Run it again after each fix.

| You see | It means | Fix |
|---|---|---|
| `[FAIL] libraries` ... `<name><spec> is not installed` | a pinned library is missing from this Python | run the two pip commands of section 3 with the Python setup ran with (the line prints them) |
| `[FAIL] libraries` ... `<name> <x> is installed, the requirement is <name><spec>` | an older (or newer) version than the pin | the same two pip commands: they bring it to the pin; `drishti-lake` must equal `lib/lake-wheel.pin` |
| `[FAIL] wheel pack: <file>.zip is still zipped` | the pack was given as a zip; setup never unzips | `unzip` it into the folder the line names (`/root/drishti-wheels`), run setup again |
| `[FAIL] libraries: no wheel pack found` | no folder with the `.whl` files where setup looked | unzip the pack and name it: `setup --wheels /root/drishti-wheels` (or `DRISHTI_WHEELS`) |
| `[FAIL] wheel pack` ... another system, architecture or Python version | the pack is for another machine or not Python 3.13 | fetch the `linux-x64-py313` pack of this release |
| `this Python is managed by the operating system` | setup ran with the distribution's Python (`EXTERNALLY-MANAGED`, PEP 668) | run setup with the dedicated Python 3.13 (or your own virtual environment); never `--break-system-packages` |
| `[FAIL] the server jar: no server jar in <home>/lib` | the package was not unpacked completely (or the wrong folder is named) | unpack the package again, `verify_package.py` says which file is missing or changed |
| `<n> server jars` | an old jar is still in `lib/` | keep exactly one `drishti-server-*-exec.jar` (your jars live in `lib/ext`) |
| `[FAIL] Java` ... `Java <n> is older than 25` | the JDK found is too old | install JDK 25; point `JAVA_HOME` or `drishti.java.home` in `prod.ini` at it |
| `[FAIL] <file>: <folder> is not writable` | the account running setup cannot write the settings file or the data folder | run setup as root (or as `drishti` for the data folder), or fix the owner of `/etc/drishti` and `/srv/drishti/data` |
| `[todo] drishti.python` | the settings file does not name the Python yet | run setup without `--check`: it writes the line |

Not from setup, but met on the first date load: with the data disk under the guard (`drishti.disk.min-free-percent` 10 and `drishti.disk.min-free-gb`
20) an engine's date is refused with `503 DRS-5218` or `DRS-9502`: free the space, or lower `drishti.disk.min-free-gb` in `prod.ini`
for a small machine (Admin → Health → Disk shows what holds it).

### 4. The settings and secrets

#### 4.1 The settings file

`/etc/drishti/prod.ini` holds every folder and named resource, by absolute path; the example with every lake, database and broker form is
`config/settings.examples/prod.ini`. A minimal file for the folders (production also needs the settings of [4.7](#47-first-start-with-the-production-profile): the profile, TLS, the licence files, pinned engines and the official roots):

```ini
# /etc/drishti/prod.ini: no secret in this file; a value runs to the end of its line, so no comment after a value
[roots]
drishti.home=/opt/drishti/current/drishti
# the release's own Python, through the link: setup would otherwise write the resolved folder and an upgrade would not switch it
drishti.python=/opt/drishti/current/python/bin/python3.13
drishti.data.dir=/srv/drishti/data
drishti.modules.home=/opt/drishti/current/drishti/modules
# the site folder: every site file and every Admin change; the release is never written (production refuses to start without it)
drishti.site.dir=/etc/drishti

[console.backend]
url=http://127.0.0.1:18480
```

`drishti.python` is the Python the server starts for its Python work (feeds, compute workers); the console runs under the same interpreter
([6.2](#62-the-console-unit)). Write it as the `current` link as above: `setup` ([3.1](#31-what-setup-tells-you)) does not change a line that is
there (it says `[skip] drishti.python`), so the upgrade switches the Python with the release.

Both services read the file (`-Ddrishti.settings.file=` on the server, `--settings` on the console, which takes only the keys under
`console.` and the keys it shares with the server). An explicit `-D` or command-line argument beats the files; the files beat the
environment. Admin → Configuration → Resolved paths shows every folder and the file it came from; passwords show as masked values.
The rules, sections and placeholders: [CONFIGURATION.md › The settings file](../admin/CONFIGURATION.md#the-settings-file--ddrishtisettingsfile).

#### 4.2 The secrets

Three secrets, each made once with `openssl rand -hex 32`, kept only in `/etc/drishti/secrets.env` (mode 600, owned by root; systemd reads
it as root). Never in `prod.ini`, in a unit file, under `config/`, in git or in a ticket.

```bash
sudo install -m 600 -o root -g root /dev/null /etc/drishti/secrets.env
sudo tee /etc/drishti/secrets.env >/dev/null <<EOF
DRISHTI_TOKEN_SECRET=$(openssl rand -hex 32)
DRISHTI_SESSION_SECRET=$(openssl rand -hex 32)
DRISHTI_NET_SECRET=$(openssl rand -hex 32)
DRISHTI_SEED_USERNAME=<the first administrator's user name>
DRISHTI_SEED_PASSWORD=<a long password of your own>
EOF
```

Under the production profile the first administrator is made only when `DRISHTI_SEED_ADMIN=true` is also in this file; the three `DRISHTI_SEED_*` lines are removed again after the first sign-in (section 4.4).

| Variable | Read by | What it is |
|---|---|---|
| [`DRISHTI_TOKEN_SECRET`](../admin/CONFIGURATION.md#every-placeholder) | server and console | signs the tokens of signed-in people; at least 32 bytes, **the same on the server and the console** (and on every node of a cluster). Whoever holds it can act as any user: treat it as a master key |
| [`DRISHTI_SESSION_SECRET`](../admin/CONFIGURATION.md#every-placeholder) | console | signs the console's session cookie; at least 32 characters |
| [`DRISHTI_NET_SECRET`](../admin/CONFIGURATION.md#every-placeholder) | every server of a cluster | the cluster key ([section 7](#7-cluster-more-nodes)); leave it out of a single node |
| [`DRISHTI_SEED_USERNAME`](../admin/CONFIGURATION.md#every-placeholder), `DRISHTI_SEED_PASSWORD` | server | the first administrator, made at the first start with no users; see [4.4](#44-the-first-administrator) |

Database and broker passwords go in `/etc/drishti/secrets.ini` (mode 600), given **last** on the settings list so it wins, under the same
sections and keys as `prod.ini` (`config/settings.examples/secrets.ini`); a key named password, secret, token or key is masked in logs and in
Admin. The list is then `-Ddrishti.settings.file=/etc/drishti/prod.ini,/etc/drishti/secrets.ini`.

#### 4.3 Lakes

A lake is one file per lake in `config/lakes/` with its tables; **where it is** is a section of `prod.ini`, so the release's `config/` stays
as shipped:

```ini
[lake.market]
root=s3://acme-market-store/drishti
storage.s3.region=us-east-1
```

Local lakes use an absolute path (`root=/srv/drishti/data/delta/market`); in a cluster every node reads the same lake at the same path
([7.3](#73-shared-data)). The lake loaders and the data inbox: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md).

#### 4.4 The first administrator

Sign-in is on in production (`DRISHTI_SECURITY_ENABLED=true`, `DRISHTI_AUTH_ENABLED=true`, [4.5](#45-the-environment-file)). The server creates the
first administrator at the first start with no users, when `DRISHTI_SEED_ADMIN=true` is set (production does not make one otherwise), from `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD` (the log says *Created the
first administrator ... with the password from the configuration*). Then:

1. Sign in, create the real administrators (**Admin → Users**), and give each their own password.
2. Disable or delete the first one if it was only for set-up.
3. Delete the three `DRISHTI_SEED_*` lines from `/etc/drishti/secrets.env`; once the store holds users they are not read again.

The built-in development administrator `drishti-dev-admin` with its default password is what a start gets when `DRISHTI_SEED_USERNAME` and
`DRISHTI_SEED_PASSWORD` are not set: never start production without the two variables. With `DRISHTI_SEED_ADMIN=false` and an empty store
**no** administrator is made at all. Single sign-on is an option (`DRISHTI_OIDC_*`,
[OPERATIONS_GUIDE.md › Security checklist](OPERATIONS_GUIDE.md#11-security-checklist)).

#### 4.5 The environment file

`/etc/drishti/drishti.env` (mode 644, no secret) is read by both services; `/etc/drishti/release.env` names the release folders **through the `current` link**, so an upgrade never edits it:

```bash
sudo tee /etc/drishti/drishti.env >/dev/null <<'EOF'
# the server
DRISHTI_SECURITY_ENABLED=true
DRISHTI_DEMO_ENABLED=false
DRISHTI_LOG_FILE=/srv/drishti/data/logs/server.log
DRISHTI_DRAIN_WAIT=240
SERVER_ADDRESS=127.0.0.1
# the console
DRISHTI_AUTH_ENABLED=true
DRISHTI_CONSOLE_HOST=127.0.0.1
DRISHTI_CONSOLE_PORT=17480
EOF
sudo tee /etc/drishti/release.env >/dev/null <<'EOF'
DRISHTI_HOME=/opt/drishti/current/drishti
DRISHTI_DATA_DIR=/srv/drishti/data
DRISHTI_MODULES_HOME=/opt/drishti/current/drishti/modules
EOF
```

`DRISHTI_DEMO_ENABLED` is `true` as shipped: set it `false`. `DRISHTI_CONSOLE_HOST=127.0.0.1` makes the console reachable only from this
machine, so only the reverse proxy reaches it ([section 8](#8-tls-and-the-reverse-proxy)); `SERVER_ADDRESS=127.0.0.1` does the same for the
server on a single machine (**remove it on a cluster node**, [section 7](#7-cluster-more-nodes)). `DRISHTI_SECURE_COOKIE` stays unset
(cookies are `Secure` by default). Leave `DRISHTI_AI_ENABLED`, `DRISHTI_MCP_ENABLED`, `DRISHTI_OFFLINE`, `DRISHTI_STUDIO_SAVE` and the data
inbox as shipped unless you want them ([12](#12-security-checklist)). Modules and engines are switched in the site folder, `/etc/drishti/modules/<module>.yaml`
(`enabled: true/false`) and `/etc/drishti/engines/<engine>.yaml`; Admin → Modules and Admin → Engines show and change them, and a change takes
effect at the next start. Every variable: [CONFIGURATION.md](../admin/CONFIGURATION.md#every-placeholder).

#### 4.6 The JVM options

`/etc/drishti/server.args` is a Java `@argfile`, one quoted option per line: the flags `drishti.py start server` passes, with every folder
under the data folder. Change the heap here. The GC log's folder must exist or the JVM does not start (the unit makes it).

```text
"-Djava.io.tmpdir=/srv/drishti/data/tmp/server"
"-Xmx8g"
"-XX:+UseZGC"
"-XX:MaxDirectMemorySize=256m"
"-XX:TrimNativeHeapInterval=60000"
"-Djdk.nio.maxCachedBufferSize=262144"
"-XX:NativeMemoryTracking=summary"
"-XX:+HeapDumpOnOutOfMemoryError"
"-XX:HeapDumpPath=/srv/drishti/data/dumps/server"
"-Xlog:gc*:file=\"/srv/drishti/data/logs/gc-server-%p.log\":time,uptime:filecount=5,filesize=20m"
```

ZGC is generational only, so the unit's command line needs no extra option for it. A shipped starting point is
`deploy/jvm/server-service.args` (a 4 GB heap, data folder `/opt/drishti/data`: change the paths).

#### 4.7 First start with the production profile

Under `drishti.profile=production` (spelled `prod` too; the profile is also on when the server runs with the Spring profile `prod` or `production`) the server refuses to start while any
of the settings below is unsafe or missing, and the log names every refusal with its fix. Work through these steps in order **before the first start**; the file of 4.1 holds the folders only.

1. **The profile and its settings** in `prod.ini` or the environment (the placeholders are in [CONFIGURATION.md](../admin/CONFIGURATION.md#every-placeholder)):
   `drishti.profile=production`; `drishti.site.dir` and `drishti.data.dir` as absolute folders outside the release folder; `drishti.production.tls` (`DRISHTI_PRODUCTION_TLS=proxy` when a proxy ends TLS in front, or `server.ssl` enabled);
   `drishti.security.secret` of at least 32 bytes (`DRISHTI_TOKEN_SECRET`, the same on the console); `drishti.access.dir` holding the `licence.yaml` you were issued; `drishti.engine-lib.licence`, the engines' licence file;
   for official results, the official root of each module that publishes them. A cluster also needs `drishti.production.net-tls` or an `https://` advertised address, and PostgreSQL for the identity database.
2. **The identity database is made by its administrator, not by the server.** Under production the server only *compares* the identity database with the release's schema file and refuses to start on any difference; an empty database is a difference.
   Before the first start the database administrator runs the schema file of the release against the database: `db/schema-sqlite.sql` for the SQLite file (`<data>/identity/drishti.db`) or `db/schema-postgres.sql` for PostgreSQL (both are in the server's jar under `db/`).
   If you start without it, the refusal lists each missing table, column or index with the statement that adds it. `drishti.identity.schema-verify-only` stays at its production default (on); setting it off is itself refused.
   Create `<data>/identity`, then for SQLite: `python3 -c 'import sqlite3,sys; sqlite3.connect(sys.argv[1]).executescript(open(sys.argv[2]).read())' <data>/identity/drishti.db schema-sqlite.sql`. In a source release the file is `kernel/drishti-identity/src/main/resources/db/schema-sqlite.sql`; from the server's jar:
   `unzip -p lib/drishti-server-exec.jar 'BOOT-INF/lib/drishti-identity-*.jar' > identity.jar && unzip -p identity.jar db/schema-sqlite.sql > schema-sqlite.sql`. For PostgreSQL, `db/schema-postgres.sql` of the same folder, run by the database administrator with `psql`.
3. **The first administrator.** Under production the first administrator is made only when `DRISHTI_SEED_ADMIN=true` is set, with your own `DRISHTI_SEED_USERNAME` (not `drishti-dev-admin`) and `DRISHTI_SEED_PASSWORD` (not the built-in one); `DRISHTI_SEED_DEMO_USERS` must not be set. Without `DRISHTI_SEED_ADMIN=true` an empty store has no administrator at all. After the first sign-in remove the three variables ([4.4](#44-the-first-administrator)).
4. **Engines are pinned.** `drishti.engine-lib.trust` must be `pinned`. Each engine then needs three things: the engine's version and the SHA-384 of its JAR in a site file, and the kit's certificate beside the JAR. An engine without them is **blocked** (`ENG-1012`): the server starts, but VaR, exposure and everything the engine computes are missing; Admin → Engines names the reason. Get the values from the JAR:
   `unzip -p <jar> 'META-INF/drishti-engine/*.engine.yaml' | grep -E '^(id|version|product):'` and `sha384sum <jar>`. The version is the engine's own, not the number in the JAR's file name (a JAR named `<product>-0.5.0.jar` may hold engine version 0.2.8). Write `<site>/engines/<engine id>.yaml` (one file for each engine id):
   ```yaml
   drishti:
     engines:
       <engine id>:
         engine: { version: "0.2.8", sha384: "<the 96 digits of sha384sum>" }
   ```
   The site's file is merged over the release's file; the release's files are not edited. The certificate `<jar name>.certificate.json` is not in the release package: the engine's own build writes it (`./mvnw clean install -DskipTests` in the engine's own repository, then `target/kit/<engine id>/<jar>.certificate.json` of each engine), and it holds the SHA-384 of that build's JAR, so it fits only that JAR; copy it beside the JAR in the engine folder. A new release carries new engine JARs, so renew the pin and the certificate of every engine at each upgrade ([11](#11-upgrade-and-rollback)); the old JAR and certificate go away (two JARs for one id are `ENG-1006`).
   **An engine a module names in `module.yaml` (`engines.python`)** has no JAR: its `sha384` is the digest of the module's Python engines, which `java -jar <server jar> module kit <the .dmod> --cases <its kit cases>` prints (`digest of its Python engines ...`) and Admin → Engines shows; its certificate travels in the package as `engines/<id>.certificate.json`. The digest covers the module id, the `engines` and `python` sections of `module.yaml` and every file of the module's Python package. **The node's Python interpreter and its installed libraries (site-packages) are outside the digest**: they are checked only by the module's `python.version` and `python.host-requires`, so keep the node's Python under your own change control. A module folder (not a `.dmod`) does not run Python engines under production.
   **One command does steps 4's copying and checking.** `python tools/drishti.py production profile --site <site> [--kit <engine build's target/kit>] [--module <.dmod or module folder>]` reads each JAR in `lib/engines` (id, version, SHA-384), writes `<site>/engines/<id>.yaml` with the pin (an existing file keeps its other keys), copies `<jar name>.certificate.json` beside the JAR from the `--kit` folders, and for each module package takes each Python engine's `engines/<id>.certificate.json` (named by engine id, carrying its version and the digest of the module's Python code), pins that version and digest and copies the certificate to `<site>/engines/`. It then checks every pin the way the server does and lists each engine that would be blocked, with `ENG-1011` or `ENG-1012` and the reason; exit 1 when there is one, 0 when all are pinned and certified (`--check` writes nothing; `--json` for scripts; `--kit-major` also requires the kit's major). At start-up the server logs one error line for each blocked engine, `engines: BLOCKED <id>: <code> <reason>`, so a missing pin is not found only in Admin → Engines.
5. **Licence files.** An engine runs only when the licence names its product; one whose product is missing is blocked with `ENG-1014`, one sentence naming the product, and nothing else is affected. `<site>/licence.yaml` (the `product:` of each pinned engine, as step 4 printed it):
   ```yaml
   licence:
     customer: <name>
     products: [ <product>, <product> ]          # the product: line of each engine's engine.yaml
   ```
   The platform engines need `drishti-platform`, `drishti-economy` and `drishti-engines` in the same list. `<site>/access/licence.yaml` names the modules: `licence: { customer: <name>, modules: [ "*" ] }`.
6. **Modules copied by hand.** Whoever copies new module packages into the modules folder by hand renews the folder's `first-party.yaml` afterwards: `java -jar <server jar> module first-party modules --out modules/first-party.yaml`. A release installed as a package does this itself.
7. **Start, then check.** `curl -s http://127.0.0.1:18480/actuator/health/readiness` says `UP`; Admin → Engines shows every engine **ready**, none blocked; sign in as the administrator of step 3.
8. **Acceptance.** `doctor --acceptance` is for the demo stack ([9](#9-check-it-works)); under production it needs `--server` (or `DRISHTI_SERVER`) and the first administrator's `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD` in its environment, and is meant for the rehearsal, not for a running site: verify a production server with the checks of section 9.

### 5. Database

Drishti keeps users, roles, sessions, audit and the content store in one **identity database**.

| | SQLite (the default) | PostgreSQL |
|---|---|---|
| For | a single node | a cluster, or any shared or heavy use (the access log alone adds millions of rows) |
| Where | `<data>/identity/drishti.db` | a database you run, with its own backup and high availability |
| Settings | none | `[db.identity]` (and `[db.store]` for the content store) in `prod.ini`, the password in `secrets.ini` |

PostgreSQL: create an empty database and a user that owns it. The identity schema is one **complete schema file** (`CREATE ... IF NOT EXISTS`, idempotent, **no migrations**). Under production the server only compares the database with it and refuses to start on a difference, so the database administrator runs the file once before the first start ([4.7](#47-first-start-with-the-production-profile)); outside production the server runs it at every start.

```bash
sudo -u postgres psql -c "CREATE ROLE drishti LOGIN PASSWORD '<password>'" -c "CREATE DATABASE drishti OWNER drishti"
```

```ini
# /etc/drishti/prod.ini
[db.identity]
url=jdbc:postgresql://db.example.internal:5432/drishti?sslmode=verify-full
user=drishti

# the content store, in the same database (config/store/store.yaml, backend: postgres)
[db.store]
url=jdbc:postgresql://db.example.internal:5432/drishti
user=drishti
```

```ini
# /etc/drishti/secrets.ini (mode 600)
[db.identity]
password=<password>

[db.store]
password=<password>
```

The content store's backend is chosen in its own file, `config/store/store.yaml` (`backend: postgres`; the ready-made variant is
`config/store.examples/postgres.yaml`; with `backend: filesystem` a cluster needs a shared mount at the same path on every node), and every
node of a cluster must read the same one. Settings and pools: [CONFIGURATION.md › `drishti.identity`](../admin/CONFIGURATION.md#drishtiidentity--users-passwords-and-the-identity-database),
[› The content store](../admin/CONFIGURATION.md#the-content-store-configstorestoreyaml). The server does not start when it cannot reach the
database. A cluster never uses SQLite. Backup and restore: [10.3](#103-backups).

### 6. Run as services (systemd)

Both units run the process **in the foreground** under systemd (`Type=simple`, the default): the server as the JVM itself, the console as
the Python of section 3 running `run_drishti_web.py`. Neither goes through `tools/drishti.py start`, which is for a terminal.

#### 6.1 The server unit

`/etc/systemd/system/drishti-server.service` (shipped in the package as `drishti/deploy/systemd/prod/drishti-server.service`, this guide's layout; copy it):

```ini
[Unit]
Description=Drishti server
After=network-online.target
Wants=network-online.target

[Service]
User=drishti
Group=drishti
WorkingDirectory=/srv/drishti
EnvironmentFile=/etc/drishti/drishti.env
EnvironmentFile=/etc/drishti/release.env
EnvironmentFile=/etc/drishti/secrets.env
Environment=MALLOC_ARENA_MAX=2
ExecStartPre=/usr/bin/mkdir -p /srv/drishti/data/logs /srv/drishti/data/dumps/server /srv/drishti/data/tmp/server
ExecStart=/bin/sh -c 'exec java @/etc/drishti/server.args -XX:+UseCompactObjectHeaders -Ddrishti.settings.file=/etc/drishti/prod.ini,/etc/drishti/secrets.ini -jar "$DRISHTI_HOME"/lib/drishti-server-*-exec.jar'
SuccessExitStatus=143
TimeoutStopSec=300
Restart=on-failure
RestartSec=5
LimitNOFILE=65536
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

- `exec java ...` in a shell lets the release's one jar be found by its name whatever its version (the shell expands the pattern), and
  `exec` makes the JVM the unit's main process, so SIGTERM reaches it.
- **The stop drains first.** On SIGTERM the server drains itself (`drishti.node.drain.on-stop`: in a cluster its forwarded work and any shards
  move to other members and readiness turns `OUT_OF_SERVICE`), waits at most `DRISHTI_DRAIN_WAIT` seconds (240), then shuts down
  gracefully (open requests finish, up to 30 s; exit 143 is a normal stop). `TimeoutStopSec` covers the drain, the graceful stop and a margin.
- If `java` is not on the unit's `PATH`, write your JDK's `bin/java` path in its place. Without a `secrets.ini`, leave it off the list.

#### 6.2 The console unit

`/etc/systemd/system/drishti-console.service` (shipped as `drishti/deploy/systemd/prod/drishti-console.service`):

```ini
[Unit]
Description=Drishti console
After=network-online.target drishti-server.service
Wants=drishti-server.service

[Service]
User=drishti
Group=drishti
WorkingDirectory=/srv/drishti
EnvironmentFile=/etc/drishti/drishti.env
EnvironmentFile=/etc/drishti/release.env
EnvironmentFile=/etc/drishti/secrets.env
ExecStart=/bin/sh -c 'exec /opt/drishti/current/python/bin/python3.13 "$DRISHTI_HOME"/drishti-console/run_drishti_web.py --settings /etc/drishti/prod.ini'
Restart=on-failure
RestartSec=5
LimitNOFILE=65536
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

The unit names the Python setup wrote as `drishti.python` (another, such as a virtual environment of your own, in its place). The console reads
`console.backend.url` from `prod.ini` (or `DRISHTI_SERVER`; `DRISHTI_SERVERS` for a cluster's entry nodes), listens on
`DRISHTI_CONSOLE_HOST`:`DRISHTI_CONSOLE_PORT`, and runs `DRISHTI_CONSOLE_WORKERS` (4) processes. Its temporary folder is `<data>/tmp/console`,
its state `<data>/console`, its log standard output (the journal).

#### 6.3 Enable and start

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now drishti-server
curl -s http://127.0.0.1:18480/actuator/health/readiness        # {"status":"UP"} when ready (the first start can take minutes)
sudo systemctl enable --now drishti-console
curl -s http://127.0.0.1:17480/readyz                           # {"status":"UP","server":"reachable"}
journalctl -u drishti-server -f                                 # the server's log; also <data>/logs/server.log
```

Start servers before consoles and stop them after (a console newer than its server cannot sign anyone in); the console unit's `After=`
does this on one machine.

### 7. Cluster (more nodes)

Several servers can act as one (**Drishti\*net**): each holds its packs and data, they find each other by gossip, a request for something
one node holds is forwarded to it, and the console moves to another server when its own stops. Choose a cluster when one machine's memory
or CPU is not enough, when the service must survive a machine's loss, or for upgrades without downtime. Production is **three machines**,
each with one server and one console, the lake and the database shared and highly available outside them
([CLUSTER_GUIDE.md › Three machines in production](CLUSTER_GUIDE.md#23-three-machines-in-production)). Sections 1 to 6 apply to every
machine; what differs is below.

#### 7.1 What is the same and what differs per node

| | Same on every node | Per node |
|---|---|---|
| [`DRISHTI_TOKEN_SECRET`](../admin/CONFIGURATION.md#every-placeholder), `DRISHTI_SESSION_SECRET`, `DRISHTI_NET_SECRET` | yes | |
| The release, `prod.ini` lakes and packs, `config/modules`, `config/engines`, `config/store/store.yaml`, the identity database | yes | |
| [`DRISHTI_DATA_DIR`](../admin/CONFIGURATION.md#every-placeholder) | the same path (each machine has its own folder) | its own contents |
| [`DRISHTI_NET_DIR`](../admin/CONFIGURATION.md#every-placeholder) | | `/srv/drishti/data/nodes/<node>/net` |
| `DRISHTI_DATALOAD_ENABLED=true` and `DRISHTI_DATALOAD_OWNER=true` | | on one node only, when the data inbox is used |
| `SERVER_ADDRESS` | **not set** (remove it from `drishti.env`) | |

Add the node's folder to `/etc/drishti/drishti.env` on each machine: `DRISHTI_NET_DIR=/srv/drishti/data/nodes/<node>/net`. On the console
machines also `DRISHTI_SERVERS=http://<host-a>:18480` (one entry node is enough: the console learns the others and fails over) and,
for consoles behind one load balancer, `DRISHTI_CONSOLE_RELAY_ACROSS_HOSTS=true` with **one** `DRISHTI_CONSOLE_RELAY_KEY` in `secrets.env` on
all of them; open `17490-17493` between the consoles.

#### 7.2 The node's Drishti\*net folder

Each node advertises its **real address**, never `localhost`, `127.0.0.1` or `0.0.0.0` (they are refused in `advertise-url`, in a seed's
URL and in every tool; [CLUSTER_GUIDE.md › Real addresses only](CLUSTER_GUIDE.md#12-real-addresses-only)). On each machine, as the
service user, with the cluster key in the command's environment so the check can see it (the key itself is never written to a file; the
files hold only the reference `${DRISHTI_NET_SECRET}`):

```bash
PY=/opt/drishti/current/python/bin/python3.13
D=/opt/drishti/current/drishti/tools/drishti.py
NET=/srv/drishti/data/nodes/drishti-b/net
KEY=$(sudo sed -n 's/^DRISHTI_NET_SECRET=//p' /etc/drishti/secrets.env)
sudo -u drishti mkdir -p "$NET"
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net set node.node-id drishti-b --dir "$NET"
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net set node.secret '${DRISHTI_NET_SECRET}' --dir "$NET"
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net set node.advertise-url http://<host-b>:18480 --dir "$NET"
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net set node.enabled true --dir "$NET"
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net add-peer drishti-a <host-a>:18480 --dir "$NET"   # not on the seed itself
sudo -u drishti env DRISHTI_NET_SECRET="$KEY" $PY $D net check --dir "$NET"                              # exit 0: every file would be taken
```

`drishti-a` is the seed the others are given; it needs no peer. The other files of the folder (`gossip.yaml`, `routing.yaml`, `access.yaml`)
have defaults. `net list` shows the folder; Admin → Cluster → Files edits it with the same checks.

#### 7.3 Shared data

Every node reads **the same lake at the same path**, and the same identity database and content store.

| Shared piece | How |
|---|---|
| The lake | an S3 or S3-compatible store (`root=s3://...`, nothing mounted: the recommended choice), or NFS mounted at the identical path on every node |
| The identity database and content store | PostgreSQL ([section 5](#5-database)); with `backend: filesystem` the content store's folder is a shared mount |

Each node's own data folder (caches, its net state) is not shared: it is rebuilt from the lake.

#### 7.4 Ports and firewall

| Port | Between | Notes |
|---|---|---|
| 18480 (server) | console to server, server to server | open between every pair of machines; never to users |
| gossip port | server to server only | `gossip-port: auto` chooses a free port; set a number (`net set node.gossip-port 7946`) and open exactly that |
| 17480 (console) | the reverse proxy to the console | the proxy's port 443 faces the users |
| 17490-17493 | console to console | only with `DRISHTI_CONSOLE_RELAY_ACROSS_HOSTS=true` |

```bash
sudo firewall-cmd --permanent --add-rich-rule='rule family="ipv4" source address="<net-of-the-nodes>" port port="18480" protocol="tcp" accept'
sudo firewall-cmd --permanent --add-rich-rule='rule family="ipv4" source address="<net-of-the-nodes>" port port="7946" protocol="tcp" accept'
sudo firewall-cmd --reload
# or: sudo ufw allow from <net-of-the-nodes> to any port 18480,7946 proto tcp
```

Member-to-member and console-to-server traffic can use TLS with mutual authentication (`server.ssl.*`, `https://` advertise URLs, `tls.*`
in `node.yaml`): use it where the network is not trusted ([CLUSTER_GUIDE.md › Security](CLUSTER_GUIDE.md#16-security-the-key-mutual-tls-nodes-per-role)).

#### 7.5 Start order

1. The shared pieces: the lake reachable, PostgreSQL up.
2. The seed server (`drishti-a`), then the others (any order).
3. The consoles last.

On each machine `sudo systemctl enable --now drishti-server`, then `drishti-console`. Check Admin → Cluster: every member alive, each with its
real address. A node stopped with `systemctl stop` drains itself first ([6.1](#61-the-server-unit)).

### 8. TLS and the reverse proxy

Users reach **only the console**, through a reverse proxy that terminates TLS. The server's `/api` is for the console; `/actuator` is for
monitoring only.

| Path | Exposed to users? |
|---|---|
| console `:17480`, everything | yes, through the proxy |
| server `:18480/api/...`, `/api/docs` | no |
| server `:18480/actuator/...` | no; monitoring only (with sign-in on only `/actuator/health` is open; the rest needs an administrator's token or `DRISHTI_METRICS_TOKEN`) |

The console listens on `127.0.0.1` ([4.5](#45-the-environment-file)); the proxy runs on the same machine, or on a balancer in front of the
consoles of a cluster (health check `GET /readyz`; no stickiness needed with the relay on). nginx:

```nginx
server {
    listen 443 ssl http2;
    server_name drishti.example.internal;
    ssl_certificate     /etc/ssl/drishti/fullchain.pem;
    ssl_certificate_key /etc/ssl/drishti/privkey.pem;

    location / {
        proxy_pass         http://127.0.0.1:17480;
        proxy_http_version 1.1;
        proxy_set_header   Host              $host;
        proxy_set_header   X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header   X-Forwarded-Proto $scheme;
        proxy_set_header   Connection        "";
        proxy_buffering    off;          # live updates
        proxy_read_timeout 1h;           # long-lived event streams
    }
}
server { listen 80; server_name drishti.example.internal; return 301 https://$host$request_uri; }
```

- **Live updates** use one long-lived Server-Sent Events connection per browser (`/api/channel`): the proxy must not buffer, its read
  timeout must be well above the 15-second heartbeat, and it speaks HTTP/1.1 to the console.
- **Cookies** are `Secure` by default, `HttpOnly` and `SameSite=Lax`: leave `DRISHTI_SECURE_COOKIE` unset once TLS is in place.
- **Cross-site requests**: the console refuses a state-changing request whose `Origin` is not its own host (`403 DRS-5002`); keep
  `proxy_set_header Host $host`. If your proxy changes the host, list the public origin in `auth.allowed_origins` in
  `drishti-console/config/application.local.yaml`.
- **Single sign-on** behind a proxy: set `DRISHTI_OIDC_REDIRECT_URI=https://drishti.example.internal/auth/oidc/callback` and register exactly
  that URL.
- **At a sub-path** (`https://host/drishti/`): `DRISHTI_CONSOLE_BASE_PATH=/drishti`; the proxy may keep or strip the prefix
  ([OPERATIONS_GUIDE.md › TLS and the reverse proxy](OPERATIONS_GUIDE.md#113-tls-and-the-reverse-proxy)).
- Do not add or loosen a content security policy at the proxy: the console sets a strict one.

### 9. Check it works

From the machine, then from outside:

```bash
systemctl is-active drishti-server drishti-console                        # active, active
curl -s http://127.0.0.1:18480/actuator/health/liveness                   # {"status":"UP"}: the process is up
curl -s http://127.0.0.1:18480/actuator/health/readiness                  # {"status":"UP"}: joined, newest dates open
curl -s http://127.0.0.1:17480/healthz                                    # the console answers
curl -s http://127.0.0.1:17480/readyz                                     # the console reaches the server
curl -s http://127.0.0.1:18480/api/v1/sources                             # 401 DRS-5010 "missing bearer token": sign-in is on
curl -sI https://drishti.example.internal/healthz | head -1               # HTTP/2 200 through the proxy
```

Then in the browser: a private window goes to the sign-in page; sign in as the first administrator ([4.4](#44-the-first-administrator));
**Admin → Health** is `UP`, shows no default-password warning (`GET /api/v1/admin/status` reports `"defaultAdminPasswordInUse": false`) and
lists the folders under `/srv/drishti/data`; **Admin → Configuration → Resolved paths** shows each root and the file it came from;
**Admin → Modules** lists the modules you expect; **Admin → Cluster** shows every member alive.

From a terminal, as the same Python (`--token-file` names a file holding an administrator's personal API token, mode 600):

```bash
PY=/opt/drishti/current/python/bin/python3.13; D=/opt/drishti/current/drishti/tools/drishti.py
sudo $PY $D server health --server http://127.0.0.1:18480 --token-file /root/drishti.token     # exit 0 only when the status is UP
sudo $PY $D doctor --server http://127.0.0.1:18480 --token-file /root/drishti.token           # green/yellow/red lines, each with a fix; exit 1 on any red
```

`doctor` checks Java, the jar, Python, the folders and ports (and with `--server` the token) and changes nothing. **`doctor --acceptance` is for a
demo stack only**: it signs in to the console as the *development administrator* and asks every check the release and the loaded modules declare, so
in production it fails by design (that administrator must not exist, [4.4](#44-the-first-administrator)). Production is verified by the
health checks above, `GET /api/v1/about` with an administrator's token, and an administrator's sign-in.

With `DRISHTI_TOKEN_SECRET` set (the token secret the server runs with), `doctor --acceptance` also reads the platform's own state as the administrator and
fails on: a pack that did not load (Health's *packs not loaded*, such as a field two modules declare apart); a connector of a loaded module's packs that is
not running; and an open critical `source-down` alert for one of those connectors. Acceptance fails when a pack did not load, an enabled connector or a store is not running, or a declared check fails. It also asks one record of each kind and reports a kind that returned none as a warning; a warning does not fail acceptance. Each warning is a `[WARN] <check>: <detail>` line,
said before the PASS line, which then reads `PASS (<n> kind check(s) to review)`, and beside any failure; `--json` carries it as level `warn`. A network feed that is off in the settings (one whose `enabled` resolves to
false, or offline mode) or not configured is no fault, as every module starts with no network or outside service: it shows as `connector <name> skipped:
... off in the settings`, and a kind only such connectors carry is skipped with them named. A connector that is enabled and failed or did not start, or a
store (a `lake`, `delta`, `iceberg`, `postgres`, `aerospike`, `files`, `memory`, `duckdb` or `iceberg-external` connector) that is not running, in any state,
including not configured or switched off, still fails, and the kinds it carries are always asked. A store that is running but whose health is degraded is
down for Health and fails too, with its state and health text (`is RUNNING, health DEGRADED: <reason>`). The only store skipped is one whose every kind
is a dataset of lake feeds on the store's lake that the server's feed list (Admin → Data loads → Feeds) shows off with no run, and whose lake the
server shows empty (the store's health says `no such folder`, or Admin → Lakes lists no table of that lake that exists); a store that is running is
never skipped: `its lake <lake> is filled only by the feed(s) <ids>, off in the settings: no data expected`. How each kind is asked follows what the server says about it: a kind no
connector carries, on the server's list or in its pack (a result the module computes when asked), is skipped as `computed on demand:
no stored record`, and a kind whose declared connector the server does not list is a warning; a kind its store indexes for
search (`layout.<kind>.search: true`, or a type-ahead) is searched by its command word; any other stored kind (bulk data, or a layout that
decides nothing) is asked of DATA (`GET /api/v1/data/<kind>` and its count on its latest day); a kind with no record is a warning.
The release's clean room and the drill run it after every start.

`doctor --acceptance` checks the node that holds the modules' stores. In a distributed placement, run it against that node (the main node); other
members do not open the stores and are verified by `status` and the cluster health page.

Operators who also work on the code: `drishti.py launchers --list` prints every IDE launcher with the exact command it runs and
`launchers --run "<name>"` runs one (the whole name, or a prefix that names one); neither is needed to run production.

### 10. Operate: logs, health, backups

#### 10.1 Logs, dumps and temporary files

| What | Where |
|---|---|
| server log | `journalctl -u drishti-server`; and `<data>/logs/server.log` (`DRISHTI_LOG_FILE`), rotated by the server (100 MB a file, compressed, 30 days, 1 GB at most: `drishti.logging.*`) |
| the JVM's GC log | `<data>/logs/gc-server-<pid>.log` (5 files of 20 MB) |
| console log | `journalctl -u drishti-console` |
| heap dumps | `<data>/dumps/server` (`drishti.disk.max-dumps`, 2: the oldest go at the next start) |
| temporary files | `<data>/tmp/server`, `<data>/tmp/console`; the left-overs of a crash are listed on Admin → Health for you to remove by hand |

#### 10.2 Health and monitoring

| URL | Auth | Use |
|---|---|---|
| `:18480/actuator/health/liveness` | none | restart the process if it fails |
| `:18480/actuator/health/readiness` | none | send traffic only when `UP`; `DOWN` (503) while an engine opens its newest date or the node joins; `OUT_OF_SERVICE` while drained |
| `:18480/actuator/info` | administrator or metrics token | the running version |
| `:18480/actuator/prometheus` | `Authorization: Bearer $DRISHTI_METRICS_TOKEN` | metrics for Prometheus (examples in `deploy/prometheus/`, `deploy/grafana/`) |
| `:17480/healthz`, `:17480/readyz` | none | the console (liveness, readiness) |

Set `DRISHTI_METRICS_TOKEN` (long, random, in `secrets.env`) before scraping with sign-in on. `drishti.py node wait-ready` waits for
readiness; `drishti.py node drain`, `undrain` and `status` act on one server ([CLUSTER_GUIDE.md › Drain before a stop](CLUSTER_GUIDE.md#81-drain-before-a-stop)).
Alerts and dashboards: [OPERATIONS_GUIDE.md › Monitoring and health](OPERATIONS_GUIDE.md#13-monitoring-and-health).

#### 10.3 Backups

Back up **what Drishti writes and what you configured**; caches are rebuilt. The full table is
[OPERATIONS_GUIDE.md › Backups and restore](OPERATIONS_GUIDE.md#17-backups-and-restore).

| What | Back up? | How |
|---|---|---|
| the identity database | **daily** | SQLite: `sqlite3 /srv/drishti/data/identity/drishti.db ".backup '/backup/drishti/identity.db'"` (safe while running); PostgreSQL: `pg_dump -Fc drishti` |
| `<data>/fstore/`, `governance/`, `packs/`, `loads/`, `reports/`, `net/` and `nodes/*/net/` (the node's `node-id` and net files) | **yes** | copy |
| `lib/ext`, your own Sutras | **yes**, in version control | commit or copy |
| `/etc/drishti/` (the site folder: `prod.ini`, `connectors/`, `engines/`, `modules/`, `access/`, `lakes/`, `console/`, `application.local.yaml`; and `secrets.ini`, `secrets.env`, units) | **yes**, securely | copy; version control for everything but the secrets, which are also in your vault |
| the lakes (`<data>/delta/` or the bucket) | by their owners | your data platform's policy |
| `<data>/cache`, `derived`, `index`, `bi-store`, `tmp`, `dumps`, `logs` | no | rebuilt, or diagnostics |
| `<data>/state/<connector>/` of ActiveMQ and RabbitMQ connectors | if used | with the server stopped |

```bash
#!/usr/bin/env bash
# /usr/local/sbin/drishti-backup.sh: keep 14 nightly archives of Drishti's own state (run from cron as root)
set -euo pipefail
D=/srv/drishti/data; stamp=$(date +%Y%m%d-%H%M); mkdir -p /backup/drishti
[ -f $D/identity/drishti.db ] && sudo -u drishti sqlite3 $D/identity/drishti.db ".backup '$D/identity/backup.db'"
keep=(); for p in fstore identity governance packs loads reports nodes; do [ -e $D/$p ] && keep+=("$p"); done
tar czf /backup/drishti/drishti-$stamp.tgz -C $D --exclude=identity/drishti.db* "${keep[@]}" /etc/drishti
ls -1t /backup/drishti/drishti-*.tgz | tail -n +15 | xargs -r rm --
```

**Restore:** `systemctl stop drishti-console drishti-server`; move the damaged folder aside; unpack the archive into `/srv/drishti/data`
(with SQLite `mv identity/backup.db identity/drishti.db`); `chown -R drishti:drishti /srv/drishti/data`; start; sign in and check Admin → Users
and Admin → Audit. A PostgreSQL database is restored with `pg_restore` before the start.

#### 10.4 Lake maintenance and secret rotation

Lake compaction and the lake build run as their own scheduled units ([OPERATIONS_GUIDE.md › Lake maintenance and scheduling](OPERATIONS_GUIDE.md#16-lake-maintenance-and-scheduling),
`deploy/lake-maintenance.yaml`). Rotate `DRISHTI_TOKEN_SECRET` on a schedule (90 days is common) and at once on any suspicion: put the new
value in `secrets.env` on every machine and restart all servers and consoles together; everyone signs in again
([OPERATIONS_GUIDE.md › The token secret is a master key](OPERATIONS_GUIDE.md#112-the-token-secret-is-a-master-key)).

### 11. Upgrade and rollback

An upgrade swaps **one thing**: which release folder `current` points at. Each release has its own folder and its own Python beside the
others; the site's settings, secrets and data folder are outside every release and are never replaced. Nothing is installed by Drishti and
nothing is installed into a Python that is running: the new release's libraries go into **another** Python, made and filled by you
(`setup` and `upgrade check` only check them). A rollback is the same switch the other way, with the previous release and its Python still as
they were.

```text
/opt/drishti/releases/2.9.11/            the release folder: drishti-console/, tools/, lib/, modules/, config/ (read only, root)
/opt/drishti/releases/2.9.11/python  ->  /opt/drishti/python/2.9.11      the Python of THAT release (a link you make)
/opt/drishti/releases/2.9.12/  and  .../python -> /opt/drishti/python/2.9.12
/opt/drishti/current   ->  releases/2.9.12     the running release: the only link an upgrade changes
/opt/drishti/previous  ->  releases/2.9.11     what a rollback switches back to
/etc/drishti/prod.ini, release.env, secrets.*   the site's files, outside the releases
```

A Python whose pins did not change may be the same prefix for two releases (`ln -s` to it from both); when the pins changed it must be another
prefix, because installing into the first would change the libraries of the console that is running on it, and of the rollback target.
Retired settings names are not migrated: the new server **refuses to start** and names each key to use instead (section 11.4).

#### 11.1 An install made in the old layout: make it switchable once

An install made as section 3 says is already switchable (`current` exists). Only an older install, unpacked as `/opt/drishti/<old>/drishti`,
needs this once, in the window of its first upgrade, with both services stopped. `<old>` is the release now running.

```bash
sudo systemctl stop drishti-console drishti-server
sudo mkdir -p /opt/drishti/releases /opt/drishti/python
sudo mv /opt/drishti/<old> /opt/drishti/releases/<old>                          # the unpacked release is the release folder
sudo ln -s /opt/python3.13 /opt/drishti/python/<old>                            # the Python it runs with, as its own prefix
sudo ln -s /opt/drishti/python/<old> /opt/drishti/releases/<old>/python
sudo ln -sfn releases/<old> /opt/drishti/current
sudo sed -i -e 's#/opt/drishti/<old>/drishti#/opt/drishti/current/drishti#g' -e 's#^drishti.python=.*#drishti.python=/opt/drishti/current/python/bin/python3.13#' /etc/drishti/prod.ini
sudo sed -i 's#/opt/drishti/<old>/drishti#/opt/drishti/current/drishti#g' /etc/drishti/release.env
sudo sed -i 's#/opt/python3.13/bin/python3.13#/opt/drishti/current/python/bin/python3.13#' /etc/systemd/system/drishti-console.service
sudo systemctl daemon-reload && sudo systemctl start drishti-server drishti-console
```

`prod.ini` and `release.env` now name `/opt/drishti/current` and never change again. The site's settings stay in `/etc/drishti`
(`drishti.site.dir`) and the data folder where it was.

#### 11.2 Prepare the new release (the old one keeps running)

```bash
NEW=2.9.12 ; BASE=/opt/python3.13/bin/python3.13 ; R=/opt/drishti/releases/$NEW
# 1. read RELEASE_NOTES.md and CHANGELOG.md of the new release (retired settings, storage changes); back up (11.3)
# 2. unpack the new binary package beside the others (nothing is built), verify it, carry over the site's own jars
cd /root && sha256sum -c drishti-$NEW-linux-x64.tar.gz.sha256
sudo mkdir -p $R && sudo tar -xzf drishti-$NEW-linux-x64.tar.gz -C $R --strip-components=1
(cd $R && sudo $BASE verify_package.py)
sudo cp -a /opt/drishti/current/drishti/lib/ext/. $R/drishti/lib/ext/
# 3. ask what the new release needs of its Python and of the site (read only)
sudo /opt/drishti/current/python/bin/python3.13 $R/drishti/tools/drishti.py --settings /etc/drishti/prod.ini upgrade check $R
```

The report says whether the pins changed (the lines `changed: markdown>=3.6  ->  markdown>=3.7` name each), what to do, and about the site
folder: that `drishti.site.dir` is set, is a folder outside both releases, and that its settings files hold no key the new release does not know.

- **Pins unchanged**: the new release may use the running Python: `sudo ln -s /opt/drishti/python/<old> /opt/drishti/python/$NEW`.
- **Pins changed**: make a Python in its own prefix, `sudo $BASE -m venv /opt/drishti/python/$NEW` (or build another prefix from python.org's
  source, or copy the running one), then run the two pip commands **with that Python** from the new release's `wheels/` folder, exactly the lines
  the check prints under `run yourself`:

```bash
cd $R
sudo /opt/drishti/python/$NEW/bin/python3.13 -m pip install --no-index --find-links wheels -r wheels/requirements.txt
sudo /opt/drishti/python/$NEW/bin/python3.13 -m pip install --no-index --find-links wheels -r wheels/python.lock
```

Then link it into the release, run the check again until it exits 0, and lock the folder:

```bash
sudo ln -s /opt/drishti/python/$NEW $R/python
sudo /opt/drishti/python/$NEW/bin/python3.13 $R/drishti/tools/drishti.py --settings /etc/drishti/prod.ini upgrade check $R --python /opt/drishti/python/$NEW/bin/python3.13   # exit 0
sudo chown -R root:root $R && sudo chmod -R go-w $R
```

The check exits 1 (a `[FAIL]`) when the Python named is the running release's while the pins changed, when a library is missing or at the
wrong version, when the folder is incomplete, when it is the running release itself, or when the site folder is missing or inside a release.
Its `[TODO]` lines are what you confirm: settings keys of the site's files that the new release's `CONFIGURATION.md` does not list (a retired
key refuses the start, 11.4), and modules the new release drops.

#### 11.3 Switch (the maintenance window)

```bash
NEW=2.9.12 ; OLD=$(basename "$(readlink -f /opt/drishti/current)") ; B=/backup/drishti/pre-$NEW
PY=/opt/drishti/current/python/bin/python3.13 ; DR="$PY /opt/drishti/current/drishti/tools/drishti.py --settings /etc/drishti/prod.ini"   # the RUNNING release's Python and tools
# 1. drain and stop: the console first, then the server (the stop drains first, section 6.1)
sudo systemctl stop drishti-console
export DRISHTI_DRAIN_TOKEN_FILE=/root/drishti-drain.token                                # an administrator's personal API token with the node:drain scope (mode 600)
sudo -E -u drishti $DR node drain --server http://127.0.0.1:18480 --wait 240
sudo systemctl stop drishti-server
# 2. back up with everything stopped: the site's files, the identity database, the content store (rollback puts them back)
sudo mkdir -p $B && sudo cp -a /etc/drishti $B/etc-drishti && sudo cp -a /srv/drishti/data/identity /srv/drishti/data/fstore $B/
#    PostgreSQL identity database instead of data/identity:  sudo -u postgres pg_dump -Fc drishti > $B/identity.dump
# 3. switch: previous = the running release, current = the new one, each in one atomic rename
sudo ln -sfn releases/$OLD /opt/drishti/previous
sudo ln -sfn releases/$NEW /opt/drishti/current.new && sudo mv -T /opt/drishti/current.new /opt/drishti/current
# 4. start, servers before consoles (after the switch $PY and $DR name the NEW release's Python and tools)
sudo systemctl start drishti-server && sudo -u drishti $DR node wait-ready --server http://127.0.0.1:18480      # now the NEW release's
sudo systemctl start drishti-console
# 5. acceptance: the new version answers and readiness is UP; then a signed-in look at Admin → Health and the checks of section 9
curl -s http://127.0.0.1:18480/actuator/info | grep -o '"version":"[^"]*"'
curl -s http://127.0.0.1:18480/actuator/health/readiness
```

Accepted: the version is the new one, readiness is `UP`, Admin → Health shows `UP` and a view opens ([section 9](#9-check-it-works)). Remove nothing yet: keep the previous release, its Python
and the backup until the new release has run a business day. The identity schema is compared with the new release's file at the start (under production nothing is changed: a difference refuses the start and names the statements the database administrator runs; **there are no
migrations**), which is why the backup of step 2 is the way back if the new release changed stored data.

#### 11.4 When a retired settings key stops the start

The new server (and the console) refuses to start when a settings name that was retired is still set, and says which key replaces each one:

```text
the server cannot start: settings names that were retired are still set; rename each one:
  <old key> (set in /etc/drishti/prod.ini) is retired: use <new key>
```

Nothing is read from the old name and nothing is migrated. **Fix**: edit `/etc/drishti/prod.ini` (or the file named after "set in") to the
new key and start again; the backup `$B/etc-drishti` keeps the old file. The previous release does not know the new key: a rollback puts
the old files back (below). Run `upgrade check` first to see such keys before the window.

#### 11.5 Roll back

Use it when the acceptance fails or the new release must not run. The previous release folder and its Python were not touched, so this is the
switch in reverse and a start:

```bash
sudo systemctl stop drishti-console drishti-server
OLD=$(basename "$(readlink -f /opt/drishti/previous)")
sudo ln -sfn releases/$OLD /opt/drishti/current.new && sudo mv -T /opt/drishti/current.new /opt/drishti/current       # release AND its Python
# only when the new release started and took traffic or you edited the site's files: put the backup of 11.3 step 2 back
sudo rm -rf /etc/drishti.failed && sudo mv /etc/drishti /etc/drishti.failed && sudo cp -a $B/etc-drishti /etc/drishti
sudo mv /srv/drishti/data/identity /srv/drishti/data/identity.failed && sudo mv /srv/drishti/data/fstore /srv/drishti/data/fstore.failed
sudo cp -a $B/identity $B/fstore /srv/drishti/data/        # PostgreSQL: sudo -u postgres pg_restore --clean --if-exists -d drishti $B/identity.dump
sudo systemctl start drishti-server && sudo systemctl start drishti-console
curl -s http://127.0.0.1:18480/actuator/info | grep -o '"version":"[^"]*"'                  # the old version again
```

`current` carries both the release and its Python (the `python` link inside the folder), so nothing else is switched; the previous Python was
never written to. What the old release did meanwhile, the restore removes (changes made after the backup are lost: that is why you stop
before the backup and accept quickly). If the new release never started with the data (it refused to start, 11.4), the data restore lines are
not needed. When all is well again, move the failed folders away and keep them for the investigation.

#### 11.6 An example run

An example on a scratch machine: release `<old>` installed from `drishti-<old>-linux-x64.tar.gz`
(3,871 files, `package verified`), its own Python, `current -> releases/<old>`, the release folder read only, settings only in the site folder
(`drishti.site.dir`), the data folder apart, the production profile with a first administrator from `DRISHTI_SEED_*`. The scratch folder stands in for
`/opt/drishti`, `/etc/drishti` and `/srv/drishti/data`. An Admin change (Admin -> Engines, pivot off) landed in the site folder (`find <release> -newer`
empty). A copy of the release stands in for the next one (`<new>`, same pins, so `python/<new>` is a link to the same prefix).

```text
$ drishti.py --settings prod.ini upgrade check releases/<new>          (run with the running release's Python)
[ OK ] the new release is <new> at .../opt/drishti/releases/<new>/drishti
[ OK ] the running release is <old> at .../opt/drishti/releases/<old>/drishti
[ OK ] the Python pins are unchanged: the running release's Python can serve the new release as it is (still verified below)
[ OK ] .../python/<new>/bin/python3.13 has every library of the new release at the pinned version (requirements.txt, python.lock, the Lake wheel)
[ OK ] the site folder .../etc/drishti is outside both releases and stays as it is (1 settings file(s) compared with the new release)
[ OK ] every key of the 11 site settings keys is in the new release's configuration catalogue (a retired key would refuse the start)
[ OK ] the same 12 modules in both
[TODO] before the switch: back up the identity database and the content store ..., and keep the previous release folder and its Python
upgrade check: 0 to fix before the switch, 1 to do or confirm; no switch is blocked                                     [exit 0]
$ drishti.py node drain --server http://127.0.0.1:29481 --wait 60       (DRISHTI_DRAIN_TOKEN_FILE set)
drishti-node: safe to stop                                                                                           [exit 0]
current -> releases/<new>; previous -> releases/<old>        (the server's DRISHTI_HOME is .../current/drishti; its open files are under releases/<new>)
readiness {"status":"UP"}  console /readyz {"status":"UP","server":"reachable"}  sign-in as the first administrator: 303; the Admin change is still there
rollback: stop both, current -> releases/<old>, the backup of etc, identity and fstore put back, start:
readiness {"status":"UP"}, console UP, sign-in 303; the server's open files are under releases/<old>
```

Without `DRISHTI_DRAIN_TOKEN_FILE` (or `DRISHTI_DRAIN_TOKEN`) a server with sign-in on answers the drain with 401 and the tool says so and goes on to the stop.
After a rollback `previous` still names the release that was running before the upgrade: set it to the failed release (`ln -sfn releases/<failed> /opt/drishti/previous`) when you
keep that folder for the investigation.

- **A cluster upgrades one node at a time**, servers first, consoles last, draining each before its stop: `drishti.py cluster roll` does it from an
  inventory (`deploy/rolling.example.yaml`; `--dry-run` prints every step). Releases run side by side during the roll
  ([CLUSTER_GUIDE.md › Rolling upgrades](CLUSTER_GUIDE.md#82-rolling-upgrades)); on each node the release and its Python are switched as above.
- Remove an old release when nothing needs it (a business day later): `sudo rm -rf /opt/drishti/releases/<old> /opt/drishti/python/<old>`.

### 12. Security checklist

Work through it before anyone else uses the machine. Detail: [OPERATIONS_GUIDE.md › Security checklist](OPERATIONS_GUIDE.md#11-security-checklist).

- [ ] Sign-in is on for both: `DRISHTI_SECURITY_ENABLED=true`, `DRISHTI_AUTH_ENABLED=true`; `curl http://127.0.0.1:18480/api/v1/sources` answers 401.
- [ ] `DRISHTI_TOKEN_SECRET` (the same on server and console), `DRISHTI_SESSION_SECRET` and, in a cluster, `DRISHTI_NET_SECRET` are each 32+ random bytes, only in `secrets.env` (mode 600, root).
- [ ] The development administrator is not there: the first administrator came from `DRISHTI_SEED_USERNAME` and `_PASSWORD`, which were then deleted from `secrets.env`; no default-password warning.
- [ ] `DRISHTI_DEMO_ENABLED=false`; the demo profile (`--demo`, `config/profiles/demo.ini`) is used nowhere.
- [ ] Roles and field masks reviewed (`drishti.security.roles`, `drishti.security.redact`); Sutra authoring off (`DRISHTI_STUDIO_SAVE` unset) with review and four-eyes on (`DRISHTI_SUTRA_REVIEW`, `DRISHTI_SUTRA_FOUR_EYES`, the defaults).
- [ ] Only the reverse proxy reaches the console (`DRISHTI_CONSOLE_HOST=127.0.0.1`); only the console and the other nodes reach the server's 18480; only monitoring reaches `/actuator`; the firewall names exactly these.
- [ ] TLS at the proxy; `DRISHTI_SECURE_COOKIE` unset; between nodes TLS where the network is not trusted.
- [ ] The services run as `drishti`, the install folder (with its Python environment) is root-owned and not writable by it, `/etc/drishti/secrets.env` is mode 600.
- [ ] AI and MCP off unless wanted (`DRISHTI_AI_ENABLED`, `DRISHTI_MCP_ENABLED`; provider keys as `${ENV}` references, never in files); Kafka, ActiveMQ and RabbitMQ only through `[broker.<name>]` sections you wrote; `DRISHTI_OFFLINE=true` where the machine must not reach the internet.
- [ ] Backups run and one restore has been tried; monitoring scrapes with `DRISHTI_METRICS_TOKEN`; the token secret has a rotation date.

### 13. Troubleshooting

| You see | Cause | Fix |
|---|---|---|
| the server stops at start: `drishti.security.secret must be at least 32 bytes when security is enabled` | `DRISHTI_TOKEN_SECRET` unset or short | put a 32-byte value in `/etc/drishti/secrets.env`; `systemctl restart drishti-server` |
| the JVM does not start, the log folder is named | the GC log's folder is missing | the unit's `ExecStartPre` makes it; check the folder's owner |
| the start refuses, naming a setting and a folder (modules folder, a relative path, a data folder with no identity database) | a root is relative or missing | `prod.ini` and `release.env` name absolute paths; Admin → Configuration → Resolved paths shows what was taken |
| the start names two server jars | `lib/` holds more than one `drishti-server-*-exec.jar` | keep exactly one in `lib/` (your jars are in `lib/ext`) |
| `setup`: the wheel folder has no wheel for X | wrong or incomplete pack | use the release's `linux-x64-py313` pack with a Python 3.13 base; the message names the wheel |
| setup says *this Python is managed by the operating system* | setup ran with the operating system's Python | run it with the Python you prepared for Drishti (the dedicated `/opt/python3.13`, or a virtual environment you made yourself); never `--break-system-packages` |
| the console unit fails: *this Python lacks ...* | the Python the unit names lacks the new release's libraries | run the two pip commands of section 3 with that Python and the new pack ([3](#3-install-a-release)) |
| sign-in is impossible, no administrator exists | the first start ran without `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD`, or with `DRISHTI_SEED_ADMIN=false`, on an empty store | set the two variables on a store with no users and restart |
| signed-in people are refused (401) between console and server | the two processes have different `DRISHTI_TOKEN_SECRET` | the same value on both (and every node); restart both |
| the console loads but live panels never tick | the proxy buffers or times out the event stream | `proxy_buffering off`, `proxy_read_timeout 1h`, HTTP/1.1 |
| `403 DRS-5002` on every save | the proxy changed the `Host` header | `proxy_set_header Host $host`, or list the public origin in `auth.allowed_origins` |
| a node refuses its `advertise-url` | a loopback, wildcard or bridge address | use the machine's real address (`ip route get 1.1.1.1`) |
| a node does not join | wrong cluster key, clocks apart by more than 60 s, the seed's 18480 or the gossip port blocked | the same `DRISHTI_NET_SECRET`, NTP, open the ports ([7.4](#74-ports-and-firewall)); `drishti.py net check --dir <the net folder>` |
| readiness stays `DOWN` after a start | an engine is opening its newest business date, or the node is joining | wait; `drishti.py node wait-ready`; Admin → Health says what it waits for |
| a stop takes minutes | the drain waits for `safeToStop` | normal on a cluster node (up to `DRISHTI_DRAIN_WAIT`); keep `TimeoutStopSec` larger |
| the disk fills | heap dumps, logs or caches | the `drishti.disk.*` guards and caps; Admin → Health → Disk; remove old dumps |

More: [OPERATIONS_GUIDE.md › Troubleshooting](OPERATIONS_GUIDE.md#21-troubleshooting) and [CLUSTER_GUIDE.md](CLUSTER_GUIDE.md).

### Command line reference

Every operator command in one place. `PY` is the running release's Python (`/opt/drishti/current/python/bin/python3.13`), `D` is
`/opt/drishti/current/drishti/tools/drishti.py`, `<settings>` is `/etc/drishti/prod.ini`. In production the two services are run by
systemd ([section 6](#6-run-as-services-systemd)); `start`, `stop` and `status` are the terminal's tools for a machine without units.

| Command | What it does | What you should see |
|---|---|---|
| `cd /opt/drishti/releases/<release> && sudo $BASE verify_package.py` | checks every file of the unpacked binary package against its `SHA256SUMS` (nothing is built on the host) | `package verified: <n> files`; else the changed, missing or unlisted files |
| `cd /opt/drishti/releases/<release> && sudo $PY -m pip install --no-index --find-links wheels -r wheels/requirements.txt` | installs the console's Python libraries from the package's `wheels/` folder (never from the network) | `Successfully installed ...` or `Requirement already satisfied` |
| `sudo $PY -m pip install --no-index --find-links wheels -r wheels/python.lock` | the second pip command: the server's compute pool (hash-locked, so its own run) | the same |
| `sudo $PY $D setup --settings <settings>` | checks Java 25, the jar, the modules, the folders and every library name by name; writes `drishti.python` into the settings file; installs nothing | `[  ok]` lines, then **`Drishti is ready.`** (else `[FAIL] ... Fix:`, [3.1](#31-what-setup-tells-you)) |
| `sudo $PY $D setup --settings <settings> --check` | the same, changing nothing | exit 0 when nothing is to do, 1 otherwise |
| `sudo $PY $D setup --settings <settings> --wheels /opt/drishti/current/wheels` | names the package's `wheels/` folder in the pip commands setup prints | the printed pip commands name that folder |
| `sudo systemctl enable --now drishti-server` / `drishti-console` | starts and enables a service; `systemctl stop` drains the server first | `systemctl is-active` says `active` |
| `$PY $D --settings <settings> start server` / `start console` / `start all` | starts the server or the console from a terminal, with the same settings file as the units (add `--background` to keep your shell) | the log says started; `status` lists it |
| `$PY $D --settings <settings> status` | the servers and consoles of this install and their ports | one line each; nothing running prints so |
| `$PY $D --settings <settings> stop server` / `stop console` / `stop all` | stops them (the server drains first) | `status` no longer lists them |
| `$PY $D server health --server http://127.0.0.1:18480 --token-file <file>` | the administrator's health report | status `UP`, exit 0 |
| `$PY $D doctor --server http://127.0.0.1:18480 --token-file <file>` | is this machine ready: Java, jar, Python, folders, ports, the token; changes nothing | green, yellow and red lines each with a fix; exit 1 on any red |
| `$PY $D doctor --acceptance` | **demo stack only**: signs in as the development administrator and asks every check the release and the loaded modules declare | exit 0 only when they agree; in production it fails by design |
| `$PY $D lake demo --engine java` | builds the demo lakes from `data/testdata`; **a demo or QA machine only** | the lakes are listed, with the command to start next |
| `$PY $D lake build --from <file or folder> --kind <kind> --lake <lake> --mode overwrite-dates` | loads your own JSON Lines into a lake ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)) | the table, rows and dates written |
| `$PY $D launchers --list` | prints every IDE launcher with the exact command it runs (developers; not needed in production) | each launcher, its group, its command and folder |
| `$PY $D launchers --run "<name>"` (`--input <value>` for a launcher that asks for one) | runs that launcher's command from the command line | what the launcher runs; its exit code |
| `curl -s http://127.0.0.1:18480/actuator/health/readiness` | the server's readiness | `{"status":"UP"}` |
| `curl -s http://127.0.0.1:17480/readyz` | the console reaches the server | `{"status":"UP","server":"reachable"}` |
| `curl -s http://127.0.0.1:18480/api/v1/sources` | sign-in is on | `401` `DRS-5010` |

Every other group (`net`, `node`, `pivot`, `admin`, ...): [CLI_REFERENCE.md](CLI_REFERENCE.md).

## bin: where the commands are

Starting, stopping and checking Drishti is one Python command, `tools/drishti.py` (on Windows `py -3.13 tools\drishti.py ...`), the same on
Linux, macOS and Windows; no shell script. `bin/` holds only this README. A server drains itself when it is stopped (the service unit, the
images, a terminal's Ctrl+C: `drishti.node.drain.on-stop`); `drishti.py node drain|undrain|status|wait-ready` drains one ahead of a stop.

### The command

| Command | What it does |
|---|---|
| `setup [--check]` | checks the Python you run Drishti with (its libraries), writes the settings file and makes the data folder; `--check` only reports |
| `build jar`, `build modules`, `build all` | the server's executable jar into `<DRISHTI_HOME>/lib`; the module packages (`.dmod`) and `first-party.yaml` into `<DRISHTI_HOME>/modules` (the jar holds no module); both in one Maven run |
| `start server\|console\|all\|cluster` | Java 25, the one server jar in `<DRISHTI_HOME>/lib` (more than one is refused), temp folder, memory settings and logs under the data folder; waits for health; prints the LAN address. `--node` starts a cluster node; `all` is one server and one console on this machine; `cluster --cluster FILE` starts a cluster from a file (default `deploy/stack/stack.yaml`) |
| `stop server\|console\|all\|cluster` | stops by the pid file only (never by name): graceful first, forced after `--timeout`; `--node`, `--all-nodes` |
| `status` | pid, state, port, health answer, distribution and LAN address of every process started from here, and of every server or console of this install started elsewhere (an IDE); with `--cluster FILE` also the members each node sees and the console's servers |
| `node drain\|undrain\|status\|wait-ready` | one server's drain before a stop and its readiness (`--server`, `DRISHTI_SERVER`; the token `DRISHTI_DRAIN_TOKEN`) |
| `launchers [--check\|--machine]` | the IDE launchers from `tools/launch/launchers.yaml`; this machine's JVM options files for them |

Run them from the Drishti folder (the repository root, or the install folder of a release). Every command takes `--help`.

```bash
python tools/drishti.py build all
python tools/drishti.py start all --demo                  # the demo, with development secrets (not for production)
python tools/drishti.py start all --demo --distribution finance   # finance, public-sector, kernel, all: ../architecture/KERNEL_AND_MODULES.md
python tools/drishti.py start server --env-file /etc/drishti/drishti.env --background
python tools/drishti.py start console --server http://192.168.1.20:18480 --port 17481 --distribution finance --name finance --background
python tools/drishti.py start server --node drishti-b --seed 192.168.1.20:18480 --env-file cluster.env --background
python tools/drishti.py status
python tools/drishti.py stop server --all-nodes
python tools/drishti.py status --cluster deploy/stack/stack.yaml          # adds the members and the console's servers (start and stop cluster: CLUSTER_GUIDE.md)
```

```powershell
py -3.13 tools\drishti.py start all --demo
py -3.13 tools\drishti.py start all --demo --distribution public-sector
py -3.13 tools\drishti.py start server --node drishti-b --seed 192.168.1.20:18480 --env-file C:\drishti-secrets\cluster.env --background
py -3.13 tools\drishti.py status
```

A settings file goes before the command: `python tools/drishti.py --settings FILE start server`.

Files go under the data folder (`--data-dir`, `DRISHTI_DATA_DIR`, else `data/`): `run/server[-<node>].pid`, `run/console[-<name>].pid`,
`logs/server[-<node>].log`, `logs/console[-<name>].log`, `tmp/server[-<node>]`. Exit codes: 0 ok, 1 failed, 2 a wrong option, 3 already running or
the port is in use.

All jars live under the home. Drishti's own jar (the server's executable jar, exactly one) is in `<DRISHTI_HOME>/lib`. Your jars live in
`<DRISHTI_HOME>/lib/ext` (`drishti.lib.path`, `DRISHTI_LIB_PATH`): the jars every connector and module may use, read at start, the one place for a JDBC
driver or a connector plugin; an upgrade keeps them. The data folder holds `run`, `logs`, `tmp`, `dumps`, `delta` and `modules/` (the `.dmod` cache and leftovers; the packages themselves sit in `<home>/modules`):
[ADMIN_GUIDE.md section 22.1](ADMIN_GUIDE.md#221-module-packages-and-the-shared-lib-folder). Every option, the environment they read, a cluster of three on one machine and
on three machines, and the errors: [DEPLOYMENT_AND_QA_GUIDE.md section 7](../DEPLOYMENT_AND_QA_GUIDE.md#7-start-the-server-and-the-console).

## Known limitations and workarounds

The list of what to know before deploying, with the Linux and PowerShell commands for each workaround, is in [the deployment and QA guide](../DEPLOYMENT_AND_QA_GUIDE.md#known-limitations-and-workarounds). For a module built from the quickstart, give both `DRISHTI_HOME` and `-Ddrishti.home` as full paths; for large dates, a date's build is limited to 600 seconds (`DRISHTI_MARKET_RISK_REQUEST_SECONDS`).

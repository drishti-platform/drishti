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
# Deployment and QA guide

Step by step, on **Windows, Linux and macOS**: prepare the machine, install a release, configure it, start the server and the console
(with Python commands that work the same everywhere, or from IntelliJ IDEA and PyCharm), and verify every part with what you should see,
then tick the QA checklist. The optional [cluster part](#11-a-cluster-of-three) does the same for three servers acting as one. A PDF copy
of this guide is [DEPLOYMENT_AND_QA_GUIDE.pdf](DEPLOYMENT_AND_QA_GUIDE.pdf).

This guide is the one place for the deployment and QA steps; the details behind them each have one home, which the steps link:
[OPERATIONS_GUIDE.md](guides/OPERATIONS_GUIDE.md) (installing, services, monitoring, troubleshooting), [CLUSTER_GUIDE.md](guides/CLUSTER_GUIDE.md)
(Drishti\*net in depth), [CONFIGURATION.md](admin/CONFIGURATION.md) (every setting), [CLI_REFERENCE.md](guides/CLI_REFERENCE.md) (every command),
[DATA_LAKE_GUIDE.md](guides/DATA_LAKE_GUIDE.md) (lakes and loads). Developers building from source start with
[QUICKSTART_DEVELOPERS.md](QUICKSTART_DEVELOPERS.md). **On Windows, one numbered walkthrough**, PowerShell only, with no `.exe` placed, is [WINDOWS_DEPLOYMENT.md](WINDOWS_DEPLOYMENT.md); each application has its own beside its code (Rūpaka, the GenUI sample and every domain application), linked there. **A production server on Linux** (systemd services, `/etc/drishti` settings and
secrets, PostgreSQL, TLS, backups, upgrades): [OPERATIONS_GUIDE.md](guides/OPERATIONS_GUIDE.md#production-deployment-linux).

**Conventions.** `<drishti>` is the install folder (a clone, or the unpacked release), `DRISHTI_HOME`, always written out in full: for
example `$env:DRISHTI_HOME` on Windows and `$DRISHTI_HOME` on Linux. `<data>` is the data folder,
`DRISHTI_DATA_DIR` (`<drishti>/data` unless you name another). **Every command is a Python command**, `tools/drishti.py`, the same on
every operating system: Linux and macOS write `python3 tools/drishti.py …` with `/` paths, Windows `py -3.13 tools\drishti.py …` (or
`python`) with `\` paths. Where only the slashes differ, one line is shown. `setup`, `build`, `start`, `stop` and `status` run on any
Python 3.11 or newer; the other commands (`lake`, `doctor`, `net`, …) need the libraries, which you install into **the Python you run
Drishti with** (`setup` only checks them) (the system's, a dedicated one, or a virtual environment you made yourself: Drishti makes none). That Python is written as `drishti.python` and every command runs it. `<settings folder>` is a
folder in your home (`<settings folder>` on Windows) for the settings files ([section 5.1](#51-the-settings-file)). `<host>` is
the machine's **real address** on the network (`hostname -I` on Linux, `ipconfig getifaddr en0` on macOS, `ipconfig` on Windows), for
example `192.168.2.77`: give people that address, never `localhost`. Each step says what to do **in the UI**, **from the command line**
and, where a file decides it, **in YAML**. The pictures show a server and console started as this guide says, on the demo lake.

## Contents

1. [Prepare your environment](#1-prepare-your-environment) (Java, Python, the folders, the environment variables, `drishti.py setup`)
2. [Deploy and run Drishti: the short way](#2-deploy-and-run-drishti-the-short-way)
3. [Manual installation, step by step](#3-manual-installation-step-by-step) (no `setup`: a locked-down machine)
4. [Get the release](#4-get-the-release) (and [upgrading an older install](#41-upgrading-an-older-install-start-from-clean-state); [Windows, from the bundle](#42-windows-from-the-release-bundle-to-a-running-server))
5. [Configure](#5-configure) (and [the settings file](#51-the-settings-file))
6. [Build the demo lake](#6-build-the-demo-lake)
7. [Start the server and the console](#7-start-the-server-and-the-console) (and [from IntelliJ IDEA or PyCharm](#78-from-intellij-idea-pycharm-or-vs-code))
8. [Run them as services](#8-run-them-as-services)
9. [Verify, step by step](#9-verify-step-by-step)
10. [The QA checklist](#10-the-qa-checklist)
11. [A cluster of three](#11-a-cluster-of-three)
12. [Troubleshooting](#12-troubleshooting)
13. [A production checklist, step by step](#13-a-production-checklist-step-by-step) (security, users, tokens, backups, memory, health, upgrade, taking something out)

## 1. Prepare your environment

Once per machine: install Java and Python, choose two folders, set a few environment variables, then let `python tools/drishti.py setup`
check everything and make what is missing. The [short way](#2-deploy-and-run-drishti-the-short-way) follows; on a machine where nothing
may be run but what you type yourself, [section 3](#3-manual-installation-step-by-step) does the same by hand.

### 1.1 What you deploy

| Process | What it does | Port | Health | Runs on |
|---|---|---|---|---|
| **server** | one Java program, `drishti-server-<version>-exec.jar` in `<drishti>/lib` (the version is the one in `.mvn/maven.config`: `python3 tools/version.py` prints it; every Java library is inside it): reads the lakes and sources, computes every number (BI, tables), lays out every screen | **18480** | `/actuator/health` | Java 25 |
| **console** | the web pages people open, a Python program, `drishti-console/run_drishti_web.py`: renders what the server sends | **17480** | `/healthz`, `/readyz` | the Python you run Drishti with (`drishti.python`) |

Both read from **one install folder** (`DRISHTI_HOME`, read only) and write everything under **one data folder** (`DRISHTI_DATA_DIR`):
the lakes, users, caches, logs. The server never takes a folder from the directory it is started in: `drishti.py start`, the IDE run
configurations and the settings file name the install folder, the data folder and the modules folder (`<drishti>/modules`) as absolute
paths. Nothing outside these is needed: no Kafka or other broker, no database server, no Docker (a stream connector whose broker is not
there waits and says so, and the rest works). The two can run on one machine or on two; several servers can form a cluster
([section 11](#11-a-cluster-of-three)). The full picture: [OPERATIONS_GUIDE.md › What you are running](guides/OPERATIONS_GUIDE.md#1-what-you-are-running).

### 1.2 What to install, per operating system

| Need | Windows 10/11, Server 2019+ | Linux (Ubuntu 22.04+, RHEL 9+) | macOS 13+ (Apple silicon or Intel) |
|---|---|---|---|
| **Java 25**, a JDK, 64-bit | Temurin 25 **ZIP** from adoptium.net unpacked to `C:\jdk-25` (no installer needed), or the MSI | `sudo apt install openjdk-25-jdk` / `sudo dnf install java-25-openjdk-devel`, or the Temurin 25 `.tar.gz` | `brew install openjdk@25`, or the Temurin 25 `.tar.gz` |
| **Python 3.11 or newer** (the release is tested on 3.13) | python.org's installer for Windows (it adds the `py` launcher), or its embeddable ZIP with pip | the distribution's `python3` when 3.11+ | `brew install python@3.13` |
| The libraries | the offline wheel pack unzipped into `$DRISHTI_WHEELS`; you install it with one pip command ([1.6](#16-the-settings-file-and-drishtipy-setup)); `setup` only checks | the same, `$DRISHTI_WHEELS` | the same as Linux |
| The commands | `py -3.13 tools\drishti.py …`  in PowerShell or `cmd` | `python3 tools/drishti.py …` | the same as Linux |
| An IDE (optional) | IntelliJ IDEA (Community or Ultimate) to build and run the server, Java only (no Python, no Python plugin); PyCharm for the console and the tools | the same | the same |
| **Memory** | enough for the server's heap (`--heap`, default `2g`, `4g` in the demo profile) and the console; building the demo lake takes a loader job's heap ([section 6](#6-build-the-demo-lake)) | the same | the same |
| **Disk** | free space for the release (the committed test data is about 35 MB of it) and the demo lake under `data/delta/demo` | the same | the same |
| Ports | 18480 and 17480 open on the machine's firewall for the people who use it | the same | the same |

**Windows without any `.exe` beyond Java and Python.** Drishti needs nothing else: no Hadoop (`winutils.exe`), no Docker, no MinIO, no
uv, no bash. Java comes from the Temurin ZIP (`C:\jdk-25\bin\java.exe` is Java's own), Python from python.org; the libraries go into that
Python by your own pip command from the offline wheel pack (Drishti installs nothing; no virtual environment, no package index); every command is `tools\drishti.py`. The
demo lake is written by Drishti Lake's Java loader (`--engine java`, [section 6](#6-build-the-demo-lake)) and read by Drishti Lake's Delta
reader: both are pure Java, and there is no Hadoop engine to choose. Native libraries the server unpacks itself (DLLs loaded by `java.exe`) are not programs and are allowed. What
works differently on Windows: [OPERATIONS_GUIDE.md › Drishti on Windows](guides/OPERATIONS_GUIDE.md#44-what-works-differently-on-windows).

**Tests that start a PostgreSQL or Aerospike container** (the `containers` part of the drill, the Drishti Lake `-Pcontainers` build) need Docker and run on Linux only; a Windows machine runs the rest of the QA, and a PostgreSQL or Aerospike lake it reads is an existing server reached by the lake file's `database:` block.

**Check the machine:**

```bash
java -version                       # openjdk version "25.…"
python3 --version                   # Python 3.11 or newer  (Windows: py -3.13 --version)
```

**Sizing beyond the demo.** A server's heap grows with the rows it holds. The
sizing planner (`drishti.py admin capacity-workbook`, and **Admin → Capacity** in the console) turns your volumes into memory, CPU and disk:
[CLUSTER_GUIDE.md › Sizing](guides/CLUSTER_GUIDE.md#15-sizing-memory-cpu-and-disk), [OPERATIONS_GUIDE.md › Admin → Capacity](guides/OPERATIONS_GUIDE.md#146-admin--capacity-today-against-the-plan).

### 1.2a Windows notes: the things that stop a first build

| You see | Cause | Fix |
|---|---|---|
| Maven: `PKIX path building failed` on the first download | the company network re-signs HTTPS with its own root, which Windows trusts and the JDK does not | let Java trust the Windows store: `setx MAVEN_OPTS "-Djavax.net.ssl.trustStoreType=Windows-ROOT"`, open a new terminal; the same option goes into the IDE's Maven runner and importer ([IDE_GUIDE.md section 1.4](guides/IDE_GUIDE.md#14-maven-behind-a-company-network-pkix-path-building-failed)), and into the server's JVM options when it reaches public feeds on that network |
| `Drishti needs Java 25`, or Maven names Java 8 | `JAVA_HOME` points at an older Java | `setx DRISHTI_JAVA_HOME "C:\jdk-25"` (the tools' own lookup, before `JAVA_HOME`) and set `JAVA_HOME` to the same folder for Maven |
| the browser tests say Chromium is missing | Playwright's browsers are installed once per user | check first: `py -3.13 -c "import playwright; print(playwright.__version__)"`; then you install it yourself: `py -3.13 -m playwright install chromium` (into your profile, no administrator rights; Drishti installs nothing) |
| setup says `[FAIL] libraries ...` with a pip command, or `start` refuses with *the console's Python ... lacks libraries* | the Python you run Drishti with lacks a library; Drishti installs nothing (not setup, not start, not the server's compute environments) | unzip the wheel pack into `$DRISHTI_WHEELS` and run the two pip commands setup printed (1.6: `requirements.txt`, then `..\config\compute\locks\python.lock`, both `--no-index --find-links "$DRISHTI_WHEELS"` from `drishti-console`); then `py -3.13 tools\drishti.py setup` again (it says "Drishti is ready."); Linux and macOS the same with `python3.13` and `/` |
| your pip fails with `401 Credentials not correct` (or 403, "could not be reached", "No matching distribution"), or a certificate error | you left out `--no-index --find-links`, so pip asked the company package index in `pip.ini`, which refuses it; the proxy re-signs HTTPS | use the wheel-pack command above (no index). On Windows pip uses the Windows certificate store itself |
| a command answers `404` (or a page is missing) after an upgrade | a `.dmod` of an older release is still in `modules\` and is read beside the release's own | stop, remove every `.dmod` the release does not ship ([4.1](#41-upgrading-an-older-install-start-from-clean-state)), start |
| the company will not allow an `.exe` | nothing here needs one | Java (the Temurin ZIP), Python and Maven's wrapper only; every Drishti command is `py -3.13 tools\drishti.py ...`; the products install from their release tags with `mvnw.cmd` |

The platform's source is in `<platform folder>\` (one folder per repository,
[QUICKSTART_DEVELOPERS.md section 1.2](QUICKSTART_DEVELOPERS.md#12-the-code-a-bundle-or-clone_allpy)); the products install into Maven's local repository
from their tags, in the order tools, Rachana, Lake, Drishti Math, the API (drishti-api), Drishti AI, the platform engines, Drishti ([section 2](QUICKSTART_DEVELOPERS.md#2-build)). The three platform engine JARs of drishti-platform-engines are Java
files in `lib\engines` of the release: nothing to register or install on Windows. The linear algebra is OpenBLAS where the **server** provides it (one copy for the JVM); with no
OpenBLAS on the machine, which is the usual case on Windows, the engines compute with Java and the results are the same. No `.exe` or DLL has to be placed for that; the engine's card (**Admin → Engines**) says `java` and why.
Getting the release onto a Windows machine and running it: [4.2](#42-windows-from-the-release-bundle-to-a-running-server).

### 1.3 The folders

Three folders, each with one job:

| | Linux and macOS | Windows | What it is |
|---|---|---|---|
| **The install folder**, `DRISHTI_HOME` | `$DRISHTI_HOME` (a clone) or `/opt/drishti` (a release) | `C:\drishti` (or the folder you unpacked into) | the release: the server jar in `lib/`, `config/`, `modules/`, `tools/`, `drishti-console/`. **Read only** while Drishti runs; an upgrade replaces it |
| **The data folder**, `DRISHTI_DATA_DIR` | `$DRISHTI_HOME/data` (the default, `<drishti>/data`) or `/srv/drishti-data` | `C:\drishti\data` or `D:\drishti-data` | everything Drishti writes: lakes, users, caches, logs, pid files. **Writable**; kept across upgrades |
| **The settings folder**, `<settings folder>` | the `drishti-envs` folder of your home folder, or the one `setup --envs-dir` names | the same, under your user folder |  your settings files (`dev.ini`), outside the install so an upgrade never touches them |

`setup` makes the data folder's layout; the server adds its own folders under it at the first start:

```text
<data>/
  run/        pid files: server.pid, server-<node>.pid, console.pid
  logs/       server.log, server.out, console.log, gc-server-<pid>.log
  tmp/        temporary files: tmp/server, tmp/console, tmp/maven
  dumps/      heap dumps
  modules/    .dmod packages dropped here are deployed (a single node)
  delta/      the lakes (delta/demo: the demo lake)
  identity/, cache/, fstore/, net/, feeds/, …   made by the server when it first needs them
```

### 1.4 Drishti's jars and your jars

Every jar lives under the install folder, in two places that never mix:

| | `<drishti>/lib` | `<drishti>/lib/ext` |
|---|---|---|
| Holds | **Drishti's own** jar: the one `drishti-server-<version>-exec.jar` (every Java library is inside it) | **your site's** jars: JDBC drivers, connector plugins |
| Put there by | the release, or the build (`python tools/drishti.py build jar`, or IntelliJ's **Drishti: build all**: Maven installs the jar there, removing an older one, and the modules beside it) | you |
| On an upgrade | replaced with the release | kept: copy it into the new install |
| Found by | every tool: `start`, `lake demo --engine java`, `doctor` (exactly one server jar: `start` refuses two) | the server at start (`drishti.lib.path`, `DRISHTI_LIB_PATH`) |

**The engines are not in the jar either.** The three engine JARs of drishti-platform-engines (`engine-capacity`, `engine-indicators` and `engines-python`) sit in `<drishti>/lib/engines`, put there by the same build and replaced with the release; the server reads the folder at start only (`drishti.engine-lib.path`, `DRISHTI_ENGINE_LIB_PATH`). A JAR in `lib/ext` is not loaded as an engine. [OPERATIONS_GUIDE.md section 6.5](guides/OPERATIONS_GUIDE.md#65-engines-modules-and-editions) describes the engine path once.

**Drishti's modules are not in the jar.** Each module is a package, `<module>-<version>.dmod`, in `<drishti>/modules`, with `first-party.yaml` (which packages are the product's own) beside them. `python tools/drishti.py build modules` (or `build all`, the jar and the modules in one Maven run; in IntelliJ **Drishti: build modules** and **Drishti: build all**) makes them: Maven builds the modules' jars, packs every module with the one packer (`module pack` of the server classes, Java; no Python), and installs each package through a `.part` file and one replace, an older file of the same module removed. A package built for a module with Java is stamped for one kernel build: the jar in `lib/`. `start server` (and `start cluster`, and a test session) **refuses a package older than its module folder** or stamped for another jar, naming the module and the command (`modules/<module> changed since <module>-<version>.dmod was built (packs/<pack>/...): python tools/drishti.py build modules <module>`); `build jar` alone says which modules are missing or stale instead of leaving one refused at the next start. A release carries the packages and no module folders: it is never stale. An empty modules folder starts a server with no module (Admin → Modules shows only the core).

A jar found in the data folder's old `lib/` is moved into `lib/ext` once, at the first start that finds it, listed in the moved list, and
**Admin → Health** says so ([ADMIN_GUIDE.md › Module packages and the shared lib folder](guides/ADMIN_GUIDE.md#221-module-packages-and-the-shared-lib-folder)).

**In a container** the image is immutable (its install folder is root-owned; on ECS the root file system is read-only), so the site's jars
cannot go into `<drishti>/lib/ext`: every Drishti image and the ECS task definition set `DRISHTI_LIB_PATH=/opt/drishti/data/lib`, a folder
on the data volume. The images keep the same install layout as a machine: `DRISHTI_HOME=/opt/drishti` with the server jar in `/opt/drishti/lib/`.

### 1.4a Install the engines

A module says which engines it needs in its manifest (`module.yaml`), one entry each: `{id: query, required: true, version: '>=0.1'}`.
`required: true` means the module cannot run without the engine; `required: false` means a missing engine only turns the feature that uses it
off (the log says which). `version` is a range of space-separated comparisons (`'>=1.0 <2'`, `'=1.4.0'`; `''` for any version), the one rule the
engine host applies to a pack's `uses.engines`. Write both keys, and quote the range.

1. Put each engine JAR in `<drishti>/lib/engines` (`drishti.engine-lib.path`, `DRISHTI_ENGINE_LIB_PATH`; [1.4](#14-drishtis-jars-and-your-jars)), and under production pin each (`drishti.engine-lib.trust=pinned`, the licence files installed; rule P7 of [PRODUCTION_STANDARD.md](admin/PRODUCTION_STANDARD.md)).
2. Start the server. When it is ready it holds every loaded module's engines against what is installed. Under `production` a required engine that is missing or outside its range **stops the start**, one line per engine, naming the engine, the version found and the version wanted:

```text
module <module> requires the engine 'query', which is installed as 0.0.9 (found: 0.0.9; wanted: >=0.1). Fix: install the engine 'query' in /opt/drishti/lib/engines at >=0.1 (drishti.engine-lib.path), or mark it `required: false` in the module's manifest if the module can run without it
```

   **Pins and certificates in one command.** `python tools/drishti.py production profile --site <site settings folder> --kit <the engine build's target/kit> --module <a .dmod with Python engines>` writes each installed engine's version and SHA-384 to `<site>/engines/<id>.yaml`, copies the kit certificate beside each JAR (a Python engine's into `<site>/engines/`), then checks every pin as the server does and prints each engine that would be blocked, with the reason; it exits 1 when there is one. `--check` writes nothing. Run it again at every upgrade. At start-up the server prints one `engines: BLOCKED <id>: ...` line (error level) for each blocked engine.

3. An engine built into the server and supplied by its module is found at its module's version; an engine JAR is found at the version its descriptor states.

### 1.5 Environment variables

None is required on a developer machine: the install folder is where `tools/drishti.py` is, and the data folder defaults to
`<drishti>/data`. Set them to make a machine's choice permanent:

| Variable | Meaning | Default | Example (Linux / Windows) |
|---|---|---|---|
| [`DRISHTI_HOME`](admin/CONFIGURATION.md#every-placeholder) | the install folder (read only). Must be the folder the tools come from: one release's tools never drive another's install (a variable naming another folder is a WARNING and ignored) | the folder `tools/drishti.py` is in | `/opt/drishti` / `C:\drishti` |
| [`DRISHTI_DATA_DIR`](admin/CONFIGURATION.md#every-placeholder) | the data folder (writable) | `<drishti>/data` | `/srv/drishti-data` / `D:\drishti-data` |
| [`DRISHTI_MODULES_HOME`](admin/CONFIGURATION.md#every-placeholder) | the modules folder | `<drishti>/modules` | rarely set |
| [`DRISHTI_JAVA_HOME`](admin/CONFIGURATION.md#every-placeholder) | the JDK every Drishti tool uses, before `JAVA_HOME` | none | `/usr/lib/jvm/java-25-openjdk-amd64` / `C:\jdk-25` |
| `JAVA_HOME` | the usual JDK setting: used when `DRISHTI_JAVA_HOME` is not set | none | the same |
| [`DRISHTI_PYTHON`](admin/CONFIGURATION.md#every-placeholder) | optional: the one Python (the console, the tools, the server's Python work), instead of `drishti.python` of the settings file | none | `/usr/bin/python3.13` |
| [`DRISHTI_LIB_PATH`](admin/CONFIGURATION.md#every-placeholder) | your site's jar folder ([1.4](#14-drishtis-jars-and-your-jars)) | `<drishti>/lib/ext` | rarely set |
| [`DRISHTI_PORT`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_CONSOLE_PORT` | the server's and the console's ports | `18480`, `17480` | `18580` |
| [`DRISHTI_SERVER`](admin/CONFIGURATION.md#every-placeholder) | the server the console talks to | this machine's LAN address `:18480` | `http://192.168.2.77:18480` |
| [`DRISHTI_TOKEN_SECRET`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_SESSION_SECRET`, `DRISHTI_NET_SECRET`, `DRISHTI_SEED_PASSWORD` | the secrets ([5](#secrets)) | none (`--demo` uses development ones) | **never** in a profile or `setx`: an env-file ([7.4](#74-the-secrets-in-an-env-file)) |

**Variables of the products around the framework** (developers, applications and the tools' checks; none is needed to run a release):

| Variable | Read by | Meaning |
|---|---|---|
| `DRISHTI_API_HOME` | the framework's tools and document guards | the `drishti-api` checkout (default: the folder `drishti-api` beside this repository); `DRISHTI_API_REPO` names a clone the drop-in drill builds its sample engine from instead of GitHub |
| `DRISHTI_AI_HOME` | the settings catalogue | the `drishti-ai` checkout (default: the folder beside this repository) whose provider and MCP settings the catalogue lists |
| `DRISHTI_APP_HOME` | **an application's `tools/app.py install`**: the application's own install folder (absolute; neither its repository nor the framework folder); **the framework's net soak**: the application's checkout (its `tools/bench/trades.py`). Name the one the command you run reads |
| `DRISHTI_GENERATORS_ROOT` | the pack generators | the application's `tools/packgen` folder the framework's generic generator machinery imports from |
| `DRISHTI_FRAMEWORK` | an application's tools | the framework folder the application is built for (else `DRISHTI_HOME`) |
| `DRISHTI_LOCAL_MAVEN_REPO` | the SDK build and an application's tools | the Maven local repository the build uses; unset, `build sdk` and Maven keep Maven's own default |

Drishti AI is an **optional jar**: the server compiles against `drishti-ai-api`, and the exec jar carries the implementation `drishti-ai` unless it was built with `-Ddrishti.ai.skip=true`, which gives a server that starts with "AI not configured" (every AI feature off, nothing else changes).
Rūpaka (BI) is **a module**, not part of the framework: `modules/` holds the four stock modules only, and an application that needs BI installs the `rupaka` package beside its own (the application's guide names the variable that points its tools at the Rūpaka checkout).

**The one order** each command follows (every line `setup`, `start` and `status` print says which one won):

| Root | Taken from the first of |
|---|---|
| install folder | `--home`, `DRISHTI_HOME`, `drishti.home` in the settings file, the folder `tools/drishti.py` is in |
| data folder | `--data-dir`, `DRISHTI_DATA_DIR`, `drishti.data.dir` in the settings file, `<drishti>/data` |
| modules folder | `DRISHTI_MODULES_HOME`, `drishti.modules.home` in the settings file, `<drishti>/modules` |
| Java | `--java-home` (`--java` for `lake demo`), `DRISHTI_JAVA_HOME`, `JAVA_HOME`, `java` on the `PATH`; older than 25 is refused in words |

Every launch setting (the roots, the ports, a node's address) is read in one order: the command line, then the environment variable, then the settings file, then the default. A variable you exported therefore beats the file; the launcher hands the server the value it resolved (`-Ddrishti.data.dir`, `--server.port`), so the server never disagrees. A variable naming a folder outside this checkout is ignored when no settings file is given (except `DRISHTI_MODULES_HOME` set alone, which names the modules folder), and a `DRISHTI_HOME` naming another install is a warning and not used (`drishti.py setup` lists every such variable).

**The folders live in the settings file, not in the environment.** `setup` writes them into `dev.ini` for the checkout it runs in; never
set `DRISHTI_HOME`, `DRISHTI_DATA_DIR`, `DRISHTI_MODULES_HOME`, `DRISHTI_LIB_PATH` or `DRISHTI_TMP_DIR` permanently on a developer or QA
machine: a permanent one outlives the copy it was written for. `setup` lists each one that names a folder outside this checkout as a
WARNING (*ignored: your settings file wins; you may delete it in Environment Variables*) and never uses it. A service sets its folders in
its unit or env-file ([section 8](#8-run-them-as-services)). Only the JDK may stay in the environment. Linux and macOS: in `~/.bashrc`
(or `~/.profile`, `~/.zshrc` on macOS), then open a new terminal.

```bash
# ~/.bashrc
export DRISHTI_JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
```

Windows: `setx` writes your user's environment (seen by every window opened afterwards: open a new terminal, restart IntelliJ);
**System Properties → Advanced → Environment Variables** (`Win+R`, `sysdm.cpl`) shows and deletes what an older guide had you set.

```powershell
setx DRISHTI_JAVA_HOME "C:\jdk-25"
```

### 1.6 The settings file and `drishti.py setup`

**`python tools/drishti.py setup`**, from the install folder, does the rest, on every operating system, and can be run again at any time:
it checks Python and Java (and says which `java` and why), shows the install, data and modules folders with where each came from, makes
the data folder's layout, makes `<settings folder>` with a copy of `config/settings.examples/dev.ini` **with this machine's paths filled in**
(a `dev.ini` already there that names this checkout is kept as it is, also when its data folder is elsewhere; one that names another folder, and a JVM arguments file that
differs, is **moved** into a dated folder there, `<settings folder>/replaced-YYYY-MM-DD-HHMM`, and a fresh one is written, so nothing is
lost and nothing is made in the other folder; `--check` says what it would move), checks the libraries (the pinned Lake wheel, then
`drishti-console/requirements.txt`, then `config/compute/locks/python.lock`) of the Python it runs with and **installs nothing**: when something is missing it prints the pip commands for you to run and exits 1, and when all is in order it prints "Drishti is ready." It writes that Python's path into `dev.ini` as `drishti.python` and the JVM argument files in either case, lists the environment variables it sees (a secret only as *set*), and prints
the next steps. **You install the libraries yourself** with TWO pip commands, once, offline from the wheel pack unzipped into `$DRISHTI_WHEELS` (Windows `$env:DRISHTI_WHEELS`), run from `drishti-console`: first `requirements.txt` (the console, the tools and the pinned Lake wheel), then `../config/compute/locks/python.lock` (the server's Python work):

```bash
cd <drishti>/drishti-console
python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt
python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r ../config/compute/locks/python.lock
```

```powershell
cd "<drishti>\drishti-console"
py -3.13 -m pip install --no-index --find-links "$env:DRISHTI_WHEELS" -r requirements.txt
py -3.13 -m pip install --no-index --find-links "$env:DRISHTI_WHEELS" -r ..\config\compute\locks\python.lock
```

Linux needs a dedicated Python 3.13 (the operating system's own `python3` is refused, PEP 668). Drishti never runs pip: not `setup`, not `start`, not the server's compute environments. `--check` changes nothing and only
reports (exit 1 when something needs doing). `setup` itself needs nothing installed beforehand, not even PyYAML. The next steps name `start` only when nothing is left to fix. All of it, with `--check`'s library verification and the `drishti.python` line, is in
[CLI_REFERENCE.md › setup](guides/CLI_REFERENCE.md#setup-build-jar-start-stop-and-status-install-build-run-and-stop-drishti).

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py setup --check            # what is missing; changes nothing
python3 tools/drishti.py setup                    # make it
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py setup
```

Its options: `--data-dir DIR` (another data folder), `--envs-dir DIR` (another settings folder), `--java-home DIR`. **You should see** (a first run on a clone; `ok` lines for what was already in place):

```text
Drishti setup on linux
  [  ok] python                 /usr/bin/python3 3.13.1
  [  ok] java                   /usr/lib/jvm/java-25-openjdk-amd64/bin/java  Java 25.0.5.1  (from JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64)
  [  ok] home (DRISHTI_HOME)    $DRISHTI_HOME  (the folder holding tools/drishti.py; the install, read only)
  [made] settings file          <settings folder>/dev.ini  (from config/settings.examples/dev.ini, its paths filled in for this checkout)
  [made] data (DRISHTI_DATA_DIR) $DRISHTI_HOME/data  (drishti.data.dir in the settings file): made run, logs, tmp, dumps, delta
  [todo] modules (packages)     $DRISHTI_HOME/modules  (<home>/modules): 0 .dmod file(s); python tools/drishti.py build modules
  [todo] server jar (<home>/lib) none in <home>/lib yet: python tools/drishti.py build jar
  [  ok] your jars (lib/ext)    $DRISHTI_HOME/lib/ext  (JDBC drivers, connector plugins: drishti.lib.path; kept on an upgrade)
  [made] JVM options            <settings folder>: jvm-demo.args, jvm-qa.args, jvm-samples.args  (the deployment files' JVM options; data folder from dev.ini)
  [  ok] libraries              /usr/bin/python3: every library of requirements.txt and python.lock is installed (the Lake wheel at its pin)
  [made] drishti.python         drishti.python=/usr/bin/python3

Environment variables seen:
  DRISHTI_HOME             -
  DRISHTI_DATA_DIR         -
  …
  JAVA_HOME                /usr/lib/jvm/java-25-openjdk-amd64
  …
  DRISHTI_TOKEN_SECRET     -

Next steps:
  1. python tools/drishti.py build all   (the server jar into lib/ and the modules into modules/)
  2. python tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java   (the demo lake)
  3. python tools/drishti.py --settings <settings folder>/dev.ini start all --demo   (server and console; drishti.py status, drishti.py stop all)
```

A `FAIL` line says what to install (Java older than 25: *set DRISHTI_JAVA_HOME to a JDK 25 folder*), and `setup` exits 1. The settings
file it made is what the IDE run configurations and the commands below pass with `--settings`; what it holds and its rules are in
[section 5.1](#51-the-settings-file).

**Profiles.** What makes the demo, the first look on the built-in samples and the QA pair is not in your settings file and not in any
launcher: it is a committed settings file of the install, `config/profiles/demo.ini`, `samples.ini` or `qa.ini`, named after yours (a later
file wins). `drishti.py --profile <name>` adds one (`start server --demo` is `--profile demo`), and the IDE launchers name the same files
([IDE_GUIDE.md section 4](guides/IDE_GUIDE.md#4-every-launcher)), so the terminal and the IDEs start the same server. Every key of each profile
is listed in [CONFIGURATION.md › Profiles](admin/CONFIGURATION.md#profiles-configprofilesini).

## 2. Deploy and run Drishti: the short way

From nothing to the console in a browser, on one machine, with the demo lake. Each step says what you should see; the sections after this
one have every option.

**1 · Get the release.** Unpack the release ZIP (it carries the server jar in `lib/`), or get the platform's source and build it (JDK 25
only; every repository carries Maven as `mvnw`). The source is several repositories (and the index repository) under one folder, `<platform folder>/`
(Windows `<platform folder>\`): download the source bundle from the index repository's release, or
`git clone https://github.com/drishti-platform/drishti-platform.git` into that folder and run `clone_all.py --release <release>`; then
`build_all.py --release <release>` installs the products from their tags in order (tools, Rachana, Lake, Drishti Math, the API, Drishti AI, the platform engines) and runs the whole Drishti build and its tests (to build only the jar, `build all` below). The steps have one home,
[QUICKSTART_DEVELOPERS.md sections 1 and 2](QUICKSTART_DEVELOPERS.md#1-get-the-code-and-set-up-the-machine); the versions that go together are in the index
repository's [COMPATIBILITY.md](https://github.com/drishti-platform/drishti-platform/blob/main/COMPATIBILITY.md). Then, in the `drishti` folder:

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py build all
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py build all
```

You should see Maven's progress, then `lib/drishti-server-<version>-exec.jar` and the module packages in `modules/`.

**2 · Prepare the machine:** `python3 tools/drishti.py setup` (Windows `py -3.13 tools\drishti.py setup`). You should see every line `ok` or
`made` and the next steps ([1.6](#16-the-settings-file-and-drishtipy-setup)).

**3 · The demo lake** (or skip it and start without `--demo` to see the packs' built-in samples, [6.1](#61-the-demo-on-and-off-on-a-clean-data-folder)):

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java
```

```powershell
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake demo --engine java
```

You should see `lake writer: java (asked for)`, a line per table, then `Demo lake ready: …: <n> tables …` ([section 6](#6-build-the-demo-lake)).

**4 · Start the server and the console** (in the background; the development secrets of `--demo` are for a QA machine only):

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini start all --demo
```

```powershell
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini start all --demo
```

You should see `server: up on http://<host>:18480`, then `console: up on http://<host>:17480` ([7.2](#72-one-server-and-a-console)).

**5 · Open the console**: the last address, `http://<host>:17480`, in a browser; sign in as `drishti-dev-admin` (password
`drishti-dev-admin123`). You should see Home with its cards answering from the demo lake.

**6 · Check:** `python3 tools/drishti.py status` (Windows `py -3.13 tools\drishti.py status`). You should see the resolved folders and Java, then
`server … running 18480 UP` and `console … running 17480 UP` ([7.3](#73-in-the-background-status-and-stop)).

**7 · Stop:** `python3 tools/drishti.py stop all`. You should see `console: stopped (pid …)` then `server: stopped (pid …)`.

## 3. Manual installation, step by step

For a locked-down machine where `setup` may not run, or to know exactly what it does: the same result, by hand. Every fact behind a step
has its home in [section 1](#1-prepare-your-environment); this section is the order.

**1 · Java and Python.** Install a 64-bit **JDK 25** (Temurin from adoptium.net: the Windows ZIP unpacked to `C:\jdk-25`, the Linux
`.tar.gz` under `/opt`, or the distribution's `openjdk-25-jdk`) and **Python 3.11 or newer** (3.13 is what the release is tested on;
python.org on Windows). Verify: `java -version` says `21.…` (or newer), `python3 --version` (Windows `py -3.13 --version`) says `3.11` or newer.

**2 · The install folder.** Unpack the release to its place (`/opt/drishti`, `C:\drishti`) and make it read only for the account that
runs Drishti. It holds:

```text
<drishti>/                     DRISHTI_HOME: read only
  lib/                         drishti-server-<version>-exec.jar (Drishti's own; every Java library inside)
    ext/                       your site's jars: JDBC drivers, connector plugins (kept on an upgrade)
    engines/                   the three platform engine JARs: capacity, indicators and python (replaced with the release)
  bin/                         README.md (the commands are tools/drishti.py)
  config/                      the kernel's packs, lakes, module switches, lenses, engines, settings examples
  modules/                     the modules (the server refuses to start without this folder)
  tools/                       drishti.py (every command) and what it runs
  drishti-console/             the console's code and requirements.txt (the libraries go into the machine's Python: setup)
  data/testdata/               the committed test data the demo lake is built from
  deploy/, docs/, LICENSE, CHANGELOG.md, RELEASE_NOTES.md, THIRD-PARTY-NOTICES.md
```

The server jar is the only Java file: copy it into `lib/` if the release carries it elsewhere. Put your JDBC drivers and plugins into
`lib/ext/`.

**3 · The data folder**, writable by the account that runs Drishti, with its layout ([1.3](#13-the-folders)):

```bash
mkdir -p /srv/drishti-data/{run,logs,tmp,dumps,modules,delta}
```

```powershell
foreach ($d in 'run','logs','tmp','dumps','modules','delta') { New-Item -ItemType Directory -Force "D:\drishti-data\$d" | Out-Null }
```

**4 · The environment variables**: only `DRISHTI_JAVA_HOME` (or `JAVA_HOME`) on a developer or QA machine; the folders come from the
settings file of step 5 ([1.5](#15-environment-variables)). A service sets its folders in its unit's `Environment=` / `EnvironmentFile=`,
or the scheduled task's env-file.

**5 · The settings file.** Copy `config/settings.examples/dev.ini` (a QA or developer machine) or `prod.ini` (a production server) into
`<settings folder>/` (a service: `/etc/drishti/`, `C:\drishti-config\`) and replace every `/path/to/drishti` with your folders
([5.1](#51-the-settings-file)). The secrets go into an env-file only the service account can read (`chmod 600`; on Windows the folder's
permissions), or a second settings file (`secrets.ini`) given last: never into `config/` or git ([7.4](#74-the-secrets-in-an-env-file)).

**6 · The libraries**, which you install into the Python Drishti runs with (a dedicated Python 3.13, never a virtual environment). `requirements.txt` installs Drishti Lake's Python wheel from `/opt/drishti/lib/wheels` (Windows `C:\drishti\lib\wheels`): the exact
wheel `lib/lake-wheel.pin` names (Lake ref, version, SHA-256), and the Drishti API's Python wheel (`drishti-client`: the SDK the console and the tools read settings and the version with) the same way from `lib/api-wheel.pin`. The source zip and the wheel pack carry both wheels (no build step for you); `python tools/lake/lakewheel.py` and `python tools/sdkwheel.py` check them (exit 0 and `(ok)`). Only a git clone builds it, with uv ([QUICKSTART_DEVELOPERS.md section 2](QUICKSTART_DEVELOPERS.md#2-build)). Install the two pip commands of [1.6](#16-the-settings-file-and-drishtipy-setup) from the wheel pack unzipped into `$DRISHTI_WHEELS`, and let setup check them:

```bash
cd /opt/drishti/drishti-console && python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt
python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r ../config/compute/locks/python.lock
python3.13 /opt/drishti/tools/drishti.py setup         # checks the libraries ("Drishti is ready."); drishti.python written
```

```powershell
cd "C:\drishti\drishti-console"
py -3.13 -m pip install --no-index --find-links "$env:DRISHTI_WHEELS" -r requirements.txt
py -3.13 -m pip install --no-index --find-links "$env:DRISHTI_WHEELS" -r ..\config\compute\locks\python.lock
py -3.13 C:\drishti\tools\drishti.py setup
```

`[  ok] libraries` says they are in place. With no wheel pack, run the command `setup` prints for your package index: it installs Drishti's own two wheels from `lib/wheels` first (`--no-index --no-deps`), so no index is asked for their names, then the libraries from the company's mirror
(`%APPDATA%\pip\pip.ini`, `~/.config/pip/pip.conf`); that too is your command, never Drishti's.

**7 · The data.** Build the demo lake ([section 6](#6-build-the-demo-lake)), or point the lakes at your business lake in the settings
file (`[lake.<name>]` `root=`, [5.1](#51-the-settings-file)) and load your files ([DATA_LAKE_GUIDE.md](guides/DATA_LAKE_GUIDE.md)).

**8 · Run and verify.** Start as in [section 7](#7-start-the-server-and-the-console) (one machine), [section 8](#8-run-them-as-services)
(services) or [section 11](#11-a-cluster-of-three) (a cluster). Then `curl http://<host>:18480/actuator/health` answers
`{"status":"UP",…}` and **Admin → Health** in the console is green ([section 9](#9-verify-step-by-step)). Stop with
`python3 tools/drishti.py stop all` (or the service manager).

**9 · Upgrade.** Stop both, replace the install folder with the new release (copy `lib/ext/` across), keep the data folder, move aside
what an older release installed or generated ([4.1](#41-upgrading-an-older-install-start-from-clean-state)), remake the console's
environment (step 6), start again.

## 4. Get the release

**A. Build it** from the platform's source (needs the JDK only; the products are installed first, [QUICKSTART_DEVELOPERS.md section 2](QUICKSTART_DEVELOPERS.md#2-build); the repository carries Maven 3.9 as `mvnw`):

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py build all           # one Maven clean package: it installs the jar into lib/, the module packages into modules/
ls lib/ modules/                             # drishti-server-<version>-exec.jar  ext/ ; external_data-<version>.dmod ... first-party.yaml
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py build all
dir lib modules
```

It always builds with `clean` (an older jar never stays beside the new one), with the Java of the one lookup ([1.5](#15-environment-variables)).
`build all` is one Maven command, `clean package -DskipTests -pl :drishti-app,:drishti-modules -am`, and the Maven build itself installs
the jar into `<drishti>/lib` (removing an older server jar there) and the packages into `<drishti>/modules`; Maven's own copies stay in
`kernel/drishti-server/target/` and `packaging/dist/target/dmod/`. So the same build runs with no Python at all: `./mvnw clean package
-DskipTests -pl :drishti-app,:drishti-modules -am` (Windows `mvnw.cmd …`), or IntelliJ's **Drishti: build all**.
`--offline` runs Maven offline, `--no-copy` (`-Ddrishti.install.skip=true`) installs nothing, `--dry-run` prints the Maven command. From the IDEs: [7.8](#78-from-intellij-idea-pycharm-or-vs-code).

**B. Copy a release** built elsewhere (Java bytecode is the same on every operating system). The release folder holds:

| Path | What |
|---|---|
| `lib/drishti-server-<version>-exec.jar` | the server, every library inside; `lib/ext/` is for your site's jars ([1.4](#14-drishtis-jars-and-your-jars)) |
| `lib/engines/` | the engine JARs: the three platform engines of drishti-platform-engines (`engine-capacity`, `engine-indicators` and `engines-python`) and any a module's application installs (files, read at start) |
| `deploy/jvm/server-service.args` | the service unit's JVM options (generated from the function `start server` runs), copied to `<drishti>/lib/server.args` |
| `modules/` | the modules (market data, reference data, external data and news and events): their packs, connector templates, Sutras and help. The server refuses to start without this folder |
| `config/` | the kernel's packs, the lakes, the module switches, lenses, engines, tables, BI files and the example settings files (`config/settings.examples/`): the site's configuration |
| `drishti-console/` | the console's code and `requirements.txt` (the libraries go into the machine's Python: `setup`) |
| `lib/lake-wheel.pin`, `lib/api-wheel.pin`, `lib/wheels/` | the pins of Drishti Lake's and the Drishti API's Python wheels (ref, version, SHA-256) and the two wheels themselves, which `requirements.txt` installs |
| `tools/` | `drishti.py` (every command: setup, build, start, stop, status, lake, …) and what it runs |
| `data/testdata/` | the committed test data the demo lake is built from (`.jsonl.gz`) |
| `docs/`, `LICENSE`, `CHANGELOG.md`, `RELEASE_NOTES.md`, `THIRD-PARTY-NOTICES.md` | shown by the console's Help |
| `deploy/` | the systemd unit, the Docker files, the three-node local stack (`deploy/stack/`), the AWS files, Prometheus alerts and the Grafana dashboard |

To make that folder as a ZIP from a built clone (the jar goes into the release's `lib/`, where every command finds it):

```bash
mkdir -p <release folder>
git archive --format=tar --prefix=drishti/ HEAD | tar -x -C <release folder>
mkdir -p <release folder>/drishti/lib/ext
cp lib/drishti-server-<version>-exec.jar <release folder>/drishti/lib/
(cd <release folder> && zip -qr drishti-<version>.zip drishti)
```

```powershell
git archive --format=zip --prefix=drishti/ -o <release folder>\source.zip HEAD
Expand-Archive <release folder>\source.zip <release folder>
New-Item -ItemType Directory -Force <release folder>\drishti\lib\ext | Out-Null
Copy-Item lib\drishti-server-<version>-exec.jar <release folder>\drishti\lib\
Compress-Archive <release folder>\drishti <release folder>\drishti-<version>.zip
```

Unpack it anywhere (`C:\drishti`, `/opt/drishti`, `$DRISHTI_HOME`) and run `python3 tools/drishti.py setup` there
([1.6](#16-the-settings-file-and-drishtipy-setup)): it checks the libraries of the Python you run it with (you install them from the offline wheel pack with the pip command of 1.6). Every command finds the install folder from its own place (`tools/..`), not from where it is started.
**You should see** `python3 tools/drishti.py doctor` (Windows
`py -3.13 tools\drishti.py doctor`) end with `doctor: all clear` (it checks Java, the jar, the Python
packages and the two ports). `start console` never installs anything: a Python lacking a library is refused with the pip command to run.

### 4.1 Upgrading an older install: start from clean state

A server of this release reads its connectors from the modules' templates and never writes connector files; it installs modules from
their own folders. Files an older release generated or installed get in the way: an old generated connector file is at best
superseded (Health lists it *safe to delete*) and refused as `DRS-1046` when its template is gone, and an old installed module copy is
read instead of the release's own. Before the first start of a new release on a
machine that ran an older one, **stop both processes and move these aside** (move, do not delete: you can look at them later):

| Move aside | Why |
|---|---|
| `<data>/modules/installed/` | module copies installed by an older release |
| `<data>/identity/`, `<data>/net/`, `<data>/compute/`, `<data>/fstore/`, `<data>/cache/` | users, cluster membership, compute environments, the content store and caches of the older release (keep `identity/` and `fstore/` only on a shared installation whose users and saved designs must survive; [OPERATIONS_GUIDE.md › Upgrades and rollback](guides/OPERATIONS_GUIDE.md#18-upgrades-and-rollback)) |
| `<data>/connectors/` | the older release's connector history and generation markers |
| `<drishti>/config/connectors/` | connector files an older release generated. Keep only a file you wrote yourself as an override of a template (it names `template:`) |
| `<drishti>/config/bindings.yaml` | bindings an older `lake demo` or server wrote; the kinds read what the modules that are on declare |
| the demo lake, `<data>/delta/demo/` | when it was built by an older release: build it again ([section 6](#6-build-the-demo-lake)) |
| every `.dmod` in `<drishti>/modules/` that the new release does not ship | a module package of an older release is read beside the release's own; a stale one is what answers a route with `404`. This release ships `external_data`, `market_data`, `news_and_events` and `reference_data` (the one `.dmod` each); every other `.dmod` is moved aside |

```bash
# Linux and macOS (both stopped: python3 tools/drishti.py stop all)
cd $DRISHTI_HOME
aside=<aside folder>/drishti-aside-$(date +%Y%m%d-%H%M); mkdir -p "$aside"
for d in data/modules/installed data/identity data/net data/compute data/fstore data/cache data/connectors config/connectors config/bindings.yaml data/delta/demo; do
  [ -e "$d" ] && mkdir -p "$aside/$(dirname "$d")" && mv "$d" "$aside/$d"
done
```

```powershell
# Windows (both stopped: py -3.13 tools\drishti.py stop all, or the red square in IntelliJ)
cd <drishti>
$aside = "<aside folder>\drishti-aside-$(Get-Date -Format yyyyMMdd-HHmm)"
foreach ($d in 'data\modules\installed','data\identity','data\net','data\compute','data\fstore','data\cache','data\connectors','config\connectors','config\bindings.yaml','data\delta\demo') {
  if (Test-Path $d) { $to = Join-Path $aside $d; New-Item -ItemType Directory -Force (Split-Path $to) | Out-Null; Move-Item $d $to }
}
```

```bash
# Linux and macOS: list what is in modules/ and move aside what the release does not ship (the release's own .dmods stay)
ls modules/*.dmod
mkdir -p "$aside/modules" && mv modules/<stale>-<version>.dmod "$aside/modules/"
```

```powershell
# Windows
Get-ChildItem modules\*.dmod | Select-Object Name
New-Item -ItemType Directory -Force "$aside\modules" | Out-Null; Move-Item modules\<stale>-<version>.dmod "$aside\modules\"
```

When the data folder is not `<drishti>/data` (the settings file's `drishti.data.dir`), use that folder for `data` above. **You should
see** the first start make a new identity database and the development administrator again, and **Admin → Connectors** list every
connector with origin `pack` (a module's template), and nothing written to `config/connectors/`.

### 4.2 Windows: from the release bundle to a running server

For the machine that has Java 25 and Python 3.13 ([1.2](#12-what-to-install-per-operating-system)) and no source tree. Nothing is built, installed by Drishti or placed as an `.exe`. Commands are PowerShell; `<drishti>` is the folder you unpack into (`C:\drishti`).

1. **Unpack the release bundle** into `<drishti>` (a new folder for a new release; on an upgrade keep the old one beside it until the new one passes). It holds
   `lib\drishti-server-<version>-exec.jar`, `lib\engines\` (the three platform engine JARs of drishti-platform-engines: `engine-capacity`, `engine-indicators` and `engines-python`),
   `lib\wheels\` (Drishti Lake's Python wheel, named by `lib\lake-wheel.pin`), `modules\` (the `.dmod` packages), `config\`, `tools\`, `drishti-console\` and `docs\`.
2. **Check the files** against the checksum list that comes with the bundle (SHA-256), with PowerShell or with Python:

   ```powershell
   Get-FileHash -Algorithm SHA256 lib\drishti-server-<version>-exec.jar, lib\engines\*.jar | Format-Table Hash, Path
   py -3.13 -c "import hashlib,sys; [print(hashlib.sha256(open(f,'rb').read()).hexdigest(), f) for f in sys.argv[1:]]" lib\engines\engine-capacity-<version>.jar
   py -3.13 tools\lake\lakewheel.py          # the Lake wheel against its pin: exit 0 and (ok)
   ```

   Each line must equal the list's. One JAR per engine in `lib\engines` (the server blocks two for one engine, `ENG-1006`).
3. **Your own Python 3.13**, no virtual environment: `py -3.13 --version`. Unzip the offline wheel pack into `$DRISHTI_WHEELS` and run the two pip commands that `setup` prints (they are in [1.6](#16-the-settings-file-and-drishtipy-setup); `--no-index --find-links`, from `drishti-console`). Drishti installs nothing itself.
4. **Setup, start, stop**, all through the one command:

   ```powershell
   cd C:\drishti
   py -3.13 tools\drishti.py setup          # checks Java, the jar, the libraries, the folders; prints the pip command if one is missing; ends "Drishti is ready."
   py -3.13 tools\drishti.py start all --demo   # the server (18480) and the console (17480) on the demo profile; without --demo, your settings file
   py -3.13 tools\drishti.py doctor --acceptance   # signs in and runs the acceptance checks the installed distribution or application supplies
   py -3.13 tools\drishti.py stop all
   ```

   **You should see** `doctor --acceptance` sign in and exit 0 (the demo lake first: [section 6](#6-build-the-demo-lake)). A framework-only install runs the stock check; a distribution or application that supplies its own acceptance checks runs those. The output is one `PASS` line per run; **the application's own check needs `DRISHTI_TOKEN_SECRET` in the window** (the secret the server runs with: `--demo` runs on the development one, `$env:DRISHTI_TOKEN_SECRET = "drishti-dev-only-token-secret-change-me-0123456789"`): without it the line reads `PASS (kernel only; application check skipped)` and says which modules were not asked.
5. **Upgrading:** stop both (`py -3.13 tools\drishti.py stop all`), then do the steps of [4.1](#41-upgrading-an-older-install-start-from-clean-state): unpack the new bundle (or replace `lib\drishti-server-*-exec.jar` and the JARs in `lib\engines`), keep the Lake wheel in `lib\wheels` when `lib\lake-wheel.pin` is unchanged, **move aside every `.dmod` in `modules\` that the release does not ship**, run `setup`, start, `doctor --acceptance`. Your site files (`application.local.yaml`, the settings file, the site folder) stay.
6. **No OpenBLAS on Windows is normal:** the engines then use Java for the linear algebra and give the same results; no DLL or `.exe` is needed. **Admin → Engines** says `java` and why.

## 5. Configure

Everything has a working default; a site changes only what differs. A setting is taken from the first of: a command-line argument
(`--server.port=…`) or `-D` system property, **the settings files** ([5.1](#51-the-settings-file)), an environment variable, the YAML
files, the built-in default ([CONFIGURATION.md › Placeholders](admin/CONFIGURATION.md#placeholders-namedefault) has the one order; every setting:
[CONFIGURATION.md](admin/CONFIGURATION.md)). **Admin → Configuration → Resolved paths** shows every folder the server uses and where each
came from.

| What | Where | Default |
|---|---|---|
| **The data folder** | `drishti.data.dir` in the settings file, `--data-dir`, or `DRISHTI_DATA_DIR` | `<drishti>/data` |
| **The lakes** | one file per lake, `config/lakes/<lake>.yaml` (and `config/lakes/<module>/`), each with its root folder | `demo` at `<data>/delta/demo`; `worldlake`, `newslake`, `referencelake`, `capitalmarket`, `regulators` ship as definitions with no data |
| **The demo lake** | built by `lake demo` ([section 6](#6-build-the-demo-lake)); `DRISHTI_DELTA_ROOT` moves it | `<data>/delta/demo` |
| **Packs** | `drishti.packs.enabled` in a settings file, or `DRISHTI_PACKS` (comma list; the word `default` stands for the default packs) | the packs of every module that is on: every shipped pack is on by default (an administrator switches one off in Admin → Artifacts); the list takes `-name` to switch a pack off and a pack that `includes` others brings them |
| **Modules** | `config/modules/<module>.yaml` (`enabled: true/false`), or `DRISHTI_MODULES_<MODULE>_ENABLED` | market_data, reference_data, external_data and news_and_events on; the core is always loaded |
| **Lenses** | `config/lenses/<module>/<lens>.yaml`; the lenses each person may open: `drishti.lenses` (`DRISHTI_LENSES`) | `default`: every lens of the modules that are on: market (market_data), markets and world (external_data). A lens named that cannot be offered is left out with an ERROR in the log and a red line on Admin → Health; the server still starts |
| **Engines** | `config/engines/<engine>.yaml`, **Admin → Engines** | pivot (the analytics engine, on the server's class path), capacity and indicators on; the Python engine, the data inbox, Arrow Flight, the in-memory lake and OpenBLAS off |
| **Connectors** | the modules' templates (a module's `connectors/` folder, or a pack's `connectors:` section): read only, never written by the server. A site changes one with an override file in `config/connectors/<name>.yaml` (`template: <name>` and only the keys it changes), or a `[connector.<name>]` section of the settings file | every connector of every module that is on, as its template says; none in `config/connectors/` |
| **Brokers** (Kafka, ActiveMQ, RabbitMQ) | `[broker.<name>]` sections of the settings file | **none needed**. A stream connector whose broker does not answer shows *waiting for broker* in Admin, its health says `WAITING`, overall health stays `UP`, and pages serve the lake with a *live updates paused* banner |
| **Your jars** (JDBC drivers, connector plugins) | the site's lib folder, `drishti.lib.path` / `DRISHTI_LIB_PATH` (one place, [1.4](#14-drishtis-jars-and-your-jars); jars found in an older place are moved into it once, listed in the moved list, and Health says so) | `<drishti>/lib/ext` |
| **Secrets** | the environment only, never a file in `config/` | none: set them ([below](#secrets)) |

**Modules** (YAML; `POST /api/v1/admin/modules` writes the same file; a change takes effect at the next start):

```yaml
# config/modules/<module>.yaml
enabled: true
```

**Lenses.** A lens is a way of seeing the product (Market, Markets, World): its Home, menus, commands and packs. The
instance stays the full product; each person opens a lens for their session from Home. `drishti.lenses`
(`DRISHTI_LENSES`) is `default`: every lens of the modules that are on (Market, Markets and World);
a list narrows it, and a name that cannot be offered is left out with an ERROR in the log and a red line on Admin → Health ([ADMIN_GUIDE.md › Modules, functions and lenses](guides/ADMIN_GUIDE.md#121-modules-functions-and-lenses)).

### 5.1 The settings file

One file per machine (or per environment) holds the folders and named resources, given by its **absolute path** and never searched for.
The IDE run configurations all pass `<settings folder>/dev.ini`; `tools/drishti.py` takes `--settings` before its command and
hands it to every Java program it starts. `python3 tools/drishti.py setup` makes it from `config/settings.examples/dev.ini` with this
machine's paths filled in; one that names this checkout is kept as it is, one from another copy is moved into
`<settings folder>/replaced-<date>` and a fresh one written ([1.6](#16-the-settings-file-and-drishtipy-setup)). By hand: copy the
example to `<settings folder>/dev.ini` (`<settings folder>\dev.ini`) and replace every `/path/to/drishti`.

What a QA or developer machine needs, and nothing more:

```ini
# <settings folder>\dev.ini (Linux: <settings folder>/dev.ini)
[roots]
drishti.home=<install folder>               # Linux: $DRISHTI_HOME
drishti.data.dir=<install folder>/data      # Linux: $DRISHTI_HOME/data
drishti.modules.home=<install folder>/modules

[console.backend]
url=http://127.0.0.1:18480
```

(No `#` comments after a value in a real file: a value runs to the end of its line. Windows paths with forward slashes work, and need
no doubled backslashes.)

| Rule | |
|---|---|
| Lines | `key=value`; blank lines and lines starting with `#` or `;` are comments |
| Sections | `[roots]` (no dot) is only a label: its keys are full names. A section with a dot is a namespace: `root=` under `[lake.demo]` is `lake.demo.root`. The namespaces: `[lake.<name>]` (`root=`, `storage.*`: where a lake of `config/lakes/` is), `[db.<name>]` (`url=`, `user=`, `password=`), `[broker.<name>]` (`type=kafka\|activemq\|rabbitmq` and its connection keys), `[pack.<pack>]` (`lake=`, development and demo only: that pack's demo-lake connectors read another lake; the production profile refuses it), `[connector.<name>]` (any setting of one connector), `[console.<x>]` (the console's own settings; the console reads nothing else) |
| Placeholders | a value may use `${key}` or `${key:default}`, resolved by the same order as every setting |
| Several files | comma-separated, `--settings C:/a/dev.ini,C:/a/secrets.ini`: the right-most file wins. Keep passwords and tokens in a second file given last (`config/settings.examples/secrets.ini`), shown as `••••` in logs and Admin |
| Order | an explicit `-D` or command-line argument beats every file; the files beat environment variables and the YAML defaults |
| Errors | a relative path, a missing file or a line without `=` stops the start with a message naming the file and line |

The examples, each with comments: `config/settings.examples/dev.ini` (a developer or QA machine), `test.ini` (tests from the IDE),
`prod.ini` (a production server with every lake, database and broker form) and `secrets.ini`. The full rules:
[CONFIGURATION.md › The settings file](admin/CONFIGURATION.md#the-settings-file--ddrishtisettingsfile) and
[› Named lakes, databases and brokers](admin/CONFIGURATION.md#named-lakes-databases-and-brokers).

**Try a changed module file from outside the module** (a developer's or a QA machine's): name an override folder in the same file and
put your copy of any module file there under the module's **id** (`id:` of its `module.yaml`) at the same relative path it has inside the
module: `external_data/...` for `modules/external_data/`. The server lays the folder over the
modules at start and reads every file from there; the module itself is never touched. Any module file may be overridden (a Sutra, a pack's
YAML, a page's `console/plugin.yaml`, `data/needs.yaml`, a mapping, a blotter, Help) except `module.yaml`, the connector templates (change
a connector in `config/connectors/<name>.yaml`) and the module's code (`java/`, `lib/`, `python/`, `engines/`, any `.jar`, `.py`,
`.class`, `.so`, `.dll` or script file, and symbolic links). To change a Sutra of a module's pack:

```ini
[roots]
# Linux: <overrides folder>; several folders: comma-separated, the right-most wins
drishti.overrides.dir=<overrides folder>
```

```text
<overrides folder>/<module>/packs/<pack>/sutras/<name>.sutra.yaml     (your edited copy of
modules/<module>/packs/<pack>/sutras/<name>.sutra.yaml)
```

Restart the server (`stop server`, then `start server`; the console too). The log names each overridden file with its source, and
**Admin → Health** lists them under *module files overridden by the site*. Delete the copy and restart to go back to the module's file.
The rule in full: [KERNEL_AND_MODULES.md section 18.10](architecture/KERNEL_AND_MODULES.md#1810-site-overrides-of-module-files).

**Check it** without starting anything: `tools/drishti.py --settings <the file> lake check` reads the lakes where the file puts them and
prints each table's folder under your `drishti.data.dir`:

```text
$ python3 tools/drishti.py --settings <settings folder>/dev.ini lake check
  …
lake check: <n> lakes, 0 errors
```

A relative path is refused at once: `drishti: drishti.settings.file must be a full absolute path, got "dev.ini" …` (exit 2).

### Secrets

Set them in the environment of both processes (Linux: `/etc/drishti/drishti.env`, mode 600; Windows: the service account's environment
or the scheduled task's script; macOS: the launchd plist's `EnvironmentVariables`). Make each with `openssl rand -hex 32` (Windows:
`py -3.13 -c "import secrets; print(secrets.token_hex(32))"`).

| Variable | Read by | What it is |
|---|---|---|
| [`DRISHTI_TOKEN_SECRET`](admin/CONFIGURATION.md#every-placeholder) | server and console | signs the tokens of signed-in people; the same on both, at least 32 bytes |
| [`DRISHTI_SESSION_SECRET`](admin/CONFIGURATION.md#every-placeholder) | console | signs the console's session cookie |
| `DRISHTI_SECURITY_ENABLED=true`, `DRISHTI_AUTH_ENABLED=true` | server; console | sign-in on (off as shipped, for a developer's machine) |
| [`DRISHTI_SEED_ADMIN`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_SEED_USERNAME`, `DRISHTI_SEED_PASSWORD` | server | the first administrator, made at the first start with no users |
| [`DRISHTI_NET_SECRET`](admin/CONFIGURATION.md#every-placeholder) | every server of a cluster | the cluster key ([section 11](#11-a-cluster-of-three)) |

The security checklist before anyone else uses the machine: [OPERATIONS_GUIDE.md › Security checklist](guides/OPERATIONS_GUIDE.md#11-security-checklist).

**One node or three.** One server and one console serve a team and the demo. Choose a cluster when one machine's memory or CPU is not
enough, when the service must survive a machine's loss, or for upgrades without downtime ([section 11](#11-a-cluster-of-three)).

## 6. Build the demo lake

The demo lake is built from the committed test data in `data/testdata/` (the packs' public data: economies, central banks, funds, companies, news and market data), dated to end on today's business date. It is written by **Drishti's Java loader** (`--engine java`:
the server jar's parallel loader, bounded memory, no Python data library), so it needs the server jar in `<drishti>/lib` first.

**1 · The jar and the modules.** `python3 tools/drishti.py build all` (Windows `py -3.13 tools\drishti.py build all`) on a clone ([section 4](#4-get-the-release));
a release already carries it.

**2 · The lake.** Stop the server first, then, with the settings file of [5.1](#51-the-settings-file):

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake demo --engine java
```

**How many at a time.** The loader writes several datasets at once, each in a Java process of its own:

| Option | Default | Meaning |
|---|---|---|
| `--jobs N` | half of the build's threads (`DRISHTI_LAKE_BUILD_THREADS`, else the cores), at most 6, and no more than the memory allows at 1 GB a job (three quarters of the memory available); one loader JVM a job | datasets written at the same time; each job's writer threads share the cores (cores ÷ jobs) |
| `--memory-mb MB` | 1 GB a job (`--jobs` × 1024) | the loaders' heaps together, divided equally among the jobs |

On a 16-core laptop the default is **6 jobs** (6 GB of loader heap): `--jobs 6 --memory-mb 6144` says so outright, and
`--jobs 3 --memory-mb 3072` leaves room while the IDE and a browser are open. With 16 GB of memory, `--jobs 2 --memory-mb 2048`. **On
Windows** the jobs run one after another (Python cannot fork there), so `--jobs` changes nothing and `--memory-mb 1024` is one job's heap;
each table is still written by every core.

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java --jobs 3 --memory-mb 3072
```

**Which Java.** The one order of every command: `--java FILE` (the `java` executable), `--java-home DIR`, `drishti.java.home` in the settings file
(`--settings`; for a machine whose `JAVA_HOME` is an older Java), `DRISHTI_JAVA_HOME`, `JAVA_HOME`, `java` on the
`PATH`; older than 25 is refused in words. The jar: the newest `drishti-server-*-exec.jar` in `<drishti>/lib` (`--jar FILE` for another).

In PyCharm: the run configuration **Drishti: build demo lakes** (it runs `lake demo --engine java` with the same settings file; build the jar first
with IntelliJ's **Drishti: build all**; [IDE_GUIDE.md › 2.4](guides/IDE_GUIDE.md#24-the-demo-lakes-and-your-own-data-with-the-java-loader-pycharm)). Your own files go
through the same Java loader with `lake build … --engine java` ([DATA_LAKE_GUIDE.md](guides/DATA_LAKE_GUIDE.md)). The
lake goes to `<data>/delta/demo`, the data folder being the settings file's `drishti.data.dir`. **You should see** the writer named, one
line per table as it is written, then:

```text
  lake writer: java (asked for)
  …
Demo lake ready: $DRISHTI_HOME/data/delta/demo: <n> tables, <n> business days <from> to <to>, built in <s> s
Feeds: $DRISHTI_HOME/data/feeds/fixing.jsonl (the file connector's sample feed)
Connector files:
  reference-store: already reads $DRISHTI_HOME/data/delta/demo (its template)
  …
Next:
  1. Start the server and the console on the lakes …
     python tools/drishti.py start all --demo   (from <install folder>; docs/DEPLOYMENT_AND_QA_GUIDE.md section 7)
```

*already reads … (its template)* is the expected line for every connector: the modules' templates read the demo lake where it is, and
nothing is written to `config/connectors/`. Then check that
what the server will read matches the disk:

```text
$ python3 tools/drishti.py --settings <settings folder>/dev.ini lake check
  …
lake check: <n> lakes, 0 errors
```

Every option (`--as-of`, `--only`, `--lake`, `--engine`): [CLI_REFERENCE.md › The demo lakes](guides/CLI_REFERENCE.md#710-the-demo-lakes-lake-demo).

### 6.1 The demo on and off, on a clean data folder

Two ways to see data, chosen by `DRISHTI_DEMO_ENABLED`:

| | Demo **off** (`DRISHTI_DEMO_ENABLED=false`): the QA setting | Demo **on** (the default when nothing sets it) |
|---|---|---|
| What answers | the demo lake (and any lake you load) | the packs' small built-in samples, ticking live, before any lake |
| Set by | the demo profile, `config/profiles/demo.ini`: `drishti.py start server --demo`, `drishti.py start all --demo`, the run configuration **Drishti: run server (demo)** | a plain `drishti.py start server`, or the samples profile: the run configuration **Drishti: run server (built-in samples)** |
| Needs | the demo lake of this section | nothing |

To prove a release from nothing, start on a **clean data folder**: a new empty folder named in the settings file
(`drishti.data.dir=<QA data folder>`), then `lake demo` into it, then the server with the demo off. A data folder that nobody
named and that holds no identity database is refused at start (*holds no identity database: set drishti.data.dir*), so a typing mistake
never starts an empty server; a folder you named is made and filled at the first start. **You should see** `Created development admin
'drishti-dev-admin'` once in the log, and every page of [section 9](#9-verify-step-by-step) answer from the lake.

## 7. Start the server and the console

Start and stop Drishti with **`tools/drishti.py`**: `start`, `stop` and `status`, the same commands and options on Linux, macOS and
Windows (`python3 tools/drishti.py …`; Windows `py -3.13 tools\drishti.py …`). They need only Python 3.11 or newer, not the console's
environment. This section is the one place for the full list of options; `--help` on each prints them too.

### 7.1 The start and stop commands

| Command | What it does |
|---|---|
| `start server` | finds Java 25 ([the one order](#15-environment-variables)) and the server jar in `<drishti>/lib`, sets the temporary folder, the memory settings and the logs under the data folder, starts the server (in the foreground, or in the background with `--background`), waits for `/actuator/health` and prints the address other machines open. With `--node` it starts a node of a cluster |
| `start console` | finds the one Python (`DRISHTI_PYTHON`, else `drishti.python` of the settings file, else the Python running `drishti.py`; start never makes an environment), refuses it with the missing list and the `setup` line when it lacks a library (before anything is made; `start all` asks before the server starts), points the console at the server (or a cluster's entry nodes), waits for `/healthz` and prints the address people open |
| `stop server` | stops the server (or one node, or every node) **by its pid file only**, never by name, and only when the process with that id is ours (its full command line holds `-Ddrishti.data.dir=` with the pid file's data folder; on Windows read with PowerShell's `Get-CimInstance`, else `wmic`), so a reused process id never stops another JVM: the server is asked to stop itself over HTTP (`POST /launcher/stop` from this machine with the key of the pid file, the same graceful stop on every OS), forced after a timeout (SIGKILL; Windows `taskkill /F /PID`); removes the pid file. `stop console` is the same |
| `stop console` | the same for the console |
| `status` | the resolved install, data and modules folders and Java, each with where it came from; then every process this machine started with `drishti.py start`: pid, running or a stale pid, port, whether its health URL answers, its distribution and LAN address |
| `start all` | one server and one console on this machine, in the background (the server, then the console) |
| `stop all` | the console, then the server (`--all-nodes`: every node too) |
| `start cluster`, `stop cluster` | a cluster on one machine from a cluster file (`--cluster FILE`, default `deploy/stack/stack.yaml`): every node, then the console, or only those named |
| `setup`, `build jar`, `build modules`, `build all` | prepare the machine ([1.6](#16-the-settings-file-and-drishtipy-setup)); build the server jar into `<drishti>/lib`, the module packages into `<drishti>/modules`, or both ([section 4](#4-get-the-release)) |

`--settings FILES` goes **before** the command (`python3 tools/drishti.py --settings <settings folder>/dev.ini start all --demo`):
absolute paths, comma-separated, the right-most winning; the server is given them as `-Ddrishti.settings.file`, the console reads their
`console.` keys and the keys it shares with the server (`drishti.home`, `drishti.data.dir`, `drishti.distribution`, and the server's address,
`console.backend.url`, else `http://127.0.0.1:<server.port>` when a file moves the server's port). `--profile NAME` (also before the
command) adds the install's `config/profiles/<NAME>.ini` after them ([1.6](#16-the-settings-file-and-drishtipy-setup)). Background processes run in their own process group, so closing the terminal does not stop them.

**`start server` options**

| Option | Default | Meaning |
|---|---|---|
| `--port N` | `DRISHTI_PORT`, else `server.port` of the settings files (a profile's), else `18480` | the server's port |
| `--heap SIZE` | `drishti.launch.heap` of the settings files (`4g` in the demo profile), else `2g` | the heap limit (`-Xmx`) |
| `--jar FILE` | the newest `drishti-server-*-exec.jar` in `<drishti>/lib` | a server jar for a one-off run |
| `--java-home DIR` | `DRISHTI_JAVA_HOME`, `JAVA_HOME`, `java` on the `PATH` | the JDK (Java 25; refused when older) |
| `--home DIR` | `DRISHTI_HOME`, else `drishti.home` of the settings file, else the folder `tools/drishti.py` is in | the install folder; `--home` naming another install's folder is refused; a settings file or `DRISHTI_HOME` naming one is a WARNING and not used |
| `--packs LIST` | `drishti.packs.enabled` of the settings files, else `DRISHTI_PACKS`, else the packs of the modules that are on | the packs to load (it beats a profile's list) |
| `--data-dir DIR` | `DRISHTI_DATA_DIR`, else the settings files' `drishti.data.dir`, else `<drishti>/data` | the data folder; the pid, log and temporary files go under it, and the server is given it as `-Ddrishti.data.dir`, so the two always agree |
| `--env-file FILE` | none | `KEY=VALUE` lines put into the server's environment: the secrets stay off the command line, and their values are never printed |
| `--demo` | off | the demo profile, `config/profiles/demo.ini`, the same file **Drishti: run server (demo)** names: the offline demo on the lake of [section 6](#6-build-the-demo-lake) (the packs of every module that is on plus us-equities, gleif and funds, samples off, offline, sign-in on, the data inbox on, a 4 GB heap), with **development secrets and the `drishti-dev-admin` account: not for production**; a secret you set yourself wins |
| `--lake-root DIR` | the lake files' own roots | the Delta lake root (`DRISHTI_DELTA_ROOT`) |
| `--iceberg`, `--iceberg-root DIR` | off, `<data folder>/iceberg` | serve the stores from Iceberg tables, as settings only: the connectors folder (`DRISHTI_CONNECTORS_DIR`) is `config/connectors.examples/iceberg`, the bindings and placement files stay in `config/`, the warehouse is under the data folder; nothing is copied or written (connector files are read-only; a `DRISHTI_CONNECTORS_DIR` you set is kept) |
| `--distribution NAME` | `DRISHTI_DISTRIBUTION`, else Drishti All | `finance`, `public-sector`, `kernel`, `all`, or a file path ([7.7](#77-starting-a-white-labelled-instance)) |
| `--java-opt FLAG` | none | one more JVM flag (repeatable) |
| `--server-arg ARG` | none | one more server argument such as `--drishti.x=y` (repeatable) |
| `--workdir DIR` | `<drishti>` | the server's working folder |
| `--background` | off (the foreground; Ctrl+C stops it) | detach; the server writes its own rotated log |
| `--wait SECONDS` | `300` | how long to wait for the health answer |
| `--node NAME` | none (a single server) | **a cluster node**: its id; its pid, log and temporary folder are named after it, so several run on one machine |
| `--node-dir DIR` | `DRISHTI_NET_DIR`, else `<data>/nodes/<node>/net`, made with a `node.yaml` when missing | the node's Drishti\*net folder (`node.yaml`, `gossip.yaml`, `peers/`; [section 11.4](#114-configuration-per-node)) |
| `--node-data DIR` | `DRISHTI_NODE_DATA`, else the data folder | the node's own data folder (its identity database, saved members, inbox). Two servers never share one: a second node on the same folder is refused. Several nodes on one machine: one each, e.g. `data/nodes/<node>/data` |
| `--seed HOST:PORT` | `DRISHTI_NET_SEED` (comma-separated), else none | a member to join through (repeatable, or comma-separated); written to `<node-dir>/peers/` when not there yet |
| `--advertise IP` | `DRISHTI_ADVERTISE_HOST`, else this machine's real LAN address | the address the node advertises. Never `127.0.0.1`, `localhost` or `0.0.0.0`: they are refused |

**`start console` options**

| Option | Default | Meaning |
|---|---|---|
| `--server URLS` | `DRISHTI_SERVER`, else the settings files' `console.backend.url` (or `server.port`), else this machine's LAN address `:18480` (with a warning) | the server, or a cluster's **entry nodes**, comma-separated (`http://<ip>:18480,http://<ip2>:18480`): the console uses the first that answers and **learns the other members from the cluster**, failing over to them |
| `--port N` | `DRISHTI_CONSOLE_PORT`, else `console.server.port` of the settings files (the QA profile's 17580), else `17480` | the console's port |
| `--host IP` | `DRISHTI_CONSOLE_HOST`, else `console.server.host` of the settings files, else every interface | the address the console listens on (`127.0.0.1`: this machine only) |
| `--data-dir DIR` | as for the server | the data folder |
| `--env-file FILE` | none | `KEY=VALUE` lines (the token and session secrets, the same as the servers') |
| `--demo` | off | the demo profile's console keys (`[console.auth]`: sign-in on, plain-http cookies) with **development secrets: not for production** |
| `--distribution NAME`, `--name NAME` | the server's; none | the distribution this console shows; a name when several consoles run from one data folder ([7.7](#77-starting-a-white-labelled-instance)) |
| `--background`, `--wait SECONDS` | off, `90` | detach; how long to wait for `/healthz` |

**`stop`, `status`, `start all` and the cluster options**

| Command | Options |
|---|---|
| `stop server` | `--node NAME` (one node; without it the single server), `--all-nodes` (every server pid file of the data folder), `--data-dir DIR`, `--env-file FILE`, `--timeout SECONDS` (before the forced stop; `60`) |
| `stop console` | `--name NAME`, `--data-dir DIR`, `--env-file FILE`, `--timeout SECONDS` (`30`) |
| `status` | `--data-dir DIR` (repeatable), `--env-file FILE`, `--cluster FILE` (also the members each node sees and the console's servers) |
| `start all` | `--demo`, `--distribution NAME`, `--env-file FILE`, `--data-dir DIR`, `--server-port N`, `--console-port N`, `--heap SIZE`, `--java-home DIR` |
| `stop all` | `--data-dir DIR`, `--env-file FILE`, `--all-nodes` |
| `start cluster`, `stop cluster` | `--cluster FILE`, `--data-dir DIR`, `--host IP`, `--port NODE=PORT` (repeatable), `--console-port [NAME=]PORT`, then node names (`console` for the console); `--settings` before the command: every node starts with it. Host and ports: command line > environment (`DRISHTI_STACK_HOST`, `DRISHTI_STACK_PORT_<NODE>`, `DRISHTI_STACK_CONSOLE_PORT`) > `stack.yaml` > default ([CLUSTER_GUIDE.md](guides/CLUSTER_GUIDE.md)) |

**The environment they read:** the variables of [1.5](#15-environment-variables) (`DRISHTI_HOME`, `DRISHTI_DATA_DIR`,
`DRISHTI_MODULES_HOME`, `DRISHTI_JAVA_HOME`, `JAVA_HOME`, `DRISHTI_PORT`, `DRISHTI_CONSOLE_PORT`, `DRISHTI_PACKS`, `DRISHTI_SERVER`,
`DRISHTI_PYTHON`) and the secrets `DRISHTI_TOKEN_SECRET`, `DRISHTI_SESSION_SECRET`, `DRISHTI_NET_SECRET` (a cluster node). They set for
the processes: `DRISHTI_HOME`, `DRISHTI_MODULES_HOME`, `DRISHTI_DATA_DIR`, `DRISHTI_TMP_DIR`, `DRISHTI_PORT`, and for a node
`DRISHTI_NET_DIR` and `DRISHTI_ADVERTISE_HOST` (which the `node.yaml` they make names: `advertise-url:
http://${DRISHTI_ADVERTISE_HOST}:${DRISHTI_PORT}`); for the console `DRISHTI_SERVERS` and `DRISHTI_SERVER`. Every other
setting of [CONFIGURATION.md](admin/CONFIGURATION.md) goes in the environment or the `--env-file`.

**Where the files go** (`<data>` is the data folder):

| File | Single server | Node `<node>` | Console |
|---|---|---|---|
| process id (first line; then `port=`, `url=`, `health=`, `data=`) | `<data>/run/server.pid` | `<data>/run/server-<node>.pid` | `<data>/run/console.pid` (`console-<name>.pid`) |
| log (`--background`; the server rotates it, 100 MB a file) | `<data>/logs/server.log` | `<data>/logs/server-<node>.log` | `<data>/logs/console.log` |
| standard output (the JVM's own lines, a crash) | `<data>/logs/server.out` | `<data>/logs/server-<node>.out` | in `console.log` |
| temporary folder | `<data>/tmp/server` | `<data>/tmp/server-<node>` | `<data>/tmp/console` |
| heap dump, GC log | `<data>/dumps/server`, `<data>/logs/gc-server-<pid>.log` | `<data>/dumps/<node>`, `<data>/logs/gc-server-<node>-<pid>.log` | |

**Exit codes:** `0` up (or stopped, or not running); `1` failed to start (or `status`: one is not running or not answering); `2` a wrong
option; `3` already running, the port is in use, or a node's data folder is taken.

### 7.2 One server and a console

Started bare (no `--settings`), the console reads `<settings folder>/dev.ini` and uses the demo development secrets (the demo's `drishti-dev-admin` account); never on a shared machine.

The quickest start, on one machine, with the demo's settings and its development secrets (for a QA machine; anyone else uses an
env-file, 7.4):

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py --settings <settings folder>/dev.ini start all --demo     # the server, then the console, both in the background
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini start all --demo
```

`--settings` is optional: without it the data folder is `DRISHTI_DATA_DIR` or `<drishti>/data`. With it, the server reads the folders the
file names and its pid, log and temporary files go under the file's `drishti.data.dir`, the same folder `lake demo --settings` built the
lake in.

The same in two terminals, in the foreground (Ctrl+C stops each):

```bash
python3 tools/drishti.py start server --demo                                   # terminal 1
python3 tools/drishti.py start console --demo --server http://<host>:18480     # terminal 2
```

**You should see** (the warning names the development secrets in use):

```text
Drishti server: drishti-server-<version>-exec.jar on Java 25, port 18480, heap 4g, packs core,market_data,…, data <drishti>/data
  home     <drishti>  (the folder holding tools/drishti.py)
  data     <drishti>/data  (drishti.data.dir in the settings file)
  modules  <drishti>/modules  (<home>/modules)
  java     /usr/lib/jvm/java-25-openjdk-amd64/bin/java  (JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64)
warning: DEVELOPMENT secrets in use (NOT FOR PRODUCTION): DRISHTI_SEED_PASSWORD DRISHTI_TOKEN_SECRET DRISHTI_SESSION_SECRET. Put your own in an --env-file for anything shared.
server: started (pid 1974114); log <drishti>/data/logs/server.log; waiting up to 300 s for http://127.0.0.1:18480/actuator/health
server: up on http://192.168.2.77:18480
Drishti console on port 17480, given http://192.168.2.77:18480 (using http://192.168.2.77:18480 first), data <drishti>/data
console: started (pid 1975138); log <drishti>/data/logs/console.log; waiting up to 90 s for http://127.0.0.1:17480/healthz
console: up on http://192.168.2.77:17480
```

Open the console's address (the last line) in a browser and sign in as `drishti-dev-admin` (password `drishti-dev-admin123`). In the
server's log, within a minute:

```text
INFO  … DrishtiApplication : Starting DrishtiApplication v<version> using Java 25.0.5.1 …
INFO  … IdentityDatabase  : identity database ready: jdbc:sqlite:<drishti>/data/identity/drishti.db …
WARN  … UserService       : Created development admin 'drishti-dev-admin' with the default password. Change it before any shared use.
INFO  … DrishtiApplication : Started DrishtiApplication in 14.108 seconds (process running for 14.888)
```

### 7.3 In the background: status and stop

```bash
python3 tools/drishti.py start server --env-file /etc/drishti/drishti.env --heap 8g --background
python3 tools/drishti.py start console --env-file /etc/drishti/drishti.env --server http://<host>:18480 --background
python3 tools/drishti.py status
python3 tools/drishti.py stop console
python3 tools/drishti.py stop server
```

On Windows the same with `py -3.13 tools\drishti.py` and the env-file `C:\drishti-secrets\drishti.env`. **You should see** from `status`, then
from the stops:

```text
home     $DRISHTI_HOME  (the folder holding tools/drishti.py)
data     $DRISHTI_HOME/data  (<home>/data)
modules  $DRISHTI_HOME/modules  (<home>/modules)
java     /usr/lib/jvm/java-25-openjdk-amd64/bin/java  (JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64)

process                     pid  state      port   health     distribution     address
server                  1974114  running    18480  UP         all              http://192.168.2.77:18480
console                 1975138  running    17480  UP         from-server      http://192.168.2.77:17480
console: stopped (pid 1975138)
server: stopped (pid 1974114)
```

A server or console of this install started from an IDE (or by hand) has no pid file; `status` still lists it, found by its command line,
as `server (elsewhere)` or `console (elsewhere)` with its port and health, and says to stop it where it was started. `build` refuses in
one line while such a server runs (*stop the server first: pid … on port …*): the build replaces the jar and the packages it runs.

A start of something already running says so and exits `3`; a stop of something not running says so and exits `0`; a pid file whose
process is gone (after a reboot, a crash) is a **stale pid**: `status` shows it, and the next stop or start removes it and says so.
Each pid file (mode 600) holds the stop key the launcher made for that process (`stop=`); a process started by an older launcher has
none: on Linux and macOS it gets SIGTERM, on Windows (where a background process has no window or console to signal) it is forced at once.

### 7.4 The secrets in an env-file

Put the secrets in a file only the service account can read, and give it to every command with `--env-file`: the values never appear on
the command line, in `ps`, or in the commands' output. The demo's settings are not repeated here: `--demo` (the demo profile,
`config/profiles/demo.ini`) gives them; on a server of your own put settings in your settings file ([5.1](#51-the-settings-file)).

```bash
# /etc/drishti/drishti.env (Windows: C:\drishti-secrets\drishti.env); chmod 600; never under config/ or in git
DRISHTI_TOKEN_SECRET=<32+ random bytes>                                # the same value on every server and the console
DRISHTI_SESSION_SECRET=<32+ random bytes>
DRISHTI_NET_SECRET=<32+ random bytes>                                  # a cluster only: the cluster key, the same on every node
DRISHTI_SERVER=http://<host>:18480                                 # the console's server (instead of --server)
```

Blank lines and `#` comments are allowed, as is a leading `export`; one pair of quotes around a value is removed. Make each secret with
`python3 -c "import secrets; print(secrets.token_hex(32))"` (Windows `py -3.13 -c …`), the same on every operating system.

### 7.5 Without the commands

Under a service manager (section 8), or to see exactly what runs: `start server` starts `java -Djava.io.tmpdir=<data>/tmp/server -Xmx… -XX:MaxDirectMemorySize=256m --add-opens=java.base/java.nio=ALL-UNNAMED -XX:TrimNativeHeapInterval=60000 -Djdk.nio.maxCachedBufferSize=262144 -XX:NativeMemoryTracking=summary -XX:+HeapDumpOnOutOfMemoryError … -Ddrishti.data.dir=<data> [-Ddrishti.settings.file=<files>] -jar <drishti>/lib/drishti-server-<version>-exec.jar --server.port=<port>`. The `--add-opens=java.base/java.nio=ALL-UNNAMED` flag lets the hot memory map its files for zero-copy reads; without it the server still runs, reads cold, and its health shows DEGRADED with that reason. Add it to any JVM options you write by hand.

**Hot memory.** Resident, mapped and cold dates, the Java flags and the live boards that follow a rebuilt date are in [OPERATIONS_GUIDE.md section 7.7](guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates).
with the environment above (`DRISHTI_HOME`, `DRISHTI_MODULES_HOME` among it), and `start console` runs `<drishti.python> drishti-console/run_drishti_web.py --server.port=<port>` with
`DRISHTI_SERVERS`. The first lines each command prints say which jar, Java, port, packs and folders it used.

| Port | Who calls it | Change with |
|---|---|---|
| 18480 (server) | the console, `drishti.py`, other servers of a cluster | `--port` on `start server` (`DRISHTI_PORT`) |
| 17480 (console) | people's browsers | `--port` on `start console` (`DRISHTI_CONSOLE_PORT`) |
| gossip (cluster only) | other servers | `gossip-port` in the node's `node.yaml` ([section 11.2](#112-network-and-ports)) |

**Folders and the settings file.** The server never takes a folder from the directory it starts in: the install folder
(`DRISHTI_HOME`), the data folder (`DRISHTI_DATA_DIR`) and the modules (`DRISHTI_MODULES_HOME`) are named outright (`drishti.py start`,
the images and the systemd unit do), and every other folder sits under them. Started by hand, set at least `DRISHTI_HOME` and
`DRISHTI_DATA_DIR` (and `DRISHTI_MODULES_HOME`, else `<home>/modules`); the server prints a `resolved paths:` block and stops with one
clear message when a folder it needs is missing. The same settings live best in the settings file ([5.1](#51-the-settings-file)):
`python3 tools/drishti.py --settings /srv/drishti/drishti.ini start server` (or `-Ddrishti.settings.file=/srv/drishti/drishti.ini` on the
`java` line) ([CONFIGURATION.md › Launch roots](admin/CONFIGURATION.md#launch-roots), [› The settings file](admin/CONFIGURATION.md#the-settings-file--ddrishtisettingsfile)).

**TLS.** Put both behind the company's reverse proxy (or the servers' own TLS) before anyone else uses them, and leave
`DRISHTI_SECURE_COOKIE` on: [OPERATIONS_GUIDE.md › TLS and the reverse proxy](guides/OPERATIONS_GUIDE.md#113-tls-and-the-reverse-proxy).
When the proxy serves the console under a path (`https://intranet.example/drishti/`), start the console with `DRISHTI_CONSOLE_BASE_PATH=/drishti`
([CONFIGURATION.md › The console's URL sub-path](admin/CONFIGURATION.md#the-consoles-url-sub-path-serverbase_path)); verify that
`https://intranet.example/drishti/login` opens and that its links stay under `/drishti/`.

**A cluster** (several servers acting as one) is started node by node with `start server --node`: the worked examples, three nodes on one
machine and on three machines, are in [section 11.6](#116-start-order-and-joining).

### 7.6 When a command stops with an error

| The command says | Do this |
|---|---|
| `port 18480 is in use by another process` (exit 3) | another copy runs: `drishti.py status` (is it ours?), then `drishti.py stop server`; something else on the port: pick another with `--port` |
| `no Java found` or `Drishti runs on Java 25; the java from … is Java …` | install Temurin JDK 25 and set `DRISHTI_JAVA_HOME` (it comes before `JAVA_HOME` and the `PATH`), or pass `--java-home`; on macOS `/usr/libexec/java_home -V` lists the JDKs |
| `no server jar in <drishti>/lib` | `python3 tools/drishti.py build jar` (Maven builds the jar and installs it there), or pass `--jar` |
| `the modules beside the jar are not current` (a module named, with the command) | `python3 tools/drishti.py build modules <id>` (or `build all` after a new jar): a package is older than its module folder, missing, or stamped for another jar |
| `DRISHTI_HOME is …, but these tools come from …` | `DRISHTI_HOME` (or `drishti.home` in the settings file) names another install: run that install's own `tools/drishti.py`, or unset it |
| `already running (pid …)` (exit 3) | it is: `status` shows it; stop it first to restart |
| `stale … removed (pid … is not running)` | nothing to do: the process had ended (a reboot, a crash); see its log for why |
| the console's `no server answers yet at …` | the server is not up yet (the console keeps trying), or `--server` names the wrong address: `curl http://<host>:18480/actuator/health` |
| `--advertise 127.0.0.1 is a loopback or wildcard address` | give the machine's real address; the default is the default route's interface. A machine with several interfaces (VPN, Docker): `--advertise <the LAN one>` |
| `a cluster node needs the cluster key DRISHTI_NET_SECRET` | put it (32+ bytes, the same on every node) in the `--env-file` |
| `… already uses the data folder …: give this node its own with --node-data` | two nodes on one machine: `--node-data <data>/nodes/<node>/data` for each |
| Windows: `'python' is not recognized` | use `py` (python.org's launcher), or tick *Add python.exe to PATH* when installing Python |

### 7.7 Starting a white-labelled instance

One build, several products: a distribution (`config/distributions/drishti.<name>.yaml`,
[KERNEL_AND_MODULES.md](architecture/KERNEL_AND_MODULES.md)) decides the name, theme, modules, lenses, Home and Help. Without one you get
Drishti All, exactly as in 7.2. What a distribution leaves out does not exist in it: Drishti Public Sector has no market-data command, because
it does not carry that module. The distributions that ship are `drishti.all`, `drishti.finance`, `drishti.kernel` and `drishti.public-sector`.

**Drishti Finance, one machine:**

```bash
cd <drishti>
python3 tools/drishti.py start all --demo --distribution finance          # Windows: py -3.13 tools\drishti.py start all --demo --distribution finance
```

**You should see** the same lines as in 7.2, then, at `http://<host>:17480`: **Drishti Finance** on the light theme, Help titled **Drishti Finance Help**;
`ECON CAN <GO>` (external data) and `CRV <GO>` (market data) work. `python3 tools/drishti.py status`:

```text
process                     pid  state      port   health     distribution     address
server                  2031144  running    18480  UP         finance          http://192.168.2.77:18480
console                 2031702  running    17480  UP         finance          http://192.168.2.77:17480
```

**Drishti Public Sector.** `--distribution public-sector`. **You should see** **Drishti Public Sector** on the light theme with the `external_data` and `news_and_events` modules and no market data.

**Two distributions over one cluster.** In the stack file, a `consoles:` list beside the nodes:

```yaml
consoles:
  - { name: all,     port: 17480, distribution: all }
  - { name: finance, port: 17481, distribution: finance }
```

then `python3 tools/drishti.py start cluster --cluster deploy/stack/stack.yaml`. **You should see** each node start, then
`console-all: up on http://<host>:17480` and `console-finance: up on http://<host>:17481`; `python3 tools/drishti.py status --cluster
deploy/stack/stack.yaml` lists `console-all … all` and `console-finance … finance`. The nodes run Drishti All; each console shows its
own distribution. Without a stack file, start a second console by hand: `python3 tools/drishti.py start console --server
http://<host>:18480 --port 17481 --distribution finance --name finance --background`, and stop it with `python3 tools/drishti.py stop
console --name finance`.

**Drishti All (the default).** No argument, or `--distribution all`. **You should see** exactly 7.2: **Drishti** on the terminal theme,
every menu, Help titled **Help**, the lens switch offering the lenses of the modules that are on; `status` shows `all` for the server and `from-server` for the console (it takes the server's).

**By setting instead of an argument.** `DRISHTI_DISTRIBUTION=finance` in the environment or the env-file (both programs read it), or a
path to a site's own file (`DRISHTI_DISTRIBUTION=/etc/drishti/acme.yaml`; Windows `C:\drishti\acme.yaml`). On the server it is the
setting `drishti.distribution` (`--drishti.distribution=finance` as a server argument); on the console the setting `distribution`
(`--distribution=finance` as a console argument). A console given its own keeps it whatever the server runs.

**From the IDEs:** [IDE_GUIDE.md › A distribution](guides/IDE_GUIDE.md#34-a-distribution-finance) (**Two consoles against one server**, All on 17480 and Finance on 17481).
**You should see** Drishti All at `http://localhost:17480` and
Drishti Finance at `http://127.0.0.1:17481`, each with its own top bar, theme and Help. Open the second by another host name (or in
another browser profile): browsers share sign-in cookies across the ports of one host.

**Verify.** Admin → Health, the Distribution line: the console's and the server's distribution and each module *loaded*. Admin → White
label: every distribution side by side, the running one first.

### 7.8 From IntelliJ IDEA, PyCharm or VS Code

The repository carries run configurations for IntelliJ IDEA (the Maven builds and the servers, Java only) and PyCharm (the consoles, the distributions' consoles included, the data preparation and the tools). VS Code has the same actions in a workspace file ([IDE_GUIDE.md section 10](guides/IDE_GUIDE.md#10-visual-studio-code)). Everything about the IDE launchers, from opening the projects to building, running and debugging, is in one place: [IDE_GUIDE.md: IntelliJ IDEA and PyCharm](guides/IDE_GUIDE.md). The order is the same as here: **Drishti: build all**, **Drishti: build demo lakes**, **Drishti: run server (demo)**, **Drishti: run console**, then `http://localhost:17480`. IntelliJ's server launchers run the jar the build put in `lib/` (as `start server` does), never IntelliJ's compiled classes, which the modules are not stamped for; a fresh start with a check after every step: [IDE_GUIDE.md › A fresh start](guides/IDE_GUIDE.md#8-a-fresh-start-step-by-step-and-how-to-check-each-step).

The same four steps from a terminal:

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py build all
python3 tools/drishti.py --settings <settings folder>/dev.ini lake demo --engine java
python3 tools/drishti.py --settings <settings folder>/dev.ini start all --demo
python3 tools/drishti.py status
```

```powershell
cd <drishti>
py -3.13 tools\drishti.py build all
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake demo --engine java
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini start all --demo
py -3.13 tools\drishti.py status
```

## 8. Run them as services

**Linux (systemd).** Two units ship, `deploy/systemd/prod/drishti-server.service` and `deploy/systemd/prod/drishti-console.service`, for the one
production layout: the release under `/opt/drishti/releases/<version>` (the unit runs `lib/drishti-server-*-exec.jar` through the `current` link, so an
upgrade swaps one link), the user `drishti`, the site's files and settings in `/etc/drishti`, the data in `/srv/drishti/data`, and the server's own drain
on every stop (`drishti.node.drain.on-stop`). The units, the settings file and the environment files are printed in
[OPERATIONS_GUIDE.md › Production deployment (Linux)](guides/OPERATIONS_GUIDE.md#6-run-as-services-systemd).

Copy the units into `/etc/systemd/system/` and enable both services as [OPERATIONS_GUIDE.md › Running as services](guides/OPERATIONS_GUIDE.md#53-running-as-services-systemd) shows.

**Windows (a scheduled task, no service wrapper `.exe`).** One task per process, run at start-up as the service account, whether or
not anyone is signed in. The task runs `start server` in the foreground (so the task's state is the process's), with the secrets and
settings in an env-file only the service account can read ([7.4](#74-the-secrets-in-an-env-file)): `DRISHTI_JAVA_HOME=C:\jdk-25`,
`DRISHTI_TOKEN_SECRET=…`, `DRISHTI_SECURITY_ENABLED=true`, `DRISHTI_DEMO_ENABLED=false`.

```powershell
$py      = 'C:\Program Files\Python313\python.exe'                # the Python installed for all users
$action  = New-ScheduledTaskAction -Execute $py -WorkingDirectory C:\drishti -Argument 'C:\drishti\tools\drishti.py start server --heap 4g --env-file C:\drishti-secrets\drishti.env'
$trigger = New-ScheduledTaskTrigger -AtStartup
$settings = New-ScheduledTaskSettingsSet -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero)
Register-ScheduledTask -TaskName 'Drishti server' -Action $action -Trigger $trigger -Settings $settings -User 'DOMAIN\svc-drishti' -Password '<its password>'
Start-ScheduledTask -TaskName 'Drishti server'
```

Do the same for the console with `tools\drishti.py start console --env-file …`. Before stopping the task of a cluster node, drain it:
**Admin → Cluster → Drain for a stop**, or the drain call of [11.7](#117-verify-the-cluster-step-by-step) (PowerShell's
`Invoke-RestMethod -Method Post -Uri http://<host>:18480/api/v1/admin/node/drain -Headers @{Authorization="Bearer $token"} -ContentType application/json -Body '{"on": true}'`),
then wait for `safeToStop` ([CLUSTER_GUIDE.md › Drain before a stop](guides/CLUSTER_GUIDE.md#81-drain-before-a-stop)). Nothing beyond
Python and Java is installed.

**macOS (launchd).** One agent (or daemon, under `/Library/LaunchDaemons`) per process:

```xml
<!-- ~/Library/LaunchAgents/com.example.drishti-server.plist -->
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>com.example.drishti-server</string>
  <key>WorkingDirectory</key><string><install folder></string>
  <key>ProgramArguments</key><array>
    <string>/opt/homebrew/opt/openjdk@25/bin/java</string><string>-Djava.io.tmpdir=<install folder>/data/tmp/server</string>
    <string>-Xmx4g</string><string>-jar</string><string><install folder>/lib/drishti-server-<version>-exec.jar</string>
  </array>
  <key>EnvironmentVariables</key><dict>
    <key>DRISHTI_HOME</key><string><install folder></string>
    <key>DRISHTI_DATA_DIR</key><string><install folder>/data</string>
    <key>DRISHTI_MODULES_HOME</key><string><install folder>/modules</string>
    <key>DRISHTI_SECURITY_ENABLED</key><string>true</string>
    <key>DRISHTI_TOKEN_SECRET</key><string>…</string>
  </dict>
  <key>RunAtLoad</key><true/><key>KeepAlive</key><true/>
  <key>StandardOutPath</key><string><install folder>/data/logs/server.out</string>
  <key>StandardErrorPath</key><string><install folder>/data/logs/server.out</string>
</dict></plist>
```

```bash
mkdir -p <install folder>/data/logs <install folder>/data/tmp/server
launchctl load ~/Library/LaunchAgents/com.example.drishti-server.plist
launchctl list | grep drishti                                    # a process id in the first column
```

The console's plist runs `/usr/local/bin/python3.13 <install folder>/drishti-console/run_drishti_web.py` (the Python `setup` wrote as `drishti.python`) the same way. Docker and Kubernetes:
[OPERATIONS_GUIDE.md › Docker Compose](guides/OPERATIONS_GUIDE.md#54-docker-compose).

## 9. Verify, step by step

Do these in order after every installation and upgrade. Each says what to do and what you should see; the [QA checklist](#10-the-qa-checklist)
lists the same with a box to tick. For the command-line steps make a token once (step 9.3) and keep it in a file only you can read:

```bash
export DRISHTI_SERVER=http://<host>:18480
export DRISHTI_TOKEN_FILE=<token file>                          # Windows: $env:DRISHTI_TOKEN_FILE = "<token folder>\drishti-token"
```

### 9.1 Health

**From the command line**: `python3 tools/drishti.py status` (Windows `py -3.13 tools\drishti.py status`) shows every process this machine
started, its health answer and its address (exit 0 when all answer); each health address is open even with sign-in on:

```text
$ python3 tools/drishti.py status
…
process                     pid  state      port   health     distribution     address
server                  1974114  running    18480  UP         all              http://192.168.2.77:18480
console                 1975138  running    17480  UP         from-server      http://192.168.2.77:17480
$ curl -s http://<host>:18480/actuator/health
{"status":"UP","groups":["liveness","readiness"]}
$ curl -s http://<host>:17480/readyz
{"status":"UP","server":"reachable"}
```

On Windows: `Invoke-RestMethod http://<host>:18480/actuator/health`.

**In the UI**, after signing in (9.3): **Admin → Health**: every line green or grey (disabled or not used), the server's version
(`python3 tools/version.py`), the lake connectors `UP`, the temporary folder under `data`. On the offline demo the overall state can read `DEGRADED` (yellow in `doctor`): the live feeds are switched off by the profile (grey, *disabled*); none of it affects the data of this guide.

![Admin → Health: the server, its connectors, the lake, memory and disk](img/deploy/04-admin-health.jpg)

### 9.2 The modules

**From the command line** (a token, 9.3):

```text
$ curl -s -H "Authorization: Bearer $(cat <token file>)" http://<host>:18480/api/v1/modules
{"modules":[{"id":"core",…}, {"id":"reference_data",…}, {"id":"market_data",…},
            {"id":"external_data",…}, {"id":"news_and_events",…}],
 "off":[],
 "lenses":[{"id":"world","title":"World","modules":["external_data"],"functions":["ECON","MACRO",…],…},
           {"id":"markets",…}, {"id":"publicsector",…}],
 "functions":{"off":[…]}}
```

**You should see** the modules loaded (core, market_data, reference_data, external_data, news_and_events),
`off` empty, and the lenses this person may open; `mine` lists the modules of the caller's own Drishti (the ones the person is entitled to and has active, [USER_GUIDE.md](guides/USER_GUIDE.md)). `GET /api/v1/admin/modules` (administrators) adds each module's switch, licence and whether a restart is
needed ([OPERATIONS_GUIDE.md › Engines, modules and editions](guides/OPERATIONS_GUIDE.md#65-engines-modules-and-editions)).

### 9.3 Sign in, and a token for the command line

**In the UI.** Open `http://<host>:17480`: the sign-in page. The first start made the administrator of `DRISHTI_SEED_USERNAME`
(`drishti-dev-admin`, password `drishti-dev-admin123` unless you set others): sign in, then change the password under your name →
**My account** before anyone else uses the machine.

![The sign-in page](img/deploy/01-sign-in.jpg)

Then your name → **My account** → **API tokens** → a name, 30 days, no scope (read only) → **Create**; copy the secret (`drk_…`, shown
once) into `<token file>`.

**From the command line:**

```text
$ python3 tools/drishti.py doctor --server http://<host>:18480 --token-file <token file>
GREEN  java                    …/bin/java: Java 25.0
GREEN  server jar              <drishti>/lib/drishti-server-<version>-exec.jar (version <version>)
GREEN  python                  /usr/bin/python3.13: Python 3.13.15
…
GREEN  server                  http://<host>:18480: version <version>, java 25.0.5.1, status UP
GREEN  token                   accepted; this token '…' acts as drishti-dev-admin: scopes read
doctor: 0 red, 0 yellow
```

### 9.4 The Home of each lens

**In the UI.** Home (the logo, top left) → **Switch to Drishti World**: the world Home (economies, markets, news). **Leave Drishti World** returns to the full product. The Market lens (`Drishti Market`) is opened the same way.

![Home through the World lens](img/deploy/03-home-world.jpg)

**In YAML** the Home of a lens is its file's `home:` block (`modules/market_data/lenses/market.yaml`, `config/lenses/external_data/world.yaml`).

### 9.5 The demo lake is loaded

**In the UI.** **Admin → Lakes**: the `demo` lake with its tables, each with rows, files, size and its first and last business date;
the other lakes listed empty.

![Admin → Lakes: the demo lake's tables with rows, size and dates](img/deploy/05-admin-lakes.jpg)

**From the command line:** `tools/drishti.py lake check` (section 6) prints the same lakes and says each connector names a known lake.

### 9.8 A BI report

**In the UI.** **BI → Catalogue → World economics**: the report's pages, its slicers live.

Details: [guides/rupaka/README.md](guides/rupaka/README.md).

### 9.9 The Elements gallery

**In the UI.** **Create → Elements gallery** (`http://<host>:17480/elements`): every component of the Drishti Elements libraries, live
(grid, charts, inputs, maps); each component's **Playground page** draws it over data you edit in a grid
([ELEMENTS.md section 8.4](https://github.com/drishti-platform/drishti-elements/blob/main/docs/DESIGN.md)). A component that does not draw here will not draw on a screen
either.

![The Elements gallery](img/deploy/12-elements-gallery.jpg)

### 9.10 The data inbox and the feeds

The demo uses only the demo lake: do not drop files into a real lake to test. Check that the inbox runs and what it would take.

**In the UI.** **Admin → Data loads → Inbox**: the inbox's folders under `data/dataload/` (in a fresh clone, each with a `README.md` the inbox ignores), this node as its owner, the next cycle, and
the files it has seen (none yet). **Admin → Data loads → Feeds**: the public-data feeds with their lake, schedule and licence.

![Admin → Data loads → Inbox](img/deploy/13-inbox.jpg)

![Admin → Data loads → Feeds](img/deploy/14-feeds.jpg)

**The `.ready` file** releases a dropped file, and may say how to load it. Empty is fine; its keys are `lake`, `pack`, `kind`,
`connector`, `table`, `business-date`, `mode` (`replace` or `append`), `key`, `sha256`, `rows`, `new-table`, `hold`, and `folders` for a tar
([DATA_LAKE_GUIDE.md › The .ready file, every key](guides/DATA_LAKE_GUIDE.md#4-the-ready-file-every-key)):

```yaml
# data/dataload/inbox/economy.2026-11-06.jsonl.gz.ready  (an example: not for the demo lake)
lake: worldlake
pack: world-economy
mode: replace
```

**From the command line:**

```text
$ python3 tools/drishti.py feed list
FEED                 LAKE           LOAD  SCHEDULE        LICENCE                             USE            DATASETS
central-banks        worldlake      java  weekdays 18:15  FRED API terms (the default series  attribution    central-bank, rate-series
funds                capitalmarket  java  daily 06:15     Public domain (U.S. Government wor  allowed        fund, fund-holder, index-funds
gdelt-events         newslake       java  daily 04:30     GDELT terms of use (free for any u  attribution    event-country
gleif                referencelake  java  daily 05:30     CC0 1.0 (attribution appreciated)   allowed        lei-entity, lei-relationship, lei-mapping
…
world-economy        worldlake      java  daily 06:45     World Bank CC BY 4.0; IMF terms (n  internal only  economy, macro-indicator, …
yahoo-prices (off)   capitalmarket  java  weekdays 22:30  Yahoo terms of service (personal u  internal only  price-history
$ python3 tools/drishti.py feed run gleif --dry-run
dry run: feed gleif (GLEIF legal entities, ownership and identifier mappings), business date 2026-11-08, window 2026-10-09..2026-11-08, datasets lei-entity, lei-relationship, lei-mapping -> lake referencelake by java
  dry run: gleif, sources golden, api, mapping
    golden (CC0 1.0 (attribution appreciated); committable): 3 request(s) or file(s), cache <drishti>/data/datafeeds/sources/cache/gleif
      https://goldencopy.gleif.org/api/v2/golden-copies/publishes/latest
      …
2026-11-08T07:23:11-05:00 feed dry-run exit=0 feed=gleif date=2026-11-08 files=0 rows=0 seconds=0.0
```

A dry run contacts nothing and writes nothing: it says what a run would fetch and load. On an offline machine stop there.

### 9.11 Modules off and on

Switch the market_data module off, restart, check that its pages are gone, then switch it back on.

**In YAML** (`config/modules/market_data.yaml`): `enabled: false`. **From the command line** instead:

```bash
curl -s -X POST -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' http://<host>:18480/api/v1/admin/modules \
  -d '{"module": "market_data", "enabled": false, "reason": "QA: market_data off"}'
```

Or for one run only: `DRISHTI_MODULES_MARKET_DATA_ENABLED=false` in the server's environment. Restart the server.

**You should see** `GET /api/v1/modules` list market_data under `off` with its reason; its commands (`CRV <GO>`) answering *not available to you: ask your
administrator (the module 'market_data' is not on here …)*; Home offering no Market lens; and the module's API answering `404 DRS-1025`, for example:

```text
{"type":"about:blank","title":"module off","status":404,"detail":"DRS-1025 the module 'market_data' is not on here: switched off (setting drishti.modules.market_data.enabled) …","code":"DRS-1025","module":"market_data"}
```

In a cluster switch a module on every node alike ([section 11.5](#115-secrets)).

Set `enabled: true` (or remove the variable), restart, and repeat 9.2: the module is loaded again and `CRV` answers.

**On a single server, with no restart.** A module is also taken out and put back while the server runs, in **Admin → Modules** (the Installed tab's *Remove*, the Available tab's *Add*) or
from the command line, as an administrator with a token (9.3); the reason is kept in the audit log:

```bash
python3 tools/drishti.py module status                                   # each module's state on every node
python3 tools/drishti.py module remove market_data --reason "QA: market_data out"
python3 tools/drishti.py module list --available                         # market_data is offered again
python3 tools/drishti.py module add market_data --reason "QA: market_data back" --entitle admins
```

**You should see** the module's pages and `CRV` gone after the remove (its routes answer `404 DRS-1025`) and back after the add, for administrators only until a role is granted
(`--entitle everyone`, or Admin → Modules → Access). A server that is one of a cluster refuses both with `409 DRS-1033` and changes nothing: on a cluster a module is a file in every node's
modules folder and the nodes restart one at a time ([CLUSTER_GUIDE.md section 1.10](guides/CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)). On a production installation a second
administrator approves the add or remove in the Approvals inbox first. Every rule: [ADMIN_GUIDE.md section 22.4](guides/ADMIN_GUIDE.md#224-adding-and-removing-a-module).

### 9.12 The phone layout

Open the console on a phone (or the browser's device toolbar at 390 px wide): Home and every view are one
column with no sideways scroll: the top bar wraps, controls and tiles stack, and the function keys become a scrolling row.

![Home on a phone](img/deploy/16-phone-home.jpg)

### 9.13 Logs and metrics

| What | Where |
|---|---|
| The server's log | its standard output (the terminal, `journalctl -u drishti-server`, the scheduled task's `data\logs\server.log`, launchd's `StandardOutPath`); `DRISHTI_LOG_FILE` adds a rolled file |
| The console's log | its standard output |
| Metrics | `GET http://<host>:18480/actuator/prometheus` with `Authorization: Bearer $DRISHTI_METRICS_TOKEN` (or an administrator's token); `deploy/prometheus/drishti-alerts.yaml` and `deploy/grafana/drishti-dashboard.json` |
| Who did what | **Admin → Audit** |
| The engines on this server | **Admin → Engines** |

```text
$ curl -s -H "Authorization: Bearer $(cat <token file>)" http://<host>:18480/actuator/prometheus | grep -c '^drishti_'
218
```

![Admin → Engines: each compute engine on or off on this server](img/deploy/18-engines.jpg)

Every endpoint and alert: [OPERATIONS_GUIDE.md › Monitoring and health](guides/OPERATIONS_GUIDE.md#13-monitoring-and-health), the logs:
[› Logs](guides/OPERATIONS_GUIDE.md#139-logs).

### 9.14 Delete a date from a lake

To take a business date out of one table (a date loaded by mistake, or to test how the server reacts), use `lake delete`. Use a date your lake
holds (`lake status --lake demo` lists them) and the kind of the table (here `<kind>`, for example `economy`).

**1 · See what it would delete** (nothing changes):

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini lake delete --lake demo --kind <kind> --date <date> --dry-run
```

```powershell
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake delete --lake demo --kind <kind> --date <date> --dry-run
```

It prints `would delete <table> <date>: <n> rows` and how many business dates the table would keep. A date the table does not hold is
refused, nothing deleted, and the message lists the dates it does hold.

**2 · Delete it and tell the running server.** The token needs the `loads:write` scope (your name → **My account** → **API tokens** →
scope `loads:write`); the command asks you to type the table's name unless you give `--yes`:

```bash
python3 tools/drishti.py --settings <settings folder>/dev.ini lake delete --lake demo --kind <kind> --date <date> --server http://<host>:18480 --token-file <token file>
```

```powershell
py -3.13 tools\drishti.py --settings <settings folder>\dev.ini lake delete --lake demo --kind <kind> --date <date> --server http://<host>:18480 --token-file <token file>
```

It prints `deleted <table> <date>: <n> rows`, the table's commit (the files stay for time travel until the table's vacuum), and
`signal <date>: sent: the server dropped the date`.

**3 · How the running server reacts.** The signal (status `deleted`) drops the date from what the server reads at once. A page asked for the deleted
date shows the earlier date with a notice, never the deleted rows. **Admin → Data loads** lists the signal as deleted from the lake with its row
count; **Admin → Audit** has `data-load-deleted`. With `--no-signal` (or no token) the server reaches the same state by itself a few seconds later
(the connector's next refresh; at most the version check, 30 s).

**4 · Bring it back.** Load the date again, with its signal: in the demo lake, `lake demo --only <pack>/<kind>` (that table rebuilt from the test
data; the server told as in section 6); your own file through `lake build … --signal http://<host>:18480` or the data inbox
([DATA_LAKE_GUIDE.md](guides/DATA_LAKE_GUIDE.md)). The date answers again at once. `lake undo` cannot bring back a deleted date (it works on
the rows of one load, and those rows are gone).

More: [DATA_LAKE_GUIDE.md section 5.8](guides/DATA_LAKE_GUIDE.md#58-delete-business-dates),
[CLI_REFERENCE.md section 7.15](guides/CLI_REFERENCE.md#715-lake-delete-whole-business-dates-out-of-a-table).

### 9.15 GenUI: boards and Ask (optional)

GenUI is off as shipped. A deployer who wants it, and a tester who proves it, does the following (the whole of it, with the model and the limits: [GENUI_GUIDE.md](guides/GENUI_GUIDE.md)).

**1 · Switch it on** (every node; both are read at start): `drishti.genui.enabled: true` (`DRISHTI_GENUI_ENABLED=true`) turns on the fragment catalogue, the tables, the check and the boards; Ask also needs `drishti.ai.enabled: true`
(`DRISHTI_AI_ENABLED=true`) and a model, the provider file in `config/ai/` (copy `ask_model.yaml.example` to `ask_model.yaml`; its key is `${ASK_LLM_API_KEY}` from the environment, never a literal). Restart the server (and the console).

**2 · A token for it.** In the console, **My account → API tokens**: scopes `read` and `genui:use` (a token without `genui:use` gets `404` on every board route). An agent outside Drishti is given the token as configuration, **never in source**: the plugin's environment variable `RACHANA_GENUI_DRISHTI_TOKEN`, from your secret store.

**3 · Check.**

```bash
B=http://<host>:18480/api/v1; TOKEN=$(cat <token file>)       # a token with the scopes of step 2
curl -s -o /dev/null -w '%{http_code}\n' $B/genui/boards -H "Authorization: Bearer $TOKEN"    # 200 on (with genui:use); 404 off, or a token without genui:use
curl -s $B/genui/ask -H "Authorization: Bearer $TOKEN"                                          # {"available":true,"max_question":400}; 404 without a usable model
```

**You should see** `200` (the same call with the read token of 9.3 is `404`); with GenUI on and no model, the second answers `404` and the console's command line offers no `ask` row. With both on, **Views → My boards** exists in the console, and `ask <question>` in the command
line opens a generated board in place of the page (the question is sent only when you press Enter or **Ask**). A board's **Save as Sutra** only proposes: four eyes decide in Approvals.

### 9.16 Compute and kept builds (optional)

Two lines of **Admin → Health** prove the compute side, and each shows only where its part is on. A tester who runs a host with engines or Python packs checks them as the administrator of 9.3:

- **`engine-images`** (the engine host): the kept folder with its cap and bytes, the one build queue (running, waiting, the limit and what sets it) and one block per engine. After the first open of a large book it reads *running 1*; while another build holds the slot, a second open waits and the person is told `ENG-5025`, *waiting for a build slot*, with their place; the engine stays up. [OPERATIONS_GUIDE.md](guides/OPERATIONS_GUIDE.md) has the table of what to do.
- **`functions`** (the Python functions packs declare; `compute.enabled: true`): one row per pack, UP, or DEGRADED with one reason per function that is off. `python3 tools/drishti.py compute functions` (an administrator's token, 9.3) prints the same table; with compute off every row is UP, which is not a fault.

**You should see** the server `UP` and no line of these two red; a function switched off says why in its words and **Switch on again** (or `compute functions clear <ref> --reason <why>`) restores it.

## 10. The QA checklist

Tick one column per operating system tested. *Expected* is what section 9 shows.

| # | Check | Expected | Windows | Linux | macOS |
|---|---|---|---|---|---|
| 0 | The platform is built: tools, Rachana, Lake, Drishti Math, the API (drishti-api), Drishti AI and the platform engines installed from their tags, then `build all` | `lib/drishti-server-<version>-exec.jar`, the three engine JARs in `lib/engines` and the module packages; versions as in COMPATIBILITY.md | ☐ | ☐ | ☐ |
| 1 | `java -version`, Python 3.13, `doctor` | Java 25; `doctor: all clear` | ☐ | ☐ | ☐ |
| 2 | Windows only: nothing installed but Java and Python | no `.exe` copied; every command is `py -3.13 tools\drishti.py …`; the lake written by `--engine java` | ☐ | — | — |
| 2a | The settings file; an older install moved aside | `lake check` under your data folder; nothing left of 4.1's list | ☐ | ☐ | ☐ |
| 3 | `lake demo` | `Demo lake ready: … tables, … business days …` | ☐ | ☐ | ☐ |
| 3a | the loader's guards: `lake demo` loads again, a file dated in the future is refused | the future date refused before anything is written ([LOADER.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/guides/LOADER.md#rules-that-apply-to-every-load)) | ☐ | ☐ | ☐ |
| 4 | `lake check` | no error line | ☐ | ☐ | ☐ |
| 5 | Server start | `Started DrishtiApplication`, no `ERROR` line | ☐ | ☐ | ☐ |
| 6 | `/actuator/health`, console `/readyz` | `"status":"UP"`; `"server":"reachable"` | ☐ | ☐ | ☐ |
| 7 | `/api/v1/modules` | the modules loaded (core, market_data, reference_data, external_data, news_and_events); `off` empty | ☐ | ☐ | ☐ |
| 8 | Sign in, change the password, make a token | Home opens; `doctor --token-file` green | ☐ | ☐ | ☐ |
| 9 | Home through World and through Market | each lens's Home with its cards | ☐ | ☐ | ☐ |
| 10 | Admin → Lakes | the demo lake's tables with rows and dates | ☐ | ☐ | ☐ |
| 11d | Optional: GenUI on (9.15), a token with `read` and `genui:use` | `GET /genui/boards` `200` with the token, `404` with a read token; `GET /genui/ask` `404` without a model; **My boards** in the console; no token in any file under `config/` | ☐ | ☐ | ☐ |
| 13 | BI World economics | the report with live slicers | ☐ | ☐ | ☐ |
| 14 | Create → Elements gallery, a Playground page | every component drawn; an edited cell redraws the visual | ☐ | ☐ | ☐ |
| 15 | Admin → Data loads → Inbox and Feeds; `feed list`, `feed run gleif --dry-run` | the owner node; the feeds; `exit=0` | ☐ | ☐ | ☐ |
| 16 | market_data off, restart | `off` lists market_data; its commands unavailable; `DRS-1025` | ☐ | ☐ | ☐ |
| 17 | market_data on, restart | `CRV` answers again | ☐ | ☐ | ☐ |
| 17a | Single server: `module remove market_data`, then `module add market_data` (9.11), no restart | its pages and `CRV` go and come back; `module status` shows no problem | ☐ | ☐ | ☐ |
| 18 | Phone width (390 px) | one column, no sideways scroll | ☐ | ☐ | ☐ |
| 19 | Logs and `/actuator/prometheus` | no `ERROR`; `drishti_` metrics | ☐ | ☐ | ☐ |
| 20 | Service start at boot, stop with drain | the process comes back after a reboot; a stop drains first | ☐ | ☐ | ☐ |
| 20a | `lake delete --kind <kind> --date <newest>` (9.14), then load it again | dry run counts; `signal … sent`; a page asked for the deleted date shows the earlier date with a notice; back after the load | ☐ | ☐ | ☐ |
| 21 | Optional: the cluster checklist | [section 11.10](#1110-the-cluster-qa-checklist) | ☐ | ☐ | ☐ |

## 11. A cluster of three

Optional. Several servers act as one (**Drishti\*net**): each holds its packs and data, they learn of each other by gossip, a request
for something one node holds is forwarded to it, and the console moves to another server when its own stops. How it works inside, at
depth: [CLUSTER_GUIDE.md](guides/CLUSTER_GUIDE.md) (the one home for the internals). This section is the complete deployment and QA path.

**An application's cluster.** `start cluster` reads `deploy/stack/stack.yaml` unless `--cluster <file>` names another; the application on top of the framework ships its own cluster file with the lakes its members read, and starts with the layered settings files:
`python3 tools/drishti.py --settings <settings>/base.ini,<settings>/<application>.ini start cluster --cluster <settings>/stack/<application>-stack.yaml` (`<settings>` is the full path of the settings folder; Windows `$env:USERPROFILE\drishti-envs` with `\`). **`~` is not expanded inside `--settings`**: let the shell expand `$HOME` for you, or write the full path.
A node entry's `lake: demo` is the reserved name of the data folder's own demo lake (`<data>/delta/demo`, which `lake demo` builds): every node that names it reads the same lake, and a missing one stops the start naming the command that builds it.
Any other `lake:` name is a synthetic lake of the file's `lakes:` section (`kinds:`, `per-day:`, `days:`), built into `<data>/stack/lakes/<name>`. The framework's stock file runs the stock modules only.

### 11.1 When to choose a cluster, and the layout

| Choose a cluster when | Stay on one node when |
|---|---|
| one machine's memory or CPU is not enough for the data and users | one machine holds the day comfortably (the sizing planner says so) |
| the service must survive the loss of a machine, or be upgraded without downtime | a short stop for an upgrade is acceptable |
| teams or regions want their own servers with their own packs, seen as one | |

The three-node layout used here (and by `deploy/stack/`, the repository's ready-made local cluster):

| Node | Role | Packs and engines | Special settings |
|---|---|---|---|
| `drishti-a` | **owner and data-load node**: the seed the others are given, the only node that runs the data inbox | all packs; the inbox | `DRISHTI_DATALOAD_ENABLED=true`, `DRISHTI_DATALOAD_OWNER=true` |
| `drishti-b` | **compute**: BI and the compute engines | all packs (or a subset) | `DRISHTI_COMPUTE_ENABLED=true` |
| `drishti-c` | **compute**, a second compute node | the same | the same |
| console(s) | one per machine, or one behind a load balancer | — | `DRISHTI_SERVERS=http://<host-a>:18480` (one is enough: it learns the rest) |

In production the three are three machines, each with a server and a console, the lake and the identity database shared and highly
available outside them ([CLUSTER_GUIDE.md › Three machines in production](guides/CLUSTER_GUIDE.md#23-three-machines-in-production)).
Larger estates by role: [CLUSTER_GUIDE.md › Roles and how many](guides/CLUSTER_GUIDE.md#4-roles-and-how-many).

### 11.2 Network and ports

| Port | Between | Notes |
|---|---|---|
| server port (18480) | console → server, server ↔ server (forwarded requests, digests, seeds) | open between every pair of nodes and from the consoles |
| **gossip port** | server ↔ server only | `gossip-port: auto` (default: a free port chosen at start and advertised); **a number** (for example `7946`) when a firewall must name it; `off` shares the server's port. Admin → Health shows `gossipPort` |
| console port (17480) | browsers → console | from people's networks |

**Advertise the real address, never `localhost`, `127.0.0.1` or `0.0.0.0`.** Each node tells the others where to call it
(`advertise-url`); left out, the node uses the default route's interface, which is right on most machines. A loopback or wildcard
address is refused by the CLI, Admin → Cluster and the server alike ([CLUSTER_GUIDE.md › Real addresses only](guides/CLUSTER_GUIDE.md#12-real-addresses-only)).
Clocks within 60 seconds (NTP): signed calls outside that window are refused.

| | Windows | Linux | macOS |
|---|---|---|---|
| the real address | `ipconfig` (the adapter with the default gateway) | `ip route get 1.1.1.1` (`src …`) | `ipconfig getifaddr en0` |
| open the ports | `New-NetFirewallRule -DisplayName 'Drishti' -Direction Inbound -Protocol TCP -LocalPort 18480,7946 -Action Allow` | `sudo firewall-cmd --add-port={18480,7946}/tcp --permanent && sudo firewall-cmd --reload` (or `ufw allow`) | System Settings → Network → Firewall: allow `java` |

### 11.3 Shared data: the lake and paths

**Every node reads the same lake at the same path.** A lake's root is in its lake file (`config/lakes/<lake>.yaml`, `root:`), so the
same file works on every node only when the path is the same everywhere:

| Storage | How | Notes |
|---|---|---|
| S3 or an S3-compatible store | the lake file's root `s3://bucket/lakes/demo` and the connector's `s3.*` settings | nothing mounted; the recommended production choice |
| **NFS** (Linux, macOS) | mount at the same path on every node, for example `/mnt/drishti/delta` | `DRISHTI_DELTA_ROOT=/mnt/drishti/delta/demo` on each |
| **EFS** (AWS) | an access point mounted at the identical path in every task | [CLUSTER_GUIDE.md › Drishti on AWS](guides/CLUSTER_GUIDE.md#12-drishti-on-aws-ecs-efs-and-s3) |
| **SMB** (Windows) | a UNC path, the same on every node: `\\fileserver\drishti\delta\demo` | the service account needs read access; a mapped drive letter is per user, so use the UNC path |

**What is not shared:** each node's own data folder (`DRISHTI_DATA_DIR`: caches, hot files, its net state), which it rebuilds from the
lake. **Shared besides the lake:** the identity database (PostgreSQL in a production cluster, never the SQLite default) and the content
store (`config/store/store.yaml`, the same on every node). Loads are announced to every node, so all read the same lake version.

### 11.4 Configuration per node

Each node has its **own** Drishti\*net folder (`DRISHTI_NET_DIR`; `start server --node` makes `<data>/nodes/<node>/net`, or
`--node-dir` names one) and data folder; everything else (packs, lakes, modules, lenses, engines) is the **same** on every node. On each node:

```yaml
# <data>/nodes/drishti-b/net/node.yaml on drishti-b
enabled: true
node-id: drishti-b
advertise-url: http://<host-b>:18480        # left out: this machine's real address
gossip-port: auto                           # or 7946 behind a firewall
secret: ${DRISHTI_NET_SECRET}               # a reference: the key itself never goes in a file
```

```yaml
# <data>/nodes/drishti-b/net/peers/drishti-a.yaml on drishti-b (and the same on drishti-c): the seed
url: http://<host-a>:18480
```

**From the command line** the same, checked as the server would (`--dir` names the node's folder; without it the tool reads
`DRISHTI_NET_DIR`):

```bash
export DRISHTI_NET_SECRET=<the cluster key>
net=/srv/drishti/data/nodes/drishti-b/net
python3 tools/drishti.py net set node.node-id drishti-b --dir $net
python3 tools/drishti.py net set node.secret '${DRISHTI_NET_SECRET}' --dir $net
python3 tools/drishti.py net set node.advertise-url http://<host-b>:18480 --dir $net
python3 tools/drishti.py net set node.enabled true --dir $net
python3 tools/drishti.py net add-peer drishti-a <host-a>:18480 --dir $net
python3 tools/drishti.py net check --dir $net             # exit 0: every file would be taken
```

**In the UI** (once a server runs): **Admin → Cluster → Files** (open `node.yaml`, edit, **Check**, **Save**), **Admin → Cluster → Members →
Add a seed**.

**The environment per node** (the example layout of `deploy/stack/stack.yaml`, the repository's three-node cluster on one machine):

| Variable | drishti-a | drishti-b | drishti-c |
|---|---|---|---|
| [`DRISHTI_NET_SECRET`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_TOKEN_SECRET`, `DRISHTI_SESSION_SECRET` | the same three values on every node | same | same |
| [`DRISHTI_NET_DIR`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_DATA_DIR` | its own | its own | its own |
| [`DRISHTI_DELTA_ROOT`](admin/CONFIGURATION.md#every-placeholder) (or the lake files' roots) | the shared lake path | the same | the same |
| [`DRISHTI_DATALOAD_ENABLED`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_DATALOAD_OWNER` | `true`, `true` | unset | unset |
| [`DRISHTI_COMPUTE_ENABLED`](admin/CONFIGURATION.md#every-placeholder) | `true` | `true` | `true` |
| [`DRISHTI_PACKS`](admin/CONFIGURATION.md#every-placeholder), `DRISHTI_LENSES`, `config/modules/*` | the same everywhere | same | same |

### 11.5 Secrets

The three secrets (the cluster key, the token secret, the session secret) are the same on every node and the consoles, made once with
`openssl rand -hex 32`, kept where only the service account reads them (the environment file, the vault, Secrets Manager), never in a
file under `config/`. A file with a key in clear is refused, and Admin → Cluster shows only whether the key is set. Rolling the key without a
stop: [CLUSTER_GUIDE.md › Security](guides/CLUSTER_GUIDE.md#16-security-the-key-mutual-tls-nodes-per-role). **Modules and licence:** every
node reads its own `config/modules/` and `config/access/licence.yaml`: give each node the same files (from the same release folder), so
the same modules are on everywhere; a module on one node and off on another leaves its pages working only through that node. A cluster takes no run-time `module add` or `module remove`
(`409 DRS-1033`): put the module's `.dmod` in every node's modules folder and restart the nodes one at a time ([CLUSTER_GUIDE.md section 1.10](guides/CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)).

### 11.6 Start order and joining

1. The shared pieces first: the lake reachable, the identity database (and Kafka, if used).
2. The seed, `drishti-a`; then `drishti-b` and `drishti-c` (any order, at once is fine).
3. The consoles last, each given the entry node (or several); each learns the other members from the cluster.

Each node starts with `start server --node` ([section 7.1](#71-the-start-and-stop-commands) has every option). All nodes share one
env-file with the three secrets ([7.4](#74-the-secrets-in-an-env-file)), here `cluster.env`. Each node advertises its machine's real
address (found by the command; `--advertise` names another), never `127.0.0.1`.

**Three machines** (the production layout): `drishti-a` on `<host-a>`, `drishti-b` on `<host-b>`, `drishti-c` on `<host-c>`, each on port
18480 with its own data folder. Linux and macOS:

```bash
# on <host-a>: the seed
python3 tools/drishti.py start server --node drishti-a --env-file /etc/drishti/cluster.env --background
# on <host-b> and <host-c>: join through the seed
python3 tools/drishti.py start server --node drishti-b --seed <host-a>:18480 --env-file /etc/drishti/cluster.env --background
python3 tools/drishti.py start server --node drishti-c --seed <host-a>:18480 --env-file /etc/drishti/cluster.env --background
# the console (on any machine): given the entry node, it learns drishti-b and drishti-c
python3 tools/drishti.py start console --server http://<host-a>:18480 --env-file /etc/drishti/cluster.env --background
```

Windows (each line on its machine):

```powershell
py -3.13 tools\drishti.py start server --node drishti-a --env-file C:\drishti-secrets\cluster.env --background
py -3.13 tools\drishti.py start server --node drishti-b --seed <host-a>:18480 --env-file C:\drishti-secrets\cluster.env --background
py -3.13 tools\drishti.py start server --node drishti-c --seed <host-a>:18480 --env-file C:\drishti-secrets\cluster.env --background
py -3.13 tools\drishti.py start console --server http://<host-a>:18480 --env-file C:\drishti-secrets\cluster.env --background
```

The first start of a node makes its Drishti\*net folder, `<data>/nodes/<node>/net` (a `node.yaml` naming `${DRISHTI_ADVERTISE_HOST}`,
`${DRISHTI_PORT}` and `${DRISHTI_NET_SECRET}`, never the values), and `--seed` writes `peers/seed-<host>-18480.yaml`. A folder made and
checked by hand (11.4) is given with `--node-dir`: `python3 tools/drishti.py start server --node drishti-b --node-dir /etc/drishti/net …`.
A console may be given several entry nodes, `--server http://<host-a>:18480,http://<host-b>:18480`: it uses the first that answers.

**Three nodes on one machine** (a laptop, a QA box): different ports, and each node its own data folder (`--node-data`; two nodes on
one are refused), while the pid files, logs and temporary folders stay in the one data folder, named after the node:

```bash
cd $DRISHTI_HOME
python3 tools/drishti.py start server --node drishti-a --port 18480 --node-data $DRISHTI_HOME/data/nodes/drishti-a/data --env-file <settings folder>/cluster.env --background
python3 tools/drishti.py start server --node drishti-b --port 18481 --node-data $DRISHTI_HOME/data/nodes/drishti-b/data --seed <host>:18480 --env-file <settings folder>/cluster.env --background
python3 tools/drishti.py start server --node drishti-c --port 18482 --node-data $DRISHTI_HOME/data/nodes/drishti-c/data --seed <host>:18480 --env-file <settings folder>/cluster.env --background
python3 tools/drishti.py start console --server http://<host>:18480 --env-file <settings folder>/cluster.env --background
python3 tools/drishti.py status
```

On Windows the same lines with `py -3.13 tools\drishti.py` and `\` paths. **You should see** (a run on test ports):

```text
t-b: up on http://192.168.2.77:28791
t-c: up on http://192.168.2.77:28792
console: up on http://192.168.2.77:27480
process                     pid  state      port   health     distribution     address
server-t-a              1977639  running    28480  UP         all              http://192.168.2.77:28480
server-t-b              1978776  running    28791  UP         all              http://192.168.2.77:28791
server-t-c              1979410  running    28792  UP         all              http://192.168.2.77:28792
console                 1980320  running    27480  UP         all              http://192.168.2.77:27480
```

and in each server's log:

```text
INFO  … GossipConnector : net: gossip port 36009 open (8 platform threads of its own; gossip, probes and digests only)
INFO  … NetService      : net: node drishti-b joined Drishti*net at http://<host-b>:18480 (incarnation 1, seeds [http://<host-a>:18480], 0 saved members, gossip on port 36009)
INFO  … NetService      : net: member drishti-a joined
INFO  … NetService      : net: member drishti-c joined
```

The console's saved list (`data/console/net/servers.json`) then holds the entry node as `configured` and the other two as `discovered`.

**Stopping** one node, then every node of the machine (each by its pid file; drain first in production, [11.8](#118-rolling-upgrade-and-draining)):

```bash
python3 tools/drishti.py stop server --node drishti-c     # Windows: py -3.13 tools\drishti.py stop server --node drishti-c
python3 tools/drishti.py stop console
python3 tools/drishti.py stop server --all-nodes          # or stop all --all-nodes: the console, then every node
```

```text
t-c: stopped (pid 1979410)
console: stopped (pid 1980320)
t-a: stopped (pid 1977639)
t-b: stopped (pid 1978776)
```

**The repository's own three on one machine.** `python3 tools/drishti.py start cluster` starts three servers and a console from
`deploy/stack/stack.yaml` through these same commands, with the real address and the secrets made for you; `python3 tools/drishti.py
status --cluster deploy/stack/stack.yaml` shows them, `python3 tools/drishti.py stop cluster` stops them
([deploy/stack/README.md](guides/CLUSTER_GUIDE.md#deploystack-a-ready-made-local-drishtinet-cluster)). The same commands run on Windows with `py -3.13 tools\drishti.py`.

### 11.7 Verify the cluster, step by step

**1 · The members.** **Admin → Cluster** (`/admin/net`, the Drishti\*net page) → **Members** on any node lists the three `alive`, each with its version, tags, packs and latency; the
hash ring is green.

![Admin → Cluster → Members: three nodes alive](img/deploy/20-net-members.jpg)

**From the command line:**

```text
$ python3 tools/drishti.py net members --server http://<host-a>:18480 --token-file <token file>
3 member(s); this node drishti-a
  node                   state  address                    version   tags  latency  incarnation
  drishti-a (this node)  alive  http://<host-a>:18480      <version>       -        1
  drishti-b              alive  http://<host-b>:18480      <version>       4.0 ms   1
  drishti-c              alive  http://<host-c>:18480      <version>       4.1 ms   1
```

**2 · Gossip health.** **Admin → Health** on each node: the Drishti\*net line (members alive and suspect, requests forwarded and failed,
`gossipPort`).

![Admin → Health on a cluster node: the Drishti*net line](img/deploy/23-health-net.jpg)

**3 · Drain a node, and an answer still comes.** Drain one node (as for an upgrade): **Admin → Cluster → Drain for a stop** on that node, or

```bash
curl -s -X POST -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  http://<host-c>:18480/api/v1/admin/node/drain -d '{"on": true}'
curl -s -H "Authorization: Bearer $ADMIN_TOKEN" http://<host-c>:18480/api/v1/admin/node        # "safeToStop": true once handed over
```

(Windows: the same calls with `Invoke-RestMethod`, or `curl.exe`, which Windows 10 and 11 carry; every OS: `python tools/drishti.py node drain`; a
personal token needs the `node:drain` scope.)
The drain answers at once with what it is handing over; `safeToStop` turns true within a few seconds:

```text
{"node":"drishti-c","drained":true,"since":"2026-11-08T12:59:44Z","safeToStop":false,
 "parts":[{"name":"net","draining":true,"detail":"drained: waiting 5 s for every peer to hear it","safeToStop":false}],
 "readiness":{"status":"OUT_OF_SERVICE","enabled":true,"waitingFor":{}}}
```

**You should see** the node marked drained on Admin → Cluster, and `ECON CAN` still answer, from the other nodes:

![Admin → Cluster with one node drained](img/deploy/21-net-drained.jpg)

Undrain with `{"on": false}` (or restart the node).

**4 · The inbox owner.** **Admin → Data loads → Inbox** names the owner node, `drishti-a`; on the other nodes the inbox does not run
(a folder lock keeps a second runner out anyway).

![The inbox and its owner node](img/deploy/24-inbox-owner.jpg)

**5 · The same modules everywhere.** Ask each node; the answers must be the same:

```bash
for h in <host-a> <host-b> <host-c>; do
  curl -s -H "Authorization: Bearer $(cat <token file>)" http://$h:18480/api/v1/modules | python3 -c 'import json,sys; d=json.load(sys.stdin); print([m["id"] for m in d["modules"]], d["off"])'
done
```

**6 · The console moves.** With the console given `drishti-a` alone, stop `drishti-a`: the open page carries on from another node
within a second, still signed in (Admin → Health, *Console servers*, shows the move).

### 11.8 Rolling upgrade and draining

One node at a time: drain → `safeToStop` → stop → replace the jar → start → readiness → the next node. **Servers before consoles**: the
BI and data-serving nodes, then the coordinators, then the other nodes one zone at a time, and the consoles last (a console newer than
its servers cannot sign anyone in). `python3 tools/drishti.py cluster roll --inventory <file> --version <v>` (Windows `py -3.13 tools/drishti.py cluster roll …`) does
exactly this from an inventory (`deploy/rolling.example.yaml`); `--dry-run` prints every step. The stop hooks of systemd and Docker drain
by themselves; on Windows drain before stopping the task ([section 8](#8-run-them-as-services)). Details: [CLUSTER_GUIDE.md › Zero downtime](guides/CLUSTER_GUIDE.md#8-zero-downtime).

### 11.9 Per operating system

| | Windows | Linux | macOS |
|---|---|---|---|
| start a node | `py -3.13 tools\drishti.py start server --node …` (a scheduled task per node, section 8) | `python3 tools/drishti.py start server --node …`; systemd, one unit per node | the same as Linux; launchd, one plist per node |
| drain before a stop | **Admin → Cluster → Drain for a stop**, or the drain call (`Invoke-RestMethod`, section 8) | the server drains itself on the unit's stop | the server drains itself on `launchctl unload` (or `python3 tools/drishti.py node drain` first) |
| the shared lake | SMB, a UNC path | NFS or S3 | NFS or S3 |
| three on one machine | three `start server --node … --port … --node-data …`, or `start cluster` | the same | the same |

### 11.10 The cluster QA checklist

| # | Check | Expected | ☐ |
|---|---|---|---|
| C1 | `net check` on each node | exit 0 | ☐ |
| C2 | Each node's log | `joined Drishti*net at http://<real address>` and `member … joined` for the others | ☐ |
| C3 | Admin → Cluster → Members | three `alive`; addresses are real, none `localhost` | ☐ |
| C4 | `net members` | three lines, one marked this node | ☐ |
| C5 | Admin → Health | the Drishti\*net line green; `gossipPort` as configured | ☐ |
| C6 | Drain a node | drained on Admin → Cluster; `safeToStop` true; `ECON CAN` answers | ☐ |
| C7 | Undrain | the node serves again | ☐ |
| C8 | Inbox | owner `drishti-a` only | ☐ |
| C9 | `/api/v1/modules` on each node | identical | ☐ |
| C10 | Stop the console's server | the page carries on, still signed in | ☐ |
| C11 | Rolling upgrade `--dry-run` | every step listed, in order | ☐ |

### 11.11 Cluster troubleshooting

| What you see | Do |
|---|---|
| A node lists no members | its log's `joined … seeds [...]` line; the seed's address and port, the firewall, `enabled: true` with the key set |
| `node.yaml was not written: '… 127.0.0.1 …' is a loopback or wildcard address` | the machine's real address (the message names it), or leave `advertise-url` out |
| `401 DRS-5051 cluster credential refused: bad signature` | the same `DRISHTI_NET_SECRET` on every node |
| `… signed 75 s away from this node's clock` | NTP on every node |
| A member flaps between `alive` and `suspect` | `gossip-port` on `auto` or a number (not `off`); the firewall must allow it between the nodes |
| `net: the gossip port … cannot be reached … but … answers` | open the numbered gossip port between the nodes |
| Admin → Cluster warns that the nodes run different editions | the same `DRISHTI_EDITION` on every node, then restart |

The rest: [CLUSTER_GUIDE.md › When something is wrong](guides/CLUSTER_GUIDE.md#114-when-something-is-wrong).

## 12. Troubleshooting

| What you see | Do this |
|---|---|
| `Drishti needs Java 25` (build or start) | `JAVA_HOME` (or `DRISHTI_JAVA_HOME`, or `--java-home`) at a JDK 25 |
| PowerShell says `lake` is not recognized | `lake …` is a sub-command: `& py -3.13 "$tools\drishti.py" lake …` |
| setup says *this Python is managed by the operating system* (Linux `python3`, PEP 668), or *the wheel pack is for Python 3.13; this Python is 3.14* | install a dedicated Python 3.13 (for example under `/opt/python3.13`) and run `setup` with it; Drishti never uses `--break-system-packages` and never makes a venv |
| `start` refuses: *the console's Python ... lacks libraries* | the two pip commands that `python3 tools/drishti.py setup` prints for that Python (1.6) |
| `Port 18480 (or 17480) is already in use` | another copy is running: `python3 tools/drishti.py status` shows it; stop it (`python3 tools/drishti.py stop server`, `systemctl stop`, `launchctl unload`); more in [7.6](#76-when-a-command-stops-with-an-error) |
| The console shows *Server not reachable* | the server is not up yet, or `--server` names the wrong address; `curl http://<host>:18480/actuator/health` |
| Every page empty; the console's log says `DRS-5010 missing bearer token` | the console and the server need the same `DRISHTI_TOKEN_SECRET`, and `DRISHTI_AUTH_ENABLED=true` on the console |
| The server refuses to start: `drishti.security.secret must be at least 32 bytes` | a longer `DRISHTI_TOKEN_SECRET` |
| Pages show the packs' samples, not the lake; quotes or news try the internet | `DRISHTI_DEMO_ENABLED=false` and `DRISHTI_OFFLINE=true` (or `--demo`) |
| a page says no data for today | the demo lake ends on another date: rebuild it (`lake demo`), or pick its last date in the date box |
| BI shows 0 rows while Admin → Lakes has the table; Admin → Connectors shows `DRS-1046`; Health lists connector files *safe to delete* | an older release's generated connector files or bindings: stop both and move them aside ([4.1](#41-upgrading-an-older-install-start-from-clean-state)); the templates serve every connector |
| The start stops with *names …dev.ini, which is not a file* | make the settings file ([5.1](#51-the-settings-file)); every IDE run configuration names `<settings folder>/dev.ini` |
| The start stops with *the server cannot start: … nothing names its folder* or *… holds no identity database* | name the folders: the settings file's `[roots]`, or `drishti.py start server` (which names them); a new data folder must be named, never found |
| A stream connector shows *waiting for broker* | nothing to do unless you want live updates: no broker is needed; give one with a `[broker.default]` section ([5.1](#51-the-settings-file)) |
| `OutOfMemoryError` | a larger `-Xmx` (`--heap 8g`) |
| A page says `DRS-1004 … timed out` the first time | the first read of a date on a large table; open it again; exclude `data` from real-time antivirus scanning |
| *documents are not cached on disk* in the log | a second server uses the same data folder: one data folder per server |
| A module's pages are missing | `GET /api/v1/modules`: the module under `off` with its reason; switch it on and restart |
| A lens is not offered | `DRISHTI_LENSES` names it, and its modules are on |
| Home draws without its fact of the day, or `GET /api/v1/homes/facts` answers `pending: true` | the first computation on a full lake is long: the server works the facts out in the background (kept six hours per person) and the request waits at most 5 s; the page draws without the tile and the next visit has it |
| An engine is *off* in Admin → Engines with a sentence naming a setting | read the sentence: `python` follows `compute.enabled`, a Python worker set that does not fit `drishti.python-workers-max` is `ENG-7001`, two JARs of one engine are `ENG-1006` |

Everything else, with the error codes: [OPERATIONS_GUIDE.md › Troubleshooting](guides/OPERATIONS_GUIDE.md#21-troubleshooting).

## 13. A production checklist, step by step

Everything above ran as the development administrator. This section is the walk from there to a shared installation you can hand to other people: **security on**, **your own administrator** instead of the development one, **roles and BI powers** that give each person what they need and no more, **tokens** and the secret that signs them, **backups** that you have tried to restore, the **heap** and the **connection pools** sized for the machine and the databases, **health** you can watch, an **upgrade** you can roll back, and taking something out safely. It is a checklist you do, with the real output of each check. The complete reference is [OPERATIONS_GUIDE.md](guides/OPERATIONS_GUIDE.md), and every step names its section.

**Before you start.** A running server and console with sign-in on: the quick-start environment of [the reports tutorial](guides/rupaka/REPORTS.md#before-you-start) (the demo lakes, the run configurations **Drishti: run server (demo)** and **Drishti: run console**, whose variables are the development values this section replaces); you have used Admin, Users and Roles in [tutorial 1](tutorials/01-first-15-minutes.md) and the reports tutorial, and the personal API token of tutorial 1, Part A is in `DRISHTI_TOKEN`. Shell access to the machine that runs the server (you restart it a few times) and `tar`, `curl` and `python3`. About 60 minutes, most of it waiting for a restart or a backup you then read. The pictures and outputs were made on ports 18943 and 17943; yours are 18480 and 17480. Paths and ports in the outputs are shortened to `<your folder>` and the defaults.

### 13.1 Security on, and proof that it is

On the **server**: `DRISHTI_SECURITY_ENABLED=true` and `DRISHTI_TOKEN_SECRET` of at least 32 bytes. On the **console**: `DRISHTI_AUTH_ENABLED=true`, `DRISHTI_SESSION_SECRET` of at least 32 characters, and **the same** token secret as the server. Generate secrets, do not invent them, and keep them in a file only the service user can read:

```bash
openssl rand -hex 32                                  # a value for DRISHTI_TOKEN_SECRET; run again for DRISHTI_SESSION_SECRET
install -m 0600 /dev/null /etc/drishti/drishti.env    # the environment file the services read (systemd: EnvironmentFile=)
```

Never put a secret in a configuration file, an image, a repository or a ticket. Check that the server refuses a caller with no token:

```text
$ curl -s localhost:18480/api/v1/sources
{"title":"unauthenticated","status":401,"code":"DRS-5010","detail":"DRS-5010 missing bearer token"}
```

You should see `401 DRS-5010`. (A server with security off answers the request: never do that on a shared machine.) And check the console: a private browser window opening it must be sent to the sign-in page; sessions follow the user, so disabling or demoting someone takes effect within ten seconds.

The other switches of the checklist, each with its check in OPERATIONS_GUIDE.md: **demo source off** (`DRISHTI_DEMO_ENABLED=false`: the tutorials used its live ticks; production reads your real sources), **authoring off** (`DRISHTI_STUDIO_SAVE=false` except where you author, with `DRISHTI_SUTRA_REVIEW=true` and `DRISHTI_SUTRA_FOUR_EYES=true`), **TLS at a reverse proxy** with `DRISHTI_SECURE_COOKIE` left at `true`
([section 8](guides/OPERATIONS_GUIDE.md#113-tls-and-the-reverse-proxy)), and **the ports**: only the proxy reaches the console, only the console reaches the server's `/api`, only monitoring reaches `/actuator`.

### 13.2 Your own administrator, and the development one gone

A fresh install seeds an administrator, `drishti-dev-admin`, with a published password. Look at **Admin → Users**.

![Admin, Users: the warning "The development admin drishti-dev-admin still has its default password", and the list of users with roles and status](tutorials/img/t17/01-users.jpg)

You should see the amber banner on every Admin page, and the users with their roles. The server reports the same fact:

```text
$ curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" localhost:18480/api/v1/admin/status
{"forceChangeOnCreate":false,"users":4,"defaultAdminPasswordInUse":true,"installedPacks":["core","market_data","world-economy","news-and-markets"]}
```

Make your own administrator first (**New user**): a name, an email, the role `admin`, and a password (or *Must change at first sign-in*, which you will usually want).

![The New user dialog: ops, Operations, ops@desk.example, the role admin ticked, an initial password](tutorials/img/t17/02-new-user.jpg)

You should see the dialog filled in. Save, sign out, and **sign in as the new administrator**. Then retire the development one: change its password or **disable** it (a user who is disabled stops at once: their sessions end and their API tokens stop). Press **Disable** on the `drishti-dev-admin` row.

![Users, signed in as ops: drishti-dev-admin is disabled, the buttons offer Enable; the banner is gone](tutorials/img/t17/03-dev-admin-disabled.jpg)

You should see `disabled` on its row and **no banner**: with the account off, nobody can sign in with the published password. The server agrees:

```text
$ curl -s -H "Authorization: Bearer $OPS_TOKEN" localhost:18480/api/v1/admin/status
{"defaultAdminPasswordInUse":false, ...}
```

The system will not let you disable **the last enabled administrator** (`DRS-6006`): make the second one first, as you just did. Last, tell the server never to seed it again: `DRISHTI_SEED_ADMIN=false` (or, for a first start on a fresh machine, `DRISHTI_SEED_USERNAME` and `DRISHTI_SEED_PASSWORD` for the administrator you want). Every one of these actions is in **Admin → Audit log** (picture in section 14.7).

### 13.3 Roles, BI powers, masks

A role is a name with what it may see and do: the kinds it opens, whether it sees fields unmasked (`raw`), may author, approve, administer, and its **BI powers**. Look at **Admin → Roles**.

![Admin, Roles: each role with its kinds and the powers raw, author, approve, admin, calc, layout, collaborate and compliance](tutorials/img/t17/05-roles.jpg)

You should see the built-in roles (read-only, from configuration) and the ones you made. Rules of thumb for a shared installation:

- **Give people the smallest role that does their job.** `viewer` reads; the pack roles read their own packs' kinds; `author` designs screens; `approver` approves them; `admin` administers.
- **`raw` is the power to see masked fields.** Keep `drishti.security.redact` listing every field that must read `•••` to people without `raw`: a mask hides only the field it names, so list every field that holds the value ([CONFIGURATION.md](admin/CONFIGURATION.md#field-masks)). Embedded views always mask, whatever the user's roles.
- **BI powers** are in **Admin → BI** ([the reports tutorial, Part G](guides/rupaka/GOVERNANCE_AND_AI.md#part-g--govern-bi)): `bi` opens BI, `bi-author` creates and publishes in workspaces, `bi-steward` certifies, `bi-admin` manages and can force. The BI settings page also says who may create shared workspaces.
- **Packs** limit what a user's kinds can reach: a user sees only the packs ticked on their account.

![Admin, BI: the roles with the four BI powers as columns (shown in the world data tutorial)](tutorials/img/t13/01-rupaka-settings.jpg)

Single sign-on is optional: `DRISHTI_OIDC_ENABLED=true`, the issuer and client id on both processes, the client secret and redirect address on the console, and a map from the identity provider's groups to Drishti roles on the server ([ADMIN_GUIDE.md](guides/ADMIN_GUIDE.md)).

### 13.4 Tokens, and the secret that signs them

There are three kinds of token, and they are not the same thing.

| Token | Made by | Does | Lives |
|---|---|---|---|
| **Session** (the cookie) | signing in at the console | what the user's roles allow | until sign-out or until the user is disabled |
| **Personal API token** (`drk_...`) | the user, in **My account → API tokens** | **reads** as its owner; may change things only if given a write scope, and then must expire | up to 90 days; stops at once when the owner is disabled |
| **Embed token** | a host application's backend ([tutorial 20](tutorials/20-embed-drishti.md)) | read-only and always masked, for one origin and scope | minutes |

Personal tokens are listed for everyone in **Admin → Tokens**:

![Admin, API tokens: the owner, name, id, created, expires, last used and status, with a Revoke button](tutorials/img/t17/06-tokens.jpg)

You should see the token of tutorial 1, Part A (`tutorials`), who owns it, its scopes (*read only*, or *writes* and the write scopes it holds), when it was last used (in the console's time zone, named) and its status, and **Revoke**. A secret is never stored, only its hash; every creation and revocation is in the audit log. On **My account** a person makes their own:

![My account, API tokens: a name, days, and the scopes: read always; ai:use, bi:write, design:write, loads:write, packs:admin and others to tick](tutorials/img/t17/07-account.jpg)

You should see the form with **read** always on and each write scope explained; a token with a write scope must expire. The same page has **Change password**:

![My account, Change password: the current password and the new one, twice](tutorials/img/t17/07b-password.jpg)

Now the important one. **`DRISHTI_TOKEN_SECRET` is a master key**: the console signs every token it hands the server with it (HS256) and the server accepts *any* token signed with it, so whoever holds it can act as any user with any role. Protect it like a database root password: `0600` file, only on the two hosts that need it, a different value in every environment, never in a repository. **Rotate** it on a schedule (90 days is common), when someone who knew it leaves, and at once after a suspected leak:

1. generate a new value (`openssl rand -hex 32`);
2. put it in the server's **and** the console's environment;
3. restart both together. Every token signed with the old secret stops working (users sign in again); personal `drk_` tokens are not signed with it and keep working: revoke them in **Admin → Tokens** if the leak could have reached them.

There is no overlap window for two secrets, so choose a quiet moment. Review **Admin → Audit log** after a suspected leak: actions are recorded under the user name in the token, including one that was made up.

### 13.5 Back it up, and look inside

Drishti's own state is a few folders: the **identity database** (users, password hashes, the audit log, saved preferences, BI drafts and history), the **governance** folder (proposals and approvals), your **sutras**, `config/` (connectors, BI, AI), and your **environment file**. The lake is yours to back up with your data platform. The console writes nothing. [OPERATIONS_GUIDE.md section 10](guides/OPERATIONS_GUIDE.md#17-backups-and-restore) has the full table;
this is the script, and it works on any machine with `python3` (the database is copied with SQLite's own backup call, which is safe while the server runs; `sqlite3 data/identity/drishti.db ".backup ..."` does the same where that program is installed):

```bash
#!/usr/bin/env bash
# /opt/drishti/backup.sh: 14 nightly archives of Drishti's own state
set -euo pipefail
cd /opt/drishti
stamp=$(date +%Y%m%d-%H%M)
if [ -f data/identity/drishti.db ]; then
  python3 -c "import sqlite3; s = sqlite3.connect('data/identity/drishti.db'); d = sqlite3.connect('data/identity/backup.db'); s.backup(d); d.close()"
fi
keep=()                                    # only what exists here
for p in data/fstore data/identity data/governance data/packs data/loads data/designs data/collab sutras config/connectors config/tables config/rupaka config/ai config/mcp application.local.yaml; do
  [ -e "$p" ] && keep+=("$p")
done
tar czf /backup/drishti/drishti-$stamp.tgz --exclude=data/identity/drishti.db* "${keep[@]}"
ls -1t /backup/drishti/drishti-*.tgz | tail -n +15 | xargs -r rm --
```

Run it from cron (`30 1 * * * /opt/drishti/backup.sh`) as the service user. A backup you have not read is a hope: look inside the archive.

```text
$ tar tzf /backup/drishti/drishti-20261013-0130.tgz | grep -E '^(data|sutras)'
data/identity/
data/identity/backup.db
data/governance/
sutras/
$ tar tzf /backup/drishti/drishti-20261013-0130.tgz | grep '^config/rupaka/[a-z]*/$'
config/rupaka/reports/
config/rupaka/python/
config/rupaka/notebooks/
config/rupaka/themes/
$ tar tzf /backup/drishti/drishti-20261013-0130.tgz | grep -E '^config/tables/' | head -6
config/tables/
config/tables/bi/
config/tables/bi/world-economics.model.yaml
config/tables/bi/world_economics_economies.table.yaml
```

You should see `data/identity/backup.db` (the consistent copy of the live database; the live `drishti.db` and its `-wal` and `-shm` files are left out on purpose), `data/governance/`, your sutras and your BI folder beside the table layer's **`config/tables/`** (a report reads a model, and a model reads tables, both under `config/tables/<domain>/`; back up both folders: a report without its model cannot answer). This archive, of a fresh site with the samples, is 35,918 bytes; yours grows with your data and audit log. **Restore** is the reverse, and you try it once on another machine: stop the server; move the damaged folders aside; unpack the archive; `mv data/identity/backup.db data/identity/drishti.db`; fix the owner; start; sign in as an administrator and open **Admin → Users** and **Admin → Audit log**: the users and the recent events are there.
The ActiveMQ and RabbitMQ connectors' state folders (`data/state/`) are the exception: copy them with the server stopped.

### 13.6 The heap, the caches and the pools

**The heap.** Without a limit the JVM takes a quarter of the machine's memory as its ceiling. Look at what you have:

```text
$ curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print(json.load(sys.stdin)['server'])"
{'version': '<version>', 'uptimeSeconds': 567, 'java': '25.0.4.1', 'heapUsedMb': 637, 'heapMaxMb': 15576, 'threads': 67, 'cpus': 24}
```

On this 64 GB machine the ceiling is `15576` MB (a quarter). Set it on purpose in the service's environment, with a collector that suits a server (`-XX:+UseZGC`, [OPERATIONS_GUIDE.md section 7](guides/OPERATIONS_GUIDE.md#53-running-as-services-systemd)):

```bash
Environment=JAVA_TOOL_OPTIONS=-Xmx2g -XX:+UseZGC     # in the systemd unit, or export it before starting the server
```

```text
$ curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print(json.load(sys.stdin)['server'])"
{'version': '<version>', 'uptimeSeconds': 7, 'java': '25.0.4.1', 'heapUsedMb': 866, 'heapMaxMb': 2048, 'threads': 64, 'cpus': 24}
```

You should see `heapMaxMb` at `2048`. How big? Give the server a heap of **8 GB or more** when it serves a big lake or many live streams ([OPERATIONS_GUIDE.md section 11](guides/OPERATIONS_GUIDE.md#7-data-stores-lakes-and-feeds)); leave the machine memory for the BI engine (`drishti.analytics.query.memory-limit`, 768 MB by default, and its threads), and watch **Heap high** in monitoring: `sum(jvm_memory_used_bytes{area="heap"}) / sum(jvm_memory_max_bytes{area="heap"}) > 0.9` for ten minutes means raise it or lower a cache.
Every cache has a bound you can set; **Admin → Caches** lists them with their statistics and a purge button. Its first row is the
**memory budget**: the Delta connectors share caches sized from the heap (half of it in all) unless a connector sets its own, and the row
shows each shared cache against its cap. The same list and purge from the terminal: `drishti.py server caches [purge NAME|all]`.

![Admin, Caches: engine layouts and shape fingerprints with their hit rate, each connector's cache, and Purge buttons](tutorials/img/t17/09-caches.jpg)

You should see each cache with its statistics; `layoutHitRate` well below 0.99 after warm-up means the data's shapes vary a lot (raise `drishti.engine.layout-cache-size`).

**Database connection pools.** Every database connector, and the identity database on PostgreSQL, has a pool of up to `pool-size` connections (20 by default). The database must accept all of them at once:

```text
max_connections  >=  (sum of the pool sizes of every connector that points at it + the identity pool + loaders + your own clients)  x  server instances
```

With the six connectors of the `postgres` example files, the identity database and a loader, on two server instances (a worked sum you can run):

```text
$ python3 docs/tutorials/data/pools.py
connectors 120 + identity 20 + loader 20 = 160 per server instance; x 2 instances = 320
PostgreSQL's default max_connections is 100: NOT enough
```

You should see that the default is **not enough**, and the symptom when it is not: `FATAL: sorry, too many clients already` from the database, long before a Drishti pool is exhausted. Raise `max_connections`, put PgBouncer in front (transaction mode), or lower the pools (`pool-size` per connector, or `drishti.db.pool.size`). A pool opens connections only as used and closes extras after `pool-idle-timeout`, so the sum is a ceiling; start from the busiest reads, since a pool needs `scan-threads` plus the reads you expect at once, and a quiet connector needs 2 to 4.
[OPERATIONS_GUIDE.md section 16](guides/OPERATIONS_GUIDE.md#148-capacity-figures-database-pools-and-bi-scale) has the rest, and says what MongoDB, Redis and Aerospike limit.

### 13.7 Health: what to watch

There are three levels. For a **load balancer or an orchestrator**, no token:

```text
$ curl -s localhost:18480/actuator/health/liveness       # restart the process if this fails
{"status":"UP"}
$ curl -s localhost:18480/actuator/health/readiness      # send traffic only when this is UP 
{"status":"UP"}
$ curl -s localhost:17480/healthz                        # the console process answers
{"status":"UP","pythonRuntime":"not installed: run python tools/drishti.py calc install"}
$ curl -s localhost:17480/readyz                         # the console can reach the server
{"status":"UP","server":"reachable"}
```

You should see `UP` four times. (`pythonRuntime` says whether Calc's browser Python is installed: only a Calc panel needs it.) For **people**, **Admin → Health**:

![Admin, Health: the overall status DEGRADED, "17 of 19 connectors up", the version, uptime, heap 418/15576 MB, threads and Java; the temp folders of the server and the console; and "1 thing failed and will be tried again by themselves"](tutorials/img/t17/08-health.jpg)

You should see the status (`OK`, `DEGRADED` when any source is down, stale or a pack has a problem, `DOWN` when no source is up), the version and the heap against its ceiling, and what is being retried: below it each connector with its state, last update, read latency and last error. (The picture is of a stack whose lake was never built, so its lake connectors are `DOWN` and retried with growing waits: a fresh install looks like this until `drishti.py lake demo` builds the lakes. On the quick-start environment every connector of the seven packs is `UP`; the one `DOWN` in the output below is the store of the `desk-quotes` pack of [tutorial 19, Part A](tutorials/19-build-a-pack-and-a-screen.md#part-a--build-a-pack-from-your-data), whose lake was not built. The heap figure is the 2 GB ceiling you set above.)
Under the status line, **Temp folders** names the one folder each process keeps (`drishti-<pid>` for the server, `drishti-console-<pid>` for each console worker process, under `drishti.tmp-dir` / `DRISHTI_TMP_DIR`, default `tmp/server` in the data folder, and `tmp_dir` / `DRISHTI_CONSOLE_TMP_DIR`, default `tmp/console` in the data folder) with its size and file count: DuckDB's spill, exports, uploads and Python scratch all live there, and a clean stop removes it. The folders of processes that died are listed there and left for you to delete; nothing removes them automatically. If a figure there keeps growing, something is holding files open; the folder is the first place to look and is safe to leave alone. Start the server's JVM with `-Djava.io.tmpdir=` set to its temp base (`java -Djava.io.tmpdir=data/tmp/server -jar ...`): the JVM reads it only at start, and without it the native libraries of DuckDB, RocksDB and CatBoost unpack into `/tmp` and stay there after a killed process. Health warns, with the exact flag, when it was not passed ([CONFIGURATION.md](admin/CONFIGURATION.md)).

**The type-ahead index.** A connector that serves search keeps the ids it suggests as you type. With `index.days` above 1 it keeps several business days, so a past date suggests the ids of that day, and it can keep closed days on disk (`DRISHTI_INDEX_DIR`). Each connector's row on this page says how it is doing (`type-ahead index: 3 days (2 on disk, 0.1 MB), 30,000 ids, 1.6 MB, warm`), and the index follows its source by itself: a data-load signal rebuilds past days and every `index.reload-every` (10 minutes) a changed day is rebuilt. When you cannot wait (a past day was corrected with no signal), open **Admin → Connectors → the connector → Index** and press **Reload** on the day, **Reload kind**, or **Reload all**:

![Admin, a connector's Index panel: the automatic check times, and the days with where each is kept, its ids, size, build time and state; the second day was just reloaded](tutorials/img/t17/11-index-reload.jpg)

You should see the day you reloaded get a new *Built* time and stay *fresh*; the old day answered type-ahead until the new one replaced it, and one reload runs per connector at a time. Each reload is in the audit log. Sizing and the settings: [OPERATIONS_GUIDE.md section 12.2](guides/OPERATIONS_GUIDE.md#144-the-multi-day-type-ahead-index) and [CONFIGURATION.md](admin/CONFIGURATION.md#drishtiindex--the-multi-day-type-ahead-index).

For **monitoring**, Prometheus scrapes `/actuator/prometheus` with `Authorization: Bearer $DRISHTI_METRICS_TOKEN` (with security on every `/actuator` endpoint but health needs it), and there is a Grafana dashboard and a list of suggested alerts in [OPERATIONS_GUIDE.md section 13](guides/OPERATIONS_GUIDE.md#13-monitoring-and-health). The one-call summary for a script is `GET /api/v1/admin/health`:

```text
{"status": "DEGRADED", "summary": {"failedToStart": 0, "packsWithProblems": 1, "sourcesDown": 1, "sourcesDegraded": 0, "sources": 16, "packs": 8},
 "server": {"version": "<version>", "uptimeSeconds": 1078, "java": "25.0.4.1", "heapUsedMb": 2069, "heapMaxMb": 3072, "threads": 83, "cpus": 24},
 "sutras": {"hotReload": "WATCHING", "problemFiles": 0}, "live": {"streams": 0, "p50Ms": 0.0, "frames": 0, "droppedFrames": 0, "topics": 2000, "p99Ms": 0.0}}
```

(The quick-start stack after the tutorials, started with `-Xmx3g`: the seven packs and `desk-quotes`, sixteen sources of which only `desk-quotes-store` is down.)

And the machine itself, in one command, before you start anything:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```text
$ python3 tools/drishti.py doctor --server http://localhost:18480
GREEN  java                    /usr/lib/jvm/java-25-openjdk-amd64/bin/java: Java 25.0 (Ubuntu)
GREEN  server jar              <your folder>/lib/drishti-server-<version>-exec.jar (version <version>)
GREEN  python                  /usr/bin/python3: Python 3.13.15
GREEN  python pyyaml           installed
YELLOW python deltalake        not installed (needed for data ingest --store delta)
                               fix: the two pip commands (requirements.txt, then config/compute/locks/python.lock; Drishti installs nothing)
YELLOW python pyarrow          not installed (needed for data ingest --store delta)
                               fix: the two pip commands (requirements.txt, then config/compute/locks/python.lock; Drishti installs nothing)
GREEN  repo config/packs/      <your folder>/config/packs
GREEN  configured directories  none of DRISHTI_DELTA_ROOT, DRISHTI_FILES_ROOT, DRISHTI_PACKS_INSTALLED is set
GREEN  port 18480              in use by Drishti: status UP
GREEN  port 17480              in use by Drishti: answers 404 on /actuator/health, as the Drishti console does
YELLOW server                  http://localhost:18480: version <version>, java 25.0.5.1, status DEGRADED
GREEN  token                   accepted; this token acts as drishti-dev-admin: scopes bi:write, design:write, loads:write, packs:admin
doctor: 0 red, 3 yellow
```

The **audit log** is the other thing to watch. Everything an administrator does is in it:

![Admin, Audit log filtered to drishti-dev-admin: logins, user-disabled by ops, sessions-ended, user-enabled by ops](tutorials/img/t17/10-audit.jpg)

You should see the story of section 13.2, filtered to the development administrator with the box at the top (a user name; empty shows everything): `user-created` for `ops` (by the development administrator), `user-disabled` by `ops`, `sessions-ended` (its sessions: `4 session(s): disabled`), `user-enabled` by `ops`, and the logins between them. (Unfiltered, the log also lists the system's own events such as a connector that could not be reached and is being retried.) Logs go to the service's standard output ([OPERATIONS_GUIDE.md section 14](guides/OPERATIONS_GUIDE.md#139-logs)); the AI layer's Test connection and retry actions are lines in the console's log.

### 13.8 Upgrade, and roll back

1. **Read the release notes** (`RELEASE_NOTES.md`, `CHANGELOG.md`) for anything marked as a change in configuration or storage.
2. **Back up** (13.5) and keep the old jar: `cp drishti-server.jar drishti-server-$(date +%F).jar`.
3. **Build or fetch** the new release: `./mvnw -q clean package -DskipTests`.
4. **Stop** the console and the server: `sudo systemctl stop drishti-console drishti-server`.
5. **Replace** the jar, the three engine JARs in `lib/engines` (the server blocks two JARs for one engine), remove every `.dmod` in `modules/` that the release does not ship, `config/packs/`, `drishti-console/` and `docs/`; keep your `application.local.yaml`. Re-run the two pip commands with the new release's wheel pack in case the libraries changed ([DEPLOYMENT_AND_QA_GUIDE.md 1.6](#16-the-settings-file-and-drishtipy-setup)), then `python3 tools/drishti.py setup`, which only checks.
6. **Start** the server, then the console. (Upgrade them **together**: a new console cannot sign anyone in to an older server.)
7. **Verify** the version and readiness, and open **Admin → Health**:

```text
$ curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print(json.load(sys.stdin)['server']['version'])"
<version>
$ curl -s localhost:18480/actuator/health/readiness
{"status":"UP"}
```

You should see the new version and `UP`.

**Rollback** is the reverse: stop, put the old jar (or image tag) back, restore the backup **if** the new version changed stored data (an older server may not read what a newer one wrote, so going back may need the backup of section 13.2), start. Some upgrades make people sign in once more (after an upgrade that moved sessions to the server, cookies from before carry no session); the notes say so.

### 13.9 Take something out, safely

Sooner or later you retire a pack, a connector or a BI file. Deleting the folder works, and Drishti notices; **Admin → Artifacts** is the careful way, because it first tells
you what would stop working and never deletes anything. (The pictures below are from a small scratch site: a pack `lab-base` that a second pack builds on, a connector the pack
reads, a dataset over its data and a report on that dataset, and a connector nothing uses; ports 18936 and 17936.)

![Admin, Artifacts: every pack, connector and BI file with its status, origin and version; Disable and Uninstall on each row](guides/img/artifacts/01-list.jpg)

Press **Uninstall…** on `lab-base`:

![The uninstall dialog for lab-base: the child pack, the connector only it uses, the dataset and the report; Disable instead is the button offered](guides/img/artifacts/02-refused.jpg)

You should see the list of what depends on the pack, and **no Uninstall button**: only **Disable instead**. (A script that asks the server to uninstall gets `409 DRS-5041` with
the same list.) Choose **Disable instead**; the server says the child pack builds on it, so tick *Also disable the packs that build on it* and **Disable**: both rows read
*disabled*, the folders are untouched, and **Enable** puts them back. Now press **Uninstall…** on the connector nothing uses:

![The uninstall dialog for scratch-conn: nothing depends on it; it is moved to the archive and can be restored](guides/img/artifacts/04-uninstall-unused.jpg)

You should see *Nothing depends on scratch-conn*. **Uninstall** moves its file to `data/uninstalled/<time>-connector-scratch-conn/`; the connector stops, and the **Uninstalled** tab
lists it with who did it and what depended on it. **Restore** moves it back and the connector starts again. Archives older than 30 days (`drishti.admin.uninstalled-keep`) are removed
once a day; **Delete permanently** needs the name typed. Everything above is in the audit log as `artifact-*` events, refusals included. The whole page, the API and the codes
(`DRS-5040` to `DRS-5044`) are in [OPERATIONS_GUIDE.md section 18](guides/OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely); no API token can do any of it.

---

*Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
Proprietary and confidential. Unauthorised copying, use or distribution is prohibited.*

### A second site for GenUI code panels (only if you turn the code layer on)

Skip this unless `drishti.genui.layers` includes `code`. Code panels of an application run in a sandbox frame on a second https site.

1. Give the console a second host name (for example `sandbox.example.org`) with its own certificate, on the same proxy, passing `Host` through.
2. Set `drishti.genui.sandbox.origin: https://sandbox.example.org` and `drishti.genui.sandbox.console.origin: https://drishti.example.org`; keep
   sign-in on, with a sign-in secret of at least 32 bytes.
3. Restart. Check **Admin → Health**: the row `genui.sandbox` says the sandbox is available, or why not.

The rules of the sandbox are in [GENUI_GUIDE.md section 13](guides/GENUI_GUIDE.md#13-applications-a-folder-of-pages-versions-review); the proxy
notes in [OPERATIONS_GUIDE.md section 11.3](guides/OPERATIONS_GUIDE.md#113-tls-and-the-reverse-proxy).

---

## Known limitations and workarounds

Each item says what you see and what to do; commands are given for Linux and for PowerShell.

### Building a module from the quickstart

Name the framework folder by its full path, for the module's conformance step and for Maven alike.

```bash
cd greet && DRISHTI_HOME="$(cd .. && pwd)" mvn -s ../sdk/settings.xml -Ddrishti.home="$(cd .. && pwd)" verify
```

```powershell
cd greet
$env:DRISHTI_HOME = (Resolve-Path ..).Path
mvn -s ..\sdk\settings.xml "-Ddrishti.home=$env:DRISHTI_HOME" verify
```

### Building an application beside the engine it needs

Install the engine repository the application needs into your own Maven local repository (a named folder, `<maven-repo>`), then build the application against that same repository. Rupaka's build reads the same folder through `DRISHTI_LOCAL_MAVEN_REPO`, an application's through `--maven-repo`. Without the engine in it, the application's build stops with "Could not find artifact <engine group>:<engine artifact>:jar:..."; a separate, empty Maven repository does not work either, because the engine built into it cannot use the SDK's bills of materials there ("drishti-api-bom ... present, but unavailable"). The application's own guide names its engine repository and the options of its `tools/app.py`.

```bash
(cd <engine repository>/java && ./mvnw clean install -DskipTests)
cd <application repository>
python3 tools/app.py --framework <framework> --<engine>-home <engine repository> --maven-repo <maven-repo> check
python3 tools/app.py --framework <framework> --<engine>-home <engine repository> --maven-repo <maven-repo> build
python3 tools/app.py --framework <framework> --<engine>-home <engine repository> --maven-repo <maven-repo> pack
```

```powershell
Push-Location <engine repository>\java; .\mvnw.cmd clean install -DskipTests; Pop-Location
Set-Location <application repository>
$repo = "$env:USERPROFILE\.m2\repository"
py -3.13 tools\app.py --framework <framework> --<engine>-home <engine repository> --maven-repo $repo check
py -3.13 tools\app.py --framework <framework> --<engine>-home <engine repository> --maven-repo $repo build
py -3.13 tools\app.py --framework <framework> --<engine>-home <engine repository> --maven-repo $repo pack
```

### A date's build has a time limit

The first risk answer of a large date is built inside the request, and a build may take at most 600 seconds (`DRISHTI_MARKET_RISK_REQUEST_SECONDS`). A build that reaches the limit is ended and nothing is kept, so the next ask starts it again. The nightly preparation keeps to the same limit. For very large dates raise it, then restart:

```bash
export DRISHTI_MARKET_RISK_REQUEST_SECONDS=900
```

```powershell
$env:DRISHTI_MARKET_RISK_REQUEST_SECONDS = "900"
```

A page stops waiting for a risk answer after one minute (two for some pages). Open the page again a little later.

### Many people on live pages

The console keeps a pool of connections to the server (`backend.pool_size`, 512 per console process, four processes by default); the sizing rule is in [the operations guide, section 5.6a](guides/OPERATIONS_GUIDE.md#56a-sizing-the-consoles-connections-to-the-server).

- **Linux:** the console service needs `LimitNOFILE=65536` (the shipped service file sets it; check it if you start the console another way: `grep 'Max open files' /proc/<console pid>/limits`).
- **Windows:** a console with several processes can watch about 512 sockets per process, browser connections included: plan for at most about 250 live pages per process. Set `backend.pool_size` to 200, or run one process (`server.workers: 1`).

### Smaller limits in reports and the VaR cube

| What you see | What to do |
|---|---|
| A masked name is a dash in a chart | the name stays hidden; tables and exports show the mask. Mask the identifiers too if they reveal the names |
| A book that sits under two desks | give the hierarchy ids as the path, not the leaf |
| A very small bar in a chart | pick it in the table instead |
| A page that mixes live and lake tables shows a new lake load with the next live update | wait for the next live update, or reload |
| A person follows at most 100 distinct live questions (`drishti.model.mq.max-subscriptions-per-user`); past it a visual says "Too many live queries" | reload the page after closing others, or raise the setting |

### Preview and unsupported parts

- **Intraday P&L is a preview** and not for production use. Keep the stream off (`DRISHTI_VAR_PV_STREAM` off); files act only when a site loads a batch of run kind `INTRADAY`.
- **A whole lake on plain files cannot be configured:** a lake file that says `format: files` is refused. Use Delta or Iceberg; the File connector reading JSON Lines folders is a separate feature.
- **PostgreSQL and Aerospike lakes were not tested in this release.** Use them only after your own acceptance run.

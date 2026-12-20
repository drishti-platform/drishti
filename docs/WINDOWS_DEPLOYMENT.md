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
# Windows deployment walkthrough: the Drishti framework

One path, numbered, from a Windows PC with Java and Python to the Drishti framework running in your browser, single node and cluster, with the checks that
prove it. Every command is PowerShell. **No `.exe` is placed on the machine**: only Java (the Temurin ZIP, unpacked) and Python (`py`) are used, and every Drishti command is
`py -3.13 tools\drishti.py ...`. Nothing is installed for you: you run the two pip commands yourself, from a wheel pack. A PDF copy is
[WINDOWS_DEPLOYMENT.pdf](WINDOWS_DEPLOYMENT.pdf). The reference this walkthrough follows is the [Deployment and QA guide](DEPLOYMENT_AND_QA_GUIDE.md) (every option, macOS, services, production).

**The applications have their own walkthroughs**, which start from the framework you build here and do not repeat its steps:

| Application | Walkthrough |
|---|---|
| Drishti Rūpaka (the `rupaka` module on its own) | [WINDOWS_DEPLOYMENT.md](https://github.com/drishti-platform/drishti-rupaka/blob/main/docs/WINDOWS_DEPLOYMENT.md) |
| Each domain application (listed in the row of your release in [COMPATIBILITY.md](https://github.com/drishti-platform/drishti-platform/blob/main/COMPATIBILITY.md)) | `docs/WINDOWS_DEPLOYMENT.md` in its repository |
| The GenUI sample | [WINDOWS_DEPLOYMENT.md](https://github.com/drishti-platform/drishti-genui-sample/blob/main/docs/WINDOWS_DEPLOYMENT.md) |

**What is released when.** Each release is a set of repositories at tags; the row of your release in
[COMPATIBILITY.md](https://github.com/drishti-platform/drishti-platform/blob/main/COMPATIBILITY.md) names the tag of each one. Where a step needs a tag it says **From a release**;
**From unreleased source** is the same step on a branch, and the tag changes nothing else in the step. In the commands, `<release>` is the release name (for example the one in the file names on the release page).

**Conventions.** `C:\drishti-platform` is the platform folder (one folder per repository), `C:\drishti-platform\drishti` the install folder (`<drishti>`),
`C:\drishti-wheels` the unpacked wheel pack, `C:\jdk-25` Java. Change a path everywhere or nowhere. Open **one PowerShell window** and use it for the whole walkthrough: the
variables of steps 2 and 7 live in that window only (nothing is written to the registry but the settings you may choose in step 2).

## 1. Check the two things you need

You need **Java 25** (a 64-bit JDK) and **Python 3.13** with the `py` launcher, 64-bit, and nothing else.

```powershell
java -version                 # openjdk version "25.…"  (if java is not found, step 2 names the folder)
py -3.13 --version            # Python 3.13.x
```

If Java is missing: unzip the **Temurin 25 ZIP** (adoptium.net) to `C:\jdk-25` (no installer, no `.exe` of ours). If Python 3.13 is missing, ask for the
python.org installer once (it adds `py`); Drishti never makes a virtual environment and never installs a library itself. Disk: 20 GB free on the drive of `C:\drishti-platform`
(the build, the demo lake and the engines' working files). Ports 18480 and 17480 free (and 18791, 18792 for the cluster of step 12).

## 2. This window: the Java and the Maven settings

```powershell
$env:JAVA_HOME = "C:\jdk-25"
$env:DRISHTI_JAVA_HOME = "C:\jdk-25"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```

*You should see* `openjdk version "25...`. To make the Java choice permanent (the only variable worth keeping): `setx DRISHTI_JAVA_HOME "C:\jdk-25"`, then open a new window.
Never set `DRISHTI_HOME`, `DRISHTI_DATA_DIR` or `DRISHTI_MODULES_HOME` permanently: the settings file of step 7 names the folders.

**Behind a company network that re-signs HTTPS** (Maven says `PKIX path building failed`): let Java trust the Windows store, in this window and in new ones:

```powershell
$env:MAVEN_OPTS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
setx MAVEN_OPTS "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
```

## 3. Get the release

**From a release**, two files come from the release page of
<https://github.com/drishti-platform/drishti-platform/releases> (the release you choose, normally the newest): the source bundle and the Windows wheel pack, with their checksum file.

| File | What it holds |
|---|---|
| `drishti-platform-<release>-source.zip` | every repository at its tag, `build_all.py`, `platform.yaml`, `COMPATIBILITY.md`, `SHA-256SUMS`; the pinned Lake wheel is in `drishti\lib\wheels` |
| `drishti-platform-<release>-wheels-windows-x64-py313.zip` | every Python library the console and the server's Python work need, as wheels, for Python 3.13 |

```powershell
cd "$env:USERPROFILE\Downloads"
Get-FileHash -Algorithm SHA256 drishti-platform-<release>-source.zip, drishti-platform-<release>-wheels-windows-x64-py313.zip | Format-Table Hash, Path
```

*You should see* each hash equal to its line in the release's checksum list. Then unpack (the folder names below are the ones the rest of this walkthrough uses):

```powershell
Expand-Archive "$env:USERPROFILE\Downloads\drishti-platform-<release>-source.zip" -DestinationPath C:\drishti-platform
Expand-Archive "$env:USERPROFILE\Downloads\drishti-platform-<release>-wheels-windows-x64-py313.zip" -DestinationPath C:\drishti-wheels
dir C:\drishti-platform
dir C:\drishti-wheels | Select-Object -First 5
```

*You should see* in `C:\drishti-platform` the folders `drishti`, `drishti-tools`, `drishti-rachana`, `drishti-lake`, `drishti-elements`, `drishti-api`, `drishti-ai` and
`drishti-platform-engines` beside `build_all.py`, `pom.xml`, `platform.yaml` and `COMPATIBILITY.md`; in `C:\drishti-wheels` many `.whl` files and a `README.txt` directly (not in a sub-folder: if the
zip made one, move its contents up). Leaving a zip zipped is the commonest reason step 6 fails.

**From unreleased source**, take a branch instead: the release owner makes the source bundle from it (`py -3.13 make_bundle.py --release <release>`, in the index repository), or, on a machine that already has `git`:
`git clone https://github.com/drishti-platform/drishti-platform.git C:\drishti-platform\drishti-platform`, then `cd C:\drishti-platform\drishti-platform` and
`py -3.13 clone_all.py --develop --branch <branch>` (it clones the other repositories beside it, in `C:\drishti-platform`; the Lake wheel is then built by you with `uv`, [QUICKSTART_DEVELOPERS.md section 2](QUICKSTART_DEVELOPERS.md#2-build)).
Installing git is itself a program to place: on the QA machine use the bundle.

## 4. Build the products and the server

One command builds, in order, tools, Rachana, Lake, Drishti Math, the API, Drishti AI, the platform engines and then Drishti itself (the server jar into `drishti\lib`, the stock modules into
`drishti\modules`). Each repository carries Maven as `mvnw.cmd`, which fetches Maven's own ZIP once (no installer). It takes 30 to 60 minutes the first time.

```powershell
cd C:\drishti-platform
py -3.13 build_all.py --skip-tests
```

*You should see* Maven's progress and, last, `all built`. Then:

```powershell
dir C:\drishti-platform\drishti\lib
dir C:\drishti-platform\drishti\lib\engines
dir C:\drishti-platform\drishti\modules
```

*You should see* `drishti-server-<revision>-exec.jar` in `lib` (the revision is the line `-Drevision=` of `drishti\.mvn\maven.config`; `py -3.13 drishti\tools\version.py` prints it),
**three** engine JARs in `lib\engines` (`engine-capacity-…`, `engine-indicators-…`, `engines-python-…`; the pivot engine is inside the server) and four `.dmod` packages in `modules`
(`external_data`, `market_data`, `news_and_events`, `reference_data`) with `first-party.yaml`. If Maven stops, the last `[ERROR]` line says why; a window that still runs the server of an
earlier build locks its jar: stop it first (`py -3.13 tools\drishti.py stop all`).

### 4a. The module SDK (only for an application)

An application is built against this exact framework through its SDK folder, made once from the build above. Skip this step for the framework alone.

```powershell
cd C:\drishti-platform\drishti
py -3.13 tools\drishti.py build sdk --framework
dir C:\drishti-platform\drishti\sdk
```

*You should see* a closing line `… file(s) in …\sdk\repo; the parent pom in …\sdk\drishti-module-parent` and, in `sdk`, `settings.xml`, `repo`, `drishti-module-parent`, `harness`, `schemas` and `typings`. It copies the pinned products from Maven's local repository, which step 4 filled
(`$env:USERPROFILE\.m2\repository`): a `Non-resolvable import POM` here means step 4 did not finish. Needs the Python libraries of step 6 only for later steps; run it before or after step 6.

## 5. Check the Lake wheel

```powershell
cd C:\drishti-platform\drishti
py -3.13 tools\lake\lakewheel.py
py -3.13 tools\sdkwheel.py
```

*You should see* `pinned: Lake v…` and `wheel: …drishti_lake-….whl (ok)`, then `pinned: Drishti API …` and
`wheel: …drishti_client-….whl (ok)`. Both are pure-Python wheels (zip files of Python source): nothing to run, no `.exe`.

## 6. Install the Python libraries (you run these two commands, once)

Drishti installs nothing into your Python. The two commands read the unpacked wheel pack, never the internet:

```powershell
cd C:\drishti-platform\drishti\drishti-console
py -3.13 -m pip install --no-index --find-links "C:\drishti-wheels" -r requirements.txt
py -3.13 -m pip install --no-index --find-links "C:\drishti-wheels" -r ..\config\compute\locks\python.lock
```

*You should see* `Successfully installed …` (or `Requirement already satisfied`). A pip error `401`, `403` or `No matching distribution` means the `--no-index --find-links "C:\drishti-wheels"` part was left
out or the wheels zip is not unpacked there. If your `py -3.13` is shared with other work that needs other versions of pandas and pyarrow, install a second Python 3.13 for Drishti
and use it everywhere below (`py -3.13` becomes its full path).

## 7. Setup

```powershell
cd C:\drishti-platform\drishti
py -3.13 tools\drishti.py setup
```

*You should see* lines `[  ok]` or `[made]` and, last, **`Drishti is ready.`** It made `$env:USERPROFILE\drishti-envs\dev.ini` (the settings file, with this machine's paths), the data folder
`C:\drishti-platform\drishti\data` and the JVM option files; it wrote the path of the Python it ran with as `drishti.python`. Anything `[FAIL]` names the fix; run `setup` again. An older `dev.ini`
of another copy is moved into `$env:USERPROFILE\drishti-envs\replaced-<date>`, never deleted. From here on every command takes the settings file, named `$S` below (this window only):

```powershell
$S = "$env:USERPROFILE\drishti-envs\dev.ini"
```

## 8. The demo lake

```powershell
py -3.13 tools\drishti.py --settings $S lake demo --engine java
```

*You should see* `lake writer: java (asked for)`, a line per table, then `Demo lake ready: … tables …` (a few minutes; the committed test data is a few tens of MB).

## 9. Start the server and the console

```powershell
py -3.13 tools\drishti.py --settings $S start all --demo
py -3.13 tools\drishti.py --settings $S status
```

*You should see* `server: up on http://<host>:18480`, `console: up on http://<host>:17480` and, from `status`, `server … running 18480 UP` and `console … running 17480 UP`. `--demo` is a QA profile with
development secrets: not for production. The Windows firewall may ask once whether Java may accept connections: allow **private networks**.

### If pages show 404 after a fresh install

The server takes today's date as the business date, and the demo lake ends on an earlier business date (`py -3.13 tools\drishti.py --settings $S lake status --lake demo` shows it), so a page or call for today finds no data and answers 404. Stop the stack, set the business date in this window, and start again:

```powershell
py -3.13 tools\drishti.py --settings $S stop all
$env:DRISHTI_BUSINESS_TODAY = "<the lake's newest business date, yyyy-MM-dd>"
py -3.13 tools\drishti.py --settings $S start all --demo
```

*You should see* the pages and calls answer for that date. The setting lasts for this PowerShell window: set it again in a new window before `start`.

**Many live pages.** On Windows, a console with several processes (4 by default) can watch about 512 sockets per process (a limit built into Python's `select`), browser connections included. Plan for at most about 250 live pages per process: set `backend.pool_size` to 200, or `server.workers: 1`. More in [the operations guide, section 5.6a](guides/OPERATIONS_GUIDE.md#56a-sizing-the-consoles-connections-to-the-server).

## 10. Open the console and run the acceptance check

1. In a browser open `http://<host>:17480`, where `<host>` is the machine's real address (`ipconfig`, the IPv4 line), not `localhost`.
2. Sign in as `drishti-dev-admin`, password `drishti-dev-admin123`. *You should see* Home with its cards answering from the demo lake.
3. Open **Admin → Modules**: `market_data`, `reference_data`, `external_data` and `news_and_events` on. **Admin → Engines**: `pivot`, `capacity` and `indicators` on; with no OpenBLAS on the
   machine (the usual case on Windows) the card says `java` and why, and the results are the same.
4. Then the end-to-end check:

```powershell
py -3.13 tools\drishti.py --settings $S doctor --acceptance
```

*You should see* one line, `PASS  Drishti acceptance: about product Drishti and about version … and home /t answers; http://<host>:18480 is UP, console http://<host>:17480 answers, signed in as drishti-dev-admin`, and exit code 0.
That is the framework's stock check, and it is all a framework with no application installed has. With an application installed, its own check runs too; when its modules are loaded but `DRISHTI_TOKEN_SECRET` is not set in
this window, the line says `PASS (kernel only; application check skipped)` and names the missing variable: the application's walkthrough sets it.

## 11. The QA checklist (short)

Tick each. The full list of the framework is [section 10 of the Deployment and QA guide](DEPLOYMENT_AND_QA_GUIDE.md#10-the-qa-checklist).

| ☐ | Check | You should see |
|---|---|---|
| ☐ | `py -3.13 tools\drishti.py --settings $S doctor` | `doctor: 0 red` (a yellow line that no token was given is normal here) |
| ☐ | `(Invoke-WebRequest http://<host>:18480/actuator/health -UseBasicParsing).Content` | `{"status":"UP",…}` |
| ☐ | the console's Home | cards with numbers, no error banner |
| ☐ | **Admin → Health** | green; no red line |
| ☐ | **Admin → Modules** and **Admin → Engines** | as step 10 |
| ☐ | a module-off check: **Admin → Modules**, switch `news_and_events` off, restart (`stop all`, `start all --demo`), open one of its pages | the page answers in words that the module is off (`DRS-1025`), not a blank or a stack trace; switch it on and restart |
| ☐ | `py -3.13 tools\drishti.py --settings $S status` | server and console `running … UP` |
| ☐ | `stop all` (step 13), then `status` | nothing runs |

## 12. A cluster of three servers (optional)

Three servers (18480, 18791, 18792) acting as one, and the console (17480), from the framework's stock cluster file. The first start makes the cluster's secrets and node folders beside the file.

```powershell
py -3.13 tools\drishti.py --settings $S start cluster
py -3.13 tools\drishti.py --settings $S status --cluster deploy\stack\stack.yaml
```

*You should see* each node `UP` and each seeing the others as members. Stop it with `py -3.13 tools\drishti.py --settings $S stop cluster`. The
stock file runs the stock modules only (no `lakes:`); an application that needs lakes on every node brings its own cluster file, which you name with `--cluster <file>` (the application's walkthrough shows it). Run
**either** `start all` **or** `start cluster`, not both: they share the ports 18480 and 17480.

## 13. Stop, and upgrade

```powershell
py -3.13 tools\drishti.py --settings $S stop all          # or: stop cluster
py -3.13 tools\drishti.py --settings $S status
```

*You should see* `console: stopped (pid …)` then `server: stopped (pid …)`. **Upgrade** to a later release: stop, unpack the new source bundle into a new folder beside the old one, repeat steps 4 to 8 there, **move aside every `.dmod` in
`modules\` that the new release does not ship** and the old data the release names ([section 4.1 of the Deployment and QA guide](DEPLOYMENT_AND_QA_GUIDE.md#41-upgrading-an-older-install-start-from-clean-state)),
start, and run step 10 again. Your settings file and your data folder stay.

## 14. When something stops

| You see | Why, and the fix |
|---|---|
| `py` is not recognised | Python 3.13 is not installed with the launcher: ask for the python.org installer, tick the launcher |
| `Drishti needs Java 25` | `JAVA_HOME` names an older Java: step 2 in this window |
| Maven: `PKIX path building failed` | the company network re-signs HTTPS: the `MAVEN_OPTS` line of step 2 |
| `setup` says `[FAIL] libraries …` | step 6's two commands have not run in this Python, or the wheels zip is not unpacked in `C:\drishti-wheels` |
| `start` says the console's Python lacks libraries | the same: run step 6 with the Python that `drishti.python` names |
| port 18480 or 17480 in use | something else holds it: `status`, then `stop all`; or name other ports: `start all --demo --server-port 18580 --console-port 17580` |
| `404` on a page after an upgrade | an older `.dmod` is still in `modules\`: step 13 |
| a page answers `404` on a fresh install | the lake ends before today: the note after step 9 (`DRISHTI_BUSINESS_TODAY`) |
| the console shows no data | the demo lake is not built (step 8) or the server was started without `--demo` |
| a server will not start and names a `.dmod` as stamped for another build | `modules\` holds packages of another jar: build again (step 4) |

More: [Deployment and QA guide, section 12](DEPLOYMENT_AND_QA_GUIDE.md#12-troubleshooting).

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

### Building Banking beside Risk

Install Drishti Risk into your own Maven local repository (`~/.m2/repository`; on Windows `%USERPROFILE%\.m2\repository`), then build Banking against that same repository. Rupaka's build reads the same folder through `DRISHTI_LOCAL_MAVEN_REPO`, Banking's through `--maven-repo`. Without Risk in it, Banking's build stops with "Could not find artifact com.ash.drishtiplatform.risk:risk-quant:jar:..."; a separate, empty Maven repository does not work either, because Risk built into it cannot use the SDK's bills of materials there ("drishti-api-bom ... present, but unavailable").

```bash
(cd drishti-risk/java && ./mvnw clean install -DskipTests)
cd drishti-banking
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository check
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository build
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository pack
```

```powershell
Push-Location drishti-risk\java; .\mvnw.cmd clean install -DskipTests; Pop-Location
Set-Location drishti-banking
$repo = "$env:USERPROFILE\.m2\repository"
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo check
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo build
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo pack
```

### A date's build has a time limit

The first VaR of a large date is built inside the request, and a build may take at most 600 seconds (`DRISHTI_MARKET_RISK_REQUEST_SECONDS`). A build that reaches the limit is ended and nothing is kept, so the next ask starts it again. The nightly preparation keeps to the same limit. For very large dates raise it, then restart:

```bash
export DRISHTI_MARKET_RISK_REQUEST_SECONDS=900
```

```powershell
$env:DRISHTI_MARKET_RISK_REQUEST_SECONDS = "900"
```

A page stops waiting for a VaR answer after one minute (two for some pages) while the server goes on building the date. Open the page again a little later.

### Many people on live pages

The console keeps a pool of connections to the server (`backend.pool_size`, 512 per console process, four processes by default); the sizing rule is in [the operations guide, section 5.6a](guides/OPERATIONS_GUIDE.md#56a-sizing-the-consoles-connections-to-the-server).

- **Linux:** the console service needs `LimitNOFILE=65536` (the shipped service file sets it; check it if you start the console another way: `grep 'Max open files' /proc/<console pid>/limits`).
- **Windows:** a console with several processes can watch about 512 sockets per process, browser connections included: plan for at most about 250 live pages per process. Set `backend.pool_size` to 200, or run one process (`server.workers: 1`).

### Smaller limits in reports and the VaR cube

| What you see | What to do |
|---|---|
| Drilling down a date in a chart shows `DRS-9020` | the chart is ordered by its date (the default); order it by its measure. No wrong figure is shown. Among the shipped Banking reports this is the cashflow ladder |
| A masked name is a dash in a chart | the name stays hidden; tables and exports show the mask. Mask the identifiers too if they reveal the names |
| A book that sits under two desks | give the hierarchy ids as the path, not the leaf |
| A very small bar in a chart | pick it in the table instead |
| A page that mixes live and lake tables shows a new lake load with the next live update | wait for the next live update, or reload |
| A person follows at most 20 visuals; a visual says "Too many live queries" | reload the page after closing others |

### Preview and unsupported parts

- **Intraday P&L is a preview** and not for production use. Keep the stream off (`DRISHTI_VAR_PV_STREAM` off); files act only when a site loads a batch of run kind `INTRADAY`.
- **A whole lake on plain files cannot be configured:** a lake file that says `format: files` is refused. Use Delta or Iceberg; the File connector reading JSON Lines folders is a separate feature.
- **Inserting a library fragment in the Studio** is refused with `RCH-2008` unless the report is at language level 1.8: under Advanced change its first line to `rachana: 1.8` and insert again.
- **PostgreSQL and Aerospike lakes were not tested in this release.** Use them only after your own acceptance run.

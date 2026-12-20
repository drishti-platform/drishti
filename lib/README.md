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
# lib: Drishti's own jars

Every jar sits under the install folder, every piece of data under the data folder.

- `<home>/lib` holds Drishti's own jar(s): shipped with a release and replaced on an upgrade (made by `python tools/drishti.py build jar`,
  which builds with Maven and copies the server's exec jar here). Every tool and script finds the server jar in this one folder;
  `--jar FILE` names another for a one-off run. The tools refuse when this folder holds more than one Drishti server exec jar, or one whose version is not this install's (`build jar` replaces the old one).
- `<home>/lib/drishti-server-exec.jar` is the same jar under a name that does not change with the version (a hard link, or a copy where
  the file system has none), written by the same build: `drishti.py start server` (the PyCharm server launchers) runs it, and IntelliJ attaches its debugger to that server. `lib/server.args` in a service install or an image
holds the server's JVM options (`deploy/jvm/*.args`, generated from the function `drishti.py start server` runs). The tools never read it
  (their pattern `drishti-server-*-exec.jar` does not match it).
- `<home>/lib/drishti-server-exec.jar.build.json` says what that jar was built from: its SHA-256, the git commit, and `clean`: whether the checkout was exactly that commit
  while it was built (the files that differed are listed). Written by the same build; `commit` is empty where the install is no git checkout.
- `<home>/lib/ext` holds YOUR jars (JDBC drivers, connector plugins, a company's own libraries): kept on an upgrade, read by the server
  at start (`drishti.lib.path`, `DRISHTI_LIB_PATH`; see below). A Drishti server jar put there is skipped.
- `<home>/lib/engines` holds engine JARs (`drishti.engine-lib.path`; see lib/engines below): each read at start in its
  own class loader, kept on an upgrade. An engine JAR put in `lib/ext` is skipped.

An upgrade replaces the Drishti jar in `<home>/lib` only and keeps `lib/ext` and `lib/engines`. Jars found in `<data>/lib` are moved
once into `lib/ext` at the next start; Admin → Health says so.

- `<home>/lib/wheels` holds the `drishti_lake-<version>-py3-none-any.whl` wheel (Drishti Lake's Python path: the load rules, the Python
  loader, the archive guards, the launcher of its Java tools). The first pip command (`requirements.txt`, whose `--find-links ../lib/wheels` finds it; the source zip and the wheel pack carry the same wheel) installs it from here (a
  pure-Python wheel: the same on Linux, macOS and Windows, no executable). Where it is not installed the tools put this wheel on their path
  (`tools/lake/lakewheel.py`), only the wheel `lib/lake-wheel.pin` names (version and SHA-256 checked; never the newest file); for development `LAKE_PYTHON` names the product's `python` folder instead. Replaced on an upgrade.
- `<home>/lib/wheels` also holds the `drishti_client-<version>-py3-none-any.whl` wheel (the Drishti API's Python part: `drishti_client`,
  `drishti_flight` and the SDK `drishti_sdk`, which the console and the tools read settings and the product version with), pinned the same
  way by `lib/api-wheel.pin` (ref, version, SHA-256) and named in `requirements.txt` (`drishti-client==<version>`). Where it is not
  installed the tools put it on their path (`tools/sdkwheel.py`; both wheels go through the one finder `tools/wheelpin.py`); for
  development `DRISHTI_API_HOME`, when set, names a drishti-api checkout whose `python` folder is used instead. Standard library only, no
  executable: the same on Linux, macOS and Windows.

## lib/ext: your jars

`<home>/lib/ext` is the site's shared lib folder (`drishti.lib.path`, `DRISHTI_LIB_PATH`; this folder is the default): JDBC drivers, connector plugins and a company's own libraries. Every jar here is read once, at start, into one lib class loader under the kernel's; connectors and modules see it, and it never replaces a kernel class. Restart the server after a change. Admin → Health lists each jar with its SHA-256.

An upgrade keeps this folder; Drishti's server jar never goes here (one found here is skipped with a warning). Jars found in `external_lib/java` are moved here once, listed in `moved-<date-time>.bak`. Only administrators should be able to write here: what is in it runs inside the server. The repository keeps the folder empty apart from `.gitignore`. Details: docs/guides/ADMIN_GUIDE.md section 22.1.

## lib/engines: engine JARs

The build and the release bundle put the domain application's two engine JARs (`drishti-<app>-market-<version>.jar`, `drishti-<app>-counterparty-exposure-<version>.jar`) here: risk measure runs in the module's own code as shipped and asks these engines when `DRISHTI_VAR_ROUTE=engine` / `DRISHTI_VAR_CONSUMERS_ROUTE=engine`. An upgrade replaces these two (any older `drishti-<app>-*.jar` goes) and keeps every other JAR.

An engine JAR is built outside Drishti against drishti-api's `engine-api` (engine API 0.1.1; an engine whose descriptor says an older API than its classes use is refused), read once at start in a class loader of its own, and sees
only the platform packages the server provides and its own classes. Each engine is bound from `config/engines/<id>.yaml`; Admin → Engines
lists each JAR with its SHA-384, its engines and versions. A JAR that references `System.exit`, `Runtime.exit` or `Runtime.halt` is refused at discovery (`ENG-1018`). Restart after a change. Only administrators should write here: what is in it runs
inside the server (trust `folder`); under `drishti.engine-lib.trust: pinned` an engine also needs its version and SHA-384 in its engine file.
The build also places the three platform engines of drishti-platform-engines here (five JARs with Risk's two) (`engine-capacity`, `engine-indicators` and
`engines-python`, version from `drishti.engines.version`; the checkout is `drishti.engines.home`, default `../drishti-platform-engines`): the
packaging build stops with words when one is missing, and replaces an older JAR of these names. `engine-analytics` (the pivot engine) is not here: it is one copy on the class path.
The repository keeps the folder empty. Details: docs/architecture/ENGINES_IN_DRISHTI.md (section 8).

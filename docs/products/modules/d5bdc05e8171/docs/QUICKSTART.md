---
title: Module quickstart
audience: developers who want the short path
summary: "Create, check and deploy a Drishti module in ten steps, each linking to its chapter of the Module Developer Guide"
---
<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Module quickstart

Ten steps from nothing to a module in an install. The reasons, the options and the errors are in the [Module Developer Guide](MODULE_DEVELOPER_GUIDE.md).
Steps 1 to 6 run today for the example `book_library`; steps 8 to 10 follow the framework's guides and are to be walked on a server. The layout is the [folder standard](MODULE_STANDARD.md).

1. **Prepare** JDK 25, Maven with your own repository folder (a Python module with `engines.python` needs neither: only the server's exec jar and its Java runtime), the SDK folder `<Drishti home>/sdk` and `lib/drishti-server-<version>-exec.jar`, and the version in `sdk.pin`.
   `export JAVA_HOME=<JDK 25>  MAVEN_OPTS="-Dmaven.repo.local=<your Maven repository>"` ([chapter 2](MODULE_DEVELOPER_GUIDE.md#2-prepare-your-environment)).
2. **Name it**: lower case letters, digits and underscores, at least one letter (`book_library`; a Python module ends in `_py`); unique words and id prefixes ([chapter 3](MODULE_DEVELOPER_GUIDE.md#3-naming)).
3. **Copy the example**: `cp -r examples/book_library modules/<your_id>` and rename the id inside, or start from the archetype, or by hand ([chapter 4](MODULE_DEVELOPER_GUIDE.md#4-create-a-module)).
4. **Describe your data**: edit `tools/build_content.py` (kinds as field tables, words, presets, models, glossary) and `tools/generate_data.py` ([chapters 5 to 8](MODULE_DEVELOPER_GUIDE.md#5-data)).
5. **Generate**: `python3 modules/<id>/tools/build_content.py` writes the pack, contracts, Sutras, lens, Home, BI, console plugin, CLI group, `functions.yaml`, the poms, documents and sample data, and checks the sample; then `python3 tools/test_module_layout.py --report` must show your module with no failing rule.
6. **Check the data**: `python3 tools/drishti.py <id> verify` ([chapter 5](MODULE_DEVELOPER_GUIDE.md#53-load-into-delta-and-read-through-the-delta-connector)).
7. **Build and check the package** (the SDK accepts `landing:`; no staging by hand): `python tools/conformance.py --home <home> [--m2 <maven repository>] <id>...` stages a copy in a temporary folder, puts the packages a module `requires:` beside it, and runs `mvn verify` (validate, pack, C1 to C18), or, for a module whose engines are `engines.python` (no pom), the server's own `module pack` and `module verify --conformance`; no ids = every module
   ([chapter 11](MODULE_DEVELOPER_GUIDE.md#11-build-pack-and-check); fixes in [chapter 15](MODULE_DEVELOPER_GUIDE.md#15-troubleshooting)).
8. **Deploy**: `cp target/dmod/<id>-<version>.dmod <Drishti home>/modules/`; in your `<app>.ini` set `drishti.modules.<id>.enabled=true` and name the module in your distribution; restart
   ([chapter 12](MODULE_DEVELOPER_GUIDE.md#12-deploy-into-an-install)).
9. **Load the data**: `python3 tools/drishti.py <id> build --lake <lake folder>`, then check Admin, Modules, the landing Home, a word (`<WORD> <id> <GO>`), Help
   ([12.5 and 12.6](MODULE_DEVELOPER_GUIDE.md#125-load-its-data)).
10. **Release**: bump the version in `module.yaml` and the README front matter, regenerate the poms (`python3 modules/<id>/tools/build_content.py`), update the catalogue row, tag `<id>/<version>`
    ([chapters 13 and 14](MODULE_DEVELOPER_GUIDE.md#14-release)). To upgrade or remove an installed module: replace or delete the file and restart ([12.7](MODULE_DEVELOPER_GUIDE.md#127-upgrade-and-remove)).

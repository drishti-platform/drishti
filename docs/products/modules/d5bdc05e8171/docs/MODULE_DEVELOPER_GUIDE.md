---
title: Module Developer Guide
audience: developers who create, check and deploy a Drishti module
summary: "From an empty folder to a module running in a Drishti install: layout, manifest, data, BI, UI, commands, Python, documents, checks C1 to C18, deploy, test, release, troubleshooting, with one worked example"
---
<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Module Developer Guide

You read this guide once, then you can **create a module, check it and deploy it** into a Drishti install. Every key and command below was read from the
framework's code (`DmodManifest`, `ModuleConformance`, `ModuleCli`) and the output of `python tools/drishti.py module --help` of the release this guide goes with, and the
generators of this repository were run on the worked example. The Maven build and the conformance checks run through `tools/conformance.py`; the deploy chapter (12) is
the procedure of the framework's deployment, operations and admin guides.

Contents: 1 What a module is · 2 Prepare your environment · 3 Naming · 4 Create a module · 5 Data · 6 BI · 7 UI · 8 Commands ·
9 Pure-Python modules · 10 Documents every module needs · 11 Build, pack and check · 12 Deploy into an install · 13 Test · 14 Release ·
15 Troubleshooting · 16 Worked example: `book_library`.

**Choose your language.** The rules in this guide apply to every module. The logic of a module is written in one of:

| Language | Guide | Status |
|---|---|---|
| Python | [Python Module Developer Guide](PYTHON_MODULE_DEVELOPER_GUIDE.md) | available |
| Java | [Java Module Developer Guide](JAVA_MODULE_DEVELOPER_GUIDE.md) | available |
| Rust | [Rust Module Developer Guide](RUST_MODULE_DEVELOPER_GUIDE.md) | planned: the intended design only |

Ten-step short form: [QUICKSTART.md](QUICKSTART.md). The files of the example, complete: [EXAMPLE_BOOK_LIBRARY_FILES.md](EXAMPLE_BOOK_LIBRARY_FILES.md) and
`examples/book_library/`.

---

## 1. What a module is

A **module** is a package (`<id>-<version>.dmod`, a zip) that adds a capability to a Drishti install: data kinds and their contracts, pages,
command words, menus, BI models, help, and where needed code. It is installed by putting the file in the install's modules folder and
restarting; it is removed by taking the file out. The framework (the kernel) never changes for a module.

### 1.1 Content module or module with code

| Kind | What it holds | Example here | How its code runs |
|---|---|---|---|
| **Content module** | YAML, data, docs only: pack (kinds, contracts, Sutras), lake form, lens, Home, BI, console plugin, glossary, a CLI group file | `geography`, `energy_markets`, `book_library` | no module code on the server; the kernel draws the pages and the connector reads the data |
| **Module with Java** | the above plus `java/<project>/` (a Maven project): the `DrishtiModule` entry class, REST controllers, engines, `KindProvider`s | the framework's stock `market_data` | its own class loader in the server; manifest section `java:` |
| **Module with Python** | the above plus a Python package in `python/` whose engine classes the server's engine worker runs (`engines.python`; no Java, no pom) | `energy_analytics_py` | see chapter 9 |

Most modules are content modules. Start there: a module with no code can still have its own lens, Home page, BI models, words and help.

### 1.2 Shell module or add-on

Each catalogue row (`catalogue.yaml`) says `use: shell` or `use: add-on`.

- A **shell** module is useful alone in an empty Drishti (the *Drishti Shell*, the framework's empty distribution): `geography`, `energy_markets`, `book_library`.
- An **add-on** needs another module's data: `energy_analytics_py` requires `energy_markets` (`requires:` in `module.yaml`).
  A hard `requires:` means the module is refused when the other is missing; an `optional:` entry means "use it when present": the module starts
  without it and the feature that needs it says which data was not found.

### 1.3 The one-way rule

> Module projects can include and refer to core Drishti, but not the other way round.

- A module builds against the framework's **published SDK, pinned** in `sdk.pin`; it may link the framework's documents and run its tools.
- The framework never depends on, reads, names or links a module or the modules repository. (A framework test that needs a module uses the
  framework's own neutral fixture module.)
- A module **never writes into the framework or into an application.** It is installed into the app's own module folder, and everything
  it writes at run time goes under the install's data folder.
- Paths in module files are explicit: anchored to named roots (`${module.dir}`, `${lake.root}`, `${site.dir}`), never bare relative paths and never
  fixed folders.

### 1.4 What a module is not

A **capability** (pivot, BI, live tables, quality, compare, alerts) is framework machinery and stays in the framework; a module is *content*
for a domain over those capabilities. A module aggregates and compares what a customer or a public source supplies. **Drishti is not a valuation or
forecasting engine:** a figure that needs a model is shown as supplied, and a missing figure says exactly which data and attributes were not found.
An **engine** (compute) lives in `drishti-platform-engines` or `drishti-risk`; a module may ship a built engine and pin its version.

---

## 2. Prepare your environment

Nothing here is installed for you: the setup tools check and print the command, you run it.

| You need | Detail |
|---|---|
| **JDK 25** | Maven runs the framework's packer and verifier with *the Java that runs Maven*, so run Maven on a JDK 25 (`JAVA_HOME`); the parent compiles with `release 25`. |
| **The Module SDK** | A folder `<Drishti home>/sdk/` made from a framework checkout or release: `python3 tools/drishti.py build sdk` (options `--java-home DIR`, `--offline`, `--dry-run`). It holds `repo/` (a Maven file repository: the kernel API, `drishti-module-parent`, the archetype), `settings.xml` (that repository by absolute path) and `schemas/`. Maven runs `package`, never `install`. |
| **The server jar** | `<Drishti home>/lib/drishti-server-<version>-exec.jar`: the packer and the verifier are its `module` command. Version = the SDK's version. |
| **`sdk.pin`** | One line in this repository (the file holds the value): the SDK version every module here builds against. A module's `pom.xml` names `drishti-module-parent` at exactly this version. A module of your own repository pins its own. |
| **Maven** | `mvn` 3.9+. Use **your own Maven repository folder**, never the user default one: `export MAVEN_OPTS="-Dmaven.repo.local=<your own Maven repository folder>"`. The parent's plugins (`exec-maven-plugin`, `flatten-maven-plugin`, `maven-compiler-plugin`, `maven-surefire-plugin`, `maven-jar-plugin`) come from your own repository or mirror, not from the SDK; once they are in it, `mvn -o` works offline. |
| **`drishti.home`** | Only as `-Ddrishti.home=<Drishti home>` on the Maven command line. The parent never reads an environment variable for it, so a build never reads another install. |
| **Python 3** | The interpreter your install names. The generators of this repository need only the standard library. To run a module's CLI group (`drishti.py <group> ...`) the interpreter that runs `tools/drishti.py` needs the **Drishti Lake wheel** (`drishti_lake`, pinned in `lib/lake-wheel.pin`, the version `lib/lake-wheel.pin` names). |
| **Lake wheel** | Build it once: `uv build --wheel drishti-lake/python --out-dir <Drishti home>/lib/wheels` from a Lake checkout at the tag the pin names, or take it from a release bundle; `python tools/lake/lakewheel.py` checks it. A pure-Python wheel can sit first on `PYTHONPATH` without being installed. |
| **No auto-install** | `drishti.py setup` checks and prints the pip command; you run it. A module never installs a library: its `check` command prints what is missing and the command (chapter 9). No `.venv` is created for you, no public registry is used for shipped dependencies. |

Check the toolchain (verified against `KERNEL_AND_MODULES.md` section 8.1 and `DEVELOPER_GUIDE.md` section 1.6; the SDK folder and jar of
the version named in `sdk.pin` were used in the run for this guide):

```bash
export JAVA_HOME=<JDK 25 folder>
export MAVEN_OPTS="-Dmaven.repo.local=<your own Maven repository folder>"
export DRISHTI_HOME=<Drishti home>          # the folder with lib/ and sdk/
ls $DRISHTI_HOME/lib/drishti-server-*-exec.jar $DRISHTI_HOME/sdk/settings.xml
cat sdk.pin                                  # the version to put in a pom's parent
java -jar $DRISHTI_HOME/lib/drishti-server-*-exec.jar module      # prints the usage of the module tool
```

---

## 3. Naming

### 3.1 The id rule

A module id (`id:` in `module.yaml`, the folder, the class-loader name, the REST prefix `/m/<id>/`, the Maven `artifactId`) matches `^(?=.*[a-z])[a-z0-9_]{1,64}$`: lower case
letters, digits and underscores, at least one letter (lower case only, for case-insensitive file systems). A pure-Python module's id ends in `_py`; no other id does. Examples:
`book_library`, `energy_markets`, `energy_analytics_py`. The rule is the framework's one validator, `ModuleIds`, shared by the manifest check (V1) and the folder names;
The layout guard (`tools/test_module_layout.py`, rule L01) holds this repository to the underscore form.

Names that must be code names follow the id: the Java package is `com.ash.drishtiplatform.modules.<id>`, the CLI file `cli/<id>_cli.py`, the pytest files `tests/test_<id>_<topic>.py`.
The id names the module and everything of the module (pack, lens, Home, CLI group); the **domain** names its data (section 3.3).

### 3.2 Renaming ids

`tools/rename_ids.py` renames ids in one pass (`--plan` prints every change and changes nothing; `--apply` changes the files and renames the paths) with the map
`tools/id-renames.yaml`; `--apply` reads the id rule from a framework checkout (`--sdk-root`, or `DRISHTI_SDK_ROOT`). It was applied to this repository once; a repository of your own with older ids uses it the same way. Do not add hand-made aliases.

### 3.3 Words, prefixes and other names must be unique

| Name | Rule | Check |
|---|---|---|
| Command word (mnemonic), e.g. `LIBBK` | capitals and digits; unique across every installed module **and** the kernel's own words | `check_words` of `tools/modgen_fin.py` reads the other modules of this repository and the framework's contracts before generating; the kernel refuses a clash at load (V6): the newcomer is refused whole, never resolved by order |
| Pivot word, e.g. `LIBBRN` | same | same |
| Record id prefix, e.g. `BK-`, `LN-` | one prefix per kind, unique across modules (the console's graph recognises an id by its prefix) | `check_words` (a clash is real: `PPF-` was taken, so private_markets uses `PMP-`) |
| Route path alias | outside `/m/` only for Drishti-signed modules | V6 |
| Kind name | unique inside its pack; the lake table is `<domain>.<kind>` | contract check C8 |

**Kernel words and paths are reserved**: `PIVOT`, `BI`, `FUNC`, `FORM`, `HELP`, `WHAT`, `DATAMAP`, `EXPORT` and the others in
`KERNEL_AND_MODULES.md` section 9.9, and the paths `/t`, `/pivot`, `/bi`, `/build`, `/admin`, `/help`, `/data`, `/static`, `/m`, `/api`, `/embed`,
`/public`, `/healthz`, `/readyz`. Prefix your words with a short code of the module (`LIB...`).

The **domain** (`domain:`) is separate from the id: `book_library` has domain `library`, so its tables are `library.book` and `library.loan`, in
`${lake.root}/library/<kind>/`.

---

## 4. Create a module

### 4.1 Three ways to start

| Way | For | How |
|---|---|---|
| **This repository's generator** | a content module that is data first (most modules) | write a small specification, `modules/<id>/tools/build_content.py` (kinds as field tables) and a seeded sample-data generator; run `python3 modules/<id>/tools/build_content.py`. `tools/modgen.py` is the core (it reads the field tables of `docs/DATA_GUIDE.md` and writes pack, contracts, Sutras, lake form, needs, console plugin, lens, Home, BI, glossary, help, acceptance file, `module.yaml`, the poms and `functions.yaml`); `tools/modgen_fin.py` + `tools/docgen_fin.py` wrap it, take the field tables as one compact string per kind, write the sample data and the four documents, the CLI group and the `commands:` block, and check the sample against its own contracts. They were written for the finance batch but the wording is neutral; chapter 16 uses them for a library. |
| **The framework archetype** | a module with a Java part | `mvn -s <home>/sdk/settings.xml archetype:generate -DarchetypeGroupId=com.ash.drishtiplatform.framework -DarchetypeArtifactId=drishti-module-archetype -DarchetypeVersion=<sdk.pin> -DarchetypeRepository=file://<home>/sdk/repo -DgroupId=com.example.greet -DartifactId=greet -Dpackage=com.example.greet` (`DEVELOPER_GUIDE.md` section 1.6). It makes the one layout with `java/<artifactId>/`, a sample kind, page, guide and tests; `mvn verify` is green on the first run. |
| **By hand** | when you want full control | make the folders of section 4.2 and write the files; keep the layout names exact and run `python tools/test_module_layout.py --report`: the module passes with no allowance. |

There is no one-command scaffold in this repository: use the generator, the archetype or the by-hand layout.

### 4.2 The module layout

The folder standard is [MODULE_STANDARD.md](MODULE_STANDARD.md): the tree for content, Java and Python modules, the naming, `functions.yaml`, the poms,
the tools and the layout guard rules. This guide does not repeat it. Keep the folder names exact: a `homes/` file in a folder called `home/` is simply not read.

### 4.3 `module.yaml`

The manifest is read by `DmodManifest`: **an unknown top-level key refuses the whole module** (V1). Every key it knows:

| Key | Req. | Meaning | Example |
|---|---|---|---|
| `format` | yes | manifest format | `format: 1` |
| `id`, `version`, `title`, `about`, `domain` | yes | identity (section 3); semver; words for Admin and Help | `id: book_library` |
| `publisher` | yes | `{id, name, contact}` | `publisher: {id: example, name: Example Publisher}` |
| `licence.feature` | yes | the licence feature that unlocks it; `limits:` it understands | `licence: {feature: book_library}` |
| `landing` | yes (required from kernel API 1.0) | where the module opens: `home:<home id>`, `route:<route id>` or `sutra:<kind>`, one of its own package (check C17) | `landing: "home:book_library"` |
| `family`, `standalone`, `language` | no | for the module catalogue: `family:` one lower-case word (`energy`, `cross-domain`); `standalone:` true when useful alone, false for an add-on; `language:` `java`, `python` or `none` (an id ending `_py` is `python`, and only it) | `language: none` |
| `kernel`, `rachana`, `contracts`, `plugin-api`, `elements` | yes | version ranges it was built for (V3 checks those the host knows) | `kernel: ">=1.0 <2.0"`, `elements: ">=5.0 <6"` |
| `origin` | no | `first-party` or `third-party` (default). First-party is *claimed*, then verified against the install's `first-party.yaml`; a claim that does not verify loads as third-party | `origin: third-party` |
| `requires` | no | other modules with ranges; `optional:` ones used when present | `requires: {geography: ">=0.1 <1", optional: {market_data: ">=1.0 <2"}}` |
| `conflicts` | no | modules it cannot run beside | `conflicts: [old-library]` |
| `provides.kinds` | no | the kinds it owns, by pack | `provides: {kinds: {book_library: [book, loan]}}` |
| `packs` | no | `folder:` and `list:` | `packs: {folder: packs, list: [book_library]}` |
| `data.needs`, `data.sources` | no | the kinds it reads, with contract ranges; where its data comes from (`public`, `customer`, `synthetic`) | `data: {needs: data/needs.yaml, sources: [synthetic]}` |
| `console` | no | `plugin:`, `pivot-presets:`, `handlers:`, `elements:` | `console: {plugin: console/plugin.yaml, pivot-presets: console/pivot-presets.yaml}` |
| `functions` | no | its command words (`word:`), inline; the same words head `functions.yaml` (chapter 8) | `functions: [{word: LIBBK}]` |
| `libraries` | no | the Rachana fragment libraries its people are offered, as names (`name` or `name@major`); the rule is in `KERNEL_AND_MODULES.md` section 3.3 | `libraries: [finance@1]` |
| `actions` | no | the named changes screens and generated applications may ask for, each through one Sutra form with `save:` of its packs: `{id, title, about, kind, form: <sutra>#<panel>, input: [field ids], requires, confirm, approval: none\|one\|two, audit}`; the rule is in `KERNEL_AND_MODULES.md` section 3.3, the schema in drishti-api `spec/module/actions.schema.json` | `actions: [{id: le-counterparty.note-connection, kind: le-counterparties, form: le-counterparties#connection, input: [connection_note], confirm: "...", approval: one}]` |
| `lenses`, `home` | no | lens file; `home: {home: <id>, file: homes/<id>.home.yaml}` | see the example |
| `docs` | no | `readme`, `help`, `guides`, `tutorials`, `knowledge`, `glossary`, `features` | see the example |
| `cli` | no | list of command-group files for `drishti.py` | `cli: [cli/book_library_cli.py]` |
| `api` | no | `prefix:` (REST namespace), `tokens:` | `api: {prefix: library}` |
| `java` | no | `jars:`, `lib:`, `entry:` (the `DrishtiModule` class), `spring:`, `exports:`, `native:` | `java: {jars: [acme.jar], entry: com.example.Acme}` |
| `python` | no | `version`, `path`, `wheels`, `requires`, `host-requires`; `engines` and `pool` are the old form (chapter 9) | `python: {version: "3.11", path: [python]}` |
| `engines` | no | `python:` rows `{id, entry}` (a Python engine, no Java, kernel 1.1 or later), or `jars:` (engine JARs the module ships) | `engines: {python: [{id: sa-cva-sacva, entry: "sa_cva.engines:SaCva"}]}` |
| `feeds` | no | one key, `refresh`: the scheduled refresh of the module's computed kinds (`schedule: {at, days}`, `kinds`, `enabled`); any other key under `feeds` is refused; check C18 | `feeds: {refresh: {schedule: {at: "06:30", days: weekdays}}}` |
| `compute`, `bi`, `settings`, `events`, `parts`, `resources`, `health`, `blotters`, `dataload`, `connectors`, `mappings`, `sections`, `kernel-internals`, `kernel-build` | no | engines, feed definitions, BI folders, settings schema and defaults, events, placement parts and resource classes, expected memory (`resources: {memory-mb: 64}`), health checks, ... (`KERNEL_AND_MODULES.md` section 3.3) | |
| `taint` | never | set by the kernel; a manifest that has it is refused | |

**`landing:`.** Every module declares the page that opens first (`module <id>` and the module switcher open it). The value is `home:<home id>`, `route:<route id>` or
`sutra:<kind>` and names something **of the module's own package**: a Home it ships, a route of its console plugin or a kind it provides; never another module or the kernel
(check C17). From kernel API 1.0 a manifest without it fails that check. A malformed value is refused at the read (V1):

```
refused: .../module.yaml: `landing` is home:<id>, route:<id> or sutra:<kind> (found ...)
```

There is no `commands:`, `calc:` or `genui:` key and no `calc/` or `genui/` folder: the module's commands, calc functions, engines and GenUI tool suggestions are the one
catalogue `functions.yaml` at the module's top (chapter 8). A module that **requires another module** is checked with the required package beside it (`--with`,
`--modules-path`, section 11.2); `tools/conformance.py` does that for the modules of this repository.

Order of keys does not matter. **Never** set `taint`; **never** list a key from a newer framework.

---

## 5. Data

Rules every module's data follows are in [DATA_CONVENTIONS.md](DATA_CONVENTIONS.md) (one home, not repeated here). In short:

### 5.1 Kinds and contracts

A **kind** is a record type (`book`, `loan`). The module declares the kinds it owns in `provides.kinds` and writes **one contract per kind**:
`packs/<pack>/contracts/<kind>.contract.yaml` with `kind`, `mnemonic`, `pack`, `version`, `title`, `description`, `source`, `grain`, `key`, `id-pattern`,
`dated-by`, `cadence`, `binding-hint` (lake table and test-data folder) and `fields` (`name`, `type`, `presence`, `description`, `example`; where it
applies `unit`, `pattern`, `enum`, `link`, `mask`, `sensitivity`), then `validation:` rules (`required`, `unique`, `pattern`, `enum`, `link`, `range`).
Conformance C8 refuses a kind with no contract, a contract with no `binding-hint:`, and one that names `storage:` (a module says what it needs; the site
binds where it lives). Unknown facts are marked `review`, never invented. Beside each contract goes a **Sutra** (`sutras/<kind>.v1.sutra.yaml`), the
record page of the kind.

`data/needs.yaml` lists the kinds the module reads with a contract range (`needs: [{kind: book, contract: ">=1.0 <2", required: false}]`). The module never
says where a kind lives: the site's binding (Admin, Data bindings, `config/bindings.yaml`) does. **A module carries no connector, host, user, password or
token** (C9); only a pack's `connectors:` templates may name a plugin, and every host or secret in them is a `${...}` placeholder. The generator writes a
`delta` connector template into the pack that reads the lake switch (`${DRISHTI_LAKE_ENABLED:true}`).

### 5.2 Test data: JSONL, file naming, the generator

- **JSONL only**: one JSON object per line, UTF-8; no CSV, no Parquet, no JSON array. Timestamps carry an offset or `Z`.
- **Name and place**: `data/testdata/<domain>/<kind>/<kind>.<YYYY-MM-DD>.jsonl.gz`, one small file per business date. The loader reads the business date from
  the `<YYYY-MM-DD>` in the name (or `--as-of`); a name with no date is refused by `lake build --date-from name` and has to be given `--as-of`.
- **Reference kinds** are dated snapshots (a full set of rows per refresh date; the generator writes the first and last day); **series kinds** are loaded per
  business day. Every row has `business_date` (partition column) and `source`; `loaded_at` is set by the loader. Column names are UPPER_SNAKE.
- **Seeded generator** `tools/generate_data.py` writes the files (fixed seed, deterministic, no network, fewer than 10,000 rows per table). Customer data and
  real personal data are never committed. Public data is refreshed by one script per source (`tools/refresh_<source>.py`), never one combined script.

### 5.3 Load into Delta and read through the delta connector

```bash
python3 tools/drishti.py <id> verify                         # keys present and unique, business_date and source set, the contract's rules
python3 tools/drishti.py <id> build --lake <folder> --dry-run    # prints the lake build commands
python3 tools/drishti.py <id> build --lake <folder>          # one `lake build` per kind and date: Delta tables <domain>.<kind>, partitioned by business_date
```

`build` runs the framework's `drishti.py [--settings <the files you gave>] lake build --from <file> --lake <lake> --pack <the module's pack of the kind> --domain <domain> --kind <kind> --key <ID> --as-of <date>
--mode overwrite-dates` (`overwrite-dates` replaces only the dates in the input, so re-running a day is safe). The table is laid out as the pack declares (its promoted columns), as every load does; the settings files of your command go to the loader; the first load that exits non-zero stops `build` with that exit code; and `build` and `verify` stop with an error when they find no data file. Installed as a package (`.dmod`), the module's data files and packs are read out of the package. `--lake` is a **folder** or the **name of a lake of
`config/lakes/`**; a bare name that no lake file of the install defines is resolved as a name and fails (section 15). The module's own `lakes/<name>.yaml`
declares the tables (`uri: ${lake.root}/<domain>/<kind>`, `format: delta`, `contract`, `id`, `promote`, `retention`). The pack's `delta` connector then reads them.
Iceberg is a parity alternative; nothing is Delta-only.

### 5.4 Masks, sensitivity, as-of, joins

- **Masks.** A personal field gets `R:redact` (or `last4`, `band`) in the field table; the contract carries `mask:` and `sensitivity: personal`. Every reader without the
  `raw` permission sees `•••`. `audit: every-view` on a contract audits each read (financial-crime modules). Row rules at the site limit which rows a reader sees
  (the module names the field, the site writes the rule).
- **As-of.** A query asks for a business date and gets the table as it stood then: the latest snapshot on or before that date for reference kinds. Rows valid over a
  period also carry `VALID_FROM` and `VALID_TO` (null is open).
- **Joins.** A column that points at another kind is a **link** (`links: {BOOK_ID: book}` in the spec; `link:` in the contract) holding that kind's id, never a copy
  of its attributes. Across modules the shared keys are country = ISO 3166-1 alpha-2 (`COUNTRY_ISO2`), admin-1 = ISO 3166-2 (`ADMIN1_ISO`), time zone = IANA name,
  currency = ISO 4217; `geography` owns the country, admin-1, city and time-zone kinds. To join to it, name it in `requires: {optional: {geography: ...}}` and list its
  kinds in `data/needs.yaml` with `required: false`.
  A link becomes the pack's graph field of that name, and the server holds one graph field per name for all the modules it loads: two modules that link
  one field name to different kinds, or with different labels, cannot be switched on together (the later pack is refused). Link a field only to the kind its
  values are the key of, and give a shared key the label the other modules give it; `tools/test_pack_claims.py` loads the packs of every module together and
  fails on any new clash.

---

## 6. BI

Rūpaka items live under `rupaka/`, tables and models under `tables/`:

| File | Holds | Key points |
|---|---|---|
| `tables/<domain>/<name>.table.yaml` | a table the BI engine builds from a kind: `rachana: 3`, `table: bi.<name>`, `from: {kind: <kind>}`, `columns:` (path, type, format), `refresh`, `materialize` | **`from:` names a kind, never a connector** (C9 refuses `connector:` anywhere outside a pack's `connectors:`) |
| `tables/<domain>/<name>.model.yaml` | a model: `tables:` (alias, table, role `fact`), `relationships:`, `measures:` (`expr`, `format`, `description`) | measures are `count(...)`, `sum(...)`, `avg(...)` of supplied figures; nothing is a model or forecast |
| `console/pivot-presets.yaml` | pivot presets: each a word, a source table, rows, columns, values | the word is a command word (unique, section 3.3) |
| `rupaka/reports/`, `boards/`, `notebooks/`, `themes/` | reports, boards, notebooks | optional |

File names inside one layer are unique; a site changes a shipped file through its override folder, not by editing the package.

---

## 7. UI

### 7.1 Three tiers, preferred first

1. **Sutras** (YAML pages in Rachana, `packs/<pack>/sutras/`): strips, tables, charts, linked entities, Explain. First choice; no code.
2. **Composed pages** (`console/pages/`): templates built only from Elements macros, when a Sutra cannot say it.
3. **A module's own Elements library** (`elements/<lib>/`): only when the general library lacks a visual.

No bespoke UI at any tier (C2), colours and spacing from theme tokens only (C3), every static file named `drishti_<name>` (C4), no inline script, `on*=`
attribute, `javascript:` URL or remote origin (C5). Vendored libraries are the console's alone.

### 7.2 Lens, Home, landing

- **Lens** (`lenses/<id>.yaml`): `edition`, `title`, `description`, `menus` (top, views, help, footer, `placeholder` shown in the command box), a `home:` block, `quality.stale-days`.
- **Home** (`homes/<home>.home.yaml` and `<home>.measures.yaml`): the page that opens first. The `.home.yaml` names the `layout` (areas and panels such as `health`,
  `exceptions`, `table-days`, `load-log`); the `.measures.yaml` names the KPIs, exceptions and the words the page links to. Home panels built from the platform's own
  measures (table freshness, loads, what needs you) work with no code; domain panels are added later.
  Area names are the module's own, except `status`, `kpis` and `launch`: the page draws those rows itself (the status line above, the KPI strip, the
  command words below), so an area with one of those names overlaps them and the Home is refused (`DRS-2059`); `tools/test_module_landing.py` guards it.
- **Landing page.** `landing: "home:<home>"` in `module.yaml` names what opens first for `module <id>` and the module switcher (check C17 holds it to the module's own package):
  the address `/home/<home>`, which shows that Home whatever the person's start Home or an administrator's View as is.
  **No Home command word:** the Home opens by landing; a word declared in `functions:` must have a route (section 15, C11).

### 7.3 Console parts: `console/plugin.yaml` (format 2)

Everything the console shows is declared. Format 1 (`routers:`) is refused.

```yaml
format: 2
module: book_library
routes:           # every route: an id, a path inside the module, what draws it (sutra: or page:), the word that opens it
  - {id: libbk, path: "/book_library/book/{id}", sutra: book_library/book, function: LIBBK, title: Book}
menus:            # entries merged into the sitemap's menus
  - {menu: library, label: Book, route: libbk, params: {id: BK-00001}, icon: book, desc: "..."}
home:  {cards: [{title: Book, route: libbk, params: {id: BK-00001}, cmd: "LIBBK BK-00001"}]}
api:   {prefix: views, proxy: ["GET /book/{id}"]}     # only declared endpoints pass the console's API proxy
```

Further contribution points: `in-context:` (where a page opens from), `admin-pages:` (tabs after the kernel's in the Admin strip; id, label, route or href, icon, desc),
`slots`, aliases. Routes live under `/m/<id>/...` and are declared, never registered by code (C6). The browser calls `/m/<id>/api/<path>`; the console forwards a declared
`METHOD /path` to the server's `/api/v1/<prefix>/<path>` as the person.

### 7.4 Knowledge pages and glossary

`docs/knowledge/<id>.md` is the module's Knowledge page (a group in Help); `docs/knowledge/glossary.yaml` has `domains:` and `terms:` (`term`, `domain`, `meaning`,
optional `synonyms`, `command`). Both merge into `WHAT <term>`, its type-ahead and the Home facts' links.

### 7.5 Sutras and fragments

A Sutra is `rachana`, `sutra`, `version`, `libraries`, `doc` (summary, examples, `sample-row`, `see-also`), `match: {kind, priority}`, `title`, `strip`, `panels` (a `kv`
panel of columns and the `source-footer@1` fragment), `keys`. Fragments are reusable panels (`{use: source-footer@1}`). The generator writes one Sutra per kind with a
key-value panel; edit the Sutra by hand for charts, lists and links once the page works.

---

## 8. Commands

Every module **exposes and documents** its commands: a module is not done without it. The one place is **`functions.yaml`** at the module's top
(the [folder standard](MODULE_STANDARD.md), section 4); the code is the source of a function and everything else is generated from it and checked.

| Surface | Authored in | Notes |
|---|---|---|
| **Command words** (mnemonics) | `functions.yaml` `functions:` (the same words as `module.yaml` `functions:`) and a route with `function: LIBBK` in `console/plugin.yaml` | type the word, then `<GO>`; with an id it opens the record |
| **Pivot words** | `console/pivot-presets.yaml`; listed in `functions.yaml` `pivot-words:` | `LIBBRN BY BRANCH` |
| **CLI group** | the file `cli/<id>_cli.py` defines `register(groups, srv, ctx)`; `functions.yaml` `cli:` lists it. It is written from one template (`cli_py` of `tools/modgen.py`: build, verify, the module's rules, `tally` and commands of its own); `python tools/modgen.py cli [ids]` writes every module's again from its `tools/build_content.py` (`S`, or `CLI` for a module whose content is not field-table generated; `CLI_OWN = True` keeps a command line of its own) | `python tools/drishti.py <id> kinds\|lookup\|build\|verify\|tally` |
| **Functions** (Rachana, calc) | in `java/<id>/` (`<Camel>Functions`: the `Provided` entries, `EXAMPLES`, `WORKED`) or `python/<pkg>/functions.py`; **generated** into `functions.yaml` `calc:` | a content module has none of its own; Rachana joins work on any kind |
| **Engines** (Python modules) | `python/<pkg>/engines.py`; **generated** into `functions.yaml` `engines:` | `<pkg>.engines:<Class>` |
| **API proxy** | `api:` in `console/plugin.yaml`; listed in `functions.yaml` `api:` | `GET /m/<id>/api/<kind>/{id}` goes to `/api/v1/<prefix>/<kind>/{id}` |
| **GenUI / MCP tools** | `functions.yaml` `tools:` (read only; the reader's own roles, row rules and masks apply); the tools are offered as plugins of the one MCP server (sajhamcpserver) | the generic Rachana tool pack already reads every kind |

**The COMMANDS requirement.** The module's README **and** GUIDE each carry a section headed exactly `## COMMANDS`; its tables sit between
`<!-- commands:begin ... -->` and `<!-- commands:end -->` and are written from `functions.yaml` by `python tools/functions_doc.py <id>` (the README gets the surface table, the function,
engine and tool tables; the GUIDE the function and engine tables). Your own examples go outside the markers. `functions_doc.py --check` (run by the layout guard, rule L14, and by
`tools/test_functions_doc.py`) fails when code, catalogue and docs differ; `tools/test_no_declared_gaps.py` fails when a declared word, function, command or tool has no code or no test.
The commands are discoverable at runtime through help, the command catalogue and `GET /api/v1/modules/{id}/commands` (the words as the person may use them; refused when the person is not entitled
to the module). The kernel reads `functions: functions.yaml` (the file form) and the catalogue's sections `functions`, `pivot-words`, `cli`, `api`, `calc`, `engines`, `tools`; an unknown section is refused (V6).

---

## 9. Pure-Python modules

> The step-by-step guide for Python modules, with the `sa_cva_py` sample built end to end, is the [Python Module Developer Guide](PYTHON_MODULE_DEVELOPER_GUIDE.md). This section is the reference of the manifest's `python:` part.

### 9.1 The engine pattern (`energy_analytics_py`)

The module is content plus a Python package, `python/energy_analytics/`, whose engine classes the server's engine worker runs (`engines.python` of `module.yaml`, one row
per engine with its class; no Java, no pom).
An engine is handed the module's declared inputs (`data/needs.yaml`) as Arrow frames, read as the person who asks with the row rules applied, and returns the rows of its kind
as a frame; the kernel writes the produced kind, only when the engine succeeded. The module opens no lake, loads nothing with the Lake loader and writes no file.

The manifest says what the module needs, in one place:

```yaml
python:
  version: "3.11"                          # the least Python on the node
  path: [python]
  host-requires: {numpy: ">=2.0", pandas: ">=2.2", polars: ">=2.1", scipy: ">=1.13"}   # the node's own Python must have these
engines:
  python:
    - {id: energy-analytics-price-profile, entry: "energy_analytics.engines:PriceProfile"}
    # ... one row per engine
resources: {memory-mb: 1024}               # the worker's own limit
```

`host-requires` is a map of distribution name to a condition (`>=`, `>`, `==`, `<`, `<=`, joined by commas); a name may not also be in `requires` (the vendored wheels).
The kernel probes the node's one Python (`drishti.python`) on every node where the `compute` part is placed, at every start, and refuses the module there (check `PY`) when a library is
missing or too old, printing the exact `pip install` command, which it never runs. Native-library threads (OpenMP, OpenBLAS, MKL, NumExpr, Polars) are capped in the worker. `drishti.py doctor` and `setup` show each module's host libraries with the version found. Beside the manifest there is no `python/module-python.yaml` and no
`python/requirements.txt` (the folder guard forbids them); `python -m energy_analytics check` reads `python.host-requires` and prints what is missing and the pip command to run yourself.
Tests are pytest under the module's `tests/` (`tests/test_<id>_<topic>.py`, run from the repository root). Naming: the id ends `_py`, and `module.yaml` and the catalogue row carry `language: python`.

### 9.2 The `python:` section and its limits

The kernel's `python:` section (`PythonPart`; `KERNEL_AND_MODULES.md` sections 3.3 and 4.6). Its `engines` and `pool` keys are the old form (frozen): a new module names
its engines in `engines.python` instead (section 9.1 and the [Python guide](PYTHON_MODULE_DEVELOPER_GUIDE.md#5-declare-engines-and-kinds)).

```yaml
python:
  version: "3.10"                  # the least Python, in quotes
  path: [python]                   # package folders (default python)
  wheels: python/wheels            # vendored wheels (default python/wheels)
  requires: ["tabulate==0.9.0"]    # each needs a wheel in that folder
```

Limits: no network and no pip at install time; **only vendored pure-Python wheels** (`py3-none-any`); a native or compiled file (`.so .pyd .dll .dylib .exe ...`) in the
Python folders or a wheel is refused (V2, C9); an entry point needs its module and class. Libraries with native code (numpy, pandas, polars, scipy) therefore cannot be
vendored; a module names them in `host-requires` (section 9.1) and uses the ones the node's own Python has.

---

## 10. Documents every module needs

| Document | Holds | Checked |
|---|---|---|
| `README.md` | **front matter** (`module`, `title`, `domain`, `version`, `summary`), the copyright comment, what it is, what it contributes, commands, dependencies, data sources, install, status | C7 |
| `docs/GUIDE.md` | hands on: prepare, install, enable, load, use, screens, troubleshooting, **Commands** | C7 |
| `docs/DATA_GUIDE.md` | the Delta data it needs: per kind a field table (`Column | Type | Presence | Meaning`), keys, partitions, sources and licences, loading, sample data | read by the generator |
| `docs/TUTORIAL.md` | steps, each with UI, CLI and the expected result | C7 |
| **COMMANDS** | a *Commands* section in README and GUIDE (section 8) | review |
| `docs/help.yaml` | the Help section: pages (`file:` names, relative to `docs/`) | C7 |
| `docs/knowledge/`, `glossary.yaml` | the Knowledge page and the terms | |

Rules: **customers read docs**: only the current design, no bugs and no version history in them; **status words are honest** ("built", "planned", "not yet run on a
server"); **one home per fact**; every command shown was run or says it was not. C7 also checks that every Markdown link in `docs/` resolves **inside the package** (a link to a
file outside the module, such as `../../docs/DATA_CONVENTIONS.md`, fails; use plain words or a full URL).

---

## 11. Build, pack and check

### 11.1 Maven: `mvn verify`

The module's `pom.xml` is a template: its parent is the repository's root `pom.xml` (`com.ash.drishtiplatform.modules:drishti-modules-parent`, whose own parent is the SDK's `drishti-module-parent` at the
version of `sdk.pin`), and it holds only the id and the version (`<packaging>pom</packaging>`; a Java module's pom aggregates `java/<id>`, whose pom has packaging `jar`). A module folder with no `java/` part packs **itself**: its own pom sets
`drishti.dmod.source` to the module folder and calls the packer without a jar. Every pom that packs has the module id as its `artifactId`; a Java module's aggregator (`<id>-module`) packs nothing. The poms are written by the generators (`tools/modlib.py`), never edited by hand. The parent binds three steps to the server jar's `module` tool, run with the Java that runs Maven:

| Phase | Runs | Does |
|---|---|---|
| `validate` | `module verify <folder> --manifest-only --id <artifactId> --version <version>` | the manifest parses, and the pom's id and version equal the manifest's |
| `package` | `module pack <folder> --out target/dmod` | writes `target/dmod/<id>-<version>.dmod` and its `.sha256`; the same bytes on every run |
| `verify` | `module verify target/dmod/<id>-<version>.dmod --conformance --project <folder>` | the package rules (V1 to V8) and the checks C1 to C18 |

From the module's folder (the repository's shape: the module pom's parent is `../../pom.xml`):

```bash
export JAVA_HOME=<JDK 25 folder>  MAVEN_OPTS="-Dmaven.repo.local=<your own Maven repository folder>"
mvn -B -f modules/<id>/pom.xml -s <Drishti home>/sdk/settings.xml verify -Ddrishti.home=<Drishti home>
# result: modules/<id>/target/dmod/<id>-<version>.dmod, then one line per check: "C1 No kernel internals: passed" ... C18
```

`python tools/conformance.py --home <Drishti home> [--m2 <maven repository>] [<id> ...]` does the same for several modules (none named: all of them) in a staged copy in a temporary folder, in dependency
order, putting the packages a module `requires:` beside it; it never writes the repository, and it exits 0 only when every module passed.

### 11.2 Without Maven: `module pack` and `module verify`

The same two commands as the build, from the command line (`drishti.py module ...` runs the server jar's tool; `java -jar` runs it directly):

```bash
java -jar <home>/lib/drishti-server-<version>-exec.jar module pack modules/<id> --out dist
java -jar <home>/lib/drishti-server-<version>-exec.jar module verify dist/<id>-<version>.dmod --conformance --project modules/<id>
java -jar <home>/lib/drishti-server-<version>-exec.jar module inspect dist/<id>-<version>.dmod      # what it is and holds; the hash list's verdict
python3 tools/drishti.py module check dist/<id>-<version>.dmod                                   # = verify --conformance
```

Set `DRISHTI_HOME` for `inspect` (it refuses to run without it). `pack` takes a folder, never a package; `verify` takes a package (a folder only with `--manifest-only`). Exit codes: 0 verified, 1 refused or a check failed, 2 usage.
`--json` prints the verdict. **`--with <file.dmod>`** (repeatable) names more packages to take the modules that this one **requires** from, and **`--modules-path <folder>[,<folder>]`**
names folders to look for them in (the list form of `drishti.modules.home`); packages beside the checked one are always offered too. A required module found nowhere is a failure that names it. C11, C13 and C14 load the module into a runtime with its hard requirements installed (`optional:` ones are not), so a module that requires
`geography` is checked with `--with geography-0.1.0.dmod`.

### 11.3 The checks C1 to C18

| Check | What it looks for | Typical fix |
|---|---|---|
| **C1** No kernel internals | no class imports `com.ash.drishtiplatform.framework..` outside the public kernel API | use the API; only a verified first-party module may declare `kernel-internals:` |
| **C2** No bespoke UI | templates use only the kernel's layouts and Elements macros; no hand-made `<table>`, `<canvas>`, drawn `<svg>`; JS imports only Elements entry points | use the Elements component or a Sutra panel |
| **C3** Theme tokens only | no hex, rgb or named colours, no `!important` over kernel classes | `var(--...)` tokens |
| **C4** `drishti_` prefix | every file under `console/static/` and `elements/` is named `drishti_<name>`; no vendored library | rename; the console already vendors the libraries |
| **C5** CSP-clean | no inline `<script>`, `on*=`, `javascript:`, `eval`, `new Function`, remote origins | move the script to a `drishti_*.js` file |
| **C6** Routes namespaced | `plugin.yaml` is format 2; each route has its own id and a path inside the module; pages exist in `console/pages/`; no code registers routes | declare routes in the file |
| **C7** Help, guide, tutorial present | README with front matter, `docs.help` file, non-empty `docs.guides` and `docs.tutorials` naming files in the package, every Markdown link in `docs/` resolves inside the package | add the file; remove or rewrite the outside link |
| **C8** Data contracts present | each kind of `provides.kinds` has `packs/<pack>/contracts/<kind>.contract.yaml` with `contract-format: 1` (or the pack's own contract of that kind and version), a `binding-hint`, no `storage:`; each need names a contract range | write the contract |
| **C9** No secrets, no connectors, pure Python | no private key, `AKIA...`, `jdbc:`, and no `plugin`, `connector`, `connectors`, `bootstrap-servers`, `password`, `secret`, `token` or `api-key` key outside a pack's `connectors:` templates (whose hosts and secrets are `${...}` placeholders); Python entry points exist, requirements are vendored pure wheels | name a kind (`from: {kind: ...}`), never a connector |
| **C10** Licence headers | the publisher's copyright comment on every source file | add the header (yaml and py: `#` lines; xml and md: a comment) |
| **C11** Functions answer | every `functions:` word has a route with `function: <WORD>` in `plugin.yaml` and the route answers 200 in a runtime | add the route, or drop the word |
| **C12** Two people at once | no data crosses between two people with different row rules in concurrent requests | keep nothing per person in the module |
| **C13** Off means gone | switched off, every route of the module answers 404 and the module is no longer loaded | declare everything; no code-side registration |
| **C14** Absent everywhere | after unloading nothing the module contributed is left and the class loader is collectable | stop threads and caches in `stop` |
| **C15** No thread of its own | no `Thread`, executor or timer made by the module (Java code only) | take named executors from the kernel's `ModuleExecutors` |
| **C16** Leaves nothing behind | no class parks something in a JDK-wide place that would keep its class loader after a remove: a shutdown hook, a JDBC driver, a system property, an MBean, `java.util.logging`, a `ThreadLocal` set and never removed | keep state in beans of the module's context; log through SLF4J; call `remove()` in a `finally` |
| **C17** Landing resolves | `landing:` names a Home, a route of the console plugin or a kind of the module's own package | fix the value, or ship the Home, route or kind |
| **C18** Feed refresh resolves | `feeds.refresh` names only kinds in `provides.kinds` that an engine of the package produces (`functions.yaml` `engines[].kind`); none when the module has no `feeds.refresh` | add the engine, or remove `feeds.refresh` |

C1, C2 to C5, C12, C15 and C16 look at code and console parts; a content module passes them with nothing to look at. A module with a hard `requires:` that is checked
without the required package beside it fails C11, C13 and C14 with "the module did not load".

---

## 12. Deploy into an install

> The text of this chapter follows `DEPLOYMENT_AND_QA_GUIDE.md`, `ADMIN_GUIDE.md` section 22, `OPERATIONS_GUIDE.md`, `CLI_REFERENCE.md` (`module` commands) and the Banking application's
> `INSTALL.md`.

### 12.1 Where the `.dmod` goes (the plug-in slot)

A module is a file in a modules folder. The server's modules folder is `drishti.modules.home` of the settings file (environment `DRISHTI_MODULES_HOME`, default
`<Drishti home>/modules`): **one folder or a comma-joined list of absolute folders**, read in order, holding one `<id>-<version>.dmod` per module. At start the server verifies each file
(hash list, API ranges, licence, the conformance checks), unpacks it once under `<data folder>/cache/modules/<id>/<version>-<hash>/` and loads it in its own class loader. A file that
fails is refused in words (Health and Admin, Modules) and the rest start. **Two versions of one module id are refused.** `drishti.modules.added` (default `<data>/modules/added`) is the one
folder the server itself may write: a module added from a file with `module add` is copied there, and deleted there when it is removed; it never carries a first-party list.

An application keeps its own pieces beside the framework's: its settings file names its own modules folder in the `drishti.modules.home` list, so an application never writes into the
framework install (`CLI_REFERENCE.md`, the application installer; Banking: `INSTALL.md`). A `first-party.yaml` beside the packages lists the ids and hashes the framework trusts as its own.

```bash
cp target/dmod/book_library-0.1.0.dmod <Drishti home>/modules/        # or: java -jar <home>/lib/drishti-server-<v>-exec.jar module install target/dmod --into <Drishti home>/modules
python3 tools/drishti.py module list                                   # the .dmod files of the modules folder, from files; no server needed
python3 tools/drishti.py module add book_library --reason "the library desk"   # on a running single-node server: add an available package without a restart
```

`module install DMODS --into MODULES [--only ID,ID]` copies each package through a `.part` file and one replace, removes an older version of the same module and rewrites
`first-party.yaml` of that folder (a third-party file does not belong in that list's hash set: see 12.3).

### 12.2 Enable it in the app's own `.ini`

The settings file (one per machine or environment: absolute paths, forward slashes, no quotes, no trailing comment after a value) names the folders and the product. For an application
named `<app>`:

```ini
# <settings folder>/<app>.ini
[roots]
drishti.home=<install folder>
drishti.data.dir=<install folder>/data
drishti.modules.home=<install folder>/modules

drishti.distribution=<your distribution>            # which modules, brand, lenses and Home are offered (config/distributions/drishti.<name>.yaml)
drishti.modules.book_library.enabled=true            # on by default when the package is there; false switches it off for this run
```

- A module is on when its package is in the folder, it is licensed (none: the development licence, every module), it is enabled (`drishti.modules.<id>.enabled` or
  `DRISHTI_MODULES_<ID>_ENABLED` at launch wins over the default in `config/modules/<id>.yaml` and the Admin switch), and every module it requires is on.
- **A distribution names modules, it never contains them.** To have the module offered in a product, add `- {id: book_library, required: false}` to the `modules:` list
  of the distribution file; `required: true` makes Health degraded when it is refused. A distribution cannot widen the licence.
- Lake roots go in the same file (`[lake.library]`, `root = ${site.dir}/lakes/library`); the module never names a folder.

### 12.3 First-party versus third-party

`origin: first-party` in the manifest is a **claim**. The kernel trusts it only when the install's `first-party.yaml` lists the id with the SHA-256 of the package's
`META-INF/DMOD.MF`. Anything else loads as **third-party**: fine for a content module (it uses no kernel internals); a module that needs a `kernel-internals:` allowance
is refused with the reason. Publisher signing is not built. So for a module of your own: set `origin: third-party` (or leave it out), keep your own publisher id, and do **not**
add it to `first-party.yaml`. Health and `module list --loaded` show the origin.

### 12.4 Add, remove, restart

Two ways. **Put the file in the folder and restart:** the way for a cluster (the same file into every node's modules folder, one node restarted after the other; `GET /api/v1/admin/modules`
says `restartNeeded: true` until then). **Add or remove while the server runs** (single node): `python3 tools/drishti.py module add <id|file> --reason "..." [--entitle admins|everyone|role,role]`,
`module remove <id> --reason "..."`, and `module status [<id>]` for the state on every node, the problems and the proposals waiting. It needs an administrator holding `modules:install`; on a
production installation (`drishti.profile: production`, or `drishti.modules.four-eyes: on`) the add or remove is a proposal in the Approvals inbox that a second administrator approves; a cluster
answers `409 DRS-1033`; a server with no module set service answers `503 DRS-1032` and nothing changes (`CLI_REFERENCE.md`, `ADMIN_GUIDE.md` section 22.4). A person switches a module in or out
of their own set with the switcher, *My modules* or `MODULE <id> ON|OFF`.

### 12.5 Load its data

Bind and load as in section 5.3 (the module's `build` command), then bind the kinds to the lake tables (Admin, Data bindings) if your site does not use the module's
delta connector as shipped. On a running install the load is also Admin, Data loads. A kind that is not bound shows which data was not found; the module still starts.

### 12.6 Verify in the console

1. **Admin, Modules** lists `book_library 0.1.0`, origin, on, loaded (or the refusal and its reason); `python3 tools/drishti.py module list --loaded` says the same.
2. The module's **lens** is offered, and its **landing** page opens from the module switcher and from `MODULE <id>`.
3. Type a **word**: `LIBBK BK-00001` then `<GO>` opens the record page; `LIBBRN` opens the pivot preset.
4. **Help** has the module's section (guide, tutorial, data guide) and the Knowledge group; `WHAT late fee` finds the glossary term.
5. `python3 tools/drishti.py doctor --acceptance` asks the acceptance checks the loaded modules declare (`tests/<id>.acceptance.yaml`).

### 12.7 Upgrade and remove

- **Upgrade:** put the new `<id>-<newversion>.dmod` in place of the old one (one package per id), restart. A module's own state files are upgraded by its migration; state written
  by the newer version must be readable by the older, for rollback.
- **Rollback:** put the previous file back and restart.
- **Remove:** delete the file and restart: its routes answer 404 (DRS-1025 when merely switched off), and its words, menus, Help, assets and packs are gone. Its **data stays in the lake**
  (nothing deletes tables). Stale leftover folders in `<data folder>/cache/modules/` are listed in Admin as safe to delete.

---

## 13. Test

| Level | What | How |
|---|---|---|
| **Data** | keys present and unique, enums, ranges, links, rules | `drishti.py <id> verify`; the generator checks its own sample against the contracts |
| **Python package** | the worker's numbers by hand, the envelope, one end-to-end run | `python -m pytest` in the module's `python/` folder (pytest.ini: `testpaths = tests`); stdlib plus the libraries the module names |
| **Package and conformance** | manifest, hash list, V1 to V8, C1 to C18 | `mvn verify` or `tools/conformance.py` (section 11) |
| **Acceptance yaml** | the module is loaded; a word opens; a figure equals a golden figure | `tests/<id>.acceptance.yaml`, asked by `drishti.py doctor --acceptance` on a running install |
| **Dev loop** | the kernel with this module only, on a free port, a data folder of its own | `python3 <home>/tools/drishti.py module run dist/<id>-<version>.dmod --port 18600 --dir <folder>` (`--dry-run` prints the command) |

The acceptance file (what this repository's modules ship, which proves only that the module loaded):

```yaml
acceptance:
  checks:
    - {name: book_library is loaded, get: /modules/book_library/commands}
```

A fuller check names a word and a figure: `open: ["/go?q=LIBBK%20BK-00001"]`, `get: <endpoint>`, `expect: [{label: ..., field: ..., equals: ...}]` (the format Banking's acceptance file uses).

**What full testing means** for a module: unit (data and package), conformance C1 to C18, the module installed on an **empty** Shell (and on each distribution that names it), the acceptance file,
a load of every kind into Delta and a read through the connector, the page walk (landing, every word, menus, Help, glossary), the module switched **off** (everything gone: 404) and **removed**
(nothing left), two people with different row rules, and browser tests of its pages. The data checks, the generator checks and the conformance checks run without a server; the rest needs an install.

---

## 14. Release

1. **Version.** Semantic: a kind removed or renamed is a major change. Change it in the one source, `module.yaml` (`version:`), and in the same commit the `pom.xml` `<version>`,
   the README front matter `version:` and the generator's specification; `--manifest-only --version` compares the manifest with the pom and refuses a mismatch.
2. **Build and check:** section 11; all eighteen checks pass.
3. **Catalogue row** (`catalogue.yaml`): `{id, family, state, version, use: shell|add-on, data: public|customer|synthetic|derived, requires: [...], optional: [...], language: python (only for pure-Python), about}`;
   `state` goes from `planned` through `documents` and `code-written` to `built` (and later released); while the file is hand-kept you edit the row, later it is generated from the released `module.yaml`.
4. **Tag** `<id>/<version>`; the release asset is `<id>-<version>.dmod` with its SHA-256 (the `.sha256` `module pack` wrote). Applications and the Shell pin a **catalogue release** (the set of
   module versions proven together on one framework version) or exact versions in a lock file.
5. **Changelog.** This repository has no `CHANGELOG` file yet: write the change in the commit message and in the tag, and keep the module's README *Status* table current. (Documents
   themselves carry no version history.)
6. **Commit** the release changes; never force-push.

---

## 15. Troubleshooting

Messages in `code` are real. Where the text was produced by the SDK's verifier for this guide it says so; the rest are read from the framework's code (`ModuleConformance`, `DmodManifest`)
and from the commits of this repository.

| You see | Cause | Fix |
|---|---|---|
| `refused: ...module.yaml: unknown field ...` (any key not in section 4.3) | the manifest parser knows no such key; an unknown top-level key refuses the whole module | remove or rename it; the commands are `functions.yaml`, not a manifest key |
| C17 ``landing: home:x``: the package has no Home x | the landing points at something the package does not ship | name a Home, route or kind of this module |
| `<file> links to <target>, which is not in the package` (C7) | a Markdown link in `docs/` leads outside the module (a repository-level doc, `../README.md`) | link inside `docs/`, or write the name in words, or use a URL with `://` |
| `<file> has "connector:" outside its connectors: section: a module carries no connector...` (C9) | a BI table (or any yaml) has a key named `connector`, `plugin`, `password`, `token`, ... | `from: {kind: <kind>}`; only a pack's `connectors:` templates may name a plugin |
| `function LIBHM has no route: give one route in plugin.yaml `function: LIBHM`` (C11) | a word in `functions:` (often a Home word) has no route | the Home opens by landing: drop the word, or add the route |
| the Delta load refuses a file, or loads it under the current date | the file name has no `<YYYY-MM-DD>` (`loan.jsonl.gz`, or the date first with no kind) | name files `<kind>.<YYYY-MM-DD>.jsonl.gz`, or pass `--as-of` |
| `lake build ...: no lake named geo in <config/lakes>` | `--lake geo` is resolved as a **lake name of the install's `config/lakes/`**, not as a folder `./geo` | pass a folder (`--lake <folder>`), or declare the lake in the install's lake files |
| Maven: `Non-resolvable parent POM ... drishti-module-parent:<version>` | `-s <home>/sdk/settings.xml` missing, `sdk.pin` and the pom's parent version differ, the SDK of another revision, or Maven offline without that repository | pass `-s`, use the pin's version, run `drishti.py build sdk` for that revision |
| Maven: `The string "--" is not permitted within comments` (a parse error of the pom) | a `--` inside an XML comment of the pom (in a command-line example, for instance) | write the option without the double hyphen in comments |
| a check passes or fails on a module you have since changed | a **stale `.dmod`** sits in `target/dmod` beside the one verified: packages beside it are offered as the source of required modules, first match in range wins | `mvn clean` (or delete the folder) before verifying; name the right packages with `--with` |
| C11, C13, C14 "the module did not load" | a hard `requires:` module is not beside the package | `--with <required>.dmod`, or put it in the same folder |
| the module is refused at the API-range check (V3) | `kernel:` or another range of the manifest excludes this install | widen the range to what you tested |
| C10 `has no licence header` on a file you generated | a hand-made file lacks the `# Project Drishti ...` comment | add the header |
| nothing shows after copying the file | the server was not restarted, or the file is refused (Admin, Modules), or `drishti.modules.<id>.enabled=false`, or the distribution does not name the module | restart; read the refusal; check the switch and the distribution |

---

## 16. Worked example: `book_library`

A neutral teaching module: **books** and **loans** of a small lending library. Two kinds, one join (`loan.BOOK_ID` to `book`), one masked field (the borrower), two pivot
presets, a lens and a Home. It uses this repository's generator (section 4.1), so you write two small files and the generator writes the rest. It is stored in
[`examples/book_library/`](../examples/book_library/) (copy it, rename it, change it) and follows the [folder standard](MODULE_STANDARD.md) exactly: id `book_library`, domain `library`,
one command catalogue `functions.yaml`, the three tool names. Every file of it is listed in full in [EXAMPLE_BOOK_LIBRARY_FILES.md](EXAMPLE_BOOK_LIBRARY_FILES.md)
(`python tools/example_listing.py` rewrites that file from the folder).

### 16.1 The two files you write

- `tools/generate_data.py`: the seeded generator of the sample (standard library plus the repository's `Gen` helper); it writes
  `<out>/library/<kind>/<kind>.<YYYY-MM-DD>.jsonl.gz`, one file per business date, fixed seed, fewer than 10,000 rows per table, fictitious names.
- `tools/build_content.py`: the specification `S` (id, domain, title, command words, the field tables of each kind, the pivot presets, the BI tables and models, the glossary, the GenUI tool
  suggestions) and `__main__`:

```python
if __name__ == "__main__":
    import calcjava
    import functions_doc
    functions_doc.MODULES = calcjava.MODULES = MODULE.parent      # this example lives in examples/, beside no other module
    mf.run(S, MODULE, gen)
    fix_install_text()
```

`"content_only": True` in `S` tells the generator that the module has no Java provider and so no calc functions. A module **with** functions needs no such line: write the provider
in `java/<id>/` and the generator documents it (see `modules/insurance`). `fix_install_text()` corrects the generated install text to today's way (copy the package, restart) and makes the
manifest third-party; a module of this repository needs neither.

### 16.2 Run it

```bash
python3 examples/book_library/tools/build_content.py
# book_library: content written, sample checked (159 rows)
python3 examples/book_library/tools/build_content.py --check      # lists every file the generator would change; exit 1 on a difference
```

It first checks that the words and id prefixes clash with no other module of the repository, writes the sample (when `data/testdata/library` is absent; `--regen` rewrites it),
then the documents, then every generated file, then checks the sample against its own contracts (required, enums, ranges, links, the order rule). Run it again after any change to
either file: it rewrites generated files and nothing else. The result:

```
book_library/
  tables/library/holdings.model.yaml
  tables/library/lending.model.yaml
  tables/library/library_book.table.yaml
  tables/library/library_loan.table.yaml
  cli/book_library_cli.py
  console/pivot-presets.yaml
  console/plugin.yaml
  data/needs.yaml
  docs/DATA_GUIDE.md
  docs/GUIDE.md
  docs/help.yaml
  docs/knowledge/book_library.md
  docs/knowledge/glossary.yaml
  docs/TUTORIAL.md
  functions.yaml
  homes/book_library.home.yaml
  homes/book_library.measures.yaml
  lakes/library.yaml
  lenses/book_library.yaml
  module.yaml
  packs/book_library/config/about.yaml
  packs/book_library/contracts/book.contract.yaml
  packs/book_library/contracts/loan.contract.yaml
  packs/book_library/pack.yaml
  packs/book_library/sutras/book.v1.sutra.yaml
  packs/book_library/sutras/loan.v1.sutra.yaml
  pom.xml
  README.md
  tests/book_library.acceptance.yaml
  tools/build_content.py
  tools/generate_data.py
  data/testdata/library/book/book.<date>.jsonl.gz, loan/loan.<date>.jsonl.gz
```

`functions.yaml` is the module's command catalogue: its words, pivot words, CLI group, API line and GenUI tool suggestions are written from the specification, and its README and GUIDE
carry the `## COMMANDS` tables between the generated markers (chapter 8). Its first lines:

```yaml
format: 1
functions:
  - {word: LIBBK, about: Book, opens: "kind:book"}
  - {word: LIBLN, about: Loan, opens: "kind:loan"}
pivot-words: [LIBBRN, LIBGEN]
cli: {group: book_library, file: "cli/book_library_cli.py", commands: [kinds, lookup, build, verify, tally]}
```

### 16.3 Pack and check

The build is the one of section 11.1, run on a copy of the example in the repository's shape (`tools/conformance.py` stages the repository's modules; for the example, copy the folder to `modules/`).

```bash
mvn -B -s <Drishti home>/sdk/settings.xml verify -Ddrishti.home=<Drishti home>      # in the copy of examples/book_library
# expected: manifest ok; packed .../target/dmod/book_library-0.1.0.dmod; verified; C1 ... C18 passed; BUILD SUCCESS
```

The package holds `module.yaml`, `README.md`, `functions.yaml` and the content folders; **`pom.xml` and `tools/` are not in it** (build names).

### 16.4 Deploy the example

```bash
cp target/dmod/book_library-0.1.0.dmod <Drishti home>/modules/       # the .dmod beside the other modules
# in <app>.ini:  drishti.modules.book_library.enabled=true  (and name the module in your distribution's modules: list)
python3 tools/drishti.py start server                                # restart; Admin, Modules lists book_library 0.1.0
python3 tools/drishti.py book_library verify                         # the test data against the contracts (needs no server)
python3 tools/drishti.py book_library build --lake <lake folder>     # Delta tables library.book and library.loan
```

Then type `LIBLN LN-000001` then `<GO>` in the console, open `LIBBRN`, and read Help, Book library. The borrower name shows as `•••`.

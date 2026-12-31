<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.
  PROPRIETARY AND CONFIDENTIAL.
  See the LICENSE file in the root of this repository for the full terms.
-->
# The module folder standard

Every module of this repository has the same shape. A content module, a Java module and a Python module differ only in one folder
(`java/` or `python/`). The standard is enforced by one guard, `tools/test_module_layout.py` (section 9); a new module that follows this
page passes it with no allowance. Hands-on steps are in the [Module Developer Guide](MODULE_DEVELOPER_GUIDE.md).

## 1. The rules in brief

1. **One shape.** Every module has the same top names (section 2). A Java module adds `java/`, a Python module adds `python/`.
2. **One language per module.** `java/` or `python/`, never both. A Python module's id ends in `_py`; no other id does.
3. **Two names.** `<id>` names the module and everything of the module; `<domain>` (`module.yaml` `domain:`) names its data.
4. **Ids** match `^(?=.*[a-z])[a-z0-9_]{1,64}$`: lower case letters, digits and underscores, at least one letter.
5. **`functions.yaml` is the one command catalogue.** Code is the source of a function; the catalogue rows and the docs are generated from it.
6. **Tests live in `tests/`,** Java tests in `java/<id>/src/test/java`.
7. **Tools have three names:** `build_content.py`, `generate_data.py`, `refresh_<source>.py`.
8. **Poms are templates;** one shared parent at the repository root.
9. **Top names are a subset of the kernel's `module-layout.yaml`;** nothing is added to it.

## 2. The tree

```
modules/<id>/
  module.yaml            the manifest; the version lives here
  README.md              what it is, contributes, COMMANDS, dependencies, data sources, install, status
  functions.yaml         the command catalogue (section 4)
  pom.xml                the module's Maven project (section 7); none in a module whose engines are engines.python
  packs/<id>/            pack.yaml, contracts/<kind>.contract.yaml, sutras/<kind>.v1.sutra.yaml, config/about.yaml
  data/needs.yaml        the kinds it needs and provides
  data/testdata/<domain>/<kind>/<kind>.<YYYY-MM-DD>.jsonl.gz
  lakes/<domain>.yaml    its lake form: tables only, no location
  tables/<domain>/    *.table.yaml, *.model.yaml
  rupaka/                reports/*.report.yaml            (the BI reports, when it has them)
  lenses/<id>.yaml       its lens
  homes/<id>.home.yaml, <id>.measures.yaml                 (<id>.panels.yaml optional); flat; the Home id is the module id
  console/plugin.yaml, pivot-presets.yaml                  (pivot-presets.yaml when it has pivot words; pages/ (composed pages), static/ optional; statics named drishti_<id>_*)
  cli/<id>_cli.py        the one CLI group; group name = id
  docs/                  GUIDE.md DATA_GUIDE.md TUTORIAL.md help.yaml knowledge/<id>.md knowledge/glossary.yaml  (img/ optional)
  tests/                 <id>.acceptance.yaml, test_<id>_<topic>.py, conftest.py
  tools/                 build_content.py, generate_data.py, refresh_<source>.py
  java/<id>/             Java modules only (section 5)
  python/<pkg>/          Python modules only (section 6)
```

A module that has a part the kernel defines (`engines/`, `feeds/`, `reports/`, `blotters/`, `mappings/`, `elements/`, `settings/`, `tokens/`,
`i18n/`, `examples/`, `NOTICES/`, `dataload.yaml`) may carry it, with the kernel's meaning. These are forbidden: `calc/`, `genui/`, `guides/`,
`connectors/`, `content.yaml`, `dmod/`, a committed `lib/`, and any tracked `*.jar`, `__pycache__` or `target/`. A module that provides no
kinds may leave out `packs/`, `data/testdata/`, `lakes/` and `tables/`.

## 3. Naming

| Thing | Named by | Example (`id` = `retail_sales`, `domain` = `retail`) |
|---|---|---|
| pack, lens, Home, acceptance file, knowledge page, CLI file | id | `packs/retail_sales/`, `lenses/retail_sales.yaml`, `homes/retail_sales.home.yaml`, `cli/retail_sales_cli.py` |
| lake form, BI tables, test data | domain | `lakes/retail.yaml`, `tables/retail/`, `data/testdata/retail/` |
| pytest files | id | `tests/test_retail_sales_module.py` |

A second pack is `packs/<id>_<part>/`. The domain is lower case `[a-z0-9_]`, one per module, and is the lake domain of `<domain>.<kind>`.

### Test data

`data/testdata/<domain>/<kind>/<kind>.<YYYY-MM-DD>.jsonl.gz`. Each file has fewer than 10,000 rows, is deterministic (fixed seed) and holds no
real personal or customer data. The kind folder, the kind in the file name and a kind of `provides.kinds` are the same word.

## 4. `functions.yaml`: the one command catalogue

```yaml
format: 1
functions:                      # command words (the kernel's key); module.yaml lists the same words
  - {word: AMLCU, about: "a customer's record", opens: "kind:aml-customer"}
pivot-words: [AMLSCN, AMLBRD]
cli:  {group: aml, file: cli/aml_cli.py, commands: [kinds, lookup, build, verify, tally]}
api:  ["GET /m/aml/api/<kind>/{id}"]
calc:                           # GENERATED from the code, never edited
  - {name: aml_case_age_days, signature: "aml_case_age_days(opened_date, as_of_date)", about: "...", example: "...", worked: "..."}
engines:                        # Python modules: GENERATED from python/<pkg>/engines.py
  - {name: PriceProfile, entry: "energy_analytics.engines:PriceProfile", reads: [...]}
tools:                          # GenUI and MCP tool suggestions
  - {name: aml_alert_review, about: "...", access: read, calls: "GET /api/v1/views/{kind}/{id}", kinds: [aml-alert]}
```

| What | Authored in | Generated from it |
|---|---|---|
| Command words, pivot words, API lines, GenUI tools | `functions.yaml` | the COMMANDS section |
| CLI commands | `cli/<id>_cli.py` | `cli:`, COMMANDS |
| Calc functions (Java) | `<Camel>Functions.java`: the `Provided` entries, `EXAMPLES`, `WORKED` | `calc:`, COMMANDS |
| Engines (Python) | `python/<pkg>/engines.py` | `engines:`, COMMANDS |

- **Code is the source.** A `calc:` or `engines:` row exists only because code produced it, and every row has a `worked` line that a test runs
  (`<Camel>FunctionsDocsTest` in Java). Regenerate with `python tools/functions_doc.py <id>`.
- **COMMANDS.** `README.md` and `docs/GUIDE.md` each have a heading exactly `## COMMANDS`; the generated tables sit between
  `<!-- commands:begin ... -->` and `<!-- commands:end -->`, written from `functions.yaml`. Text outside the markers is yours.
- A Python module ships engines. Its `calc:` rows come from `python/<pkg>/functions.py` (`FUNCTIONS`, `EXAMPLES`, `WORKED`) when it has one; no module of this repository carries calc functions in Python today.

## 4a. Acceptance proofs and doors

`module.yaml` ends with `acceptance.proofs`: one proof per kind of `provides.kinds`, which `drishti.py doctor --acceptance` asks: `{kind: <kind>, query: search <WORD>}`
(a kind its store indexes for search), `{kind: <kind>, data: true}` (stored, not indexed: its DATA count) or `{kind: <kind>, computed: "<why>"}` (no store holds it).
The generators write them from the pack (`tools/modlib.py`); `tools/test_acceptance_proofs.py` fails a kind without one. A route of `console/plugin.yaml`
that is a playground declares `playground: <MEASURE>` (or a list), opened by `PLAY <MEASURE>`. `tools/conformance.py --doors` opens every door of each module on a
running kit stack.

Every link of a page Help shows (the manifest's `docs.readme`, `docs.guides`, `docs.tutorials` and the pages of `docs.help`) names a file of the
module's own package, a picture in `docs/img/` for instance, or a Help address `/help/<slug>`: Help serves the guides from the package, so a link to a
repository file outside the module is a dead link there. `tools/conformance.py` refuses a module with such a link before it builds it.

## 5. Java modules

- One Maven project per module: `java/<id>/`. Nothing else sits in `java/`; no jar is committed.
- Package `com.ash.drishtiplatform.modules.<id>`. Classes: `<Camel>Module` (entry), `ModuleConfig` (Spring), `<Camel>Functions` (the `FunctionProvider`),
  controllers and engines. `<Camel>` is the id in camel case (`retail_sales` is `RetailSales`).
- Tests: `java/<id>/src/test/java`: `<Camel>ModuleTest`, `<Camel>FunctionsDocsTest`, and the module's own.
- The jar is `java/<id>/target/<id>-<version>.jar`; the package carries it as `java/<id>.jar`, the name in `module.yaml` `java.jars`.
- `Figures` and `WorkedCheck` are the shared helpers; every module's copy equals the template.
- A module with no provider, controller or engine has no `java/` and is a content module.

## 6. Python modules

- The id ends in `_py`. `python/<pkg>/` where `<pkg>` is the id without `_py`, with `__init__.py`, `engines.py` (the engine classes) and `__main__.py`
  (`python -m <pkg> check|explain|kinds`). `functions.py` is optional.
- **The engines are named in `module.yaml`, with no Java**: `engines: {python: [{id: <engine-id>, entry: <pkg>.<module>:<Class>}]}`, one row per engine. Each engine has
  its descriptor `engines/descriptors/<engine-id>.engine.yaml` and its settings `engines/<engine-id>.yaml` (inputs, the asks, where the output is stored), both written by
  `tools/refresh_engines.py` from the package and the kind contracts; a kit certificate, when shipped, is `engines/<engine-id>.certificate.json`. The kit cases are
  `tests/kit/<engine-id>/*.yaml`. Such a module has **no pom, no `.java` and no `.jar`**, and `kernel: ">=1.1 <2.0"`. **`python.engines` and `python.pool` are the old form**
  (frozen): no module of this repository uses them (a test guards it).
- Vendored wheels in `python/wheels/`, pure (`py3-none-any`) only; no native file anywhere in `python/`.
- No `python/tests/` and no `pytest.ini`: tests are `tests/test_<id>_<topic>.py`, so one `pytest` run from the repository root collects them all.
- Host libraries (numpy, pandas, polars, scipy) that cannot be vendored are declared as `python.host-requires` in `module.yaml` (checked by the kernel on every node where the
  `compute` part is placed, never installed by Drishti). `python/module-python.yaml` and `python/requirements.txt` are not allowed.

## 7. Poms

The root `pom.xml` is `com.ash.drishtiplatform.modules:drishti-modules-parent:1`, its parent the SDK's `drishti-module-parent` at the version in
`sdk.pin`; it lists `modules/*` and holds everything the same for all modules (plugin management for pack and conformance). A module's pom
differs from another's only in id and version. **One rule for ids: every pom that validates and packs a module has the module id as its `artifactId`**
(the framework's `module verify --id` compares it with `module.yaml`); the one pom that packs nothing, a Java module's aggregator, is `<id>-module`:

- a module whose engines are `engines.python` and that has no `java/` part has **no pom** and is not in the root pom: the server's own `module pack`, `module kit`
  and `module verify --conformance` build and check it, and `tools/conformance.py` runs them for it;
- content module: `modules/<id>/pom.xml`, parent the root pom, `<artifactId><id></artifactId>`, packaging `pom`; it sets `drishti.dmod.source` to the module
  folder and the packer call without a jar (a module with no `java/` part packs itself);
- Java module: `modules/<id>/pom.xml` is the aggregator (`<id>-module`, module `java/<id>`); `java/<id>/pom.xml` has packaging `jar` and artifactId `<id>`.

The version equals `module.yaml` `version`. A module that `requires:` another is checked with the required package beside it (`tools/conformance.py` puts it in `target/dmod`).
The generated content of a module is checked read-only: `python modules/<id>/tools/build_content.py --check` regenerates into a temporary copy, lists every file that differs and
writes nothing in the module. Connector ids are `<id>_store`. The poms are written by the generators (`tools/modlib.py`) and never edited by hand.
Build one module: `mvn -f modules/<id>/pom.xml verify -Ddrishti.home=<install>`.

## 8. Tools

| Name | Does | Required |
|---|---|---|
| `build_content.py` | the module's spec; writes the generated content (field-table modules through `modgen.py`, the others through `contentgen.py`; `--check` lists any file that differs) | every module |
| `generate_data.py` | seeded synthetic test data into `data/testdata/` (`--out`, `--seed`, `--as-of`; JSONL only) | modules whose data is synthetic |
| `refresh_<source>.py` | one public source into `data/testdata/` | one per public source |

No other file. Shared helpers live in the repository's `tools/`, never in a module's.

## 9. The layout guard

`python tools/test_module_layout.py --report` prints module by rule; `--fix-plan` prints the `git mv` and delete commands and changes nothing;
`pytest tools/test_module_layout.py` runs one test per module and rule (ids such as `aml-L03`). The rules are in `tools/module-standard.yaml`;
`tools/module-standard-allowances.yaml` is empty: no module is allowed to fail a rule, and a new module never gains a line there.

| Rule | Check |
|---|---|
| L01 | the id matches the id rule; the folder name equals `module.yaml` `id` |
| L02 | top names are in the standard's list, and the list is inside the kernel's `module-layout.yaml` (when `DRISHTI_MODULE_LAYOUT` names it) |
| L03 | no `calc/`, `genui/`, `guides/`, `connectors/`, `content.yaml`, `dmod/`; no tracked `*.jar`, `__pycache__`, `target/` |
| L04 | every required file of section 2 is there |
| L05 | `java/` xor `python/` xor neither; `python/` if and only if the id ends in `_py`; the catalogue row's `language:` agrees |
| L06 | Java: exactly `java/<id>/` with its pom, the package, `<Camel>Module`, `ModuleConfig`, a provider or controller or engine, the two tests; `java.jars: [<id>.jar]` |
| L07 | Python: `__init__.py`, `__main__.py`, `engines.py`; no `python/tests`, no `pytest.ini`, no native file |
| L08 | the poms equal their template; the version equals `module.yaml`; the root pom lists exactly `modules/*` and the SDK pin |
| L09 | the docs are exactly the files of section 2; `## COMMANDS` with its markers in README and GUIDE; `landing:` names an existing Home |
| L10 | names follow section 3 (`packs/<id>/`, `lenses/<id>.yaml`, `homes/<id>.*`, `lakes/<domain>.yaml`, `tables/<domain>/`, `cli/<id>_cli.py`, `tests/`) |
| L11 | test data: path and name pattern, the kind folder equals the file's kind and is a provided kind, under 10,000 rows, valid gzip JSONL |
| L12 | tools: only the three names; `build_content.py` present; `generate_data.py` for synthetic data; `refresh_<source>.py` for each public source |
| L13 | `functions.yaml` parses; its words equal `module.yaml` `functions:`; every `calc:` and `engines:` row names code that exists; no word twice in the repository |
| L14 | generated files are current: `functions_doc.py --check` reports no difference |

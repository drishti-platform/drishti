---
title: Python Module Developer Guide
audience: developers who write a Drishti module whose logic is Python
summary: "Write, test, pack and install a Drishti module whose engines are Python: layout, engines named in module.yaml (no Java), commands, data, tests, checks and troubleshooting, with the sa_cva_py sample built end to end"
---
<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->

# Python Module Developer Guide

This guide is for the developer who writes the **logic of a module in Python**: the maths, the engines that compute a kind from other kinds, the command line, the tests.
You never write Java, and the module has no Java at all: no pom, no Maven step, no JDK beyond the server's own runtime. The general rules of every module (naming, `module.yaml`, data, BI, UI, documents, checks C1 to C18, deploy) are in the
[Module Developer Guide](MODULE_DEVELOPER_GUIDE.md); this guide links to its sections instead of repeating them. The other languages:
[Java](JAVA_MODULE_DEVELOPER_GUIDE.md) and [Rust](RUST_MODULE_DEVELOPER_GUIDE.md) (planned).

The worked example is **`modules/sa_cva_py`**, a complete module that computes SA-CVA and reduced BA-CVA capital (OSFI CAR 2027 Chapter 8) from supplied
sensitivities and exposures. `modules/energy_analytics_py` (seven engines on pandas and numpy) is the second reference. Copy `sa_cva_py` to start:

```bash
python tools/modgen.py new --from sa_cva_py --id <your_module>
```

The result has its own ids, package and engines, has no Java and no pom, and passes the layout and conformance checks on the first run.

Contents: 1 How a Python module runs · 2 Layout · 3 The Python package · 4 An engine · 5 Declare engines and kinds · 6 Descriptors, settings and the digest · 7 Commands and functions ·
8 Data and the lake · 9 The command line · 10 Tests · 11 The Playground page · 12 Acceptance · 13 Pack, verify, install · 14 Modules from before · 15 Troubleshooting.

---

## 1. How a Python module runs

```
 .dmod package ──► server loads the module
                       │
                       ├─ module.yaml engines.python: one row per engine
                       │       └─ {id: sa-cva-sacva, entry: "sa_cva.engines:SaCva"}
                       │
                       └─ engines-worker: a supervised Python process pool
                               imports your package (python/, checked against its digest),
                               hands each engine its input tables as Arrow files,
                               takes back the rows of the kind the engine writes
```

- The **server** owns data, security and storage. Your engine is handed the input tables **as the person who asks may see them** (row rules already applied) and returns rows.
  The module opens no lake and writes no file; the server writes the kind it produced, only when the engine succeeded.
- The **worker** is a Python process pool the server supervises. It needs the node's Python (3.11 or later) and whatever libraries your module names. Drishti never
  installs a library: a missing one is refused at start with the exact `pip install` command printed for you to run.
- Every figure is computed on the server. A page in the console only displays what an engine returned.
- A Python engine is held to every rule an engine JAR is: its switch, the version pins, the kit certificate, the integrity check, `health()`, node limits, row rules and
  entitlements, the error codes, module on, off and removal, cluster nodes and worker restart. The integrity check is a SHA-384 digest of the module id, the
  `engines` and `python` sections of `module.yaml` and every file under `python/` (section 6).

## 2. Layout

```
modules/sa_cva_py/
  module.yaml              the manifest (section 5)
  functions.yaml           the command words and the generated engine catalogue (section 7)
  python/sa_cva/           YOUR PACKAGE: maths.py, params.py, engines.py, schema.py, cli.py, __main__.py ...
  python/sa_cva/sacva-parameters.yaml, playground-book.yaml    the parameter file and the demo book, inside the package
  engines/
    sa-cva-sacva.yaml      the host's settings of each engine (one file per engine)
    sa-cva-bacva.yaml
    descriptors/<id>.engine.yaml    GENERATED: each engine's descriptor (inputs, parameters, output columns)
    <id>.certificate.json  the kit certificate of each engine (section 10), when you ship one
  packs/sa_cva_py/
    contracts/             one contract per kind
    sutras/                the views (Sutras) of each kind
  data/needs.yaml          the kinds the module reads
  data/testdata/           seeded test data, JSONL
  lakes/sa_cva_py.yaml     the lake tables
  console/                 plugin.yaml (routes, menus), pages/ (Playground)
  cli/sa_cva_py_cli.py     the module's `drishti.py` commands
  tools/                   generate_data.py, refresh_engines.py, build_content.py
  tests/                   pytest files, the acceptance file, kit/<engine>/*.yaml (the engine kit's cases)
  docs/                    GUIDE.md, DATA_GUIDE.md, TUTORIAL.md, help.yaml, knowledge/, img/
  README.md                beside module.yaml
```

The general layout and the files every module needs are in sections [4.2](MODULE_DEVELOPER_GUIDE.md#42-the-module-layout) and
[10](MODULE_DEVELOPER_GUIDE.md#10-documents-every-module-needs) of the Module Developer Guide. Rules for Python modules:

- The module id ends in `_py` (`sa_cva_py`); `module.yaml` and the catalogue row carry `language: python`. The Python package has its own short name (`sa_cva`).
- Put no `requirements.txt` and no `module-python.yaml` in the module: the folder guard refuses them. Libraries are named in `python.host-requires`.
- Native or compiled files (`.so`, `.pyd`, `.dll`, `.dylib`) are refused inside the Python folders. Pure Python only, plus the libraries the node's own Python has.
- No `pom.xml`, no `.java`, no `.jar`: a module whose engines are `engines.python` and that has no `java/` part is built, checked and installed with the server's own commands.

## 3. The Python package

Keep the **maths pure**: functions of plain values (dataclasses, floats, lists), no I/O, no server types. The engine is a thin layer that reads tables, calls the maths and
returns rows. This is how `sa_cva_py` is split, and why every figure can be tested by hand without a server:

| File | Holds |
|---|---|
| `maths.py` | `sa_cva(sens, rules)`, `ba_cva(exposures, rules)`: the formulas, standard library only |
| `params.py` | `Rules.load()`: reads `sacva-parameters.yaml`, every value with the paragraph it came from |
| `schema.py` | the output columns and their types, read from the kind contracts |
| `engines.py` | the engine classes (the only file that knows the host) |
| `playground.py`, `explain.py` | the Playground and the step-by-step explanation, computed with the same maths |
| `cli.py`, `__main__.py` | `python -m sa_cva ...` (section 9) |
| `version.py` | `VERSION`, the one place the package reads its version |

A parameter file beats constants in code. From `python/sa_cva/sacva-parameters.yaml`:

```yaml
version: 1
edition: "CAR 2027, September 2026 edition, Chapter 8 (CVA risk)"
parameters:
  - id: m_cva
    value: 1.0
    osfi: "Ch.8 para 41-42"
    note: "The multiplier is 1; OSFI may require a higher value if CVA model risk warrants it."
  - id: ir_gamma
    value: 0.5
    osfi: "Ch.8 para 55-56"
    note: "Cross-bucket correlation between any two currencies (IR delta and vega)."
```

A request can pass `parameters-file` to use another file, and the Playground passes what-if values over the file's. The same loader serves the maths, the engines, the docs and the tests.

## 4. An engine

An engine is a class with a `kind` (the kind it writes), the kinds it `reads`, and `compute(req, inputs, progress=None)`. This is the whole of `SaCva`:

```python
class SaCva(_Engine):
    """SA-CVA capital (OSFI CAR 2027 Ch.8 para 43-54) of the supplied sensitivities, per risk class, bucket and factor."""
    kinds = ("sacva-capital", _play.SACVA_OUTPUT, _play.SACVA_BOOK)
    kind = "sacva-capital"
    word = "SACVA"
    reads = ["cva-sensitivities"]
    worked = "SaCva('IR delta, USD 5Y, sensitivity 1000, risk weight 0.74%') = 7.4"
    version = VERSION

    def compute(self, req, inputs, progress=None):
        as_of, rules = as_of_of(req), rules_of(req)
        sens = sens_of(read_rows(_need(inputs, "cva-sensitivities", self.kind)), as_of)
        if not sens:
            raise ComputeError(f"no sensitivities for {as_of} in cva-sensitivities")
        try:
            result = maths.sa_cva(sens, rules)
        except (maths.MathsError, ParamsError) as e:
            raise ComputeError(str(e)) from None
        rows = sacva_rows(result, as_of, rules)
        return _Result(tables={self.kind: typed_table(rows, self.kind)}, meta={"rows": len(rows), "capital": result.capital})
```

What each piece is:

- **`req.param(name)`** reads a request parameter (`as-of`, `parameters-file`, what-if values). Parameters are declared in the engine's descriptor (section 6).
- **`inputs`** holds the tables the host hands over: `inputs.names()` lists them and `inputs.path(kind)` is the file of one. They are Arrow files (a pool may hand Arrow streams);
  `read_rows` in the sample opens either with `pyarrow`.
- **`ComputeError`** is a refusal in words. The text reaches the person who asked, so write it for them: `no sensitivities for 2026-12-04 in cva-sensitivities`, never a traceback.
  A missing input table is an answer too: the sample says which table is not there.
- **`_Result(tables={kind: table})`** returns an Arrow table per output kind, with its columns in the contract's order. `meta` is free: counts and totals for the caller.
- **`typed_table`** is the sample's helper that builds the table from row dicts and the contract's column types (`string`, `number` as float64, `integer` as int64, dates as text) and
  refuses a row with a column the contract does not list.

The worker package comes from `drishti_engine_python.contract` (`ComputeError`, `Engine`, `Result`). Import it in a `try` and fall back to small stand-ins, as `engines.py` does,
so the same file imports under pytest and on the command line, where nothing is installed:

```python
try:                                    # inside the host's worker
    from drishti_engine_python.contract import ComputeError, Engine as _Engine, Result as _Result
except ImportError:                     # the tests, the command line
    class ComputeError(Exception): ...
    class _Engine:
        kinds: tuple = ()
        version = "0"
    class _Result:
        def __init__(self, rows=None, tables=None, meta=None, files=None):
            self.rows, self.tables, self.meta, self.files = rows or [], tables or {}, meta or {}, files or []
```

Rules for a good engine: **deterministic** (the same inputs and parameters give the same bytes: no clock, no unseeded random, sorted iteration), **stateless** (hold nothing from a request),
**honest** (refuse in words rather than guess), and **small** (read, call the maths, write). The worked-example docstring (`worked = ...`) is checked by a test (section 10).

## 5. Declare engines and kinds

Three files tie the package to the platform.

**`module.yaml`** names the kinds the module provides, the command words, the Python the package needs and each engine with its class:

```yaml
provides:
  kinds:
    sa_cva_py: [cva-sensitivities, cva-exposures, sacva-capital, bacva-capital]
functions:
  - {word: SACVA}
  - {word: BACVA}
python:
  version: "3.11"
  path: [python]
engines:
  python:
    - {id: sa-cva-sacva, entry: "sa_cva.engines:SaCva"}
    - {id: sa-cva-bacva, entry: "sa_cva.engines:BaCva"}
cli: [cli/sa_cva_py_cli.py]
kernel: ">=1.1 <2.0"
```

Each row of `engines.python` is one engine: `id` is its engine id (lower-case words joined by hyphens) and `entry` is `<package>.<module>:<Class>` in your package. The
package checker refuses, in words, a row without its descriptor (`engines/descriptors/<id>.engine.yaml`) or its settings (`engines/<id>.yaml`), a descriptor whose `id`
differs, an `entry` whose module or class is not in `python/`, and a descriptor no row names. `engines.python` needs a server whose kernel API is 1.1 or later, so set
`kernel: ">=1.1 <2.0"`: an older server refuses the package by name instead of loading it without its engines.

For a module that needs libraries beyond the standard library, add them under `python.host-requires` (`numpy: ">=2.0"`); see [section 9.1](MODULE_DEVELOPER_GUIDE.md#91-the-engine-pattern-energy_analytics_py)
of the Module Developer Guide for the probe and the refusal. Vendored pure-Python wheels, pools and their limits are in [section 9.2](MODULE_DEVELOPER_GUIDE.md#92-the-python-section-and-its-limits).

**`data/needs.yaml`** says what the module reads, by kind and contract range, never where it lives:

```yaml
needs:
  - {kind: cva-sensitivities, contract: ">=1.0 <2", required: false}
  - {kind: cva-exposures, contract: ">=1.0 <2", required: false}
```

**`engines/<engine-id>.yaml`** holds the host's settings of one engine: which kinds it reads, what it writes and where, when it runs and who sees the rows:

```yaml
drishti:
  engines:
    sa-cva-sacva:
      enabled: true
      inputs:
        cva-sensitivities: { kinds: [ cva-sensitivities ] }
      asks:
        refresh: { outputs: [ sacva-capital ], as: system }
      outputs:
        sacva-capital: { store: { lake: "${lake.root}/sa_cva_py", table: sacva-capital, mode: by-snapshot } }
      triggers:
        - { on: data-version, ask: refresh }
      access:
        visibility: row-rules
```

`triggers: on: data-version` recomputes the output when new input data is loaded; `access.visibility: row-rules` makes every reader see only the rows the row rules allow.
A site may put its own `config/engines/sa-cva-sacva.yaml` above this file to change a setting.

## 6. Descriptors, settings and the digest

`tools/refresh_engines.py` writes, from your package and your kind contracts:

| Generated | What |
|---|---|
| `engines/descriptors/<id>.engine.yaml` | the engine's descriptor: inputs, parameters, output columns |
| `engines/<id>.yaml` | the host's settings of the engine |
| `python/sa_cva/schema.py` | the columns and types of each output kind |

Run it after every change to an engine, a contract or a parameter, and commit what it writes:

```bash
python modules/sa_cva_py/tools/refresh_engines.py            # write the generated files
python modules/sa_cva_py/tools/refresh_engines.py --check    # fail if a generated file is stale (the module's test runs this)
```

The descriptor of each engine is built from your code and contracts: `inputs` (the kind, the key, the columns), `params` (`as-of`, `parameters-file` and any what-if values, each with a type,
a range and a label the console shows), and `outputs` (title, key, typed columns). Never edit a generated file; change the source and refresh.

**The digest.** The server identifies the module's Python engines by one SHA-384 digest over the module id, the `engines` and `python` sections of `module.yaml` and every
file under `python/` (path and content). The same module gives the same digest from its folder and from its `.dmod`. The digest replaces the JAR digest everywhere an engine
JAR has one: version pins, the kit certificate and the engine list in Admin. At every start the server checks the files against the package's own hashes; the worker's copy
of the package lives in a folder named by the digest and is checked byte by byte, or rewritten, before each start. The node's interpreter and its installed libraries are
outside the digest: they are checked by `python.version` and `python.host-requires`.

**Limits.** The package code is capped in size (the refusal names the limit); every path in it must be relative, with no `..`, no backslash, no colon, no
Windows reserved name and no two names that differ only by case.

## 7. Commands and functions

A **command word** is what a user types in the console (`SACVA`, `BACVA`) and it opens a kind or a page. They are declared in `functions.yaml`, and the console routes in `console/plugin.yaml`:

```yaml
# functions.yaml
functions:
  - {word: CVAPLAY, about: "SA-CVA Playground", opens: "page:play"}
  - {word: SACVA, about: "SA-CVA capital", opens: "kind:sacva-capital"}
cli: {group: sa_cva_py, file: "cli/sa_cva_py_cli.py", commands: [kinds, lookup, build, verify]}
```

The `engines:` section of `functions.yaml` (name, entry, kind, word, `reads`, the worked example, the about line) is **generated** from your engine classes by
`python tools/functions_doc.py <id>`; do not edit it. The authored sections (words, `pivot-words`, `cli`, `api`) are yours. The full command model is in
[section 8](MODULE_DEVELOPER_GUIDE.md#8-commands) of the Module Developer Guide. Each engine is also reachable over HTTP:

```
POST /m/sa_cva_py/api/sa-cva-sacva/output
GET  /m/sa_cva_py/api/sa-cva-sacva/outputs/{output}
```

## 8. Data and the lake

Kinds, contracts, masks and loading are covered in [section 5](MODULE_DEVELOPER_GUIDE.md#5-data) of the Module Developer Guide and in [DATA_CONVENTIONS.md](DATA_CONVENTIONS.md). What matters to a Python module:

**Test data** is JSONL, one file per kind and business date, named `<kind>.<YYYY-MM-DD>.jsonl.gz`, under `data/testdata/<module>/<kind>/`. Generate it, seeded, so the same seed gives the same bytes:

```bash
python modules/sa_cva_py/tools/generate_data.py --seed 12 --days 2026-12-04,2026-12-05,2026-12-06
```

The generator in the sample writes the **inputs** (sensitivities, exposures) and also the **outputs** (capital) computed by the module's own maths, so a test can compare an engine to the
generator. Keep the data synthetic and say so in the README.

**The lake file** `lakes/<module>.yaml` declares each table, its contract, key, promoted columns and retention:

```yaml
lake: sa_cva_py
format: delta
tables:
  sa_cva_py.sacva-capital:
    uri: "${lake.root}/sa_cva_py/sacva-capital"
    format: delta
    contract: "sacva-capital@1"
    id: ROW_ID
    promote: [LEVEL, RISK_CLASS, SENS_TYPE, BUCKET, K_B, S_B, CAPITAL]
    retention: 400
```

**Where the files are.** A module lake with no `root:` of its own lives at `<data folder>/delta/<lake>`, for this module `<data folder>/delta/sa_cva_py`. It is *not* `data/delta/demo`, which
belongs to the demo lake. Build the sample data into it with:

```bash
python tools/drishti.py sa_cva_py build --lake <data folder>/delta/sa_cva_py
```

The server then computes each day's capital with the engines and stores it as the kinds `sacva-capital` and `bacva-capital`. Two points: a lake name given to `--lake` is resolved against the install's
`config/lakes/`, so pass the folder; and every file name must carry its date.

## 9. The command line

Every Python module should run without a server, so a developer can see the figures. `python -m <package>` calls the same maths the engines call:

```bash
cd modules/sa_cva_py/python
python -m sa_cva kinds
python -m sa_cva capital --day 2026-12-04            # SA-CVA and BA-CVA capital of the day, from the module's test data
python -m sa_cva capital --day 2026-12-04 --data <folder laid out as <kind>/<kind>.<date>.jsonl.gz>
python -m sa_cva explain --day 2026-12-04 --class IR # each bucket's weighted sensitivities, correlations, K_b and S_b
python -m sa_cva playground                          # what the Playground shows, for the demo book
```

`__main__.py` is three lines; `cli.py` builds an `argparse` parser and reads the data with a small `read_kind(data, kind, day)` helper that opens `.jsonl` or `.jsonl.gz`.
If the module needs libraries, `python -m <package> check` should print what is missing and the `pip` command to run (see section 9.1 of the Module Developer Guide).
The operator-facing commands (`kinds`, `lookup`, `build`, `verify`) live in `cli/<id>_cli.py` and run as `python tools/drishti.py <id> <command>`.

## 10. Tests

Tests are pytest files under the module's `tests/` named `test_<id>_<topic>.py`. From the repository root, `python -m pytest modules/sa_cva_py` collects them (the repository's
`pytest.ini` has `testpaths = tools modules`). A module needs, at least:

| File | What it proves |
|---|---|
| `test_<id>_maths.py` | the figures **by hand**: each test's docstring spells the arithmetic |
| `test_<id>_params.py` | the parameter file loads, every value has its source, bad files are refused in words |
| `test_<id>_engines.py` | engine literals equal the module's kinds, words and contracts; the generated build is what `refresh_engines.py` writes; the worked examples hold; Arrow files and streams are read the same; the sample data is what the generator writes |
| `test_<id>_compute.py` | an engine over rows end to end, and every refusal |
| `test_<id>_playground.py` | the Playground's answers equal the maths |

A hand-worked test from the sample (the arithmetic is in the docstring, so the expectation is not magic):

```python
def test_one_factor():
    """USD 5Y, s = 1000, RW 0.74%: WS = 7.4; K_b = sqrt(7.4^2) = 7.4; S_b = 7.4; K = 1 x 7.4 = 7.4."""
    r = maths.sa_cva([ir("USD", "5Y", 1000.0)], RULES)
    assert r.capital == pytest.approx(7.4, rel=1e-12)
```

The tests import the package by path (`sys.path.insert(0, ".../python")`), so they need nothing installed.

**The engine kit (TCK).** `tests/kit/<engine>/*.yaml` holds hand-worked cases the kit runs against **your engines through the same adapter the server uses, over a real worker**, twice each, plus the laws every
engine must obey (repeatable, order-independent, filters equal the same rows given, isolation). A case names the rows in, the request and the answer expected:

```yaml
suite: sa-cva-sacva/day
engine: sa-cva-sacva
given:
  snapshot: {}
  inputs:
    cva-sensitivities:
      rows:
        - { SENS_ID: "SNS-20261202-00001", COUNTERPARTY_ID: "CP001", NETTING_SET_ID: "NS-001", RISK_CLASS: "IR", SENS_TYPE: "DELTA", BUCKET: "USD", RISK_FACTOR: "5Y", SENS_SOURCE: "CVA", SENSITIVITY: 1000.0, business_date: "2026-12-02" }
cases:
  - id: ir-delta-usd-5y-hand-worked
    request: { outputs: [ sacva-capital ], params: { as-of: "2026-12-02" }, visibility: all, seed: 0 }
    expect:
      status: complete
      tables:
        sacva-capital:
          columns: ["ROW_ID", "LEVEL", "CAPITAL"]
          rows:
            - ["SACVA-20261202-TOTAL", "TOTAL", 7.4]
  - id: no-cva-sensitivities-table
    given: { inputs: { cva-sensitivities: absent } }
    request: { outputs: [ sacva-capital ], params: { as-of: "2026-12-02" }, visibility: all, seed: 0 }
    expect: { status: not-found, missing: [ { input: cva-sensitivities, outputs: [ sacva-capital ] } ] }
```

Write a case for the happy path and one for each refusal: a missing table, a missing business date, a bad parameter. (The sample's cases list the full column set; shortened here.)
Run the kit on the module folder or on its package; each engine that passes gets a certificate that names the digest of the module's Python code:

```bash
java -jar <home>/lib/drishti-server-<version>-exec.jar module kit modules/sa_cva_py                 # the cases in tests/kit; results in modules/sa_cva_py/target/kit
java -jar <home>/lib/drishti-server-<version>-exec.jar module kit dist/sa_cva_py-0.2.0.dmod --cases modules/sa_cva_py/tests/kit
```

To ship a certificate, copy `target/kit/<id>/<id>.certificate.json` to `engines/<id>.certificate.json` and pack again; the certificate is taken from the package and
matched by engine id, version and digest. A changed file under `python/` changes the digest, so run the kit again before you ship.

## 11. The Playground page

A **Playground** lets a user edit a small book and see the capital recomputed on the server. In `sa_cva_py` it is one HTML page, `console/pages/sa_cva_py_playground.html`, routed in `console/plugin.yaml`:

```yaml
routes:
  - {id: play, path: /play, page: sa_cva_py_playground.html, function: CVAPLAY, title: SA-CVA Playground}
menus:
  - {menu: sa_cva_py, label: SA-CVA Playground, route: play, icon: calculator, desc: "Edit a small book ..."}
```

The page calls the engine's playground output (`sacva-playground`) with `book-from: given` and the rows, or `demo` for the packaged demo book (`python/sa_cva/playground-book.yaml`).
The engine computes it with the **same maths** as the daily capital, which is the rule for every Playground: grid, explanation and formula from one code path. The UI tiers, Home and Sutras
are in [section 7](MODULE_DEVELOPER_GUIDE.md#7-ui) of the Module Developer Guide.

## 12. Acceptance

`tests/<id>.acceptance.yaml` is asked by the doctor on a running install. A strong one names a word and a golden figure:

```yaml
acceptance:
  checks:
    - {name: sa_cva_py is loaded, get: /modules/sa_cva_py/commands}
    - name: SA-CVA Playground demo book
      get: /m/sa_cva_py/api/sa-cva-sacva/outputs/sacva-playground?book-from=demo
      expect:
        - {field: tables.0.rows.102.28, label: SA-CVA capital, equals: 59698.15}
        - {field: tables.0.rows.102.33, label: buckets capped, equals: 4}
```

```bash
python3 tools/drishti.py doctor --acceptance
```

## 13. Pack, verify, install

```bash
# 1. regenerate and check the generated files
python modules/sa_cva_py/tools/refresh_engines.py --check
# 2. unit tests, no server
python -m pytest modules/sa_cva_py
# 3. pack the module (no Maven, no compiler); the server's commands need the install folder named, and the kit the Python its workers run
#    (the one the server uses: the drishti.python that setup wrote, or the PATH's python3 when the guide's pip commands installed into it)
export DRISHTI_HOME=<home>
export DRISHTI_PYTHON="$(command -v python3)"
java -jar <home>/lib/drishti-server-<version>-exec.jar module pack modules/sa_cva_py --out dist
# 4. the engine kit on the package, then the package rules and the 18 checks
java -jar <home>/lib/drishti-server-<version>-exec.jar module kit dist/sa_cva_py-0.2.0.dmod --cases modules/sa_cva_py/tests/kit
java -jar <home>/lib/drishti-server-<version>-exec.jar module verify dist/sa_cva_py-0.2.0.dmod --conformance --project modules/sa_cva_py
# 5. install into a modules folder, then restart
java -jar <home>/lib/drishti-server-<version>-exec.jar module install dist --into <Drishti home>/modules
```

The checks C1 to C18 are described in [section 11](MODULE_DEVELOPER_GUIDE.md#11-build-pack-and-check) of the Module Developer Guide.
The `.dmod` carries the Python package, each engine's descriptor and settings and any certificate, so no file goes to `lib/engines` and no site file is needed.
A module folder (not a package) runs its Python engines only on a single developer node with the developer switch on (`drishti.modules.dev`); a cluster and a production
node take the `.dmod`. To try the module on a free port with its own data folder:

```bash
python3 <home>/tools/drishti.py module run dist/sa_cva_py-0.2.0.dmod --port 18600 --dir <folder>   # tools/drishti.py is the Drishti checkout's or install's
```

Enabling the module, the application's modules list, loading its data and verifying in the console are in [section 12](MODULE_DEVELOPER_GUIDE.md#12-deploy-into-an-install).
Then `python tools/drishti.py sa_cva_py build --lake <data folder>/delta/sa_cva_py` loads the sample data and the engines compute.

## 14. Modules from before

A module packed before engines could be named in `module.yaml` ships a small engine JAR (`engines: {jars: [...]}`). It still loads as it did, and the two kinds of module can
be on together. To move one to the new form: delete its `engines/<project>/` Java project and its `pom.xml`, move each descriptor to `engines/descriptors/<id>.engine.yaml`
and the kit cases to `tests/kit/`, write the `engines.python` rows, raise `kernel:` to `">=1.1 <2.0"` and the module's version, and run the kit. The figures do not change:
the same Python runs through the same worker.

An engine id may be shipped by one module only. When two modules that are on ship the same engine id, the engine is blocked on every node and both modules are named;
turn one of them off and it starts.

## 15. Troubleshooting

| You see | Cause | Fix |
|---|---|---|
| `module kit` fails every case with ENG-7004, no Python interpreter | the kit's workers find no Python: it reads `DRISHTI_PYTHON` only, not the server's settings | `export DRISHTI_PYTHON=<the server's Python>` (step 3 of section 13) |
| `refresh_engines.py --check` fails | a generated file differs from what the script writes (you changed an engine, contract or parameter) | run `refresh_engines.py` and commit what it writes |
| the package is refused naming `engines.python` | a row without its descriptor or settings, a wrong `entry`, or a descriptor no row names | the message names the file; fix it and pack again |
| an older server refuses the package (`kernel` or an unknown `engines` key) | the server's kernel API is older than 1.1 | install on a current server; keep `kernel: ">=1.1 <2.0"` |
| the engine is BLOCKED and two modules are named | both ship the same engine id | turn one module off |
| the engine is BLOCKED in a cluster or production from a module folder | a folder runs Python engines only on a developer node | pack it and install the `.dmod` |
| the certificate is not used | the Python code changed since the kit ran (another digest) | run `module kit` again and ship the new certificate |
| the engine refuses start with a `PY` message naming a library | the node's Python lacks a library of `python.host-requires` | run the `pip install` command the message prints |
| `ModuleNotFoundError: sa_cva` in a test | the test does not put `python/` on `sys.path` | insert `modules/<id>/python` as the sample tests do |
| `ImportError: drishti_engine_python` outside the worker | the import is not guarded | use the `try`/`except ImportError` stand-ins (section 4) |
| the kit reports a column mismatch | the engine returns columns in another order or type than the descriptor | build tables with `typed_table`; refresh after a contract change |
| the output is empty on a server | the lake has no input for the business date, or the lake folder is not `<data folder>/delta/<lake>` | check the date in the file name and the folder (section 8) |
| `no lake named ...` from `build` | `--lake` was given a name, not a folder | pass the folder path |
| C9 or V2 refuses the package | a native file in the Python folder or a wheel | pure Python only; name libraries in `host-requires` |
| two runs give different bytes | a clock, a random number or an unsorted set in the engine | remove it; seed or sort |
| the module is not there after copying the `.dmod` | no restart, a refusal in Admin, Modules, or the module switch is off | restart and read the refusal; see section 12.7 of the Module Developer Guide |

More messages and fixes of every module kind: [section 15](MODULE_DEVELOPER_GUIDE.md#15-troubleshooting) of the Module Developer Guide.

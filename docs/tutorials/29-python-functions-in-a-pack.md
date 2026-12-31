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
<!-- help
kind: tutorial
track: build-apps
minutes: 25
level: advanced
-->
# Tutorial 29 · Python functions in a pack

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

A pack can carry **Python functions**: small, named pieces of Python that run in the server's compute workers, outside the server's process, and that anyone who may call the
function catalogue calls by name, as the person who asks. A Sutra expression calls one with `call('<pack>/<name>@<version>', {...})`; a Java engine and another pack's Python
function call the same name. The caller cannot tell the language. In this tutorial you switch on the compute workers and the **compute-demo** sample pack, find its function in
Admin and on the command line, read the function and the part of `pack.yaml` that declares it, call it from an expression, see a call refused in words, read what an
administrator sees when a function is switched off, and add a function of your own. Each step shows the UI, the command line and the YAML. The contract (decorator, manifest keys,
types, retry and switch-off rules) has one home, [the Python runtime guide of the platform engines](https://github.com/drishti-platform/drishti-platform-engines/blob/main/python/README.md#pack-functions-write-declare-call); the
operator's side is in [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md) (section 15) and the function catalogue in [FUNCTION_CATALOGUE.md](../architecture/FUNCTION_CATALOGUE.md).

## Time to complete

About 25 minutes.

## Before you start

- The server running with the demo lakes ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), signed in as an administrator; a token with administrator rights for the command line.
- The compute workers need a Python 3.13 with `pyarrow` (the Python you run Drishti with, `drishti.python`, has it). Drishti installs nothing: a function whose package is missing is off, in words, with the command for you to run.
- [Tutorial 25](25-computed-panels.md) shows the compute workers in more detail; this tutorial is only about **functions**.

The compute-demo pack is **synthetic**: nothing in it is market data.

## What you will learn

- what a pack function is, where its code and its declaration live, and what `pure`, `people`, `pool`, `timeout` and `memory` mean;
- how the compute workers, off as shipped, are switched on for functions;
- where a function is listed (Admin → Compute → Functions, `compute functions`) and what its state words say;
- how a Sutra expression calls it, and how a refused call reads;
- what happens when a function keeps failing, and how an administrator switches it on again;
- how to add a function to a pack of your own.

## Step 1 · Switch on the compute workers and the sample pack

**On the server.** Start it from the repository folder with the pack added and compute on (both are off as shipped; the sample pack is not in the images, so `DRISHTI_PACKS_EXTRA_DIRS` names the folder that holds it):

```bash
DRISHTI_PACKS_EXTRA_DIRS=examples/packs \
DRISHTI_PACKS=core,market_data,world-economy,news-and-markets,compute-demo \
DRISHTI_COMPUTE_ENABLED=true DRISHTI_PYTHON=$(command -v python3) \
  java -jar lib/drishti-server-*-exec.jar
```

**What it uses.** `config/compute/compute.yaml` has a pool named `functions` for the functions packs declare; each pack's functions run in a pool derived from it (`fn-<pack>-<pool>`),
with the standard sandbox: no network, no new processes, writes only in the call's scratch folder.

```yaml
compute:
  enabled: ${DRISHTI_COMPUTE_ENABLED:false}      # false (as shipped): no worker starts, and every function is listed off, in words
  pools:
    functions:
      type: python
      engines: [drishti_engine_python.function:FunctionEngine]
      workers: { min: 0, max: ${DRISHTI_COMPUTE_FUNCTIONS_WORKERS:4} }
      memory: 1GB
      timeout: 30s
```

**In the UI.** Admin → Compute lists the pools. Open the **Functions** table under them.

![Admin, Compute: the pools and the Functions table](img/python-functions/01-functions-table.jpg)
*(screenshot filled in the heavy run: `python3 tools/docs/screenshots.py --guide pyfunctions`)*

**You should see** a row `compute-demo/path-sum@1` with the state **on**, its pool, its calls (0 so far) and no error. With compute off the same row says **off** and why: *compute is off*.

## Step 2 · The same list on the command line

```bash
python3 tools/drishti.py compute functions
```

**You should see** one row per function of the catalogue, in the columns `FUNCTION`, `STATE`, `CALLS`, `FAILED`, `P95 MS` and `REASON`:

```text
FUNCTION                 STATE      CALLS  FAILED  P95 MS  REASON
compute-demo/path-sum@1  available     0       0       0
```

`--json` prints the same rows with the pool, the source and the last error. The reference of a function is `<pack>/<name>@<version>`: a breaking change of a function is a new
version beside the old one, so a Sutra that names `@1` keeps working. Admin → Health carries the same as the figure `functions` (`GET /api/v1/admin/health`):
one row per pack, UP while every function of it is on.

## Step 3 · Read the function

The function is plain Python in a package of the pack's `python/` folder, `examples/packs/compute-demo/python/compute_demo_fns/paths.py`:

```python
import pyarrow as pa
import pyarrow.compute as pc

from drishti_engine_python import function


@function(name="path-sum", version=1, pure=True)
def path_sum(ctx, values):
    """One row: SUM and WORST (the smallest) of the PNL column; empty input gives nulls."""
    pnl = values["PNL"]
    return pa.table({"SUM": pa.array([pc.sum(pnl).as_py()], pa.float64()), "WORST": pa.array([pc.min(pnl).as_py()], pa.float64())})
```

- `@function(name, version, pure=...)` only labels the function; the worker checks that the label equals the manifest of Step 4 and switches the function off, in words, when it does not.
- The function gets `ctx` first, then each **declared input** as a `pyarrow.Table` (read in place from the host's file) and each declared parameter as a keyword.
- It returns a `pyarrow.Table`. Drishti keeps the declared output columns in the declared order, drops extra columns, and refuses a missing column or one of another Arrow type, naming the column (`PYT-4003`).
- `ctx.progress(fraction, words)`, `ctx.cancelled()`, `ctx.log` (a logger whose name is the words drishti, fn, the pack and the function joined by dots; the server logs it under the same name without the function, so a log level can be set per pack) and `ctx.call(ref, frames, **params)` (a Java function of the catalogue) are the rest of `ctx`.

The package name has at least one dot in its entry (`compute_demo_fns.paths:path_sum`): a top-level `*.py` file of that folder is a Calc snippet, never a function.

**In the UI.** None: the code is a file of the pack. **From the command line.**

```bash
sed -n 20,40p examples/packs/compute-demo/python/compute_demo_fns/paths.py
```

**YAML.** None here; the declaration is the next step.

**You should see** the function above and nothing new on the screen: this step is reading.

## Step 4 · Read the declaration

The server never imports pack Python; it reads the `python:` key of `pack.yaml` and the worker checks the code against it (`examples/packs/compute-demo/pack.yaml`):

```yaml
python:
  requires:
    - { name: pyarrow, range: ">=15" }       # checked, never installed
  functions:
    - name: path-sum
      version: 1
      entry: compute_demo_fns.paths:path_sum  # package.module:callable, imported inside the worker
      title: Book path sum
      kind: table                             # the only kind of function
      pure: true                              # no effect beyond the result: a crashed call may be retried once; a Sutra expression reaches pure functions only
      people: true                            # a person who holds functions:<pack> may call it; false: only this pack's own code
      pool: functions                         # a pool of config/compute/compute.yaml
      timeout: 30s
      memory: 1GB                             # resident private memory of one call; never above its pool's
      inputs:
        values: { columns: { PNL: float64 }, rows: 50000 }   # name, columns with type words, the most rows a call may bring
      output: { columns: { SUM: float64, WORST: float64 } }
```

The type words are `float64`, `int64`, `bool`, `utf8`, `date32`, `timestamp_us_utc`, `dict_utf8`, `decimal128(p,s)` and `list_float64[w]`; a parameter is one of the first four.
Other keys: `params` (`name: { type: float64, default: 1.0, min: 0, max: 10 }`, checked by the host before the worker sees them), `mergeable`, `needs` (names of `requires` entries a
function imports). A typo in a key, a duplicate name and version, a top-level entry or a missing module turns **that function** off in words; the other functions of the pack stay on.

This `python:` key of a **pack** declares functions. A **module** (a `.dmod`) has its own `python:` part in `module.yaml`: `version` (the least Python), `path` (package folders), `wheels` (vendored pure-Python wheels), `requires` (each needs a wheel) and `host-requires` (native libraries such as numpy that the node's own Python must already have: checked, never installed). The Python engines of a module are engine JARs shipped with it, not entries of this key. The forms are in [DEVELOPER_GUIDE.md, a module written in Python](../guides/DEVELOPER_GUIDE.md#16d-a-module-written-in-python) and [KERNEL_AND_MODULES.md, Python compute](../architecture/KERNEL_AND_MODULES.md#46-python-compute).

**From the command line.**

```bash
sed -n '/^python:/,/^[a-z]/p' examples/packs/compute-demo/pack.yaml
```

**You should see** that the manifest has no code and the code no manifest: Admin → Compute → Functions lists exactly what the manifest declares, and a function the manifest does not name is never run.

## Step 5 · Call it from an expression

A Sutra expression calls a pure function with `call(ref, inputs, params)`. The inputs are an object whose names are the declared inputs and whose values are lists of records;
the answer is a list of records (at most 50,000), here one record:

```yaml
- id: path-total
  kind: metric
  title: "Three days of a path, summed by a Python function"
  value: "call('compute-demo/path-sum@1', {values: [{PNL: 100}, {PNL: -250}, {PNL: 75}]})[0].SUM"
  label: "SUM of PNL"
```

**In the UI.** Put the panel in a Sutra of a pack of yours ([tutorial 19](19-build-a-pack-and-a-screen.md) makes one; Customize of [tutorial 24](24-customize-a-live-page.md) is the designer), save it and open a page that
uses it. The expression is checked by the same language as every other when the Sutra is linted, previewed or saved (`bi expr validate` checks BI's expression language: it answers that `call` is a function of Sutra expressions that BI's models, tables and rules do not run):

```bash
python3 tools/drishti.py sutra lint <your pack folder>
```

![A panel whose value is computed by a pack function](img/python-functions/02-call-panel.jpg)
*(screenshot filled in the heavy run)*

**You should see** `-75` in the panel (100 − 250 + 75), and, back in Admin → Compute → Functions, the row's **Calls** count go up and its **p95** show a figure in milliseconds. The call
ran as you: it is audited as `function-call` with the reference, the outcome and the milliseconds, never the values.

## Step 6 · A refused call reads in words

Change the expression's input to text, or to a name the function does not declare:

```text
call('compute-demo/path-sum@1', {values: [{PNL: 'ten'}]})     # a value that is not a number
call('compute-demo/path-sum@1', {rows: [{PNL: 1}]})           # no such input
call('compute-demo/path-sum@1', {values: [{PNL: 1}]}, {})     # fine: no parameters declared
```

**From the command line:** none; the expression runs when a page draws, as the person asking, so the refusal is read in the page (a lint of the file checks only that it parses). **YAML:** the declared inputs and parameters of Step 4 are what the call is checked against.

**You should see** the first two refused in the panel only, the page drawn as usual: `call: the input values, column PNL, row 1 is not a number`, and `call: compute-demo/path-sum@1 has
no input rows (inputs: values)`. A function that is not `pure` answers `call() in an expression reaches pure functions only`; a name that is not in the catalogue, `<name> is not in the
function catalogue`; a person without the permission `functions:<pack>` (or a function declared `people: false`) is refused by the gate. Nothing ran in any of them.

## Step 7 · When a function keeps failing

Two rules run on every Python function, per reference and per node, in memory:

| Rule | What happens |
|---|---|
| **Retry** | a `pure` function whose worker crashed (the process exited) is run once more in the same call; Admin counts it under *retried*. A time-out, a limit passed, the function's own error and a refusal are never retried, and neither is a function that is not pure. |
| **Switch-off** | a crash, a limit passed or a time-out counts one; any answered call (a result, or the function's own error) sets the count back to 0. At **three in a row** the function is off with the words `switched off after 3 failures in a row (last: ...) at <time>; an administrator switches it on again`. |

**In the UI.** A switched-off row in Admin → Compute → Functions has the state **off**, the reason in words and a **Switch on again** button. The pack's **Check packages again** button re-runs the package check
(`requires:`) after you install a missing library yourself.

![Admin, Compute: Check packages again above the Functions table, where Switch on again appears on a switched-off row](img/python-functions/03-check-packages.jpg)
*(screenshot filled in the heavy run)*

**On the command line** (administrators; both are audited with the reason):

```bash
python3 tools/drishti.py compute functions clear compute-demo/path-sum@1 --reason "tutorial 29"    # on a function that is on it answers: not switched off (DRS-9206)
python3 tools/drishti.py compute functions check compute-demo --reason "tutorial 29"
```

**You should see** the table of Step 2 again; a function that was off is on, with its count back at 0. A reason is required: without `--reason` the command stops at once, and the server refuses a decision without one (`409 DRS-9202`). A function that lacks a package is off with the exact offline command for you to run, for example `pip install --no-index --find-links <wheel folder> "numpy>=1.26"`; nothing is installed for you.

## Step 8 · Add a function of your own

In a pack of your own (tutorial 19), make the package and the function:

```text
my-pack/
  pack.yaml
  python/
    my_fns/
      __init__.py
      scale.py
```

```python
# python/my_fns/scale.py
import pyarrow as pa
import pyarrow.compute as pc

from drishti_engine_python import function


@function(name="scale-pnl", version=1, pure=True)
def scale_pnl(ctx, values, factor):
    ctx.progress(0.5, "scaling")
    return pa.table({"PNL": pc.multiply(values["PNL"], factor)})
```

and declare it beside the others in `pack.yaml`:

```yaml
python:
  requires:
    - { name: pyarrow, range: ">=15" }
  functions:
    - name: scale-pnl
      version: 1
      entry: my_fns.scale:scale_pnl
      pure: true
      people: true
      pool: functions
      timeout: 10s
      memory: 512MB
      inputs: { values: { columns: { PNL: float64 }, rows: 50000 } }
      params: { factor: { type: float64, default: 1.0, min: -1000, max: 1000 } }
      output: { columns: { PNL: float64 } }
```

**In the UI.** Admin → Compute → Functions lists the new row after the restart. **From the command line**, restart the server (or deploy the pack again, [tutorial 19 step 6](19-build-a-pack-and-a-screen.md#step-6--deploy-again-and-roll-back): `python3 tools/drishti.py pack deploy <bundle or folder> --to <packs folder>`) and list the functions as in Step 2. Call it with `call('my-pack/scale-pnl@1', {values: [{PNL: 2}]}, {factor: 10})`.

**You should see** `my-pack/scale-pnl@1` in the table, on, and the call answer `[{PNL: 20}]`. If the row says **off**, the reason names the key or the module (a typo, a duplicate, an entry without a dot, a package that is
not installed); fix it and press **Check packages again**.

## Next steps

- The Python runtime guide of the platform engines (linked above): mapped inputs for tables larger than the memory limit, `ctx.call` of Java functions, the types in full.
- [ENGINE_DEVELOPER_GUIDE.md section 11](../guides/ENGINE_DEVELOPER_GUIDE.md#11-calling-catalogue-functions-from-an-engine): a Java engine calling a catalogue function.
- [OPERATIONS_GUIDE.md section 15](../guides/OPERATIONS_GUIDE.md): the pools, the sandbox and the limits of the compute workers.
- [Tutorial 25 · Computed panels](25-computed-panels.md): the reactive connector that computes a kind on request.
- [ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md) and [ENGINE_DEVELOPER_GUIDE.md](../guides/ENGINE_DEVELOPER_GUIDE.md): where a Python engine sits in the platform and how to write one; the sample Python module of the Drishti Modules repository (the template of `drishti-modules/tools/modgen.py`) is the worked example with its own tutorial and Playground.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| every function **off**, *compute is off* | `compute.enabled` is false (as shipped) | start with `DRISHTI_COMPUTE_ENABLED=true` (Step 1) |
| a function **off** with a package named | a `requires` library is missing or too old in the Python of the workers | install it yourself with the offline command in the reason, then **Check packages again** |
| a function **off**, *switched off after 3 failures in a row* | three crashes, limits or time-outs | read the last error, fix the cause, **Switch on again** or `compute functions clear` |
| a function **off**, a key or module named | the manifest and the code disagree (a typo, a duplicate, an entry without a dot) | correct `pack.yaml` or the package, restart or deploy again |
| `PYT-4003` naming a column | the returned table does not match the declared output | return the declared columns with the declared Arrow types |
| `PYT-2072` | the call passed its `memory` | raise `memory:` (never above the pool's) or hand a large input over as a mapped input |
| `call() in an expression reaches pure functions only` | the function is not declared `pure: true` | declare it pure only when it has no effect beyond its result |

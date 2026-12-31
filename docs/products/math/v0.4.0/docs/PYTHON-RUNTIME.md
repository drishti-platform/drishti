<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# The Python runtime: what is built

Status: built. This page describes the runtime as the platform repositories ship it: drishti-api (the worker seam and its sandbox), drishti-platform-engines (the one SDK, `drishti_engine_python`, and the python engine), the Drishti framework
(`compute/drishti-compute`, the function catalogue, Admin and Health) and Drishti Math (the Arrow readers the host maps with). The operator's
view is OPERATIONS_GUIDE section 15 of the framework; the pack author's is `python/README.md` of drishti-platform-engines; the byte-level rules are
the engine API specification, sections 5.4 and 19.8. Not built, and said so in section 9: a cgroup limit, an import hook, the `network`
pool, the `batches` and `aggregate` kinds. The remote-worker transport is `docs/PYTHON-FLIGHT.md` (design only).

Python never runs inside the JVM: out-of-process CPython worker pools, Arrow files for the hand-off, packs declare their functions, package
manifests are checked and never auto-installed. No JNI, no GraalPy, no Jep.

## 1. What runs where

| Piece | Where | What it does |
|---|---|---|
| The worker supervisor: `Workers.start(WorkerSpec)` gives a `Worker` (`call`, `cancel`, `kill`, `status`); modes `fork` (Linux, macOS) and `warm` (Windows), isolation `standard` or `strict` | drishti-api `engine-host` | one supervisor for every engine; the wire has two frames for the worker's calls to the host and their answers (9 and 10) |
| The worker's boot, wire channel and sandbox (`boot.py`, `channel.py`, `guard.py`: audit hook, Landlock, `RLIMIT_CPU`, the resident-memory watch, `RLIMIT_AS` as a backstop) | drishti-api `engine-host` resources | the same code for every pool |
| The worker package `drishti_engine_python` (`worker.py`, `engine.py`, `items.py`, `function.py`, `manifest.py`, `packages.py`, `frames.py`, `pivot_fn.py`) and the python engine (pools, approved code) | drishti-platform-engines `python/` | **the one Python runtime** |
| `ComputeService`, `Pool`, `PythonFunctions`, `FunctionCatalogue`, `RunRules`, `FunctionStats`, `FunctionsHealth`, the function table in Admin → Compute | framework `compute/drishti-compute` | pools (named, per node, fair scheduling, fan-out), pack functions as members of the one function catalogue |
| `math-arrow` (`MappedArrowFile`, `MappedColumns`) | Drishti Math | an Arrow IPC file read in place, no copy |

## 2. One SDK

`drishti_engine_python` holds the worker loop and wire, the engine contract (`Engine`, `Inputs`, `Progress`, `Request`, `Result`,
`ComputeError`, `register_cache`), table access through pyarrow (`frames.py`), the function decorator and its context. pyarrow is
**required**: a worker without it says so in words and stops. There is one Arrow code.
NumPy, SciPy, Polars and the rest are the pack's own dependencies, declared in its manifest and checked, never installed.

```python
from drishti_engine_python import function, Ctx
import pyarrow as pa

@function(name="rates/curve-shift", version=1, pure=True)
def curve_shift(ctx: Ctx, curve: pa.Table, bump_bp: float = 1.0) -> pa.Table:
    ctx.progress(0.5, "shifting")
    ...
    return result
```

The arguments named in the manifest `inputs` are Arrow tables; the others are the manifest `params`, validated and typed by the host. `ctx`
offers `progress(fraction, words)`, `cancelled()`, `log` (standard error, tagged `fn|drishti.fn.<pack>|<function>|<request>|<message>`, which the
host routes to the logger it names), `scratch` (the request's writable folder), `mapped(name)` and `rows(name)` (section 8) and
`call(ref, frames, **params)`: a Python function calls a declared Java function (or another pack's) through wire frames 9 and 10, as the same
person. A function that touches the network, starts a process or writes outside `ctx.scratch` is refused by the sandbox with a
`PermissionError` whose words name the rule.

## 3. The function manifest

A pack declares its Python functions in `pack.yaml` under `python:`. The server reads the manifest only and never imports pack Python; a
worker imports the entries at its start and checks them against the manifest.

```yaml
python:
  version-range: ">=3.10,<3.14"
  requires:                              # checked, never installed
    - { name: pyarrow, range: ">=15" }
    - { name: polars, range: ">=1.0", optional: true }   # a function that lists it in needs: is off without it
  functions:
    - name: path-sum                     # the reference is <pack>/<name>@<version>
      version: 1
      entry: compute_demo_fns.paths:path_sum
      title: Book path sum
      inputs: { values: { columns: { PNL: float64 }, rows: 50000 } }    # rows: the cap; with mapped: true, rows: unbounded
      params: { scale: { type: float64, default: 1.0, min: 0, max: 10 } }
      output: { columns: { SUM: float64, WORST: float64 } }
      kind: table                        # the only kind built
      pure: true                         # the host may run it once more after a crash
      mergeable: false
      pool: functions                    # a pool of config/compute/compute.yaml; the function runs in its derived pool fn-<pack>-<pool>
      timeout: 30s
      memory: 512MB                      # resident private memory of one call, never above the pool's (section 5)
      needs: []
      people: true                       # callable by people holding functions:<pack>; otherwise only the pack's own code
```

1. **Catalogue.** Each function joins the one catalogue under `<pack>/<name>@<version>` with the engines' own functions; a caller cannot tell
   the language. Who may call is the permission family `functions:<pack or engine>` (a pack function must also say `people: true`; a pack's own code is
   `pack:<pack>`); every call writes one audit line. A Sutra expression calls a pure function with `call(ref, [inputs], [params])`.
2. **Schemas.** The host checks input tables before the call and the worker the output after it (`PYT-4002` with the words of `PYT-4003`
   naming the column); extra output columns are dropped, missing ones fail.
3. **Parameters** are scalars (`float64`, `int64`, `bool`, `utf8`), validated by the host (type, range, default) before the worker sees them.
4. **Versions.** A schema or meaning change is a new `version` beside the old; the catalogue lists both.
5. **Validation at pack load.** A typo in a key, a duplicate (name, version), a missing module: that function is off in words, the rest of
   the pack loads.

## 4. Types and nulls

One table for `inputs`, `output` and the Arrow files of the hand-off:

| Arrow | Python (pyarrow, Polars, NumPy) | Null |
|---|---|---|
| float64 | `pa.float64()`; Polars Float64; NumPy float64 | validity bitmap; NaN is a value, never a null |
| int64 | Int64 (a masked array when nulls exist, never silently float) | bitmap |
| bool | Boolean | bitmap |
| utf8, dictionary<utf8> (`dict_utf8`) | String, Categorical | bitmap |
| date32, timestamp[us, UTC] (`timestamp_us_utc`) | Date, Datetime(UTC) | bitmap; no local time zones on the wire |
| decimal128(p, s) | Decimal | bitmap |
| fixed_size_list<float64>[w] (`list_float64[w]`, P&L vectors) | Array(Float64, w) / a 2-D array | bitmap per row |

The table files, the compute transport (`ArrowTable`, `ArrowIpc`) and the manifest (`manifest.TYPES`) carry all of them. A zone other than UTC is
refused in words; nothing treats NaN as null; JSON answers turn NaN and infinities into null; an Arrow type outside the table is refused at the
manifest, not met at run time.

## 5. Memory and packages

**The limit is resident private memory.** `memory` of a pool (`compute.pools.<p>.memory`, `memory-mb` of the python engine) and `memory` of a
function count the anonymous, shared-memory and swapped pages of one request (fork) or of a worker (warm); the pages of a file the worker maps
do not count, so a function may read a store far larger than its limit.

- **Fork mode** (Linux, macOS): the worker's parent reads the child's resident private memory every 250 ms (`guard.ChildWatch`: on the child's pidfd or
  a pipe, no thread, no added latency) and kills it above the limit; the call ends `PYT-2072` "resident memory above the limit of N MB".
  `RLIMIT_AS` stays as a far looser backstop (`max(4 x memory, 8 GB)` plus the mapped files), `RLIMIT_CPU` is the CPU time, the child's
  `oom_score_adj` is 1000 (the kernel picks it, not the server). macOS is like Linux and not verified here.
- **Warm mode** (Windows): a watch in the worker reads its own private bytes every 250 ms and exits with code 86; the call ends `ENG-7001`.
- **A function's own `memory`** is the limit of its call when it is lower than the pool's; the host sends it as the call parameter
  `memory-bytes`, the worker takes the lower of the two in both modes, and a function never raises its pool's limit. A function with no `memory`
  runs under the pool's.
- **No cgroup is used on any system.** The ready line reports `cgroup=yes|no` (whether the worker's group is delegated) and nothing more.

**Packages are checked, never installed.** When a pack registers, a supervisor job (`drishti_engine_python.packages`) reads `importlib.metadata`
and never imports the package (no thread starts before the sandbox); a version is compared by its release numbers only. A missing package, a wrong
version or interpreter switches off the functions that need it (`optional: true` only those that list it in `needs`), `health()` names the
package and range, and the words give the exact offline command (`pip install --no-index --find-links <wheel folder> "numpy>=1.26"`). Nothing is
installed, no environment is made, nothing is downloaded; **Check packages again** (Admin → Compute, or `compute functions check <pack>`) registers the
pack's functions anew.

## 6. Security model

1. **Where code runs.** Only in worker processes under the supervisor. Pack functions run in a pool with the **standard** sandbox (audit hook: no
   sockets, no new processes, writes only in the request's scratch); a pool may be **strict** (Landlock: read the Python installation, system
   libraries and declared read paths, write only the scratch; Linux only, elsewhere no run). A person's approved code is strict-only.
2. **Trust of code.** Pack code is as trusted as pack Java. A person's approved code always gets a filtered copy of rows (row rules and masks
   applied by the host), never a shared map.
3. **Mapped files** (section 8) are opened by the worker before its sandbox closes, stay read-only, are checked again before the answer, and are given only
   to a pack function whose caller sees the whole table (a row subset only as a row index).
4. **Environment.** Workers start with an empty environment (no tokens, credentials or server settings; one thread per numeric library). A function
   gets data, never a connection.
5. **Output.** `print` and `logging` go to standard error, tagged by pack and function, into the host's log, never onto the wire. A function's own
   refusal reaches the person in its words, any other failure as "the computation failed (request <id>)" with the traceback in the log only.
6. **Production.** A dedicated low-privilege operating-system user for the server and its pools is the operator's to set up; no code enforces it.
7. **Official numbers.** Official risk numbers are computed in Java on the server; Python functions are for analytics, transforms, models and domain
   packs. The manifest carries no "official" flag; the rule is held by what the Risk module calls.

## 7. The call, failure and health

- **Call.** `Functions.function("pack/name@1")` (engine API 0.1.6, `EngineContext.functions()`) gives a `Call` with `input`, `mapped`, `param`,
  `deadline`, `forRequest`, `call`; the answer is a `FunctionResult` (tables, mapped columns or one value). Engines, Rachana and Sutra call through
  the same catalogue and know nothing of Python.
- **Failure.** A worker exit mid-call ends `ENG-7001` and the supervisor starts a new worker; fork mode means nothing of one request reaches the
  next. A `pure` function whose worker crashed is run once more in the same call; one that is not pure never is. A function whose worker crashed,
  passed its limits or ran out of time three calls in a row is switched off with its reason (that pack DEGRADED, its other functions unaffected)
  until an administrator clears it or the server restarts; its own errors never count, and an answered call starts the count again.
- **Health.** The figure `functions` of Health: one row per pack (UP, or DEGRADED with a reason per function that is off) and the derived `fn-*`
  pools; compute off is UP.

## 8. The hand-off: mapped Arrow files

A copied input is an Arrow IPC file in the request's scratch folder (`in/`). A **mapped** input (`mapped: true` in the manifest, `rows: unbounded`)
is a file the host already holds, an Arrow IPC file or a FLOAT64 matrix, whole, a row range or an ascending row index, which the worker maps
read-only instead of receiving a copy (`ComputeRequest.mapped`, engine API 0.1.7, SPEC 5.4 rules 8 and 9). The host names the file's identity
(device, inode, size, mtime in ns); the worker opens it before its sandbox closes, so the function never has a path; `Ctx.mapped(name)` is the whole
table and `Ctx.rows(name)` the row index (refused when the rows are the viewer's row subset); the worker checks the identity again before it answers
and a file rewritten meanwhile ends the call `PYT-4002`. The answer is one Arrow IPC file (batches of at most 65,536 rows and 8 MB) kept under
`<data>/compute/results/<request id>/`: the host maps it too (`MappedFunctionResult`, read in place through `math-arrow`), may pass it to the next
call as its lease without a copy (`FunctionResult.input`), and deletes it when the caller has done with it; a folder a killed server left is swept at
the next start.

## 9. Counters and what is not built

**Counters.** The catalogue counts every call per function reference, whatever its source: calls, failures, retries, p50 and p95 of the last
512 and the last error with its time. They are the rows of **Admin → Compute → Functions**, of `GET /api/v1/admin/compute` (`functions`) and of
`python tools/drishti.py compute functions [--json]`; the two actions (`clear`, `recheck`) need a reason and are audited as `function-clear` and
`function-recheck`.

**Not built.** The `batches` and `aggregate` function kinds (a function is `kind: table`); a cgroup v2 limit; an import hook that holds imports to
the manifest's `requires`; the approved `network` pool; a per-function permission key in the manifest (`people: true` and the `functions:<pack>`
family do that job); a Java `PythonFunctions` service of its own (the catalogue is the one call API); remote workers (`PYTHON-FLIGHT.md`).

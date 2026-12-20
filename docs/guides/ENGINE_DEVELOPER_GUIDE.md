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

# Writing a hosted engine

A hosted engine is a computation delivered as **one JAR**, built against the JDK-only engine API, dropped into `lib/engines` of an install and
started by the engine host of the kernel. This guide is for the person who writes one. The normative text is the engine specification
(the drishti-api repository's `spec/1/SPEC.md`); every rule below cites its section, and the specification wins where this guide is shorter. What the host
does with an engine once it is installed (folder, engine file, inputs, access, licence, lifecycle, switch-off) is in
[ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md); the four parts of the system and the word "engine" are defined in
[MICROKERNEL.md section 5](../architecture/MICROKERNEL.md).

**Which kind of engine to write.** A hosted engine is a separate JAR with its own class loader, its own version and its own descriptor: use it
for a computation that is delivered, versioned and licensed apart from Drishti (an application's own engines are this kind). A computation that is
part of a module, shares its beans and ships in its `.dmod` is a built-in engine (`ComputeEngine`), and a computation written in Python is a
compute worker: both are in [DEVELOPER_GUIDE.md section 12.5](DEVELOPER_GUIDE.md#125-how-to-create-a-compute).

## 1. What a hosted engine is

- A JAR holding the engine's classes, its private libraries merged in, one descriptor per engine at
  `META-INF/drishti-engine/<id>.engine.yaml`, and one line per engine class in `META-INF/services/com.ash.drishtiplatform.api.engine.Engine`
  (SPEC 17.2).
- Built against `engine-api`, whose sources import the JDK and `com.ash.drishtiplatform.api.engine` only. Nothing in the engine's sources or build names a
  host: not `com.ash.drishtiplatform.framework`, not a `drishti.` setting, not Spring or a servlet type (SPEC 17.1). The same JAR runs in the kit with no host.
- Rows come only through `Inputs` (and `Supplier` ports); an engine never reads a file, a socket or a store itself (SPEC 8.4).
- One engine API version is stated in the descriptor (`api`), and the host blocks a JAR built for an API it does not provide, in one sentence
  naming both versions (`ENG-1002`; SPEC 17.5). This guide describes engine API 0.1.4 (the one the installed `lib/engines` is built against: `/api/v1/engines/platform` states it).

## 2. The API you implement

Implement `Engine` and `Session` (SPEC 4.1, 4.2) and a capability interface per capability you declare (SPEC 4.3). **Start from `EngineBase`**
(`com.ash.drishtiplatform.api.engine.EngineBase`; SPEC 7.1 rule 8): it holds the lifecycle state and its transition rules, the meter, the descriptor, the failure
words, `health()` and `stats()`.

- Two constructors: `EngineBase(String id)` reads the descriptor from the JAR's own file; `EngineBase(Descriptor)` takes one you built. The
  constructor does no work.
- The lifecycle methods are final. You write the hooks `onInit`, `onStart`, `onSuspend`, `onResume` and `onShutdown`, and, when the engine can
  be impaired while it runs, `healthReasons()` (one line per failed check, each starting with the check's name). A hook that throws leaves the
  engine `FAILED` with its words. A call out of order is `ENG-5020` and changes nothing.
- `health()` always agrees with the lifecycle: `UP` and `DEGRADED` only while running, `SUSPENDED` while suspended, `DOWN` otherwise
  (SPEC 7.4). It is a field read: no lock, no I/O. `stats()` is typed counters kept by the meter (SPEC 7.5).
- **Memory you hold is counted.** `Session.memoryBytes()` reports bytes held now (heap, direct and mapped), cheap and called often.
  `Session.trim(bytes)` gives back the warm part of a session when the host is short of memory: called outside the host's locks and
  concurrently with asks, it answers the bytes it released, and `memoryBytes()` falls by as much. The default gives nothing back (SPEC 7.2
  rule 6 and 7).
- **Columns are read in place.** `Columns` is a read-only view of the host's memory, valid while its lease is open; a read after the lease
  ends is `ENG-5024`, never a crash. Never copy a column to keep it past the call (SPEC 18).
- **Workers are the host's.** An engine that needs a process asks `EngineContext.workers()` (`Workers`); it holds no `ProcessBuilder`, no
  thread and no interpreter path. A host without the seam gives `ENG-7005` and the engine is off there (SPEC 5.4).

## 3. The descriptor

One strict YAML 1.2 document: a repeated key, a tag or an unknown key is `ENG-1001` (SPEC 6.1).

| Keys | Rule (SPEC 6.2) |
|---|---|
| `engine`, `id`, `version`, `title`, `about`, `publisher`, `product`, `api`, `inputs`, `outputs` | required. `version` is the engine's own semantic version; `api` is the lowest engine API the JAR needs (`"0.1.1"` when it uses `EngineBase`, `"0.1.3"` when it uses `EngineContext.tableFiles()`, `"0.1.4"` when `platform` states `math`); `product` is the product id the installation's licence must grant |
| `platform`, `codes`, `licence`, `snapshot`, `options`, `params`, `capabilities`, `partition`, `uses`, `limits`, `aliases`, `ui` | optional |

An **input** names its `contract`, says `about`, lists the `columns` it reads (**only these are delivered**) and may say `required`
(default true), `mode`, `key`, `scope-columns`, `changes`, `ordered-by` and `per` (SPEC 6.2.1). An **output** says `title`, `about`, `columns`
and, for a table, its `key`; its inputs fall in at most one of `needs`, `needs-any` and `optional` (SPEC 6.2.2). Every input that is not
required must be named by some output. The rules the schema cannot say are SPEC 6.4.

## 4. The kit's laws you will meet

The kit proves the laws below; a rule marked [K] in the specification is a finding when it fails.

- **Names by key, never by position.** A figure of a workbook is a defined name `OUT_<OUTPUT>_<COLUMN>` and the key of its row a name
  `KEY_<OUTPUT>_<KEYCOLUMN>`. Build them only with `Cell.outName`, `Cell.keyName` and `Cell.keyText`; the kit finds the row by its key
  (SPEC 8.3 rules 5 and 6).
- **Optional inputs.** An output that declares an input `optional` must still be answered without it (SPEC 6.2.2, 6.4 rule 10).
- **Notes.** An answer given without an optional input carries the note `answered without <input>: <outputs>`, built with
  `Answers.withoutOptional(answer, descriptor, absent)` (SPEC 8.2 rule 5).
- **Missing inputs are never an exception and never filled in.** A missing required input gives `NOT_FOUND` or `PARTIAL` with a `Missing`
  line; an engine never estimates, defaults or prices to fill one (SPEC 8.2).
- **Explain.** Every measure cell can be explained with steps whose Rachana formulas recompute the figure; the workbook's defined names
  recalculate to the same figures (SPEC 8.3).
- **Coverage.** A case must show each optional input changing its output (SPEC 12.5 rule 1).

## 5. The scan

The kit scans every class of the JAR (SPEC 8.4) and reports three verdicts:

| Verdict | Finds | Exemptions |
|---|---|---|
| `contained` | a network connection, a process, an exit, a thread or an executor | never |
| `deterministic` | the clock, a system property, the environment, unseeded random, reflection | allowed, with a reason |
| `static state` | a non-final static, a mutable static final, an array | allowed, with a reason |

Exemptions are lines `class member : reason` in `META-INF/drishti-engine/scan-exemptions.txt`. The list only shrinks: an exemption that
matches no finding is itself a failure. A JAR whose classes reference `System.exit`, `Runtime.exit` or `Runtime.halt` is refused when the
host discovers it (`ENG-1018`): nothing of it runs.

## 6. Errors

Throw `EngineException` with an `ENG-` kind and code where one says the same fact (SPEC 11.1, 11.2). An engine with `codes: XYZ` in its
descriptor may throw `XYZ-nnnn` codes for refusals particular to it, each listed in `META-INF/drishti-engine/<id>.codes.yaml` (`code`,
`kind`, `meaning`), and the kit needs a case for each (SPEC 11.3). The words a customer reads for each `ENG-` code are in
[ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md).

## 7. What the host does around you

- **Lifecycle calls are bounded.** The host runs creation, `init`, `start`, `suspend`, `resume` and `shutdown` on a thread of the engine's own,
  outside its locks, and waits at most `limits.start-timeout` (default 60 s). A late call leaves the engine `FAILED` with `ENG-1017`; the server
  and every other engine carry on (SPEC 7.1 rule 9). Return quickly from `init` and `start`; load lazily.
- **Cancel is yours to honour.** `Control.check()` throws `ENG-5010` (cancelled) or `ENG-5011` (deadline); call it inside long loops, within
  the descriptor's `cancel-latency` (SPEC 5.3).
- **An error of the virtual machine quarantines the engine.** An out-of-memory in one of its calls quarantines that instance (`ENG-5027`): every later
  request is refused and its sessions are abandoned, never closed under a running call; the administrator starts it again (SPEC 7.3).
- **Your memory is a slice, and you see only it.** The context gives you your budget (`context.memory()`): reserve before you allocate more than
  1 MB and release when the call or session ends. A reservation within your floor is always given; above it you borrow while the pool has
  room, and the host asks the engine's sessions to give back first (`Session.trim`), so implement it for any warm state you can rebuild. A
  reservation the host cannot make room for is `ENG-5002`: the engine stays usable, so catch it and answer in words. Never read
  `Runtime.maxMemory()` to size anything; the floor and the ceiling are the operator's, in the engine file
  ([MEMORY_AND_STATE.md](../architecture/MEMORY_AND_STATE.md) section 3.1).
- **Suspend keeps your state.** A suspended engine refuses asks with `ENG-5023` before they reach you; after `resume` the same request must
  give the same answer bit for bit (SPEC 7.1 rules 4 and 6).
- **Switch-off drains.** Asks in flight finish before the engine's sessions unmap; the lifecycle, the bound, the quarantine and the switch
  are described in [ENGINES_IN_DRISHTI.md section 7](../architecture/ENGINES_IN_DRISHTI.md).

## 8. Build, test, drop in

1. **Write.** The worked example is SPEC 16 (descriptor, implementation sketch, a kit case, the engine file); `engine-sample` in the
   drishti-api repository is the build template (the `README.md` sections "Writing an engine" and "Engine obligations"). Keep `engine-api`
   and any family library in scope `provided`, merge private libraries into the JAR, and set the manifest entry `Engine-Api`.
2. **Test.** Unit-test on `EngineHarness.of(MyEngine.class)`, which gives a session to ask, explain and change with no JAR and no case file.
   Write cases under `tck/cases/<id>/` and run the kit on the packaged JAR: every legal and illegal transition, the laws, explain and workbook,
   coverage and the scan.
3. **Drop in.** Copy the JAR to `<home>/lib/engines`, write the engine file `config/engines/<id>.yaml`, restart the node. The host lists the JAR
   with its SHA-384 and every engine it registers; an engine with a JAR and no file is `not configured`, and the host offers a template made
   from the descriptor. The drop-in test proves the copy, suspend, licence, version and removal steps with the server jar as built ([TEST_HARNESS.md section 3.33](../architecture/TEST_HARNESS.md#333-the-drop-in-test-plug-and-play-proven-every-release)).

**Shipped in a module, and engines in Python.** A module carries its engines as JARs: `engines/<name>.jar`, named in `engines: {jars: [<name>.jar]}` of
`module.yaml`, with each engine's settings in `engines/<id>.yaml`; `module pack --jar` places a given JAR there. The engine host installs them with the
node's own, under the same rules as above. A computation written in Python is an engine JAR too (a Maven project `engines/<project>/` with the generated
worker shell and the Python package; the worker runs in the host's supervised pool): the sample Python module of drishti-modules (the template of `drishti-modules/tools/modgen.py`) is the worked shape, and
[DEVELOPER_GUIDE.md section 1.6d](DEVELOPER_GUIDE.md#16d-a-module-written-in-python) describes the layout.

**The engine file** (SPEC 9; `config/engines/wmean.yaml`, the specification's example):

```yaml
drishti:
  engines:
    wmean:
      enabled: ${DRISHTI_WMEAN_ENABLED:true}
      snapshot: { hot: 5 }
      triggers:
        - { on: request }
        - { on: data-version }
      outputs:
        mean-by-group: { serve: [ protocol ], live: true }
      access: { opens: [ role:analyst ], visibility: core.all-rows }
      limits: { memory-mb: 64, request-seconds: 5 }
```

`enabled` is the file's value of the engine's switch; an administrator's change in Admin is a switch-ledger entry above it
([SWITCHES.md](../architecture/SWITCHES.md)). Every setting of the file is in [CONFIGURATION.md](../admin/CONFIGURATION.md).

**See it running**, in the three ways every step of a guide shows:

| Way | What to do |
|---|---|
| Admin (UI) | Admin → Engines lists each JAR with its SHA-384, its engines and versions, and each engine's state and words |
| API | `GET /api/v1/engines/platform` states the engine API, the platform packages and the native libraries this server provides; `GET /api/v1/admin/engines/host` lists every hosted engine with its JAR, bindings, sessions and triggers ([API_REFERENCE.md](API_REFERENCE.md)); `GET /api/v1/engines/<id>/health` and `/stats` answer for one engine |
| CLI | `python tools/drishti.py server engines list` and `show <id>` print the engines and their states; `on` and `off` switch one with a reason ([CLI_REFERENCE.md](CLI_REFERENCE.md)) |

**In an IDE.** The drishti-api repository ships launchers: IntelliJ opens the repository root and links `java/pom.xml`, VS Code opens
`drishti-api.code-workspace`, and both run the kit on the sample JAR (`Engine: run kit (sample)`); Java only, so PyCharm is not needed.
Drishti's own IDE setup is in [IDE_GUIDE.md](IDE_GUIDE.md).

## 9. Drishti Math in an engine

Drishti Math is the host's fourth family library: one copy per server, parent-first, with its natives. To use it, add `engine-math` and `math-core` to the build in scope `provided`, say `api: "0.1.5"` and
`platform: { math: "<major.minor>" }` in the descriptor, and read host data through `MathViews` (SPEC 18.4). The view is the host's memory, not a copy; it is valid while the call's lease is open.

```java
@EngineFunction(name = "row-mad", version = "1.0", description = "The median absolute deviation of one row's values (Drishti Math, Robust.mad)")
public double rowMad(DoubleVectors rows, int row) throws EngineException {
    return Robust.mad(MathViews.row(rows, row), false);            // a Vec over the row's buffer: no copy
}

@EngineFunction(name = "row-sum", version = "1.0", mergeable = true, description = "The sum of the given rows' values (Drishti Math, SpanReduce)")
public double rowSum(DoubleVectors rows, RowSet set) throws EngineException {
    return SpanReduce.sum(MathViews.rows(rows, set));              // one Span, one chunk a row, following the engine lease
}
```

`MathViews.row`, `rows` and `numbers` refuse with `ENG-5024` when the lease closed; a `Span` made before the close fails with a Drishti Math exception in words at its next access. Do not keep a view past the call.
`FloatVectors` are not adapted (Drishti Math is float64); add float rows into a `double[]` in the host's order. The code above is the fixture of the kit's own tests (`VectorStatsSession` in `engine-sample`, run by `VectorStatsKitIT`).

## 10. Declared functions

A public method of the engine's **session class** marked `@EngineFunction(name, version, description)` is a declared function (SPEC 19.7). Parameters may be `RowSet`, `FloatVectors`, `DoubleVectors`, `Columns`,
`int`, `long`, `double`, `boolean` and `String`; the result `int`, `long`, `double`, `boolean`, `String`, `double[]` or `Table`. A mergeable function (`mergeable = true`) has a method marked
`@EngineFunction.Merge(name, version)` taking one `List` of its partials and returning its result type.

1. **Index.** Name the processor in the build, so the JAR carries `META-INF/drishti-engine/functions.idx`:

```xml
<plugin>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <proc>full</proc>
    <annotationProcessorPaths>
      <path><groupId>com.ash.drishtiplatform.api.engine</groupId><artifactId>engine-processor</artifactId><version>${engine.api.version}</version></path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

2. **Covariant session.** Declare `public MySession session(Snapshot, Inputs, Control)` (the session class, not plain `Session`): the host binds the functions to that class.
3. **The kit** has a group `functions`: the index matches the annotations in the class files, every function binds, the session class is declared.
4. **The host** reads the index without loading a class, binds each function (`AVAILABLE` or `OFF` with the reason) and calls it as one request of the engine. Listing, enabling and mapping a function, and
   its access, licence and audit, are the host's.

## 11. Calling catalogue functions from an engine

From engine API 0.1.6 `context.functions()` is the host's function catalogue: the Python functions packs declare and the declared functions of the hosted engines, under one
reference `owner/name@version`. A caller cannot tell the language. A call runs as the person whose request the engine is serving:

```java
try (FunctionResult r = context.functions().function("compute-demo/path-sum@1").input("values", table).forRequest(request).call()) {
    Table sums = r.tables().get("result");
}
```

`forRequest(request)` names the request in flight (the host knows whom it runs for); a request that is not in flight is `ENG-3008`. The host owns who may call what and the audit line of
every call; an engine on a host with no catalogue gets `Functions.NONE` (`ENG-7011`). The types and rules are SPEC section 19.8; the pack side (the manifest keys, the decorator and
`ctx.call`) is in the Python runtime guide of the engines repository.

## 12. Frames from an engine

From engine API 0.1.11 `context.frames()` runs a frame plan (the plan format v1 of Drishti Math; its frame-contract page) over tables and Arrow files, and hands the answer back to be read in place. No frame type crosses the API: the plan is JSON text, data goes in as a `Table` or a `MappedInput`, the answer is a `FrameResult`. The host chooses the engine (`compute.frames.engine`: the Java engine or Polars in the `frames` pool; the answers are equal) and `FrameResult.engine()` says which ran.

```java
// the plan is built with Drishti Math's LazyFrame (or written by hand) and sent as text
String plan = LazyFrame.scan("t", schemaFrame).groupBy("DESK").agg(Expr.col("PNL").sum().alias("PNL")).plan().toJson();
try (FrameResult r = context.frames().plan(plan).source("t", table).forRequest(request).run()) {
    Columns sums = r.table().columns();                          // read in place, no copy
    try (FunctionResult f = context.functions().function("risk/top-desks@1")
            .mapped("desks", r.mapped().get()).forRequest(request).call()) {      // the answer file is the next call's input
        ...
    }
}
```

- **Sources.** A `Table` may hold float64 (`number`), int64 (`integer`), bool (`boolean`) and utf8 (`string`) columns; a date, a decimal or a list column is `ENG-3009` naming it. A file source is `MappedInput.arrowFile(path)` (one record batch; a matrix is `ENG-3009`).
- **Before any data moves** the host reads the plan and checks it against the sources: bad JSON, an unknown operation, a missing attribute, a source the run was not given, a type or schema error are all `ENG-3009`, in the words of the frame contract. A failure while the plan runs is `ENG-9000` in words.
- **Who may read what.** `forRequest(request)` names the person (`ENG-3008` when the request is not in flight). A file source whose physical columns include one the person has masked is refused; when the person's rows are cut by a row rule, a file source must be given as the person's row subset (`MappedInput.select(index)`), and only those rows are read. A `Table` is the engine's own copy and carries its own view.
- **The answer** is one Arrow file the host keeps until `close()` (safe to call twice). `table().columns()` reads it in place; `mapped()` hands it on to `Functions.Call.mapped` or to another run's `source` without a copy.
- **One audit line** per run (`frame-run`: the person, the sources by name, the engine, the rows out, the milliseconds; never a value). A host with no frames answers `Frames.NONE`: every call is `ENG-7012`. The types and rules are SPEC section 19.9.

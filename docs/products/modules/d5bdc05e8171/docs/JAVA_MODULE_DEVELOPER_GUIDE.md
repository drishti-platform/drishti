---
title: Java Module Developer Guide
audience: developers who write a Drishti module with Java engines or Java code
summary: "Write a Drishti engine in Java: the Engine API, descriptors, sessions, the Maven project, the engine kit, the JAR and how a module ships it, with the engine-sample weighted-mean engine as the worked example"
---
<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->

# Java Module Developer Guide

This guide is for the developer who writes an **engine in Java**: a class that computes a kind (a table) from other kinds, on the server, with the platform's lifecycle, memory
accounting, cancellation and visibility rules. The general rules of every module (naming, `module.yaml`, data, BI, UI, documents, checks C1 to C18, deploy) are in the
[Module Developer Guide](MODULE_DEVELOPER_GUIDE.md); this guide links to its sections instead of repeating them. The other languages: [Python](PYTHON_MODULE_DEVELOPER_GUIDE.md)
and [Rust](RUST_MODULE_DEVELOPER_GUIDE.md) (planned).

**Choose Java when** the engine needs the full contract (sessions over a snapshot, incremental changes, partitions, explanations, a formula workbook), or when it must run at
the speed of the JVM next to the server's own memory. Choose [Python](PYTHON_MODULE_DEVELOPER_GUIDE.md) for maths that is easier to write and read in Python.

The worked example is **`wmean`**, the weighted mean of a value by group, from the `engine-sample` project of the Drishti engine API. It is small enough to read in one sitting and
shows the whole contract. Its files:

```
engine-sample/
  pom.xml
  src/main/java/com/ash/drishtiplatform/api/sample/engines/
    WmeanEngine.java              the engine: lifecycle, opens a session
    WmeanSession.java             one snapshot: answers asks, explains, applies changes
    Observations.java, Sums.java  the data and the arithmetic
  src/main/resources/META-INF/
    services/com.ash.drishtiplatform.api.engine.Engine       the engines of the JAR, one class a line
    drishti-engine/wmean.engine.yaml                         the descriptor
  tck/cases/wmean/mean-by-group.yaml                         hand-worked cases for the kit
  src/test/java/.../SampleKitIT.java                         runs the kit on the packaged JAR
```

Contents: 1 The model · 2 The descriptor · 3 The engine class · 4 The session · 5 Registering the engine · 6 The Maven project · 7 Test with the kit · 8 Ship it in a module · 9 Rules of a good engine · 10 Troubleshooting.

---

## 1. The model

| Term | Meaning |
|---|---|
| **Engine** | one object per engine instance. Lifecycle: `init`, `start`, `suspend`/`resume`, `shutdown`. It acquires nothing in its constructor. |
| **Descriptor** | the engine's declaration, read from the JAR's `META-INF/drishti-engine/<id>.engine.yaml`: inputs, parameters, outputs, limits, capabilities. |
| **Snapshot** | the state of the world one session is about (a business date, a data version). |
| **Session** | the engine's loaded state for one snapshot. Opened with `session(snapshot, inputs, control)`, closed when done. |
| **Request** | what is asked of a session: the outputs wanted, the parameters, the viewer's visibility, a seed. |
| **Answer** | the result: a status (`COMPLETE`, `NOT_FOUND`, ...), tables, and a stamp that says what version, options and request produced it. |

The host owns data, security and threads. An engine starts no thread, keeps no timer, reads no clock but the context's and holds nothing derived from a request outside a session.

## 2. The descriptor

The descriptor is a YAML file beside the code. It is the single source of what the engine takes and gives, so the host, the console and the kit all read it. From `wmean.engine.yaml`:

```yaml
engine: 1
id: wmean
version: 1.0.0
api: "0.1.1"
snapshot:
  dimensions: [ { name: date, type: date, label: Business date } ]
inputs:
  observations:
    contract: stats/observation@1
    about: One row per observation. A row without a value or a weight is left out.
    key: [ ID ]
    columns: [ ID, GROUP, VALUE, WEIGHT ]
    scope-columns: [ GROUP ]
    changes: rows
params:
  min-weight: { type: number, default: 0, min: 0, label: Minimum weight, help: Observations with a smaller weight are left out. }
outputs:
  mean-by-group:
    title: Weighted mean by group
    params: [ min-weight, what-if ]
    key: [ GROUP ]
    columns:
      - { name: GROUP,  type: string,  nullable: false, label: Group }
      - { name: COUNT,  type: integer, nullable: false, label: Observations }
      - { name: WEIGHT, type: number,  nullable: false, label: Total weight }
      - { name: MEAN,   type: number,  nullable: false, label: Weighted mean, measure: true, exact: bits }
capabilities: [ explain, workbook, incremental, partition, progressive ]
partition: { input: observations, unit: GROUP }
limits:
  memory: { fixed-bytes: 65536, per-row-bytes: { observations: 40 } }
  cancel-latency: 200ms
ui: { group: Statistics, words: [ WMEAN ] }
```

Points to read carefully:

- **`api`** is the engine API version the JAR was built against; the manifest of the JAR (`Engine-Api`) must equal it, and the kit checks that.
- **`inputs`** name kinds by contract; `key` identifies a row; `changes: rows` says the engine can take row changes without a reload.
- **`outputs.columns`** fix the names and types. `measure: true` marks a figure; `exact: bits` promises the same bits on every run.
- **`capabilities`** are promises the kit then tests: `explain`, `workbook`, `incremental`, `partition`, `progressive`. Declare only what the code does.
- **`limits`** feed memory accounting and cancellation: the engine reserves memory against them and checks for cancellation inside its loops.
- **`ui`** gives the command word the engine appears under.

## 3. The engine class

Extend `EngineBase`, which implements the `Engine` interface's lifecycle, health and statistics, and give it the descriptor's id. Implement `session(...)`. From `WmeanEngine`:

```java
public final class WmeanEngine extends EngineBase implements Assembling {

    static final String ID = "wmean";
    static final String INPUT = "observations";
    static final String OUTPUT = "mean-by-group";

    private volatile TableSchema schema;

    public WmeanEngine() {
        super(ID);
    }

    @Override
    protected void onInit(EngineContext context) {
        this.schema = descriptor().schema(OUTPUT);
    }

    @Override
    public Session session(Snapshot snapshot, Inputs inputs, Control control) throws EngineException {
        InputTable t = inputs.table(INPUT);
        if (!t.present()) {
            return new WmeanSession(context(), meter(), schema, snapshot, null, List.of(), null);   // a missing table is an answer, not a failure
        }
        MemoryBudget.Reservation hold = context().memory().reserve(65_536 + 40L * Math.max(t.rows(), 0), INPUT);
        try {
            Observations.Builder rows = new Observations.Builder();
            control.check();                         // cancel if the host asked
            rows.add(t.columns(VIEW));               // read columns in place; the rows kept are copied
            control.check();
            return new WmeanSession(context(), meter(), schema, snapshot, rows.build(), List.of(), hold);
        } catch (EngineException | RuntimeException e) {
            hold.close();                            // release the reservation if the open fails
            throw e;
        }
    }
}
```

The lifecycle `Engine` itself requires (all provided by `EngineBase`, override only what you need):

```java
public interface Engine {
    Descriptor descriptor();                 // equals the JAR's descriptor file; cheap; same value every call
    void init(EngineContext context) throws EngineException;      // validate options; acquire nothing
    void start() throws EngineException;     // acquire native libraries, caches; warm up
    void suspend() throws EngineException;   // stop taking work; keep state
    void resume() throws EngineException;    // cheap; no answer changes
    Session session(Snapshot snapshot, Inputs inputs, Control control) throws EngineException;
    Health health();                         // UP, DEGRADED, SUSPENDED or DOWN; cheap; no I/O
    EngineStats stats();                     // counters, latencies, cache hits
    void shutdown();                         // release everything; idempotent
}
```

Refuse with an `EngineException` that carries a code, a kind and a message **written for the person who sees it**:
`new EngineException("ENG-5021", Kind.REFUSED, "no partials to assemble")`.

## 4. The session

A session answers asks over one snapshot and holds the data loaded for it. `ask` is the heart. From `WmeanSession`:

```java
@Override
public Answer ask(Request request, Control control) throws EngineException {
    return meter.measure(() -> compute(request, control), 0, 0);       // the meter counts, times and classifies the call
}

private Answer compute(Request request, Control control) throws EngineException {
    Observations base = rows;
    if (base == null) {
        return Answers.notFound(context, this, request,
                List.of(new Missing(WmeanEngine.INPUT, "stats/observation@1", snapshot, lacking, request.outputs())));
    }
    Filter see = visibility(request);                                   // the rows the viewer may see
    double min = ((Number) request.param("min-weight")).doubleValue();
    Sums sums = Sums.of(base, see, min, control);                       // a fixed order of summation: the same bits every run
    return Answers.complete(context, this, request, List.of(sums.table(schema)));
}

private static Filter visibility(Request request) throws EngineException {
    Filter see = request.visibility() == null ? null : request.visibility().rows().get(WmeanEngine.INPUT);
    if (see == null) {
        throw new EngineException("ENG-4002", Kind.NOT_PERMITTED, "the request names no rows of observations it may read");
    }
    return see;
}
```

The three habits this shows:

1. **A missing input is an answer** (`Answers.notFound` with a `Missing` naming the table), never an exception.
2. **Always apply the viewer's visibility** (`request.visibility()`), and refuse in words when a request names none. Two viewers with different row rules must get different answers from the same session.
3. **Be deterministic.** Sum in a fixed order; floating-point sums in a different order give different bits, and the kit repeats every case to check.

Optional capabilities are interfaces on the session, each matched by a `capabilities:` entry: `Explaining` (`explain(request, cell, control)` returns the steps and formula of one figure, which
must recompute to it), `Incremental` (`apply(changes)` takes row changes without a reload), `Partitioned` and `Assembling` (a computation in partials that assemble to the whole), and
`control.interim(...)` for an early estimate. Implement a capability only when you declared it.

`Control` is the host's handle on a call: call `control.check()` in every loop of more than a moment so a cancelled request stops within the declared `cancel-latency`. Every
reservation (`context().memory().reserve(...)`) is closed when the session closes.

## 5. Registering the engine

An engine JAR is found by `ServiceLoader`. List each engine class, one per line, in `META-INF/services/com.ash.drishtiplatform.api.engine.Engine`:

```
com.ash.drishtiplatform.api.sample.engines.WmeanEngine
com.ash.drishtiplatform.api.sample.engines.GroupTotalsEngine
```

and put each descriptor at `META-INF/drishti-engine/<id>.engine.yaml`. The class needs a public constructor with no parameters that does no work. The descriptor and the class are matched by
id (`super(ID)` and `id:`), and the kit refuses a JAR where they differ. Several engines may share one JAR (this sample has two).

## 6. The Maven project

An engine project is a plain Maven jar whose only compile dependencies are the host's and are `provided`: the host shares them, so they never go inside your JAR. From the sample's `pom.xml`:

```xml
<properties>
  <!-- the engine API this JAR is compiled against: the manifest says it, the descriptors' api must equal it (the kit checks) -->
  <engine.api.built>0.1.1</engine.api.built>
</properties>
<dependencies>
  <dependency><groupId>com.ash.drishtiplatform.api.engine</groupId><artifactId>engine-api</artifactId><scope>provided</scope></dependency>
  <dependency><groupId>com.ash.drishtiplatform.api.engine</groupId><artifactId>engine-tck</artifactId><scope>test</scope></dependency>
  <dependency><groupId>com.ash.drishtiplatform.api.engine</groupId><artifactId>engine-processor</artifactId><scope>test</scope></dependency>
</dependencies>
<build>
  <plugins>
    <plugin>
      <artifactId>maven-jar-plugin</artifactId>
      <configuration><archive><manifestEntries><Engine-Api>${engine.api.built}</Engine-Api></manifestEntries></archive></configuration>
    </plugin>
    <plugin>
      <!-- the kit on the packaged JAR, as a host will meet it -->
      <artifactId>maven-failsafe-plugin</artifactId>
      <executions><execution><goals><goal>integration-test</goal><goal>verify</goal></goals></execution></executions>
      <configuration>
        <systemPropertyVariables>
          <engine.jar>${project.build.directory}/${project.build.finalName}.jar</engine.jar>
          <engine.cases>${project.basedir}/tck/cases</engine.cases>
          <engine.kit.out>${project.build.directory}/kit</engine.kit.out>
        </systemPropertyVariables>
      </configuration>
    </plugin>
  </plugins>
</build>
```

Import the engine API's BOM in `dependencyManagement` for the version, build with JDK 25, and keep the build on your own Maven repository folder
(`-Dmaven.repo.local=<folder>`). In a module repository the same project sits at `modules/<id>/engines/<project>/pom.xml` (a Python module needs none: its engines are named in `module.yaml`,
[Python guide, section 5](PYTHON_MODULE_DEVELOPER_GUIDE.md#5-declare-engines-and-kinds)).

## 7. Test with the kit

The **engine kit** (`engine-tck`) is the test every engine passes. You write the cases; the kit supplies the harness and the laws. A case names the rows given, the request, and the answer
by hand. From `tck/cases/wmean/mean-by-group.yaml`:

```yaml
cases:
  - id: two-groups
    source: "by hand: A = (10×1 + 20×3) / 4 = 17.5; B = (5×2) / 2 = 5"
    reference: true
    request: { outputs: [ mean-by-group ], params: {}, visibility: all, seed: 0 }
    expect:
      status: complete
      tables:
        mean-by-group:
          columns: [ GROUP, COUNT, WEIGHT, MEAN ]
          rows:
            - [ A, 2, 4, "0x4031800000000000" ]      # 17.5, compared by bits
            - [ B, 1, 2, 5 ]

  - id: a-viewer-of-group-b-sees-only-b
    source: "filter equivalence, by hand"
    request: { outputs: [ mean-by-group ], params: {}, visibility: { observations: { eq: [ GROUP, B ] } }, seed: 0 }
    expect:
      status: complete
      tables: { mean-by-group: { columns: [ GROUP, COUNT, WEIGHT, MEAN ], rows: [ [ B, 1, 2, 5 ] ] } }

  - id: a-new-observation-arrives
    source: "by hand: A = (10 + 60 + 30×4) / 8 = 23.75"
    changes: [ { input: observations, upserts: [ { ID: o4, GROUP: A, VALUE: 30, WEIGHT: 4 } ] } ]
    request: { outputs: [ mean-by-group ], params: {}, visibility: all, seed: 0 }
    expect:
      status: complete
      tables: { mean-by-group: { columns: [ GROUP, COUNT, WEIGHT, MEAN ], rows: [ [ A, 3, 8, 23.75 ], [ B, 1, 2, 5 ] ] } }
```

Write the arithmetic in `source:`. Cover the happy path, a refusal, an absent input, a viewer with a narrower view, a change, and a what-if. One JUnit class runs the kit on the packaged JAR:

```java
class SampleKitIT {
    @Test
    void bothEnginesOfTheJarPassTheKit() throws Exception {
        List<KitRun.Report> reports = KitRun.jar(Path.of(System.getProperty("engine.jar")),
                new KitRun.Settings(Path.of(System.getProperty("engine.cases")), Path.of(System.getProperty("engine.kit.out")), null, null));
        assertThat(reports).extracting(KitRun.Report::engine).containsExactly("wmean", "group-totals");
        for (KitRun.Report r : reports) {
            assertThat(r.failures()).as(r.label()).isEmpty();
        }
    }
}
```

The kit runs every case more than once and checks laws: repeatability, thread-safety, batching, order, filter equivalence, interleaving, incremental changes equal a reload, additivity of partials, seed,
explanations that recompute, what-if overlays, filter push-down, interim answers and isolation between sessions. Run it with `mvn verify` in the engine project.

## 8. Ship it in a module

A module with a Java engine ships the JAR inside its `.dmod`. In `module.yaml` name the JAR; the engine's host settings go in `engines/<id>.yaml`:

```yaml
engines:
  jars: [my_module.jar]
```

```yaml
# engines/wmean.yaml: the host's settings of the engine (a site's config/engines/wmean.yaml above it wins)
drishti:
  engines:
    wmean:
      enabled: true
      inputs:  { observations: { kinds: [ observation ] } }
      asks:    { refresh: { outputs: [ mean-by-group ], as: system } }
      outputs: { mean-by-group: { store: { lake: "${lake.root}/my_module", table: mean-by-group, mode: by-snapshot } } }
      triggers: [ { on: data-version, ask: refresh } ]
      access:  { visibility: row-rules }
```

The kinds the engine reads and writes, the lake tables, the command words, the console pages and the documents are the module's, written as in the
[Module Developer Guide](MODULE_DEVELOPER_GUIDE.md) (sections [4](MODULE_DEVELOPER_GUIDE.md#4-create-a-module), [5](MODULE_DEVELOPER_GUIDE.md#5-data), [7](MODULE_DEVELOPER_GUIDE.md#7-ui),
[8](MODULE_DEVELOPER_GUIDE.md#8-commands)). Java code that belongs to the module but is not an engine (a Java module) lives in `java/<id>/`, whose pom the module's aggregator pom builds
([section 11.1](MODULE_DEVELOPER_GUIDE.md#111-maven-mvn-verify)); it may use only the public kernel API (check C1).

Pack, verify and install exactly as for any module:

```bash
mvn -B -f modules/<id>/engines/<project>/pom.xml verify        # the engine JAR and the kit
java -jar <home>/lib/drishti-server-<version>-exec.jar module pack modules/<id> --out dist
java -jar <home>/lib/drishti-server-<version>-exec.jar module verify dist/<id>-<version>.dmod --conformance --project modules/<id>
java -jar <home>/lib/drishti-server-<version>-exec.jar module install dist --into <Drishti home>/modules
```

A **standalone** engine JAR (not inside a module) is dropped into the install's `lib/engines` folder and the server finds it at its next start; its settings go to `config/engines/<id>.yaml`.
Deploy steps, switches and verification are in [section 12](MODULE_DEVELOPER_GUIDE.md#12-deploy-into-an-install).

## 9. Rules of a good engine

- **Deterministic.** The same inputs, parameters and seed give the same bits. Fixed summation order, no clock, no unseeded random.
- **Honest.** Refuse in words. A missing table is `NOT_FOUND` with the table named; a request that names no visibility is `NOT_PERMITTED`.
- **Bounded.** Reserve memory before you take it; check `control` in every loop; declare `limits` truthfully.
- **Isolated.** Nothing per viewer in a static field or a shared cache; sessions share nothing mutable.
- **Cheap to ask.** `health()`, `stats()` and `descriptor()` are cheap and never block or do I/O.
- **Computed from supplied data.** An engine computes; it does not fetch from outside the host's inputs.
- **Small.** Many small engines beat one large one; each has its own descriptor and kit cases.

## 10. Troubleshooting

| You see | Cause | Fix |
|---|---|---|
| the kit says the descriptor does not match the class | the id in the file and in `super(ID)` differ, or the descriptor is not at `META-INF/drishti-engine/<id>.engine.yaml` | make them equal |
| the engine is not found | the class is not listed in `META-INF/services/com.ash.drishtiplatform.api.engine.Engine`, or has no public no-argument constructor | list it; add the constructor |
| the kit refuses the `api` | the manifest's `Engine-Api` and the descriptor's `api` differ | set both from one property (`engine.api.built`) |
| a law fails on repeat or order | a non-deterministic sum or a shared mutable field | fix the order; remove the state |
| a capability test fails | `capabilities:` names one the code does not implement | implement it or remove it |
| a call does not stop when cancelled | no `control.check()` in a long loop | check inside the loop |
| two viewers see the same rows | the visibility filter is not applied | apply `request.visibility()` to every read |
| C1 refuses a Java module | a class imports kernel internals | use the public kernel API only |

More messages and fixes of every module kind: [section 15](MODULE_DEVELOPER_GUIDE.md#15-troubleshooting) of the Module Developer Guide.

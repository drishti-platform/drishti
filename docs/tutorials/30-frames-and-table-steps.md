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
track: bi
minutes: 20
level: intermediate
-->
# Tutorial 30 · Frames and table steps

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

A **frame** is a table of numbers, text and flags that you shape before anything else reads it: filter, group, join, sort, roll. A **plan** says how, as one small JSON document of the
*frame contract* of Drishti Math (plan format version 1); a **frame engine** runs it. The host has two, and the answers are equal: the **Java engine** of the maths library, always present,
and **Polars**, in the compute pool `frames`, preferred when it is installed. Three callers use them: a Java engine (`context.frames()`), a Sutra entry written `steps: [...]` (a **table step**,
sent over the Data Protocol), and the lake's frames. In this tutorial you see which engine serves, choose one, write a plan and run it as a table step against a table of your server, watch it
refuse what a person may not read, and read the audit line. Each step shows the UI, the command line and the YAML. The reference is the [Data Protocol, section 6.7](../guides/API_REFERENCE.md), the plan format is
section 2 of the frame contract of [Drishti Math](https://github.com/drishti-platform/drishti-math), and the measured figures are in [BENCHMARK.md section 8.10](../admin/BENCHMARK.md#810-frame-engines). The engines you can choose are the two named here; the benchmark also measures a SQL engine for comparison only, which is not a frame engine of the host.

## Time to complete

About 25 minutes.

## Before you start

- The server running with the demo lakes ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), signed in as an administrator; a token for the command line (`DRISHTI_TOKEN`; [tutorial 1, step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line)).
- Compute on (`DRISHTI_COMPUTE_ENABLED=true`, as in [tutorial 29](29-python-functions-in-a-pack.md) step 1): without it Polars cannot run and the Java engine serves every plan.
- For Polars: `polars>=2.0,<3` and `pyarrow>=15` in the Python of the workers (`drishti.python`). Drishti installs nothing; without Polars every step below still works, on the Java engine.
- A table of this server with one text column and one number column. Any table from `GET /api/v1/rdp/tables` that has them will do; the examples call the table `TABLE`, its text column `GROUP_COL` and its number column `NUM_COL`.

## What you will learn

- the two frame engines, the setting `compute.frames.engine` (`auto`, `java`, `polars`) and what *serving* and *degraded* mean in the health answer;
- what a plan is, and how to write one for a group-by;
- how a table step runs over the Data Protocol as the caller: masks, row rules, limits and refusals;
- what the audit line `frame-run` says, and that it never holds a value;
- how a Java engine runs the same plan with `context.frames()`.

## Step 1 · See which engine serves

**In the UI.** Admin → Compute lists the pool `frames` among the pools. Admin → Health does not draw the `frames` figure (its *frames sent* count is of live-channel messages, not of these frames): the setting (`engine`), the engine serving (`serving`), the Polars version (`polars`) and what Polars cannot run (`unsupported`) are in `GET /api/v1/admin/health`, below.

![The compute pools: frames, served by the Polars frame engine](img/frame-engines/02-frames-pool.jpg)

**On the command line.**

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/health | python3 -c "import json,sys; print(json.dumps(json.load(sys.stdin).get('frames'), indent=2))"
```

**YAML.** None for this step: it only reads what Step 2 sets.

**You should see** the figure. With Polars in the workers' Python and the setting `auto`:

```json
{ "engine": "auto", "serving": "polars", "polars": "2.2.0", "unsupported": [ "..." ], "reasons": [], "degraded": [] }
```

Without Polars, `serving` is `java`, `reasons` says why with the exact command for you to run (`<python> -m pip install --no-index --find-links <wheel folder> "polars>=2.0,<3"`), and `degraded` repeats it while the setting is not `java` (Health then
shows DEGRADED; plans keep running on the Java engine). With compute off nothing is wanted of Polars and nothing is degraded.

## Step 2 · Choose the engine

**The YAML.** The setting is in `config/compute/compute.yaml`:

```yaml
compute:
  frames:                          # the frame engine: engine auto (Polars when it is up and can run the plan, else Java), java or polars
    engine: auto                   # auto, java or polars
    pool: frames                   # the pool that runs the frame engine (its one engine: drishti_engine_python.frame:PolarsFrameEngine)
    streaming-above: 256MB         # inputs of this many bytes or more run in Polars' streaming engine
    timeout: 10m                   # one frame run's budget
  pools:
    frames:
      type: python
      engines: [drishti_engine_python.frame:PolarsFrameEngine]   # this one engine only: the pool lists nothing else
      workers: { min: 0, max: ${DRISHTI_COMPUTE_FRAMES_WORKERS:2} }
      memory: 2GB
```

| Setting | Means |
|---|---|
| `auto` | Polars when it is up and can run the plan, else the Java engine; the answer is the same |
| `java` | the Java engine only, in the server's process; nothing leaves it |
| `polars` | Polars in the `frames` pool; a plan Polars cannot run is refused in words |

The `frames` pool is Drishti's own translator (`PolarsFrameEngine`), never people's code, and runs with the standard sandbox. The settings are read at start (restart to change them); the pool's
workers are processes outside the server's heap, `DRISHTI_COMPUTE_FRAMES_WORKERS` sets how many this node runs.

**You should see**, after setting `engine: java` and restarting, `"serving": "java"` and an empty `degraded` in Step 1's figure; set it back to `auto` for the rest.

## Step 3 · Write a plan

A plan is a tree of nodes; every node is `{op, inputs, exprs, attrs}` and every expression `{op, args, attrs}`. This plan reads the source named `t`, groups it by the text column and sums the number column:

```json
{"v":1,"root":{"op":"group_by","inputs":[{"op":"scan","inputs":[],"exprs":[],"attrs":{"source":"t"}}],
 "exprs":[{"op":"alias","args":[{"op":"sum","args":[{"op":"col","args":[],"attrs":{"name":"NUM_COL"}}],"attrs":{}}],"attrs":{"name":"TOTAL"}}],
 "attrs":{"keys":["GROUP_COL"]}}}
```

The operations are `scan`, `select`, `filter`, `with_columns`, `group_by`, `join`, `join_asof`, `sort`, `limit`, `concat`, `unpivot` and `pivot`; the expressions are arithmetic, comparison, logic, null handling, `cast`, the
aggregates (`sum`, `mean`, `min`, `max`, `count`, `len`, `std`, `var`, `median`, `quantile`, `first`, `last`, `n_unique`) and the windows (`rolling_*`, `cum_sum`, `shift`). Columns are float64, int64, bool and text; a null
propagates, groups come in order of first appearance, and an integer overflow is an error, never a wrap. A plan with an unknown operation, a wrong number of inputs or a missing attribute is refused in words before any data moves.

**In the UI.** None: a plan is written by Rachana from a `steps:` entry (Step 4) or by an engine (Step 7). **From the command line.** Save the plan as `plan.json` (`cat > plan.json`, paste, end with Ctrl+D). **YAML.** None: a plan is JSON.

**You should see** nothing yet: the plan is a document. Save it as `plan.json` for Step 4.

## Step 4 · Run it as a table step

Every table of the server says `frame` in its `can`. A table step is a query that carries the plan and names the table each `scan` reads:

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H "Content-Type: application/json" \
  -d "{\"frame\": {\"plan\": $(cat plan.json), \"sources\": {\"t\": \"TABLE\"}}, \"limit\": 20}" \
  http://localhost:18480/api/v1/rdp/tables/TABLE/query
```

**In the UI.** A Sutra entry written `steps: [...]` is planned by Rachana into the same plan and sent in the same query when a page shows it; Admin → Compute lists the pool whose worker runs it. **YAML.** The entry is the Sutra's own `steps:` list (the Rachana reference of the Sutra language has its operations); the query above is what it sends:

**You should see** `{table, version, columns, values, total}`: one row per group, the columns `GROUP_COL` and `TOTAL`, `values` at most `limit` rows (the default and the cap are 10,000) and `total` the whole answer. NaN and infinities
are `null`. Nothing besides `frame`, `limit` and `params` may be given in such a query (`422 rdp.query.invalid`).

## Step 5 · It runs as you

Each source is read as the caller: its masks and row rules apply before the plan sees a row, so a person gets the answer over what they may read, and only the columns the plan names are read where the table is a kind's own live
table (a masked column is never asked for the frame). Try the refusals:

```bash
# a plan that names a column of a type frames do not take (a date, a list), or one that is not in the table
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H "Content-Type: application/json" \
  -d "{\"frame\": {\"plan\": $(cat plan.json), \"sources\": {\"t\": \"nothere\"}}}" http://localhost:18480/api/v1/rdp/tables/TABLE/query
```

| Answer | Because |
|---|---|
| `403 rdp.forbidden` | the plan names a column the caller has masked |
| `422 rdp.query.invalid` | the plan does not fit its sources, a column is of a type frames do not take (the column is named), or the plan has more than 32 nodes |
| `404 rdp.table.unknown` | a source is not a table the caller may read |
| `413 rdp.limit.rows` | a source holds more than 2,000,000 rows |
| `504 rdp.limit.time` | the run took longer than 10 seconds |
| `422 rdp.query.unsupported` | the table cannot run steps (compute off: the host has no frame service) |

**You should see** the unknown source answered in words with `404 rdp.table.unknown`; a plan is never half-run. Frames take text, integer, number and boolean columns; ask for those only.

## Step 6 · Read the audit line

**In the UI.** Admin → Audit log, newest first (type your own user name in the filter): the lines whose action is `frame-run`. **From the command line** (there is no `drishti.py` audit command; the REST call is in [API_REFERENCE.md](../guides/API_REFERENCE.md)):

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" "http://localhost:18480/api/v1/admin/audit?limit=200" | python3 -c "import json,sys; print([e for e in json.load(sys.stdin) if e.get('action')=='frame-run'][:3])"
```

**YAML.** None; the line is written for every run.

**You should see** one line for the run of Step 4: the person, the tables, the engine and the rows and milliseconds, for example `ok engine=polars rows=12 41 ms`. A refused run writes none. The line never holds a value.

## Step 7 · The same plan from a Java engine

An engine runs a plan through `context.frames()` (engine API 0.1.11): no frame type crosses the API; the plan is JSON text, data goes in as a `Table` or a mapped Arrow file and the answer is read in place.

```java
String plan = LazyFrame.scan("t", schemaFrame).groupBy("DESK").agg(Expr.col("PNL").sum().alias("PNL")).plan().toJson();
try (FrameResult r = context.frames().plan(plan).source("t", table).forRequest(request).run()) {
    Columns sums = r.table().columns();              // read in place, no copy
    String ran = r.engine();                         // "polars" or "java"
}
```

**In the UI.** None. **From the command line**, build and run the engine as its guide says. **YAML.** The engine is chosen by `compute.frames.engine` of Step 2.

The host chooses the engine by the setting of Step 2; a file source whose physical columns include one the person has masked is refused, and when the person's rows are cut by a row rule the file must be handed over as the person's row
subset. The guide is [ENGINE_DEVELOPER_GUIDE.md section 12](../guides/ENGINE_DEVELOPER_GUIDE.md#12-frames-from-an-engine); frames of the lake's promoted columns (`LakeFrames`) are in the
[developer guide](../guides/DEVELOPER_GUIDE.md).

**You should see** the same rows as Step 4 whichever engine `r.engine()` names; the engine's call is audited as `frame-run` as well.

## Next steps

- [BENCHMARK.md section 8.10](../admin/BENCHMARK.md#810-frame-engines): the Java engine and Polars on six plans, with a SQL engine measured beside them for comparison.
- [API_REFERENCE.md](../guides/API_REFERENCE.md): the Data Protocol's table routes.
- [Tutorial 29](29-python-functions-in-a-pack.md): Python functions, which run in the same compute workers.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| `serving: java` and a `reasons` line naming Polars | Polars is missing or outside `>=2.0,<3` in the workers' Python | install it yourself with the command in the reason (offline form), restart |
| `PYT-4002` *the frame engine needs polars...* | the same, on a call under `engine: polars` | the same; or set `engine: auto` |
| a plan refused before it runs | the plan names an unknown column or operation, or mixes types | the words name the column and the columns that exist |
| `ENG-9000` | a failure while the plan ran (an integer overflow, a median over NaN) | read the words; filter or cast first |
| the answer is refused above 256 MB | `compute.limits.max-result-bytes` | raise it in `config/compute/compute.yaml` for a larger answer |
| `rdp.query.unsupported` | compute is off, so the host has no frame service | start with `DRISHTI_COMPUTE_ENABLED=true` |

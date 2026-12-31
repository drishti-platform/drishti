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
# Benchmark


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

This is the one home of every benchmark of the Drishti framework: what is measured and why, the harness and the exact commands to run each
measurement again, the machine and the data, and the results by area (the pivot engine, the browser test lane, the BI scale gate, the grid engine of
Drishti Elements, the frame engines, and one installation: views, live updates, search, many users, soaks, memory and Drishti\*net). The server's own targets, and how to measure one installation, are in
[CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#16-tuning). A module that brings its own engines has its own benchmarks in that application's documentation.

**Measured and extrapolated are never mixed.** Every figure is one of three things, and says which:

- **measured**: a number a run produced, with its machine, data and command;
- **extrapolated**: a number computed from measured ones by a stated formula, labelled as such wherever it appears;
- **to be measured**: a cell the next full run fills; until then it holds no number.

## Contents

1. [What is measured, and why](#1-what-is-measured-and-why)
2. [The harness, and how to run each benchmark again](#2-the-harness-and-how-to-run-each-benchmark-again)
3. [Machine and data](#3-machine-and-data)
4. [The pivot engine at scale](#4-the-pivot-engine-at-scale)
5. [The browser test lane](#5-the-browser-test-lane)
6. [The BI scale gate](#6-the-bi-scale-gate)
7. [Drishti Elements: the grid engine at 1,000,000 rows](#7-drishti-elements-the-grid-engine-at-1000000-rows)
8. [Measuring one installation](#8-measuring-one-installation)
9. [Code volume by release](#9-code-volume-by-release)
10. [Reading the numbers, and their limits](#10-reading-the-numbers-and-their-limits)
11. [A large book: one million positions](#11-a-large-book-one-million-positions)
12. [Data quality checks on one business date](#12-data-quality-checks-on-one-business-date)
13. [Generated screens against hand-written ones](#13-generated-screens-against-hand-written-ones)

## 1. What is measured, and why

| Area | The question | Section |
|---|---|---|
| The pivot engine | a pivot of 5 to 75 GB on one node and three, cold and warm, with and without a rollup; approximate first and exact; 100 GB to 3 TB extrapolated | [4](#4-the-pivot-engine-at-scale) |
| The browser test lane | how long the console's browser tests take, on how many workers and how much memory, and how long each page takes to load | [5](#5-the-browser-test-lane) |
| The BI scale gate | one model query timed and its allocation counted, against budgets | [6](#6-the-bi-scale-gate) |
| The grid engine | a million rows: sort, filter, scroll frames, row groups, a client-side pivot | [7](#7-drishti-elements-the-grid-engine-at-1000000-rows) |
| One installation | how to measure one server and one cluster (views, live, search, type-ahead, many users, soaks, memory), the targets and gates, Drishti\*net's membership, gossip under load, HTTP/2 and the soak on real processes, resident memory | [8](#8-measuring-one-installation) |

**Why.** Two kinds of question decide a deployment: *will it answer in time* (latency at a given load) and *what does it need* (heap,
disk, CPU, cluster members). Each benchmark answers one of them for one area, at a size one workstation can hold, and states the formula
that carries it to a larger size. A workstation run is limited to one heavy job at a time and to sizes it can hold safely; the full sizes
run on a server.

## 2. The harness, and how to run each benchmark again

### 2.1 The tools

Everything is in `tools/bench/` (Python 3.13, standard library, bash, `curl`; Node for the grid benchmark), plus
opt-in Java benchmarks that are never part of the default test run. Each is listed in [CLI_REFERENCE.md](../guides/CLI_REFERENCE.md).

| Tool | What it measures |
|---|---|
| `pivot_bench.py` | the pivot engine at scale ([4](#4-the-pivot-engine-at-scale)): synthetic rows into a Delta lake of 5, 25 and 75 GB, views V1 to V5 on one node and three, cold and warm, with and without a rollup; the report with 100 GB to 3 TB extrapolated |
| `elements_grid.mjs` | the grid engine of Drishti Elements at a million rows ([7](#7-drishti-elements-the-grid-engine-at-1000000-rows)) |
| `measure.py`, `users.py` | one user, and a fixed number of simultaneous users against a server or a console ([8.3](#83-many-users-soaks-and-memory)) |
| `pinning.sh` (`pinload.py`, `mqpublish.py`) | virtual-thread pinning on Java 25 under 200 clients, from a JFR recording ([2.2](#22-virtual-thread-pinning)) |
| `net_soak.py`, `soak_check.py` | the Drishti\*net soak on real processes ([8.5](#85-drishtinet)) |
| `HotPathBenchmark` (`drishti-benchmarks`) | micro-benchmarks of the innermost hot paths ([8.2](#82-how-to-measure-one-server)) |
| `QualityTimingBenchmark` (`drishti-server` tests, opt-in) | the data quality checks of one business date in one pass ([12](#12-data-quality-checks-on-one-business-date)) |

**Rules for a run.** Scratch on disk, never a memory-backed `/tmp` and never the repository's `data/`; one heavy job at a time; the
machine otherwise idle (no other Drishti stack); each configuration alone.

### 2.2 Virtual-thread pinning

`pinning.sh` runs the server on Java 25 on a scratch lake under 200 concurrent clients with a JFR recording; the `jdk.VirtualThreadPinned` events are printed with `jfr print`.

```bash
tools/bench/pinning.sh data && tools/bench/pinning.sh rabbit-up
tools/bench/pinning.sh run delta 150     # config: delta | duckdb | files; seconds optional
tools/bench/pinning.sh rabbit-down
```

## 3. Machine and data

Every figure in this document was measured on one developer workstation:

| | |
|---|---|
| CPU | AMD Ryzen AI 9 HX 370, 12 cores, 24 hardware threads, up to 5.16 GHz |
| Memory | 61 GB; swap 8 GB |
| Disk | NVMe (Crucial P310, 1 TB) |
| OS | Ubuntu, Linux 7.x |
| JDKs | OpenJDK 25.0.4.1; the launcher (`tools/javacmd.py`) adds `-XX:+UseCompactObjectHeaders`. Runs marked "measured on Java 21" were made on OpenJDK 21.0.12.1 |

The data of each benchmark is synthetic and made by the harness, the same every time for the same arguments (the pivot engine's in [4.2](#42-the-data), the grid's in [7](#7-drishti-elements-the-grid-engine-at-1000000-rows)).

## 4. The pivot engine at scale

**Status: the plan and the harness; to be measured.** Nothing in this section is measured yet; every cell below is filled by the run
of 4.3, and the larger sizes of 4.4 are EXTRAPOLATED from those measured points, labelled so wherever they appear. The design is
[ARCHITECTURE.md section 26.13](../architecture/ARCHITECTURE.md#2613-tests-that-prove-it); what it measures is
[PIVOT_SCALE_AND_CUBES.md section 23](../guides/rupaka/PIVOT_SCALE_AND_CUBES.md#1-scale-sketches-rollups-progressive-answers-and-the-cluster).

### 4.1 What is measured

| Run | Lake | Nodes | Cache | Rollup | Views |
|---|---|---|---|---|---|
| P1 (warm-up) | 5 GB | 1, then 3 | cold, then warm | without, then with `DESK × month × CURRENCY` | V1 to V5 |
| P2 | 25 GB | 1, then 3 | cold, warm | without, with | V1 to V5 |
| P3 | 75 GB (25 GB a node) | 3 | cold, warm | without, with | V1 to V5 |
| 100 GB, 1 TB, 3 TB | **EXTRAPOLATED** from P1 to P3, never run here | 1 and 3 | | | |

The machine's disk is limited: at most 25 GB read by one node, about 75 GB of lake in all, so one node runs
at 5 and 25 GB and three nodes at 5, 25 and 75 GB, all on the same lake (it grows by appending days). The views: **V1** `sum` by desk ×
month; **V2** V1 and the distinct counterparties, ≈ (HyperLogLog) and exact; **V3** V1 and the p99 of the day's P&L, ≈ (KLL) and exact;
**V4** a six-level expansion (region, legal entity, desk, product group, product type, currency) with `sum` and `count`; **V5** a Python
mergeable function (only where Python functions are on, phase P2; otherwise recorded as not answered).

For each: the time to the first (≈) answer and to the exact one, the estimate's rows, bytes and seconds against what was read and how long
it took, the cells, the statements, whether a rollup answered, how many nodes computed it, and (from the servers' own measures) peak heap and DuckDB memory per node, spill bytes and the cache's hit rate.

### 4.2 The data

`tools/bench/pivot_bench.py generate` writes synthetic rows of one flat 40-column table from a **schema file**, through the domain-free generator
`tools/bench/schemagen.py` (JSON Lines, seeded: the same schema and seed make the same bytes). The framework's own schema is `workplan`
(`tools/bench/schemas/workplan.schema.json`; the table `bench_task`): ids, dates, team, squad, department, region, area, task type, currency,
vendor with its rating and country, owner, status, priority; the estimate and its USD value, rate, units, cost, actuals for the day, month and
year, risk score, penalty, variance, completion, slippage, the FX rate, duration, discount, margin, version, update time. Five years of business
dates, 250,000 vendors, 5,000 projects, clustered by date and team. `--schema <name or file>` names another schema (an application's own: a
name is looked up in the framework's `tools/bench/schemas/`, then in `$DRISHTI_APP_HOME/tools/bench/schemas/`) and `--param name=value`
changes its params; the schema's `bench` section names the table, the key, the views V1 to V5 and the rollup, so the benchmark names no domain.
An application ships its own schema in its own schema folder (an application module ships a `trades` schema, the table `bench_trade`: desks, books, counterparties, notionals,
P&L and sensitivities), which makes the same rows as the generator did before it was neutral (checked byte for byte by that application's
`tools/bench/test_trades_schema.py`); **the sections below that report measured runs of the earlier releases (4.4) were taken on those trades.**
`tools/bench/schemagen.py generate --schema <name> --out <folder>` writes any schema's kinds without a lake (`--parquet` also writes Parquet
through `tools/bench/schemagen_parquet.py`, the loading step; `--check` verifies keys and relations; `describe` lists a schema). It writes one
day as gzipped JSON Lines, loads it into Delta with the project's loader (`tools/ingest_jsonl.py`, domain `bench`), deletes the day's
file and goes on until the lake reaches the size; the next size appends days, never rewriting one. The same seed makes the same rows.

**Where.** A folder the operator names on the data disk (`--data-dir`): never `/tmp` (on this machine a 31 GB tmpfs shared with RAM),
never a memory-backed filesystem, never inside the repository. The runner refuses to start under **150 GB free** there, stops when the
disk falls under 20 GB free, and **deletes what it generated when the run ends** (`--keep` keeps it; `clean` deletes it later).

**Serving it.** The server reads the lake as the schema's table (`bench_task`; `bench_trade` for a trades schema) of domain `bench` (a pack declaring it, made from the JSON Lines by
`tools/packgen/pack_from_jsonl.py`, with `DRISHTI_DELTA_ROOT` at `<data-dir>/delta`), on the direct lake route; the three servers of a
cluster read the same folder (shared storage). The one-node runs use a server with `drishti.pivot.cluster.enabled: false` on the same
lake (`--single`).

### 4.3 How to run it

```bash
# what would run, and the disk it needs (nothing written)
python3 tools/bench/pivot_bench.py plan --nodes 3
# everything: 5, 25 and 75 GB, every configuration, the report; the data deleted at the end (--keep keeps it)
python3 tools/bench/pivot_bench.py all --data-dir /data/drishti-bench/pivot --nodes 3 \
    --servers http://<node-1>:18480,http://<node-2>:18480,http://<node-3>:18480 --single http://<node-1>:18490 \
    --token-file token.txt --cold-cmd "<restart the servers and drop the page cache>" --out tools/bench/results/pivot.jsonl
# or step by step
python3 tools/bench/pivot_bench.py generate --data-dir /data/drishti-bench/pivot --gb 5
python3 tools/bench/pivot_bench.py run --servers http://<node-1>:18480 --token-file token.txt --gb 5 --nodes 1 --cache warm --rollups with
python3 tools/bench/pivot_bench.py report tools/bench/results/pivot.jsonl > pivot-report.md
python3 tools/bench/pivot_bench.py clean --data-dir /data/drishti-bench/pivot
```

`--cold-cmd` is the operator's: a cold view comes after the servers restarted (their caches and DuckDB's empty) and the operating system's
page cache was dropped (`sync; echo 3 > /proc/sys/vm/drop_caches`, as root). A warm view is run once untimed first. Each result is one
JSON line:

```json
{"view": "V2", "exact_asked": false, "estimate_s": 41.2, "estimate_rows": 191000000, "estimate_bytes": 4800000000, "first_s": 1.1,
 "exact_s": 38.7, "estimate_ms": 12.0, "cells": 744, "rows_read": 191000000, "provider_ms": 37900, "from_cache": 0, "sets": 4,
 "rollup": null, "nodes": "computed on 3 nodes (a, b, c), one row shard each, partial states merged in node order", "error": null,
 "label": "25GB-3n", "gb": 25, "nodes": 3, "cache": "cold", "rollups": "without", "at": "2026-11-03T10:12:00-0500"}
```

(The figures in that line show its shape only; none is measured.)

### 4.4 Results

**Measured** (to be measured: filled by the run of 4.3, the `report` command's first table).

| Lake | Nodes | Cache | Rollup | View | First (≈) s | Exact s | Estimate s | Rows read |
|---|---|---|---|---|---|---|---|---|
| 5 GB | 1 | cold | without | V1 | *to be measured* | | | |

**EXTRAPOLATED** (a straight line through the measured 5, 25 and 75 GB points, the `report` command's second table; never measured):

| Nodes | Cache | Rollup | View | 100 GB (EXTRAPOLATED) | 1 TB (EXTRAPOLATED) | 3 TB (EXTRAPOLATED) |
|---|---|---|---|---|---|---|
| 3 | cold | without | V1 | *after the run* | | |

Read the extrapolations as section 10 says: straight lines through three points, orders of magnitude. Past what one node's disk and
memory hold, other effects (spill, object-store bandwidth, more files than the disk cache) bend the line; the decision on a distributed
SQL backend (ARCHITECTURE.md section 26) waits for measured common views over 5 minutes on three nodes, not for an extrapolation.

### 4.5 Server-side scale: a pivot and a thinned chart ask over 10,000,000 rows

**Measured**, one run, 2026-12-11, on the reference workstation of section 6.2 (12 cores / 24 threads, 61 GB; measured on Java 21) with two other lanes
running beside it (load average 3 to 5). The question: what does one server need to answer a pivot and a chart of it over 10 million
trades, with the chart thinned on the server (`ChartAsk`, [PIVOT_SCALE_AND_CUBES.md section 7](../guides/rupaka/PIVOT_SCALE_AND_CUBES.md#7-large-answers-thinned-charts-partial-marks-and-a-fixed-order))?

**Data.** 10,000,000 rows of the synthetic `bench_trade` table of 4.2 (`trade_row` of `tools/bench/pivot_bench.py`, 40 columns, 1,260
business dates, 250,000 counterparties), written as one zstd Parquet file of 882 MB in 288 s, outside any repository, deleted after the run.

**Route.** The direct lake route (DuckDB `read_parquet`, 6 of the 40 columns read), one node, no rollup, no result cache; the engine's own
`ScaleBenchmark` test (`engine-analytics`, runs only with `-Ddrishti.bench.parquet=<file>`), 2 connections, 4 DuckDB threads, DuckDB memory limit
1,024 MB, **Java heap capped at 384 MB** (`-Xmx384m`).

```bash
JAVA_TOOL_OPTIONS=-Xmx384m ./mvnw -o clean test -pl engine-analytics -Dtest=ScaleBenchmark \
    -Dengine.test.forks=1 -Ddrishti.bench.parquet=<file> -Ddrishti.bench.spill=<folder> -Ddrishti.bench.out=<report>
```

| Ask | Cells / points in | Points out | Cold | Warm (median of 3) |
|---|---:|---:|---:|---:|
| Pivot: `sum(NOTIONAL_USD)` by `TRADE_DATE` x `REGION` | 9,936 cells | 9,936 | 941 ms | 582 ms |
| Line chart of it, budget 500 a series (LTTB) | 7,449 points in 3 series | 1,500 | 612 ms | 561 ms |
| Area chart of it, budget 500 a series (lowest and highest of each slice) | 7,449 | 1,500 | 573 ms | 589 ms |
| Pivot: `sum(NOTIONAL_USD)` by `INSTRUMENT` | 705 cells | 705 | 127 ms | 91 ms |
| Bar chart of it, top 20 and `other` | 704 categories | 21 | 90 ms | 93 ms |

Each chart row is the pivot and the thinning together (the pivot is asked again, nothing is cached); the thinning itself is within the noise
of the pivot's time (about 5 to 25 ms). **Peak memory of the whole run: 601 MB resident (process peak, DuckDB included); Java heap 327 MB used of 402 MB.** Every
chart answer carried `marks` (`thinned: true`, the points in and out, the method, the rule in words); none was `partial`.

Read it with its limits: one run, one machine, a local NVMe disk, a table that fits the disk cache after the first ask (the cold column is the
first ask, not a dropped page cache), and views of a few thousand cells (a view of more than 20,000 cells is refused, not cut). Larger tables
and clusters are section 4; this row is what one node needs for the thinned chart path.

## 5. The browser test lane

The console's browser tests as the release drill runs them (the design, its rules and how each number is taken:
[TEST_HARNESS.md](../architecture/TEST_HARNESS.md)). Machine: Ryzen AI 9 HX 370, 12 cores / 24 threads, 61 GB.

| Run | Workers | Wall | Work (the files' seconds together) | Peak memory |
|---|---:|---:|---:|---|
| the drill's browser lane, by file (`--dist loadfile`), measured | 3 | 58 min 42 s | 10,535 s | 17 server JVMs and 16 GB at once (beside the Java verify) |
| the browser lane by test (`--dist loadgroup`), three runs (no Java verify beside it) | 9 | 25 min 15 s, 28 min 55 s, 25 min 54 s | 13,444 s, 15,420 s, 13,848 s | about 36 GB (18 to 19 server JVMs, 81 Chromium processes); at least 10.8 GB left available |
| both render suites alone, by test, measured on a shared machine | 4 | 353 s | | |

### 5.1 Page load in the browser tests

Every page a browser test opens is timed from its main document's request to its load event (`drishti-console/tests/pageload_log.py`,
on when `DRISHTI_PAGELOAD_LOG` names a file; the drill sets `<data>/drill/pageloads.jsonl`). After its lanes the drill prints p95 and
median per page, slowest first, and writes the table below (`tools/drillkit/pageloads.py`). The numbers are taken under the drill's full
load (many workers and the Java builds beside them), so they are an upper bound for one person on a quiet server. A page whose p95 is
2 s or more is marked slow and reported, not failed; a test fails a page only over the 10 s page budget (the page walk's
`DRISHTI_PAGEWALK_BUDGET`).

<!-- pageloads:begin (tools/drillkit/pageloads.py --write; the last drill's browser lane) -->
Measured 2026-11-17: 3,202 page loads of 383 pages; the 25 slowest by p95 (slow from 2 s).

| Page | Loads | p95 | Median |
|---|---:|---:|---:|
| `/datamap` (slow) | 12 | 19.35 s | 0.84 s |
| `/admin/bindings` (slow) | 9 | 9.25 s | 4.35 s |
| `/v/fund/QQQ` (slow) | 1 | 8.99 s | 8.99 s |
| `/v/listed-company/CO-AAPL` (slow) | 4 | 8.16 s | 5.27 s |
| `/page.html` (slow) | 5 | 7.92 s | 5.13 s |
| `/v/news-topic/TOPIC-FED` (slow) | 3 | 7.53 s | 7.24 s |
| `/v/system-basket/PF-RATES-DESK` (slow) | 1 | 7.29 s | 7.29 s |
| `/v/trade/MX-00003` (slow) | 1 | 7.23 s | 7.23 s |
| `/admin/artifacts` (slow) | 19 | 7.07 s | 1.62 s |
| `/v/us-company/AAPL` (slow) | 1 | 6.95 s | 6.95 s |
| `/bi/datasets` (slow) | 12 | 6.73 s | 0.54 s |
| `/help/configuration` (slow) | 13 | 6.39 s | 1.86 s |
| `/elements.html` (slow) | 1 | 6.04 s | 6.04 s |
| `/v/trade/MX-20000001` (slow) | 17 | 5.98 s | 2.28 s |
| `/v/economy/ECON-AUS` (slow) | 1 | 5.62 s | 5.62 s |
| `/v/grouping/NS-NORTH-01` (slow) | 10 | 5.55 s | 1.08 s |
| `/v/jurisdiction/JUR-AUS` (slow) | 2 | 5.46 s | 3.95 s |
| `/bi/r/file:report:python-desk-risk/vega` (slow) | 1 | 5.45 s | 5.45 s |
| `/admin/data-out` (slow) | 6 | 4.84 s | 0.90 s |
| `/admin/packs` (slow) | 19 | 4.84 s | 0.76 s |
| `/v/trade/1000001` (slow) | 33 | 4.82 s | 2.63 s |
| `/v/path-book/BOOK-RATES` (slow) | 1 | 4.79 s | 4.79 s |
| `/v/trade/1000003` (slow) | 3 | 4.78 s | 3.06 s |
| `/v/sutra/all-panels-showcase` (slow) | 8 | 4.71 s | 2.02 s |
| `/v/portfolio-trades/BOOK-RATES-2` (slow) | 46 | 4.70 s | 1.39 s |
<!-- pageloads:end -->

## 6. The BI scale gate

A small, always-on guard for the BI engine: one model query timed and its Java allocation counted, failing the build when the
engine grows slower or hungrier than its budgets. The pivot engine at scale (section 4) shows such a regression only when it is run;
this gate runs in every drill's Java lanes (a JUnit test, never in the gate's static checks).

### 6.1 What it measures

`BiScaleGateTest` (`kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/model/mq/`) builds the BI test lake at the most a local test may
hold: two days of 10,000 rows (20,000 rows in all), with a dimension and a second fact. It asks a model for
its measures by two fields (fields both facts reach), with the result cache off,
so every warm query reads the columns layer:

- **cold**: the first query (the source read, the columns layer of the two dates built, the answer);
- **warm p95**: the same query again, 30 runs after 5 to warm up, the 95th percentile;
- **warm allocation**: the Java bytes allocated on the asking thread by one warm query, the median of the 30 runs.

It also checks the answer: the newest date's 10,000 rows are each counted once, and every warm answer equals the first. It writes
`kernel/drishti-server/target/bi-scale-gate.txt`.

### 6.2 Measured, and the budgets

One run on the reference workstation (Ryzen AI 9 HX 370, 12 cores / 24 threads, 61 GB; measured on Java 21; nothing else heavy running),
2026-11-06:

| Figure | Measured | Budget | Headroom |
|---|---:|---:|---:|
| cold | 590 ms | 3,000 ms | about 5 times |
| warm p50 | 12.0 ms | | |
| warm p95 | 18.1 ms | 100 ms | about 5 times |
| warm Java allocation (median) | 0.9 MB | 4 MiB | about 4 times |

The headroom covers a drill's Java lanes running beside each other on the same machine; a genuine regression (a lost columns layer,
a query planned again on every ask, a per-row copy) costs far more than that. When the engine gets faster, the budgets are lowered
from a new measured run with the same headroom; they are never raised to make a slower engine pass.

## 7. Drishti Elements: the grid engine at 1,000,000 rows

drishti-grid's engine ([ELEMENTS.md section 8.1](https://github.com/drishti-platform/drishti-elements/blob/main/docs/DESIGN.md)),
without a browser: `node --max-old-space-size=6144 tools/bench/elements_grid.mjs 1000000 10000` (Node v22.22.1, the workstation of
[section 3](#3-machine-and-data)). One million synthetic rows of ten columns in the page. A scroll frame is the viewport's
window at a random position and the text of every drawn cell (40 rows on screen with overscan, 530 cells): what a
layout paints.

| Step | Time |
|---|---|
| the model made (ids indexed, the first view) | 318.9 ms |
| sort by a number / by text (5,000 distinct) / by two columns | 206.6 / 282 / 338.7 ms |
| filter by members (250,000 kept) / by a range / a quick filter across every column | 33.6 / 24.4 / 581.8 ms |
| **a scroll frame: median / 99th percentile / worst of 10,000** | **0.275 / 0.642 / 3.563 ms** |
| every frame from the top to the bottom (13,393 frames) | 3,974.8 ms |
| two levels of row groups with their figures / all opened (1,001,008 rows shown) | 407.1 / 14.6 ms |
| a client-side pivot: two row fields by a column field, two values / opened to level two | 849 / 873.2 ms |
| the server-side row model paging through every row (5,000 blocks of 200, 50 held) | 42 ms |
| heap at the end | 313 MB |

The scrolled height is capped at 15,000,000 px (browsers stop near 16 to 33 million) and a scroll position maps onto the
rows in proportion: the last row is reachable. A frame costs well under a millisecond, so a 60 Hz frame's 16.7 ms is left to the
browser's painting. Sorts compare typed keys (text is ranked once among its distinct values). The quick filter, which reads every
column of every row as text, is the slowest step and the first to move to a worker if needed. The client-side pivot is for pages
without a server: in the console every total is the server's (`clientAggregation: false`).

## 8. Measuring one installation

How to measure one server and one cluster, the targets each figure is held to, and the measured results of the platform as a whole:
views, live updates, search and type-ahead on one server; many users, soaks and memory; Drishti\*net; and the server's own bounded
resources. What to change when a number is too slow is the [clusters and scale guide, *Tuning*](../guides/CLUSTER_GUIDE.md#16-tuning).

### 8.1 Targets

Targets, and where each number comes from (a figure measured on the developer workstation, local server, is said so):

| What | Target | Where the number comes from |
|---|---|---|
| Warm view build, server work | p99 < 50 ms (build gate) | `timings.total` in the view JSON (8.2); the gate is `ViewPipelineTest` |
| Warm view over HTTP, p99 | < 50 ms | the `curl` loop of 8.2 |
| Live tick → frame built, p99 | < 40 ms | `GET /api/v1/health/live` while an entity streams through the console |
| Fan-out | 10,000 listeners on one topic all receive the latest of 50 ticks (measured) | `TopicHubTest` |
| Command-line suggestions over HTTP (25 entries) | 30 ms budget a source | the loop of 8.2 |

### 8.2 How to measure one server

**1. The `timings` of one view** (start here: it needs only `curl`):

```bash
curl -s http://<server>:18480/api/v1/views/<kind>/<id> \
  | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["timings"]); print(d["provenance"]["layout"])'
```

The answer names the milliseconds of each step and the Sutra that drew the view, for example `{'fetch': …, 'layout': …, 'links': …, 'bind': …, 'total': …}`.

`fetch` reads the entity from its source; `layout` finds the Sutra and merges it with inference (cached by Sutra version, kind and data
shape: normally microseconds); `links` fetches linked entities in parallel up to `drishti.graph.link-budget`; `bind` evaluates every panel's
expressions in parallel. The same numbers are in the console's *How this view was built* panel.

**2. A latency distribution with `curl`** (what a client sees, HTTP included; with security on add `-H "Authorization: Bearer $TOKEN"`):

```bash
for i in $(seq 200); do
  curl -s -o /dev/null -w "%{time_total}\n" http://<server>:18480/api/v1/views/<kind>/<id>
done | sort -n | awk '{a[NR]=$1} END {printf "n=%d p50=%.1f ms p99=%.1f ms max=%.1f ms\n",
  NR, a[int(NR*0.5)]*1000, a[int(NR*0.99)]*1000, a[NR]*1000}'
```

Run it on an idle machine and compare like with like: a busy client adds latency that is not view building (`timings.total` stays the server's own figure).

**3. Server metrics (Prometheus)** at `/actuator/prometheus` (with security on, the scrape token `DRISHTI_METRICS_TOKEN` or an
administrator's token as a Bearer header; only `/actuator/health` stays open):

```bash
curl -s -H "Authorization: Bearer $DRISHTI_METRICS_TOKEN" http://<server>:18480/actuator/prometheus | grep -E '^drishti_'
curl -s http://<server>:18480/actuator/metrics/drishti.view          # one metric as JSON
```

| Metric | Meaning |
|---|---|
| `drishti_view_seconds{quantile="0.5"/"0.99"}` | view build percentiles over a short decaying window (`0.0` when nothing was built recently) |
| `drishti_view_seconds_count`, `_sum`, `_max` | views built, total time, the slowest recent one |
| `drishti_live_latency_p99_milliseconds` | live tick → frame p99 over `drishti.live.window` |
| `drishti_live_streams`, `drishti_live_topics`, `drishti_live_frames_total` | open streams, entities with a source subscription, frames built |
| `http_server_requests_seconds_*{uri="/api/v1/views/{kind}/{id}"}` | per-endpoint HTTP timing |
| `jvm_*`, `process_*` | heap, GC pauses, threads, CPU |

`deploy/grafana/drishti-dashboard.json` is a ready Grafana dashboard over them (Dashboards → Import, a Prometheus data source scraping
`http://<server>:18480/actuator/prometheus`).

**4. Live latency.** `curl -s http://<server>:18480/api/v1/health/live` answers `{"streams":0,"topics":0,"frames":11652,"p50Ms":0.886,
"p99Ms":1.917}` over the last 30 seconds (`drishti.live.window`), so measure while something streams:

```bash
for i in $(seq 50); do curl -sN -o /dev/null http://<server>:18480/api/v1/views/<kind>/<id>/stream & done
sleep 10
curl -s http://<server>:18480/api/v1/health/live
kill $(jobs -p)
```

`"streams":50,"topics":1`: fifty viewers of one entity share one topic and one source subscription; open fifty different live entities to
load the source and frame builder harder.

**5. Search.** A structured search reports what it read:

```bash
curl -s -G http://<server>:18480/api/v1/search --data-urlencode 'q=<MNEMONIC> where $.<field> > <value>' \
  | python3 -c 'import json,sys; d=json.load(sys.stdin); print({k: d[k] for k in ("scanned","matched","partial","elapsedMs")})'
```

The answer says how many entities were scanned and matched and how long it took. `"partial": true` means the search stopped at
`drishti.search.max-scan` or ran out of `drishti.search.budget`. An id pattern reads only the ids it names;
a field condition reads every entity of the kind, so put an id pattern in front when you can. The console adds `limit` (100 by default) and pages 25 rows at a time in the browser.

**6. Suggestions (type-ahead).** The command line asks about 60 ms after each keystroke; each source has `drishti.commands.suggest-budget`
(30 ms):

```bash
for i in $(seq 100); do
  curl -s -o /dev/null -w "%{time_total}\n" 'http://<server>:18480/api/v1/command/suggest?q=<MNEMONIC>%20<prefix>'
done | sort -n | awk '{a[NR]=$1} END {printf "n=%d p50=%.1f ms p99=%.1f ms max=%.1f ms\n",
  NR, a[int(NR*0.5)]*1000, a[int(NR*0.99)]*1000, a[NR]*1000}'
```

Up to 25 entries an answer (`drishti.commands.suggest-limit`; a program may ask `&limit=50`).

**7. Micro-benchmarks (JMH).** `HotPathBenchmark` (`drishti-benchmarks`) times the innermost hot paths against a sample document; run
from the repository root (3 one-second warm-ups and 5 measured iterations in one fork, about a minute):

```bash
./mvnw -q -pl :drishti-benchmarks -am install -DskipTests
./mvnw -q -pl :drishti-benchmarks dependency:build-classpath -Dmdep.outputFile="$PWD/cp.txt"
java -cp "testing/drishti-benchmarks/target/classes:$(cat cp.txt)" org.openjdk.jmh.Main          # or add a pattern: … Main evalSum
```

| Benchmark | What it is |
|---|---|
| `evalTernary` | a conditional expression (compiled Rachana-EL) |
| `evalSum` | `sum(<list>, '<field>')` |
| `formatSigned` | the `signed2` format of a number |
| `fingerprint` | the shape fingerprint of a whole document (cached per generation) |
| `inferColdLayout` | full inference for a document (cached per shape) |

**8. The build's performance gate.** `ViewPipelineTest.warmViewsStayWellUnderFiftyMillisecondsAtP99` builds the full sample view 300 times to
warm up and 2,000 times while timing (fetch, match, cached layout, link fan-out on virtual threads, parallel binding); the build fails if p99
≥ 50 ms or the layout cache hit rate ≤ 99%.

### 8.3 Many users, soaks and memory

**Five kinds of test.**

| Test | What | Tool |
|---|---|---|
| Baseline | one user, warm caches | `measure.py`, every release candidate |
| Capacity | a fixed number of users for a fixed time against the server API (`--server`, `--token-file`) or the console's pages (`--console`, `--user`, `--password`) on a lake the operator has built; one JSON line: requests a second and p50/p95/p99 and failures per kind of request | `tools/bench/users.py`; stepping 50, 100, 200, 400 … users until a gate fails is the target form |
| Stress | past capacity, and each limit pushed on purpose (`drishti.live.max-streams`, `embed.max_streams`, rate limits, a tick storm, a slow source): graceful refusal (`429`/`503` with a code and `Retry-After`), open views keep ticking, recovery within a minute | a mode of `users.py` to come |
| Soak | capacity × 0.7 for 8 hours (72 before a major release): heap after a full GC, RSS, native memory summary, threads, file descriptors, RocksDB cache size, the console's RSS and Python heap, streams and topics every 5 minutes | the cluster soak `net_soak.py` (8.5) |
| Memory steps | one thing changed in steps with a full GC and a heap measure at each (open live views, packs on, entities cached); a straight-line fit gives bytes per open view, per subscription, per pack, per cached entity | a mode of `users.py` to come |

**The gates.**

| Gate | Threshold | Test |
|---|---|---|
| Warm view p99 at capacity | < 50 ms | capacity |
| Live tick to frame p99 at capacity | < 40 ms | capacity |
| Type-ahead p95 at capacity | < 100 ms | capacity |
| Errors at capacity | < 0.1% of actions, none without a `DRS` code | capacity |
| Past capacity | refusals carry a code and `Retry-After`; open views keep ticking; back to baseline within 60 s | stress |
| No crash, no `OutOfMemoryError`, no stuck stream | always | all |
| Heap after GC, slope over the last 6 h of a soak | < 1% of heap max an hour, the 95% confidence interval including 0 | soak |
| RSS slope over the last 6 h | < 2% an hour | soak |
| Console RSS per open tab, after tabs close | back within 10% of the start | soak |
| Browser JS heap over 60 minutes of ticks | no upward slope after 10 minutes | browser memory |
| Regression against the last release | p99s not more than 10% worse; per-view bytes not more than 15% worse | release run |

**Where memory goes, and the targets:** live topics ≤ 4 KB a topic plus its latest document; view streams ≤ 50 KB an open view; console ≤
200 KB an open tab; native memory RSS ≤ heap max + 1.5 GB at capacity; grouped pages with `store: disk` only each group's totals. A memory budget is then `heap ≈ base + views × per-view + topics ×
per-topic + caches`.

**Profiling, step by step.**

```bash
JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseZGC -XX:NativeMemoryTracking=summary \
  -Xlog:gc*:file=gc.log:time,uptime,level,tags:filecount=5,filesize=20m \
  -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=./dumps \
  -XX:StartFlightRecording=name=soak,settings=profile,maxage=6h,disk=true,filename=./dumps/soak.jfr" \
  java -jar lib/drishti-server-*-exec.jar
jcmd <pid> GC.run && jcmd <pid> GC.heap_info                         # is something growing? (cheap, any time)
jcmd <pid> GC.class_histogram | head -40 > histo-$(date +%H%M).txt    # at the start, after 1 h and 6 h; diff them
jcmd <pid> VM.native_memory summary
jcmd <pid> GC.heap_dump -all=false ./dumps/heap-$(date +%H%M).hprof  # who holds it? pauses the server: a test server only
jfr summary ./dumps/soak.jfr; jfr print --events jdk.VirtualThreadPinned ./dumps/soak.jfr
```

Leak suspects are classes whose count grows with time but not with open views (maps keyed by something that never repeats). Open a dump in
Eclipse Memory Analyzer (*Leak Suspects*, the dominator tree, the path to GC roots); `asprof -e alloc -d 60 -f alloc.html <pid>` shows who
allocates when the problem is churn. In JFR: `jdk.ObjectAllocationSample` (who allocates), `jdk.OldObjectSample` (what survives),
`jdk.GCHeapSummary` and `jdk.GarbageCollection`, `jdk.ExecutionSample` (CPU), `jdk.VirtualThreadPinned`, `jdk.FileRead` and
`jdk.FileWrite`. The console: `tracemalloc` snapshots, `memray run --live drishti-console/run_drishti_web.py` on a test machine, `py-spy dump
--pid <pid>` when the event loop is stuck; watch live channels and hub subscriptions return to zero after tabs close. The browser: record
`JSHeapUsedSize` and DOM node count through CDP every minute for an hour with a collection before each reading; on failure compare two heap
snapshots 30 minutes apart (detached DOM nodes, undisposed charts, listeners added on every patch).

### 8.4 Resident and native memory

Two 20 to 40 minute runs of `net_soak.py` (20 users, no kills, `-Xmx2g`, G1) with `-XX:NativeMemoryTracking=summary` and `jcmd <pid>
VM.native_memory summary.diff` every four minutes found no native leak:

| Server a (the console's, under load) | Default allocator | `MALLOC_ARENA_MAX=2` |
|---|---:|---:|
| RSS after warm-up, then 20 to 32 minutes later | 2,548 → 2,846 MB | 1,832 → 2,290 MB |
| of which committed heap (G1 growing it towards `-Xmx`) | 1,446 → 1,654 MB | 1,198 → 1,629 MB |
| NMT total (heap, metaspace 131, code 84, GC 111, threads 13, direct buffers 9 MB) | 1,888 → 2,111 MB | 1,638 → 2,077 MB |
| RSS that NMT does not see (malloc arenas, native libraries) | 660 → 735 MB | 194 → 213 MB |
| glibc malloc arenas (64 MB each, from `pmap -x`) | 149 (733 MB resident) | 1 extra (49 MB) |
| `jcmd <pid> System.trim_native_heap` at the end | | gave back 82 MB (b: 90 MB) |

Server b (little load): 1,227 to 1,317 MB with the default allocator (388 to 489 MB unseen by NMT), 911 to 914 MB with two arenas (about 105
MB unseen). Metaspace, code cache, thread stacks and direct buffers were flat. The growth is the committed heap reaching `-Xmx` (it stops
there) and, with the default allocator, one arena per busy thread holding freed memory: RSS levels off at about `-Xmx` + 0.9 to 1 GB with the
default allocator and `-Xmx` + 0.4 GB with two arenas. A temporary direct buffer cached per thread filled the 256 MB direct cap after 13 hours
in one cluster before `-Djdk.nio.maxCachedBufferSize=262144`.

### 8.5 Drishti\*net

**Membership.** Five nodes from one seed list each other within 5 rounds and a killed one is dead everywhere within 40 s (fake clock,
`MembershipTest`); three real servers in one JVM list each other 52 ms after the third has started (`NetMembershipTest`); a pack switched on
at one of three servers is in the others' capability tables 1.0 s later; 13,542 signed calls among three servers through the three steps of
a key rotation, none refused. A restarted node asked 408 times from its first open port answered every read (held until its peers' digests
were in, about 0.3 s; `NetRejoinMissTest`).

**Gossip under load** (`NetGossipBusyTest`, three servers in one JVM, `suspect-after: 3s`, `dead-after: 4s`, six platform request threads
each, forty two-second requests in flight per node for 12 s, half of some nodes' as forwarded reads): the server's port answered nothing;
with the gossip port no node suspected another and every heartbeat rose by at least six; with `gossip-port: off` every node suspected both
peers. A node that then died was suspect everywhere after 3.0 s and dead after 7.0 s.

**HTTP/2 between nodes** (`NetPeerProtocolBench`, run on demand with `-Ddrishti.net.bench=true`: two servers in one JVM, 64 users asking B
for views of entities that A holds, 4,000 requests a run, the protocols alternated twice; *connections* is the most A held from B at once):

| Run | Protocol | p50 | p99 | Requests/s | Connections B → A |
|---|---|---|---|---|---|
| 1 (cold) | HTTP/1.1 | 144 ms | 1,037 ms | 331 | 312 |
| 1 (cold) | HTTP/2 | 112 ms | 277 ms | 535 | **1** |
| 2 (warm) | HTTP/1.1 | 76 ms | 370 ms | 753 | 227 |
| 2 (warm) | HTTP/2 | 68 ms | **117 ms** | 939 | **1** |

**The soak on real processes** (`tools/bench/net_soak.py`, one 60 GB workstation, measured on Java 21, each server `-Xmx1536m`): three servers from one
seed, **a** and **b** reading one Delta lake (replicas), **c** its own (a shard), overlapping packs;
security on; one console given **a** alone with 20 users of `users.py` for 10 minutes; c killed (SIGKILL) at 2 minutes and restarted at 3.5,
then a killed at 5.5 and restarted at 7 with no seed; a checker asking 420 fixed requests of a random running node all along and comparing
each with a single server holding all the data.

| Measure | Result |
|---|---|
| The console lists all three servers after it starts | 1.5 s |
| A killed node suspect or dead on every other node | 2.7 s (c), 3.1 s (a) |
| The console's next page after its own server was killed | 0.27 s, the same session: 0 sign-ins in 476 page checks |
| A restarted node alive everywhere again (JVM start included) | 18.9 s (c, its seed file), 20.1 s (a, from `peers.json` alone) |
| Answers checked | 9,362: 5,977 equal to the single server; 2,416 equal but for links still *pending* past `link-budget`; 758 partial and naming the stopped node; 211 asked of a node at the moment it was killed |
| **Wrong answers** | **0** |
| Load through the console | 136,187 requests in 600 s (227 a second); 8% of the pages that need an entity of c said it was unavailable while c was down, as they should |

The live view through a failover is checked by the browser suite (the console moved in 0.8 s and the open page kept ticking). **A long
soak** asks history queries too (a share of the users' requests, and a checked set asked as an administrator and as a viewer, masks
compared), samples each process's memory every minute and ends with a verdict: no wrong answers; errors only inside the kill windows; memory
not growing after warm-up (the slope over the steady spans outside every kill window, below `--max-growth` MB an hour). A two-hour run, the
shard killed at 20 minutes and the seed at 60, each back five minutes later:

```bash
python3 tools/bench/net_soak.py --work <work folder>/net-2h --users 20 --seconds 7200 --days 10 \
    --kill-shard-at 1200 --restart-shard-at 1500 --kill-seed-at 3600 --restart-seed-at 3900 \
    --history-share 0.15 --sample-every 60 --warmup 600 --max-growth 64
```

Add `--server-env MALLOC_ARENA_MAX=2 --jvm-arg=-XX:MaxDirectMemorySize=256m --jvm-arg=-XX:TrimNativeHeapInterval=60000` for the production
settings (repeatable, recorded in `soak.json` under `serverLaunch`). Give a new `--work` when `--dates`, `--days` or `--trades` change. The
report is `<work>/soak.json` and `<work>/soak-report.txt`; the exit code is 0 only when the verdict passes; the checker's logic is tested
without servers by `tools/bench/test_net_soak.py`.

### 8.6 Virtual-thread pinning

Under `pinning.sh` (200 clients, [2.2](#22-virtual-thread-pinning); measured on Java 21) the one hot-path pin found was a day's
JSON-lines index loaded inside a cache's compute in the file connector (and the same pattern in the S3 connector); after the change no pin.
Pins that need no change: Hadoop's `Shell.runCommand` and RocksDB's libc check (once, at start), Hadoop security's `LoginContext` (once),
DuckDB, lz4 and zstd JNI calls (they do not park).

### 8.7 Engine build queue

The one build queue of the host ([ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md#77-kept-images-and-builds)) sits in front of every build of a kept image, so its cost on a build that has to wait for nothing is measured. `BuildQueueOverheadBench` (drishti-api `engine-host`, tag `load`) enters and closes one uncontended ticket 100,000 times after a warm-up of 50,000: **measured**, median of three runs on the 24-thread workstation, p50 under 1 microsecond and p99 1 microsecond; the limits are p50 of 50 microseconds and p99 of 200 microseconds. `KeptLeaseBench` (same module, tag `load`) leases and releases one mapped image 1,000,000 times with the least-recently-used stamp in the path: **measured** 1,098 ns an operation against 1,043 ns before the queue (105%; the limit is 110%). Command: `./mvnw test -pl engine-host -Dtest='KeptLeaseBench,BuildQueueOverheadBench' -Dgroups=load` in drishti-api, on a quiet machine.

### 8.8 Engine streamed build

An engine's kept book is built from rows that go to the host's scratch (engine API 0.1.10) instead of the heap ([ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md#77-kept-images-and-builds)). Measured against the build from rows on the heap: the image is the same bytes (SHA-256 of eight golden cases and an end-to-end ask), a book of 1.36 GB of rows, ten times a 128 MB heap, builds in a JVM of `-Xmx128m`, and the engine's `KeptBuildBench` (tag `load`, in the `risk-engine-market` module) compares the build time and the heap held against the heap build. **Measured** on the 24-thread workstation, interleaved with the heap build on a quiet machine: the heap held at the peak is **8.4%** of the heap build's, the build time pooled over the pairs is **108.9%** of it (the limit is 115%), and the lease on the finished image costs the same. A book of 1.36 GB of rows built in a JVM of `-Xmx128m` peaks at 8 MB of live heap.

### 8.9 Frames and the mapped hand-off

Three measurements of the data path to compute (tag `load`; the figures are printed by each test, **measured** on the 24-thread workstation):

- **Mapped hand-off to a pack function** (`MappedHandOffTest`, drishti-compute). A 10,000 x 509 FLOAT64 matrix (41 MB) goes to a pack function on 4 workers, as a lease (the worker maps the host's file) against the same rows as a copied input. The mapped call's p50 is **6.8 ms** against **54.9 ms** copied; the host heap allocated per mapped call is at most 1 MB (about 41 MB copied), and a worker's resident private memory after a mapped call is at most 32 MB above an empty call's.
- **A frame larger than its pool** (`FrameStreamingTest`, drishti-compute). 100,000,000 rows of two float64 columns (1.6 GB, one record batch, a mapped file) grouped by the first column in a pool of 512 MB: the 1,000 sums equal one Java pass over the same views, in about a second, with the Java heap holding 0.1 MB.
- **A query with steps over a live table** (`FrameQueryLoadTest`, drishti-server; `-Dframes.load.rows=1000000`). The query reads each source by columns (the store is never asked for a record or a row) and holds three bars: an administrator's query takes at most twice the read plus the plan's own collect, a viewer whose row rule has at most 4,096 distinct tuples at most three times, and the heap it allocates beyond the plan's own is at most twice the bytes of the typed columns. **Measured** at 1,000,000 rows an administrator's query takes 1.3 to 1.6 times the plan's collect.

Commands: `./mvnw test -pl <module> -Dtest='<Class>' -Dgroups=load` in the framework, on a quiet machine.

### 8.10 Frame engines

Four ways to run the same six frame plans over trades, compared on one machine ([3](#3-machine-and-data)). The plans are the Frames of [drishti-math](https://github.com/drishti-platform/drishti-math) (its Frames guide); the host runs them on the Java engine of the maths library or on Polars in the `frames` pool of the compute service.

**Data.** Generated by the harness from one fixed seed, the same every time. `trades(ID int64, BOOK string, DESK string, PNL float64, NOTIONAL float64, TS int64 increasing)` has 100,000, 1,000,000 or 10,000,000 rows (the Arrow file of the 10,000,000 rows is 478 MB); `BOOK` has 200 distinct values and `DESK` 20; `books(BOOK, LIMIT)` has 200 rows and `quotes(TS, BOOK, PX)` a tenth of the trades' rows. Every float64 is a small whole number over 64 (or 16), so every sum, running sum and mean the queries make is exact in float64 and the engines are compared to a relative 1e-9 whatever order they add in.

**Queries.** Q1 `group_by(BOOK)`: sum of PNL, mean of NOTIONAL, count, 0.99 quantile (rule R7). Q2 filter `PNL > 0`, then `PNL * 2 / NOTIONAL` as a new column. Q3 inner `join` with `books` on BOOK, then filter `PNL > LIMIT`. Q4 `sort` by DESK ascending, PNL descending. Q5 `rolling_mean(PNL, 20)` and `cum_sum(PNL)` in TS order. Q6 `join_asof` of `quotes` on TS by BOOK.

**Engines.**

| Engine | What is timed |
|---|---|
| `java` | the Java engine of the maths library, in the host's thread; run to 1,000,000 rows only (its int64 and text columns live on the heap of the test JVM, whose size is not raised for a benchmark) |
| `polars-worker` | `FrameService.collect` with `compute.frames.engine: polars`, end to end: the Arrow write of each heap source by the host, the request to the pool's worker, Polars, the answer file, and the mapping and decoding of the answer into a `Frame` |
| `polars-inproc` | `tools/bench/frames_inproc.py`: the same plan on the same Arrow files by `drishti_engine_python.frame_cli` in one process, the collect alone; the write of the answer is timed apart, and each run is a fresh interpreter, so its first collect also pays the start of Polars' thread pool |
| `duckdb` | the equivalent SQL over tables loaded with DuckDB's JDBC appender (the load is reported below), the query into a table; DuckDB's rows are sorted by the query's keys before they are compared, as SQL has no row order |

Each engine runs a warm-up and then three runs; the figures are medians in milliseconds. `polars-worker`, `polars-inproc` and DuckDB each use all 24 hardware threads. The pool of the frames engine has 8 GB of private memory and accepts results up to 2 GB (`compute.limits.max-result-bytes`; the default of 256 MiB refuses the answers of Q2 to Q6 at 10,000,000 rows).

**Answers.** Every engine's answer is compared with the Java engine's (at 10,000,000 rows, where it is not run, with DuckDB's) to a relative 1e-9, column by column; in the three runs every answer was equal.

**Time (milliseconds, median of three; measured).**

| Query | Rows | `java` | `polars-worker` | `polars-inproc` (collect) | `duckdb` |
|---|---:|---:|---:|---:|---:|
| Q1 | 100,000 | 8.51 | 110 | 62.4 | 6.49 |
| Q1 | 1,000,000 | 116 | 264 | 97.5 | 8.55 |
| Q1 | 10,000,000 | not run | 1,404 | 351 | 55.0 |
| Q1 | 100,000,000 EXTRAPOLATED | not run | 12,799 | 2,885 | 519 |
| Q2 | 100,000 | 18.4 | 170 | 25.3 | 12.5 |
| Q2 | 1,000,000 | 36.4 | 294 | 36.8 | 55.5 |
| Q2 | 10,000,000 | not run | 1,884 | 39.4 | 427 |
| Q2 | 100,000,000 EXTRAPOLATED | not run | 17,786 | 65.3 | 4,144 |
| Q3 | 100,000 | 36.5 | 123 | 30.3 | 12.8 |
| Q3 | 1,000,000 | 129 | 294 | 72.9 | 61.8 |
| Q3 | 10,000,000 | not run | 1,818 | 153 | 181 |
| Q3 | 100,000,000 EXTRAPOLATED | not run | 17,056 | 953 | 1,371 |
| Q4 | 100,000 | 52.3 | 160 | 89.9 | 23.0 |
| Q4 | 1,000,000 | 681 | 699 | 133 | 45.0 |
| Q4 | 10,000,000 | not run | 7,158 | 526 | 566 |
| Q4 | 100,000,000 EXTRAPOLATED | not run | 71,749 | 4,459 | 5,776 |
| Q5 | 100,000 | 47.8 | 128 | 22.3 | 25.3 |
| Q5 | 1,000,000 | 362 | 336 | 46.0 | 185 |
| Q5 | 10,000,000 | not run | 2,406 | 74.6 | 2,645 |
| Q5 | 100,000,000 EXTRAPOLATED | not run | 23,100 | 360 | 27,253 |
| Q6 | 100,000 | 61.8 | 149 | 58.1 | 25.8 |
| Q6 | 1,000,000 | 167 | 414 | 62.9 | 194 |
| Q6 | 10,000,000 | not run | 2,403 | 98.2 | 727 |
| Q6 | 100,000,000 EXTRAPOLATED | not run | 22,292 | 451 | 6,064 |

The 100,000,000-row lines are **EXTRAPOLATED** from the 1,000,000 and 10,000,000 points (the 10,000,000 time plus ten times the difference of the two), never run; the frames pool would also need the 100,000,000-row source as a file rather than a heap frame. The Java engine at 10,000,000 rows is not run, by design.

**Memory (measured).** The heap is what the calling thread allocated in one run; the worker figure is the private resident memory of the Polars worker (`RssAnon`) read after one more run of the same plan, with the sources mapped from the files.

| Query | Rows | `java` heap allocated per run (MB) | `polars-worker` heap allocated per run (MB) | worker resident private after the run (MB) | `polars-inproc` write of the answer (ms) | input write by the host (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Q1 | 100,000 | 18.7 | 4.94 | 52 | 46.4 | 8.85 |
| Q1 | 1,000,000 | 161 | 48.3 | 149 | 20.1 | 69.7 |
| Q1 | 10,000,000 | not run | 482 | 1,083 | 22.8 | 536 |
| Q2 | 100,000 | 5.27 | 13.3 | 54 | 54.2 | 11.1 |
| Q2 | 1,000,000 | 50.5 | 121 | 186 | 69.0 | 60.2 |
| Q2 | 10,000,000 | not run | 1,213 | 1,455 | 279 | 990 |
| Q3 | 100,000 | 23.9 | 12.2 | 65 | 41.1 | 10.2 |
| Q3 | 1,000,000 | 240 | 121 | 203 | 43.9 | 71.3 |
| Q3 | 10,000,000 | not run | 1,211 | 1,483 | 344 | 735 |
| Q4 | 100,000 | 7.46 | 19.5 | 72 | 31.4 | 6.54 |
| Q4 | 1,000,000 | 74.1 | 194 | 365 | 65.5 | 84.8 |
| Q4 | 10,000,000 | not run | 1,942 | 1,933 | 392 | 558 |
| Q5 | 100,000 | 268 | 19.7 | 61 | 46.8 | 8.77 |
| Q5 | 1,000,000 | 2,626 | 196 | 261 | 107 | 77.3 |
| Q5 | 10,000,000 | not run | 1,962 | 1,942 | 466 | 594 |
| Q6 | 100,000 | 11.9 | 20.0 | 63 | 44.5 | 8.28 |
| Q6 | 1,000,000 | 119 | 199 | 255 | 88.3 | 109 |
| Q6 | 10,000,000 | not run | 1,986 | 1,761 | 418 | 567 |

Loading the data: the Arrow files of the three tables took 0.17 s (100,000 rows), 0.30 s (1,000,000) and 0.84 s (10,000,000) to write; DuckDB's appender took 0.07 s, 0.66 s and 7.5 s.

**What the hop costs.** The hop share of a query is (`polars-worker` minus the `polars-inproc` collect) divided by `polars-worker`: what is left of the time through the pool once the collect itself is taken out. The table gives the median over Q1 to Q6, as the rule counts it and with the host's own work taken out.

| Rows | hop share (the rule: worker minus in-process collect) | less the host's input write | less the input write and the answer's write |
|---:|---:|---:|---:|
| 100,000 | 68.2% | 61.3% | 29.7% |
| 1,000,000 | 82.9% | 60.9% | 36.6% |
| 10,000,000 | 94.3% | 61.7% | 44.0% |

The first column includes the host's Arrow write of the heap sources and the worker's write of the answer, which any engine that must hand a heap frame to Polars also pays; the last column takes both out and leaves the request, the plan's translation, the answer's file and its decoding into the heap.

**How to run it again.** On a machine with nothing else heavy running (the load average under 4 before the run), from the framework checkout, with an interpreter that has Polars and pyarrow and the drishti-platform-engines checkout beside it:

```
DRISHTI_PYTHON=<python with polars> DRISHTI_ENGINES_HOME=<drishti-platform-engines> \
  ./mvnw test -pl compute/drishti-compute -Dtest=FrameEnginesBench -Dgroups=load -Dcompute.excluded.groups=none -Dframes.bench.rows=1000000
```

`-Dframes.bench.rows` is 100000, 1000000 or 10000000. One JSON line per run goes to the file `-Dframes.bench.out` names with the milliseconds, the heap, and the machine's one-minute load; the script alone is `python3 tools/bench/frames_inproc.py --dir <the bench's folder for one size>`.

## 9. Code volume by release

Lines of code at each release and now, **measured** from git by `python3 tools/code_volume.py --write`, run in each release's preparation: Java under `src/main` and
`src/test`; the console's Python, without its tests; the console's JavaScript, without `static/vendor`.

<!-- code-volume:begin (tools/code_volume.py --write) -->
| Release | Date | Java main | Java test | Console python | Console js |
|---|---|---:|---:|---:|---:|
| v2.9.11.d | 2026-11-07 | 421,661 | 160,177 | 43,438 | 61,550 |
| v2.9.11.g | 2026-11-08 | 431,422 | 164,993 | 46,531 | 124,209 |
| v2.9.11.i_2_3 | 2026-11-11 | 449,794 | 172,560 | 48,306 | 129,525 |
| v2.9.11.i_4 | 2026-11-15 | 462,880 | 182,173 | 50,385 | 132,165 |
| v2.9.11.i_4_1 | 2026-11-15 | 462,880 | 182,173 | 50,385 | 132,195 |
| v2.9.11.i_5 | 2026-11-16 | 463,695 | 182,607 | 50,617 | 132,218 |
| v2.9.11.i_6 | 2026-11-17 | 470,687 | 184,918 | 43,137 | 65,520 |
| v2.9.11.i_7a | 2026-11-17 | 473,064 | 188,861 | 43,037 | 65,314 |
| v2.9.11.i_7b | 2026-11-22 | 396,751 | 165,223 | 42,343 | 55,885 |
| v2.9.11.i_7f | 2026-11-23 | 396,860 | 165,357 | 42,383 | 55,885 |
| v2.9.11.i_7g | 2026-11-23 | 396,891 | 165,385 | 42,598 | 55,885 |
| v2.9.11.i_7h | 2026-11-24 | 396,942 | 165,457 | 42,598 | 55,885 |
| v2.9.11.i_7i | 2026-11-24 | 396,942 | 165,457 | 42,598 | 55,885 |
| v2.9.11.i_7j | 2026-11-24 | 396,942 | 165,457 | 42,598 | 55,885 |
| v2.9.11.i_7k | 2026-11-24 | 397,276 | 165,866 | 42,642 | 55,885 |
| v2.9.11.i_7l | 2026-11-25 | 397,276 | 165,866 | 42,642 | 55,885 |
| v2.9.11.i_7m | 2026-11-25 | 397,276 | 165,866 | 42,674 | 55,885 |
| v2.9.11.i_7n | 2026-11-25 | 397,276 | 165,866 | 42,680 | 55,885 |
| v2.9.11.i_8 | 2026-11-29 | 418,889 | 177,506 | 42,657 | 55,830 |
| v2.9.11.i_9a | 2026-12-01 | 424,623 | 181,928 | 42,670 | 55,902 |
| v2.9.11.i_9b | 2026-12-02 | 432,951 | 189,957 | 42,793 | 55,070 |
| v2.9.11.i_9c | 2026-12-04 | 442,515 | 198,800 | 41,822 | 55,572 |
| v2.9.11.i_9d | 2026-12-05 | 443,856 | 201,652 | 42,230 | 55,931 |
| current | 2026-12-05 | 368,723 | 159,020 | 40,447 | 47,717 |
<!-- code-volume:end -->

## 10. Reading the numbers, and their limits

- **One workstation.** Every measured figure comes from one 24-thread machine. A cluster on it shares those threads, so it shows the cost
  and memory of sharding, not its capacity; capacity is measured on separate machines.
- **Warm unless said.** Figures are with the files in the page cache. A cold disk makes first reads several times slower.
- **Small numbers are mostly fixed costs.** When most questions take a few milliseconds, HTTP, JSON and the view pipeline
  are a large share of them; differences there are mostly smaller than the run-to-run variance.
- **Requests a second** come from Python clients on the same machine as the server: they show how a measure changes, not the
  server's capacity.
- **The extrapolations are straight lines** through a few points. Read them as orders of magnitude.
- **Live heap after a full GC is not `-Xmx`.** Size the heap from the heap with the data open, the working set and the cache share, not from a live-heap line.
- **To be measured** cells are filled by the next full run with the commands of section 2; nothing in them is estimated.

## 11. A large book: one million positions

Measured 2026-12-20 on the one workstation of section 3, Java 25, a 16 GB heap, the domain application with its engine as shipped and the launcher's own command, no setting changed, synthetic data:
one million positions, 250 of 509 scenarios, 27,024 nodes. The engine answered every question.

| What | Result |
|---|---|
| Live heap after a collection, whole server | 3.0 GB with one business date kept ready, 4.0 GB with two |
| Room for finished results | sets itself: 5 % of the heap in memory (819 MB at 16 GB) and 13 times that in files read in place (10,647 MB); nothing to set at this size |
| Disk for each business date kept ready | book 1.7 GB, columns 0.35 GB, engine file 1.7 GB: about 3.8 GB |
| Disk for a date's index while it is kept | about 0.65 GB |
| A date in a second reporting currency | adds its own engine file (1.7 GB) and its own index |
| Figures against the build before the memory change | equal to the bit: the whole book, six desks and all 27,024 nodes of one date (163,541 figures) |
| First request for a date that was not prepared | the build runs inside the request and the 600-second limit covers it; on a machine with about three times as much work as it has processors the build took 180 seconds |
| What a person sees meanwhile | "Preparing <date> ... ask again in a few seconds" while the date opens, then the request waits; the console stops waiting after 60 seconds, the build goes on and asking again later gives the answer |

**Not measured here yet:** answer times on a quiet machine, the time of a restart, the official record over all 27,024 nodes, and the comparison with the previous release at 100,000 positions.

## 12. Data quality checks on one business date

The checks of a kind's contract run after each load in one grouped pass over the date ([DATA_QUALITY.md](../guides/DATA_QUALITY.md)
section 3). This benchmark times that pass for a trade-shaped contract of nine rules: `required` on three fields, `unique` (hold),
`enum`, `pattern`, `range`, `link` to 10,000 counterparties, `row-count` against the load, and a `total` by currency against
positions. The rows are synthetic and made as they are read, with about one row in a thousand breaking a rule, so every rule does real
work and none is `not-run`.

**What it leaves out.** The rows come from memory: the read of a real date from the lake is on top of these figures and is measured with
a load on a running server (`drishti.py quality state <kind> <date>` names the run, and the run's time is in its result).

**How to run it.** Opt-in, never part of a test run; one warm-up pass, then five timed passes:

```bash
./mvnw -o -pl kernel/drishti-server test -Dtest=QualityTimingBenchmark -Dsurefire.failIfNoSpecifiedTests=false \
  -Ddrishti.bench.quality=true -Ddrishti.bench.quality.rows=250000
```

It prints the median and the slowest pass in milliseconds, the heap after a collection, the processors and the Java version, with each
rule's result, and appends the same line to `kernel/drishti-server/target/quality-timing.tsv` (`-Ddrishti.bench.quality.out=<file>`
for another file).

| Rows | Rules | Median pass | Slowest pass | Heap after | Measured |
|---|---|---|---|---|---|
| 250,000 | 10 | measured with the first run on the machine of section 3 | | | |

## 13. Generated screens against hand-written ones

Five console screens are kept as tasks for a generated application (`eval/console_screens/` in the drishti-rachana repository), each
with a selector adaptor that lets the hand-written screen's own browser tests drive the generated one. The run answers how much of a
hand-written screen a generated one covers. No screen is replaced by a generated one.

Three numbers a screen: whether it **counts** (checked whole, passes the listed tests, the layout walk, the accessibility check and the
phone run, with no hand edit), **tests passed of those listed**, and **features with a passing test of those asked**. A screen whose
tables the test stack does not offer is "not runnable", which is not a score of 0.

A run needs a language model that writes the pages and browser runs. The runner that wraps a browser page with an adaptor is not part of
the corpus yet, so no screen has a measured figure.

| Screen | Tests listed | Features asked | Counts | Tests passed | Features passing |
|---|---|---|---|---|---|
| Admin, Users | 6 | 6 | not run | not run | not run |
| Admin, data loads | 9 | 6 | not run | not run | not run |
| Approvals | 4 | 6 | not run | not run | not run |
| Admin, Drishti\*net | 13 | 5 | not run | not run | not run |
| Pivot workbench | 4 | 4 | not run | not run | not run |

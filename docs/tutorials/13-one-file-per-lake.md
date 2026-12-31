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
track: data
minutes: 15
level: intermediate
-->
# Tutorial 13 · One file per lake

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

A lake is described once, in its own file, and everyone refers to it: the connectors that read it, the loader and the data inbox that
write it, `lake build` and the demo lakes. In this tutorial you read the demo lake's file, see a connector name it, load a day through
it, watch a load that contradicts it being refused, add an append table and load the same batch twice, check the lake files against the
tables on disk. Each step shows the UI, the command line and the YAML behind it. The guide is
[DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md).

## Time to complete

About 20 minutes.

## Before you start

- The demo lake in place (`drishti.py lake demo`, [tutorial 1](01-first-15-minutes.md#step-1--install-build-and-check-the-machine)): the steps read the demo lake's file.
- Sign in as an administrator (Admin → Lakes and the `lake check` command are for administrators).
- A scratch folder for steps 4 and 5, so nothing under `data/` changes: `export SCRATCH=$(mktemp -d)` (remove it at the end).

## What you will learn

- what a lake file holds, and that `business_date` is always the first partition;
- how a connector names a lake (`lake:`, `lake-tables:`) and keeps only reading concerns;
- how a load takes its layout from the lake file, and why a contradicting `--partition-by` is refused;
- replace and append, and how a batch is never appended twice;
- the checks and Admin → Lakes.

## Step 1 · Read the demo lake's file

**The YAML.** `config/lakes/demo.yaml` describes the demo lake: its root and every table in it.

![Admin, Data loads, Lakes: the tables of the demo lake](img/t34/01-lakes.jpg)

```yaml
lake: demo
format: ${lake.format:delta}
root: ${DRISHTI_DELTA_ROOT:${lake.data.dir:${drishti.data.dir}}/delta/demo}
defaults: {load-mode: replace}
tables:
  market.fx-spot: {uri: "${lake.root}/market/fx-spot", contract: fx-spot@1, id: PAIR}
  macro.economy:
    uri: "${lake.root}/macro/economy"
    contract: economy@1
    promote: [NAME, ISO3, REGION_NAME, INCOME_NAME, GDP_USD_BN, GDP_PER_CAPITA, GROWTH, INFLATION, UNEMPLOYMENT, POPULATION_M]
  ...
```

Each table has a `uri` under the lake root, the `contract` its documents follow, the `id` field, and `promote`: the fields kept as real columns beside the document. A table may also say
`partition-by` (after `business_date`, which is always first), `sort-by`, `file-rows`, `row-group-rows` and `vectors`; the guide lists every key. The `format:` is stated once for the whole lake and every table inherits it: `delta` (the default), `iceberg`, `files`, `postgres` or `aerospike`. PostgreSQL and Aerospike are full lake stores, equal to Delta, with the same file and the same load commands ([the stores guide](../guides/stores/README.md)); only the `database:` connection of such a lake is new.

**The command line.**

```bash
python3 tools/drishti.py lake show
```

You should see the lake files of `config/lakes/` (`demo`, `worldlake`, `newslake` and the others), and under each its tables: the table's name, its path, how it is partitioned (`partitioned by business_date`) and how many columns are promoted.

**The UI.** Admin → Lakes → **The lakes**: one line per lake file; open **demo** for its tables (kind, path, partitioned by, promoted,
vectors, id, loads).

**You should see** the lake files, with every table partitioned by `business_date` first.

## Step 2 · A connector names the lake

**The YAML.** The market_data pack's connector `market-store` names the lake and its entries; nothing of the table is written here.

![Admin, Connectors: market-store, the connector that names the lake](img/t34/02-connector.jpg)

```yaml
# modules/market_data/packs/market_data/pack.yaml (the template the server reads in memory)
connectors:
  market-store:
    plugin: delta
    kinds: [ir-curve, repo-curve, fx-spot, ...]
    settings:
      lake: demo
      lake-tables: market.ir-curve,market.repo-curve,market.fx-spot,...    # one entry for each kind: the table it reads
```

The pack recommends the entries in its own `lake:` block; they are copied into a lake file the first time a writer meets the kind.

**The UI.** Admin → Connectors → `market-store`: the connector as above, health green.

**You should see** `FX FX-EURUSD` open as before: the connector's root, table folder and promoted columns come from the lake file.

## Step 3 · Check the lake files against the tables

**The command line.**

![The lake's tables filtered to market.fx-spot](img/t34/03-fx-spot.jpg)

```bash
python3 tools/drishti.py lake check
```

You should see one line for each note or error and a closing line `lake check: <n> lakes, 0 errors`. A *note* names a table the lake file describes that no writer has made yet; it is not an error.

**The UI.** Admin → Lakes → The lakes lists the lake files the check compares; the screen does not run the check itself. The same
comparison as JSON is `GET /api/v1/admin/lakes/files?check=true`.

**You should see** no error: the tables `lake demo` built are partitioned as the file says.

## Step 4 · Load a day through the lake file, and see a contradiction refused

**The command line.** Into the scratch folder, with the demo lake's layout:

```bash
python3 tools/drishti.py lake build --from data/testdata/market_data/fx-spot/fx-spot.2026-07-08.jsonl.gz --as-of 2026-07-08 \
    --pack modules/market_data/packs/market_data --kind fx-spot --lake demo --lake-root $SCRATCH/lake
```

You should see the loader's engine line, a table of the business dates and partitions written, a line with the documents read, rows written and rejected, and the path of the run's summary under `$SCRATCH/lake/_drishti-lake/runs/`.

Now ask for a partition the lake file does not have:

```bash
python3 tools/drishti.py lake build --from data/testdata/market_data/fx-spot/fx-spot.2026-07-08.jsonl.gz --as-of 2026-07-08 \
    --pack modules/market_data/packs/market_data --kind fx-spot --lake demo --lake-root $SCRATCH/lake --partition-by PAIR
```

You should see the load refused, with exit code 1, and a message that names both layouts, the one you asked for (`['PAIR']`) and the one of table `market.fx-spot` in `config/lakes/demo.yaml`, and ends `the lake file decides; drop --partition-by or correct the lake file`. Nothing is written.

The store works the same way: `config/lakes/demo.yaml` states `format: ${lake.format:delta}` once and every table inherits it (`lake build --format` takes `delta`, `iceberg`, `files`, `postgres` or `aerospike`, and `--mode` is `overwrite-dates` by default, `overwrite-partitions` or `append`). `lake demo --store all=iceberg` sets that variable, so one file builds the demo lake in either store; a table that carries its own `format:` keeps it, and a `--store` that disagrees with it is refused the same way.

**The UI.** Admin → Lakes → The lakes: `market.fx-spot` partitioned by `business_date`, the layout the load followed (the scratch copy under `$SCRATCH` is not one of the server's lakes, so it is not listed).

**You should see** the first load written partitioned by `business_date` as the lake file says, and the second refused with both values named.

## Step 5 · An append table: each batch once

**The YAML.** A lake of your own in a scratch lake folder (`LAKE_LAKES_DIR`), with one append table:

```bash
mkdir -p $SCRATCH/lakes && cp config/lakes/demo.yaml $SCRATCH/lakes/
cat > $SCRATCH/lakes/intraday.yaml <<EOF
lake: intraday
root: $SCRATCH/intraday
tables:
  market.fx-spot:
    load-mode: append
    id: PAIR
    promote: [PAIR_NAME, MID, BID, ASK]
EOF
export LAKE_LAKES_DIR=$SCRATCH/lakes
```

**The command line.** The parallel loader appends and records the batch; the Python path refuses an append (it does not record batches):

```bash
python3 tools/drishti.py lake build --engine java --from data/testdata/market_data/fx-spot --pack modules/market_data/packs/market_data \
    --kind fx-spot --lake intraday --batch-id intraday-0915
python3 tools/drishti.py lake build --engine java --from data/testdata/market_data/fx-spot --pack modules/market_data/packs/market_data \
    --kind fx-spot --lake intraday --batch-id intraday-0915      # the same batch again
```

You should see the same table line twice: the rows each date's batch holds. What differs is the table: the first run made one commit for each business date, each recorded as `drishti-batch:intraday-0915:<date>` in the Delta log; the second made none. Its summary
(`$SCRATCH/intraday/_drishti-lake/runs/<run>.json`) says so for each date:

```json
"dates": {
  "<date>": {"skipped": "batch appended already", "files": 0, "rows": 0, "bytes": 0},
  ...
```

**The UI.** Admin → Lakes lists the lake files the server reads (`config/lakes/`, or the server's own `LAKE_LAKES_DIR`); a table whose file says `load-mode: append` shows it in its row. The scratch lake of this step is read by the command line only.

**You should see** the same batch never appended twice; a new `--batch-id` adds its rows, the earlier ones kept.

#### Clean up

```bash
unset LAKE_LAKES_DIR
rm -rf "$SCRATCH"
```

## Next steps

- [Tutorial 14 · Load files with the data inbox](14-load-files-with-the-data-inbox.md): the same lakes, fed by a folder.
- [DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md): every key of the lake file and the checks.

## If something goes wrong

More in the guide's [troubleshooting table](../guides/DATA_LAKE_GUIDE.md#8-checking-a-load-and-troubleshooting).

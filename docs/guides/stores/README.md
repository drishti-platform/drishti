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
# Storage: the stores, side by side

Drishti keeps a lake's tables in one of five **stores**, or in memory, through one interface. A store changes where the bytes live and
nothing else: every operation exists on every store, and a parity kit holds each store's answer equal to the others', case by case. A
difference is a defect, not a documented limit. This page compares the stores, says how to choose one and how the whole stack moves from one
to another; one guide per store follows.

## Contents

1. [The stores at a glance](#the-stores-at-a-glance)
2. [Choosing a store](#choosing-a-store)
3. [The operations on every store](#the-operations-on-every-store)
4. [Switching a stack's store](#switching-a-stacks-store)
5. [Row retention](#row-retention)
6. [The guides](#the-guides)

## The stores at a glance

| Store | `format:` | Plugin name | Where it lives | Use it when | Keys in the lake file | Guide |
|---|---|---|---|---|---|---|
| Delta Lake | `delta` (the default) | `delta` | local folder, S3, memory | files on a disk or a bucket that other engines (Spark, Databricks, delta-rs) read too; the reference store | `root`, `storage`, `partition-by`, `promote`, `vectors`, `retention`, `properties` | [Delta](delta.md) |
| Apache Iceberg | `iceberg` | `iceberg` | local folder, S3, memory; a REST, S3 Tables or JDBC catalog | your estate already speaks Iceberg, or several writers share a catalog | `root`, `storage`, `catalog`, as Delta | [Iceberg](iceberg.md) |
| PostgreSQL | `postgres` | `postgres` | a PostgreSQL 14+ schema | operations already run PostgreSQL; recent days beside years of Delta | `database: {url, schema, user, password-env, tls, pool}` | [PostgreSQL](postgresql.md) |
| Aerospike | `aerospike` | `aerospike` | an Aerospike namespace (Community Edition enough) | recent days read by key at high rates | `database: {hosts, namespace, user, password-env, tls, tls-name, auth-mode, accept-ap-risk, max-row-bytes, timeouts}` | [Aerospike](aerospike.md) |
| Plain files (a table, not yet a lake) | not supported in a lake file yet: use Delta or Iceberg; a load file's `target.format: files` writes one table | | a local folder of JSON Lines day files | a small table you read and edit with ordinary tools | `path` of the load file's target | [Files](files.md) |
| In memory | `mem://<store>` root, Delta tables | `memory` | the server's memory, under a hard cap | a feed that may never reach a disk | `root: mem://<store>`, `memory: {max-mb, chunk-kb, contract, owner, idle-trim-minutes}` | [In memory](memory.md) |

Where a lake can live (local disk, S3 and compatible stores, memory; what is not a location) is one page:
[locations](locations.md).

**What every store does.** Load whole business dates (each date replaced in one commit, or appended with a batch recorded so a retry commits
once); read rows with projection and pushdown; delete whole dates; undo one load by its id (a replace is restored); time travel; retention by
age and by row count; vectors (`list<double>`) and promoted columns beside the document; concurrent writers (one wins or both commit; none
corrupts). Every table has the same shape: `id`, `doc` (the JSON document), `business_date` (the first partition), the promoted columns, the
vectors, `_load_id` and `_source_file`.

| Feature | Delta | Iceberg | PostgreSQL | Aerospike | Files | Memory |
|---|---|---|---|---|---|---|
| Other engines read the tables | yes (Spark, delta-rs, Databricks) | yes (Spark, Trino, Flink, Glue, pyiceberg) | by SQL through `pg_duckdb` on a Delta lake only; the store's own tables are Drishti's | no | text files | no |
| A catalog | none (the log) | none, REST, S3 Tables, JDBC | the schema | the namespace | none | none |
| Survives a restart | yes | yes | yes | yes | yes | no, by design |
| Hot memory | yes | yes | yes | yes | yes | no (reads cold, by design) |

Hot memory (the resident, mapped and cold dates a connector keeps, `drishti.hot.*`) sits above the store and is the same on every store that persists: its operator section is [OPERATIONS_GUIDE.md section 7.7](../OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates).

## Choosing a store

1. Start with **Delta**: it is the default, the reference, and readable by other engines.
2. Take **Iceberg** when other engines in your estate already use it or a catalog must arbitrate between writers.
3. Take **PostgreSQL** or **Aerospike** when the operations team wants the data in a database it already runs; either can hold the recent
   days while Delta holds the years (two connectors for one kind: the source router reads the first that holds the day).
4. Take **memory** only for data that contractually may not reach a disk.
5. Take **files** for something small you want to open in an editor.

One lake has one store, and one connector reads one store; a table in a lake may name another store with its own `format:`, and a kind can be
served by several connectors in order.

## The operations on every store

The words are the same on every store; only `format` (and a database lake's `database:` block) differs.

| Do | UI | CLI | YAML |
|---|---|---|---|
| Describe a lake | Admin → Data loads → Lakes | `python3 tools/drishti.py lake show`, `lake check` | `config/lakes/<lake>.yaml` |
| Load a day | Admin → Data loads → Upload, or the inbox | `python3 tools/drishti.py lake build --lake <lake> --from <file>`; the demo data: `data load --store <store>` | the `.ready` file, or `target.format: <store>` in a load file |
| Check a load | Admin → Data loads → Inbox, the load's row | `python3 tools/drishti.py dataload status`, `lake status --lake <lake>` | |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake <lake>` (`--dry-run` first) | |
| Delete dates | Admin → Data loads → Lakes | `python3 tools/drishti.py lake delete --lake <lake> --table <domain>/<table> --date <date>` | |
| Keep it small | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables <domain>/<table>` | `retention`, `maintenance`, `time-travel` in the table |
| See a table | Admin → Data loads → Lakes, the table's page | `lake status --lake <lake>` | |
| Health | Admin → Health, Admin → Connectors | `GET /api/v1/admin/health` | |

The load, the `.ready` file, routing, modes, repeats and undo are described once, in [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) (sections 3 to 5);
maintenance and scheduling once, in [OPERATIONS_GUIDE.md section 16](../OPERATIONS_GUIDE.md#16-lake-maintenance-and-scheduling).

## Switching a stack's store

A whole stack (the demo lake and every module reading it) changes store by changing the lake file and loading again from the source
files through the one load door. There is no store-to-store copy.

```yaml
# config/lakes/demo.yaml: the demo lake as an Iceberg lake
lake: demo
format: iceberg
```

```bash
python3 tools/drishti.py lake demo-all --store all=iceberg          # the demo tables built in Iceberg (Delta, the default, or Iceberg)
python3 tools/drishti.py data load --store postgres postgresql://localhost:5432/drishti/lake_drishti --user drishti --password-env DRISHTI_PG_PASSWORD
```

A connector names the lake and the lake file says the store, so no connector file changes. In the UI the same is **Admin → Data loads →
Upload** into the lake after its file changed. A table the lake file pins to a store stays there (the lake file decides).

## Row retention

A table can drop rows for their age, not only whole business dates. The option is one block, `retention:`, and it means the same in every store
(memory, Delta, Iceberg, PostgreSQL, Aerospike and files); a table's scalar `retention: 7y` ([DATA_LAKE_GUIDE.md section 2.6](../DATA_LAKE_GUIDE.md#26-retention-maintenance-time-travel-properties)) is
unchanged, and a block may carry both (`dates: 7y`):

```yaml
tables:
  macro.economy:
    retention:
      ttl: 8h                # rows older than this are dropped (500ms, 30s, 15m, 8h, 1d)
      on: UPDATED_AT         # the field the age is read from: a promoted column or a document field (a time, a date, epoch seconds or milliseconds)
      max-rows: 100000       # then at most this many rows are kept, the newest by the same age
```

| Rule | Detail |
|---|---|
| The age | The field `on`. Without `on`: the column `arrived_at` (a memory table aged by arrival writes it), else the row's business date. A row whose age cannot be read is never dropped |
| `ttl`, `max-rows` | Rows older than `ttl` go; of the rest the newest `max-rows` stay, and rows tied at the cut all stay. Either alone is fine |
| Absent | No limit; nothing changes |
| Who applies it | One rule, one class (`RowRetention`), so every store leaves the same rows. A parity case loads the same rows into each store with the same block and compares what is left, and reads the Delta result with delta-rs |
| When | On the store's own upkeep, never a second scheduler |

| Store | Where it runs | What it does |
|---|---|---|
| Memory | the compaction ([memory, section 6](memory.md#6-maintenance)) | the rewrite leaves out the dropped rows |
| Delta | `drishti.py lake maintain` (a step before compaction and vacuum; Admin → Lakes → Maintain, its schedules) | each business date holding a dropped row is rewritten without it, one Delta commit per date (a date left empty has its files removed); the files the commit stopped using are removed by the table's vacuum (`maintenance.vacuum`). Any Delta reader sees the result, and delta-rs and Spark read it |
| Iceberg | the same run (`lake maintain --format iceberg`, with `--ttl --on --max-rows`) | each day holding a dropped row is replaced by one Iceberg commit (a day left empty: its partition is deleted); the old files go when snapshot expiry (`maintenance.expire-snapshots`) says |
| PostgreSQL | the same run (`lake maintain`, a database lake) | each date holding a dropped row is replaced by one commit of the segment log; the segments the commit stopped using are removed by the sweep (`--vacuum-hours`) |
| Aerospike | the same run | the same: each affected date is written again without the dropped rows, one log entry; no record expires on its own, so this is the one way a row leaves |
| Files | the same run for a maintenance lake of `format: files` (`<root>/<domain>/<date>/<kind>.jsonl`) | each affected day file is rewritten through a temporary file moved into place, so a running server never reads half a day |

Where the block is written: a lake file's table entry (the table's own), or `row-retention:` in the maintenance file's lake or table settings
(`lakes[].tables.<domain>/<table>`), the table's own over the lake's. A domain's floor ([DATA_LAKE_GUIDE.md section 2.6](../DATA_LAKE_GUIDE.md#26-retention-maintenance-time-travel-properties)) is kept: a ttl under
the kept years is raised to them and a `max-rows` is not applied. `drishti.py lake maintain --dry-run` counts the rows a run would drop per date.
A Delta or files run reads the table's rows to judge them, so its memory is about the table's size (an Iceberg run keeps only each row's age in memory and spills the rewrite); a table too large for that is better trimmed by `retention: 520d` (whole dates). Admin → Lakes shows a memory table's retention and the rows it dropped, and a durable table's page the rows it keeps. A memory table that is also
bound to a durable table keeps its own retention in each place: the memory table's ttl trims the memory only, and the durable table keeps what its
own block says (none by default).

## The guides

| Guide | What it covers |
|---|---|
| [Delta](delta.md) | the Delta store: lake file, loading, maintenance, protocol and compliance |
| [Iceberg](iceberg.md) | the Iceberg store: catalogs, S3 Tables, Glue, spec compliance |
| [PostgreSQL](postgresql.md) | a lake in one PostgreSQL schema |
| [Aerospike](aerospike.md) | a lake in one Aerospike namespace, and its consistency rule |
| [Files](files.md) | plain JSON Lines day files |
| [In memory](memory.md) | the memory-only lake: replenish jobs, the cap, the guard |
| [Locations](locations.md) | local disk, S3 and compatible stores, memory |

Each guide has the same twelve headings, in the same order: what it is and when to choose it; where it can live; the lake file for it;
credentials and security; load, read, delete, undo, retention; maintenance; backup and restore; sizing; features and limits; health check
and monitoring; troubleshooting; related guides and the parity-kit cases (a heading with nothing to say says "not applicable, because ...").

Related: [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) (the lake file and loading), [DATA_ARCHITECTURE.md](../../architecture/DATA_ARCHITECTURE.md)
(the design), [the connector references](../../../plugins/drishti-plugin-lake/README.md), [BENCHMARK.md](../../admin/BENCHMARK.md), and Drishti Lake's
[guide](https://github.com/drishti-platform/drishti-lake/blob/main/docs/GUIDE.md) and [parity kit](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md).

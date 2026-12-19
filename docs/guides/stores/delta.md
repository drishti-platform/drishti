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
# The Delta store

Operator guide to a Drishti lake kept as Delta Lake tables. Delta is the default store and the reference the others are held equal to. The landing page with the other stores is [the stores landing page](README.md).

## Contents

1. [What it is and when to choose it](#1-what-it-is-and-when-to-choose-it)
2. [Where it can live](#2-where-it-can-live)
3. [The lake file for it](#3-the-lake-file-for-it)
4. [Credentials and security](#4-credentials-and-security)
5. [Load, read, delete, undo, retention](#5-load-read-delete-undo-retention)
6. [Maintenance](#6-maintenance)
7. [Backup and restore](#7-backup-and-restore)
8. [Sizing](#8-sizing)
9. [Features and limits](#9-features-and-limits)
10. [Health check and monitoring](#10-health-check-and-monitoring)
11. [Troubleshooting](#11-troubleshooting)
12. [Related guides and the parity-kit cases](#12-related-guides-and-the-parity-kit-cases)

## 1. What it is and when to choose it

Each table is a plain [Delta Lake protocol](https://github.com/delta-io/delta/blob/master/PROTOCOL.md) table: a folder of Parquet files with a
`_delta_log/`, partitioned by `business_date` first. Spark, Databricks, delta-rs and any Delta Kernel reader open the tables as they are,
and Drishti reads the tables those engines write. No Drishti-only file, field or naming rule is involved.

Choose it when the lake is files on a disk or in a bucket and other engines should read it too; it is the store every other store is
compared with. Drishti writes, reads and maintains Delta only through Drishti Lake, which owns the protocol code (Delta Kernel, with its
native engine; no Hadoop), the partition-path rules, the table features and the interoperability tests in both directions.

## 2. Where it can live

Local disk, `s3://` (and S3-compatible stores) and `mem://` ([locations](locations.md); in memory the tables are the
[in-memory store](memory.md)). A lake is Delta unless its file says otherwise; one table may differ.

## 3. The lake file for it

```yaml
# config/lakes/risk.yaml          (format: delta is the default and may be left out)
lake: risk
format: delta
root: /data/lakes/risk            # a folder, s3://bucket/prefix; none: <data>/delta/<lake>
defaults: {load-mode: replace}
tables:
  risk.trade:
    partition-by: [DESK]          # after business_date, which is always first; at most four, Delta only
    promote: [DESK, BOOK, NOTIONAL]
    vectors: [SCENARIO_PV]
    id: TRADE_ID
    retention: 520d
```

The connector that reads it (`config/connectors/risk-store.yaml`):

```yaml
plugin: delta                     # the same plugin as plugin: lake with format: delta
settings:
  lake: risk
  lake-tables: risk.trade
```

Every key of the lake file is in [DATA_LAKE_GUIDE.md section 2](../DATA_LAKE_GUIDE.md#2-the-lake-file-every-key); every connector setting is in
[the Delta connector](../../../plugins/drishti-plugin-lake/README.md#settings) and [CONFIGURATION.md](../../admin/CONFIGURATION.md). In the UI the lake
is **Admin → Data loads → Lakes** and its connector **Admin → Connectors**. Reading tables an existing lakehouse (Databricks, Unity
Catalog) wrote, in place: [DATA_LAKE_GUIDE.md section 10](../DATA_LAKE_GUIDE.md#10-connecting-to-an-existing-lakehouse-databricks-unity-catalog).

## 4. Credentials and security

A folder needs file permissions only. An S3 root takes the AWS default chain or `${ENV}` references, and `tls.*` for a private CA
([locations, section 4](locations.md#4-credentials-and-security)). A secret written as a value in a lake file is refused.

## 5. Load, read, delete, undo, retention

The operations are the same words on every store ([the stores landing page](README.md#the-operations-on-every-store)). On Delta:

| Do | UI | CLI | YAML |
|---|---|---|---|
| Load a day | Admin → Data loads → Upload, or a file in the inbox | `python3 tools/drishti.py lake build --lake risk --from trades.jsonl.gz`; `data load --store delta` for the demo data | the `.ready` file ([DATA_LAKE_GUIDE.md section 4](../DATA_LAKE_GUIDE.md#4-the-ready-file-every-key)) |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake risk` (`--dry-run` first) | |
| Delete dates | Admin → Data loads → Lakes, the table | `python3 tools/drishti.py lake delete --lake risk --table risk/trade --date 2026-11-06` | |
| Retention | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables risk/trade` | `retention: 520d`, or `{ttl, on, max-rows}`, in the table |

A load writes one commit per business date. A table written by another engine is read as it is, including deletion vectors.

## 6. Maintenance

`lake maintain` (and Admin → Lakes → Maintain, with its schedules) runs retention by dates and rows, relayout, compaction, checkpoint and
vacuum, each as Delta commits, with guards that refuse a run that would delete too much
([OPERATIONS_GUIDE.md section 16](../OPERATIONS_GUIDE.md#16-lake-maintenance-and-scheduling)). A vacuum never goes under 24 hours, so a running load keeps its files.

## 7. Backup and restore

A table is its folder: copy the data files and `_delta_log/` together, with no load running, or snapshot the volume or bucket (versioning,
replication). Drishti ships no backup command. A restore of a folder is picked up at the connector's next version check; **Admin → Caches
→ Purge** (`drishti.py server caches purge <connector>`) is the step after a lake was restored or rewritten in place. Copy files with
their times (`cp -p`, `rsync -t`): *known at* is resolved against the log files' times. The same data can be loaded again from its source
files, and `lake undo` restores a replaced date.

## 8. Sizing

A read concerns one day's files and the caches are bounded, so a lake's age adds no memory
([the Delta connector, Memory](../../../plugins/drishti-plugin-lake/README.md#memory)). Measured throughput: [BENCHMARK.md](../../admin/BENCHMARK.md).
The log grows by megabytes a day only when its statistics include the document: `delta.dataSkippingStatsColumns` (maintenance sets it)
keeps it small.

## 9. Features and limits

**Delta protocol compliance.** A table Drishti Lake creates takes Delta Kernel's default protocol: reader version 1, writer version 2, with no
table feature switched on, so it uses neither deletion vectors nor column mapping; a property given in a load's `target.properties` is
written as given. Reading is wider: deletion vectors, column mapping, liquid clustering, checkpoints (classic and v2), time travel and
UniForm tables are read, and a reader feature Delta Kernel does not know is refused by name, never read wrongly. Partition values with
special characters are written in the Hive escaping Spark uses (47 values of every special-character class are tested both ways with
delta-rs). The feature table is [DATA_LAKE_GUIDE.md section 10.1](../DATA_LAKE_GUIDE.md#101-built).

| Feature | Delta |
|---|---|
| Time travel | versions and instants, back to the vacuum horizon |
| Schema evolution, promoted columns, vectors | yes (`list<double>` columns) |
| Concurrent writers | one wins or both commit; none corrupts |
| Parquet codecs | Snappy, ZSTD, LZ4_RAW; BROTLI and LZO refused by name |
| Hot memory | yes ([OPERATIONS_GUIDE.md section 7.7](../OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates)) |
| Reading it from PostgreSQL | read-only, in place, through `pg_duckdb` ([Lake's POSTGRES.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/POSTGRES.md)) |

## 10. Health check and monitoring

**Admin → Health** shows each Delta connector as `UP`, `DEGRADED` or `DOWN: cannot reach <root>/<domain>`. A table's page (Admin → Data
loads → Lakes → the table) reads the log alone: summary, business dates, columns, runs, **Commits**, **Protocol**, **Properties**.
`python3 tools/drishti.py lake status --lake risk` prints the tables, the lock and the last runs; `lake check` compares the lake files with the disk.

## 11. Troubleshooting

The symptom table (unreachable root, no tables, not laid out, `partial: true`, `DRS-1003`, `DRS-1004`, slow first search, *known at* shows
the latest data) is in [the Delta connector, Troubleshooting](../../../plugins/drishti-plugin-lake/README.md#troubleshooting).

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [locations](locations.md) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) · [the Delta connector](../../../plugins/drishti-plugin-lake/README.md) ·
[DATA_ARCHITECTURE.md sections 8-10](../../architecture/DATA_ARCHITECTURE.md#8-the-lake-file-one-description-of-every-lake). Drishti Lake's guides
([STORAGE](https://github.com/drishti-platform/drishti-lake/blob/main/docs/GUIDE.md), [DESIGN](https://github.com/drishti-platform/drishti-lake/blob/main/docs/DESIGN.md)) hold the protocol code, and its
parity kit ([TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)) runs every case on Delta, the reference the other stores are compared with.

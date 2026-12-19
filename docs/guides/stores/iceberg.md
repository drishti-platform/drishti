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
# The Iceberg store

Operator guide to a Drishti lake kept as Apache Iceberg tables. The landing page with the other stores is [the stores landing page](README.md); the connector reference (every setting, caches, tuning) is [ICEBERG_CONNECTOR.md](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md).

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

Drishti's Iceberg tables are standard Apache Iceberg tables, read and written to the [Iceberg table spec](https://iceberg.apache.org/spec/)
with no workaround: Spark, Trino, Flink, Snowflake, AWS Glue, pyiceberg and the Apache Iceberg Java library read what Drishti writes, and
Drishti reads what they write, or refuses a table by name; it never reads one wrongly. On the same rows Iceberg gives the same answers as Delta,
to the cent. A table Drishti lays out is partitioned by business date alone.

Choose it when other engines in your estate already speak Iceberg (a Glue, Polaris, Unity or Nessie catalog, AWS S3 Tables), or when you
want a catalog that several writers share. Drishti Lake owns the Iceberg code, on `iceberg-core`: the loader, the read API, maintenance
and the compliance tests.

## 2. Where it can live

Local disk, `s3://` and `s3a://`, and `mem://` ([locations](locations.md)). `abfs://`, `gs://` and `hdfs://` are refused by name.
Catalogs:

| `catalog` | Tables | Use it for |
|---|---|---|
| `none` (the connector's `hadoop`) | path tables at `<root>/<domain>/<kind>` | a lake Drishti's loader writes; one writer |
| `rest` | the namespace `<domain>` of an Iceberg REST catalog | Apache Polaris, Snowflake Open Catalog, AWS Glue, Unity Catalog, Nessie, Lakekeeper, Gravitino |
| `s3tables` | an AWS S3 table bucket, from `table-bucket-arn` | AWS S3 Tables |
| `jdbc` | iceberg-core's JDBC catalog: the standard `iceberg_tables` rows in a PostgreSQL database | on-premises sites with no REST catalog |

Hive Metastore and native Glue catalogs are not offered; use their REST endpoints. Settings, IAM policies and the Glue and S3 Tables setups:
[ICEBERG_CONNECTOR.md, Catalogs and storage](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#catalogs-and-storage).

## 3. The lake file for it

```yaml
# config/lakes/iceberg.yaml  (config/lakes.examples/iceberg/iceberg.yaml)
lake: iceberg
format: iceberg
root: ${DRISHTI_ICEBERG_ROOT:${lake.data.dir:${drishti.data.dir}}/iceberg}
catalog: {type: none}               # none | rest | glue | s3tables | jdbc (url, user, password-env: the NAME of a variable)
tables:
  market.ir-curve: null
```

```yaml
# config/connectors/market-store.yaml
plugin: iceberg                     # the same plugin as plugin: lake with format: iceberg
settings:
  lake: iceberg
  lake-tables: market.ir-curve
```

A table in a Delta lake may be Iceberg and the other way round (a table's own `format:` wins; one connector reads one store). The lake
file's keys are in [DATA_LAKE_GUIDE.md section 2](../DATA_LAKE_GUIDE.md#2-the-lake-file-every-key). UI: **Admin → Data loads → Lakes** lists each table with its
Format; **Admin → Connectors** shows the connector.

## 4. Credentials and security

Object-store keys come from the AWS default chain or `${ENV}` references; a REST catalog takes `credential` or `token` as references (a
catalog that vends credentials supplies them per table). `tls.*` secures the object store; the REST catalog's own `https://` connection
uses the JVM's truststore. `tls.verify-hostname: false` is not supported for Iceberg. IAM for Glue and S3 Tables, TLS, and the outbound proxy:
[ICEBERG_CONNECTOR.md, Security](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#security-tls-and-credentials).

## 5. Load, read, delete, undo, retention

The operations are the same words on every store ([the stores landing page](README.md#the-operations-on-every-store)). On Iceberg:

| Do | UI | CLI | YAML |
|---|---|---|---|
| Load a day | Admin → Data loads → Upload, or the inbox | `python3 tools/drishti.py lake build --format iceberg --lake ./data/iceberg --from trades.jsonl.gz`; `data load --store iceberg` for the demo data | `target.format: iceberg` in a load file, or `format: iceberg` in the lake file |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake iceberg` | |
| Delete dates | Admin → Data loads → Lakes | `python3 tools/drishti.py lake delete --lake iceberg --table market/ir-curve --date 2026-11-06 --format iceberg` | |
| Retention | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables market/ir-curve` | `retention:` in the table |

A load writes each day sorted by id, as one overwrite of its partition; vector fields become `list<double>` columns, and a vector that is
not a list of numbers is a reject (the row is not loaded, the others are). A catalog or object store is set with `--iceberg-set key=value`
(or `target.iceberg` in a load file). To switch a whole stack's store, change `format` and reload from the source files
([the stores landing page, switching a stack](README.md#switching-a-stacks-store)); `python3 tools/drishti.py lake demo-all --store all=iceberg` builds the demo that way.

## 6. Maintenance

`lake maintain` runs the same steps as for Delta, each one Iceberg commit: **retention** keeps today and the N business days before it and
drops older dates in one metadata-only delete (more than `--max-drop-share`, 0.5, needs `--force-drop`); **compaction** re-lays out the days
that drifted; **vacuum** expires snapshots older than `vacuum-hours` (168), keeping the current one and every branch's and tag's snapshot,
and removes the files no snapshot names (never under 72 hours). A lake behind a REST catalog is refused with a clear message: maintain it in
the catalog's own tools. AWS S3 Tables maintains itself. Never apply S3 lifecycle **expiry** to a table's files
([OPERATIONS_GUIDE.md section 16.3](../OPERATIONS_GUIDE.md#163-iceberg-lakes)).

## 7. Backup and restore

A path table is a folder (data files and `metadata/`): copy them together with no load or maintenance running, or snapshot the volume or
bucket. A catalog's tables are the catalog's rows plus their files: back up the catalog (for `jdbc`, the PostgreSQL database; for a REST
catalog, its own store) with the files. Metadata names every file by its full path, so a table moved or copied to another folder is read
with the connector's `relocate: '<old folder> -> <new folder>'` ([ICEBERG_CONNECTOR.md, Troubleshooting](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#troubleshooting)). Drishti ships
no backup command; data can be loaded again from its source files, and `lake undo` restores a replaced date while the snapshots are kept.

## 8. Sizing

Nothing in the read paths grows with history: a read concerns one day's files and planning reads the current manifests. Held in memory,
per connector: a day's id map (`id-map-mb`, 1024, or memory-mapped from disk), its column set (`columns-cache-mb`, 1024), recent documents
(`doc-cache-mb`, 256), small days (`cache-mb`, 512); the Parquet footer cache is `lake.parquet.footer-cache-mb` (64, shared with Delta). Measure
on your data ([BENCHMARK.md](../../admin/BENCHMARK.md)). Expire snapshots regularly: each snapshot stays in the metadata JSON every commit rewrites.

## 9. Features and limits

| Spec feature | Drishti |
|---|---|
| Position and equality deletes (applied by sequence number) | read; the loader writes format version 2 |
| Parquet read by field id (renames, added columns, widened types, name mapping) | yes |
| Time travel (snapshot id or time), *known at* | back to the snapshots kept |
| Commits | a hard link on local disk, a conditional PUT on S3, the catalog's requirements through REST |
| Partition evolution | read; the loader writes only tables partitioned by `business_date` alone and refuses one another engine re-partitioned |
| Refused by name | format version 3 (deletion vectors, variant), encrypted tables, ORC and Avro data files, unknown types, S3 remote signing |
| Branches and tags | not read by name; snapshot expiry keeps their snapshots |

File paths are opened as written, never percent-decoded. The reader is one reader on `iceberg-core` with Drishti Lake's file access and
Parquet reader.

## 10. Health check and monitoring

`GET /api/v1/admin/health` shows each connector with its caches; **Admin → Health** shows `UP`, `DEGRADED` or `DOWN: no Iceberg tables
under ...`. A table's page shows its snapshots, format version and properties. `lake status` and `lake check` as for Delta.

## 11. Troubleshooting

The symptom table (unreachable root or catalog, no tables, not laid out, `partial: true`, deletes, relocate messages, TLS messages) is
[ICEBERG_CONNECTOR.md, Troubleshooting](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#troubleshooting).

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [locations](locations.md) · [ICEBERG_CONNECTOR.md](../../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md) (the connector) ·
[the iceberg-external connector](../../../plugins/drishti-plugin-iceberg-external/README.md) (tables other engines lay out) ·
[DATA_LAKE_GUIDE.md section 10](../DATA_LAKE_GUIDE.md#10-connecting-to-an-existing-lakehouse-databricks-unity-catalog) (Unity Catalog, Polaris) ·
[CLUSTER_GUIDE.md](../CLUSTER_GUIDE.md#1212-iceberg-on-aws). Drishti Lake's parity kit
([TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)) holds Iceberg equal to Delta case by case, with delete-row, partition-evolution and foreign-writer cases.

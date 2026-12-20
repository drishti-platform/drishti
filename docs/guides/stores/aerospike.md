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
# The Aerospike store

Operator guide to a Drishti lake kept in one namespace of an Aerospike server (Community Edition is enough). The landing page with the other stores is [the stores landing page](README.md).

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

A lake can be one namespace of an Aerospike server: a table is the set `<domain>__<table>` with one record per row. Every store keeps a
table the Delta way, segments listed by an append-only commit log, so a version means the same as in Delta and the answers are the Delta and
Iceberg answers on the same rows. Nothing here needs an Enterprise feature.

Choose it for the recent days of a kind that is read by key at high rates; the years can stay in Delta: give the two connectors to one kind
and the source router reads the first that holds the day.

## 2. Where it can live

An Aerospike server or cluster: `aerospike://host:port/namespace` (the load root), or `hosts:` and `namespace:` in the lake file. It is not
a folder, so there is no S3 or memory form ([locations](locations.md)).

## 3. The lake file for it

```yaml
# config/lakes/aerospike.yaml   (config/lakes.examples/aerospike/aerospike.yaml)
lake: aerospike
format: aerospike
database:
  hosts: as1.internal:3000, as2.internal:3000     # required: host:port, comma separated
  namespace: risk                                 # required: the namespace the sets live in
  user: lake
  password-env: LAKE_AS_PASSWORD                  # the NAME of an environment variable; a literal password is refused
  tls: {enabled: true, ca-file: /etc/pki/db-ca.pem}
  tls-name: as.internal                           # the name in the server certificate
  max-row-bytes: 900000                           # a larger row is refused in words, never truncated
  read-timeout-ms: 10000                          # 100 to 3600000; write-timeout-ms and batch-timeout-ms take the same range
  accept-ap-risk: false                           # see Consistency (section 9)
tables:
  risk.trade: {promote: [DESK, NOTIONAL]}
```

No `root`, `storage` or `catalog`. The connector (`config/connectors.examples/aerospike/`):

```yaml
plugin: aerospike                 # the same plugin as plugin: lake with format: aerospike
settings:
  lake: aerospike
  lake-tables: risk.trade
```

The connector file does not carry `hosts` or `namespace`: they are read from the lake file. Beside the tables the namespace holds the sets
`_lake_log`, `_lake_segments`, `_lake_checkpoints` and the directory records. UI: **Admin → Data loads → Lakes**, **Admin → Connectors**.

## 4. Credentials and security

The password is the name of an environment variable (`password-env`). TLS uses the shared `tls.*` keys with `tls-name`; `auth-mode` sets
the authentication mode. A record never expires (every write sets expiration -1, whatever the namespace's default-ttl).

## 5. Load, read, delete, undo, retention

| Do | UI | CLI | YAML |
|---|---|---|---|
| Load | Admin → Data loads → Upload, or the inbox | `python3 tools/drishti.py data load --store aerospike aerospike://as1.internal:3000/risk --user drishti --password-env DRISHTI_AEROSPIKE_PASSWORD` (`--set tls.enabled=true` and the other `database:` keys follow the same form) | `target.format: aerospike` in a load file |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake aerospike` | |
| Delete dates | Admin → Data loads → Lakes | `python3 tools/drishti.py lake delete --lake aerospike --table risk/trade --date 2026-11-06` | |
| Retention | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables risk/trade` | `retention:` in the table |

A load writes rows in batches of 500, then the log entry that makes them visible: a failed or lost load leaves rows no log entry lists, and
the sweep removes them. No record expires, so row retention (`retention:` in the lake file) is the one way a row leaves a table, by writing
its date again without the row. The Python loader writes Delta only and refuses an aerospike target in words. Reads fetch the rows of the
segments a version lists by their keys, in batches of at most 500 (never by a scan of the set), so a read holds no date in memory beyond
its answer.

## 6. Maintenance

`lake maintain` works as on a PostgreSQL lake: `--relayout`, `--compact`, `--checkpoint`, `--vacuum-hours` (at least 24 hours). A table is
removed with the store's `dropTable`, which truncates its set (a truncate is durable, so no row returns after a cold restart).

## 7. Backup and restore

Drishti ships no backup command; back the namespace up with Aerospike's own tools, at a quiet time with no load running (the log, the
segment registry and the records belong together). The data can also be loaded again from its source files, and `lake undo` restores a
replaced date.

## 8. Sizing

A row is one record of at most `max-row-bytes` (900,000 by default). A log entry larger than 400 KB (a checkpoint of thousands of segments)
is kept in continuation records; one needing more than 40 of them (16 MB) is refused in words before anything is written. The ids of a
segment are in directory records of about 8,000 ids. Measured throughput: [BENCHMARK.md](../../admin/BENCHMARK.md).

## 9. Features and limits

**Consistency.** A commit writes the next log entry with a create-only write; exactly one of two writers racing for a version wins only
where the namespace keeps one copy of the truth. When the store connects it counts the cluster's nodes and reads the namespace's
`strong-consistency` setting: a **single node** is accepted, and so is a namespace of an Enterprise cluster with `strong-consistency true`.
A cluster of **several nodes in the default (available, AP) mode** is refused in words, because in a network split two halves can each
accept a commit to the same table and an acknowledged commit can be lost when the split heals. Run the lake on one node or on a strongly
consistent namespace, or accept the risk with `accept-ap-risk: true` in the `database:` block.

| Feature | Aerospike |
|---|---|
| Atomic commits, replace and append, a batch committed once, undo, delete of dates, time travel, compact, the sweep | yes (the segment log's) |
| Rows changed behind the store: another client writing the records | not supported: the commit log does not name the change, so open screens, hot memory and engines go on with the rows they have. Load, replace or delete through the Lake |
| Concurrent writers | yes (a generation check on the log) |
| Server-side filters | none: every row is tested by the same filter as in the other stores |
| Tables another engine wrote | not read: the store reads only tables it wrote |
| Mem and S3 locations | not applicable, because a database is no folder |
| Hot memory | yes ([OPERATIONS_GUIDE.md section 7.7](../OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates)) |

## 10. Health check and monitoring

**Admin → Health** shows the connector (`UP`, or `DOWN` with the reason: unreachable hosts, a refused login, a refused AP cluster);
`lake status` prints the tables and last runs.

## 11. Troubleshooting

| What you see | What to do |
|---|---|
| refused: several nodes in AP mode | run a single node or a strongly consistent namespace, or set `accept-ap-risk: true` knowingly |
| a row larger than `max-row-bytes` is refused | split the document, or raise the limit within the server's write block size |
| `plugin: aerospike reads an Aerospike lake: give the connector lake: <name>` | `hosts` and `namespace` belong in the lake file's `database:` block, not in the connector file |
| a record is missing from a listed segment | an error, never a shorter date: restore the namespace or load the date again |

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) · [the Aerospike connector type](../../connectors/types/aerospike/README.md) ·
[CLI_REFERENCE.md section 15](../CLI_REFERENCE.md#15-store-loaders-data-load). Drishti Lake's guide ([GUIDE.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/GUIDE.md))
gives the layout of the sets and the commit rules; its parity kit ([TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)) runs every case on a pinned Aerospike container.

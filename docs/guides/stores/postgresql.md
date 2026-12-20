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
# The PostgreSQL store

Operator guide to a Drishti lake kept in one schema of a PostgreSQL database. The landing page with the other stores is [the stores landing page](README.md).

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

A lake can be one schema of a PostgreSQL database instead of a folder (PostgreSQL 14 or later). A table is one table `<domain>__<table>`
partitioned by `business_date` (one partition per day), with typed columns; the schema also holds the commit log (`_lake_log`) and the
segment registry (`_lake_segments`). The store keeps a table the Delta way, immutable segments listed by an append-only commit log, so a
version means the same as in Delta and its answers are the Delta and Iceberg answers on the same rows.

Choose it when your operations already run PostgreSQL and a shared, transactional store is simpler than a bucket, or for the recent days
beside years of Delta (give the two connectors to one kind and the source router reads the first that holds the day). It is a Drishti
store, written by Drishti only; the `jdbc` connector stays for your own SQL (query mode) and for writes.

## 2. Where it can live

A PostgreSQL server: `postgresql://host:port/database/schema` (the load root) or `jdbc:postgresql://host:port/database` with `schema:`.
It is not a folder, so there is no S3 or memory form ([locations](locations.md)).

## 3. The lake file for it

```yaml
# config/lakes/postgres.yaml   (config/lakes.examples/postgres/postgres.yaml)
lake: postgres
format: postgres
database:
  url: jdbc:postgresql://db.internal:5432/risk     # TLS options go in tls.*, not in the url
  schema: lake_risk                                # required, never guessed: lower-case letters, digits, underscores
  user: lake
  password-env: LAKE_PG_PASSWORD                   # the NAME of an environment variable; a literal password is refused
  tls: {enabled: true, ca-file: /etc/pki/db-ca.pem}
  pool: {size: 16, timeout-seconds: 60}
tables:
  risk.trade: {promote: [DESK, NOTIONAL], partition-by: [DESK]}
```

No `root`, `storage` or `catalog`. The connector (`config/connectors.examples/postgres/`):

```yaml
plugin: postgres                  # the same plugin as plugin: lake with format: postgres
settings:
  lake: postgres
  lake-tables: risk.trade
```

Table names allow lower-case letters, digits, underscores and hyphens, at most 53 characters; a name that does not fit is refused, never
changed. UI: **Admin → Data loads → Lakes** and **Admin → Connectors**.

## 4. Credentials and security

The password is only ever the name of an environment variable (`password-env`), or `${VARIABLE}` / `file:` in the lake file. TLS uses the
shared `tls.*` keys (the driver gets the module's trust and client certificate): `tls.enabled`, `ca-file`, and the client-certificate keys
([DATA_GUIDE.md section 10](../DATA_GUIDE.md#10-tls-and-the-outbound-proxy)). Give the lake's login the rights on its schema only.

## 5. Load, read, delete, undo, retention

| Do | UI | CLI | YAML |
|---|---|---|---|
| Load | Admin → Data loads → Upload, or the inbox | `python3 tools/drishti.py data load --store postgres postgresql://db.internal:5432/drishti/lake_drishti --user drishti --password-env DRISHTI_PG_PASSWORD` (`--set tls.enabled=true` and the other `database:` keys follow the same form) | `target.format: postgres` in a load file; a lake file that names the table supplies the connection |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake postgres` | |
| Delete dates | Admin → Data loads → Lakes | `python3 tools/drishti.py lake delete --lake postgres --table risk/trade --date 2026-11-06` | |
| Retention | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables risk/trade` | `retention:` in the table |

The loader writes a segment with `COPY`, then adds one log entry that lists it: a load that stops leaves nothing visible, and its rows are
removed by the sweep. A text value with a 0x00 byte (which PostgreSQL cannot store) is a counted reject of its row, with the reason in the
summary; the other rows load. Row retention (`retention: {ttl, on, max-rows}`, [the landing page](README.md#row-retention)) writes each affected date again without the dropped rows, in one commit. A table of `lake.append-only` refuses a replace, a delete of dates and an undo. A new table is loaded; nothing
is migrated from another layout. The Python loader writes Delta only and refuses a postgres target in words. Reads stream through
cursors, one transaction per date, on one reader pool per process (at most **2 x `pool.size`** connections); the filter is pushed to the
database for equality, `IN` and `IS NULL` on text columns and every row is tested again, so the answer is identical to the other stores.

## 6. Maintenance

`lake maintain` works as on the other stores: `--relayout` writes a date again as readers see it (newest load's copies, sorted by id, one
segment a partition), `--compact` packs small segments, `--vacuum-hours` is the sweep (at least 24 hours), `--checkpoint` writes a
checkpoint entry so opening a table does not slow down as its log grows. The routine PostgreSQL vacuum of the database is yours: a read of
a large date holds the database's xmin while its consumer reads, which delays a vacuum of the table's dead tuples.

## 7. Backup and restore

Drishti ships no backup command; the database is backed up with PostgreSQL's own tools (`pg_dump` of the schema, base backups, or the
managed service's snapshots). Dump the whole schema in one transaction (the tables, `_lake_log` and `_lake_segments` belong together). The
data can also be loaded again from its source files through the one load door, and `lake undo` restores a replaced date.

## 8. Sizing

A process holds at most 2 x `pool.size` connections to the database (default pool 16: size the database's `max_connections` for every
server node). A table is partitioned by day; filter on `business_date`. Measured throughput: [BENCHMARK.md](../../admin/BENCHMARK.md).

## 9. Features and limits

| Feature | PostgreSQL |
|---|---|
| Atomic commits, replace and append, a batch committed once, undo, delete of dates, time travel, compact, sort, the sweep | yes, the segment log's, the same for every database store |
| Concurrent writers | yes (a database transaction) |
| A time-travel version older than the sweep removed | refused ("no longer held"), never a shorter answer |
| Mem and S3 locations | not applicable, because a database is no folder |
| Rows changed behind the store: SQL (`UPDATE`, `DELETE`) on the rows | not supported: the commit log does not name the change, so open screens, hot memory and engines go on with the rows they have. Load, replace or delete through the Lake |
| Tables another engine wrote | not read: the store reads only tables it wrote |
| Hot memory | yes, through the Lake read API ([OPERATIONS_GUIDE.md section 7.7](../OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates)) |
| Reading a Delta lake *from* PostgreSQL | a separate page: [Lake's POSTGRES.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/POSTGRES.md) (pg_duckdb over Delta, read-only) |

## 10. Health check and monitoring

**Admin → Health** shows the connector (`UP`, or `DOWN` with the reason, for example a refused login); `lake status` prints the tables
and last runs. Watch the database's own connections and long transactions.

## 11. Troubleshooting

| What you see | What to do |
|---|---|
| the connector is `DOWN` with a login or TLS error | check `user`, the variable named by `password-env` (set in the server's environment), `tls.*`, and that `schema` exists |
| a name is refused | the schema or table name breaks the rule in section 3 |
| a row is rejected with a 0x00 reason | the text holds a NUL byte; fix the source |
| a held snapshot fails with "no longer held" | the sweep removed that version; read the latest, or raise `--vacuum-hours` |
| a vacuum of the table lags | a slow consumer of a large date holds the xmin; read in smaller ranges |

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) · [the PostgreSQL connector type](../../connectors/types/postgres/README.md) ·
[CLI_REFERENCE.md section 15](../CLI_REFERENCE.md#15-store-loaders-data-load). Drishti Lake's guide ([GUIDE.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/GUIDE.md)) gives the layout and the
commit rules; its parity kit ([TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)) runs every case on a pinned PostgreSQL container and compares the answers with Delta's.

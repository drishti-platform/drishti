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
---
connector: aerospike
category: built-in
summary: Reads dated kinds from a Drishti Lake kept in one Aerospike namespace (a record per row), with the Delta connector's engine and answers.
capabilities:
- fetch
- search
- history
- reverse-lookup
- bulk-scan
settings:
- lake
- lake-tables
- may-be-empty
- lake-name
- hosts
- namespace
- user
- password-env
- auth-mode
- tls-name
- accept-ap-risk
- root
- pool.*
- domain
- kinds
- mode.*
- layout.*
- table.*
- date-column
- id-column
- doc-column
- warm-dates
- refresh-seconds
- lookback-days
- max-load-rows
- max-concurrent-reads
- max-queued-reads
- cache-mb
- doc-cache-mb
- doc-disk-cache.enabled
- doc-disk-cache.dir
- doc-disk-cache.max-gb
- doc-disk-cache.ttl
- doc-disk-cache.reset-at
- doc-disk-cache.zone
- id-map-disk.enabled
- id-map-disk.dir
- id-map-disk.max-gb
- id-map-disk.ttl
- id-map-disk.idle-release
- columns-cache-mb
- id-map-mb
- index.days
- index.max-memory
- index.warm
- index.any-recent-day
- index.storage
- index.max-disk
- index.reload-every
- index.block-cache
- index.kinds.*
- format
- uri
- catalog
- table-bucket-arn
- tls.*
auth: The cluster login comes from the database block of the lake file (user, password-env or ${ENV}; internal, external or pki through auth-mode); TLS through database.tls and tls-name (TLS needs Aerospike Enterprise Edition).
licence: Aerospike Java client (`aerospike-client-jdk21`, Apache-2.0; runs on Java 25), bundled; no native library.
windows: Works the same on Windows (pure Java client); the server is yours to run, and python tools/drishti.py data load --store aerospike loads it from any system.
doc: docs/guides/DATA_LAKE_GUIDE.md
---
# The aerospike connector

Plugin `aerospike` (the Delta plugin's engine, `plugins/drishti-plugin-lake`, on an Aerospike namespace): the same reads, type-ahead,
searches and derived kinds as the delta connector, over the tables of a Drishti Lake that the Lake loader keeps in one namespace. It reads
only. Aerospike is the place for the recent days: give a kind this connector and a Delta one, and the source router reads the first that holds the day.

## What it reads

A lake file with `format: aerospike` and a `database:` block (hosts, namespace, user, `password-env`, `tls`, `tls-name`, `auth-mode`, `accept-ap-risk`) names
the cluster; the connector file names the lake (`lake: aerospike`) and the tables it reads (`lake-tables`). Each table is the set `<domain>__<table>`, one
record per row; a kind's dates, ids and promoted columns come from the lake file and the table's own bins, never from scanning documents. A row larger
than the namespace's write block is rejected at load, in words. No record expires: row retention (`retention:` in the lake file) is how a row leaves a table.

## Settings

<!-- settings:begin -->
| Setting | Type | Default | Meaning |
|---|---|---|---|
| `lake` | string |  | The lake this connector reads (config/lakes/<lake>.yaml, docs/guides/DATA_LAKE_GUIDE.md): root, storage, catalog, table folders, promoted columns and vectors come from its file; with lake set, root, domain, table.<kind> and layout.<kind>.* are refused here. Not set: the older form (those keys in this file, one warning) |
| `lake-tables` | list |  | With lake: the lake file's entries this connector reads (trading.trade_endur), where a kind has several tables; not set: the one table of each kind |
| `may-be-empty` | boolean | `false` | For a store over what a feed loads, or over results the server writes itself (official results): while its folder on local disk is not there, or holds none of its tables yet (nothing loaded yet), it is healthy ('empty: nothing loaded yet') and searches are not marked partial; false: a missing folder or table is reported as a fault |
| `lake-name` | string |  | Written by the server from lake: (the lake's name, so what the connector says when it cannot reach its tables names the lake); not set by hand |
| `hosts` | string |  | The seed hosts, host:port comma separated; from the lake file's database: block |
| `namespace` | string |  | The namespace that holds the lake's sets (the tables, the log, the segment registry); from the lake file |
| `user` | string |  | Database user (leave out with auth-mode: pki) |
| `password-env` | string |  | The NAME of an environment variable that holds the password |
| `auth-mode` | one of internal, external, pki |  | pki logs in with the client certificate (tls.cert-file + tls.key-file, or tls.keystore) |
| `tls-name` | string |  | The name the server certificate carries (the server's tls-name); default: each host's own name |
| `accept-ap-risk` | boolean | `false` | Accept a cluster of several nodes in the default (AP) mode: a network split can lose an acknowledged commit (see the lake guide, Consistency of an aerospike lake) |
| `root` | path |  | Lake root: aerospike://host:port/namespace, from the lake file (never typed here) |
| `pool.*` | string |  | pool.size and pool.timeout-seconds: the connections the lake keeps open at most and how long a read waits for one |
| `domain` | string |  | The data-domain folder under the root; may not contain `..` or start with `/` |
| `kinds` | list |  | Kinds to serve (comma list); not set: every table found under the domain |
| `mode.*` | string |  | Per-kind read mode |
| `layout.*` | string |  | Per-kind layout: layout.<kind>.columns (promoted document paths), layout.<kind>.type-ahead (promoted columns whose values the type-ahead also matches: a name finds its id); a kind's ids are held in the search index when layout.<kind>.search says so (true or false), else when it has a type-ahead; a kind with neither is indexed unless some kind of this connector has such a key (then the layout lists exactly what is searched) or it is a bulk kind (result-vector, scenario-values, profile-path, trade-valuation, regulatory capital sensitivity, position-input), so a connector with no layout keys searches every kind except the bulk ones |
| `table.*` | string |  | Per-kind table folder under the domain when it is not the kind's name (table.trade: trade_endur) |
| `date-column` | string | `business_date` | Business date column |
| `id-column` | string | `id` | Entity id column |
| `doc-column` | string | `doc` | Document column |
| `warm-dates` | int | `3` | After start, in the background, each table's newest N dates get their id map and one document read, so the first read of a recent past date is not the slow one (cold about 5x a warm read: 40-70 ms against 10 ms on the samples, more on a large day); the warm-up reads take their own read slots, so a page never waits behind them; `0` turns it off |
| `refresh-seconds` | int | `10` | How often each table's latest version is checked; the type-ahead index is rebuilt every six checks |
| `lookback-days` | int | `10` | How far back (days) a snapshot read looks for the newest day on or before the date asked; effective tables have no limit |
| `max-load-rows` | int | `200000` | The largest day loaded whole for reverse lookups when a table has no promoted columns |
| `max-concurrent-reads` | int | `16` | Single-document reads at once (each decodes one row group of documents) |
| `max-queued-reads` | int | `4096` | Document reads that may wait for a slot; more are refused at once, and a read whose caller has gone leaves the queue |
| `cache-mb` | int |  | Memory for whole days of small tables, in MB; not set: the shared cache of every Aerospike connector, 5 % of the heap; set: a cache of this connector's own |
| `doc-cache-mb` | int |  | Memory for recently read documents, in MB; not set: the shared cache, 5 % of the heap; set: a cache of this connector's own |
| `doc-disk-cache.enabled` | bool | `true` | Documents already read also kept on disk (RocksDB, one per connector): answered without decompressing Parquet pages, also after a restart |
| `doc-disk-cache.dir` | path | `<data dir>/cache/<connector>/docs` | Documents read before, in a RocksDB on disk, kept across restarts (plugins/drishti-plugin-lake/README.md › Opening one entity) |
| `doc-disk-cache.max-gb` | number | `1` | Its size cap; the oldest files go first |
| `doc-disk-cache.ttl` | duration | `12h` | Entries written longer ago go (compacted hourly) |
| `doc-disk-cache.reset-at` | string | `02:00` | Daily clearing time |
| `doc-disk-cache.zone` | string | `America/New_York` | Zone of the daily clearing |
| `id-map-disk.enabled` | bool | `true` | Each table date id map written once per table version and memory-mapped: no heap per id, kept across restarts |
| `id-map-disk.dir` | path | `<data dir>/cache/<connector>/idmaps` | Id maps written once per table version and date, read through a memory map (plugins/drishti-plugin-lake/README.md › The id map of a day) |
| `id-map-disk.max-gb` | number | `5` | The most disk the id map files take; the least recently used beyond it are unmapped, then deleted, never a map in use (mapped, read or written in the last five minutes, a date open in risk measure or exposure); a map alone over it is kept and warned about (OPERATIONS_GUIDE.md section 12.3) |
| `id-map-disk.ttl` | duration |  | Off when empty or 0; at least 24h. Drops a map not used (mapped or read) for that long, give or take 10%; never the latest and previous dates, today, a date open in risk measure or exposure (OPERATIONS_GUIDE.md section 12.3) |
| `id-map-disk.idle-release` | duration | `30m` | A map not read for that long is unmapped (the file stays; the next read maps it again), never while a read is inside it nor for a date open in risk measure or exposure: the cap then trims its file when the folder is over max-gb. At least 5m (OPERATIONS_GUIDE.md section 12.3) |
| `columns-cache-mb` | int |  | Memory for days' column sets, in MB; not set: the shared cache, 20 % of the heap; set: a cache of this connector's own |
| `id-map-mb` | int |  | Memory for days' id maps, in MB; not set: the shared cache, 20 % of the heap; set: a cache of this connector's own |
| `index.days` | int | `1` | Business days of ids kept for type-ahead (1 = the newest day only) |
| `index.max-memory` | string | `600MB` | Most memory the kept days may use; older days drop early above it (600MB, 2GB; 0 = no cap) |
| `index.warm` | one of background, lazy | `background` | Build past days in the background after start, or on the first search for them |
| `index.any-recent-day` | boolean | `false` | A bare id on the newest day also suggests ids seen only on earlier kept days (marked last seen) |
| `index.storage` | one of heap, mmap | `heap` | heap: closed days stay in memory until max-memory, then move to memory-mapped files; mmap: closed days go to files at once |
| `index.max-disk` | string | `2GB` | Most disk the connector's index segment files may use (under drishti.index.dir); the oldest days drop above it; 0 = no cap |
| `index.reload-every` | string | `10m` | How often each past day is checked against its source and rebuilt when the source changed (a source with no version is rebuilt every cycle); 0 = never; the newest day has its own faster refresh |
| `index.block-cache` | int | `16` | Decoded 128-id blocks each on-disk day keeps in memory (a lookup reads one or two blocks from the file); 0 = none |
| `index.kinds.*` | string |  | Per-kind override of any index setting (index.kinds.<kind>.days) |
| `format` | one of delta, iceberg, files, postgres, aerospike |  | The store this connector reads; not set: the format of the lake file named by lake. plugin: delta, iceberg, files, postgres and aerospike are the same plugin with this set |
| `uri` | string |  | `rest`: the catalog's URI |
| `catalog` | string | `hadoop` | `hadoop` (path-based tables), `rest`, `s3tables` (AWS S3 Tables: its Iceberg REST endpoint, the settings from `table-bucket-arn`) or `jdbc` (iceberg-core's JDBC catalog: the standard `iceberg_tables` rows in a PostgreSQL database; `url`, `user`, `password-env`, `catalog-name`, `warehouse`) |
| `table-bucket-arn` | string |  | `s3tables`: the table bucket, `arn:aws:s3tables:<region>:<account>:bucket/<name>`; the endpoint, SigV4 signing (`s3tables`), region, warehouse and REST prefix follow from it, the domain is the namespace and a kind is read from its table with underscores (`result-vector` is `pnl_vector`). Blank: the connector stays idle. Native engine only |

Every connector also takes `source-name`, `mode.*`, `domain`, `stale-after`, `union` (docs/guides/DATA_GUIDE.md section 9). It takes the shared `tls.*` settings (docs/guides/DATA_GUIDE.md section 10).
<!-- settings:end -->

## Data structure

One namespace holds the lake: a set `<domain>__<table>` per table, a record per row (`id`, `business_date`, `doc`, the promoted bins, `_load_id`), the commit
log, the segment registry and the checkpoints. Only the Lake loader writes them. A snapshot kind is read on the newest date on or before the date asked
(within `lookback-days`); an `effective` kind takes the entity's latest date. The layout and its commit rules are in Drishti Lake's guide.

## Examples

```yaml
# config/connectors/trading-store.yaml
plugin: aerospike
settings:
  lake: aerospike                     # config/lakes/aerospike.yaml: format: aerospike and its database: block
  lake-tables: trading.trade
```

Ready-made files: `config/connectors.examples/aerospike/`, the lake file `config/lakes.examples/aerospike/aerospike.yaml` and `config/connectors.examples/other/aerospike-tls.yaml`
(mutual TLS). Load the lake with
`python tools/drishti.py data load --store aerospike aerospike://as1.internal:3000/risk --user drishti --password-env DRISHTI_AEROSPIKE_PASSWORD`.

## Troubleshooting

`GET /api/v1/admin/health` shows the connector and its catalogue; Admin → Caches purges what it holds.

| Symptom | Likely cause | What to do |
|---|---|---|
| `DOWN` with a connection message | wrong `hosts`, port closed, or the cluster is down | check the lake file's `database:` block |
| a several-node cluster is refused at start | the default AP mode can lose a write on a split | run the namespace in strong consistency, or set `accept-ap-risk: true` knowingly |
| `plugin: aerospike` with no `lake:` is refused | the old per-connector form is retired | name a lake file with `format: aerospike` |

## See also

- [The Aerospike store](../../../guides/stores/aerospike.md)
- [The delta connector](../../../../plugins/drishti-plugin-lake/README.md) (the engine and its cache settings)
- [Connector templates for aerospike](../../../../config/connectors.examples/aerospike/README.md)

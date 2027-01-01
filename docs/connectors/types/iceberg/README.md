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
connector: iceberg
category: built-in
summary: Reads dated kinds from an Apache Iceberg lake, the lake plugin with its store set to iceberg, kept as a name so existing connector files keep working.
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
- layout.*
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
- id-map-mb
- doc-cache-mb
- columns-cache-mb
- cache-mb
- source-name
- table.*
- metadata-location.*
- relocate
- vended-credentials
- catalog.*
- warehouse
- credential
- root
- uri
- catalog
- table-bucket-arn
- namespace
- domain
- kinds
- mode.*
- refresh-seconds
- lookback-days
- max-load-rows
- max-concurrent-reads
- max-queued-reads
- layout-cache
- reverse-index
- s3.endpoint
- s3.region
- s3.path-style
- s3.access-key
- s3.secret-key
- index.days
- index.max-memory
- index.warm
- index.any-recent-day
- index.storage
- index.max-disk
- index.reload-every
- index.block-cache
- index.kinds.*
- doc-column
- format
- hosts
- lake-name
- warm-dates
- tls.*
- proxy.*
auth: The catalogue and storage credentials come from the lake file; TLS and the outbound proxy through `tls.*` and `proxy.*` (docs/guides/DATA_LAKE_GUIDE.md section 2.8).
licence: Apache Iceberg (Apache-2.0), bundled.
windows: Works the same on Windows (pure Java).
doc: docs/guides/DATA_LAKE_GUIDE.md
---
# The iceberg connector

Plugin `iceberg` (the Lake plugin, `plugins/drishti-plugin-lake`, on Apache Iceberg tables): the same plugin as `lake` with `format: iceberg`. A connector file that says `plugin: iceberg` still works; new files say `plugin: lake` and the store comes from the lake file. Iceberg tables other engines write are read by `iceberg-external`.

## What it reads

The connector reads the Iceberg tables Drishti writes, in a hadoop (path-based), REST or AWS S3 Tables catalogue named by the lake file. Everything it reads, caches and indexes is described in `plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md`.

## Settings

<!-- settings:begin -->
| Setting | Type | Default | Meaning |
|---|---|---|---|
| `lake` | string |  | The lake this connector reads (config/lakes/<lake>.yaml, docs/guides/DATA_LAKE_GUIDE.md): root, storage, catalog, table folders, promoted columns and vectors come from its file; with lake set, root, domain, table.<kind> and layout.<kind>.* are refused here. Not set: the older form (those keys in this file, one warning) |
| `lake-tables` | list |  | With lake: the lake file's entries this connector reads (trading.trade_endur), where a kind has several tables; not set: the one table of each kind |
| `may-be-empty` | boolean | `false` | For a store over what a feed loads, or over results the server writes itself (official results): while its folder on local disk is not there, or holds none of its tables yet (nothing loaded yet), it is healthy ('empty: nothing loaded yet') and searches are not marked partial; false: a missing folder or table is reported as a fault |
| `layout.*` | string |  | Per-kind layout: layout.<kind>.columns (promoted document paths), layout.<kind>.vectors (list<double> columns such as a P&L vector, read in bulk and put back into documents) |
| `doc-disk-cache.enabled` | bool | `true` | Documents already read also kept on disk (RocksDB, one per connector), keyed by the date's files: answered without reading a data file, also after a restart |
| `doc-disk-cache.dir` | path | `<data dir>/cache/<connector>/docs` | Its folder |
| `doc-disk-cache.max-gb` | number | `1` | Its size cap; the oldest files go first |
| `doc-disk-cache.ttl` | duration | `12h` | Entries written longer ago go (compacted hourly) |
| `doc-disk-cache.reset-at` | string | `02:00` | Daily clearing time |
| `doc-disk-cache.zone` | string | `America/New_York` | Zone of the daily clearing |
| `id-map-disk.enabled` | bool | `true` | Each business date's id map written once per date's files and memory-mapped: no heap per id, kept across restarts and commits of other dates |
| `id-map-disk.dir` | path | `<data dir>/cache/<connector>/idmaps` | each date's id map written once and memory-mapped, kept across restarts |
| `id-map-disk.max-gb` | number | `5` | The most disk the id map files take; the least recently used beyond it are unmapped, then deleted, never a map in use (mapped, read or written in the last five minutes, a date open in risk measure or exposure); a map alone over it is kept and warned about (OPERATIONS_GUIDE.md section 12.3) |
| `id-map-disk.ttl` | duration |  | Off when empty or 0; at least 24h. Drops a map not used (mapped or read) for that long, give or take 10%; never the latest and previous dates, today, a date open in risk measure or exposure (OPERATIONS_GUIDE.md section 12.3) |
| `id-map-disk.idle-release` | duration | `30m` | A map not read for that long is unmapped (the file stays; the next read maps it again), never while a read is inside it nor for a date open in risk measure or exposure: the cap then trims its file when the folder is over max-gb. At least 5m (OPERATIONS_GUIDE.md section 12.3) |
| `id-map-mb` | int | `1024` | Id maps kept in the heap (MB) |
| `doc-cache-mb` | int | `256` | Documents kept in the heap (MB) |
| `columns-cache-mb` | int | `1024` | Promoted columns kept in the heap (MB) |
| `cache-mb` | int | `512` | Whole small days kept for reverse lookups (MB) |
| `source-name` | string |  | The name the connector's documents carry as their source |
| `table.*` | string |  | Per-kind table name under the namespace when it is not the kind's name (table.trade: trade_calypso) |
| `metadata-location.*` | string |  | A table named by its metadata file, read-only (metadata-location.<kind>: s3://…/v12.metadata.json) |
| `relocate` | string |  | `<old folder> -> <new folder>; …` reads a table copied elsewhere (an S3 table synced to a laptop, a folder moved after loading: Health gives the pair to copy, plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md › Catalogs and storage). Each side is a plain folder (`/data/ice1`, `C:\lake` or `C:/lake`, `\\fs\share\lake`) or a URI (`file:/data/ice1`, `file:///C:/lake`, `s3://bucket/wh`; `s3a://` and `s3n://` are the same bucket): both are read into the `file:` form the metadata names its files in, so the plain form and the `file:` form are the same pair. A folder matches whole folders (`/data/ice1` is not `/data/ice10`). Quote the value in YAML when it holds a backslash: `relocate: 'C:\old -> D:\new'`. A pair that cannot be read fails the start, naming it. The library engine does not read it, and Health says so |
| `vended-credentials` | boolean | `true` | `rest`: ask the catalog for each table's own S3 credentials (`X-Iceberg-Access-Delegation`), renewed before they expire |
| `catalog.*` | string |  | Any Iceberg catalog property (catalog.<property>) |
| `warehouse` | string |  | REST catalog warehouse |
| `credential` | string |  | REST catalog credential: ${ENV_VAR} or file:/path (secret: give `${ENV_VAR}` or `file:/path`, never the value) |
| `root` | path |  | `hadoop` (path-based catalog): the lake, a folder or `s3://…` (the product reads local disk and S3-compatible storage) |
| `uri` | string |  | `rest`: the catalog's URI |
| `catalog` | string | `hadoop` | `hadoop` (path-based tables), `rest`, `s3tables` (AWS S3 Tables: its Iceberg REST endpoint, the settings from `table-bucket-arn`) or `jdbc` (iceberg-core's JDBC catalog: the standard `iceberg_tables` rows in a PostgreSQL database; `url`, `user`, `password-env`, `catalog-name`, `warehouse`) |
| `table-bucket-arn` | string |  | `s3tables`: the table bucket, `arn:aws:s3tables:<region>:<account>:bucket/<name>`; the endpoint, SigV4 signing (`s3tables`), region, warehouse and REST prefix follow from it, the domain is the namespace and a kind is read from its table with underscores (`result-vector` is `pnl_vector`). Blank: the connector stays idle. Native engine only |
| `namespace` | string |  | `rest`: the namespace (dots separate levels) |
| `domain` | string |  | Domain |
| `kinds` | list |  | Comma list of kinds to serve |
| `mode.*` | string |  | Per-kind read mode |
| `refresh-seconds` | int | `10` | How often each table's current snapshot is checked |
| `lookback-days` | int | `10` | How far back a snapshot read looks for the newest day on or before the date asked |
| `max-load-rows` | int | `200000` | The largest day read whole for reverse lookups when a table has no promoted columns |
| `max-concurrent-reads` | int | `16` | Single-document reads at once |
| `max-queued-reads` | int | `4096` | Document reads that may wait for a slot; more are refused at once, and a read whose caller has gone leaves the queue |
| `layout-cache` | int | `64` | Layout cache entries |
| `reverse-index` | boolean | `true` | Build the reverse index |
| `s3.endpoint` | string |  | Object storage for S3A and S3FileIO (`s3.path-style` defaults to `true` with an endpoint) |
| `s3.region` | string |  | Object storage for S3A and S3FileIO (`s3.path-style` defaults to `true` with an endpoint) |
| `s3.path-style` | boolean | `true` | Path-style S3 addressing for S3A and S3FileIO |
| `s3.access-key` | string |  | Object storage for S3A and S3FileIO (`s3.path-style` defaults to `true` with an endpoint) (secret: give `${ENV_VAR}` or `file:/path`, never the value) |
| `s3.secret-key` | string |  | Object storage for S3A and S3FileIO (`s3.path-style` defaults to `true` with an endpoint) (secret: give `${ENV_VAR}` or `file:/path`, never the value) |
| `index.days` | int | `1` | Business days of ids kept for type-ahead (1 = the newest day only) |
| `index.max-memory` | string | `600MB` | Most memory the kept days may use; older days drop early above it (600MB, 2GB; 0 = no cap) |
| `index.warm` | one of background, lazy | `background` | Build past days in the background after start, or on the first search for them |
| `index.any-recent-day` | boolean | `false` | A bare id on the newest day also suggests ids seen only on earlier kept days (marked last seen) |
| `index.storage` | one of heap, mmap | `heap` | heap: closed days stay in memory until max-memory, then move to memory-mapped files; mmap: closed days go to files at once |
| `index.max-disk` | string | `2GB` | Most disk the connector's index segment files may use (under drishti.index.dir); the oldest days drop above it; 0 = no cap |
| `index.reload-every` | string | `10m` | How often each past day is checked against its source and rebuilt when the source changed (a source with no version is rebuilt every cycle); 0 = never; the newest day has its own faster refresh |
| `index.block-cache` | int | `16` | Decoded 128-id blocks each on-disk day keeps in memory (a lookup reads one or two blocks from the file); 0 = none |
| `index.kinds.*` | string |  | Per-kind override of any index setting (index.kinds.<kind>.days) |
| `doc-column` | string | `doc` | Document column |
| `format` | one of delta, iceberg, files, postgres, aerospike |  | The store this connector reads; not set: the format of the lake file named by lake. plugin: delta, iceberg, files, postgres and aerospike are the same plugin with this set |
| `hosts` | string |  | The seed hosts, host:port comma separated; from the lake file's database: block |
| `lake-name` | string |  | Written by the server from lake: (the lake's name, so what the connector says when it cannot reach its tables names the lake); not set by hand |
| `warm-dates` | int | `3` | After start, in the background, each table's newest N dates get their id map and one document read, so the first read of a recent past date is not the slow one (cold about 5x a warm read: 40-70 ms against 10 ms on the samples, more on a large day); the warm-up reads take their own read slots, so a page never waits behind them; `0` turns it off |

Every connector also takes `source-name`, `mode.*`, `domain`, `stale-after`, `union` (docs/guides/DATA_GUIDE.md section 9). It takes the shared `tls.*` settings (docs/guides/DATA_GUIDE.md section 10). It takes the shared `proxy.*` settings for an outbound HTTP proxy (DEVELOPER_GUIDE.md).
<!-- settings:end -->

## Data structure

The tables are those of Drishti Lake in the store named by the lake file (`plugins/drishti-plugin-lake/README.md`, section Data structure): one table per kind, `id`, `business_date`, `doc` and the promoted columns; only the Lake loader writes them.

## Examples

```yaml
# config/connectors/market-store.yaml
plugin: lake
settings:
  lake: examplelake                   # config/lakes/examplelake.yaml: format: iceberg
  lake-tables: market.ir-curve
```

The old form `plugin: iceberg` reads the same lake.

## Troubleshooting

`GET /api/v1/admin/health` shows the connector and its catalogue; Admin → Caches purges what it holds.

| Symptom | Likely cause | What to do |
|---|---|---|
| `DOWN` with a connection message | the lake file's root is wrong or not readable by the server | check `root` (and `storage`) in the lake file |
| the lake is named but a table is missing | `lake-tables` names a table the lake file does not list | add it to the lake file or the list |

## See also

- [The lake guide, section 2.8: a PostgreSQL lake](../../../guides/DATA_LAKE_GUIDE.md#28-a-postgresql-lake)
- [The delta connector](../../../../plugins/drishti-plugin-lake/README.md) (the engine and its cache settings)
- [Connector templates for postgres](../../../../config/connectors.examples/postgres/README.md)

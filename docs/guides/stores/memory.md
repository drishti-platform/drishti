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
# The in-memory store

Operator guide to a lake held in the server's memory: ordinary Delta tables whose files live off the Java heap under a hard cap, for
feeds that may never be written to a disk. The landing page with the other stores is [the stores landing page](README.md); where each store can
live is [locations](locations.md).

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

Some feeds may not, by contract, be saved on a disk. Drishti holds them in an **in-memory lake**: ordinary Delta tables (a `_delta_log`
and Parquet files) whose files live in the server's memory, off the Java heap, under a hard cap. A server job, the **replenish job**,
fills each table from its feed; every page, search, BI dataset and Export data read it exactly as they read a lake on a disk; a guard
refuses every way the data could reach a disk. Only a user's download leaves the server. How it is built:
[DATA_ARCHITECTURE.md section 9](../../architecture/DATA_ARCHITECTURE.md#9-the-in-memory-lake-delta-tables-that-never-touch-a-disk); a
worked example: [tutorial 18](../../tutorials/18-news-held-in-memory.md).

Choose it when a feed's contract forbids a disk copy (a vendor's licence, a data-protection rule). Choose another store for everything
that must survive a restart: a restart empties every memory store, by design.

### 1.1 How it works

```
 feed (URL, file, connector) ──► replenish job ──► lake writer ──► mem://<store>/<table>   (Delta: _delta_log + Parquet, zstd)
                                     (server)                              │ off-heap chunks, hard cap
 pages, search, BI, Export data ◄── Delta connector (root: mem://<store>) ◄──┘
```

- A **memory store** (`mem://<store>`) is one pool of memory with its own cap: files are lists of fixed-size chunks taken from the pool
  and given back the moment a file is deleted, so the cap is exact.
- A **memory table** is a Delta table at `mem://<store>/<folder>`; a run of its job is one Delta commit, so a reader sees the whole run
  or none of it, and a read in progress finishes on the version it started on.
- A **restart empties** the stores, by design. The jobs refill them at start, in warm-up order; meanwhile the connector's health says
  *held in memory only and is empty now* rather than a blank.

## 2. Where it can live

A memory store is the root `mem://<store>` of a lake file; there is no other location, and no folder, bucket or database behind it
(the locations of every store are in [locations](locations.md)). One node owns a store; the others reach its tables over Drishti\*net.

A memory store is owned by one node, which fills it and serves the pack whose connectors read it; the others reach the pack through
Drishti\*net as they reach any pack a peer holds, and keep nothing of it.

```yaml
# config/net/node.yaml on the owner
memory-stores: [news]
```

On the other nodes a store not named in their `memory-stores` is not loaded, its tables show as *held by its owner node*, the kinds are
not offered in their digest, and a request for them is forwarded to the owner. Without `memory-stores`, each store's `owner:` setting
(true by default) decides.

## 3. The lake file for it

Three files. The store is a lake like any other: its own lake file, its root `mem://<store>`, its cap and contract under `memory:`:

```yaml
# config/lakes/news.yaml (config/lakes.examples/memory/news.yaml)
lake: news
root: mem://news
memory:
  max-mb: 256                 # the hard cap
  chunk-kb: 64                # small tables: every file holds at least one chunk
  contract: VX-2026-07        # shown on every refusal and on Admin -> Lakes
tables:                       # the tables sit at mem://news/<kind>
  news.news-topic: {path: news-topic}
  news.listed-company: {path: listed-company}
  news.news: {path: news}
  news.quote: {path: quote}
```

The connector reads it like any lake:

```yaml
# config/connectors/news-store.yaml (config/connectors.examples/memory/news-store.yaml)
plugin: delta
settings:
  lake: news
  lake-tables: news.news-topic,news.listed-company,news.news,news.quote
```

The tables' replenish jobs live in the in-memory lake's engine file `config/engines/memory-lake.yaml`: the settings are in the file; the switch
`drishti.engines.memory-lake.enabled` is off as shipped, and turning it on in Admin → Engines records a ledger entry (then restart, since the stores'
caps size the direct memory at start; [ADMIN_GUIDE.md section 21](../ADMIN_GUIDE.md#21-compute-engines-on-or-off)). The settings can also be in
`application.local.yaml` or the environment:

```yaml
# config/examples/in-memory-lake.yaml
drishti:
  lake:
    memory:
      tables:
        - name: news
          store: news
          source: { url: "https://feeds.example.com/news.jsonl", headers: { Authorization: "Bearer ${VENDOR_TOKEN}" } }
          key: [NEWS_ID]
          every: 15m
          warm-up: 1
          pin: true
```

Restart the server with the shipped start scripts (they raise the JVM's direct-memory limit by the stores' caps, section 8), then check it:

```bash
python3 tools/drishti.py lake memory status
python3 tools/drishti.py lake memory jobs --table news
```

UI: **Admin → Lakes** lists the store (cap, use, contract) and each table (state, bytes, rows, version, last and next refill). Switching
back: remove the files and restart; the pack's own connector reads the disk lake again.

### 3.1 Every setting

The store's own keys (`max-mb`, `chunk-kb`, `contract`, `owner`, `idle-trim-minutes`) are in its lake file's `memory:` block (the lake file's keys: [DATA_LAKE_GUIDE.md section 2.2](../DATA_LAKE_GUIDE.md#22-the-lakes-own-keys)). The jobs and compaction are under `drishti.lake.memory` (environment `DRISHTI_LAKE_MEMORY_…`; command line
`--drishti.lake.memory.…`); the full table is in [CONFIGURATION.md](../../admin/CONFIGURATION.md).

| Setting | Default | Meaning |
|---|---|---|
| `max-mb` | 0 | the hard cap; 0 holds nothing |
| `chunk-kb` | 1024 | the chunk size (64 for stores of small tables) |
| `contract` | | shown on every refusal and on Admin → Lakes |
| `owner` | true | this node owns the store (node.yaml `memory-stores` wins when set) |
| `idle-trim-minutes` | 10 | free chunks go back to the operating system after this much quiet |
| `tables[].name`, `.store`, `.folder` | | the table, its store, its folder (the name) |
| `tables[].source` | | `url` (+ `headers`), `file`, `connector` + `kind` (+ `ids` or `ids-from`) |
| `tables[].mode` | replace | `replace`, `append`, `merge` |
| `tables[].key`, `.sort-by` | | the id's fields; the sort (the key) |
| `tables[].business-date` | today | `today`, a date, `field:<NAME>` |
| `tables[].columns` | | fields promoted beside the document |
| `tables[].every`, `.cron`, `.signal`, `.warm-up` | , , true, | when it runs |
| `tables[].pin`, `.keep-versions`, `.codec` | false, 2, zstd | never evicted; versions kept; `zstd`, `lz4`, `snappy` |
| `tables[].retention` | none | the rows' age limit and cap, applied by the compaction (the one upkeep): `{ttl: 8h, on: UPDATED_AT, max-rows: 100000}`; the rule, and the same option for Delta, Iceberg and files, is [the stores landing page, Row retention](README.md#row-retention). Admin → Lakes shows each table's retention and the rows it dropped. A table that also has a durable copy keeps that copy's own retention (none by default): the TTL trims the memory only |
| `history-keep`, `job-threads` | 50, 2 | runs kept per table; jobs at once |
| `compaction.*` | enabled, 30 s idle, 512 MB headroom, 8 MB small files, 0.2 dead rows, 20 appends, 60 s | section 6 |

**A memory table's layout** is the Delta connector's: `id` (string, the key), `doc` (string, the document as JSON), `business_date`
(date, the partition), one string column per `columns` entry; Parquet with zstd level 3 (`codec: snappy` gives byte-equal files to the
disk lake's), row groups of 256 KB, a checkpoint every 10 commits. The pack's data contracts describe the documents; holding them in
memory changes nothing in them. The Iceberg engine reads and writes through the same store (`warehouse: mem://<store>/…`); the replenish
jobs write Delta.

## 4. Credentials and security

A source's secrets are named as `${ENV}` references (`headers: { Authorization: "Bearer ${VENDOR_TOKEN}" }`), never written in the file.

A connector whose root is `mem://` is **memory-only**, and so is what is read from it. One check sits in front of every place Drishti
writes:

| Where Drishti writes | Memory-only data |
|---|---|
| The connector's disk caches: documents (RocksDB), id-map files, index segments | **off** for that connector, whatever its settings |
| A scheduled report (`/me/reports`) | **refused** (`DRS-5219`) when saved and when run |
| A share's picture, its e-mail, a note copying the page's values | **refused** (`DRS-5219`); a share as a link is allowed |
| A BI run's stored result | not stored: the definition is kept, the rows are recomputed when opened |
| DuckDB's temporary spill | **off** on a server with memory stores (a query past `memory-limit` fails instead of spilling) |
| Ask about this page (an outside AI provider) | **refused** (`DRS-5219`) |
| **A user's download** (Export data) | **allowed**: streamed from memory with no temporary file, audited (the audit line keeps the selection's shape, not its values) |
| Another node of the cluster | answers over Drishti\*net only (section 2) |
| Logs and audit | ids and counts only |

A refusal says why, in words: *"This report uses news data held in memory only (contract VX-2026-07); it cannot be delivered by a
scheduled report. Only a download by you may leave the server."*

## 5. Load, read, delete, undo, retention

Data enters a memory store only through its replenish jobs; there is no inbox, `.ready` file or `lake build` for a `mem://` lake. A page,
a search, a BI dataset and Export data read it exactly as they read a lake on disk. There is no undo (a `replace` run is the whole table;
the next run replaces it) and no delete of single dates. Row retention is the one block every store shares
([the stores landing page, Row retention](README.md#row-retention)); in memory the compaction applies it.

### 5.1 Replenish jobs: sources, modes, when they run

| Source (`source:`) | What the job reads |
|---|---|
| `url` (and `headers`) | an HTTP(S) feed answering JSON Lines or one JSON array; headers name secrets as `${ENV}` |
| `file` | a JSON Lines file, plain or `.jsonl.gz` |
| `connector` and `kind` | every document of a kind from any connector that can list them (Kafka's topic state, JDBC, files, the vendor feeds) |
| `connector`, `kind` and `ids` or `ids-from` | a connector that computes a document when asked (a `rest` connector over a pricing service), entity by entity: `ids: [QUOTE-AAPL]`, or `ids-from: listed-company.QUOTE_ID` (that field of every row of another memory table) |

A connector whose own lake is in memory is never a source.

**Rows.** Each document becomes a row: `id` from `key` (fields joined with `|`), `doc` the document, `business_date` from
`business-date` (`today`, a date, or `field:AS_OF`: the first ten characters of a field), and the `columns` promoted beside it, sorted
by `sort-by` (the key when empty) before they are written.

| Mode | A run | Use for |
|---|---|---|
| `replace` (default) | is the whole table: one commit removes every earlier file and adds the new | snapshots: prices, reference lists |
| `append` | adds its rows | ticks, events |
| `merge` | replaces rows by key on the dates the run touches | a feed of changes |

**When.** `every: 15m` (or `30s`, `1h`), or `cron: "0 0/15 * * * *"`; on the source's signal (`signal: true`, the default: a file's time
or size, a connector's last update, checked every 10 s); at start in `warm-up` order; 30 s after an eviction; and on demand
(`drishti.py lake memory refill <table>`, audited). One run of a table at a time; `job-threads` tables at once. Every run is recorded in
memory (when, why, `ok` / `failed` / `refused`, rows, bytes, the version, the time taken), without any value of the data.

## 6. Maintenance

Memory is kept in shape by the store itself; there is no `lake maintain` run.

### 6.1 The hard cap and the eviction ladder

`max-mb` is a hard limit. When a write needs room the store frees memory in this order and stops as soon as there is enough:

1. **Old versions** past `keep-versions` (2 by default: the current and the one a reader may still be on).
2. **Whole tables, least recently read first**: never a pinned table (`pin: true`), never the table being written. A table goes whole;
   it becomes *evicted, refill queued*, and its pages say so.
3. **Refuse the write.** The commit fails, the table stays whole at its previous version; the run records *refused: the store is full*;
   Health turns amber.

### 6.2 Automated compaction

After every commit and every `every-seconds`, each store's tables are scored by the memory a rewrite would save, and the best is
rewritten as one commit: more small files (below `small-file-mb`) than dates are merged per date; replaced rows past `dead-rows` are
dropped (merge mode); after `resort-after` appends the table is rewritten sorted by `sort-by`. A rewrite starts only when `headroom-mb`
(at most a quarter of the store) plus the table's size is free under the cap, so compaction never causes an eviction; `idle-only: true`
keeps it to quiet periods. Admin → Lakes shows the memory saved today and in total.

## 7. Backup and restore

Not applicable, because the data is never on a disk: there is nothing to copy, and a restart empties the stores. Recovery is the
replenish jobs, which refill each table from its feed at start in warm-up order and on demand
(`python3 tools/drishti.py lake memory refill <table>`, audited).

## 8. Sizing

- **Direct memory.** The stores live in direct buffers. The JVM's limit must be 256 MB (the server's own I/O) plus the stores' caps.
  `tools/drishti.py start server` computes it from the configuration (`tools/lake/memory_caps.py`); the Docker image and the ECS
  entrypoint take `DRISHTI_LAKE_MEMORY_MB` (the caps added up); a systemd unit or a run configuration adds
  `-XX:MaxDirectMemorySize=<256 + caps>m` after the existing flag (the later one wins). Admin → Health turns **red** when the running
  limit is below it.
- **Memory is given back.** A deleted or evicted file's chunks return to the pool at once; free chunks are released to the operating
  system after `idle-trim-minutes` of quiet, and at once when a cap is lowered.
- **Host checks** (Admin → Health, *In-memory lake*): no swap (or encrypted swap), no heap dump on out-of-memory unless to a RAM disk, no
  JFR recording at launch, the temporary folder on a RAM disk. Each is amber when not met.
- **Sizing.** Memory per table is close to its Parquet size with zstd, plus at most one partly filled chunk per file. Small tables want small chunks
  (`chunk-kb: 64`).

## 9. Features and limits

| Feature | In memory |
|---|---|
| Table format | Delta (the layout below); the Iceberg engine reads and writes through the same store (`warehouse: mem://<store>/...`); the replenish jobs write Delta |
| Time travel | the versions kept (`keep-versions`, 2 by default) |
| Row retention | `retention:` block, applied by the compaction |
| Undo, delete of dates, `.ready` loads | not applicable (section 5) |
| Disk caches, scheduled reports, shares by picture or e-mail, Ask about this page | refused or off (section 4) |
| Hot memory | a memory lake reads cold by design; its connector status says *memory lake: not managed* |
| A restart | empties every store |

**A memory table's layout** is the Delta connector's: `id` (string, the key), `doc` (string, the document as JSON), `business_date`
(date, the partition), one string column per `columns` entry; Parquet with zstd level 3 (`codec: snappy` gives byte-equal files to the
disk lake's), row groups of 256 KB, a checkpoint every 10 commits. The pack's data contracts describe the documents; holding them in
memory changes nothing in them.

## 10. Health check and monitoring

| Where | What |
|---|---|
| Admin → Lakes (`GET /api/v1/admin/lakes/memory`) | each store: cap, used, allocated, contract, refusals; each table: state in words, bytes in memory, the files' bytes, the decoded bytes and their ratio, rows, version, last and next refill, pinned, evictions, refusals, compactions, memory saved |
| `drishti.py lake memory status` / `jobs` / `refill` | the same from the terminal; `--json` for scripts |
| Admin → Health, *In-memory lake* | amber: a store over 85% of its cap, a refused write, a host check; red: a pinned table empty after warm-up, the direct-memory limit below the caps |
| Admin → Health, *Busy protection* | a gauge per memory store (its use against its cap) |
| Admin → Caches, memory budget | the stores as the off-heap pool `memory-lake` |

## 11. Troubleshooting

| What you see | Why, and what to do |
|---|---|
| `UP: mem://news is held in memory only and is empty now` | the warm-up has not reached it, or its job failed: `drishti.py lake memory jobs --table <t>` gives the reason |
| a run `refused: the store is full` | raise `max-mb` (and restart, so the launcher raises the direct-memory limit), unpin a table, or lower `keep-versions` |
| Health red, *direct-memory limit* | the server was started without the caps in `-XX:MaxDirectMemorySize`: use the shipped scripts or add the flag |
| `DRS-5219` on a report, a share, an Ask | as the contract asks; download the rows from Export data instead |
| a table *evicted, a refill is queued* | the store needed room for another table; pin the tables that must stay |
| a run `failed: … connector cannot list its documents` | that connector computes documents when asked: give `ids` or `ids-from`, or read its feed by `url` |

## 12. Related guides and the parity-kit cases

- [the stores landing page](README.md): the stores side by side, the stack-level switch, row retention.
- [Tutorial 18: news held in memory](../../tutorials/18-news-held-in-memory.md), a worked example.
- [DATA_ARCHITECTURE.md section 9](../../architecture/DATA_ARCHITECTURE.md#9-the-in-memory-lake-delta-tables-that-never-touch-a-disk): how it is built.
- [OPERATIONS_GUIDE.md, memory stores](../OPERATIONS_GUIDE.md#76-the-in-memory-lake-memory-only-feeds): memory stores in the operator's view; [ADMIN_GUIDE.md section 21](../ADMIN_GUIDE.md#21-compute-engines-on-or-off): the engine switch.
- [CONFIGURATION.md](../../admin/CONFIGURATION.md): every `drishti.lake.memory` setting.
- Drishti Lake runs every case of its parity kit on a memory lake as a storage (the kit is Lake's, [TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)).

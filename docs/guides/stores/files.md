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
# The files store

Operator guide to a Drishti lake kept as plain JSON Lines day files with a commit log. The landing page with the other stores is [the stores landing page](README.md).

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

The files store keeps a table as plain JSON Lines day files, `<root>/<domain>/<date>/<kind>.jsonl`, beside a commit log. It is built on the
JDK alone: no Parquet, no catalog, nothing to install. Every lake operation exists on it and its answers are held equal to Delta's by the
parity kit.

Choose it for a small lake you want to read and edit with ordinary tools (a laptop, a demonstration, a hand-fed reference table), or where a
Parquet engine is not allowed. Choose Delta or Iceberg when the lake is large: they are columnar and keep file statistics.

The File connector (`plugin: file`, `config/connectors.examples/files/`) is a different thing: it reads JSON Lines folders directly,
with no lake file and no log. The files **store** is a lake of `format: files` read by `plugin: files`.

## 2. Where it can live

Local disk only ([locations](locations.md)); there is no S3, memory or database form.

## 3. The lake file for it

```yaml
# config/lakes/files.yaml
lake: files
format: files
root: ./data/files                 # a folder
tables:
  market.ir-curve: null
```

```yaml
# config/connectors/market-store.yaml
plugin: files                      # the same plugin as plugin: lake with format: files
settings:
  lake: files
  lake-tables: market.ir-curve
```

A table's own properties are kept in `_log/<table>/properties.json`. UI: **Admin → Data loads → Lakes** (the table list says what the files
store keeps no log of, in words) and **Admin → Connectors**.

## 4. Credentials and security

Not applicable, because it is a folder: only the file permissions of the server's user apply. Keep the root out of any shared web folder.

## 5. Load, read, delete, undo, retention

| Do | UI | CLI | YAML |
|---|---|---|---|
| Load | Admin → Data loads → Upload, or the inbox | `python3 tools/drishti.py data load --store files data/demo-files` (the demo data); `lake build --lake files --from trades.jsonl.gz` | `target.format: files` in a load file |
| Undo a load | Admin → Data loads → Inbox → Undo a load | `python3 tools/drishti.py lake undo <load-id> --lake files` | |
| Delete dates | Admin → Data loads → Lakes | `python3 tools/drishti.py lake delete --lake files --table market/ir-curve --date 2026-11-06 --format files` | |
| Retention | Admin → Data loads → Lakes → Maintain | `python3 tools/drishti.py lake maintain --once --tables market/ir-curve` | `retention:` in the table |

`python3 tools/drishti.py data ingest --store files --root data/files ...` loads your own JSON Lines the same way
([CLI_REFERENCE.md](../CLI_REFERENCE.md#data-ingest-your-json-lines-into-a-lake-or-files)).

## 6. Maintenance

`lake maintain` applies retention (by dates and by rows): each affected day file is rewritten through a temporary file moved into place, so
a running server never reads half a day. The run reads the day's rows to judge them, so its memory is about the day's size.

## 7. Backup and restore

The lake is a folder tree: copy it (the day files and `_log/`) with no load running, or snapshot the volume. Drishti ships no backup
command. The data can be loaded again from its source files, and `lake undo` restores a replaced date.

## 8. Sizing

Retention reads the rows of each affected day, so size a day to the memory you give the run; for large tables use Delta or Iceberg.
The vector answers of the files store are measured beside Delta's in [BENCHMARK.md](../../admin/BENCHMARK.md).

## 9. Features and limits

| Feature | Files |
|---|---|
| Atomic one-commit-per-date, replace and append, undo, delete of dates, retention | yes |
| Promoted columns, vectors | yes (every store keeps them as columns beside the document) |
| Foreign files | `<domain>/<table>/*.jsonl[.gz]` written by others can be read as another engine's table (`document: row`) |
| Time travel | not for foreign tables |
| S3, memory, database locations | not applicable |
| Files changed by hand | a load or an undo is always seen. A foreign file, or a day file of a folder with no `_log/`, that is written over in place with exactly the same size is not seen as new data: put the rows in a file with another name |
| Table protocol and properties | no protocol; properties in `_log/<table>/properties.json` |

## 10. Health check and monitoring

**Admin → Health** shows the connector; `lake status --lake files` prints tables and runs; `lake check` compares the lake file with the
folders on disk.

## 11. Troubleshooting

| What you see | What to do |
|---|---|
| a day shows no rows | the date folder or file is missing under `<root>/<domain>/<date>/`; load it, or check `root` |
| a maintenance run is slow or large | it reads the rows of each affected day; run it off hours, or move the table to Delta |

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) · [CLI_REFERENCE.md, data ingest](../CLI_REFERENCE.md#data-ingest-your-json-lines-into-a-lake-or-files). Drishti
Lake's parity kit ([TCK.md](https://github.com/drishti-platform/drishti-lake/blob/main/docs/TCK.md)) runs the cases that apply to plain files; some are named for the stores that have a protocol.

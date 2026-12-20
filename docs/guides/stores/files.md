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
# The files layout

Operator guide to plain JSON Lines day files, the layout the File connector reads: `<root>/<domain>/<date>/<kind>.jsonl`. It is not a lake store. The other stores are on [the stores landing page](README.md).

## Contents

1. [What it is and when to choose it](#1-what-it-is-and-when-to-choose-it)
2. [Where it can live](#2-where-it-can-live)
3. [Writing and reading it](#3-writing-and-reading-it)
4. [Credentials and security](#4-credentials-and-security)
5. [Load, delete, undo, retention](#5-load-delete-undo-retention)
6. [Maintenance](#6-maintenance)
7. [Backup and restore](#7-backup-and-restore)
8. [Sizing](#8-sizing)
9. [Features and limits](#9-features-and-limits)
10. [Health check and monitoring](#10-health-check-and-monitoring)
11. [Troubleshooting](#11-troubleshooting)

## 1. What it is and when to choose it

Plain files keep a table as JSON Lines day files, `<root>/<domain>/<date>/<kind>.jsonl`. Nothing is needed to read them but the JDK: no Parquet, no catalog.

Choose them for a small table you want to read and edit with ordinary tools (a laptop, a demonstration, a hand-fed reference table), or where a Parquet engine is not allowed. Choose Delta or Iceberg when the data is large: they are columnar and keep file statistics.

**A lake file with `format: files` is not supported yet.** A lake file's `format:` is `delta`, `iceberg`, `postgres` or `aerospike`; a lake file that says `format: files`, for the lake or for one of its tables, is refused when the server starts. Use Delta or Iceberg for a lake. Plain files are read by the File connector (`plugin: file`, `config/connectors.examples/files/`) directly from the folder, with no lake file; they do not appear under Admin → Data loads → Lakes.

## 2. Where it can live

Local disk only ([locations](locations.md)); there is no S3, memory or database form.

## 3. Writing and reading it

Write with the loader, which needs no lake file:

```
python3 tools/drishti.py data ingest --store files --root data/files --from in/ --domain market --kind ir-curve --key id
```

The loader names each day file from the date in the file name, or business today when the name has none. Read it with the File connector:

```yaml
# config/connectors/market-store.yaml
plugin: file
settings:
  root: ./data/files
  domain: market
```

The demo data of the installed modules is written by `python3 tools/drishti.py data load --store files [root]`; it needs a module that brings demo data.

## 4. Credentials and security

Not applicable, because it is a folder: only the file permissions of the server's user apply. Keep the root out of any shared web folder.

## 5. Load, delete, undo, retention

| Do | CLI |
|---|---|
| Load | `python3 tools/drishti.py data ingest --store files --root <root> --from <folder> --domain <domain> --kind <kind>` |
| Delete dates | `python3 tools/drishti.py lake delete --lake <root> --table <domain>/<kind> --date 2026-11-06 --format files` (a dry run with `--dry-run`) |
| Retention | `python3 tools/drishti.py lake maintain --config <file> --once`, a maintenance file whose lake says `format: files` (section 6) |
| Undo a load | not offered for plain files: delete the dates, or load them again |

## 6. Maintenance

`lake maintain` applies a table's row retention to plain files when the maintenance file names the folder with `format: files`:

```yaml
lakes:
  - root: ./data/files
    format: files
    domains: [market]
    row-retention: { ttl: 30d }
```

Each affected day file is rewritten through a temporary file moved into place, so a running server never reads half a day. A table without a row retention is skipped, with the words "no row retention set for this table"; no other upkeep applies to day files. The run reads the day's rows to judge them, so its memory is about the day's size.

## 7. Backup and restore

The folder tree is the data: copy it with no load running, or snapshot the volume. Drishti ships no backup command. The data can be loaded again from its source files.

## 8. Sizing

Retention reads the rows of each affected day, so size a day to the memory you give the run; for large tables use Delta or Iceberg.

## 9. Features and limits

| Feature | Plain files |
|---|---|
| Replace and append of a date, delete of dates, row retention | yes (sections 5 and 6) |
| Undo of a load, time travel, table protocol and properties | no |
| Promoted columns, vectors | no |
| Lake file, Admin → Data loads → Lakes | no (`format: files` is not supported in a lake file yet) |
| S3, memory, database locations | not applicable |

## 10. Health check and monitoring

**Admin → Health** shows the connector.

## 11. Troubleshooting

| What you see | What to do |
|---|---|
| a day shows no rows | the date folder or file is missing under `<root>/<domain>/<date>/`; load it, or check `root` |
| the server refuses a lake file at start | the lake file says `format: files`; use `delta` or `iceberg` |
| a maintenance run is slow or large | it reads the rows of each affected day; run it off hours, or move the table to Delta |

[CLI_REFERENCE.md, data ingest](../CLI_REFERENCE.md#data-ingest-your-json-lines-into-a-lake-or-files) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md)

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
# Where a lake can live: local disk, S3, memory

A lake's **location** is its `root` in the lake file. Storage is separate from the store: the same Delta or Iceberg table lives on a local
folder, in an S3 bucket or in memory, and the read and write code does not know which. A database store (PostgreSQL, Aerospike) has no
location of this kind: its address is the database. The stores side by side are on the landing page, [the stores landing page](README.md).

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

| Location | Root | Choose it when |
|---|---|---|
| Local disk | a folder (`./data/delta/<lake>` by default) | one node, or nodes that share a file system; the default |
| S3 | `s3://bucket/prefix` | the lake is shared by nodes or other engines, or lives on AWS (S3, ECS) |
| S3-compatible store | `s3://bucket/prefix` with `storage.endpoint` | MinIO, Ceph, a gateway, or an S3 simulator |
| Memory | `mem://<store>` | a feed that may never reach a disk ([the in-memory store](memory.md)) |

## 2. Where it can live

| Store | Local disk | S3 and compatible | Memory | Other |
|---|---|---|---|---|
| Delta | yes | yes (`s3://`; `s3a://` is read as `s3://`) | yes | none in this release |
| Iceberg | yes | yes (`s3://`, `s3a://`; S3 Tables and Glue through their catalogs) | yes | `abfs://`, `gs://` and `hdfs://` are refused by name |
| Files | yes | no | no | |
| PostgreSQL | not a folder: `postgresql://host:port/database/schema` | | | |
| Aerospike | not a folder: `aerospike://host:port/namespace` | | | |

Microsoft OneLake (Fabric) is not a location of this release: no root of that kind is read or written. Reading a Fabric lake through a
shortcut or an export to S3 is the way today.

## 3. The lake file for it

```yaml
# config/lakes/risk.yaml, a Delta lake in S3
lake: risk
format: delta
root: s3://${DRISHTI_DELTA_S3_BUCKET:drishti-lake}/${DRISHTI_DELTA_S3_PREFIX:delta}
storage: {region: '${AWS_REGION:us-east-1}'}      # how to reach the root; a secret is never a value here
tables:
  risk.trade: null
```

`storage:` takes `region`, `endpoint` (an S3-compatible store), `path-style`, `tls.*` and `proxy.*`. Examples to copy:
`config/lakes.examples/delta-s3/s3.yaml` (Delta in S3), `config/lakes.examples/iceberg/iceberg.yaml`, `config/lakes.examples/memory/news.yaml`,
each beside its connector files in `config/connectors.examples/`. A site moves a lake without editing its file:
`[lake.<name>] root=` and `storage.<key>=` in the settings files win ([DATA_LAKE_GUIDE.md section 2.2](../DATA_LAKE_GUIDE.md#22-the-lakes-own-keys)).

In the UI, **Admin → Data loads → Lakes** shows each lake's root and tables; **Admin → Connectors** shows each connector that reads it with its status and the plugin's own health. On the
command line, `python3 tools/drishti.py lake show` prints the lakes as the server reads them and `lake check` compares the lake files with
what is on the disk or in the bucket. A load into S3 names the lake: `python3 tools/drishti.py lake build --lake risk ...`
([CLI_REFERENCE.md section 7](../CLI_REFERENCE.md#7-lake-a-large-json-export-into-a-delta-lake)).

## 4. Credentials and security

- **S3 credentials** come from the AWS default chain (an instance or task role on ECS, a profile, the environment), or `s3.access-key` and
  `s3.secret-key` as `${ENV}` or `file:` references. A key written as a value is refused.
- **IAM.** A reader needs `s3:ListBucket` on the prefix and `s3:GetObject` on `<bucket>/<prefix>/*`; a loader also `s3:PutObject`,
  `s3:DeleteObject` and `s3:AbortMultipartUpload`; with SSE-KMS, `kms:Decrypt` (and `kms:GenerateDataKey` to write). The full policies and
  the AWS-side scripts are in [the Delta connector](../../../plugins/drishti-plugin-lake/README.md#delta-lake-on-aws-s3) and [CLUSTER_GUIDE.md](../CLUSTER_GUIDE.md#13-the-delta-lake-in-s3-at-scale).
- **TLS** to a private-CA store: `s3.endpoint: https://...` with the shared `tls.*` keys (`tls.ca-file`, `tls.truststore`, a client
  certificate); `tls.*` with a missing or `http://` endpoint is refused at start. An outbound proxy is the shared `proxy.*` block.
  Settings and messages: [the Delta connector, Security](../../../plugins/drishti-plugin-lake/README.md#security-tls-and-credentials).
- **Memory** holds data that must never reach a disk: [its guard](memory.md#4-credentials-and-security).

## 5. Load, read, delete, undo, retention

The same words on every location: load through the data inbox, `lake build` or the parallel loader, read through the connector, undo a
load by its id, delete whole dates, retention by dates or rows ([the stores landing page, the operations](README.md#the-operations-on-every-store)).
S3 commits rely on conditional writes: a path table in S3 commits with a conditional PUT (S3 does not rename atomically), and for several
writers of any kind an Iceberg REST catalog is the safe choice. `deploy/aws/delta-lake/check-conditional-writes.sh` checks a bucket.

## 6. Maintenance

`lake maintain` is the same run on a folder and on a bucket (retention, compaction, relayout, checkpoint, vacuum or snapshot expiry; see
[OPERATIONS_GUIDE.md section 16](../OPERATIONS_GUIDE.md#16-lake-maintenance-and-scheduling)). Never put an S3 lifecycle rule that expires
objects on a table's files: the table's own vacuum or snapshot expiry removes what no version needs. Storage-class transitions of a table's
data files are safe.

## 7. Backup and restore

Drishti ships no backup command. A local lake is a folder tree: copy it (or snapshot its volume) while no load is running. A bucket is
backed up with the provider's versioning or replication. The data can always be loaded again from its source files through the one load
door, and a replaced date is restored by `lake undo` of the load that replaced it. After a restore the connector sees the table at its
next version check (`refresh-seconds`, 10 by default), or at once when the server is told a day landed (`drishti.py data landed`).

## 8. Sizing

Reads concern one day's files, so a lake's age adds no memory. What is held is bounded per connector (`id-map-mb`, `columns-cache-mb`,
`doc-cache-mb`, `cache-mb`; `lake.parquet.footer-cache-mb`, 64 MB, shared). On S3 the read block is `lake.s3.read-block-kb`. Measured sizes and
timings are in [BENCHMARK.md](../../admin/BENCHMARK.md); the hot memory over any location is
[OPERATIONS_GUIDE.md section 7.7](../OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates).

## 9. Features and limits

- The storage provider lists, reads (ranged), creates, creates-if-absent and deletes; the schemes are `file`, `s3` and `mem`.
- Roots with another scheme are refused by name, never read wrongly.
- A memory root holds Delta or Iceberg tables only; a files, PostgreSQL or Aerospike lake has its own location kind.

## 10. Health check and monitoring

Admin → Health lists each connector: `DOWN: cannot reach ...` names an unreachable root or bucket; a certificate with under 30 days left
is shown in the line; `via proxy host:port` shows a proxy in use. `lake status` prints a lake's tables, lock and last runs.

## 11. Troubleshooting

| What you see | What to do |
|---|---|
| `DOWN: cannot reach ...` | check `root`, the bucket and prefix, the credentials and `storage.*` |
| `tls.* is set but s3.endpoint is not https://` | give the `https://` endpoint or remove `tls.*` |
| `PKIX path building failed` | the store's certificate is not signed by a CA in `tls.ca-file` |
| a commit fails on S3 | the bucket must support conditional writes; run the check script above |
| a root with `abfs://`, `gs://` or `hdfs://` is refused | not supported in this release; use S3 or a local folder |

## 12. Related guides and the parity-kit cases

[the stores landing page](README.md) · [Delta](delta.md) · [Iceberg](iceberg.md) · [memory](memory.md) · [DATA_LAKE_GUIDE.md](../DATA_LAKE_GUIDE.md) ·
[CLUSTER_GUIDE.md](../CLUSTER_GUIDE.md). Drishti Lake's parity kit holds every store's answer equal to the others'.

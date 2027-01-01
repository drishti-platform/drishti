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
# Data guide: getting data into Drishti


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Getting data into Drishti and keeping it current, for the people who connect it: **telling Drishti a batch has landed** (section 1:
one call from your ETL, the Data loads page, expectations and late data), **the data formats** (section 2: JSON Lines is the standard;
Arrow to the browser where it pays), **external data** (section 4: every public source of every pack, its licence and its refresh
script), **a pack from a schema** (section 5), taking data out, **Export data** (section 6), and connecting the stores themselves:
**connectors** (section 8: which plugin for which store, unions, combining history and live), **connector files and Admin → Connectors**
(section 9: the files, live reload, the page, the API, the CLI, health), **TLS and the outbound proxy** (section 10). **Lakes and loading** (the lake file,
the data inbox, the `.ready` file, `lake build`, the parallel loader, business dates, modes, undo, sizing, and reading a Databricks or
Iceberg lakehouse) have their own guide: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md); sections 2.7, 2.8, 3 and 7 below point there.

Each plugin's README is the one home for that plugin ([8.2](#82-which-connector)); the
shape of each command's data is its [contract](../contracts/packs/README.md); how the data layer is built (live updates, history
queries, the Iceberg engine, reactive connectors, the content store, the database) is [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md).
Each section keeps its own numbering (section 1's "section 4" is *4. The API reference* inside section 1).

## Contents

1. [Telling Drishti new data has landed](#1-telling-drishti-new-data-has-landed)
    - [1. Why: what the signal is for](#1-why-what-the-signal-is-for)
    - [2. Concepts](#2-concepts)
    - [3. Your first load in five minutes](#3-your-first-load-in-five-minutes)
    - [4. The API reference](#4-the-api-reference)
    - [5. The command line reference](#5-the-command-line-reference)
    - [6. Configuration reference](#6-configuration-reference)
    - [7. What happens, step by step](#7-what-happens-step-by-step)
    - [8. Expectations and late data](#8-expectations-and-late-data)
    - [9. The Data loads page](#9-the-data-loads-page)
    - [10. Permissions](#10-permissions)
    - [11. Recipes](#11-recipes)
    - [12. Troubleshooting](#12-troubleshooting)
    - [13. FAQ](#13-faq)
2. [Data formats: JSON Lines is the standard](#2-data-formats-json-lines-is-the-standard)
    - [2.1 The rule](#21-the-rule)
    - [2.2 The row forms](#22-the-row-forms)
    - [2.3 Reading: JSONL first, JSON still, CSV deprecated](#23-reading-jsonl-first-json-still-csv-deprecated)
    - [2.4 Going out: JSON Lines beside every export](#24-going-out-json-lines-beside-every-export)
    - [2.5 What stays as it is, and the guard](#25-what-stays-as-it-is-and-the-guard)
    - [2.6 Arrow to the browser, where it pays](#26-arrow-to-the-browser-where-it-pays)
    - [2.7 Archives: zip and tarballs](#27-archives-zip-and-tarballs)
    - [2.8 Feeds: the table and business date of a file](#28-feeds-the-table-and-business-date-of-a-file)
3. [Using Drishti with Databricks Delta Lake or Apache Iceberg](#3-using-drishti-with-databricks-delta-lake-or-apache-iceberg): in [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)
4. [External data: where it comes from and how to refresh it](#4-external-data-where-it-comes-from-and-how-to-refresh-it): its own guide, [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)
5. [Schema to pack: generate a pack from JSON Schema](#5-schema-to-pack-generate-a-pack-from-json-schema)
6. [Export data: download a dataset](#6-export-data-download-a-dataset)
    - [6.1 What a dataset is](#61-what-a-dataset-is)
    - [6.2 The selection](#62-the-selection)
    - [6.3 How the rows are read: pushdown and streaming](#63-how-the-rows-are-read-pushdown-and-streaming)
    - [6.4 Entitlements, masks, internal-only data and the audit](#64-entitlements-masks-internal-only-data-and-the-audit)
    - [6.5 The API](#65-the-api)
    - [6.6 The command line](#66-the-command-line)
    - [6.7 Settings](#67-settings)
    - [6.8 Desktop analysis: data for browser analytics](#68-desktop-analysis-data-for-browser-analytics)
7. [The data inbox: drop files and they load](#7-the-data-inbox-drop-files-and-they-load): in [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)
8. [Connectors](#8-connectors)
    - [8.1 One file per connector](#81-one-file-per-connector)
    - [8.2 Which connector?](#82-which-connector)
    - [8.3 Several connectors for one kind: a union](#83-several-connectors-for-one-kind-a-union)
    - [8.4 Combining connectors](#84-combining-connectors)
    - [8.5 Connectors built into the engine: derived, net and reactive](#85-connectors-built-into-the-engine-derived-net-and-reactive)
9. [Connector files and Admin → Connectors](#9-connector-files-and-admin--connectors)
    - [9.1 The model in one minute](#91-the-model-in-one-minute)
    - [9.2 The folder](#92-the-folder)
    - [9.3 The file](#93-the-file)
    - [9.4 Examples, one per store](#94-examples-one-per-store)
    - [9.5 Credentials and TLS](#95-credentials-and-tls)
    - [9.6 How packs and files fit together](#96-how-packs-and-files-fit-together)
    - [9.7 Live reload](#97-live-reload)
    - [9.8 Admin → Connectors](#98-admin--connectors)
    - [9.9 The REST API](#99-the-rest-api)
    - [9.10 The CLI](#910-the-cli)
    - [9.11 Where connectors are defined](#911-where-connectors-are-defined)
    - [9.12 Health and problems](#912-health-and-problems)
    - [9.13 Decisions](#913-decisions)
    - [9.14 Connection pools](#914-connection-pools)
    - [Status words, warnings and what the page tells you](#status-words-warnings-and-what-the-page-tells-you)
10. [TLS and the outbound proxy](#10-tls-and-the-outbound-proxy)
    - [Connector matrix](#connector-matrix)
    - [10.1 The settings](#101-the-settings)
    - [10.2 What can be trusted](#102-what-can-be-trusted)
    - [10.3 A client identity: mutual TLS](#103-a-client-identity-mutual-tls)
    - [10.4 Passwords never go in a document](#104-passwords-never-go-in-a-document)
    - [10.5 Protocols, cipher suites, hostname verification](#105-protocols-cipher-suites-hostname-verification)
    - [10.6 Insecure trust-all, for development only](#106-insecure-trust-all-for-development-only)
    - [10.7 Making and converting certificates and keys](#107-making-and-converting-certificates-and-keys)
    - [10.8 Start-up checks and their messages](#108-start-up-checks-and-their-messages)
    - [10.9 Certificate expiry](#109-certificate-expiry)
    - [10.10 Rotation](#1010-rotation)
    - [10.11 Troubleshooting](#1011-troubleshooting)
    - [Outbound HTTP proxy for connectors, AI providers and MCP servers](#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers)
11. [Core pack](#core-pack)
12. [Market data pack](#market-data-pack)
13. [Declared tables: point at a file (preview)](#declared-tables-point-at-a-file-preview)

## 1. Telling Drishti new data has landed

Drishti reads data **where it lives**. It does not ingest, transform or schedule anything: loading the lake, the files or the database
is the job of your own ETL (or of a pipeline engine such as DishtaYantra). What only Drishti can do is **act on the data once it is
there**. One small signal, "this batch has landed", makes Drishti refresh what it caches, check the data is really readable, evaluate the
alert rules on it, and tell the right people. Expectations then flag a batch that has *not* landed in time.

Related: [API_REFERENCE.md](API_REFERENCE.md) (every endpoint, the error codes), [CLI_REFERENCE.md](CLI_REFERENCE.md) (the `drishti.py` program),
[CONFIGURATION.md](../admin/CONFIGURATION.md) (every setting), [BUILD_GUIDE.md](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which) (what a pack is),
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#8-deploy-promote-and-roll-back-by-copying) (shipping packs and data to servers).

### 1. Why: what the signal is for

Without the signal Drishti finds out about new data by accident: the next person to open a view after a connector's cache expires.
Everything that should happen **because a batch landed** (an alert on a new number, an email to the team, the check that the lake has
yesterday's date) then happens late or not at all, and nobody notices a batch that never came.

With the signal, the same four things happen every time, in order, and each leaves a result you can read:

| You want | Drishti does |
|---|---|
| views and date lists to include the new data now | drops the caches of the connectors that serve the kind and of the derived connectors built from it (the same thing Admin → Caches does): for a Delta connector its memory and disk caches and id map files; grouped pages kept on disk are rebuilt from the new data at once, the old pages serving meanwhile. Without the signal a Delta table's new version is seen within `refresh-seconds` (10 s) and grouped pages rebuild within `version-check` (10 s); the caches are keyed by table version, so nothing stale is served either way |
| to know the data is really readable | counts the kind's entities on that business date and records `verified` or `not-found` |
| alerts on the new numbers | evaluates every alert rule on the kind for that date, as each rule's owner may see it |
| alerts on numbers, and subscriptions, that follow loads | an alert on a BI measure or a Sutra field whose trigger is `after-load` (and every "no data" alert), a board tile that notifies after loads, and a subscription with the schedule `after-load`, look `load-delay` (5 s) after a load that finished ready, once the BI layers have rebuilt ([DISTRIBUTION_AND_ALERTS.md](rupaka/DISTRIBUTION_AND_ALERTS.md#22-when-it-fires-and-when-it-looks)) |
| the right people told | one inbox notice (and the bell) each, and an email through the outbox if the pack asks for it |
| to know when a batch did **not** come | an expectation per kind (`economy by 19:00 America/New_York`); a scheduler flags it late on Health and tells the same people |

**What this is not.** Drishti will not copy, parse, transform or schedule your data. `drishti.py data ingest`, `data ingest --watch` and
`pack make` exist to stage data for a demo, a small team or a proof of concept; they are not a production ETL (see
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#8-deploy-promote-and-roll-back-by-copying)). In production your ETL loads the store and, as its
last step, makes the one call this guide describes.

### 2. Concepts

**A load** is one announcement: *this pack's kind landed (or failed) for this business date*. It carries optional facts (rows, rejected,
source, batch id, a note) and Drishti adds what it did about it. Loads are kept per pack (the newest `drishti.loads.keep`, 2,000 by default)
and are what the [Data loads page](#9-the-data-loads-page) lists.

**Status.** `ready` says the data is in place and Drishti should act. `failed` says the batch did not land: Drishti records it, tells the
people, and does nothing else. A later `ready` for the same kind and date replaces a `failed`, and a later `failed` after a `ready` is
recorded as such (the date is then *failed* until a new `ready` arrives).

**Idempotent.** The key of a load is **pack, kind, business date and batch id**. Announcing the same key with the same status, rows and
rejected again is a no-op: the same record is returned (`200`, `duplicate: true`) and nothing runs twice, so a retried job is safe. The same key
with a *different* outcome is a new record (`attempt` 2, 3, ...). A `ready` for a kind and date that already has a `ready` is marked a
**reload**.

**Verified.** After a `ready` load, Drishti counts the kind's entities on that business date, through the same connectors every view uses.
`verified` means at least one was found; `not-found` means none (a wrong root, a date folder that was not written, a cache that
could not be refreshed); `skipped` means the check did not apply (a failed load). With a *dated* connector (Delta, the File connector's date
folders, a dated SQL source) this proves the date is there. A connector that holds no dates can only show the kind has entities.

**Expectations.** Per pack, per kind: *by when* the load is due each business day, in which time zone and by which business-day calendar.
They come from the pack's own `loads:` section and the administrator's override file. (Where the pack reads its data is separate: it is set in connector files, `config/connectors/<name>.yaml`, see [DATA_GUIDE.md section 9](#9-connector-files-and-admin--connectors).)

**Late.** An expectation whose deadline has passed with no `ready` load is **late** (today) or **missing** (an earlier business day in the
look-back window). It is flagged once: a notice to the people the pack names, and a line on Admin → Health (`data late: my-pack/economy
2026-10-06`). It clears when the load lands.

```
  your ETL                       Drishti                                      people
  --------                       -------                                      ------
  copy / load data  ----------.
  (lake, files, SQL)           |
                               v
  POST /packs/{pack}/loads  -> record  (idempotent per pack+kind+date+batch)
        status=ready            |
                                +--> refresh   drop the caches of the kind's connectors
                                +--> verify    entities of the kind on that date?  verified | not-found
                                +--> alerts    evaluate the kind's alert rules on that date
                                +--> smoke     open N sample entities (optional)
                                +--> notices   inbox + bell (+ email) to the pack's roles/users ---> "economy for 2026-10-06
                                |                                                                    loaded: 213 rows,
        status=failed  ---------+--> record + notices only                                           12 rejected; 3 alerts fired"
                                |
  scheduler (every minute) -----+--> deadline passed, nothing ready?  ->  LATE  ->  Health + notice
                                +--> a ready load lands               ->  cleared
```

### 3. Your first load in five minutes

The walk-through, with real output and pictures, is tutorial 12 · Load data daily: say when you expect data (step 1), announce a load from the command line (step 2), a failed
batch (step 3), the same through the API (step 4), the history and what is due (step 5) and an alert for a missing day (step 6). In short: **announce** a batch when your ETL has written it,

Run these from the Drishti folder (the repository root, or the install folder of a release).

```
$ python3 tools/drishti.py data landed --pack world-economy --kind economy --date 2026-12-04 --rows 213 --batch eod-3
economy for 2026-12-04 reloaded: 213 rows; 0 alerts to look
  load mxbc4msm-3-5kqw8n59  status ready  verified verified  attempt 1  (a reload)
  record  ok      recorded as a reload of an earlier ready load
  refresh ok      caches dropped: macro-store, macro-groupings
  verify  ok      213 economy entities on 2026-12-04
  alerts  ok      0 alerts to look at economy 2026-12-04
  smoke   skipped not asked for (loads.smoke is 0)
  notices ok      1 person told
```

(On the quick-start server, the demo lakes' last business day; `DRISHTI_SERVER` and `DRISHTI_TOKEN` name the server and an
administrator's token. Run it again and the line under `load` ends `(already announced: nothing ran again)`.)

or `POST /api/v1/packs/{pack}/loads` ([section 4](#4-the-api-reference)); Drishti then records it, refreshes the caches, verifies that the rows are readable, queues the data quality checks, checks alerts, runs a smoke test and tells people
([section 7](#7-what-happens-step-by-step)). Reading the history is `data loads` ([section 5](#5-the-command-line-reference)); the expectations that make late data visible are [section 8](#8-expectations-and-late-data).

**No ETL yet? Load a file from the browser.** For a pack whose kind is read by a File connector (as Create -> New pack makes it from data
files), **Admin -> Packs -> the pack -> Load data** takes one JSON array or JSON Lines file of any size, streams it to the server
(`POST /api/v1/admin/packs/{pack}/data?kind=K&date=YYYY-MM-DD`, token scope `packs:admin`, up to `drishti.loads.upload-max-mb`), writes it
under its business date (or the day you choose, for a snapshot kind: `ingest: {snapshot: true}`), checks every row against the pack's Sutras
(types with no Sutra, fields no Sutra shows), and then announces the load exactly as above, so the refresh, verify, quality, alerts, smoke and notices
run and the pages built from that kind (a `derived` connector's pages per value) are rebuilt.

### 4. The API reference

All paths are under `/api/v1`. Every call needs the caller from the bearer token (or `X-Drishti-User` when sign-in is off).

#### 4.1 `POST /packs/{pack}/loads`: announce a load

Who: an administrator, or a personal API token with the `loads:write` scope whose user's roles open the kind. Success: `201` for a new
record, `200` with `"duplicate": true` for an announcement seen before. In a Drishti\*net cluster a new `ready` load is passed on once to
every other live member: the answer then carries `forwardedTo` (the members' ids).

Request body (JSON):

| Field | Type | Required | Default | Rules |
|---|---|---|---|---|
| `kind` | string | yes | | a kind the pack owns (`DRS-5012` otherwise); at most 100 characters |
| `businessDate` | string `yyyy-MM-dd` | yes, or `asOf` | | the business date the batch is for; not in the future (in the server's business-date zone); weekends and holidays are accepted as given |
| `asOf` | string `yyyy-MM-dd` | alias | | used when `businessDate` is absent |
| `status` | `ready`, `failed` or `deleted` | no | `ready` | `deleted`: the date was removed from the lake (`lake delete`, [DATA_LAKE_GUIDE.md section 5.8](DATA_LAKE_GUIDE.md#58-delete-business-dates)): the kind's caches are dropped and the engines drop the date; nothing is verified, alerted or captured. Anything else is `DRS-5001` |
| `rows` | integer >= 0 | no | unknown | shown in the notice and the history |
| `rejected` | integer >= 0 | no | unknown | rows your ETL rejected |
| `source` | string | no | none | the job or system name; at most 200 characters |
| `batchId` | string | no | none | part of the idempotency key; letters, digits and `. _ : / # @ -` and spaces, at most 100 characters |
| `note` | string | no | none | for a failed load, why; at most 1,000 characters; shown in the notice |

Response body: the record, plus `summary` and `duplicate`.

| Field | Type | Meaning |
|---|---|---|
| `id` | string | the load's id (use it in `GET /packs/{pack}/loads/{id}`) |
| `pack`, `kind`, `businessDate`, `status`, `rows`, `rejected`, `source`, `batchId`, `note` | | what you sent (absent when you did not send it) |
| `receivedAt` | instant | when the server received it |
| `receivedBy` | string | the user the request was made as |
| `attempt` | integer | 1 for the first outcome announced for the key, 2 for the next different one, ... |
| `reload` | boolean | a `ready` load of this kind and date was already recorded |
| `verified` | string | `verified`, `not-found` or `skipped` |
| `entities` | integer | entities of the kind found on the date (capped at `drishti.loads.verify-limit`; a count at the cap means "or more") |
| `alerts` | integer | alerts fired by the evaluation |
| `notices` | integer | people told |
| `steps` | array | `{name, status, detail, ms}` per step; status is `ok`, `warn`, `failed` or `skipped` (section 7) |
| `durationMs` | integer | how long the steps took |
| `done` | boolean | false only while the steps are still running |
| `summary` | string | the one line used in the notice |
| `duplicate` | boolean | true when this announcement had been seen before and nothing ran again |

**Idempotency rules.** Key = pack + kind + `businessDate` + `batchId` (empty when absent). Same key and same `status`, `rows` and `rejected` as
the newest record of that key: duplicate. Anything else: a new record. Without a `batchId`, send the same body twice and it is a duplicate; send
different `rows` and it is a reload.

**Errors** (problem JSON: `type`, `title`, `status`, `detail` starting with the code, `instance`, `code`):

| Status | Code | When | Example body |
|---|---|---|---|
| 400 | `DRS-5001` | `businessDate`/`asOf` missing, `status` not ready/failed, negative counts, an over-long field, a bad `batchId`, invalid JSON | `{"type":"about:blank","title":"bad request","status":400,"detail":"DRS-5001 businessDate (or asOf) is required, as yyyy-MM-dd","instance":"/api/v1/packs/world-economy/loads","code":"DRS-5001"}` |
| 400 | `DRS-4003` | the date is not `yyyy-MM-dd` or is in the future | `{"type":"about:blank","title":"bad business date","status":400,"detail":"DRS-4003 cannot read business date '05/10/2026' (use yyyy-MM-dd)","instance":"/api/v1/packs/world-economy/loads","code":"DRS-4003"}` |
| 401 | `DRS-5010` | no or an unknown bearer token | `{"title":"unauthenticated","status":401,"code":"DRS-5010","detail":"DRS-5010 missing bearer token"}` |
| 403 | `DRS-5002` | not an administrator and no `loads:write` token; a token without the scope; the token's user may not open the kind | `{"title":"forbidden","status":403,"code":"DRS-5002","detail":"this token lacks the scope loads:write"}` |
| 404 | `DRS-5011` | no loaded pack with that name (also for a pack none of whose kinds the caller may open: the two look the same) | `{"type":"about:blank","title":"load pack not found","status":404,"detail":"DRS-5011 no loaded pack named 'nope'","instance":"/api/v1/packs/nope/loads","code":"DRS-5011"}` |
| 422 | `DRS-5012` | the pack has no such kind | `{"type":"about:blank","title":"load kind unknown","status":422,"detail":"DRS-5012 pack 'world-economy' has no kind 'nope'; its kinds are [economy, macro-indicator, economic-forecast, labour-market, fiscal-position, country-group, region-economy, jurisdiction, party, office-holder, election, region, social-indicator]","instance":"/api/v1/packs/world-economy/loads","code":"DRS-5012"}` |

A `ready` load that was recorded but could not be verified is **not** an error: it is `201` with `"verified": "not-found"` and a `warn`
`verify` step, so your job can decide (the CLI exits 1). For example (the shape; a dated connector with no data for the date).:

```json
{"status":"ready","verified":"not-found","entities":0,"alerts":0,"notices":1,
 "steps":[{"name":"record","status":"ok","detail":"recorded","ms":0},
          {"name":"refresh","status":"ok","detail":"caches dropped: macro-store","ms":2},
          {"name":"verify","status":"warn","detail":"no economy entities found on 2026-10-05; check the connector's root, dates and caches","ms":4},
          {"name":"alerts","status":"skipped","detail":"the data is not readable for 2026-10-05, so no rule was evaluated","ms":0},
          {"name":"smoke","status":"skipped","detail":"not asked for (loads.smoke is 0)","ms":0},
          {"name":"notices","status":"ok","detail":"1 person told","ms":0}],
 "summary":"economy for 2026-10-05 loaded: 213 rows; NOT FOUND in the data"}
```

#### 4.2 Reading

| Method | Path | Who | Answer |
|---|---|---|---|
| `GET` | `/packs/{pack}/loads?kind=&date=&status=&limit=` | an administrator, or a user whose roles open a kind of the pack (only loads of kinds they may open are listed) | `{pack, kinds, loads: [record ...]}`, newest first; `limit` 1-1000, default 100 |
| `GET` | `/packs/{pack}/loads/{id}` | as above | one record; `404 DRS-5011` when there is none |
| `GET` | `/packs/{pack}/loads/expectations` | as above | `{pack, now, origin, config, expectations: [{pack, kind, businessDate, by, zone, deadline, state, loadId, landedAt}]}` |
| `GET` | `/admin/loads/{pack}`, `/admin/loads/{pack}/{id}`, `/admin/loads/{pack}/expectations` | an administrator | the same three, for the console |
| `GET` | `/admin/health` | an administrator | adds `dataLate: [{pack, kind, businessDate, state, by, line}]`; the status is `DEGRADED` while it is not empty |

A token with only the default `read` scope may call every `GET` above (as the user it stands for).

#### 4.3 The expectation settings (administrators; never open to a token)

| Method | Path | Does |
|---|---|---|
| `GET` | `/admin/loads/{pack}/config` | the settings in force: `{pack, origin, config: {notify: {roles, users, email}, smoke, expect: {kind: {by, zone, calendar}}}, kinds}`; `origin` is `pack`, `override` or `default` |
| `PUT` | `/admin/loads/{pack}/config` | saves the whole override (`DRS-5001` with every problem when it is invalid; `DRS-5012` for an unknown kind); audited as `data-load-config-changed` |
| `DELETE` | `/admin/loads/{pack}/config` | removes the override; the pack's own `loads:` section applies again; audited as `data-load-config-reset` |

### 5. The command line reference

`tools/drishti.py` (see [CLI_REFERENCE.md](CLI_REFERENCE.md) for installing it and the connection options `--server`, `--token-file`, `--user`,
`--timeout`, and the `DRISHTI_SERVER` / `DRISHTI_TOKEN` / `DRISHTI_USER` environment). The token is never printed.

#### `data landed`

```
drishti.py data landed --pack P --kind K --date D [--status ready|failed] [--rows N] [--rejected N]
                       [--batch ID] [--source S] [--note TEXT] [--json]
```

| Option | Meaning |
|---|---|
| `--pack P` | the pack that owns the kind (required) |
| `--kind K` | the kind that landed (required) |
| `--date D` | the business date, `yyyy-MM-dd`, or `today` / `yesterday` (this machine's calendar day; use the date itself when your batch date differs) (required) |
| `--status` | `ready` (default) or `failed` |
| `--rows N`, `--rejected N` | counts |
| `--batch ID` | the batch id; makes retries idempotent |
| `--source S` | job or system name |
| `--note TEXT` | a note; for a failed load, why |
| `--json` | print the server's answer as JSON |

Exit codes: `0` recorded (and, for `ready`, verified); `1` a `ready` load is **not verified**, or the server refused it (an `ApiError` line
with the code and a hint); `2` usage (a bad `--date`, a missing option).

#### `data loads`

```
drishti.py data loads --pack P [--kind K] [--date D] [--status ready|failed] [--limit N] [--expectations] [--json]
```

Lists the history (default 30), optionally filtered; `--expectations` also prints what is due and its state; `--json` prints
`{pack, kinds, loads, expectations?}`. Exit `0` unless the call fails.

### 6. Configuration reference

#### 6.1 In the pack (`pack.yaml`)

```yaml
loads:
  notify:
    roles: [data-ops, team-lead]    # everyone with one of these roles who may open the kind is told
    users: [ada]                     # and these users
    email: true                      # also queue an email (needs the collaboration email channel)
  smoke: 3                           # open this many sample entities after each ready load; 0 = off
  expect:                            # per kind, when its load is due each business day
    economy: { by: "19:00", zone: America/New_York, calendar: USNY }
    curve:  { by: "07:30", zone: Europe/London,    calendar: GBLO }
    macro-indicator: { by: "23:59" }          # zone and calendar default to the server's business-date zone and calendar
```

| Key | Type | Default | Meaning |
|---|---|---|---|
| `notify.roles`, `notify.users` | lists of strings | the roles in `drishti.loads.default-notify-roles` (`admin`) when both are empty | who is told. A person is told only while they are enabled and may open the kind |
| `notify.email` | boolean | `false` | also an email per person through the outbox, if they have an address, did not turn the `load` event off (Settings, Notifications) and the email channel is on |
| `smoke` | integer | `0` | sample entities opened after a ready load (at most `drishti.loads.smoke-max`, 20) |
| `expect.<kind>.by` | `HH:mm` | | the local time of day the load is due |
| `expect.<kind>.zone` | time zone id | the server's business-date zone | the zone of `by` |
| `expect.<kind>.calendar` | calendar spec | the server's calendar | the business-day calendar (`USNY`, `GBLO`, `USNY+GBLO`, ...): no expectation is made for a day that is not a business day |

#### 6.2 The administrator's override

Admin → Packs → *Data loads* → **Expectations settings** (or `PUT /admin/loads/{pack}/config`) writes `<drishti.loads.dir>/config/<pack>.yaml`
(by default `./data/loads/config/<pack>.yaml`). The pack's own files are never touched, so redeploying the pack keeps the override. The
override replaces the pack's sections **whole**: a saved `expect` replaces the pack's `expect`, a saved `notify` replaces its `notify`. A section
the override leaves out stays as the pack has it. **Reset** deletes the file.

```yaml
# <loads dir>/config/my-pack.yaml
notify:
  roles: [data-ops]
  users: []
  email: true
smoke: 2
expect:
  economy: {by: '19:00', zone: America/New_York, calendar: USNY}
  curve: {by: '07:30', zone: Europe/London, calendar: GBLO}
```

#### 6.3 Server settings (`drishti.loads.*`)

Also listed in [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiloads--data-loads-a-batch-landed).

Every setting of this part, with its type, default, environment variable, meaning and whether a change needs a restart, is in the one configuration document: [CONFIGURATION.md, `drishti.loads`](../admin/CONFIGURATION.md#drishtiloads) (also at Help → Configuration in the console).

### 7. What happens, step by step

#### On `ready`

| Step | What it does | Result and how it shows |
|---|---|---|
| `record` | writes the announcement to the history (once per key) | always `ok`; the detail says `recorded`, `recorded as attempt N` or `recorded as a reload of an earlier ready load` |
| `refresh` | calls `purgeCaches()` on every connector that serves the kind, and drops the engine's layout caches: the same machinery as Admin → Caches, scoped to the kind. A connector refreshed less than `drishti.loads.refresh-window` (5 s) ago, or being refreshed, is not purged again: the signal joins one more refresh at the end of the window, and the connector only looks for its newest table version now, so the steps below still see the new data. A backfill of 60 dates refreshes each connector once or twice, not 60 times | `ok` with the connectors named (`caches dropped: …`, and `merged with a refresh moments ago: … (their caches are dropped once more in N s)`); `failed` with the error if a purge threw |
| `verify` | lists the kind's entities on the business date through the router and counts them | `ok` with the count; `warn` when none were found (`verified` becomes `not-found`) or when some sources could not answer (they are named); `failed` if the read threw |
| `quality` | queues the data quality checks of the kind and date ([DATA_QUALITY.md](DATA_QUALITY.md), section 3); they run after the call returns | `ok` with what was queued; `skipped` when the data is not readable or no rules run for the kind; `failed` with the error. Present only when the data quality capability is in the server |
| `alerts` | evaluates every enabled alert rule whose entity is of this kind against the entity **on that business date**, for every user, each as that user may see the data (field masks apply). A rule's remembered state is cleared first, so a condition that holds on the date fires once | `ok`: `N alerts fired`; `skipped` when the data is not readable for the date |
| `smoke` | opens the first N entities of the verify listing as views on that date (N = the pack's `smoke`) | `ok`: `opened 2 of 2 sample entities`; `failed` names the first failures; `skipped` when `smoke` is 0 |
| `late` | clears the late-data flag of this kind and date, if there was one | present only when a flag was cleared |
| `notices` | one inbox row and a bell each for the people the pack names, and an email when `notify.email` is on | `ok`: `N people told`; `skipped`: nobody with those roles may open the kind |

After the steps, the **BI layers** that read the kind are brought up to date for the business date. A table whose stored partition for
the date was built from the data its connector holds now (the connector can say its data version: Delta, Iceberg and the others with
`dataVersion`) is left alone, so a signal that repeats a load changes nothing. Otherwise the date's partition is invalidated (its metadata
removed; a build writes a new file and a page reading the old one finishes on it) and, when a page has read that date, rebuilt in the
background (a date nobody has read is built when a page asks for it, not by every signal of a backfill): one rebuild
running per table and at most one waiting per date, two tables' rebuilds at once in the whole server, and a waiting one runs only if the
data changed since the one before it. A partition is built by one build at a time (on demand by a page, in the background, or as a
table's latest), and an invalidation never deletes a build's files. A dataset that refreshes `after-load` gets one refresh running and one
waiting with every signalled date, each date once, and skips a date whose layers hold the data held now. So a burst of thousands of
signals for the same data reads each date at most once more and the server settles when the burst ends.

The notice text is the `summary`: `economy for 2026-10-06 loaded: 213 rows, 2 rejected; 3 alerts fired` (a reload says `reloaded`; a
not-found says `; NOT FOUND in the data`). A notice holds only counts and names, never a data value, and a reader sees it only while their
roles open the kind. Opening it goes to the Data loads page for administrators.

#### On `failed`

`record` (always), `late` (skipped: a failed load does not clear a late flag) and `notices` (`economy load for 2026-10-05 FAILED: copy stopped: disk
full`). Nothing is refreshed, verified or evaluated: the data is not there. The date shows **failed** in the expectations until a `ready` arrives.

Every announcement is also written to the audit log (`data-load-ready` or `data-load-failed`, with the kind, date, batch, the verified state,
alerts and people told); a token write is audited as `token-write` as well.

### 8. Expectations and late data

Every `check-interval` the scheduler looks, for each expected kind, at **today** (when it is a business day of the kind's calendar, in the
kind's zone) and at the previous `lookback-days` business days:

| State | Meaning |
|---|---|
| `pending` | today, and the deadline has not passed |
| `on-time` | a `ready` load arrived by the deadline |
| `landed-late` | a `ready` load arrived, after the deadline |
| `late` | today, the deadline has passed, nothing `ready` yet |
| `missing` | an earlier business day in the window, nothing `ready` ever landed |
| `failed` | the newest announcement for the date says `failed` |

`late` and `missing` are flagged **once**: a `load-late` notice to the people the pack names (`economy for 2026-10-06 is LATE: expected by 19:00
America/New_York`) and a line on Admin → Health that makes the overall status `DEGRADED`. The flag is persisted, so a restart does not tell
again, and it clears when a `ready` load lands (or the date leaves the window). Holidays and weekends of the kind's calendar have no expectation.
The check uses the server's clock in the kind's own zone.

![The expectations of a pack and their state](img/loads/02-expectations.jpg)

![Admin → Health lists the data that is late](img/loads/05-health-late.jpg)

### 9. The Data loads page

> **Where to find it.** Admin menu → **Data loads** (`/admin/loads`) shows every loaded pack at a glance: today's
> expectations (on time, late, missing) and its latest loads, with a banner when something needs attention. **Open** on
> a pack (or the **Data loads** button on its row in Admin → Packs) goes to that pack's page with the full history,
> each load's steps and the expectation settings.

Admin → Packs → **Data loads** on a loaded pack's row (`/admin/packs/{pack}/loads`; administrators only).

![The Data loads page: expectations with their state, and the history](img/loads/01-data-loads-history.jpg)

* **Expectations** lists each expected kind for today and the look-back days with its deadline, state (`on-time`, `landed-late`, `late`,
  `missing`, `pending`, `failed`; every state has its word, colour is only a hint) and when it landed.
* **History** lists the loads, newest first: received (and by whom), kind and date, status (`reload`, `attempt N` badges), rows and rejected,
  source and batch, verified (and the count), alerts fired, people told, and the steps. Filters (kind, status, date) are a plain form that works
  without scripts; the tables also sort, filter and page.
* **Steps** opens a load's results, each with its own status and time.

![One load's step results](img/loads/03-load-steps.jpg)

* **Expectations settings** edits the override (roles, users, email, smoke, one row per expected kind) and can reset it to the pack's own.
* **Announce a load** tells Drishti a batch landed when no ETL can (a load re-run by hand, a test): kind (the pack's), business
  date, status, and optionally rows, batch id and note. It makes the same `POST /api/v1/packs/{pack}/loads` an ETL makes, as you, with
  `source: console`, and is audited as `load-announced` besides the load's own record. From a terminal the same is
  `drishti.py data landed --pack P --kind K --date D`.

![The expectations settings](img/loads/04-settings.jpg)

Keyboard: `/` focuses the kind filter, `e` opens the settings, `Esc` closes the dialog; every control is reachable by Tab and has a label.
Phone width: the page fits without sideways scrolling (the tables scroll inside their own frame) and controls are touch sized. It follows the
light, dark and high-contrast themes.

![The page at phone width](img/loads/06-phone.jpg)

### 10. Permissions

| Caller | May announce a load | May read loads | May change the expectation settings |
|---|---|---|---|
| administrator (session or token) | yes (a token needs `loads:write`) | yes | yes (never with a token) |
| personal API token with `loads:write` | yes, **only for packs whose kinds the token's user's roles open**, and only for kinds they may open | yes | no |
| personal API token with the default `read` scope | no (`403`: *this token lacks the scope loads:write*) | the loads of kinds its user may open | no |
| any other user | no | the loads of kinds they may open | no |

A scope is a door, not a right: the call is checked against the roles the token's user holds **now**. Every announcement by a token is audited
(`token-write`, with the token's id, never its secret) and so is each refusal (`token-denied`).

**An ETL job's least-privilege token.** Make a role that opens only what the job loads, a user that holds it, and a token with only
`loads:write`, which must expire (`drishti.security.token-write-max-days`, 90 by default):

```
# 1. a role that opens only the kinds the job loads
curl -X PUT $S/api/v1/admin/role-definitions/etl-loads -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
     -d '{"description":"ETL: announces loads","kinds":["economy","macro-indicator"]}'
# 2. a user that holds it (a service account; no human uses its password)
curl -X POST $S/api/v1/admin/users -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
     -d '{"username":"etl-loads","roles":["etl-loads"],"password":"a-long-random-password"}'
# 3. sign in as that user (or use My account -> API tokens) and create the token with only the load scope
curl -X POST $S/api/v1/me/tokens -H "Authorization: Bearer $ETL_SESSION" -H 'Content-Type: application/json' \
     -d '{"name":"nightly-etl","days":90,"scopes":["loads:write"]}'
# -> {"secret":"drk_...", ...}   shown once: put it in your scheduler's secret store, as DRISHTI_TOKEN
```

The same token announces `economy` (contract) and `macro-indicator` (contract) and nothing else: a call for another kind is `403`, for a pack it cannot reach `404 DRS-5011`,
and it cannot change expectations, users, tokens or packs.

### 11. Recipes

All of them end the same way: **after the data is committed**, one call. Put it in the job's success path, never before the copy finishes.

#### 11.1 curl

```bash
curl -fsS -X POST "$DRISHTI/api/v1/packs/my-pack/loads" \
  -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"kind\":\"economy\",\"businessDate\":\"$BIZ_DATE\",\"rows\":$ROWS,\"rejected\":$REJECTED,\"source\":\"eod-copy\",\"batchId\":\"$RUN_ID\"}"
```

`-f` makes a refusal a non-zero exit; a retry with the same `RUN_ID` is a no-op.

#### 11.2 Python (`requests`)

```python
import os, requests

def announce(pack, kind, date, rows=None, rejected=None, batch=None, status="ready", note=None):
    body = {"kind": kind, "businessDate": date, "status": status}
    body.update({k: v for k, v in (("rows", rows), ("rejected", rejected), ("batchId", batch), ("note", note)) if v is not None})
    r = requests.post(f"{os.environ['DRISHTI']}/api/v1/packs/{pack}/loads", json=body, timeout=60,
                      headers={"Authorization": f"Bearer {os.environ['DRISHTI_TOKEN']}"})
    r.raise_for_status()                       # 4xx: the body has the DRS code and what to fix
    load = r.json()
    if status == "ready" and load["verified"] != "verified":
        raise RuntimeError(f"landed but not readable: {load['summary']}")
    return load
```

#### 11.3 Airflow

The announcement is the last task of the DAG; `trigger_rule` makes the failure announcement run when the load fails.

```python
from airflow.decorators import dag, task
from airflow.utils.trigger_rule import TriggerRule
import pendulum

@dag(schedule="0 18 * * 1-5", start_date=pendulum.datetime(2026, 1, 1, tz="America/New_York"), catchup=False)
def eod_economy():
    @task
    def load_economy(ds=None):
        ...                                     # your copy / COPY INTO / spark job; return the counts
        return {"rows": 48213, "rejected": 12}

    @task
    def announce_landed(counts, ds=None, run_id=None):
        from drishti_loads import announce        # the helper of 11.2
        announce("my-pack", "economy", ds, counts["rows"], counts["rejected"], batch=run_id, source="airflow:eod_economy")

    @task(trigger_rule=TriggerRule.ONE_FAILED)
    def announce_failed(ds=None, run_id=None):
        from drishti_loads import announce
        announce("my-pack", "economy", ds, batch=run_id, status="failed", note="eod_economy failed; see Airflow", source="airflow:eod_economy")

    c = load_economy()
    announce_landed(c)
    c >> announce_failed()

eod_economy()
```

Or, with the CLI on the worker: `BashOperator(bash_command="python /opt/drishti/tools/drishti.py data landed --pack my-pack --kind economy --date {{ ds }} --batch {{ run_id }}")`
(`DRISHTI_SERVER` and `DRISHTI_TOKEN` come from the worker's environment or an Airflow connection; the task fails when the data is not verified).

#### 11.4 cron or a shell script after a copy

```bash
#!/bin/bash
set -euo pipefail
DATE=$(date +%F)
rsync -a --delete "/exports/economy/$DATE/" "/mnt/lake/economy/date=$DATE/"        # your copy
ROWS=$(cat "/exports/economy/$DATE/_rows")
if python /opt/drishti/tools/drishti.py data landed --pack my-pack --kind economy --date "$DATE" --rows "$ROWS" \
      --batch "eod-$DATE" --source "cron:$(hostname)"; then
  :                                                                              # landed, verified, people told
else
  echo "landed but not verified (exit $?): check the connector's root and dates" >&2
fi
# in a trap on error:  drishti.py data landed ... --status failed --note "copy failed on $(hostname)"
```

```
15 18 * * 1-5  DRISHTI_SERVER=https://drishti.example.com DRISHTI_TOKEN=$(cat /etc/drishti/etl.token) /opt/etl/eod_economy.sh
```

#### 11.5 DishtaYantra

DishtaYantra (the author's pipeline engine, a separate project) is the natural ETL for an EOD batch (its
`docs/BATCH_FILE_PROCESSING.md` and `docs/HEADLESS_AND_ORCHESTRATION.md`). The extension point is **the end of the batch**, after its sinks
have committed; two ways to use it, neither changing DishtaYantra:

**(a) A headless batch job plus a final step (recommended).** `python -m core.dag.headless_runner --job eod_job.json --summary out/summary.json`
runs the DAGs to completion, drains every publisher and the write-ahead log, writes the summary (per DAG: `completed_by`, `published`,
`drained`, ...) and exits `0` on success and `1` when incomplete or on error. The scheduler (or the job's wrapper) then makes the one call:

```bash
python -m core.dag.headless_runner --job eod_job.json --summary out/summary.json
status=$?
ROWS=$(python - <<'EOF'
import json; s = json.load(open("out/summary.json"))
dags = s.get("dags", s)                       # check the shape of your summary file once
print(sum(int(d.get("published", 0)) for d in (dags.values() if isinstance(dags, dict) else dags)))
EOF
)
if [ $status -eq 0 ]; then
  python /opt/drishti/tools/drishti.py data landed --pack my-pack --kind economy --date "$BIZ_DATE" --rows "$ROWS" --batch "$JOB_ID" --source dishtayantra
else
  python /opt/drishti/tools/drishti.py data landed --pack my-pack --kind economy --date "$BIZ_DATE" --status failed --batch "$JOB_ID" --note "headless job exited $status"
fi
```

**(b) A final `delegate://` sink as a hook.** A DishtaYantra publisher can be your own class
(`delegate_module`, `delegate_class`, `delegate_config`; the contract is a constructor taking `name` and `config`, and `publish(data)`; see its
`docs/TUTORIAL_delegate_connectors.md`). Give the DAG a last node that emits one *batch complete* marker record **after** the real sink has
committed, and route only that marker to this class:

```python
# drishti_landed_sink.py  (ordinary Python; imports nothing from DishtaYantra)
import json, urllib.request

class DrishtiLandedSink:
    def __init__(self, name, config):
        self.url = config["drishti"].rstrip("/") + f"/api/v1/packs/{config['pack']}/loads"
        self.token = config["token"]
        self.kind = config["kind"]

    def publish(self, data):                         # one marker record: {"businessDate": "...", "rows": N, "rejected": N, "batchId": "..."}
        body = {"kind": self.kind, "businessDate": data["businessDate"], "rows": data.get("rows"), "rejected": data.get("rejected"),
                "batchId": data.get("batchId"), "source": "dishtayantra"}
        req = urllib.request.Request(self.url, data=json.dumps({k: v for k, v in body.items() if v is not None}).encode(), method="POST",
                                     headers={"Content-Type": "application/json", "Authorization": "Bearer " + self.token})
        with urllib.request.urlopen(req, timeout=60) as r:       # raise, do not swallow: a refused announcement must be seen
            r.read()
```

Because the call is idempotent per batch id, DishtaYantra's replays and retries cannot announce a batch twice.

### 12. Troubleshooting

| You see | Cause | What to do |
|---|---|---|
| `403 ... this token lacks the scope loads:write` | the token was made with the default `read` scope | make a token with `scopes: ["loads:write"]` (My account → API tokens, tick *loads:write*) |
| `403 ... may not open economy data` | the token's user has no role that opens the kind | give the service user a role that opens it (section 10) |
| `403 ... only an administrator, or a personal API token with the loads:write scope` | a session of a non-administrator | use a token, or an administrator |
| `404 DRS-5011 no loaded pack named ...` | wrong pack name, the pack is not loaded or switched off, or the caller can open none of its kinds | `GET /api/v1/packs` for the names; Admin → Packs |
| `422 DRS-5012 pack ... has no kind ...` | a typo, or the kind belongs to another pack | the message lists the pack's kinds |
| `400 DRS-4003 ... is in the future` | the business date is after today in the server's zone | send the date the data is *for* |
| `"verified": "not-found"` / CLI exit 1 | the connector cannot read that date: wrong root, the date folder or partition is not written yet, a stale cache on another server | check Admin → Connectors → the connector → Test connection (or `drishti.py connector test NAME`); on a multi-server setup announce on every server (section 13) |
| `refresh ... no connector serves economy` | the kind is served by no connector of this server | the connector that serves the kind is not configured on this server: Admin → Packs → Data source marks it *not configured* (the kind answers `DRS-1011`); create its file in Admin → Connectors |
| `alerts ... skipped` | the data is not readable for the date (see `verify`) | fix verify first |
| `notices ... no one to tell` | nobody with the named roles may open the kind, or the roles/users are misspelt | Expectations settings; the roles must exist and open the kind |
| a load is `late` although it landed | the load was announced for another business date, another kind, or `failed` was announced last | History: the dates and the newest status per kind and date |
| `data late` stays on Health | nothing `ready` landed for that date, or the date is still inside the look-back window | announce the load; or let it leave the window (`lookback-days`) |
| no email arrives | `notify.email` is off, the email channel is off, the person has no address, turned the `load` event off, or hit the hourly cap | Admin → Collaboration (outbox, dead letters); the person's Settings → Notifications |
| the settings page says *settings from the defaults* | no `loads:` section in the pack and no override | add one in the pack, or save the settings |

### 13. FAQ

**Why does Drishti not ingest the data itself?** Because it is the other half of a system you already have. Your ETL knows when a batch is
complete and correct; Drishti knows who needs to hear about it and what the data means. Keeping them separate means a Drishti restart can
never lose a load, and your ETL can change engine without touching Drishti. `data ingest`, `--watch` and `pack make` are for staging, small
setups and proofs of concept.

**Can I announce the same batch again?** Yes: the same pack, kind, date and batch id with the same outcome is a no-op (`duplicate: true`).
Use that for retries. To *replace* a batch, announce it again with a new batch id (or different counts): it is recorded as a reload and the
steps run again.

**How do I backfill many dates?** One call per kind and date, oldest first, from a loop. A backfill is a load like any other, so each date
refreshes caches, verifies and evaluates alerts, and tells the people the pack names: expect one notice per date (pass `--note backfill`
so the history says why). To keep a large backfill quiet, set `notify.users` to a service user for its duration in the Expectations settings, and
reset it afterwards.

**What about holidays and weekends?** An expectation is only made for a business day of the kind's calendar (`calendar`, e.g. `USNY` or
`GBLO`), so a public holiday is never "late". A load you announce for a weekend or holiday date is accepted as given.

**Several kinds land together.** Announce each kind: the history, expectations and notices are per kind.

**Several Drishti servers read the same lake.** Each server caches on its own. In a Drishti\*net cluster, announce on any one
member: a `ready` load is passed on once to every other live member (signed, as you; the answer lists them in `forwardedTo`), each runs
its own refresh, and a member that received it from a peer never passes it on again (decision PO-5). A member that does not answer is
named in the server's log: announce on it by hand. Without a cluster, announce on each server (the call is cheap and idempotent).

**Does the signal change any data?** No. It drops caches, reads, evaluates and notifies. The alert evaluation does store the alerts it fires,
in the owners' alert history, as it would when the data ticked.

**What if the announcement call itself fails?** Your job should retry with the same batch id and, if it still fails, alert you: the data is
there, Drishti simply has not been told. Until it is, expectations will (rightly) flag the load as late.

## 2. Data formats: JSON Lines is the standard

The loaders you run every day (your own files, the public feeds, the news) are one family under `tools/loaders/`, each with a README for the daily routine on Windows and Linux: [tools/loaders/README.md](../../tools/loaders/README.md).

**JSON Lines (JSONL) is Drishti's data format**: one JSON object per line, UTF-8, in a `.jsonl` file (`.jsonl.gz` where
the repository gzips large files). Every generator writes it, every loader reads it, and every export and download offers it. This
page says what that means for data coming in, data going out, and the files Drishti keeps.

### 2.1 The rule

- **One JSON object per line.** No array around the lines, no commas between them, no blank lines needed (a blank line is skipped).
  A document may be as deep as it likes, as long as it stays on its line.
- **UTF-8**, with or without gzip (`.jsonl.gz`).
- **Generating and loading are separate steps.** A generator writes JSONL; a loader puts it into a store. `tools/packgen/world/make.py`
  is the model: it writes the world-economy pack's `samples/<kind>.jsonl`, then `lake build` loads files named `<table>.<date>.jsonl.gz` (the load rules' name), each under its name's date. Running a loader never rewrites a pack's samples,
  its Sutra tests or the sample feed.

### 2.2 The row forms

| Form | One line is | Written by | Read by |
|---|---|---|---|
| **Document** | one entity, as its source holds it: `{"ECONOMY_ID": "ECON-ABW", "NAME": "Aruba", "GROWTH_PATH": [...], ...}` | the pack generators (`tools/packgen/world/make.py`), every pack's `samples/<kind>.jsonl` | `lake build`, `lake demo-all`, `ingest_jsonl.py`, the file connector, the demo connector |
| **Loader row** | `{"domain", "kind", "id", "date", "doc", "columns"}`: a document (`doc`, as JSON text) of a kind on a business date, with the fields its pack promotes; kept as it is, but stored under the business date of its file by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)), never its own `date` (a row whose `date` differs is counted) | tars of `<kind>/<YYYY-MM-DD>/rows.jsonl` folders | the Java loaders (PostgreSQL, Cassandra, Iceberg, DuckDB, Redis, MongoDB, Aerospike, the file connector's `JsonlLoader`) |
| **Lake row** | `{"domain", "kind", "table", "id", "date", "doc"}`: the same, naming the Delta table (`economy`); kept as it is, but stored under the business date of its file by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)), never its own `date` (a row whose `date` differs is counted) | `samplegen/lake.py`: tars of `<table>/<YYYY-MM-DD>/rows.jsonl` | `tools/samplegen/load_rows.py` |
| **Sutra test case** | `{"case": "<name>", "document": {...}}` | every generator of Sutra tests (`tests/<sutra>/cases.jsonl`, beside `expect.yaml`) | `sutra test` |
| **Catalogue entry** | `{"kind", "id", "title", "subtitle"}` | every pack generator (`samples/catalog.jsonl`) | the demo connector, the pack tools |
| **Staged lake row** | `{"id", "doc", "columns"}` | `lake build`'s staging (`<lake>/_drishti-lake/staging`), the official results' publishers | Drishti's Java lake writer (`LakeWriter`) |
| **Seal** | `{"key", "count", "hash"}` | the collaboration file store (`<collab dir>/seals.jsonl`) | the same store |

A **restatement** is a second file of lake rows (`<name>-restated.tar`): its rows replace the rows of the same id on their date, as a
second commit, so *known at* shows the correction.

Where the generators put their output:

| Generator | Output |
|---|---|
| `tools/packgen/world/make.py` | `modules/external_data/packs/world-economy/samples/<kind>.jsonl` |
| `tools/realdata/normalise.py` | `tools/realdata/dataset/*.jsonl` (a country, group, series or Factbook profile a line) and the `meta.json` manifest |

### 2.3 Reading: JSONL first, JSON still, CSV deprecated

The readers keep what they accept: the file connector reads `<kind>.jsonl` (dated `<yyyy-MM-dd>/<kind>.jsonl`) and one file per
entity (`<kind>/<id>.json`); `lake build`, `lake demo-all`, `data ingest` and the Java loaders read JSON Lines and JSON arrays
(gzipped or not), and `lake build`, `lake demo-all`, `load_rows.py`, `convert` and the parallel lake loader read them inside a
`.zip`, `.tar.gz`, `.tgz` or `.tar` archive too ([section 2.7](#27-archives-zip-and-tarballs)); the demo connector reads
`samples/<kind>.jsonl` and the older `samples/<kind>/<id>.json`.

**CSV is not read by any connector**; JSON Lines is the data standard.

**`drishti.py convert FILE [--out X.jsonl]`** turns CSV, a JSON array (or one object) or a folder of per-entity `.json` files into
JSON Lines ([CLI_REFERENCE.md](CLI_REFERENCE.md#convert-csv-a-json-array-or-a-folder-of-json-files-into-json-lines)):

```bash
python3 tools/drishti.py convert economies.csv                 # economies.jsonl, a line per row
python3 tools/drishti.py convert indicators.csv --rows-document --out indicators.jsonl
python3 tools/drishti.py convert data/feeds/regions             # regions.jsonl, the file name as "id"
```

### 2.4 Going out: JSON Lines beside every export

Every export and download offers JSON Lines beside the formats it already has: **CSV, Excel, PDF and PNG all stay**, and CSV downloads
are a normal option (the deprecation is for data coming in). A JSONL download is **one row a line, keyed by the same column names
as the CSV's header**, values typed (numbers stay numbers, an empty cell is `null`), with no byte-order mark and no spreadsheet escaping.

| Where | JSON Lines |
|---|---|
| Server API | `GET /api/v1/search/jsonl`; `POST /api/v1/bi/sql` `format: jsonl`; `GET /bi/runs/{id}/result?format=jsonl`, `POST /bi/runs/{id}/export {format: jsonl}`; `POST /api/v1/export/jsonl` (reports, visuals, views); statements `format: jsonl`; subscriptions `format: jsonl` (attached); scheduled reports `format: jsonl` (a webhook gets `application/jsonl`, a folder a `.jsonl` file). The media type is `application/jsonl`; a cluster forwards `/search/jsonl` as it does `/search/csv` |
| Console | the **E** export of a table's chart, Pivot, BI runs, a BI report's Export bar, the statement editor, a view's Export menu, a panel's **{}** icon, the history page's **E** menu, search and form results, the Subscribe form's *Send as* and the scheduled report's *Format*; routes `/export/search.jsonl`, `/export/grid.jsonl`, `/export/compare/...jsonl`, `/export/<kind>/<id>/<panel>.jsonl`, `/export/history/...jsonl`, `/dist/bi/<id>.jsonl`, `/dist/view/<kind>/<id>.jsonl` |
| Command line | `drishti.py history ... --jsonl`, `bi runs result --format jsonl`, `bi runs export --format jsonl`, `bi sql --format jsonl`, `bi statement file --format jsonl` |

The compliance export's files are `.jsonl`.

A single record or capture stays one JSON document.

### 2.5 What stays as it is, and the guard

Not data, so not JSONL, and they stay as they are: manifests (`testdata.yaml`, `MANIFEST.json`, `meta.json`), application state files,
map GeoJSON, run reports, and storage internals (Delta and Iceberg Parquet, the BI store, the hot files, Arrow between the server
and Python). `tools/iceberg/fixtures.py` writes real Iceberg tables on purpose: it tests the Iceberg reader itself. Human-facing
files stay too: the pack translation sheet (`pack i18n export`, CSV), and every CSV, Excel, PDF and PNG download.

The drill guards the rule: `tools/test_generators_write_jsonl.py` runs the cheap generators into a temporary folder and checks every
data file they write is JSON Lines, and reads the source of every generator for a Delta, Parquet or CSV writer or a `.json`, `.csv`,
`.tsv`, `.parquet` or `.ndjson` data file; its allow-list holds the non-data names above (`MANIFEST.json`, `meta.json`,
`cache-index.json`, `trackers.json`, `expect.yaml` …) and the loaders. `tools/test_exports_offer_jsonl.py` checks that every export
entry point (server, console route, UI menu, command line) offers JSON Lines.

### 2.6 Arrow to the browser, where it pays

JSON Lines is the data standard (above); **Apache Arrow** is the in-memory and wire format where it pays:
it reaches the browser too, for the answers it was measured to win on, and nowhere else.

**Where Arrow is used.**

| Path | Arrow | State |
|---|---|---|
| Java to the Python compute workers | Arrow IPC files, memory-mapped | built ([NOTEBOOK_AND_PYTHON.md](rupaka/NOTEBOOK_AND_PYTHON.md)) |
| BI answers to the console's Python, Explore and Perspective-era clients | `?format=arrow` on `POST /bi/reports/{id}/query` and `POST /bi/mq`: the raw rows | built |
| **Any JSON answer of the two endpoints below, to any client that asks** | `Accept: application/vnd.apache.arrow.stream`: the JSON answer itself, its table as the record batch, the rest in the schema's metadata | built |
| **Any program: Python, Java, JDBC tools, any Arrow Flight client** | Arrow Flight on its own port: kinds, models, pivot views, the in-memory lake, streams ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)) | built |

**Where it deliberately is not.** **The lake** stays Parquet (Delta or Iceberg), Arrow's partner on disk. **Shard partials** between servers stay
raw vectors of doubles. **Entity pages and small answers** stay JSON. And the measurements below kept two browser payloads on JSON: **the BI grid**
and **the search page**.

**Compression.** It is HTTP's, never inside the Arrow stream: the server compresses JSON and Arrow answers, and the console gzips its dynamic
answers, Arrow included, for a caller that accepts it (`console.compress.dynamic`, [CONFIGURATION.md](../admin/CONFIGURATION.md)).

**How it works.** The server's `ArrowAnswers` writes the stream from a JSON answer with the official Apache Arrow Java library
(`ArrowIpcWriter`, the same library as the compute workers' exchange and Arrow Flight):

- the answer's table is the record batch: `rows` named by `columns` (`{"shape": "rows"}`), or a list of objects (`{"shape": "records"}`,
  with `absent` naming the keys some objects leave out, so the rebuilt object leaves them out too);
- everything else in the answer (`columns`, `meta`, `totals`, notes...) is JSON in the schema's metadata,
  `drishti.answer`; `drishti.table` says where the table goes back;
- cells are text, 64-bit integers, doubles or booleans, with nulls; text that repeats (at most half as many distinct values as cells,
  16 cells or more: regions, currencies, dates) is a **dictionary** column, each value once and 4-byte indices;
- an answer holding anything else (an object or a list in a cell, a column mixing text and numbers, a NaN, a key both null and left out)
  is sent as JSON, with `200`: the caller reads the `Content-Type`.

**The stream on the wire.** One writer makes every Arrow answer of the server: schema (with the metadata above), the dictionaries once,
then **record batches of at most 65,536 rows** (fewer when rows are wide: a batch aims at 16 MiB), then the end of stream. It writes to the
response as it goes: the answer is chunked (no `Content-Length`), and the server holds one batch of off-heap buffers at a time, whatever the
row count (reused and zeroed from batch to batch, given back when the answer ends or the caller goes away). One answer may hold at most
64 MiB and all answers being sent together 256 MiB: an answer that would not fit is refused before its first byte (`503`, busy, in words), and
a caller that takes more than 10 minutes to read one is cut off. An answer that fails after its first byte is **broken off**: the connection
is closed without the end-of-stream marker, so the reader sees an error, never a valid table with fewer rows. A table of 200,000 rows
is four batches; every Arrow reader (Arrow JS, pyarrow, Arrow Java, DuckDB) reads them as one table. Besides the cell types above, a column
may be a **fixed-size list of doubles** (a vector a row, such as a P&L path). Values are delivered, never changed: a VaR contribution or a
scenario matrix answer is bit for bit the figure the server computed, in Arrow as in JSON.

**Rights and masks come first.** The writer is given only the rows and columns the person may see, after entitlements, row rules, masks
and mnemonic switches: the visible cells are copied into fresh buffers, a dictionary holds the values of this answer only, and a null or
masked cell has zeroed bytes, so a hidden value never travels inside the stream. On a cluster, an answer forwarded to the node that runs the
work comes back byte for byte, with its own `Content-Type` and `Content-Encoding`; the node is asked with the caller's own `Accept`.

The console passes the server's Arrow through unchanged and writes no Arrow of its own: when the server answers JSON (an answer given in
time by a BI run, a table Arrow is not written with) the browser gets that JSON, which `Drishti.fetchTable` reads as well. A Python
program reads Drishti's data through Arrow Flight ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)). In the browser, **`Drishti.fetchTable(url, opts)`** (`/static/js/drishti_table.js`) asks with
`Accept: application/vnd.apache.arrow.stream, application/json;q=0.9` when the page loaded Arrow JS and `application/json` otherwise,
and returns one column-oriented table whichever format came back: `names`, `length`, `column(name)` (a `Float64Array` for numbers, NaN
for a null; an array for text), `value(name, i)` (the cell as JSON has it), `answer()` (the whole JSON answer, equal cell for cell). Types:
a 64-bit integer becomes a Number when every value of its column is within 2^53 and text past it (JSON would round it); a decimal becomes
exact text; a date `YYYY-MM-DD`; a timestamp ISO text, with `Z` when the column has a time zone and without when it has none. `?tables=json`
in a page's address makes it ask JSON, to compare or to rule Arrow out of a problem. Arrow JS is **Apache Arrow JS 21.2.0**, vendored
(`/static/vendor/apache-arrow/21.2.0/`, 192,519 bytes, 51,442 gzip; [VENDOR.md](../../drishti-console/web/static/vendor/VENDOR.md)),
loaded only by a page that asks for Arrow; nothing comes from a CDN.

**Measured** (2026-10-30; one machine, Chromium through Playwright, a scratch server and console on free ports; bytes as the console sends
them then (uncompressed) and gzip -6 of the same; parse is the median of 7 in the page: `JSON.parse` against reading
the stream and rebuilding the answer; click-to-painted the median of 5 after a warm one, from the click to every row in the page):

| Payload | Rows | JSON bytes (gzip) | Arrow bytes (gzip) | Parse JSON / Arrow | Click-to-painted JSON / Arrow | Kept |
|---|---:|---:|---:|---:|---:|---|
| BI grid, a table visual, 5,000 rows × 9 columns | 5,000 | 536,160 (122,953) | 344,280 (112,656), −36% (−8%) | 1.0 / 2.1 ms | 874 / 1,324 ms | JSON |
| BI grid, 50,000 rows × 9 columns (json-max-rows raised for the test) | 50,000 | 5,355,611 (1,216,777) | 3,394,184 (1,048,434), −37% (−14%) | 9.5 / 12.7 ms | 5,981 / 5,559 ms | JSON |
| Search, `ECON limit 1000` (the most one search returns): the page as HTML, and its rows as JSON and as Arrow | 1,000 | HTML page 680,347 (66,836); rows as JSON 124,174 (21,152) | 73,752 (18,312) | | page 542 ms | HTML |

What the numbers say. **The BI grid** is wide text (ids, names, regions, currencies, dates) and V8's `JSON.parse`
is very fast: with dictionaries Arrow is 36% smaller raw but only 8 to 14% gzip, parses slower, and the page (a run's answer converted on
the console, Arrow JS loaded) painted no sooner, slower at 5,000 rows; the paint of tens of thousands of rows is the DOM's, whatever the
format. It stays JSON; BI's `Accept` answer stays
for API clients that read Arrow. **Search** draws its results on the server as HTML (at most 1,000 rows a search): no table reaches the
browser as data, so there is nothing for Arrow to carry. The measurement says where the weight is: the 1,000-row page is 680 KB of HTML,
while its rows would be 124 KB as JSON and 74 KB as Arrow (gzip 21 and 18 KB). The saving is in drawing the table in the browser, not in
the format; that belongs with the client-side renderer, where Arrow can carry the rows.

Re-measure from `drishti-console` (it starts its own scratch stack; the results are printed and added to the
file named):

```bash
DRISHTI_ARROW_BENCH=1 DRISHTI_ARROW_BENCH_ROWS=50000 pytest -s tests/test_arrow_bench_rupaka_browser.py                 # the BI grids
```

Equality is tested in `drishti-server` `ArrowAnswersTest`, `ArrowAnswersBitEqualTest` (VaR contributions and the matrix, bit for bit),
`ArrowBatchedWriterTest` (batches, vectors, canary values, memory given back), `ForwardedAnswerBytesTest` and `PlacementClusterTest`
(forwarded answers), and `tests/test_arrow_answer.py` (the console, negotiation and fallback).

### 2.7 Archives: zip and tarballs

Archives (`.zip`, `.tar`, `.tar.gz`, `.tgz`), what each loader makes of them and the guards: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [section 11](DATA_LAKE_GUIDE.md#11-archives-zip-and-tar).

### 2.8 Feeds: the table and business date of a file

The table, business date and mode of every file, for every loader: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [section 5](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo).

## 3. Using Drishti with Databricks Delta Lake or Apache Iceberg

Lakes (one file per lake, `config/lakes/<lake>.yaml`), Delta and Iceberg, and reading a lakehouse Databricks, Spark, Trino or Snowflake already writes (by storage path, or Iceberg through Unity Catalog's REST endpoint), with the Delta features read and what is planned: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [section 10](DATA_LAKE_GUIDE.md#10-connecting-to-an-existing-lakehouse-databricks-unity-catalog). The connector settings: [DELTA_CONNECTOR.md](../../plugins/drishti-plugin-lake/README.md), [ICEBERG_CONNECTOR.md](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md).

## 4. External data: where it comes from and how to refresh it

Every external source of every pack (World Bank, IMF, UNDP, CIA Factbook, Yahoo Finance, Google News, ECB, US Treasury, NY Fed, SEC
EDGAR, Wikidata, Nasdaq Trader, GLEIF), where it comes from, its licence, which pack and kinds it feeds, and the data feed that pulls it
(`.sh` and `.ps1`) with examples, is its own guide: **[WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)** (Help → External data).

## 5. Schema to pack: generate a pack from JSON Schema

A pack made from JSON Schema files, a folder of JSON Lines, or both (Create → New pack, or `drishti.py pack make`) has its own guide:
[BUILD_GUIDE.md](BUILD_GUIDE.md#8-the-pack-designer-create--new-pack).

## 6. Export data: download a dataset

Taking data **out** of Drishti, a dataset and a day at a time: `EXPORT <GO>` (Views → Export data, `/data`; `DATA` works too), the API under `/api/v1/data` and
`drishti.py data get`. It is download only: rows are never shown in a grid. The screen itself, panel by panel, is in
[CLI_REFERENCE.md › 20.6 Export data](CLI_REFERENCE.md#206-export-data).

### 6.1 What a dataset is

A dataset is a **stored kind** of a loaded pack that a connector serves (`economy` (contract), `macro-indicator`, `labour-market` (contract)); computed kinds hold no rows and are not listed. For each the view shows:

| Fact | Where it comes from |
|---|---|
| source | the connector that serves the kind now, and the table its data contract names (`storage.table`) |
| format | the connector's plugin: Delta, Iceberg, JSON Lines (the file connector), Database (JDBC), DuckDB ... |
| dates held | every business date the kind's sources hold (the Delta log, Iceberg snapshots, the file layout); *not dated* for a source of current rows only |
| columns | the data contract's fields; a kind without a contract: the source's columns, else the fields of a few of its entities |
| internal only | the kind is in `drishti.data-view.internal-only` (the IMF, Yahoo and news-headline kinds, [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)) |

### 6.2 The selection

A selection is the **columns** (all by default) and any number of **filter lines**, every line joined by AND. It is deliberately not SQL:
no joins, no grouping, no expressions. A line is written the same way on the screen's address, in the API and in the CLI:

| Line | Operator | Meaning |
|---|---|---|
| `REGION_NAME = Europe` | equals | the value is exactly this |
| `STATUS != DEAD` | not equals | anything else (a row without the value does not match) |
| `INCOME_NAME in High income,Low income` | one of | any of the values, separated by commas (OR within one attribute) |
| `NAME contains land` | contains | the text holds it, ignoring case |
| `ISO3 starts A` | starts with | the text begins with it, ignoring case |
| `GDP_USD_BN > 1000` | greater than | numbers compare as numbers, everything else (dates included) as text |
| `INFLATION < 0` | less than | as above |
| `GROWTH between 1 and 5` | between | both ends included (`1,5` works too) |
| `CURRENCY is empty` | is empty | no value, or an empty text |
| `CAPITAL is not empty` | is not empty | any value |

The words work too (`equals`, `not equals`, `one of`, `starts with`, `greater than`, `less than`); a value may be quoted
(`REGION_NAME = "North America"`). A line that cannot be read is refused before any row is read (`400 DRS-5001`, saying how to write it), as is a
column the dataset does not have. At most 50 lines.

The selection is read back two ways, both for reference only: in plain words (*From economy on 2026-11-27: 9 columns, rows where REGION_NAME
is Europe, INCOME_NAME is one of High income or Low income, and GDP_USD_BN is greater than 1000.*) and as a SQL-like line:

```sql
SELECT ECONOMY_ID, NAME, ISO3, REGION_NAME, INCOME_NAME, GDP_USD_BN, GDP_PER_CAPITA, GROWTH, INFLATION
FROM economy  -- 2026-11-27
WHERE REGION_NAME = 'Europe' AND INCOME_NAME IN ('High income', 'Low income') AND GDP_USD_BN > 1000
```

### 6.3 How the rows are read: pushdown and streaming

The rows are **streamed** from the connector to the file, never held whole in memory, on the server or in the console:

- **Pushed down.** When the kind has one source and that source keeps every column the selection reads as a column (Delta Lake and Iceberg
  tables with promoted columns, DuckDB, JSON Lines files with column reads), only those columns are read for the date, and the
  comparisons (`=`, `!=`, one of, `>`, `<`, between) go to the connector's column read, which drops the rows that fail them before they
  reach Drishti. A connector holds one date's chosen columns while it reads them; the rows go out in batches of
  `drishti.data-view.batch-rows`.
- **Filtered while streaming.** Otherwise (a union of sources, a field nested in a record, a source without column reads, or a caller with
  masks) the documents of the date are read in one pass and each is checked as it goes by. A source that cannot read a day in one pass is
  listed and read 500 entities at a time (at most `drishti.data-view.list-limit`).

Either way every row is checked against every line, so the answer is the same. The count before the download reads the day without the
pushdown, to give both numbers (*12 of 213 on the date*); it stops at `drishti.data-view.count-budget` (60 s) and then says *at least*.
The size is estimated by compressing the selected rows as the download will (the first 4 MB, the ratio applied to the rest).

### 6.4 Entitlements, masks, internal-only data and the audit

- **Entitlements.** Only datasets the person may open are listed or read: their role opens the kind, the pack is on for them, and the
  command is on (the Functions page, `FUNC`); an edition or lens that hides the kind's command hides the dataset. The same rules as every other screen.
- **Masks.** A column masked for the person (`drishti.security.redact`, a role without `raw`) is left out of the column list and out of
  every download, even when a shared link names it; a filter line on it is refused (`403 DRS-5002`: filtering would tell its values). Masks
  deeper in a record apply too, so a masked person's rows are always read as documents with the masks applied.
- **Internal only.** A dataset whose source's terms restrict reuse is marked *internal only* in the list. It is refused for download
  (`403 DRS-5002`, the facts still shown) where the edition says `internal-only-data: off` (the four editions ship so) or the server says
  `drishti.data-view.internal-only-download: false`. The full Drishti, for internal use, downloads them.
- **Audit.** Every download writes one audit record when it ends: actor, action `data.download`, the dataset, and `date=...; columns=...;
  where=...; rows=N; complete` (or `incomplete` when the stream broke off). Admin → Audit log lists them.

### 6.5 The API

All under `/api/v1`, for any signed-in person (a personal token too); the edition's `DATA` word and `drishti.data-view.enabled` switch it off
(`404 DRS-4023`, `403 DRS-5002`).

| Method | Path | Answer |
|---|---|---|
| `GET` | `/data` | `{internalOnlyRefused, datasets[{kind, pack, code, title, description, class, connector, format, table, dated, columnCount, internalOnly, refused, dates, first, last}]}` |
| `GET` | `/data/{kind}` | the facts as above with `grain`, `key`, `columns[{name, type, description}]` (less the masked), `masked` (how many left out) and `dates` (every date held) |
| `GET` | `/data/{kind}/count?date=&columns=&where=` | `{date, columns, lines, words, sql, pushdown, rows, total, complete, bytes, gzipBytes, read}` |
| `GET` | `/data/{kind}/rows?date=&columns=&where=` | the rows as `application/gzip`, `<kind>_<date>.jsonl.gz`; `X-Drishti-Selection` carries the selection in words |

`date` is `yyyy-MM-dd` and must be one the dataset holds (`400 DRS-4003` names the range); without it, the latest. `columns` is
comma-separated (or repeated); `where` is repeated, one line each. Example:

```bash
curl -H "Authorization: Bearer $DRISHTI_TOKEN" -o economy_2026-11-27.jsonl.gz \
  "http://localhost:18480/api/v1/data/economy/rows?date=2026-11-27&columns=ECONOMY_ID,NAME,GDP_USD_BN&where=REGION_NAME%20%3D%20Europe&where=GDP_USD_BN%20%3E%201000"
zcat economy_2026-11-27.jsonl.gz | head -2
```

### 6.6 The command line

`drishti.py data get` does the same from a terminal ([CLI_REFERENCE.md](CLI_REFERENCE.md#data-get-a-dataset-as-jsonlgz-export-data)):

```bash
python3 tools/drishti.py data get                                     # the datasets you may download
python3 tools/drishti.py data get economy --date 2026-11-27 \
    --columns ECONOMY_ID,NAME,INCOME_NAME,GDP_USD_BN --where "REGION_NAME = Europe" --where "GDP_USD_BN > 1000" --count
python3 tools/drishti.py data get economy --date 2026-11-27 \
    --columns ECONOMY_ID,NAME,INCOME_NAME,GDP_USD_BN --where "REGION_NAME = Europe" --where "GDP_USD_BN > 1000" -o economy.jsonl.gz
```

### 6.7 Settings

| Setting | Default | What it does |
|---|---|---|
| [`drishti.data-view.enabled`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `true` | the API on or off (the edition feature `data` presets it) |
| [`drishti.data-view.internal-only`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | the IMF, Yahoo and news-headline kinds | the datasets marked internal only |
| [`drishti.data-view.internal-only-download`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `true` | `false` refuses them (the edition feature `internal-only-data: off` presets it) |
| [`drishti.data-view.count-budget`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `PT60S` | the longest a row count reads before answering *at least* |
| [`drishti.data-view.batch-rows`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `8192` | rows a column read hands over at a time |
| [`drishti.data-view.list-limit`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `200000` | most entities read from a source that cannot read a day in one pass |
| [`drishti.data-view.read-budget`](../admin/CONFIGURATION.md#drishtidata-view--export-data) | `PT30S` | one listing, or one chunk of 500 entities, from such a source |
| console `features.data` | `true` | the page, the menu item and the word in the console |
| console `data_view.*` | 30, 90, 300 s | how long the console waits for the list, a count, and between two parts of a download |

Every setting is also in [CONFIGURATION.md](../admin/CONFIGURATION.md).

### 6.8 Desktop analysis: data for browser analytics

A person may analyse some columns in their own browser: a panel asks the server for a **grant**, one Arrow stream of exactly the columns
asked, and computes **marked previews** from it in a WebAssembly worker of the page. The server's own engines, routes and figures stay the
official ones and are never replaced or bypassed: a preview is marked, cannot be exported, saved, shared, pinned or approved, and *Ask the
server* recomputes it with the server's engine.

**Off by default, three locks, all needed.** (1) the site switch `drishti.desktop.analytics.enabled` (`false`); (2) the steward's list
`drishti.desktop.analytics.kinds` (empty): a kind not listed is never granted; (3) a data contract may keep a kind, or one of its columns,
on the server whatever the list says:

```yaml
# contracts/<kind>.contract.yaml
kind: trade-valuation
desktop: never              # the whole kind stays on the server
fields:
  - { name: COUNTERPARTY_NAME, type: text, desktop: never }   # or one column
```

The lock fails closed: any `desktop:` value keeps the kind or column on the server (`never` is the one to write), a contract file that does
not parse keeps the whole kind there, and when several packs store a kind, what any of their contracts keeps stays on the server.

**What a grant holds.** Only what the same person may read through the Data view: the same entitlements, edition, mnemonic switches,
row rules (applied on the server; nothing says how many rows were left out) and masks. A row rule is applied exactly as the Data view
applies it to the record: a rule on a field that is not a top-level column of the kind's contract, that is masked for the person, or
read where masking changes values inside fields, cannot be applied to the columns read, so the grant is refused with the limited view's
own words. A column masked for the person, for every row or
for some, refuses the grant by its name; it is never sent masked or empty. Sources: `kind:<kind>` (the numeric and dimension columns of a
stored kind, read through the Data view's own read; scope `{where: [...]}` in the selection's line syntax; a filter on a column the person may not have (masked, or `desktop: never`) is
refused, since counts by it would tell its values) and those a module registers
through the kernel API's `preview.DesktopSource` (a module's `<module>.<source>`). Types on the wire: float64, int64, boolean, text as a
dictionary, and a fixed-width float64 vector. A module's source names the kinds it reads (`kinds`, which the steward's list must hold) and the kinds whose columns it
sends beside them (`attributeKinds`, a trade's book and desk next to a P&L vector): `desktop: never`, masks, opening and internal-only
apply over both, a person with a row rule on an attribute kind is refused in the limited view's words, and the audit line names every kind. A text column with more than 100,000 distinct values is refused unless it is the row key.

**Refused, never cut short.** The server builds the whole stream first, off-heap and counted, so its rows and bytes are exact: over a cap is
a refusal in words and nothing is sent. Every grant writes one `data.view` line per kind read, surface `desktop`, with the grant's id, the
source, the scope, the columns, the exact rows and bytes, **before the first byte leaves**; if the audit trail refuses the line, the grant
is refused. The line is written for every kind, whatever its contract's `audit:` says, and no setting turns it off. What the person then
does in the browser (slices, what-ifs) is not audited; *Ask the server* calls are ordinary server reads with their ordinary lines.
Admin → Data out lists the last 50 grants from the audit trail (the listed kinds' lines and the trail's newest lines; the trail itself
keeps every grant). A refusal for the session (DSK-401), the kind (DSK-403) or a mask (DSK-405) writes one `data.desktop-refused` line:
who, the source and the code, never a value. A kind marked internal only is never granted, from `kind:` or from a module's source.

**Two meanings of bytes.** The `bytes` of an estimate, of the stream's `drishti.grant` facts and of the caps are **Arrow body bytes**
(what the page's worker will hold: the batches' buffers and the dictionaries, exactly); the `bytes` of the audit line and of the Admin
list are **bytes sent** (the stream's length, its `Content-Length`).

**Who may ask.** A person signed in to the console, from the console's own page. API tokens (their door is Data out, Arrow Flight),
embedded views, GenUI boards, the sandbox site and generated code are refused. The header `X-Drishti-Surface: console`, which the console
sets on the calls it forwards, is a **label, not a credential**: the server cannot tell the console from a person who signs in to the API
directly and writes the header. Such a person gets nothing more: the same rows, the same caps, rate and audit line as through the console,
since their own signed sign-in is the only proof the server trusts.

| Route | Answers |
|---|---|
| `GET /api/v1/desktop/policy` | `{enabled, caps{rows, grantMb, pageMb, idleMinutes}, sources[{id, title, kinds, columns[{name, type, unit}]}]}`: only what this person could be granted now |
| `POST /api/v1/desktop/estimates` `{source, scope, columns, asOf}` | `{rows, bytes, columns, asOf, dataVersion, refusals[{code, words}]}`: counts only (no further than one row past `max-rows`), no rows, no audit line; five times `grants-per-minute` a person a minute, behind busy protection |
| `POST /api/v1/desktop/grants` (the same body) | the Arrow IPC stream (`application/vnd.apache.arrow.stream`; schema metadata `drishti.grant`: `{id, source, kinds, asOf, dataVersion, rows, bytes, columns, preview: true}`), or a refusal |

The stream has `Content-Length`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `Cross-Origin-Resource-Policy: same-origin`,
no body compression, record batches of at most 65,536 rows. Checks run in this order, the first failure answering:

| Code | Status | Words (examples) |
|---|---|---|
| `DSK-401` | 401 / 403 | Desktop analysis is for a person signed in to the console; an API token … cannot ask for desktop data |
| (none) | 404 | not found: the switch is off, or the source is unknown or not open to you (the same answer) |
| `DSK-400` | 400 | Name the columns to analyse, as a list: nothing is sent that was not asked for |
| `DSK-403` | 403 | `<kind>` may not be analysed on the desktop here |
| `DSK-404` | 400 / 403 | `<source>` has no column '`<column>`' · `<column>` may not leave the server: its contract says desktop: never |
| `DSK-405` | 403 | `<column>` is masked for you |
| `DSK-429` | 429 | You asked for 6 desktop grants (or 30 desktop estimates) in the last minute, the most allowed here: ask again in `<n>` s |
| `DSK-430` | 429 | The server is busy with other desktop grants: try again in a moment; or the person already has a grant being built or sent (one at a time each) |
| `DSK-413` | 413 | At least `<rows>` rows / `<MB>` MB is more than a desktop grant may hold (`<cap>`): ask for a narrower scope or fewer columns, or work from the server |
| `DSK-406` | 422 | `<column>` has more than 100,000 distinct values: it is an identifier list, not a dimension; leave it out |
| `DSK-502` | 502 | The desktop source `<id>` wrote `<column>` as `<type>`; it declares `<type>`; nothing was sent |
| `DSK-503` | 503 | The desktop grant was refused: its audit line could not be written; nothing was sent |

Busy protection answers grants and estimates as for a download, in the download's words ("the download did not start"; nothing was
read, and the panel keeps the person's choice). A busy answer spends none of the person's grants a minute. Settings (all in [CONFIGURATION.md](../admin/CONFIGURATION.md)):

| Setting | Default | What it does |
|---|---|---|
| `drishti.desktop.analytics.enabled` | `false` | lock 1; off, every route above answers 404 |
| `drishti.desktop.analytics.kinds` | `[]` | lock 2: the kinds the steward allows |
| `drishti.desktop.analytics.max-rows` | `1000000` | rows a grant may hold |
| `drishti.desktop.analytics.max-grant-mb` | `256` | Arrow body megabytes a grant may hold; the server's off-heap build stays under it plus 16 MiB |
| `drishti.desktop.analytics.max-page-mb` | `512` | told to the page: what its grants together may hold (64 to 2048) |
| `drishti.desktop.analytics.grants-per-minute` | `6` | per person per node; estimates: five times this |
| `drishti.desktop.analytics.max-in-flight` | `2` | grants built or sent at once on a node (one a person) |
| `drishti.desktop.analytics.idle-minutes` | `15` | told to the page: data is dropped after this quiet |

What the controls are, plainly: a person who may see rows can already export them; what is new is volume and speed on their own machine,
where developer tools can read the worker's memory. The controls are the three locks, the caps and the audit line.

## 7. The data inbox: drop files and they load

Drop files with a `.ready` marker in a folder and the server loads them into a lake by itself: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md), [section 3.1](DATA_LAKE_GUIDE.md#31-the-data-inbox) (the folders, the cycle, the settings, the Inbox screen), section 4 (the `.ready` file) and section 5 (routing rules, dates, modes, undo); the walk-through is [tutorial 14](../tutorials/14-load-files-with-the-data-inbox.md).

## 8. Connectors

Connecting Drishti to your data means choosing a **connector** (one configured instance of a source plugin) and writing it down as a
**connector file**. Each plugin's README is the one home for that plugin (how it reads, every setting, scale and limits,
troubleshooting, a walk-through); this section says which one to choose and how connectors fit together; [section 9](#9-connector-files-and-admin--connectors)
is the files, live reload, Admin → Connectors, the API and the CLI; [section 10](#10-tls-and-the-outbound-proxy) is TLS and the proxy.
Doing it once with a worked example: [tutorial 15](../tutorials/15-connect-your-data.md). Writing a plugin of your own:
[DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#10-connectors-choosing-combining-and-writing-one).

### 8.1 One file per connector

A connector is a **site** resource: one YAML file in `config/connectors/`, and **the file name is the connector's name**
(`config/connectors/macro-store.yaml` is the connector `macro-store`). A pack does not carry connection settings; it **names** the
connectors it reads through (`connectors:` and `routes:` in its `pack.yaml`) and may **suggest** a template for each, which
the server reads in memory as the connector's base layer: it never writes a connector file (connectors are read only), and your own `config/connectors/<name>.yaml` or an Admin override sits over the template.

```yaml
# config/connectors/macro-store.yaml
plugin: delta                     # required: which source plugin (delta, jdbc, file, kafka, redis, …)
enabled: true                     # optional, default true
description: World economy lake   # optional
settings:                         # the plugin's settings; nesting is flattened to dotted keys
  lake: demo
  lake-tables: macro.economy,macro.macro-indicator
```

- Edit the file in your editor, in **Admin → Connectors** (a form generated from the plugin's settings, a YAML tab, **Test connection**,
  history, restore), or with `drishti.py connector list|get|apply|delete|test|plugins|enable|disable|reset|history`. A change is applied to
  that connector without a restart ([section 9](#9-connector-files-and-admin--connectors)).
- A credential (`password`, `secret…`, `token`, `api-key`, `access-key`, `private-key`, `credential`) is only ever an `${ENV_VAR}` or a
  `file:/path` reference ([8.4, Secrets](#secrets)).
- Ready-made files for every store are in [`config/connectors.examples/`](../../config/connectors.examples) (`postgres/`, `duckdb/`,
  `aerospike/`, `cassandra/`, `mongodb/`, `iceberg/`, `redis/`, `files/`, `other/`); every plugin README ends its settings with an "As a
  connector file" section.
- A connector over the network takes the shared `tls.*` settings for a private CA or a client certificate, and, when it speaks HTTP, the
  shared `proxy:` block ([section 10](#10-tls-and-the-outbound-proxy)).
- Connectors are defined in files only, never in `application.yaml` or a profile ([9.11](#911-where-connectors-are-defined)).

Which definition wins (the file, then the pack's or module's template) is
[Connector layers](#connector-layers); how `routes:` and a file's `kinds:` decide which connector answers a kind is
[9.6](#96-how-packs-and-files-fit-together).

### 8.2 Which connector?

| Your data is… | Plugin | Use it for, in one line | Its README |
|---|---|---|---|
| JSON lines (or JSON) files in a folder | `file` | a demo, a nightly export, reference data kept by hand, a first connector; no live updates, new files found every `rescan-seconds` | [file](../../docs/connectors/types/file/README.md) |
| in a Delta Lake (local disk, EFS, `s3://`) | `delta` | business dates at a million rows a day for years; a table per kind partitioned by business date | [delta](../../plugins/drishti-plugin-lake/README.md) |
| in Iceberg tables behind a catalog (REST, Glue, AWS S3 Tables) | `iceberg` | the same at scale on Iceberg | [iceberg](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md) |
| in Iceberg tables other engines write (Spark, Flink, Trino, Glue), read-only | `iceberg-external` | reading an existing lakehouse in its own layout | [iceberg-external](../../plugins/drishti-plugin-iceberg-external/README.md) |
| in an existing database schema, with your own SQL | `jdbc` query mode | one SQL statement per kind; `:asOf` makes it dated | [jdbc](../../plugins/drishti-plugin-jdbc/README.md#query-mode-the-queries) |
| in PostgreSQL loaded for Drishti | `postgres` (a lake) | one table per table in a schema, partitioned by business date, written by the Lake loader | [the PostgreSQL store](stores/postgresql.md) |
| in DuckDB | `duckdb` | a dataset in one embedded file, one machine | [duckdb](../../plugins/drishti-plugin-duckdb/README.md) |
| in MongoDB | `mongodb` | a document per entity per day, read as columns | [mongodb](../../plugins/drishti-plugin-mongodb/README.md) |
| in Redis | `redis` | a million rows a day in memory, TTL retention | [redis](../../plugins/drishti-plugin-redis/README.md) |
| in Aerospike | `aerospike` (a lake) | recent days with key reads, written by the Lake loader | [the Aerospike store](stores/aerospike.md) |
| in Apache Cassandra, ScyllaDB, DataStax Astra or Amazon Keyspaces | `cassandra` | a partition per business day; a day appears whole or not at all | [cassandra](../../plugins/drishti-plugin-cassandra/README.md) |
| JSON objects in a bucket (S3, MinIO, Ceph) | `s3` | documents another system writes, one per entity; no reverse lookups | [s3](../../plugins/drishti-plugin-s3/README.md) |
| behind an in-house HTTP/JSON API | `rest` | one GET per entity, the owner's current answer; no search, undated | [rest](../../docs/connectors/types/rest/README.md) |
| on Kafka (live) | `kafka` | entities whose latest state is published to a topic; `mode: ticks` as a change feed over a store | [kafka](../../plugins/drishti-plugin-kafka/README.md) |
| on ActiveMQ Classic or RabbitMQ (live) | `activemq`, `rabbitmq` | queues that deliver once: the latest document per entity kept in a local state store | [activemq](../../plugins/drishti-plugin-activemq/README.md), [rabbitmq](../../plugins/drishti-plugin-rabbitmq/README.md) |
| public rates and FX (SOFR, €STR, ECB FX, the Treasury curve, FRED) | `feed` | real reference rates beside a pack's own; needs outbound HTTPS or a mirror | [feeds](../../docs/connectors/types/feed/README.md) |
| the packs' sample entities | `demo` (runs as itself, no file) | a first look, demos, writing a pack; switch it off in production | [demo](../../docs/connectors/types/demo/README.md) |

What each can do (history, live ticks, search, reverse lookups) and the rules of thumb are compared in
[Which connector should I use?](DEVELOPER_GUIDE.md#103-which-connector-should-i-use). Three connector types are built
into the engine rather than installed as plugins ([8.5](#85-connectors-built-into-the-engine-derived-net-and-reactive)).

### 8.3 Several connectors for one kind: a union

When one kind comes from several sources at once (each with its own extract), give each source
its own connector serving the kind and mark them `union: true`. Ids must be unique across them, and each document can say where it came from (a field you `set:`, section 6.2 of [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#62-shared-tables-where-set-and-map)).

```yaml
# config/connectors/economy-north.yaml (economy-south.yaml differs only in the table and the name)
plugin: delta
settings:
  lake: main
  union: true                   # one slice of the kind: the union of the connectors serves it
  lake-tables: macro.economy_north
  source-name: economy-north
```

| What | Without `union` | With `union: true` |
|---|---|---|
| open `ECON ECON-ABW` | the first connector that holds the date answers; one that holds it and does not list the id ends the read (*not found*) | every union connector is asked in turn; *not found* only when none lists it |
| search and type-ahead | the first connector holding the date lists the kind | every union connector lists it; their hits are taken in turn, so a short type-ahead shows each source |
| a structured search, a pick list, a pivot over columns | the columns of one connector | the columns of all of them, put together (a number in one source and text in another is kept as it is) |
| a BI table over the kind (no `connector:` named) | one connector's rows | every union connector's rows in one table; naming a connector reads that one only |

A connector behind the union (a stream of today's changes, the demo samples) is still not asked once the union holds the date.
`drishti.py lake build --connector <name>` writes the table that connector reads ([CLI_REFERENCE.md](CLI_REFERENCE.md)).

### 8.4 Combining connectors

#### History from a lake, live from Kafka, for the same kind

A pack can read a kind through a dated connector and a live one: for example `macro-store` (Delta Lake, dated) and a Kafka connector of your own
`economy-stream` (live), both serving `economy`, with `routes: { economy: macro-store }`. With the stream on and the demo off, the candidates for
`economy` are the route (`macro-store`), then every other connector serving `economy` (`economy-stream`, and `file`,
which serves every kind). Then:

| The user asks for | Order tried | Who answers |
|---|---|---|
| Live | `economy-stream` (live first) → `macro-store` → `file` | Kafka; the view ticks from Kafka. An entity Kafka does not hold (compacted away) falls through to the lake's newest date |
| a picked date | `macro-store` (dated first) → `file` → `economy-stream` | the lake, for that date; a static snapshot |
| a date the lake does not hold | as above | `file` if it has a dated folder; else Kafka's current document, with the banner *No data held for <date>* (the current data of economy-stream) |

**`state` or `ticks`.** In `state` mode (the default) Kafka keeps an index of the topic and answers Live reads
itself, as above. With `mode: ticks` it keeps nothing (no index, no cache, no disk) and answers no reads: the lake
or database answers every read, and Kafka only pushes each new message to the views that are open. Use it when the
store already has the day's data and the topic is just the change feed, or the topic is too large to index:

```yaml
# config/connectors/economy-stream.yaml
plugin: kafka
settings: { mode: ticks, broker: default, topics: drishti.economy,
            kind: economy, id-field: economyId }
```

The view is live because a connector *pushes* the kind (the plugin answers `pushes(ref)` with true in ticks mode),
not because the document that answered is live: `ECON ECON-ABW` reads from `macro-store` (its provenance names the
lake), shows the green Live button, and each message for ECON-ABW on the topic repaints it within a frame. A picked
business date stays a static snapshot either way.

#### Several domains

Run one connector per data domain. A server with several packs runs, for example (the shape of
`GET /api/v1/sources`, shortened):

```json
{"sources":[
  {"name":"demo","kinds":[],"live":true,"search":true,"reverseLookup":true,"health":"UP"},
  {"name":"file","kinds":[],"live":false,"search":true,"reverseLookup":false,"health":"UP"},
  {"name":"macro-store","kinds":["economy","macro-indicator","…"],"live":false,"search":true,"reverseLookup":true,"health":"UP"},
  {"name":"reference-store","kinds":["counterparty","legal-entity","…"],"live":false,"search":true,"reverseLookup":true,"health":"UP"},
  {"name":"nyfed-sofr-feed","kinds":["rate-fixing"],"live":false,"search":true,"reverseLookup":false,"health":"UP"}],
 "failures":{}}
```

Each connector lists its own `kinds`, has its own health, its own cache and its own read statistics. Keep connector
names stable: routes, health history, cache purges and provenance all use them.

#### Changing a pack's connector from the site

The connector files are the site's, so change a pack's connector by editing its file (in **Admin → Connectors**, or in your editor). A file with the name of a template is an **override**: it holds only the keys it changes, merged over the template key by key, and every other key is inherited ([Connector layers](#connector-layers)). To change only the lake of
`macro-store`, write that key alone (`drishti.py connector get macro-store` shows the connector as it runs):

```yaml
# config/connectors/macro-store.yaml (the site's override of the template: only this key)
plugin: delta
settings:
  lake: main                       # the line the site changed
  lake-tables: macro.economy,macro.macro-indicator
```

```yaml
# config/connectors/economy-stream.yaml: the stream on, whatever DRISHTI_STREAM_ECONOMY says
plugin: kafka
enabled: true
settings:
  bootstrap-servers: kafka1.example.com:9092
  topics: economy.v2
  kind: economy
  id-field: economyId
```

A stream connector whose broker is not there (or whose `topics`, `destinations` or `queues` is missing) is calm, never an error: it shows
*waiting for broker (live updates paused)* or *not configured*, the kind is served from the lake, and it connects by itself when the broker
appears ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#132-admin--health)).

Points to remember:

- **A site connector's file is its whole definition; an override holds only what it changes.** It names no kinds: which connectors serve a kind is `config/bindings.yaml` (Admin → Data bindings), and the connector serves what its plugin and lake hold. **Reset to pack default**
  (Admin → Connectors, or `drishti.py connector reset <name>`) puts the pack's template back and keeps your text in the history.
- **Switch one off** with `drishti.py connector disable fred-feed`: the command records a ledger entry for the whole cluster; or set `enabled: false` in the site file ([SWITCHES.md](../architecture/SWITCHES.md)).
- **Keys the plugin does not read are ignored** (with a warning on the form and from the validator). Switching `macro-store` to `jdbc` and leaving `lake` in the file is
  harmless. (With `lake:` set, `root`, `domain` and `layout` are refused rather than ignored: they come from the lake file.)
- **A file with no `plugin:`** fails to start. A file name that no pack names and that is not a typo of one defines a new site connector; a pack that names a
  connector nobody defined loads, and its kinds answer `DRS-1011 connector <name> is not configured` ([DATA_GUIDE.md section 9](#a-pack-names-a-connector-nobody-defined)).
- **Between packs**, a child pack that redefines a parent's connector template replaces it *as a whole*, and the override is
  listed in health (`overrides`); two unrelated packs that define the same connector differently stop the server at
  start, naming both. See [BUILD_GUIDE.md](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which).
- **A file is the one way.** A `drishti.sources.connectors.<name>.*` property or environment variable refuses the start and names the file to write.

#### Switching connectors off

| To | Do |
|---|---|
| switch one connector off | Admin → Connectors **Disable**, or `drishti.py connector disable <name>`: an entry of the switch ledger for the whole cluster, above the file's `enabled` (the file is never rewritten) |
| switch every pack's lake off | `DRISHTI_LAKE_ENABLED=false` |
| switch the samples off | `DRISHTI_DEMO_ENABLED=false` |
| switch a plugin running as itself off | `drishti.sources.plugins.<plugin>.enabled: false` (`DRISHTI_REST_ENABLED`, `DRISHTI_JDBC_ENABLED`, `DRISHTI_S3_ENABLED`, `DRISHTI_ACTIVEMQ_ENABLED`, `DRISHTI_RABBITMQ_ENABLED`) |
| one value for one start | a `${VARIABLE:default}` placeholder in the file's setting (`enabled: "${DRISHTI_STREAM_ECONOMY:false}"`), the variable set for that start |

A connector that is off is listed under its pack's `connectorsOff` in health. Note that **Admin → Packs** (switching a
pack off for everyone) hides the pack's kinds from users; it does not stop its connectors. Use `enabled: false` for
that.

#### Secrets

A connector file never holds a secret. A setting whose name says it is a credential (`password`, `secret…`, `token`, `api-key`, `access-key`, `private-key`, `credential`)
must be an environment reference or a file reference; set the variable where the server runs (systemd `Environment=`, a Kubernetes secret, the shell), or mount the
secret as a file:

```yaml
settings:
  password: ${REF_DB_PASSWORD}                    # an environment reference, no default
  # password: file:/run/secrets/ref-db-password   # or a file reference: the first line is the secret
  user: ${REF_DB_USER:drishti}                    # not a credential: a default is fine
  header.Authorization: "Bearer ${CRM_TOKEN}"
  client.sasl.jaas.config: ${KAFKA_JAAS}
  tls.keystore-password: ${CLIENT_KEYSTORE_PASSWORD}   # tls.* settings: see DATA_GUIDE.md section 10; …-password-file also works
```

A literal value, a default inside the reference (`${X:fallback}`) and a password inside a URL (`jdbc:…//user:pw@host`, `?password=…`) are **refused** by Admin → Connectors,
the API and the CLI. A variable that is unset and has no default refuses that file, and the last good configuration keeps running. Health and `/api/v1/sources` do not
show settings. Prefer the AWS credential chain (instance roles) to `access-key` and `secret-key` for S3 and S3A. Details: [DATA_GUIDE.md section 9](#95-credentials-and-tls).

#### A pack with several connectors, worked through

A pack for an economy watch, config/packs/economy-watch/pack.yaml (illustrative; the structure is exactly that of a shipped pack such as `world-economy`), keeps history in Delta Lake and takes live orders from Kafka. Its `connectors:` mapping is the pack's **templates** (`watch-store`, `watch-stream`): they are in force as shipped, and a file of the same name in `config/connectors/` changes only the keys it names (a pack that only wants to name its connectors writes
`connectors: [watch-store, watch-stream]` and lets the site create the files):

```yaml
pack: economy-watch
version: 1.0.0
title: Economy watch
extends:
- core                 # reference data and core's reference-store connector
- market_data                  # curves, indices… and market-store plus the five feeds
kinds:                         # a kind belongs to exactly one pack
- release
- forecast
mnemonics:                     # <MNEMONIC> <ID> <GO>
  REL: { kind: release, label: Release }
  FCT: { kind: forecast, label: Forecast }
graph:
  id-patterns:
  - { pattern: "^R-", kind: release }
  - { pattern: "^F-", kind: forecast }
connectors:
  watch-store:                # history: one Delta domain folder for both kinds
    plugin: delta
    enabled: ${DRISHTI_LAKE_ENABLED:true}
    kinds: [release, forecast]
    settings:
      root: ${DRISHTI_DELTA_ROOT:${lake.data.dir:${drishti.data.dir}}/delta/demo}
      domain: watch            # <root>/watch/release/, <root>/watch/forecast/
      mode.forecast: snapshot
      mode.release: effective  # a release row is written only when the release changes
  watch-stream:               # live: releases as they come
    plugin: kafka
    enabled: ${DRISHTI_STREAM_WATCH:false}
    kinds: [release]
    settings:
      broker: default
      topics: watch.releases
      kind: release
      id-field: releaseId
routes:
  release: watch-store
  forecast: watch-store
```

**Routing, for `REL R-55120`.** The candidates are, in order: the route (`watch-store`), the
`default-route` (`demo`, which serves any kind), then every other source serving `release` (`watch-stream`, and any
undeclared-kinds plugin such as `file`). Then:

- **Live**, stream on: live sources first, a real stream before the default route's samples, so
  `watch-stream` → `demo` → `watch-store` → `file`. The view ticks from Kafka. A release that Kafka does not hold
  (published last week, compacted away) falls through to the lake's newest row.
- **Live**, stream off: `demo` → `watch-store` → `file`. With no `samples/` for `release`, the demo source holds
  nothing and the lake answers.
- **A picked date**: dated sources first, so `watch-store` → `file` (dated folders) → `demo` → `watch-stream`;
  the lake answers for that date, and the view is a static snapshot.
- A source that holds nothing passes on; one that fails stops the read (`DRS-1003`), so a lake that is down shows as
  an error rather than silently serving other data.

**Inheritance.** Enabling `economy-watch` (`DRISHTI_PACKS=economy-watch`) loads `core` and `market_data` too
(`extends:` and `requires:` both pull parents in), and every connector the three name runs: `reference-store`,
`market-store`, the five feeds (off unless switched on), `watch-store` and `watch-stream`. Where two packs declare
the same connector name (or route, mnemonic, field, badge or role):

- identically: nothing happens, it runs once;
- differently, and one pack inherits from the other (or a loaded pack inherits from both): the more specific one
  wins *as a whole* (the child over its parents, the rightmost parent over those before it, by C3 linearisation, as
  `PackLineage` computes), and the override is listed in health (`overrides`, from `drishti.packs.overrides`);
- differently, from unrelated packs: the server refuses to start, naming both packs.

So a child pack that redefines `market-store` replaces its whole definition (plugin, kinds and every setting); it
does not merge with the parent's.

**Site overrides.** The site's connector file holds only the keys it changes over the pack's template; changing the plugin changes the store, so the settings of the new plugin are given in full. `config/connectors/watch-store.yaml`,
moved to PostgreSQL (same kinds, modes and route; a different store):

```yaml
plugin: jdbc
kinds: [release, forecast]
settings:
  url: jdbc:postgresql://pg.example.com:5432/drishti
  user: ${PG_USER}
  password: ${PG_PASSWORD}
  table: watch.entities
  mode.forecast: snapshot
  mode.release: effective
```

`config/connectors/watch-stream.yaml`, the stream on whatever `DRISHTI_STREAM_WATCH` says, and the parent pack's feed off for this site (`config/connectors/fred-feed.yaml` with
`enabled: false`, or `drishti.py connector disable fred-feed`):

```yaml
plugin: kafka
enabled: true
kinds: [release]
settings:
  bootstrap-servers: kafka1.example.com:9092
  topics: watch.releases
  kind: release
  id-field: releaseId
```

Remember that keys the new plugin does not read are
simply ignored (`root` and `domain` above would be; with `lake:` set they are refused, as the lake file supplies them). Routes stay the pack's (`routes:` in its `pack.yaml`).

### 8.5 Connectors built into the engine: derived, net and reactive

Three connector types need no plugin to install; each has its README beside the plugins' (Admin → Connectors shows it too):

| Type | What it does | Its README |
|---|---|---|
| `derived` | kinds no source holds, computed by grouping another kind and adding up (the economies of a region, grouped from the `economy` kind), once per business date and data version, shared by every reader; read through the normal routing, so a union counts as one kind | [derived](../connectors/types/derived/README.md) |
| `net` | when Drishti\*net is on, every peer that holds data is a source `net:<node id>`, asked only after the local sources and only for a read made for a person, one signed hop, masked for the caller on both nodes; no connector file | [net](../connectors/types/net/README.md) |
| `reactive` | a connector whose answer is a computation: the kinds it computes with their typed parameters, the inputs it reads as the person asking, the engine (Java or Python), the triggers, coalescing, cache and limits; a Sutra panel reads it with `source: { kind, id, params }` | [reactive](../connectors/types/reactive/README.md) |

How the reactive connectors are built is [DATA_ARCHITECTURE.md section 4](../architecture/DATA_ARCHITECTURE.md#4-reactive-connectors);
how a pack declares derived kinds is [BUILD_GUIDE.md](BUILD_GUIDE.md#53-derived-kinds-entities-computed-from-other-kinds).

## 9. Connector files and Admin → Connectors

The connector folder, the file format (with an example for every store), how a pack and a file fit together (including several
connectors serving one kind), live reload, the **Admin → Connectors** page, the REST API, the `drishti.py connector` commands, moving off
`application.yaml`, health and connection pools. The settings each plugin reads are in its README ([8.2](#82-which-connector)). Every
command output below was captured on a fresh clone with the demo lakes (`drishti.py lake demo`,
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#24-build-the-demo-lakes)).

### 9.1 The model in one minute

```
  pack.yaml (world-economy)              config/connectors/macro-store.yaml          the store behind it
  ─────────────────────────              ──────────────────────────────────          ────────────────────
  kinds: [economy, macro-indicator, …]   plugin: delta
  connectors:                       ──►  kinds: [economy, macro-indicator, …]   ──►  data/delta/demo/macro/economy
    macro-store:   {template}            settings: { lake: demo,                      (a Delta table per kind,
    civic-store:   {template}                        lake-tables: macro.economy, …}    partitioned by business date)
  routes: {economy: macro-store, …}
```

- The **pack** says *what* it needs: the kinds it owns and, in `routes:`, which connector answers each kind first.
- The **file** says *how* to reach it: plugin, settings, switch. It is edited by the site, in the editor of your choice or in **Admin →
  Connectors**, and applied to the running server **without a restart**.
- A pack may *suggest* a connector (a template). The server reads the template in memory and writes no connector file, so every pack shipped with Drishti works out of the box; a site's file is an override of it.
- **Several connectors may serve one kind together.** A connector with `union: true` holds one slice of its kinds (one source
  of several, ids unique across them): reads, searches, type-ahead and BI tables ask every union connector of the kind and put the
  answers together.
- A pack that names a connector that does not exist still loads; its kinds say so ([9.12](#912-health-and-problems)).

### 9.2 The folder

Every setting of this part, with its type, default, environment variable, meaning and whether a change needs a restart, is in the one configuration document: [CONFIGURATION.md, `drishti.sources`](../admin/CONFIGURATION.md#drishtisources) (also at Help → Configuration in the console); the Delta plugin's own settings: [CONFIGURATION.md, `delta`](../admin/CONFIGURATION.md#delta--delta-lake).

The folder holds the connector files and nothing else. A connector plugin that is not shipped (a vendor's, a JDBC driver for
`jdbc`) is a jar in the server's **lib folder** (`drishti.lib.path`, default `<home>/lib/ext`), loaded at start; that is the only
place for one ([CONFIGURATION.md › Your own libraries](../admin/CONFIGURATION.md#your-own-libraries-the-servers-lib-folder-drishtilibpath-and-the-consoles-external_libpython)). What the server keeps *about* them lives in the **data folder**, never beside
them and never in a hidden folder:

```
config/connectors/                          the site's files: an override of a template (only the keys it changes), or a whole
  macro-store.yaml                          site connector; empty on a fresh install: the templates run as they are
  my-warehouse.yaml
  …
```

The files in this folder are yours: **the server never writes, rewrites or removes one**. What an administrator saves in Admin → Connectors (or
`drishti.py connector apply`) is stored in the Drishti database as the connector's *Admin override* (`drishti_override`, every earlier text in
`drishti_override_log`) and merged over the pack's template and your file in memory, on every node of a cluster. To get a file from an edit, `drishti.py connector export NAME`
(the override) or `connector export NAME --effective` (the merged connector) prints it, or writes where you say with `--out`.

Names are lower case letters, digits and hyphens, starting with a letter or digit, at most 64 characters (`macro-store`,
`reference-store-2`). `plugins` and `history` are reserved. A file whose name breaks the rule (`Upper.yaml`, `a b.yaml`, `.yml`) is not
loaded; the server lists it in the log and on the Connectors page.

**Keep this folder in version control** if you manage configuration as code; it holds no secret ([9.5](#95-credentials-and-tls)). Back it up with the rest
of the site configuration. The Admin edits are in the Drishti database: back it up with the rest of the identity data.

### 9.3 The file

```yaml
# config/connectors/macro-store.yaml
plugin: delta                     # required: which source plugin (delta, jdbc, file, kafka, redis, derived, …)
enabled: "${DRISHTI_LAKE_ENABLED:true}"   # optional, default true
description: World economy lake   # optional, free text
settings:                         # the plugin's settings; nesting is flattened to the dotted keys the plugin reads
  lake: demo
  lake-tables: macro.economy,macro.macro-indicator
  union: "true"                   # one slice of the kind among several connectors
  tls:                            # tls: {ca-file: x} is the setting tls.ca-file
    ca-file: /etc/drishti/tls/ca.pem
```

- Only these top-level keys are allowed (`plugin`, `enabled`, `kinds`, `description`, `settings`, and an optional `name`); anything
  else is an error that names the key.
- `enabled` is `true` or `false`, quoted or not (`enabled: "false"` switches the connector off, as `${VAR:false}` resolves to the
  same text), or a `${ENV_VAR:default}` placeholder. Anything else (`maybe`, `"off"`) refuses the file with `'enabled' is true or false
  (or a "${VARIABLE:true}" placeholder), not 'maybe'`. A placeholder is held to the same rule once resolved, at start and on a hot
  reload: `${VAR:nope}` refuses the file with `… not 'nope' (${VAR:nope} resolves to it)` (the last good configuration keeps running)
  rather than switching the connector off. Admin → Connectors and `GET /api/v1/admin/connectors` list `enabled` as it resolves, so
  `"${DRISHTI_LAKE_ENABLED:true}"` with `DRISHTI_LAKE_ENABLED=false` reads `enabled: false` beside `DISABLED`.
- A `name:` inside the file must equal the file name. A file `a.yaml` that says `name: b` is an error: rename the file or remove the
  line. The file name always wins as the identity.
- `${ENV_VAR}` and `${ENV_VAR:default}` placeholders are resolved when the connector starts, exactly as everywhere else in Drishti's
  configuration. An unset variable without a default refuses that file (the last good configuration keeps running).
- Lists become comma lists (`topics: [a, b]` is `topics: a,b`). Values are strings to the plugin.
- Comments are kept when you edit the YAML in an editor or in the YAML tab. Saving from the **Form** tab rewrites the file from the
  fields (comments are not kept; the earlier text is in the connector's History).

#### Compute requirements: `requires:`

A connector may name the libraries its computation needs: a locked Python environment (`python: {version, lock, index}`), Java
libraries by Maven coordinates and sha256 (`java:`), and connector plugins (`plugins:`). **A connector whose requirements are not all
approved by an administrator stays off**: Admin → Connectors shows it as *waiting for approval* (state `NOT_APPROVED`) with the request
to decide in Admin → Python workers. The person who asked is `requires.requested-by`, else the administrator who last saved the file here.
Editing the connector in the form keeps its `requires:` block. The keys, the lock file and the approval are in
[OPERATIONS_GUIDE.md › Compute workers, section 6](OPERATIONS_GUIDE.md#154-requirements-environments-and-approval).

#### A computation: `plugin: reactive`

A connector of the built-in plugin `reactive` computes its kinds ([REACTIVE_CONNECTOR.md](../connectors/types/reactive/README.md)). Its file has, besides
the keys above, `mode: reactive`, `kinds` as a **mapping** of each kind to its typed `params:`, `compute:` and `result:` rules, and the
top-level keys `reads`, `engine`, `triggers`, `coalesce`, `cache`, `limits`, `history` and `incremental`. On any other plugin these keys
are refused (*'engine' is part of a computation: only a connector of plugin reactive has it*); `mode:` (`static`, `live`, `on-demand`,
`reactive`) may be written on any. The server hands the computation to the plugin as the one setting `reactive.spec`; the form, a pack's
template and a template update keep it as written. Templates in it use single braces (`{id}`, `{params.x}`): `${NAME}` is an environment
variable, as everywhere in the file.

#### Writes: saving to the source

A connector may declare `writes:`: named commands that change a record in its source, used by write-back's `source` target
([ADMIN_GUIDE.md section 28.4](ADMIN_GUIDE.md#284-writing-to-a-source-writes); the administrator's guide
[ADMIN_GUIDE.md › 28.4 Writing to a source: writes:](ADMIN_GUIDE.md#284-writing-to-a-source-writes)). Each command has the `kind` it amends, the extra `params:` a Sutra
may supply, its plugin's block (`jdbc:` with `sql`, the guard `expect-rows` and the idempotency clause `already-applied`), `confirm:`
(`reply` or `next-load`) and `timeout:`. Only the JDBC plugin writes ([JDBC_QUERIES.md section 16](../../plugins/drishti-plugin-jdbc/README.md#writes-commands-that-change-a-record));
the File, Delta and Iceberg connectors never do (a lake is not written per edit) and every other plugin is refused (*plugin … cannot
write*). A command without its guard or idempotency clause, or naming an unknown `:param`, is refused when the connector loads: the
problem shows as a warning on `writes.<command>` here and on Admin → Edits, and the connector stays read-only for it. Declaring `writes:`
writes nothing: an administrator must also switch the connector's writes on in Admin → Edits (audited). The form and template updates
keep the block as written; a reactive connector may not have one (it computes, it is never a write target). None of the shipped files
in `config/connectors.examples/` declares one.

### 9.4 Examples, one per store

**Delta Lake** (a whole site connector of the shape the shipped templates have: `modules/external_data/packs/world-economy/pack.yaml`, its `connectors:` entry `macro-store`, shortened):

```yaml
plugin: delta
enabled: "${DRISHTI_LAKE_ENABLED:true}"
kinds:
- economy
- macro-indicator
settings:
  lake: demo
  lake-tables: macro.economy,macro.macro-indicator
  mode.economy: effective
  mode.macro-indicator: effective
  layout:
    economy:
      search: true
    macro-indicator:
      search: true
```

The `layout.<kind>.columns` of a connector that names its tables by path are the attributes promoted beside each document as Delta columns (UPPER_SNAKE, as in the
documents), so searches, type-ahead and BI read them without opening documents; with `lake-tables:` they come from the lake file. `drishti.py lake demo` writes the demo tables;
`drishti.py lake build` writes one from your own export ([CLI_REFERENCE.md](CLI_REFERENCE.md)).

**Which kinds are searched.** The delta, iceberg and file connectors hold the newest day's ids of a kind in a search index on the
heap, one rule for all three. `layout.<kind>.search: true|false` decides a kind; a non-empty `layout.<kind>.type-ahead` (promoted
columns whose values the search also matches) indexes it. When a connector names any such key, its layout decides and a kind it does
not name is not held (a pack lists what a person searches by id or name). A connector with no such key holds every kind except the bulk kinds a module names, which are read by their keys, not searched. Admin, Caches shows each
connector's index entries and bytes.

**A derived connector** (the world-economy pack's `macro-groupings` template, shortened): no store behind it; it computes the
country groups (a region, an income group, the world) from the `economy` kind (whichever connectors serve it):

```yaml
plugin: derived
kinds:
- country-group
settings:
  refresh: 60s
  source-name: macro-groupings
  country-group:
    from: economy
    group-by: $.REGION_GROUP
    id-field: GROUP_ID
    members: MEMBER_ECONOMIES
    rows-field: ROWS
    fields:
      ECONOMIES: count
      GDP_USD_BN: sum $.GDP_USD_BN
      POPULATION_M: sum $.POPULATION_M
    rows:
      ECONOMY_ID: $.ECONOMY_ID
      ECONOMY: $.NAME
  …
```

**Kafka** (a connector of your own, switched off until `DRISHTI_STREAM_ECONOMY=true`):

```yaml
plugin: kafka
enabled: "${DRISHTI_STREAM_ECONOMY:false}"
kinds:
- economy
settings:
  broker: default
  topics: "${DRISHTI_ECONOMY_TOPIC:drishti.economy}"
  kind: economy
  id-field: ECONOMY_ID
  stale-after: "${DRISHTI_STREAM_STALE_AFTER:15m}"
  disk-cache.enabled: "${DRISHTI_STREAM_DISK_CACHE:true}"
  disk-cache.root: "${DRISHTI_CACHE_ROOT:${drishti.data.dir}/cache}"
  …
```

Over TLS, add the shared `tls:` block (section 5) and `security.protocol: SSL`, as
`config/connectors.examples/other/kafka-mtls-pem.yaml` shows.

**More ready-made files** are in [`config/connectors.examples/`](../../config/connectors.examples). Copy one to `config/connectors/`,
change what is yours, and the server starts it within seconds. The folders `postgres/`, `duckdb/`, `aerospike/`, `mongodb/`,
`iceberg/`, `redis/` and `files/` hold the data domains (`market-store`, `reference-store`, …) read from that store; `other/`
holds Kafka, RabbitMQ, ActiveMQ, REST, MongoDB, S3-backed Delta, PostgreSQL and Redis connectors over TLS or a proxy. A test
(`ConnectorExamplesTest`) keeps every example valid. Two things to know when you copy them:

- A copied example is an override of the template of the same name; one that sets `domain`, `table.<kind>` or `layout.<kind>` drops the template's lake keys ([Connector layers](#connector-layers)): keep the keys the pack needs (its `kinds`, `mode.*`).
- The documents of the shipped packs are UPPER_SNAKE: an example that names a camelCase id field needs `id-field` set to the pack's key (`ECONOMY_ID`).

**PostgreSQL / any JDBC database** (`config/connectors.examples/postgres/reference-store.yaml`):

```yaml
plugin: jdbc
kinds:
- legal-entity
description: reference-store read from postgres
settings:
  domain: reference
  url: ${DRISHTI_PG_URL:jdbc:postgresql://localhost:5432/drishti}
  user: ${DRISHTI_PG_USER:drishti}
  password: ${DRISHTI_PG_PASSWORD}
  table: reference.entities
  # pool-size: inherits drishti.db.pool.size (20); set it here to size this connector's pool alone
```

**DuckDB, Aerospike, MongoDB, Iceberg, Redis, files**: the same shape with that plugin's settings; see
`config/connectors.examples/<store>/`. For instance Redis:

```yaml
plugin: redis
kinds: [legal-entity]
settings:
  domain: reference
  uri: ${DRISHTI_REDIS_URI:redis://localhost:6379}
  cluster: ${DRISHTI_REDIS_CLUSTER:false}
```

**A folder of JSON documents** (a site connector no pack suggests):

```yaml
# config/connectors/docs-notes.yaml: notes from a drop folder
plugin: file
kinds: [docs-note]
description: Notes from a drop folder
settings:
  root: /srv/notes
  lookback-days: 10
```

The settings of every plugin, with type, default, whether it is required and whether it is a credential, are served by
`GET /api/v1/admin/connectors/plugins` and printed by `drishti.py connector plugins <name>` (real output, shortened):

```
$ drishti.py connector plugins file
plugin file
  setting               type                    default             what it is
  --------------------  --------------------    ----------------    ------------------------------------------------------------------------------------------------------…
  layout.*              string                                      Per-kind promoted columns: layout.<kind>.columns: a, b, c
  root                  path                    <data dir>/feeds    Folder of documents; default: the feeds folder of the data directory
  domain                string                                      Domain
  id-field              string                  id                  Field holding the entity id
  rescan-seconds        int                     30                  How often the folders are listed again
  lookback-days         int                     10                  How far back a snapshot read looks for the newest day on or before the date asked
  business-zone         string                  America/New_York    Time zone whose today is the business date the health check compares the folders with (the 0-rows warn…
  max-load-rows         int                     200000              Lines a reverse lookup reads for a kind without promoted link fields
  max-document-mb       int                     64                  The longest line (and so document, or string in it); a longer line is skipped and counted
  max-nesting-depth     int                     1000                The deepest nesting of objects and arrays in a line; a deeper line is skipped and counted
  index-cache-mb        int                     1024                Index cache size
  …
```

A plugin can declare its own settings (the `settingSpecs()` method of the source SPI, see
[DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#10-connectors-choosing-combining-and-writing-one)); the shipped plugins are described in `drishti/plugin-settings.yaml`
inside the engine. A setting a plugin does not declare is a **warning** (a likely typo), never a refusal, because plugins also read
free-form keys (`layout.*`, `mode.*`, `table.*`, `query.*`). Every key the shipped plugins read is declared in that file; a test
(`PluginSettingsCatalogueSyncTest`) fails when a plugin reads one it does not declare, or when a setting is marked `required` that
the plugin defaults.

### 9.5 Credentials and TLS

**A connector file never holds a secret.** A setting whose name says it is a credential (`password`, `secret…`, `token`, `api-key`,
`access-key`, `private-key`, `credential`) must be one of:

- an environment reference: `password: ${REF_DB_PASSWORD}` (refused at start when the variable is not set), or
  `password: ${REF_DB_PASSWORD:}` with an empty default, for a store that may have no sign-in (a development node), or
- a file reference: `password: file:/run/secrets/ref-db-password` (the first line of the file is the secret, read when the connector
  starts; this is how Docker and Kubernetes secrets are mounted).

A literal value, a value as the default inside the reference (`${X:fallback}`) and a password inside a URL (`jdbc:…//user:pw@host`, `?password=…`)
are **refused** by Admin → Connectors, the API and the CLI with the reason and the name to use (real output in
[section 9.10](#910-the-cli)). A hand-edited file that breaks this still loads (so a running site is not stopped by an edit), and the page
shows a note on the connector.

**TLS.** Plugins that talk to a server over the network read one shared set of `tls.*` settings, and the form shows them as a **TLS**
section. The form's list is not typed by hand: it is generated from the class that reads the keys (`TlsSettings`), and a test fails if
the two ever differ. The full reference, with every key, the formats and the start-up messages, is [DATA_GUIDE.md section 10](#10-tls-and-the-outbound-proxy); the keys are:

| Setting | Meaning |
|---|---|
| `tls.enabled` | Use TLS (a connector whose address already says so, such as `amqps://`, does not need it). |
| `tls.ca-file` | A PEM file of one or many CA certificates to trust (or the PEM text). |
| `tls.truststore`, `tls.truststore-password`, `tls.truststore-type` | A PKCS12 or JKS truststore instead of, or beside, the PEM file. |
| `tls.trust-jvm-default` | Also trust the public authorities the JVM knows. |
| `tls.cert-file`, `tls.key-file`, `tls.key-password` | The client certificate and key in PEM form, for mutual TLS. |
| `tls.keystore`, `tls.keystore-password`, `tls.keystore-type`, `tls.key-alias` | The client identity as a PKCS12 or JKS keystore. |
| `tls.protocols`, `tls.cipher-suites` | Protocol versions and cipher suites offered. |
| `tls.verify-hostname` | Check that the certificate names the host (default on). |
| `tls.insecure-trust-all` | Development only; refused unless `DRISHTI_ALLOW_INSECURE_TLS=true`. |

Every password has a `-file` twin (`tls.keystore-password-file: /run/secrets/ks`) that reads the first line of a file; the twin names
a path, so it is not itself a secret. A password written in a file is an environment reference or a `file:` reference, as above. The
Kafka connector also has `flavour`, `security.protocol`, `sasl.*` and `schema-registry.*` (with `schema-registry.tls.*` for the
registry's own certificate); the form lists them in a **Security** and a **Schema Registry** section.

**Outbound proxy.** Every connector that speaks HTTP also takes a `proxy:` block in `settings:` (shown as a **Proxy** section of the
form, generated from `ProxySettings`, the class that reads the keys): `proxy.url` (`http://host:port`), `proxy.username`,
`proxy.password` (an `${ENV}` reference, like every credential), `proxy.no-proxy` (names, suffixes, addresses, CIDR blocks) and
`proxy.enabled`; the bare `proxy: none` goes direct whatever the site default (`drishti.http.proxy.*`) says. The connector's page shows
the effective proxy, masked, and where it came from (connector, site default, environment), and **Test connection** goes through it and
says so. The reference is [DATA_GUIDE.md, the outbound proxy](#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers).

**Test connection** turns a TLS failure into words: an untrusted certificate points you at `tls.ca-file` or `tls.truststore`, a name
mismatch tells you to connect by a name the certificate carries, an expired certificate says so, and a wrong store password points at
the reference. Ready-made secure files are in [`config/connectors.examples/other/`](../../config/connectors.examples/other):
`kafka-mtls-pem.yaml` (Kafka, PEM client certificate), `kafka-confluent-cloud.yaml` (Confluent Cloud with Schema Registry),
`rabbitmq-external.yaml` (`amqps://`, the certificate is the log-in), `activemq-ssl.yaml` (`ssl://`), `postgres-tls.yaml`,
`postgres-tls-client-cert.yaml`, `redis-tls.yaml`, `rest-mtls.yaml`, `rest-via-proxy.yaml`, `s3-private-ca.yaml`, `s3-via-proxy.yaml`,
and the PKCS12 forms in `kafka-mtls-pem.yaml`, `ops-events.yaml`, `positions-mongo.yaml` and `pricing-api.yaml`.

### 9.6 How packs and files fit together

A pack **names** its connectors. The world-economy pack's `pack.yaml` (shortened):

```yaml
connectors:                         # a mapping: each entry is a TEMPLATE, read where it is (the site overrides keys in config/connectors/<name>.yaml)
  macro-store:
    plugin: delta
    enabled: ${DRISHTI_LAKE_ENABLED:true}
    kinds: [economy, macro-indicator, economic-forecast, labour-market, fiscal-position, region-economy]
    settings:
      lake: demo
      lake-tables: macro.economy,macro.macro-indicator,…
      mode.economy: effective
      layout:
        economy:
          search: true
  civic-store:   { plugin: delta, kinds: [jurisdiction, party, …] … }
  macro-groupings: { plugin: derived, kinds: [country-group] … }
routes:                             # which connector answers each kind first
  economy: macro-store
  macro-indicator: macro-store
  jurisdiction: civic-store
  country-group: macro-groupings
```

- `connectors:` is either a **list of names** (a pack that only names what it needs) or, as every shipped pack does, a **mapping of
  definitions**. A mapping is read as the pack's **templates**.
- **Kinds** (this is the one statement of the rule; other documents link here): the pack's `routes:` decide the **primary**
  connector for a kind (the pack author knows where each kind lives). A read of a kind asks the routed connector first, then the
  default route, then every other connector that serves the kind, in configuration order. A connector's own `kinds:` (file, template
  or server configuration) is the **exact list** of kinds it serves, which works both ways:
  - it **adds**: a connector listing a kind is consulted after the routed one even with no route to it (for example a lake behind a
    recent store, for dates the recent store does not hold);
  - it **narrows**: a kind missing from the list is not served by that connector, **even when a route sends the kind to it**. The
    read falls through to the next connector that serves the kind, and a BI table that names the connector is refused with
    `connector '…' does not serve kind '…' … add the kind to the connector's file` (`DRS-9026`).

  With **no** `kinds:` the connector serves whatever its plugin serves (for most plugins, any kind), so the routes alone decide. The
  code is `ConnectorInstance` and `SourceRouter.candidates` in drishti-engine; the tests are
  `SourceRouterTest.connectorsServingOneKindAreAskedInConfigOrderAfterTheRoute` and
  `LatestHeldDateTest.aNamedConnectorThatDoesNotServeTheKindIsSaidNotReadAsEmpty`.
- **A union** (`union: true` on each connector of the kind): every union connector of a kind answers together, not one after another.
  An id is looked up in all of them, a search or a type-ahead merges their hits (labelled by source), and a BI table over the kind
  reads their tables as one. Ids must be unique across the union.
- **Several server processes or test contexts sharing one connector folder** all watch it; a file that appears there is started by
  every one of them and, for a name they define differently, replaces what they run. Give each its own folder
  (`drishti.sources.connectors-dir`).
- A name may be used by **several packs**; Admin → Connectors shows who uses each connector and for which kinds, and asks before you
  switch one off or delete it.

What the server reports for the world-economy pack (shortened; only the routed connector lists the pack's kinds):

```
$ drishti.py server packs datasource get world-economy
connectors of world-economy   [files in …/config/connectors; change them with `drishti.py connector ...`]
  connector        state    plugin   kinds from this pack                                                                    defined by  problems
  ---------------  -------  -------  --------------------------------------------------------------------------------------  ----------  --------
  macro-store      running  delta    economy,macro-indicator,economic-forecast,labour-market,fiscal-position,region-economy  pack
  civic-store      running  delta    jurisdiction,party,office-holder,election,region,social-indicator                       pack
  macro-groupings  running  derived  country-group                                                                           pack
```

#### Connector layers

The server **reads** connector configuration; it never writes, regenerates, upgrades or retires a connector file at start, on reload or
on a deploy. The connector that runs is computed in memory from three layers (the rules, the messages and the tests:
[KERNEL_AND_MODULES.md section 18.5](../architecture/KERNEL_AND_MODULES.md#185-connectors)):

| Layer | Where | What it holds |
|---|---|---|
| **Template** (read-only) | a loaded pack's `connectors:` entry, or a file directly in the connectors folder of a module that is on (`modules/external_data/packs/world-economy/pack.yaml`, its `connectors:` entry `macro-store`; files under `connectors/examples/` are examples to copy, not templates) | the whole connector as shipped; its name is the file's `name:` key, else the file's name |
| **Site override** | `config/connectors/<name>.yaml` | only the keys the site changes, merged over the template key by key (a setting's dotted path is its key: `settings.lake-tables`). Any key may change, the plugin included; every other key is still inherited; a key set to `null` removes the inherited one. Over a template that names a lake, `settings.root` alone keeps the lake and reads its tables under that root; with `domain`, `table.<kind>` or `layout.<kind>` the file is the older form and the template's lake keys are dropped. A file with no template of its name is a complete **site connector** and names its plugin |
| **Secrets** | `${VAR}` and `file:` references in the file | resolved when the connector starts; a template never holds one |

A relative file in a setting (`map: mappings/economy.yaml`) is read from the folder of the layer that set the key.

```yaml
# config/connectors/macro-store.yaml: the site's override (only what differs); an Admin edit has the same shape, as a database row
template: pack world-economy
settings:
  lake-tables: macro.economy_v2      # the rest (plugin, kinds, mode.*, layout) is the template's
```

**Admin → Connectors** shows each connector's layers (the template, your site file, the Admin override) and the layer of every setting, and the template's owner
(`pack world-economy`). **Save** stores only the keys that differ from the template and the site file, as the connector's Admin override (a row of the
Drishti database; no file is written); **Reset** withdraws the override, so the template and your file decide again, and the withdrawn text stays in the History; **Restore**
puts an earlier text back; **Delete** of a connector only an override defines removes it, and of one a file or template still defines switches it off and hides it, naming the file
to remove yourself. Switching a connector off or on is a ledger entry ([SWITCHES.md section 7](../architecture/SWITCHES.md)). A module switched off takes its templates with it:
its connectors stop, and a site file for one of them is listed as *not used* (DRS-1046) until the module is on again.

**Generated files.** A file that carries the header of a generated template (`# Generated at first start from the connector template of pack '…'`, `# drishti-template: …`) or a marker in
`<data dir>/connectors/generated/` is recognised as one:

| The file… | is… |
|---|---|
| generated and never edited | **superseded**: not read, the template is in force; listed in Health as *safe to delete* (never deleted) |
| generated, then edited | a site file like any other: its keys win, the template supplies the rest |
| generated, and its template is no longer here (its module is off or removed) | **not used**, listed with the module and why it is off (DRS-1046); never run as a site connector |
| says `template: <owner>` and that template is not here | **not used** (DRS-1046) |

#### A pack names a connector nobody defined

The pack loads. Its kinds say so, in three places:

- **Admin → Packs → Data source** lists the pack's connectors; a missing one is marked **not configured** with a **Create** link that
  opens New connector pre-filled from the pack's suggestion (if it has one).
- **Admin → Health** shows the pack as degraded with `connectorsNotConfigured`.
- Reading a view of such a kind fails with `DRS-1011`:

```
HTTP/1.1 404
{"title":"connector not configured","status":404,
 "detail":"DRS-1011 connector quote-archive is not configured: kind 'quote-archive' is routed to it, but no connector file quote-archive.yaml exists (create it in Admin -> Connectors)",
 "instance":"/api/v1/views/quote-archive/Q-1","code":"DRS-1011"}
```

![Admin → Packs → Data source: the pack's connectors, one not configured, with Edit and Create links](img/connector_files/07-pack-connectors.jpg)

#### Deploying a pack archive

A pack archive (`pack make`, `pack bundle`, Admin → Packs → Deploy archive) carries the connector **names and templates only**, never
a site's settings. The deploy preview lists the connectors the pack names that the site lacks, and
`POST /api/v1/admin/packs/deploy/{id}/connectors` (the **Create connectors** step) stores connectors from the templates before you deploy.

### 9.7 Live reload

The folder is watched (file events, with polling as a fallback and a safety net, the same pattern as Sutra hot reload). Per file:

| What happens to the file | What the server does |
|---|---|
| A **new** file | Starts that connector. |
| A file **changes** | Stops and restarts **only that connector**. |
| A file is **deleted** | Stops it, or, if a pack's template names it, applies the template again. |
| A file is **bad** (not YAML, unknown key, `name:` disagrees, unset `${VAR}`) | Keeps the **last good configuration running**, and shows the problem. |

```
INFO  connector docs-notes started (file)
INFO  connector docs-notes reconfigured from docs-notes.yaml: RUNNING
WARN  connector file docs-notes.yaml is not usable; the last good configuration keeps running: docs-notes.yaml: unknown key 'bogus' (allowed: plugin, enabled, kinds, description, settings, requires; a reactive connector also mode, reads, engine, triggers, coalesce, cache, limits, history)
INFO  connector file docs-notes.yaml was removed; the connector stops
```

A bad file shows in **Admin → Health** (`connectors.badFiles`, overall status degraded), on the Connectors page, and in
`drishti.py connector list` (in the *problems* column, with *the last good configuration is running*).

**Concurrency.** One reconfiguration at a time **per connector**; different connectors reconfigure in parallel. The old instance is
taken out of routing at once, stays open for `connectors-drain` (3 s) so reads in flight finish on it, then closes; the new one starts
after. Connectors you did not touch are not interrupted. A connector's place in the read order is kept across restarts.
A read of one of its kinds meanwhile (an entity, a view, a query) waits for the new instance, up to 30 s, instead of answering
"no source" or "not found"; a start that takes longer answers `503 DRS-1015 connector … is restarting`.

**The data changes, not the file.** A connector file does not change when its lake is rebuilt. The Delta connector checks each table's
latest version every `refresh-seconds` (10 s) and keys everything it caches by the table's version **and** commit time, so a table
written afresh (`lake demo` again, whose versions restart at 0) is read again; the BI store notices the same through each date's data
version ([DATA_GUIDE.md](#1-telling-drishti-new-data-has-landed)).

#### A connector that fails to start, or loses its connection, is retried

A file that is fine can still not start: the store is down, the network is not up yet, a credential is refused. The connector is then
`FAILED` and **tried again by itself**, without anyone touching the file: after `drishti.retry.connectors.initial` (5 s), then twice as
long each time up to `drishti.retry.connectors.max` (5 min), with 20 % jitter. When the store comes up the connector starts and serves;
open live views read through the router and pick the new instance up on their next refresh, no one reloads anything. The same goes for
a connector that was running and whose plugin now reports `DOWN` (its `health()`): it is listed as *connection lost*, looked at on the
schedule, and if it is still down after a few looks it is started afresh. Errors retrying cannot fix (the plugin is not installed, a
setting refers to an unset variable, credentials refused three times in a row) are classed **permanent** and retried only every `max`.
A connector that is `IDLE` (installed, not configured) is not retried: it needs a setting, and saving the file starts it.

```
WARN  connector 'site-quotes' failed (first time): connection refused; next try 2026-10-10T14:02:05Z
WARN  connector 'site-quotes' failed (attempt 2): connection refused; next try 2026-10-10T14:02:20Z
INFO  connector site-quotes started (file)
INFO  connector 'site-quotes' recovered after 3 failed attempt(s); it was: connection refused
```

The log writes failures 1, 2, 4, 8, ... and always the recovery, so an hour of outage is a handful of lines. Admin → Connectors and
Health show *failed — next retry in 20 s (attempt 3)* with the last error on the connector's row; **Retry now** (a button there and on
Health, `POST /api/v1/admin/retry/connectors[?name=site-quotes]`, admin role, audited as `connector-retry-now`, token scope
`packs:admin`) tries at once. Saving the file starts the count again. Failures and recoveries are audited (`connector-retry-failed`,
`connector-recovered`). All settings: [CONFIGURATION.md](../admin/CONFIGURATION.md#retry-settings); the overview:
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#138-retries-what-failed-is-tried-again-by-itself).

What is **not** live: a change of `connectors-dir` itself, which needs a restart.

### 9.8 Admin → Connectors

**Admin → Connectors** (`/admin/connectors`, administrators only; the Admin menu and the Admin tabs link to it; `?` opens this page).
On the demo lakes it lists the packs' connectors: the Delta stores
(`reference-store`, `market-store`, `macro-store`, `civic-store`, `news-store`, …), the derived `macro-groupings`, and the public-data feeds (off until you switch them on).

![Admin → Connectors: every connector with origin, plugin, kinds, status, who uses it and when it changed](img/connector_files/01-connectors-list.jpg)

**Uninstalling safely.** The page has one way out for a connector that has a file, **Uninstall…** (there is no separate Delete button;
`DELETE /{name}` remains for scripts: it switches the connector off and hides it, and never removes your file). It asks what depends on the connector
(the packs and kinds that read through it, BI datasets that scan it, whether a pack's template would write it back), refuses while
anything does, and otherwise **switches the connector off and hides it**: your file is never moved or deleted, and the answer names it (*remove that file to remove the connector for good*). A
connector a pack's template names is only disabled or reset. See [OPERATIONS_GUIDE.md section 10](OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely).

The list shows each connector's **origin** (`file`, `pack` for a template with no file yet), plugin, kinds, **status** with the plugin's own health beside it, which packs use it (and for which kinds), and when it
last changed. Filter by text, status or origin. `n` creates a connector and `/` focuses the filter. A bad file shows its problem on its row.

#### Connector files on a cluster

The connector is its template, your file `config/connectors/<name>.yaml` and the Admin override, merged in memory; Admin → Connectors shows each layer. An Admin save (create, edit, restore, reset, delete) is a row of the Drishti database with the earlier text kept in the history and the action in the audit trail; the connector reloads on every node after one gossip round, and no file is written. Your site file is per node, like everything in that folder: deploy it to every node that runs the connector. Admin → Health warns when a connector present on two nodes has different text on them. The text is kept exactly as saved: `${VAR}` placeholders stay unresolved, masked credentials are never written, and a credential is only ever an environment or `file:` reference.

#### One connector: its own page

Every connector name in the list is a link (Tab to it, Enter opens it) to `/admin/connectors/<name>`; the packs in *Used by* link to
their pages.

![One connector: summary, TLS certificate expiry, packs that use it, settings, the file and its history](img/connector_files/11-connector-detail.jpg)

The page shows: the plugin, the origin (and the file), whether it is on, the **status** and the plugin's health, the last update and
when the file changed; when the connector failed to start or lost its connection, *failed — next retry in Ns (attempt k)* with the last
error and **Retry now**; **TLS**: on or off, the protocols, whether the host name is checked, and each configured certificate (client
certificate, CA bundle, key store) with its subject and **expiry date and days left** (a warning under 30 days, *expired* once past; a
setting that cannot be read is shown as the error). Then the **kinds it serves**, the **packs and kinds that use it** (links), the
**settings in effect** (credentials shown as `***`), the file as **read-only text**, and the **history** of kept versions.

Buttons: **Edit** opens the editor described below, **Test connection** opens it on the Test tab and runs the test on the saved file,
**Compare or restore** opens the History tab, **Disable / Enable**, **Reset to pack default** and **Uninstall…** behave as on the list
(a pack's connector is never uninstalled; the page asks before it disables one packs use). The editor also opens by address:
`/admin/connectors?name=<name>&tab=history` or `&tab=test`.

![The connector's page on a phone: one column, targets of at least 44 px](img/connector_files/13-connector-detail-phone.jpg)

The pack side is the same: a pack's page lists the connectors it names, each linked here, and flags a missing one with **Create**
([BUILD_GUIDE.md](BUILD_GUIDE.md#318-what-admin--packs-shows-about-a-pack)).

![A pack's page: its connectors, one running, one missing with Create](img/connector_files/12-pack-detail.jpg) ![A pack's page on a phone](img/connector_files/14-pack-detail-phone.jpg)

**New connector** and **Edit** open one editor with four tabs (arrow keys move between them):

![New connector: a form generated from the plugin's settings, with a TLS section](img/connector_files/02-new-connector-form.jpg)

- **Form.** Choose a plugin and the form is generated from its declared settings, grouped (connection, TLS, what it reads, tuning),
  with a required marker, the default as the placeholder, and the description under each field. A **TLS** section appears when the
  plugin supports it. Kinds are picked from the kinds the loaded packs own. Settings the plugin reads that have no field go in **Other
  settings**.
- **YAML.** The same draft as text, comments and all. Leaving the tab reads the text into the form (and tells you if it cannot be
  read); leaving the form renders it. Both tabs edit one draft.
- **Test.** **Test connection** starts a throwaway instance on the draft's settings, asks it what it holds for the kinds it serves
  (business dates and counts), and closes it. Nothing that runs is changed. A failure comes back in words, with a hint for TLS and
  network errors.
- **History** (existing files). Every earlier text with its time and size; **Show changes** shows a diff against the current file
  (added lines start with `+`, removed with `-`, so it reads without colour), **Restore** puts one back (and applies it).

![A literal credential is refused with the reference to use instead](img/connector_files/03-secret-refused.jpg)

Fields flagged as secrets accept only `${ENV_VAR}` or `file:` references. A literal value is refused in the form before anything is
sent, with the message above; the server refuses it too.

![Test connection: a failure explained in words](img/connector_files/04-test-connection.jpg)

![The YAML tab](img/connector_files/05-yaml-tab.jpg)

![History: the earlier versions, and what changed](img/connector_files/06-history-diff.jpg)

**Save** stores the edit as the connector's Admin override in the database (the earlier text goes to its History; no file is written), applies it to that
connector on every node and says what state it reached. **Two editors cannot overwrite each other**: the page sends the version it read (the file's
ETag) and the server refuses a stale one with *changed since you read it*, offering **Load the current version**.

Row actions: **Disable / Enable** (keeps the rest of the file), **Reset to pack default** (for a connector a pack suggests: the Admin override is
withdrawn, so the suggestion decides again, and your text is kept in the history), and **Uninstall…** (a file no pack suggests; it is switched off and hidden, and the page names the file for you to remove). A connector a pack suggests is never uninstalled: reset it or disable it. Before
you disable or uninstall a connector that packs use, the page lists them and asks:

![Disabling a connector a pack uses asks first](img/connector_files/09-disable-asks.jpg)

A disabled connector stops at once: its background work (a lake's periodic re-listing of ids, warming) stops with it, so it reads and
logs nothing more. When a disabled connector is the one a kind is routed to and another connector still serves the kind (a Cassandra `economy-store`
beside a disabled `macro-store`), the others are asked: an id none of them holds answers `DRS-1001 no source holds economy/… (asked
economy-store; macro-store, which kind 'economy' is routed to, is disabled)`. `DRS-1002 connector … is disabled` is the answer only when
nothing else serves the kind.

**New connector from a pack's suggestion.** The Create link on a pack's Data source panel (or `/admin/connectors?new=<name>`) opens the
editor pre-filled from the suggestion:

![New connector pre-filled from a pack's suggestion](img/connector_files/08-create-from-suggestion.jpg)

The page is keyboard operable (`n`, `/`, arrow keys on the tabs, Esc closes a dialog and returns focus to what opened it), works in
both themes, and on a phone (390 px) fields stack and every target is at least 44 px:

![Phone width](img/connector_files/10-phone.jpg)

### 9.9 The REST API

All under `/api/v1/admin/connectors`; administrators only; a personal API token needs the **`packs:admin`** scope for the writes; every
change is **audited** (setting *names*, never values) as `connector-saved`, `-deleted`, `-reset`, `-enabled`, `-disabled`,
`-restored`, `-tested`. From the console the same-origin and CSRF rules apply.

| Method and path | Does |
|---|---|
| `GET /` | Every connector: `origin`, `plugin`, `kinds`, `enabled`, `state`, `health`, `lastUpdate`, `updated`, `etag`, `problems`, `usedBy`; plus `directory`, `watch`, `misnamed`, `fileProblems`, `knownKinds`. |
| `GET /plugins` | The plugins and their settings: `name`, `type`, `required`, `default`, `description`, `secret`, `group`; `tls` says whether the TLS section applies. |
| `GET /{name}` | The effective settings (credentials masked), the file `text`, `etag` (also the `ETag` header), `usedBy`, `packDefault`, `history`, `retry` (attempt, `nextRetryInSeconds`, `lastError`), and `tls`: `null` when no `tls.*` setting is given, else `enabled`, `verifyHostname`, `protocols`, `certificates` (`source`, `subject`, `notBefore`, `notAfter`, `daysLeft`, `expired`), `warnings`, or `error` when the material cannot be read. |
| `GET /{name}/suggestion` | What a loaded pack suggests for that name, `{"pack", "text"}`, to pre-fill New connector. `404` when no pack suggests it. |
| `PUT /{name}` | Create or change. Body `{"text": "<yaml>"}` or the form's fields. An existing file needs `If-Match: <etag>`; `?confirm=true` after switching off a connector packs use. Validates, stores it as the connector's Admin override and applies it. |
| `DELETE /{name}` | Delete a file no pack suggests (`If-Match`, `?confirm=true` when packs use it). |
| `POST /{name}/enabled` | `{"enabled": false}`: switch on or off, keeping the rest of the file. |
| `POST /{name}/reset` | Put the pack's suggestion back. |
| `POST /{name}/test` | Try a draft (the same bodies as `PUT`), or the saved file with no body. |
| `POST /{name}/validate`, `/render`, `/parse` | Findings for a draft; the YAML of the form's fields; the form's fields of a YAML. Nothing is saved. |
| `GET /{name}/history/{id}`, `POST /{name}/restore/{id}` | A kept version's text; put it back. |

Validation: the name rule; the plugin exists; required settings are present; types (`int`, `boolean`, enums); credentials are
references; unknown settings and unknown kinds are **warnings**. Errors are `DRS-5031` (422); a version conflict, an existing file
without `If-Match`, or an unconfirmed change to a connector in use is `DRS-5032` (409); an unknown connector is `DRS-5033` (404).

```
$ curl -i -X PUT .../api/v1/admin/connectors/site-quotes -H 'If-Match: "0000000000000000"' -d '{"text":"plugin: file\n…"}'
HTTP/1.1 409
{"title":"connector conflict","status":409,"code":"DRS-5032",
 "detail":"DRS-5032 connector 'site-quotes' changed since you read it (now 3e4b312691e95f5c, you have 0000000000000000); reload it and apply your edit again"}
```

### 9.10 The CLI

`drishti.py connector list|get|apply|delete|test|plugins|enable|disable|reset|history`, over a personal token with `packs:admin` for
the writes (`--token-file` or `DRISHTI_TOKEN`, `--server` or `DRISHTI_SERVER`), `--json` for machines, exit 0 done, 1 refused or a test
failed, 2 usage. Real output on the demo lakes (paths shortened to `…`):

```
$ drishti.py connector list
25 connector(s) in …/config/connectors   (watching: POLLING)
  name                   origin  plugin    kinds  state                           used by              problems
  ---------------------  ------  --------  -----  ------------------------------  -------------------  --------
  centralbank-store      pack    delta            running                         central-banks
  civic-store            pack    delta            running                         world-economy
  development-store      pack    delta            running                         world-development
  ecb-estr-feed          pack    feed             off (served from the snapshot)  market_data
  ecb-fx-feed            pack    feed             off (served from the snapshot)  market_data
  fred-feed              pack    feed             off (served from the snapshot)  market_data
  funds-store            pack    delta            running                         funds
  gdelt-store            pack    delta            running                         gdelt-events
  gleif-groupings        pack    derived          running                         gleif
  gleif-store            pack    delta            running                         gleif
  macro-groupings        pack    derived          running                         world-economy
  macro-store            pack    delta            running                         world-economy
  market-store           pack    delta            running                         market_data
  news-feed-store        pack    delta            running                         news-and-markets
  news-store             pack    delta            running                         news-and-markets
  nyfed-sofr-feed        pack    feed             off (served from the snapshot)  market_data
  oecd-store             pack    delta            running                         oecd
  officialnews-store     pack    delta            running                         official-news
  reference-store        pack    delta            running                         core
  statistics-store       pack    delta            running                         national-statistics
  us-equities-groupings  pack    derived          running                         us-equities
  us-equities-price-store  pack  delta            disabled                        us-equities
  us-equities-store      pack    delta            running                         us-equities
  us-treasury-feed       pack    feed             off (served from the snapshot)  market_data

$ drishti.py connector get macro-store
connector macro-store   origin pack   plugin delta   running   version 5b1537d806e02169
  used by pack world-economy (economic-forecast, economy, fiscal-position, labour-market, macro-indicator, region-economy)
  settings (credentials masked):
  setting                          value
  -------------------------------  --------------------------------------------------------------------------------------------------------------------------
  lake                             demo
  lake-tables                      macro.economy,macro.macro-indicator,macro.economic-forecast,macro.labour-market,macro.fiscal-position,macro.region-economy
  mode.economy                     effective
  mode.macro-indicator             effective
  mode.economic-forecast           effective
  mode.labour-market               effective
  mode.fiscal-position             effective
  mode.region-economy              effective
  layout.economy.search            true
  …

# the changes (each prints what it did and exits 0, or says why it refused and exits 1):
$ drishti.py connector apply docs-notes.yaml          # with a literal password: refused
$ drishti.py connector apply docs-notes.yaml --test-first
$ drishti.py connector apply docs-notes.yaml          # lookback-days 10 -> 5
$ drishti.py connector history docs-notes
$ drishti.py connector disable macro-store
$ drishti.py connector delete macro-store
$ drishti.py connector delete docs-notes
```

`apply` takes the name from the file name (`--name` overrides), reads the file's current version and sends it as `If-Match`, so it is
safe in a GitOps job: a concurrent edit makes the job fail instead of overwriting it (`--if-match` pins the version you expect).
`disable … --confirm` goes ahead after the question above. `drishti.py server packs datasource get <pack>` shows a pack's connectors
(section 6) and exits 1 while one is not configured:

```
$ drishti.py server packs datasource get quote-demo      # a pack of your own: each connector it needs, and the one nothing defines is named
```

### 9.11 Where connectors are defined

A connector is a file: `<connectors-dir>/<name>.yaml` (the same keys everywhere: `plugin`, `enabled`, `kinds`, `settings`), or the template
of a pack or module that names it. Nothing in `application.yaml` or a profile defines one. The store a domain is read from is chosen by
the files in the folder: `config/connectors.examples/<store>/` holds one file per data domain for `postgres`, `duckdb`, `aerospike`,
`mongodb`, `iceberg`, `redis`, `files` and `cassandra`; point `DRISHTI_CONNECTORS_DIR` at that folder (read only, nothing is written) or
copy the files you want into `config/connectors/`.

**Admin → Packs → Data source** is a view of the pack's connectors with links to Admin → Connectors; the change calls are the connector API and
`drishti.py connector`.

### 9.12 Health and problems

- **Admin → Health** has a `connectors` block (count, failed, `badFiles` with the message, watch state, folder), and a
  pack row lists `connectors`, `connectorsDown` and `connectorsNotConfigured`. A bad file or a missing connector makes the overall
  status **degraded**.
- `GET /api/v1/admin/health` → `connectors.watch` is `WATCHING`, `POLLING`, `OFF` or `STOPPED: <reason>`; `sources[]` has each
  connector's health (`UP (engine: native)` for a Delta connector on the local disk).

| You see | Cause and fix |
|---|---|
| `unknown key 'x'` | Only `plugin`, `enabled`, `kinds`, `description`, `settings` (and `name`) at the top level; put plugin settings under `settings:`. |
| `'enabled' is true or false … not 'maybe'` | Write `true` or `false` (quotes are fine), or a `${VARIABLE:true}` placeholder. |
| `says name 'b' but the file name is the connector's name` | Rename the file, or delete the `name:` line. |
| `'password' refers to an environment variable that is not set` | Set the variable in the server's environment, or give a default for a non-secret value. The last good configuration keeps running. |
| `a credential is never written into a connector file` | Use `${ENV_VAR}` or `file:/path`. |
| `no plugin named 'x'` | The plugin is not installed; `drishti.py connector plugins` lists them. |
| A connector is `FAILED` | The plugin could not start; the message is the plugin's. **Test connection** shows it with a hint. It is retried by itself (*failed — next retry in Ns (attempt k)*, [above](#a-connector-that-fails-to-start-or-loses-its-connection-is-retried)); fix the cause and it starts, or press **Retry now**. |
| A Delta connector `DOWN: cannot reach …/data/delta/demo/macro` | No lake there: `drishti.py lake demo` (or point `root` / `DRISHTI_DELTA_ROOT` at your lake). |
| A Delta connector `DEGRADED: cannot read <kind> <date>: NoSuchFileException …` | A table was rewritten while the server read it (a `lake demo` or `lake build` run): it clears at the next reindex (about a minute); if not, *Admin → Caches* → purge that connector. |
| A file in the folder is ignored | Its name breaks the rule (listed on the page and in the log). |
| Edits are not picked up | `connectors-watch: off`, or `watch` is `STOPPED`; check Health and the log, or restart. |
| `DRS-1011` | A pack routes a kind to a connector with no file: create it ([9.6](#a-pack-names-a-connector-nobody-defined)). |

#### Health in one call

`GET /api/v1/admin/health` (Admin → Health) answers, in order:

| Field | Meaning |
|---|---|
| `status` | `UP`; `DEGRADED` (a connector is down or stale, one failed to start, or a pack has problems); `DOWN` (no connector is up) |
| `summary` | counts: `sources`, `sourcesDown`, `failedToStart`, `packs`, `packsWithProblems` |
| `sources[]` | one row per running connector: `status` (`UP` when `health` starts with `UP`, else `DOWN`), `health` text, `kinds`, `live`, `dated`, `search`, `reads` (`reads`, `found`, `notHeld`, `errors`, `lastError`, `lastErrorAt`, `lastOkAt`, `p50Ms`, `p99Ms`), `cache`, `lastUpdate` (when it last received new data; null for sources read on demand), `staleAfter` and `stale` (nothing new within the connector's `stale-after` setting, see [CONFIGURATION.md](../admin/CONFIGURATION.md#connector-settings-plugin-by-plugin)). Down connectors are listed first |
| `failedToStart` | connector name → error message |
| `packs[]` | each pack's `connectors`, `connectorsDown` (running but down), `connectorsOff` (switched off, or failed to start) |
| `overrides` | pack definitions overridden by a child pack |

```bash
curl -s http://localhost:18480/api/v1/admin/health | jq -r '.sources[] | select(.status=="DOWN") | "\(.name): \(.health)"'
curl -s http://localhost:18480/api/v1/admin/health | jq '.packs[] | {name, connectorsDown, connectorsOff}'
```

#### Every health text

| Connector | Health texts |
|---|---|
| `demo` | `UP` |
| `derived` | `UP (nothing computed yet)`, `UP`, `DOWN: <why the last computation failed>` |
| `file` | `UP`, `DOWN: no directory <root>` |
| `rest` | `UP` (a failed start is under `failedToStart`; `DOWN: not started` only before `start` has run) |
| `jdbc` | `UP`, `DOWN: not started`, `DOWN: <error> (reconnecting)` |
| `delta` | `UP`, `DOWN: cannot reach <root>/<domain>`, `DOWN: no Delta tables under <root>/<domain>` |
| `aerospike`, `postgres` (the lake plugin on a database lake) | as `delta`, with the reason: unreachable hosts or server, a refused login, a refused AP cluster |
| `kafka` | `DOWN: not started`, `UP (catching up)`, `UP`, `DOWN: no connection to the broker (reconnecting)`, `DOWN: <message> (retrying)`, `DOWN: <Exception>: <message> (reconnecting)` |
| `activemq` | `DOWN: not started`, `DOWN: connecting to <broker-url>`, `UP`, `DOWN: connection to the broker lost (reconnecting)`, `DOWN: <message> (reconnecting)`, `DOWN: <Exception>: <message> (reconnecting)`, `DOWN: <reason> (messages are not acknowledged and come again)`, `UP (state store over its budget: X of Y GB; the oldest entities are being evicted)`, `UP (state store over its budget: X of Y GB; nothing is dropped: raise state.max-gb or add disk)` |
| `rabbitmq` | `DOWN: not started`, `DOWN: <Exception>: <message> (retrying)`, `UP`, `DOWN: connection lost (recovering)`, `DOWN: consumer cancelled on <queue>`, and the same three state-store texts as `activemq` |
| `s3` | `UP`, `DOWN: <error> (retrying)` |
| `feed` | `UP`, `DOWN: <Exception>: <message>`, `DOWN: the feed returned no data (serving the last data)`, `DOWN: the feed returned no data` (`DOWN: not fetched yet` only before `start` has run: the first fetch is inside it) |

Every connector recovers without restarting Drishti, and every one starts even when its store is down (see
[Reconnecting and failures](DEVELOPER_GUIDE.md#1010-reconnecting-and-failures)).

#### Installed but not configured

Every plugin on the class path runs as itself unless it is switched off, except one used only through named
connectors. A plugin that cannot run without a setting (`kafka` needs `topics`, `feed` needs `feed`, `jdbc` needs
`url`), as itself or as a named connector, then logs

```text
source plugin kafka is installed but not configured (kafka needs settings.topics); it stays idle
```

and is **not** counted as a failure (nor listed under `/sources`). Other plugins missing a required setting (`rest`
without `base-url`, `s3` without `bucket`) fail to start and appear under `failedToStart`; the server still runs.

#### Caches and purging

`GET /api/v1/admin/caches` (Admin → Caches) lists the engine's cache and every connector that has one (real output,
shortened):

```json
[
  {"name": "engine", "type": "Layouts and shape fingerprints", "stats": {"layoutHitRate": 0.774, "fingerprints": 139, "layouts": 103}},
  {"name": "macro-store", "type": "Connector", "stats": {"timeTravel": 0, "partitions": 3, "tables": 1}},
  {"name": "ecb-fx-feed", "type": "Connector", "stats": {"series": 10, "observations": 640, "fetchedAt": "2026-10-01T01:35:09.770409225Z"}}
]
```

**Purge** (one connector, or **Purge all**) is safe at any time and is written to the audit log. What it does
depends on the connector:

| Connector | A purge |
|---|---|
| `delta` | drops cached partitions, latest versions and time-travel versions; the next reads go to storage |
| `kafka` | drops the memory cache and clears the disk cache; reads come back from Kafka by offset |
| `activemq`, `rabbitmq` | drops the memory cache only: the state store is the only copy and is never purged |
| `aerospike`, `postgres` | as `delta`: drops cached partitions and versions; the next reads go to the store |
| `s3` | drops cached reads and misses |
| `feed` | clears the data, then refetches now (a failed refetch leaves nothing to serve until the next good refresh) |

Purge after you correct data in place (a restated lake date) when you do not want to wait for `refresh-seconds`.

#### Disk state

| Folder | Whose | Can it be deleted? |
|---|---|---|
| `./data/state/<connector>` (`state.root`, `state.dir`) | ActiveMQ and RabbitMQ state stores | only deliberately, server stopped: it is the only copy of what the queues delivered |
| `./data/cache/<connector>` (`DRISHTI_CACHE_ROOT`, `disk-cache.dir`) | Kafka disk cache | yes: it starts empty on every run anyway (the topic is replayed) |

Put both on local disk, not a network share, and size them; the two work differently:

| | State store (ActiveMQ, RabbitMQ) | Kafka disk cache |
|---|---|---|
| What it keeps | the latest value of each entity (level compaction): size follows the entities held | every message of the day (FIFO compaction): size follows the messages |
| Budget | `state.max-gb` (10), per connector; past it `state.when-full`: `evict-oldest` (default) removes the entities written longest ago until under 90%, logged and counted in `evicted`; `warn` keeps everything and says so in health | `disk-cache.max-gb` (10); past it the oldest files are dropped |
| After a crash | nothing acknowledged is lost with `state.durability: sync` (default); `wal` can lose the last moments on a power loss; `none` up to the 32 MB write buffer | refilled from the topic (no write-ahead log) |
| Disk to plan | about twice `state.max-gb` (a compaction after an eviction briefly needs room), plus the 64 MB write-ahead log | `disk-cache.max-gb` |

`state.reset-at: "06:00"` clears a state store's disk daily (the memory cache and type-ahead keep what they hold), for
state that should start empty each day.

#### Timeouts

`drishti.sources.fetch-timeout` (10 s) bounds the **whole** read, across every connector tried in turn, not each one.
If a slow store sits in front of others (a REST service, a remote database), either raise it or move the slow store
later in the order (a route to the fast one). Raising it past 15 s also needs the console's `backend.timeout_seconds`
raised above it:

```yaml
drishti:
  sources:
    fetch-timeout: 20s
```

A read that runs over ends with `DRS-1004 timed out reading <kind>/<id>`; the connector's own timeouts
(`timeout-ms` for `rest`, `timeout-seconds` for `feed`, `read-timeout-ms` in the lake file's `database:` block for `aerospike`) should be at or below
it.

#### Capacity tips

- **Memory per connector**: `delta` `cache-mb` (512) of partitions; `kafka` `cache-mb` (256) plus about 0.4–0.5 GB
  per million entities for its index and type-ahead (estimated); `activemq`/`rabbitmq` `cache-mb` (128) plus a few
  hundred bytes per entity held (estimated); `aerospike` and `postgres` `columns-cache-mb` (default: the shared cache, 20 % of the heap) of promoted
  columns. Add them up across connectors when sizing the heap (`-Xmx`).
- **Database connections**: `pool-size` (20, the site default `drishti.db.pool.size`) per database connector, per server; the sum of the pools of all
  servers must fit the database's `max_connections` ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#148-capacity-figures-database-pools-and-bi-scale)).
- **Writing a database connector**: do not open connections yourself. Build a `ResourcePool` from `com.ash.drishtiplatform.api.pool` with
  `PoolSettings.resolve(ctx.settings())` (it reads `pool-size`, the site default and the other `pool-*` keys), borrow in a try-with-resources
  (`try (var lease = pool.borrow()) { ... }`) for one unit of work, `lease.invalidate()` on a broken connection, and return `pool.stats()` from
  `SourcePlugin.poolStats()` so Admin and Prometheus show it. For a driver with its own pool (MongoDB, Aerospike) map the same settings onto it. `ConnectionDisciplineTest`
  fails the build on a connection opened outside a try-with-resources and on a field that holds one; the JDBC plugin's `JdbcPool` is the model.
- **Background work**: `refresh-seconds` (10 for the lake plugin, whatever the store, with a search re-index every 6 × that),
  `rescan-seconds` (`file` 30, `s3` 60), `refresh-minutes` (feeds 60). Shorter means fresher search and more load on
  the store.
- **Read latency** per connector is in `reads.p50Ms` and `reads.p99Ms`; a high `notHeld` count on a connector early in
  the order means it is being asked for kinds or ids it does not have: give it `kinds:`.
- **Several servers** each read every Kafka topic in full and each need their own `client-id` (ActiveMQ) and their own
  queues (both message brokers).
- **Message-queue throughput**: with `state.durability: sync` (the default) each message waits for a disk sync, so a
  connector applies about one message per sync, typically thousands a second on an SSD. Put `state.root` on an SSD,
  split a heavy feed over several connectors (each has its own store), or use `wal` where the last moments before a
  power loss may be lost.

### 9.13 Decisions

- **A site file overrides a template key by key.** It holds only the keys the site changes, so a pack's next version still supplies every
  key the site did not touch; a file with no template of its name is a whole connector.
- **Kinds come from the pack's `routes:`**, optionally narrowed by the file's `kinds:`, rather than only from the file: the author of a
  pack knows which kind lives where, and the same connector can then serve several packs.
- **A union is declared by the connectors, not the pack.** `union: true` on each slice lets a site add a fourth source system by adding
  one file, with no change to the pack.
- **The file name is the identity**, so a rename is a different connector, and two files cannot disagree about a name.
- **A literal credential is refused at the authoring surfaces, but not when the file watcher meets one**, so a hand edit never takes a
  running connector down; it is flagged instead.
- **Unknown settings and kinds are warnings.** Plugins read free-form keys, and a connector may be created before its pack is loaded.
- **Reset, not delete, for a pack's connector**, so a deleted file does not silently reappear at the next start.
- **The server keeps nothing in the connector folder**: it holds only what the site wrote. An Admin edit is a row of the Drishti database
  (`drishti_override`), the same on every node.
- **Restarts drain.** A restart waits `connectors-drain` before closing the old instance so reads in flight finish; during that window
  and the new instance's start the connector's kinds are not served: their reads wait for the new instance (up to 30 s, then
  `DRS-1015`).

### 9.14 Connection pools

Every database connection a connector opens comes from a **pool** of a size you set, **20 by default**. The rules, which an architecture
test (`ConnectionDisciplineTest`) enforces on the source:

- **One unit of work, then back.** A connection is borrowed in a `try`-with-resources block for a query, a batch or a day's publish and
  returned at once, whatever happens (an exception, a timeout, a cancelled request). It is never held across a stream to a client, a
  wait on the network, a live subscription or a person's think-time, and no field of any class holds a `Connection`, `Statement` or
  `ResultSet`. A returned connection with an open transaction is rolled back and its auto-commit restored; a broken one is closed and
  replaced.
- **No statement runs for ever.** `statement-timeout` (default 5 minutes) is set on every connection (PostgreSQL `statement_timeout`).
- **Leaks are visible.** A connection borrowed longer than `pool-leak-threshold` (default 60 seconds) is logged once with the stack of
  the code that borrowed it, counted, and shown on the connector's page and Admin → Health; it goes back when the borrower finishes.
- **Waiting is bounded.** A caller waits `pool-connection-timeout` (default 10 seconds) for a free connection, then fails with a message
  that says how busy the pool is.

The settings are the same for every database connector, under its `settings:`; a connector that sets none inherits the **site
default**, `drishti.db.pool.*` in `application.yaml` ([CONFIGURATION.md](../admin/CONFIGURATION.md#drishtidbpool--database-connection-pools)).
The example files in `config/connectors.examples/` set none, so they follow the site.

Every setting of this part, with its type, default, environment variable, meaning and whether a change needs a restart, is in the one configuration document: [CONFIGURATION.md, every plugin's settings (the `pool-*` settings)](../admin/CONFIGURATION.md#every-plugin) (also at Help → Configuration in the console).

| Store | What is pooled | Notes |
|---|---|---|
| PostgreSQL / any JDBC ([POSTGRES_CONNECTOR.md](../../plugins/drishti-plugin-jdbc/README.md#connection-pool)) | JDBC connections, opened on first use | all settings above; the loader takes `--pool-size` |
| MongoDB ([MONGODB_CONNECTOR.md](../../plugins/drishti-plugin-mongodb/README.md#connection-pool)) | the driver's pool (`maxPoolSize`, `minPoolSize`, `maxWaitTime`) | the statement timeout is the socket read timeout |
| Redis ([REDIS_CONNECTOR.md](../../plugins/drishti-plugin-redis/README.md#connection-pool)) | Lettuce connections, each multiplexed | another is opened only when the open ones are busy (`pool-pipeline-depth`); `pool-max-lifetime` and `pool-connection-timeout` do not apply |
| Aerospike ([the Aerospike store](stores/aerospike.md)) | the client's pool **per node**, one client per cluster | the lake file's `database:` block; borrows are not timed |
| The identity database on PostgreSQL | a Hikari pool (`drishti.identity.database-pool-size`, else the site default) | leak detection is Hikari's |
| **SQLite** (the default identity database) and **DuckDB** | **not pooled** | see below |

**Why SQLite and DuckDB are exempt.** Both are embedded files opened inside the server process: no network, no server-side connection
limit, no idle timeout to meet, nothing a pool protects. SQLite allows one writer at a time whatever the number of connections, so the
identity database keeps a small fixed pool (8) on SQLite; a DuckDB connector's `pool-size` (default 4) is a limit on reads at once.
Both still close everything they open (try-with-resources; `ConnectionDisciplineTest` covers them) and appear on Admin with their reads
running and waiting, marked *embedded, not pooled*.

**Seeing it.** The connector's page (Admin → Connectors → the connector) has a *Connection pool* line: *4 of 20 in use, 2 idle, 6 open,
0 waiting, longest current borrow 2.3 s*, with a note when a borrow passed the leak threshold or callers gave up waiting. Admin → Health
shows the same in a column, the identity database below the connectors, and a red line when every connection is in use with callers
waiting, or a borrow was held past the threshold. `GET /api/v1/admin/health` carries it as `sources[].pool` and `identityPool` (real
output of the default SQLite identity database; a pool that cannot time borrows reports `longestBorrowMillis: -1`):

```json
"identityPool": { "type": "sqlite", "exempt": true, "max": 8, "open": 2, "inUse": 0, "idle": 2, "waiting": 0,
                  "longestBorrowMillis": -1, "leaksDetected": 0, "timeouts": 0 },
"poolsAttention": []
```

A connector's pool looks the same with `"type": "jdbc"` and `"exempt": false`. Prometheus has one series per connector (`connector`
and `type` labels): `drishti_db_pool_max`, `_open`, `_in_use`, `_idle`, `_waiting`, `_longest_borrow_seconds`, `_leaks` and `_timeouts`
([OPERATIONS_GUIDE.md, Monitoring](OPERATIONS_GUIDE.md#134-prometheus-grafana-and-the-suggested-alerts)).

What the log says when a borrow is held (from the pool's test, `pool-leak-threshold: 150ms`; the frames after the first two are the
borrower's):

```
WARNING: connection leak suspected in the pool-test pool: borrowed by thread main for 150 ms (pool-leak-threshold 150 ms); borrowed at
java.lang.Throwable: borrowed by main
	at com.ash.drishtiplatform.framework.common.pool.ResourcePool$Lease.<init>(ResourcePool.java:99)
	at com.ash.drishtiplatform.framework.common.pool.ResourcePool.borrow(ResourcePool.java:178)
	at com.ash.drishtiplatform.framework.plugin.jdbc.JdbcPoolTest.aConnectionHeldPastTheLeakThresholdIsCountedAndReleasedWhenClosed(JdbcPoolTest.java:204)
```

And when the pool is exhausted (`pool-size: 1`, `pool-connection-timeout: 250ms`):

```
no free connection in the pool-test pool within 250 ms (1 of 1 in use, 0 waiting, longest borrow 253 ms); raise pool-size or find what holds connections
```

Sizing the pools against the database's `max_connections` is in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#148-capacity-figures-database-pools-and-bi-scale); the symptoms and what to do are in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#212-things-that-failed-to-load-or-lost-their-connection).

### Status words, warnings and what the page tells you

The badge never says *running* for a connector that is not serving. **running** means up and healthy; **running, with a warning** means
up with something to read beside it (unreadable lines, or every dated folder is after today: *0 rows served for 2026-10-12: 'note'
holds 2099-01-05 to 2099-01-06, none on or before 2026-10-12*); **degraded** is a connector that serves but some of whose tables
cannot be read (its health starts `DEGRADED`, shown in full beside the badge: an Iceberg table moved after it was written, with the
`relocate` to copy); **down, retrying** is a connector that runs but reports DOWN or is
being retried; **failed**, **disabled** and **not started** keep their words. The list, the connector's page, a pack's *Data source*
panel and `drishti.py connector list|get` use the same words. The pages poll every 5 seconds: a connector's own page updates its status
as it starts, and the list and the Packs list offer a **Refresh** banner when something changed on disk, in the CLI or by another
administrator.

In the editor, a refused Save or Test shows its message in the bar beside **Save** (never below a long form), names the failing field,
focuses it and scrolls to it; **Save** is disabled and says *Saving…* while it works. Credential fields are masked while you type; a
literal credential is refused and **Test connection** says it did not try. **History** lists each kept version with the time in the
page's zone and hides Test and Save (restoring is its own button). A file connector made from a generated template says in its
description to set `root` (or the `DRISHTI_FILES_ROOT` environment variable); its page repeats it with the root now in effect.

### 9.15 Rules every connector README shares

Each plugin's README (`plugins/drishti-plugin-<x>/README.md`) holds that store's own facts; these rules are the same for all of them.

- **Packing.** A plugin is a module of the platform build (`drishti-plugin-<x>`), packed into the server jar with nothing to copy; a
  driver of your own goes into `lib/ext/`. A connector file in `config/connectors/` with `plugin: <x>` turns it on (ready-made files:
  `config/connectors.examples/`). Build, enabling and commands are in this section.
- **Commands.** In the READMEs, `drishti.py` stands for `python3.13 tools/drishti.py` (Windows `py -3.13 tools\drishti.py`), run from the
  Drishti folder (the repository root, or the install folder of a release).
- **Loader input.** Loader rows are one JSON line per entity per day, in the same files and folders as for every loader
  ([Loading, three ways](DATA_LAKE_GUIDE.md#3-loading-three-ways)).
- **Business dates come from outside the row**, by the same rules for every loader: [the load rules](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)
  and [the loader's options](DATA_LAKE_GUIDE.md#3-loading-three-ways).

## 10. TLS and the outbound proxy

Every connector that talks to a server over the network reads its TLS configuration from the same keys, under the
prefix `tls.`, and builds its secure connection with the same code (`com.ash.drishtiplatform.tools.net`, the Drishti Tools library, reached through `DrishtiTools` in the plugin API). You
learn the settings once: a private CA, a PKCS12 or JKS store, a PEM file pair for mutual TLS, hostname verification and
the rest work the same for every connector in the matrix below.

Behind a forward proxy, the same connectors also take the shared `proxy.*` settings ([DATA_GUIDE.md, the outbound proxy](#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers)); an `https://` target is tunnelled with `CONNECT` and keeps every `tls.*` setting described here.

This is the reference. The connector documents show complete configurations for their own protocols:
[Kafka](../../plugins/drishti-plugin-kafka/README.md#security-tls-sasl-and-confluent) (TLS, SASL, Confluent, Schema Registry),
[ActiveMQ](../../plugins/drishti-plugin-activemq/README.md#security) (`ssl://`), [RabbitMQ](../../plugins/drishti-plugin-rabbitmq/README.md#security) (`amqps://`,
client-certificate login), and for the rest see the [matrix](#connector-matrix) below, whose rows lead to each connector's Security
section. A plugin author who wants the module in a new connector reads
[the developer guide](DEVELOPER_GUIDE.md#108-tls-for-a-connector-the-shared-module).

### Connector matrix

Every connector with a network client reads these settings. This is what each does with them, and how that was checked.

| Connector | TLS is on when | Client certificate | `protocols` / `cipher-suites` | `verify-hostname: false` | Expiry in health | Checked against |
|---|---|---|---|---|---|---|
| [Kafka](../../plugins/drishti-plugin-kafka/README.md#security-tls-sasl-and-confluent) | `security.protocol: SSL` / `SASL_SSL` | yes | yes | yes | yes | a Kafka broker in Docker |
| [ActiveMQ](../../plugins/drishti-plugin-activemq/README.md#security) | `broker-url` has `ssl://` | yes | checked, not narrowed (JVM's) | yes | yes | ActiveMQ Classic in Docker |
| [RabbitMQ](../../plugins/drishti-plugin-rabbitmq/README.md#security) | `amqps://` | yes (also the log-in, `auth-mechanism: external`) | yes | yes | yes | RabbitMQ 4.1 in Docker |
| [Redis](../../plugins/drishti-plugin-redis/README.md#security-tls-and-credentials) | `rediss://` | yes | yes | yes (chain only) | yes | Redis 8.2 in Docker, `tls-auth-clients yes` |
| [REST](../../docs/connectors/types/rest/README.md#tls-for-the-rest-connector) | `https://` `base-url` | yes | yes | yes | yes | an HTTPS server in the test process |
| [Feeds](../../docs/connectors/types/feed/README.md#security) (a mirror) | `https://` `url` | yes | yes | yes | yes | an HTTPS server in the test process |
| [S3](../../plugins/drishti-plugin-s3/README.md#tls-for-the-s3-connector) | `https://` `endpoint` | yes | checked, not narrowed | **refused** (the AWS client always checks) | yes | an HTTPS stand-in S3 in the test process |
| [MongoDB](../../plugins/drishti-plugin-mongodb/README.md#security-tls-certificate-log-in-and-credentials) | `tls.enabled` or `tls=true` in the `uri` | yes (also the log-in, `auth-mechanism: x509`) | checked, not narrowed | yes | yes | MongoDB 7 in Docker, `requireTLS`, x.509 user |
| [PostgreSQL](../../plugins/drishti-plugin-jdbc/README.md#security-tls-and-credentials) (`jdbc:postgresql:`) | `tls.enabled` | yes (also the log-in, `cert` in `pg_hba.conf`) | yes | yes (`sslmode=require`) | yes | PostgreSQL 18 in Docker, `ssl=on` |
| [AI providers](ADMIN_GUIDE.md#271119-tls-the-same-block-as-the-connectors) (every `type:` in `config/ai`, the console's AI and MCP clients) | `https://` `base-url` | yes | yes (the console: `TLSv1.2` / `TLSv1.3`, OpenSSL cipher names; Bedrock: no) | yes (Bedrock: **refused**) | yes (`GET /api/v1/admin/ai`) | fake HTTPS servers with a test CA, mutual TLS and a CONNECT proxy tunnel, in Java and Python; the console reads PEM and PKCS12, not JKS |
| other JDBC drivers | not mapped: the driver's own options in the URL | | | | | documented only |
| [Aerospike](stores/aerospike.md) (the lake file's `database:` block) | `tls.enabled` | yes (also the log-in, `auth-mode: pki`) | yes | yes (no TLS name is given) | yes | unit tests of the wiring; the live check is a manual procedure (the server's TLS is Enterprise Edition) |
| [Cassandra](../../plugins/drishti-plugin-cassandra/README.md#security) (also ScyllaDB; Astra: its bundle) | `tls.enabled` | yes | yes | yes | yes | Cassandra 5 in Docker, `client_encryption_options` with `require_client_auth: true` |
| [Delta](../../plugins/drishti-plugin-lake/README.md#security-tls-and-credentials) | `https://` `s3.endpoint` | yes | yes | yes | yes | an HTTPS stand-in S3 in the test process |
| [Iceberg](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#security-tls-and-credentials) (REST catalog's object store) | `https://` `s3.endpoint` | yes | checked, not narrowed | **refused** | yes | an HTTPS stand-in S3 in the test process; refused with `catalog: hadoop` |

The rule is the same everywhere: `tls.*` against an address that is not TLS is a start-up error, never a silent downgrade, and a
wrong file or password stops the connector at start naming the setting and the file. Where a library has no hook for a
private CA, the connector says so at start and names the JVM truststore as the way out; that place is the REST catalog's own
connection (Iceberg).


### 10.1 The settings

All keys are connector settings (`settings:` of a pack connector or a site source), written with the prefix `tls.`.
Every one is optional.

| Key | Default | Meaning |
|---|---|---|
| `tls.enabled` | `false` | Use TLS. (A connector whose address already says so, such as `amqps://` or `ssl://`, or Kafka's `security.protocol: SSL`, uses TLS without it. Setting it to `true` against a plain address is a start-up error, not a silent downgrade.) |
| `tls.ca-file` | | Trust: a PEM file holding one or many CA certificates, or the PEM text itself (a value that contains `-----BEGIN` is taken as text, which suits a secret passed in an environment variable). |
| `tls.truststore` | | Trust: a PKCS12 or JKS truststore, by path. |
| `tls.truststore-password` / `tls.truststore-password-file` | none | Its password. |
| `tls.truststore-type` | detected | `PKCS12` or `JKS`; detected from the file when absent. |
| `tls.trust-jvm-default` | `true` when neither `ca-file` nor `truststore` is given, else `false` | Also trust the authorities the JVM trusts (the public CAs). `true` beside a `ca-file` or `truststore` merges them. |
| `tls.cert-file` | | Client identity: a PEM file with the certificate chain, leaf first. |
| `tls.key-file` | | Client identity: the PEM private key. PKCS#8, PKCS#1 RSA, SEC1 EC, or encrypted PKCS#8. |
| `tls.key-password` / `tls.key-password-file` | none | The password of an encrypted PEM key, or of the key inside a keystore (it defaults to the keystore password). |
| `tls.keystore` | | Client identity: a PKCS12 or JKS keystore, by path. Use this **or** `cert-file` with `key-file`, not both. |
| `tls.keystore-password` / `tls.keystore-password-file` | none | Its password. |
| `tls.keystore-type` | detected | `PKCS12` or `JKS`. |
| `tls.key-alias` | the only key | Which key of the keystore to present. |
| `tls.protocols` | `TLSv1.3,TLSv1.2` | Protocol versions offered, comma separated. A version the JVM does not support is refused at start. |
| `tls.cipher-suites` | the JVM's | Cipher suites, comma separated. |
| `tls.verify-hostname` | `true` | Check the server's name against its certificate. `false` logs a warning at every start. |
| `tls.insecure-trust-all` | `false` | Do not check the server certificate at all. Refused unless `DRISHTI_ALLOW_INSECURE_TLS=true` is in the environment. |

A connector with a second TLS endpoint of its own reads it under another prefix with the same keys (the Kafka
connector's Schema Registry uses `schema-registry.tls.*`).


### 10.2 What can be trusted

The connector trusts the **union** of whatever you give it.

| You give | The connector trusts |
|---|---|
| nothing | the JVM's authorities (the public CAs, plus anything in `javax.net.ssl.trustStore` / `-Djavax.net.ssl.trustStore`) |
| `tls.ca-file` | the certificates in that file only |
| `tls.truststore` | the certificates in that store only |
| `tls.ca-file` and `tls.truststore` | both, merged |
| any of the above and `tls.trust-jvm-default: true` | the above and the JVM's authorities |

Once you name your own authority, the public CAs are **not** trusted unless you add `trust-jvm-default: true`. That is
deliberate: a broker on a private CA should not be impersonated by any public one.

A CA bundle may hold one certificate or many, and intermediate authorities as well as roots:

```yaml
settings:
  tls.ca-file: /etc/drishti/tls/ca-bundle.pem      # several -----BEGIN CERTIFICATE----- blocks
```

The server certificate must chain to a certificate in the trusted set. Trusting the issuing (intermediate) CA is enough;
you do not need the root.


### 10.3 A client identity: mutual TLS

When the server asks the client for a certificate, give the connector an identity in one of two forms.

**PEM files** (the usual form with a private CA, cert-manager, Vault, Let's Encrypt):

```yaml
settings:
  tls.cert-file: /etc/drishti/tls/client.pem       # certificate, then any intermediates
  tls.key-file: /etc/drishti/tls/client.key        # the private key
  tls.key-password: "${CLIENT_KEY_PASSWORD}"       # only if the key is encrypted
```

The key may be written as any of these (the first line of the file says which):

| First line | Format | Made by |
|---|---|---|
| `-----BEGIN PRIVATE KEY-----` | PKCS#8, any algorithm | `openssl genpkey`, `openssl pkcs8 -topk8 -nocrypt`, cert-manager |
| `-----BEGIN ENCRYPTED PRIVATE KEY-----` | encrypted PKCS#8 (PBES2: PBKDF2 with AES-CBC, or the older PKCS#5/12 schemes the JVM knows) | `openssl pkcs8 -topk8 -passout …` |
| `-----BEGIN RSA PRIVATE KEY-----` | PKCS#1 RSA | `openssl rsa -traditional`, older tools |
| `-----BEGIN EC PRIVATE KEY-----` | SEC1 EC, with its curve | `openssl ecparam -genkey` |

An old OpenSSL-encrypted traditional key (it has a `Proc-Type: 4,ENCRYPTED` header) is not supported; the error shows the
command that converts it ([section 10.7](#107-making-and-converting-certificates-and-keys)).

**A keystore** (the usual form on a Java estate):

```yaml
settings:
  tls.keystore: /etc/drishti/tls/client.p12
  tls.keystore-password: "${CLIENT_KEYSTORE_PASSWORD}"
  tls.key-alias: drishti                           # only if the store holds more than one key
```

The connector checks that the key belongs to the certificate (it signs a challenge with the key and verifies it with the
certificate) before it connects, so a mismatched pair fails at start with both file names, not later with an opaque
handshake alert.


### 10.4 Passwords never go in a document

A password is read in one of two ways, and a connector document or a site YAML never contains the secret itself:

- **An environment placeholder:** `tls.keystore-password: "${CLIENT_KEYSTORE_PASSWORD}"`. A reference to a variable that is
  not set is a start-up error naming the variable (`${NAME:default}` gives a default).
- **A password file:** `tls.keystore-password-file: /run/secrets/keystore-password` reads the first line of the file, which
  is how Kubernetes and Docker secrets arrive. A missing file is an error naming the file.

Every `…-password` key has a `…-password-file` twin. The settings are not shown by the server's source list or by
Health.


### 10.5 Protocols, cipher suites, hostname verification

**Protocols.** `TLSv1.3,TLSv1.2` by default. Narrow it with `tls.protocols: TLSv1.3`. TLS 1.0 and 1.1 are disabled in
current JVMs and the connector does not re-enable them.

**Cipher suites.** The JVM's strong defaults are used unless you list suites in `tls.cipher-suites`. A suite the JVM does not
support is a start-up error, not silently ignored.

**Hostname verification** is on. The connector checks that the name you connect to (`kafka1.example.com`) is in the
certificate's subject alternative names (SAN). A certificate with only a Common Name and no SAN is not accepted by a
current JVM. The usual fixes, in order of preference: re-issue the broker certificate with the right names; connect by a
name the certificate carries; and last, `tls.verify-hostname: false`.

`tls.verify-hostname: false` keeps the chain check but not the name check, so anyone holding a certificate from a trusted
authority can impersonate the server. Drishti logs a warning at **every start** while it is off:

```
WARNING: TLS: tls.verify-hostname is false: the server's name is NOT checked against its certificate.
Anyone holding a certificate from a trusted authority can impersonate the server.
```


### 10.6 Insecure trust-all, for development only

`tls.insecure-trust-all: true` accepts any certificate. It exists for a laptop and a self-signed throwaway broker, and it
is refused unless the process environment says so:

```
tls.insecure-trust-all is refused: it switches certificate checking off, so anyone on the network can impersonate the
server. For development only, start the server with DRISHTI_ALLOW_INSECURE_TLS=true
```

With `DRISHTI_ALLOW_INSECURE_TLS=true` set it works and logs `TLS: tls.insecure-trust-all is ON: the server certificate
is NOT checked. Development only.` at every start. Never set the variable in production. (The Kafka connector does not
offer it, because the Kafka client builds its own TLS: trust the broker's CA with `tls.ca-file` instead.)


### 10.7 Making and converting certificates and keys

These are the commands used to produce the files the connectors read; the output below was captured from them.

**A private CA and a client certificate**

```
$ openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -subj "/CN=Example Internal CA" -days 3650
$ openssl req -newkey rsa:2048 -nodes -keyout client-pkcs8.key -out client.csr -subj "/CN=drishti"
$ openssl x509 -req -in client.csr -CA ca.pem -CAkey ca.key -CAcreateserial -out client.pem -days 365
  Certificate request self-signature ok
  subject=CN=drishti
```

A **server** certificate needs its names as SAN, or hostname verification fails:

```
$ openssl req -newkey rsa:2048 -nodes -keyout broker.key -out broker.csr -subj "/CN=kafka1.example.com" \
    -addext "subjectAltName=DNS:kafka1.example.com,DNS:kafka2.example.com,IP:10.0.0.11"
$ openssl x509 -req -in broker.csr -CA ca.pem -CAkey ca.key -CAcreateserial -out broker.pem -days 365 \
    -copy_extensions copy
```

**Between the key formats**

```
$ head -1 client-pkcs8.key
-----BEGIN PRIVATE KEY-----
$ openssl rsa -in client-pkcs8.key -traditional -out client-pkcs1.key        # PKCS#8 -> PKCS#1
writing RSA key          # first line: -----BEGIN RSA PRIVATE KEY-----
$ openssl pkcs8 -topk8 -in client-pkcs1.key -nocrypt -out client-pkcs8.key   # PKCS#1 -> PKCS#8
$ openssl pkcs8 -topk8 -in client-pkcs8.key -out client-enc.key -passout pass:s3cret   # encrypt
                         # first line: -----BEGIN ENCRYPTED PRIVATE KEY-----
$ openssl pkcs8 -topk8 -in legacy-encrypted.key -out client-pkcs8.key        # a Proc-Type: 4,ENCRYPTED key, converted
```

**PEM to PKCS12 and JKS**

```
$ openssl pkcs12 -export -in client.pem -inkey client-pkcs8.key -certfile ca.pem -name drishti -out client.p12 -passout pass:changeit
$ keytool -importkeystore -srckeystore client.p12 -srcstoretype PKCS12 -srcstorepass changeit \
    -destkeystore client.jks -deststoretype JKS -deststorepass changeit
$ keytool -list -keystore client.p12 -storepass changeit
Keystore type: PKCS12
Keystore provider: SUN

Your keystore contains 1 entry

drishti, Oct 10, 2026, PrivateKeyEntry,
Certificate fingerprint (SHA-256): 74:80:89:22:77:07:13:4B:6F:9A:72:7F:69:72:EC:08:73:74:72:C7:E9:45:7F:1A:91:C9:4E:B1:BA:C3:41:8F
```

A truststore from the CA certificate:

```
$ keytool -importcert -alias ca -file ca.pem -keystore truststore.p12 -storetype PKCS12 -storepass changeit -noprompt
Certificate was added to keystore
```

**PKCS12 back to PEM**

```
$ openssl pkcs12 -in client.p12 -passin pass:changeit -nokeys -out client-from-p12.pem    # the certificates
$ openssl pkcs12 -in client.p12 -passin pass:changeit -nocerts -nodes -out key-from-p12.pem   # the key (unencrypted)
```

(`-nodes` writes the key unencrypted; protect the file, `chmod 600`.) A JKS store becomes PKCS12 with `keytool
-importkeystore … -deststoretype PKCS12`, then the line above.

**Checking a pair and an expiry**

```
$ openssl x509 -in client.pem -noout -subject -enddate
subject=CN=drishti
notAfter=Oct 10 13:41:44 2027 GMT
$ openssl x509 -in client.pem -noout -pubkey | openssl md5        # the two digests must be equal
MD5(stdin)= dda642610a340a3c2c142705ec9765a7
$ openssl pkey -in client-pkcs8.key -pubout | openssl md5
MD5(stdin)= dda642610a340a3c2c142705ec9765a7
```


### 10.8 Start-up checks and their messages

The connector builds its TLS context when it starts, so a wrong file or password is a start-up error that names the
setting, the file and the reason, rather than an opaque failure at the first connection. Captured from a real run:

| Mistake | Message |
|---|---|
| a file that does not exist | `tls.ca-file '/etc/drishti/tls/nope.pem': file not found` |
| a PEM file with no certificate | `tls.ca-file '…': no certificate found (expected -----BEGIN CERTIFICATE-----)` |
| wrong keystore or truststore password | `tls.keystore '/etc/drishti/tls/client.p12': wrong password (tls.keystore-password), or the file is damaged` |
| a file that is not a key store | `tls.keystore '…': not a readable key store (tried PKCS12 and JKS): …` |
| an encrypted key without its password | `tls.key-file '…': the key is encrypted; set the key password (key-password or key-password-file)` |
| a wrong key password | `tls.key-file '…': cannot decrypt the key: wrong key password, or an unsupported encryption (…)` |
| a wrong key password inside a keystore | `tls.keystore '…': cannot recover the key 'drishti': wrong key password (tls.key-password; it defaults to the keystore password)` |
| a key for another certificate | `tls.key-file '…/ca.key' does not match the certificate in tls.cert-file '…/client.pem' (its first certificate, CN=drishti): the key is for another certificate. Compare: openssl x509 -noout -pubkey -in cert.pem \| openssl md5; openssl pkey -pubout -in key.pem \| openssl md5` |
| only one of the pair | `tls.cert-file is set but tls.key-file is not: a client identity needs both` |
| two identities | `keystore and tls.cert-file/tls.key-file both set: give the client identity one way` |
| an alias that is not there | `tls.key-alias 'zzz' is not in the keystore (aliases: [drishti])` |
| a truststore with no certificates | `tls.truststore '…': holds no certificates, so nothing would be trusted` |
| an unsupported protocol or cipher | `tls.protocols: 'SSLv9' is not supported by this JVM (supported: […])` |
| an unset environment variable | `tls.keystore-password: the environment variable CLIENT_KEYSTORE_PASSWORD is not set` |
| a missing password file | `tls.keystore-password-file '…': cannot read the password file (file not found)` |

These are not `DRS-` coded: they are connector start-up messages, shown in the log, in Admin → Packs → Data source →
Test connection and in the source's health text, like any other connector's configuration error.


### 10.9 Certificate expiry

At start the connector reads the expiry of every certificate it was given (the client chain and the CA bundle or
truststore; not the JVM's own authorities) and warns:

```
WARNING: TLS: certificate CN=drishti (tls.cert-file) EXPIRED on 2026-09-30; connections will fail
WARNING: TLS: certificate CN=drishti (tls.cert-file) expires in 12 days (2026-10-22)
WARNING: TLS: certificate CN=drishti (tls.cert-file) is not valid before 2026-12-01
```

The warning also reaches the operator without anyone reading the log: while the connector is up, the **health text** of the
source (Admin → Health and Admin → Packs → Data source) carries the soonest expiry once it is less than 30 days away:

```
UP (TLS certificate CN=drishti (tls.cert-file) expires in 12 days (2026-10-22))
```

It still starts with `UP`, so the source counts as up; the sentence is the nudge to rotate. An expired certificate is
warned about but not refused at start: the handshake will refuse it, with the server's reason.


### 10.10 Rotation

The files are read when the connector **starts**. To rotate a certificate, key, CA bundle or store:

1. Write the new files in place (or to new paths and change the setting). Keep the old CA in the bundle until every server
   has switched, so both the old and the new certificate are trusted during the changeover.
2. Restart the source: re-deploy the pack, or restart the server. The connector reconnects with the new material. The
   Kafka and message-queue connectors resume where they stopped (Kafka from its saved offsets; the queues from their own
   state store).
3. Check Health: `UP`, and no expiry sentence.

Do not delete the old files before the restart: a connector that reconnects after a network blip in the meantime reuses
what it loaded at start, but a start with a missing file is the error in [10.8](#108-start-up-checks-and-their-messages).


### 10.11 Troubleshooting

**Look at what the server sends** from the machine Drishti runs on:

```
$ openssl s_client -connect kafka1.example.com:9093 -servername kafka1.example.com -showcerts </dev/null
$ openssl s_client -connect kafka1.example.com:9093 -CAfile ca.pem -verify_return_error -verify_hostname kafka1.example.com </dev/null | grep -E "Verif|subject|issuer"
$ openssl s_client -connect kafka1.example.com:9093 -CAfile ca.pem -cert client.pem -key client-pkcs8.key </dev/null   # mutual TLS
```

`Verification: OK` with `-verify_hostname` means the chain and the name both pass. `Verify return code: 20 (unable to get
local issuer certificate)` means the CA you gave is not the issuer (or the chain is missing an intermediate).

| What you see | What it means | Fix |
|---|---|---|
| `PKIX path building failed: … unable to find valid certification path to requested target` | the server's certificate does not chain to anything trusted | add the issuing CA to `tls.ca-file` or the truststore; remember that naming your own CA drops the public ones (`trust-jvm-default: true` keeps them) |
| `No subject alternative DNS name matching kafka1.example.com found` (or `No subject alternative names present`) | the certificate does not carry the name you connect to | re-issue it with that name as a SAN, or connect by a name it carries; last resort `tls.verify-hostname: false` |
| `certificate_unknown` / `bad_certificate` from the server | the server does not trust the client certificate (mutual TLS) | the client certificate's CA must be in the server's truststore; check `tls.cert-file` includes the intermediates |
| `Received fatal alert: handshake_failure` | no protocol or cipher in common | check `tls.protocols` and `tls.cipher-suites` against the server's; a JVM older than the server's TLS 1.3-only setting |
| `Received fatal alert: certificate_required` / `peer not authenticated` | the server demands a client certificate and none was sent | set `tls.cert-file` and `tls.key-file`, or `tls.keystore` |
| `certificate has expired` / `NotAfter` | a certificate in the chain is past its date | rotate ([10.10](#1010-rotation)); the start-up warning named it |
| `Connection reset` right after connecting | the server expects TLS and the client sent plain text, or the reverse | check the address scheme and port (Kafka SSL listener, ActiveMQ `ssl://`, RabbitMQ 5671) |
| the start-up messages of [section 10.8](#108-start-up-checks-and-their-messages) | a file or a password | fix the named setting |

The JVM can log the whole handshake: start the server with `-Djavax.net.debug=ssl:handshake` for one run (it is verbose; do
not leave it on).


For plugin authors: the module is `com.ash.drishtiplatform.tools.net` (`TlsSettings`, `TlsContexts`, `TlsMaterial`) with `com.ash.drishtiplatform.tools.settings.Secrets`, from the
Drishti Tools library (`tools-net`, `tools-settings`; no Spring, no dependencies beyond the JDK). `com.ash.drishtiplatform.api.pluginkit.DrishtiTools` gives
them Drishti's names: the variable that allows an insecure trust, the site proxy's keys, the settings file. See
[DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#108-tls-for-a-connector-the-shared-module).

### Outbound HTTP proxy for connectors, AI providers and MCP servers

Some sites let a server reach the internet (or a vendor's API) only through a forward proxy. Drishti has **one mechanism** for that,
shared by every HTTP-based connector (REST, feeds, S3, Delta and Iceberg over S3, the Kafka schema registry), by the AI
providers and by the MCP clients. It is configured the same way everywhere, under the prefix `proxy.`, next to the shared `tls.*`
settings ([DATA_GUIDE.md section 10](#10-tls-and-the-outbound-proxy)). The code is `com.ash.drishtiplatform.tools.net` (`ProxySettings`, `SiteProxy`; the Drishti Tools library, Spring-free, like the TLS module); the console's
AI and MCP clients, which are Python, follow the same rules in `core/ai/proxy.py`.

Contents: [1](#proxy-1-the-settings) the settings · [2](#proxy-2-where-the-effective-proxy-comes-from) where the effective proxy comes from ·
[3](#proxy-3-the-site-default) the site default · [4](#proxy-4-the-no-proxy-list) the no-proxy list · [5](#proxy-5-https-targets-and-tls) https targets and TLS ·
[6](#proxy-6-credentials) credentials · [7](#proxy-7-what-each-connector-does) what each connector does · [8](#proxy-8-seeing-the-proxy-in-admin) seeing it in Admin ·
[9](#proxy-9-the-console-ai-and-mcp-clients) the console · [10](#proxy-10-what-is-not-covered) what is not covered · [11](#proxy-11-troubleshooting) troubleshooting ·
[12](#proxy-12-how-it-is-tested) how it is tested

#### Proxy 1. The settings

In a connector file the proxy is a `proxy:` block inside `settings:` (the file format flattens it to `proxy.url`, `proxy.username`, ...):

```yaml
# config/connectors/vendor-quotes.yaml
plugin: rest
kinds: [quote]
settings:
  base-url: https://api.vendor.example/v1
  proxy:
    url: http://proxy.corp.example:3128
    username: svc-drishti
    password: ${PROXY_PASSWORD}          # only an ${ENV} placeholder, or password-file: /run/secrets/proxy
    no-proxy: [intranet.example, .corp.example, 10.0.0.0/8]
```

| Setting | Default | Meaning |
|---|---|---|
| `proxy.url` | none | The proxy, `http://host:port` (a bare `host:port` means `http://`). Plain `http://` targets are forwarded through it; `https://` targets are tunnelled with `CONNECT`. Required when any other `proxy.*` key is given. |
| `proxy.username`, `proxy.password` | none | Basic proxy authentication. Give both or neither. The password is a secret: `${ENV}` placeholder only (a literal is refused, [Proxy 6](#proxy-6-credentials)); `proxy.password-file` reads the first line of a file. |
| `proxy.no-proxy` | none | Hosts that connect directly, bypassing the proxy ([Proxy 4](#proxy-4-the-no-proxy-list)). A YAML list or a comma list. |
| `proxy.enabled` | `true` | `false` switches the proxy off for this connector without deleting the block. |
| `proxy: none` | | The bare setting. This connector goes direct whatever the site default says. (`off`, `false` and `direct` mean the same.) |

Ready-made files: [`config/connectors.examples/other/rest-via-proxy.yaml`](../../config/connectors.examples/other/rest-via-proxy.yaml) and [`s3-via-proxy.yaml`](../../config/connectors.examples/other/s3-via-proxy.yaml) (a test keeps every example valid).

The same block works in the files of `config/ai/` and `config/mcp/` ([Proxy 9](#proxy-9-the-console-ai-and-mcp-clients)). The settings appear in the
connector form under **Proxy** for every plugin that speaks HTTP, and `drishti.py connector plugins rest` lists them.

The connection **to the proxy** is plain HTTP. A proxy that must itself be reached over TLS (`https://proxy`) is refused with a message that
says so; the JDK's HTTP client and the AWS clients Drishti uses cannot do it. This does not weaken anything for the target: an `https://` target is
tunnelled with `CONNECT`, so TLS is negotiated end to end with the target.

#### Proxy 2. Where the effective proxy comes from

For each connector, highest first:

1. the connector's own `proxy:` block, or `proxy: none` (direct);
2. the **site default**, `drishti.http.proxy.*` in `application.yaml` ([Proxy 3](#proxy-3-the-site-default));
3. the standard environment variables `HTTPS_PROXY`, `HTTP_PROXY` and `NO_PROXY`, only when the site asks with `drishti.http.proxy.from-environment: true`;
4. nothing: direct connections.

A connector's block replaces the site default **as a whole** (the settings are not merged); give the block its own `no-proxy`. The environment
variables are read by the target's scheme, as every tool does: `HTTPS_PROXY` for an `https://` address, `HTTP_PROXY` for `http://`. Credentials in
those variables (`http://user:pass@host:port`) are honoured and masked everywhere they could be shown. Admin shows which of the four applies
([section 8](#proxy-8-seeing-the-proxy-in-admin)); real values from the library:

```
connector:    {enabled=true, source=connector, sourceLabel=connector, url=http://proxy.corp.example:3128, username=svc-drishti, password=***, noProxy=[intranet.example, 10.0.0.0/8]}
site default: {enabled=true, source=site, sourceLabel=site default, url=http://proxy.corp.example:3128, username=null, password=null, noProxy=[]}
proxy: none:  {enabled=false, source=disabled, sourceLabel=disabled by the connector}
environment:  {enabled=true, source=environment, sourceLabel=environment (HTTPS_PROXY), url=http://envproxy.example:8080, username=bob, password=***, noProxy=[localhost, .local]}
```

#### Proxy 3. The site default

`application.yaml` (or the environment variables Spring maps to it) carries the site's proxy. It is **off** unless `url` is set or
`from-environment` is true:

```yaml
drishti:
  http:
    proxy:
      url: http://proxy.corp.example:3128       # DRISHTI_HTTP_PROXY_URL
      username: svc-drishti                     # DRISHTI_HTTP_PROXY_USERNAME
      password: ${DRISHTI_HTTP_PROXY_PASSWORD:}  # a placeholder (with an empty default); a literal in the file stops the server at start
      no-proxy: [localhost, .corp.example, 10.0.0.0/8]
      enabled: true                             # false keeps the settings but switches the proxy off
      from-environment: false                   # true: with no url, honour HTTPS_PROXY / HTTP_PROXY / NO_PROXY
```

Every setting of this part, with its type, default, environment variable, meaning and whether a change needs a restart, is in the one configuration document: [CONFIGURATION.md, `drishti.http`](../admin/CONFIGURATION.md#drishtihttp) (also at Help → Configuration in the console).

The site default is read once, when the server starts; a change needs a restart. A connector's own `proxy:` block is live like any other
connector setting (the file is applied within seconds). The server logs one line at start: `site HTTP proxy: ProxySettings[site default, proxy.corp.example:3128, user=svc-drishti, password=***]`
(or `off`). The console reads the same `DRISHTI_HTTP_PROXY_*` environment variables for its own AI and MCP clients.

#### Proxy 4. The no-proxy list

An entry is one of:

| Entry | Matches |
|---|---|
| `*` | every host (the proxy is never used) |
| `intranet.example` | that host and its sub-domains (`db.intranet.example`) |
| `.corp.example` or `*.corp.example` | the sub-domains, and the bare domain too (as `curl` does) |
| `10.1.2.3` | that address |
| `10.0.0.0/8`, `fd00::/8` | a block of addresses |
| `svc:8080` | the host `svc` (a port is ignored) |

Matching is case-insensitive. An address or block matches a target that is written as an address; **a host name is never resolved** to check it
against a block, because resolving would itself need the network. List the names too. The standard `NO_PROXY` variable uses the same entries, split on
commas.

#### Proxy 5. https targets and TLS

An `https://` target (the usual case for a vendor API, an S3 endpoint, an AI provider) is reached by sending `CONNECT host:443` to the proxy and then
speaking TLS **through the tunnel to the target**. So every `tls.*` setting of the connector keeps its meaning, unchanged: the private CA in
`tls.ca-file`, a client certificate for mutual TLS, the protocol versions, host-name verification. The proxy sees the target's name and port, never
the traffic. A target whose certificate is not trusted fails exactly as it does without a proxy (`PKIX path building failed`), which the tests check
through the tunnel. The proxy's own credentials go only to the proxy, in the `CONNECT` request, and are never sent to the target.

A proxy that inspects TLS (re-signs certificates) is a different matter: its signing CA must be in `tls.ca-file` or `tls.truststore`, like any
private CA.

#### Proxy 6. Credentials

* The proxy password is **never written in a file**. In a connector file it must be `${ENV}` (or `proxy.password-file`); saving a literal in Admin
  or through the API is refused: `settings.proxy.password: a credential is never written into a connector file`. A password inside the URL
  (`http://user:pw@proxy:3128`) is refused too, with a message that does not repeat it.
* Wherever the proxy is shown (the Admin connector page, the editor, the connection test, health, the API, the log) the username is shown and the
  password is `***`. Health strings and error messages carry the proxy's host and port, never a credential. The AI and MCP loaders refuse a literal
  `proxy.password` and say so without echoing it.
* Authentication is **Basic**. NTLM and Kerberos proxies are not supported ([Proxy 10](#proxy-10-what-is-not-covered)). The JDK refuses Basic credentials for a `CONNECT` tunnel by
  default (`jdk.http.auth.tunneling.disabledSchemes=Basic`); Drishti turns that restriction off in the server's JVM when a proxy with a login is
  configured, unless you set the property yourself. If you do set it to include `Basic`, https targets through a proxy that needs a login will fail with 407.

#### Proxy 7. What each connector does

| Connector | Through the proxy | How |
|---|---|---|
| [REST](../../docs/connectors/types/rest/README.md#outbound-proxy) | yes | the JDK HTTP client's proxy selector and authenticator |
| [Feeds](../../docs/connectors/types/feed/README.md#outbound-proxy) | yes, built-in feeds and a mirror `url` | same |
| [S3](../../plugins/drishti-plugin-s3/README.md#outbound-proxy) | yes, AWS and S3-compatible endpoints | the AWS SDK's proxy configuration; with a proxy the Apache HTTP client is used (the URL-connection client cannot answer a proxy's login when it tunnels https) |
| [Delta](../../plugins/drishti-plugin-lake/README.md#outbound-proxy) over S3 | yes | the SDK's proxy configuration |
| [Iceberg](../../plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md#outbound-proxy) over S3 / REST catalog | yes | the REST catalog's own client (`rest.client.proxy.*`), the S3 file IO (SDK proxy configuration), Hadoop `fs.s3a.proxy.*` for path tables |
| [Kafka](../../plugins/drishti-plugin-kafka/README.md#outbound-proxy) | the **schema registry** only (HTTP) | `HttpURLConnection` with the proxy and a per-connection authenticator. Brokers speak the Kafka protocol, not HTTP, and are not proxied |
| AI providers: OpenAI-compatible, Anthropic ([ADMIN_GUIDE.md › 27.1.2.1 Outbound proxy](ADMIN_GUIDE.md#27121-outbound-proxy)) | yes | the JDK HTTP client (server), `httpx` (console) |
| MCP Streamable HTTP clients ([ADMIN_GUIDE.md › 27.2.2.1 Outbound proxy](ADMIN_GUIDE.md#27221-outbound-proxy)) | yes | same |
| JDBC, Redis, MongoDB, Aerospike, Cassandra, ActiveMQ, RabbitMQ, files, DuckDB | no | not HTTP: they speak their own protocols (use a TCP-level route if the site needs one) |

When a connector's target is on the no-proxy list its health says so instead of claiming the proxy:
`UP (proxy proxy.corp.example:3128 not used for db.intranet.example: no-proxy)`. Otherwise it ends `... via proxy proxy.corp.example:3128 (connector)`
(or `(site default)`, `(environment)`).

#### Proxy 8. Seeing the proxy in Admin

**Admin → Connectors → a connector** has a **Proxy** row for every plugin that speaks HTTP: the effective proxy (`http://host:port`), the
username and `password ***`, the no-proxy list, and where it came from (*connector*, *site default*, *environment (HTTPS_PROXY)*, or *disabled by the
connector*). When the connector's target is on the no-proxy list it says the connector goes direct. A malformed block shows the problem in red.

The **editor** has a **Proxy** section in the Form tab with the same fields as the file, and a line above them with the effective proxy now, for example
*Effective proxy: http://proxy.corp.example:3128, from the site default; user svc-drishti, password \*\*\*; direct for .corp.example.* A literal
password is refused in the field before anything is saved, like any credential.

**Test connection** starts a throwaway instance with the proxy the connector would use, so the test goes through it, and says so: *The test went
through the connector proxy proxy.corp.example:3128.* (or *The test went direct: the proxy is configured but ... is on the no-proxy list*). A
failure of the proxy itself comes with a plain-words hint (407, refused CONNECT, unreachable). The API shape (`GET /api/v1/admin/connectors/{name}`
and `POST .../test`):

```json
"proxy": { "enabled": true, "source": "connector", "sourceLabel": "connector", "url": "http://proxy.corp.example:3128",
           "username": "svc-drishti", "password": "***", "noProxy": ["intranet.example", "10.0.0.0/8"],
           "target": "api.vendor.example", "viaProxy": true }
```

#### Proxy 9. The console, AI and MCP clients

`config/ai/*.yaml` (providers) and `config/mcp/*.yaml` (MCP servers) take the same block, read by both the server's Java clients and the console's
Python clients:

```yaml
# config/ai/openai.yaml
type: openai
base-url: https://api.openai.com
api-key: ${OPENAI_API_KEY}
proxy:
  url: http://proxy.corp.example:3128
  username: svc-drishti
  password: ${PROXY_PASSWORD}
  no-proxy: [localhost, .corp.example]
models:
  - name: fast
    id: gpt-4o-mini
```

`proxy: none` and the site default work as for connectors. In the server the site default is `drishti.http.proxy.*`; in the console it is the
environment variables `DRISHTI_HTTP_PROXY_URL`, `_USERNAME`, `_PASSWORD`, `_NO_PROXY`, `_ENABLED` and `_FROM_ENVIRONMENT` (the same ones Spring maps to
`drishti.http.proxy.*`, so one set configures both). The console's `httpx` clients do not pick up `HTTP_PROXY` / `HTTPS_PROXY`
from the environment by themselves, so that one setting controls it: set `DRISHTI_HTTP_PROXY_FROM_ENVIRONMENT=true` to take them from the
environment.

#### Proxy 10. What is not covered

* **A proxy reached over TLS** (`https://proxy`): refused with a message. The JDK client and the AWS SDK clients do not support it.
* **NTLM, Kerberos, Digest** proxy authentication: Basic only. (The Apache-based SDK clients could do NTLM; it is not wired.)
* **SOCKS** proxies: `http://` proxies only.
* **PAC files / automatic proxy discovery**.
* **Kafka brokers, JDBC, Redis, MongoDB, Aerospike, Cassandra, ActiveMQ, RabbitMQ**: not HTTP.
* **The server's own other HTTP clients** (the pack registry client, report e-mail, OIDC discovery and JWKS fetch, the collaboration bridge): they are
  not connectors; they use the JDK default (direct) and can be sent through a proxy only with the JVM's own `-Dhttps.proxyHost` family of options
  for those that honour them.
* The AI and MCP status answers (`GET /api/v1/admin/ai`) do not display the effective proxy (the connector pages do).
* Hadoop's S3A has no no-proxy list: the S3A proxy is set only when the endpoint is not on the connector's `no-proxy` list, and S3A reads `fs.s3a.proxy.*` once.
* Iceberg's REST catalog client takes a host and port from `rest.client.proxy.*` and has no no-proxy list; Drishti applies the proxy to the catalog only
  when its address is not on the connector's `no-proxy` list.

#### Proxy 11. Troubleshooting

| You see | It means | Fix |
|---|---|---|
| `the proxy proxy.corp.example:3128 refused the credentials (HTTP 407 Proxy Authentication Required): check proxy.username and proxy.password` | The proxy asked for a login and the one given was wrong (or none was given). JDK clients say `too many authentication attempts` after three tries; tunnelled https says `Unable to tunnel through proxy. Proxy returns "HTTP/1.1 407 Proxy Authentication Required"` | Check the username, and the environment variable or file behind `proxy.password`. Test it with `curl -x http://proxy:3128 --proxy-user svc:... https://target`. |
| `the proxy ... refused to open a tunnel (CONNECT) to the target: Unable to tunnel through proxy. Proxy returns "HTTP/1.1 403 Forbidden"` | The proxy does not allow `CONNECT` to that host or port | Ask the proxy's owner to allow the target, usually port 443; check for a custom port in the connector's address. |
| `cannot connect to the proxy 10.1.2.3:3128 (Connection refused)` | Nothing listens there, or a firewall drops it | Check `proxy.url` (host, port, `http://`), that the proxy is up and reachable from the Drishti server. |
| `cannot resolve the name proxy.corp.example (DNS)` | The server cannot resolve the proxy's name | Use the proxy's address, or fix the server's DNS. If the target's name is the one the proxy cannot resolve, the proxy returns 502 and the message names the target. |
| `PKIX path building failed` through a proxy | The target's certificate (or the proxy's re-signing certificate) is not trusted | `tls.ca-file` with the issuer of what the server presents; [DATA_GUIDE.md section 10](#10-tls-and-the-outbound-proxy). |
| `proxy.url: a proxy reached over TLS (https://) is not supported ...` | `proxy.url` starts with `https://` | Use `http://host:port`; https targets are still tunnelled. |
| `proxy.password must be an ${ENV_NAME} placeholder` / `a credential is never written into a connector file` | A literal password | Put it in an environment variable and write `${NAME}`. |
| A connector still connects directly | It is on a `no-proxy` list, says `proxy: none`, or its plugin does not speak HTTP | Admin → Connectors → the connector → **Proxy** row says which. |

Commands to try from the server's host: `curl -v -x http://proxy.corp.example:3128 https://api.vendor.example/` (a `407` here is the same 407),
`curl -v --proxytunnel -x http://proxy.corp.example:3128 https://api.vendor.example/` (the `CONNECT`).

#### Proxy 12. How it is tested

No test uses the internet. `FakeProxy` (`drishti-testkit`) is a small forward proxy on a local port: it forwards plain HTTP, tunnels `CONNECT`,
counts both, can demand Basic `Proxy-Authorization` (answering 407 otherwise) and can refuse `CONNECT`. Tests for REST, feeds, S3, Delta
(native S3 reader), Iceberg (S3 file IO and the S3A properties), the Kafka schema registry and the AI and MCP clients (Java and Python) check that
requests go through it with the right credentials, that an https target keeps its own TLS through the tunnel (and an untrusted one still fails), that
the no-proxy list bypasses it, that the site default is inherited and `proxy: none` overrides it, and that a literal password is refused. The server
tests check the masked Admin summary and the connection test; a Chromium test checks the connector page and the editor.

## Core pack

**The parties and the organisation every other pack builds on**, shipped by the **reference_data module**: counterparties (with their
country of risk and UEN), counterparty groups, issuers, central counterparties, legal entities, books, desks, traders, holiday calendars and
clearing accounts. Every page opens by its function word and an id:

| Type | Shows |
|---|---|
| `CPTY CP-ALDERSHOT <GO>` | a counterparty: its rating, sector, country of risk, group and identifiers |
| `GRP <id> <GO>` | a counterparty group and its members |
| `LE <id> <GO>` | a legal entity |
| `DESK <id> <GO>`, `BOOK <id> <GO>`, `TRDR <id> <GO>` | the organisation: a desk with its books and traders |
| `CAL <id> <GO>` | a holiday calendar |

The demo lake (`python tools/drishti.py lake demo`) loads sixty business days of every kind from the committed test data; a site loads its
own extracts by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)).

### Data retrieval

Every kind's data contract and example, where its data comes from and how it reaches the lake are generated into the pack's README: [*Data contracts*](../../modules/reference_data/packs/core/README.md#data-contracts) and [*Data retrieval*](../../modules/reference_data/packs/core/README.md#data-retrieval).

## Market data pack

**Curves, volatility surfaces, FX, equities, credit, inflation, commodities, fixings and bonds**, shipped by the **market_data module** (the
Market lens). Each kind is one function word:

| Type | Shows |
|---|---|
| `CRV <id> <GO>`, `REPO <id> <GO>` | an interest-rate or repo curve: its pillars and history |
| `FX FX-EURUSD <GO>`, `FXF <id> <GO>`, `FXV <id> <GO>` | an FX spot rate, forward curve or volatility surface |
| `EQ <id> <GO>`, `EQX <id> <GO>`, `DIV <id> <GO>`, `EQV <id> <GO>` | an equity, an index, a dividend curve, an equity volatility surface |
| `CDS <id> <GO>` | a credit curve |
| `INF <id> <GO>`, `INFC <id> <GO>` | an inflation index and curve |
| `CMD <id> <GO>`, `CMDC <id> <GO>`, `CMDV <id> <GO>` | a commodity, its forward curve and volatility surface |
| `FIX <id> <GO>` | a rate index and its fixings |
| `BND <id> <GO>` | a bond (the security master) |
| `CORR <id> <GO>` | a correlation matrix |

The demo lake loads sixty business days of every kind from the committed test data; the official sources a connector can read live when
switched on (ECB FX, US Treasury curves, SOFR and €STR fixings) are listed in the README's *Data retrieval*.

### Data retrieval

Every kind's data contract and example, where its data comes from and how it reaches the lake are generated into the pack's README: [*Data contracts*](../../modules/market_data/packs/market_data/README.md#data-contracts) and [*Data retrieval*](../../modules/market_data/packs/market_data/README.md#data-retrieval).

## Declared tables: point at a file (preview)

**Preview:** the endpoints and commands below are outside the 1.0 promise. An administrator approves **source roots** (folders of files; permission
`sources:declare:<root>` per role; see [ADMIN_GUIDE.md](ADMIN_GUIDE.md#232-source-roots-folders-users-may-read-external-tables-from)); a person with the permission declares a **personal table**
(`personal:<name>`, in their catalogue and nobody else's) over one file under a root, and an administrator may publish a **shared** one. The file stays
where it is and is read in place (Parquet, CSV, JSON Lines, each optionally `.gz`; see the Admin guide for folders, globs and Delta or Iceberg
folders). The steps:

1. **Roots.** `drishti.py data roots` lists the roots you may use (name and description; never a folder).
2. **Inspect.** `drishti.py data inspect <root> <path> --rows 5` shows the columns found, a type for each (`string`, `integer`, `decimal`, `boolean`,
   `date`, `timestamp`) and a typed preview. A path is always given under the root; `..`, an absolute path, `~` and a scheme are refused in words.
3. **Declare.** `drishti.py data declare sales files sales.csv --type qty=string --says "one row per sale"` keeps the types (nothing is inferred
   at query time). `--shared` publishes a shared table (administrators); `--replace` edits one.
4. **Use it.** The table is `personal:sales` in the pivot and the BI designers, for its owner only; `drishti.py data tables` lists yours and the shared
   ones, `drishti.py data tables sales` shows its first rows.
5. **Refresh.** `drishti.py data refresh sales` reads the file again. A new column is offered, never added silently; a removed or retyped column marks
   the table drifted, the words name the column and the file, and a query that uses it is refused while the rest still runs. `--accept` takes the
   file's columns as they are now.
6. **Delete.** `drishti.py data drop sales` removes the declaration; the file is never touched.

**A file from your computer.** Drop it on **My data**, or choose it in step 1 of **Add data** (`drishti.py data` reads the same space by the root name `personal`):
the file is streamed to your own **upload space** (the root `personal`, visible to you only, 200 MB a file and 2 GB in all unless your administrator set
other limits), then read like any file under a root, so the steps below carry on from the types. A refusal (too big, over your space, a name or content that is
not a table file) is said in words and nothing is kept. A file no table of yours reads for 90 days gets a notice with the day it will be deleted (30 days
later); declare a table on it to keep it, or delete it yourself (`DELETE /api/v1/uploads/{name}`). The limits, retention and the cluster rule are in the
[ADMIN_GUIDE.md](ADMIN_GUIDE.md#233-upload-space-a-persons-own-files).

**In the browser.** **My data** (Views menu, `/data/mine`) lists your declared tables with their drift in words, and **Add data** opens the one drawer in four
steps: bring a file or pick a root and type the file's path under it, check the columns found and set a type where the guess is wrong (a typed preview shows the rows),
name the table (personal; an administrator may choose shared), then read the result in words. The same drawer opens from the Rūpaka designer's Fields pane
(click it, press Enter, or drop a file on the pane: there the drawer offers the file's name to look for under the root you pick), and
the new table is in the pane at once. A report that reads a personal table shows a **personal data** mark to you; anyone else sees a refusal in words and no
numbers (the table is private to the person who declared it; ask a steward to publish it as a shared table).

The HTTP routes are in [API_REFERENCE.md](API_REFERENCE.md#230-declared-tables-over-files-preview); the commands in
[CLI_REFERENCE.md](CLI_REFERENCE.md#data-roots-inspect-declare-tables-refresh-drop-declared-tables-preview). Limits: `drishti.sources.max-file-mb` (200)
and `drishti.sources.max-user-mb` (2048) per person.

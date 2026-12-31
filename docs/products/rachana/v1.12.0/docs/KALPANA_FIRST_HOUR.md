<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Kalpana Kit: your data in the first hour

In one hour you put your own database and one of your HTTP services behind the Kit, describe them so the model can use them, and see
that each person reads only their own rows. Nothing else is needed: no Drishti, no lake, no network beyond this computer. Every
command below is shown with the output it really gives, and every file it leaves behind is shown in full.

**What you get.** One file, `kalpana-data.yaml`, declares your sources (a SQL database, a REST service) and your tables. The Kit
serves those tables through the Data Protocol (the same protocol `<rachana-view>` and the boards read), and tells the model each
table's shape from the same file: names, types, units and words, never a row.

| Minutes | Step | Browser | Command | File |
|---|---|---|---|---|
| 0–10 | [Unzip, check, start with the sample data](#0-to-10-minutes-unzip-check-start-with-the-sample-data) | sign-in, one ask, a board (the Starter) | `seed_ledger.py` | the guide's ledger |
| 10–20 | [Point at your database](#10-to-20-minutes-point-at-your-database) | the tables document at `{base}/tables` | `data introspect` | the drafted `kalpana-data.yaml` |
| 20–30 | [Declare: words, units, key, masks, the row rule](#20-to-30-minutes-declare-words-units-key-masks-the-row-rule) | the schema of one table | `data check` | the edited file |
| 30–40 | [Ask a question over your table](#30-to-40-minutes-ask-a-question-over-your-table) | describe, check, publish; the board | `data query` | the Sutra the board holds |
| 40–50 | [Add a REST source with the person's token](#40-to-50-minutes-add-a-rest-source-with-the-persons-token) | a second table, read with the person's own credentials | `data check --as` | the `rest` source |
| 50–60 | [Rights and the log](#50-to-60-minutes-rights-and-the-log) | a second person: different rows | the read log | `auth:` and `row-rule:` |

Then: [what the model saw](#what-the-model-saw), [limits](#limits), [another database](#another-database), [moving to
Studio](#moving-to-studio).

## Before you start

| You need | Check |
|---|---|
| Python 3.10 or later (3.13 recommended) | `python --version` (Windows: `py -3.13 --version`) |
| PyYAML, which the Kit already uses | `python -c "import yaml"` (install it from your own package index if it fails) |
| This repository, unzipped or cloned | the folder `examples/kalpana-data` exists |

Every command runs in `examples/kalpana-data`. On Windows write `py -3.13` where this page writes `python`, and `set` where it writes
`export`. Tell Python where the Rachana package is (a wheel installed with pip needs nothing):

```bash
cd examples/kalpana-data
export PYTHONPATH="$PWD/../../python/src"
```

## 0 to 10 minutes: unzip, check, start with the sample data

If you start from the Starter (the GenUI sample application), unzip it, run `python run.py`, sign in as `admin` and ask one question
from the gallery: a board appears, built from the Starter's own sample data (its README walks through it). The rest of this page is the
same Kit with **your** data. The guide brings its own database, so you can follow every step before you touch a real one: a small
SQLite ledger of open positions on three desks (synthetic and fictional).

```console
$ python seed_ledger.py
wrote ledger.db: 10 positions on 3 desks
```

The ledger is `ledger.db` beside the script: one table `POSITIONS` and one view `DESK_TOTALS`.

## 10 to 20 minutes: point at your database

`data introspect` drafts the table declarations from the database's catalogue. It asks the database to describe
`SELECT * FROM <table> WHERE 1=0`, so it reads **zero rows**. Start from a file that names only the source (the guide's file already
declares it; for your own database, copy the `sources:` part and change it):

```console
$ python -m drishti_rachana data introspect kalpana-data.yaml --source ledger --table POSITIONS
# Drafted by `data introspect` from source ledger. Edit before use: words, units, key, masks and whose rows
# each reader sees (a row-rule over the caller's claims, or everyone: true). Undeclared columns are never read.
tables:
  positions:
    source: ledger
    table: POSITIONS
    key: []                 # the column(s) naming one row
    title: Positions
    in_words: ""            # one line for people and the model
    everyone: false         # true: every signed-in reader sees every row; or replace with a row-rule
    columns:
      - { name: POSITION_ID, type: integer }
      - { name: DESK, type: string }
      - { name: BOOK, type: string }
      - { name: INSTRUMENT, type: string }
      - { name: CLIENT_NAME, type: string }
      - { name: NOTIONAL, type: decimal, scale: 2 }
      - { name: CURRENCY, type: string }
      - { name: AS_OF, type: date }
```

The draft is a starting point, not a declaration: it has no key, no words, and `everyone: false`, so the table will not load until
you say whose rows each reader sees (the next step). For SQLite, leave out `--table` to draft every table and view; for another
database name the tables.

With the declaration in place (next step) start the guide's host. It serves the tables under `/rdp/data` with a demo sign-in of two
people, `ana` (desk RATES) and `ben` (desks FX and CREDIT, and allowed to see client names). In your application the same three lines
go into your Flask or FastAPI app: `sources.load`, `found.install(host)`, `host.set_caller(your_sign_in)`.

```console
$ python pricing_service.py --port 19611 &
pricing service listening on http://127.0.0.1:19611/api
$ python serve.py --port 19610 &
kalpana data host on http://127.0.0.1:19610/rdp/data (2 tables)
```

Open `http://127.0.0.1:19610/rdp/data/tables` and sign in as `ana` (password `ana-demo`; demo credentials, never real ones). The
browser shows the tables document:

<!-- browser: GET /rdp/data/tables as ana -->
```json
{
  "tables": [
    {"name": "positions", "title": "Positions", "key": ["POSITION_ID"], "can": ["page", "sort", "filter", "offset", "count", "group"]},
    {"name": "quotes", "title": "Quotes", "key": ["SYMBOL"], "can": ["page", "sort", "filter", "offset", "count", "group"]}
  ]
}
```

## 20 to 30 minutes: declare: words, units, key, masks, the row rule

Edit the draft into the declaration. What each part does:

- `key`: the column(s) naming one row; pages are stable by it.
- `title`, `in_words`, `label`, `unit`, `fmt`, `hint`: words for people and for the model.
- `mask: pii`: the column is hidden from every reader whose `unmask` claim does not list `pii`; it is never read for them, its cells are
  sent as masked (`masks:` gives the reason in words).
- `row-rule`: a filter over the table's columns, with `{caller: <claim>}` where the signed-in person's claim goes; it is added to every
  read. A claim the person lacks, or holds empty (an empty or blank text, a list of none), matches no row. A table read with a service
  account must have a row rule, or say `everyone: true`; otherwise it does not load.
- `limits`: rows per page and the query time.

The guide's file, `kalpana-data.yaml`, in full:

<!-- file: kalpana-data.yaml -->
```yaml
# Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved.
# The first-hour guide's declaration (docs/KALPANA_FIRST_HOUR.md): one SQL source (the guide's own SQLite ledger) and one REST source
# (the stand-in pricing service on loopback). Names and shapes only: never a row, never a secret.
masks:
  pii: Client names are shown to the client-data team only
sources:
  ledger:
    kind: sql
    driver: sqlite3
    database: ledger.db                # read from this file's folder; opened read only
    auth: { mode: service, account: app_reader }
  pricing:
    kind: rest
    base-url: http://127.0.0.1:19611/api
    timeout-ms: 1500
    auth: { mode: caller, forward: [Authorization] }     # the person's own credentials, only to this origin
tables:
  positions:
    source: ledger
    table: POSITIONS
    key: [POSITION_ID]
    title: Positions
    in_words: One row per open position at the end of the business day, with its desk, book, client and notional.
    row-rule: { op: in, args: [ { col: DESK }, { caller: desks } ] }     # each reader sees the desks they are entitled to
    columns:
      - { name: POSITION_ID, type: integer, label: Position }
      - { name: DESK, type: string }
      - { name: BOOK, type: string }
      - { name: INSTRUMENT, type: string }
      - { name: CLIENT_NAME, type: string, mask: pii }
      - { name: NOTIONAL, type: decimal, scale: 2, fmt: amount0, hint: in the position's own currency }
      - { name: CURRENCY, type: string }
      - { name: AS_OF, type: date, label: As of }
    limits: { pageRows: 1000, queryMs: 5000 }
  quotes:
    source: pricing
    get: /quotes
    rows-at: data.items
    params: { SYMBOL: symbol }           # an equality on SYMBOL is sent to the service as ?symbol=
    key: [SYMBOL]
    title: Quotes
    in_words: The latest bid and ask per instrument from the pricing service, end of day.
    columns:
      - { name: SYMBOL, type: string }
      - { name: BID, type: decimal }
      - { name: ASK, type: decimal }
      - { name: AS_OF, type: timestamp, label: As of }
```

`data check` reads the file the way the host does: each source and table, on or off with the reason, the live shape (zero rows
read), whether read only is enforced, whose rights, the masks and the limits:

```console
$ python -m drishti_rachana data check kalpana-data.yaml
kalpana-data.yaml: 2 source(s), 2 table(s)
source ledger (sql, sqlite3): on; read-only: enforced by the session; auth: service account app_reader
source pricing (rest, http://127.0.0.1:19611/api): on; read-only: enforced: GET only; auth: the caller's own rights (forwards Authorization)
table positions (ledger): on; shape: 8 declared columns found; rows: row-rule over DESK; masks: CLIENT_NAME (pii); limits: pageRows 1000, queryMs 5000
table quotes (pricing): on; shape: checked at each read (REST); rows: the service's own (caller mode); masks: none; limits: pageRows 1000, queryMs 5000
```

`read-only: enforced by the session` means the connection itself refuses writes (SQLite opens the file read only). For a database
whose driver cannot say so, `data check` says `by grants only (cannot be verified)`: the real boundary is then a database account with
read grants only. It never tries a write to find out.

The schema of one table, as `ana` (`http://127.0.0.1:19610/rdp/data/tables/positions`): the client name is masked for her, and `can`
says what the table answers (never `write`):

<!-- browser: GET /rdp/data/tables/positions as ana -->
```json
{
  "name": "positions",
  "columns": [
    {"name": "POSITION_ID", "type": "integer", "label": "Position"},
    {"name": "DESK", "type": "string"},
    {"name": "BOOK", "type": "string"},
    {"name": "INSTRUMENT", "type": "string"},
    {"name": "CLIENT_NAME", "type": "string", "masked": true, "maskReason": "pii"},
    {"name": "NOTIONAL", "type": "decimal", "scale": 2, "fmt": "amount0", "hint": "in the position's own currency"},
    {"name": "CURRENCY", "type": "string"},
    {"name": "AS_OF", "type": "date", "label": "As of"}
  ],
  "can": ["page", "sort", "filter", "offset", "count", "group"],
  "limits": {"pageRows": 1000, "queryMs": 5000, "filterDepth": 32, "inList": 10000, "groups": 10000},
  "title": "Positions",
  "key": ["POSITION_ID"],
  "version": {"epoch": "71b6", "seq": 0}
}
```

## 30 to 40 minutes: ask a question over your table

`data query` reads one page as a named person, through the same reader the host uses. Nobody sends SQL: the request is the protocol's
query tree, and the Kit writes one parametrised `SELECT` from it (values are always bound parameters, names come only from your file):

```console
$ python -m drishti_rachana data query kalpana-data.yaml positions --as ana --claim desks=RATES --sort=-NOTIONAL --limit 3
{
  "table": "positions",
  "columns": ["POSITION_ID", "DESK", "BOOK", "INSTRUMENT", "CLIENT_NAME", "NOTIONAL", "CURRENCY", "AS_OF"],
  "values": [
    [1010, "RATES", "RATES-NY-1", "SOFR 5Y swap", {"$masked": true, "reason": "pii"}, "50000000.00", "USD", "2026-12-28"],
    [1002, "RATES", "RATES-NY-1", "UST 2Y", {"$masked": true, "reason": "pii"}, "40000000.00", "USD", "2026-12-28"],
    [1001, "RATES", "RATES-NY-1", "UST 10Y", {"$masked": true, "reason": "pii"}, "25000000.00", "USD", "2026-12-28"]
  ],
  "total": 4,
  "next": "2954892823:3",
  "version": {"epoch": "faaa", "seq": 0}
}
```

The same page in the browser (`http://127.0.0.1:19610/rdp/data/tables/positions/rows?sort=-NOTIONAL&limit=3`):

<!-- browser: GET /rdp/data/tables/positions/rows?sort=-NOTIONAL&limit=3 as ana -->
```json
{
  "table": "positions",
  "columns": ["POSITION_ID", "DESK", "BOOK", "INSTRUMENT", "CLIENT_NAME", "NOTIONAL", "CURRENCY", "AS_OF"],
  "values": [
    [1010, "RATES", "RATES-NY-1", "SOFR 5Y swap", {"$masked": true, "reason": "pii"}, "50000000.00", "USD", "2026-12-28"],
    [1002, "RATES", "RATES-NY-1", "UST 2Y", {"$masked": true, "reason": "pii"}, "40000000.00", "USD", "2026-12-28"],
    [1001, "RATES", "RATES-NY-1", "UST 10Y", {"$masked": true, "reason": "pii"}, "25000000.00", "USD", "2026-12-28"]
  ],
  "total": 4,
  "next": "2954892823:3",
  "version": {"epoch": "71b6", "seq": 0}
}
```

In the Starter the activity side bar shows the agent's three steps over this table: `describe_data` (the shape, from your file), then
`check_sutra`, then `publish_ui`; the board it publishes holds a Sutra like this one, and the board's page reads the rows itself, as the
person looking at it (rows never pass through the model):

<!-- file: positions.sutra.yaml -->
```yaml
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
# Drishti Rachana. Proprietary: see the LICENSE file at the root of this repository.
# Synthetic demo content: fictional desks, clients and figures. The board of the first-hour guide (docs/KALPANA_FIRST_HOUR.md).
rachana: 1.9
sutra: positions-board
version: 1
title: { id: "'Positions by desk'" }
description: The open positions this reader may see, by desk, read from the ledger through the Kit's data sources.
data:
  positions: { table: positions, key: [POSITION_ID] }
panels:
  - { id: count, kind: metric, label: Positions, span: 4, value: "count($.positions)", fmt: amount0 }
  - { id: by-desk, kind: hbar, title: Notional by desk, span: 8,
      rows: "group($.positions, 'DESK', 'NOTIONAL')", label: label, value: value, fmt: amount0 }
  - id: book
    kind: table
    title: "Positions (${size($.positions)})"
    rows: "$.positions"
    span: 12
    columns:
      - { label: Position, bind: "@.POSITION_ID" }
      - { label: Desk, bind: "@.DESK" }
      - { label: Instrument, bind: "@.INSTRUMENT" }
      - { label: Client, bind: "@.CLIENT_NAME" }
      - { label: Notional, bind: "@.NOTIONAL", fmt: amount0 }
      - { label: Currency, bind: "@.CURRENCY" }
```

## 40 to 50 minutes: add a REST source with the person's token

A REST source is read with `GET` only. With `auth: {mode: caller, forward: [Authorization]}` the person's own credentials are passed on,
only the headers named and only to that source's address; the service applies its own rights. `params` turns an equality on a column
into a query parameter (`SYMBOL == 'EURUSD'` becomes `?symbol=EURUSD`); everything else is computed by the host on the answer, which is
refused, never cut, when it is larger than the limit.

The host hands the request's headers to the Kit as `caller["headers"]`. Pass only the headers a source forwards (here `Authorization`),
never the whole request's. `headers` is a reserved claim name: a `row-rule` or `unmask-claim` that names it is refused. A request
that lacks a header the source forwards is refused (`rdp.auth.required`); it is never read with anything else, a `token-env` included.
The byte limit counts the bytes the service sent, over all pages.

```yaml
  pricing:
    kind: rest
    base-url: http://127.0.0.1:19611/api
    timeout-ms: 1500
    auth: { mode: caller, forward: [Authorization] }     # the person's own credentials, only to this origin
```

`data check --as` also reads one page of every table as that person (here with ana's own `Authorization` header, as her browser sends
it):

```console
$ python -m drishti_rachana data check kalpana-data.yaml --as ana --claim desks=RATES --header "Authorization: Basic YW5hOmFuYS1kZW1v"
kalpana-data.yaml: 2 source(s), 2 table(s)
source ledger (sql, sqlite3): on; read-only: enforced by the session; auth: service account app_reader
source pricing (rest, http://127.0.0.1:19611/api): on; read-only: enforced: GET only; auth: the caller's own rights (forwards Authorization)
table positions (ledger): on; shape: 8 declared columns found; rows: row-rule over DESK; masks: CLIENT_NAME (pii); limits: pageRows 1000, queryMs 5000
  as ana: 4 row(s) readable
table quotes (pricing): on; shape: checked at each read (REST); rows: the service's own (caller mode); masks: none; limits: pageRows 1000, queryMs 5000
  as ana: 5 row(s) readable
```

In the browser (`http://127.0.0.1:19610/rdp/data/tables/quotes/rows`), signed in as ana:

<!-- browser: GET /rdp/data/tables/quotes/rows as ana -->
```json
{
  "table": "quotes",
  "version": {"epoch": "d14e", "seq": 0},
  "columns": ["SYMBOL", "BID", "ASK", "AS_OF"],
  "values": [
    ["EURUSD", "1.0412", "1.0414", "2026-12-28T21:00:00.000Z"],
    ["GBPUSD", "1.2533", "1.2536", "2026-12-28T21:00:00.000Z"],
    ["USDJPY", "157.21", "157.24", "2026-12-28T21:00:00.000Z"],
    ["UST 10Y", "98.4375", "98.4531", "2026-12-28T21:00:00.000Z"],
    ["UST 2Y", "99.8125", "99.8203", "2026-12-28T21:00:00.000Z"]
  ],
  "total": 5
}
```

## 50 to 60 minutes: rights and the log

Sign in as `ben` (open a private window, password `ben-demo`) and read the same page: other desks, and client names, since `ben` may
see them. Same board, different rows; a row outside a person's desks is answered exactly as a row that does not exist.

<!-- browser: GET /rdp/data/tables/positions/rows?sort=-NOTIONAL&limit=3 as ben -->
```json
{
  "table": "positions",
  "columns": ["POSITION_ID", "DESK", "BOOK", "INSTRUMENT", "CLIENT_NAME", "NOTIONAL", "CURRENCY", "AS_OF"],
  "values": [
    [1005, "FX", "FX-FWD-1", "USDJPY 3M", "Cedar Trading", "15000000.00", "USD", "2026-12-28"],
    [1007, "CREDIT", "CRD-IG-1", "ACME 5Y CDS", "Pine Street Pension", "10000000.00", "USD", "2026-12-28"],
    [1004, "FX", "FX-SPOT-1", "EURUSD", "Harbor Mutual", "8000000.00", "EUR", "2026-12-28"]
  ],
  "total": 6,
  "next": "2954892823:3",
  "version": {"epoch": "71b6", "seq": 0}
}
```

Every read is one line of the read log (in the Kit: its audit, `rachana.genui.read`; in the guide's host: `kalpana-audit.jsonl`): when,
who, which source and table, which columns, the filter's **shape** (operators and column names, never a value), the rows sent, the
milliseconds, the auth mode, the service account and the result. Never a cell value. A host that gives `sources.load` no `audit`
function gets the same line in the Python log (`drishti_rachana.sources`, INFO).

```console
$ python serve.py --tail 3
{"account": "app_reader", "at": "2026-12-29T20:23:48Z", "auth": "service", "caller": "ana", "columns": ["POSITION_ID", "DESK", "BOOK", "INSTRUMENT", "CLIENT_NAME", "NOTIONAL", "CURRENCY", "AS_OF"], "filter": null, "group": false, "kind": "read", "ms": 1, "result": "ok", "rows": 3, "source": "ledger", "table": "positions"}
{"account": "", "at": "2026-12-29T20:23:48Z", "auth": "caller", "caller": "ana", "columns": ["SYMBOL", "BID", "ASK", "AS_OF"], "filter": null, "group": false, "kind": "read", "ms": 3, "result": "ok", "rows": 5, "source": "pricing", "table": "quotes"}
{"account": "app_reader", "at": "2026-12-29T20:23:48Z", "auth": "service", "caller": "ben", "columns": ["POSITION_ID", "DESK", "BOOK", "INSTRUMENT", "CLIENT_NAME", "NOTIONAL", "CURRENCY", "AS_OF"], "filter": null, "group": false, "kind": "read", "ms": 0, "result": "ok", "rows": 3, "source": "ledger", "table": "positions"}
```

Stop the two servers when you are done (`kill %1 %2`, or close their windows).

## What the model saw

This is everything the model is told about your tables, whole: the answer of `describe_data`, made from your file. No sample rows, no
distinct values, no counts.

```console
$ python -m drishti_rachana data describe kalpana-data.yaml
{
  "tables": [
    {
      "name": "positions",
      "title": "Positions",
      "in-words": "One row per open position at the end of the business day, with its desk, book, client and notional.",
      "columns": [
        {"name": "POSITION_ID", "type": "integer", "label": "Position"},
        {"name": "DESK", "type": "string"},
        {"name": "BOOK", "type": "string"},
        {"name": "INSTRUMENT", "type": "string"},
        {"name": "CLIENT_NAME", "type": "string", "masked": true},
        {"name": "NOTIONAL", "type": "decimal", "scale": 2, "fmt": "amount0", "hint": "in the position's own currency"},
        {"name": "CURRENCY", "type": "string"},
        {"name": "AS_OF", "type": "date", "label": "As of"}
      ],
      "can": ["page", "sort", "filter", "offset", "count", "group"],
      "limits": {"pageRows": 1000, "queryMs": 5000, "filterDepth": 32, "inList": 10000, "groups": 10000},
      "key": ["POSITION_ID"]
    },
    {
      "name": "quotes",
      "title": "Quotes",
      "in-words": "The latest bid and ask per instrument from the pricing service, end of day.",
      "columns": [
        {"name": "SYMBOL", "type": "string"},
        {"name": "BID", "type": "decimal"},
        {"name": "ASK", "type": "decimal"},
        {"name": "AS_OF", "type": "timestamp", "label": "As of"}
      ],
      "can": ["page", "sort", "filter", "offset", "count", "group"],
      "limits": {"pageRows": 1000, "queryMs": 5000, "filterDepth": 32, "inList": 10000, "wholeTableRows": 50000, "wholeTableBytes": 33554432},
      "key": ["SYMBOL"]
    }
  ]
}
```

## Limits

Every limit is a setting (a table's `limits:` wins over its source's) and is reported in the schema's `limits`. A limit hit is refused
with its code, never cut.

| Limit | Default | Over it |
|---|---|---|
| rows per page (`pageRows`) | 1,000 (at most 10,000); a larger `limit` is lowered | |
| query time (`queryMs`) | 5,000 ms; the driver's interrupt or cancel, else the connection is closed | `rdp.limit.time` |
| connect (`connectMs`, on the source) | 3,000 ms | the table is off, or `rdp.unavailable` |
| connections per source (`connections`) | 4 | `rdp.limit.time` when all are busy |
| REST answer (`rows`, `bytes`) | 50,000 rows or 32 MB | `rdp.limit.rows` |
| groups in one answer (`groups`) | 10,000 | `rdp.limit.rows` |
| reads per person | 10 a second | `rdp.limit.rate` with `retryAfterMs` |
| REST cache (`cache-seconds`, on the source) | off; when on, kept per person | |

Pushed to the database: the filter, the sort, the columns, the paging, and `group` with `count`, `sum`, `min`, `max`, `avg` and
`distinct`; `distinct` values when the table says `distinct: true`. Anything else is refused (`rdp.query.unsupported`), never read whole
and computed aside. Text sorts by the database's collation.

## Another database

The Kit ships no database driver. Install your database vendor's official driver from your own package index and name its module in
`driver:`; the Kit imports it only when a source names it, and a source whose driver is missing is off ("driver not installed") while
the host starts. Connection settings go under `connect:` (passed to the driver's `connect`), the password under `password-env:` (the
NAME of an environment variable, never the value).

| Driver module | Preset | Read only | Paging |
|---|---|---|---|
| `sqlite3` (standard library) | `sqlite` | the file opened read only | `LIMIT` |
| `psycopg`, `psycopg2`, `pg8000` | `postgres` | `SET TRANSACTION READ ONLY` at each read (no `autocommit`) | `LIMIT` |
| `oracledb` | `oracle` | `SET TRANSACTION READ ONLY` at each read | `OFFSET … FETCH` |
| `pyodbc`, `pymssql` | `sqlserver` | by grants only | `OFFSET … FETCH` |
| `pymysql`, `mysql.connector`, `mariadb` | `mysql` | `SET SESSION TRANSACTION READ ONLY` | `LIMIT` |
| any other DB-API 2.0 module | `generic` | by grants only | `OFFSET … FETCH` |

**Not proven:** only SQLite is tested. The `postgres`, `oracle`, `sqlserver` and `mysql` presets are not yet proven against their
databases: check each with your own database before you rely on it.

`read-only-sql:` on the source replaces the preset's statement. To read with the person's own rights in the database (its row-level
security), set `auth: {mode: caller}` and `session-user-sql:`, the statement that tells the database who reads, with `{caller}` where
the person's id is bound as a parameter (for example `SELECT set_config('app.user', {caller}, false)`).

## Moving to Studio

With Drishti Studio the data comes only through Drishti's own connectors (JDBC, REST) and its Data Protocol: the Kit's sources are not
loaded there, and a Kit set to `backend: drishti` refuses a `data_sources` file at start. The setting names of this file follow
Drishti's connector files (`base-url`, `timeout-ms`, `tls.*`), so a declaration moves across without renaming.

Reference: the Kit's tools and settings in [tools/sajha/docs/TOOLS.md](../tools/sajha/docs/TOOLS.md) (`data_sources`), the protocol in
[spec/1/PROTOCOL.md](../spec/1/PROTOCOL.md), the Python host in [IN_YOUR_APP.md](IN_YOUR_APP.md).

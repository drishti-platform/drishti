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
<!-- help
kind: tutorial
track: data
minutes: 25
level: intermediate
-->
# Tutorial 15 · Connect your data


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

A **connector** is one small YAML file that tells Drishti where a store of data is and how to read it. In this tutorial you connect a folder of JSON Lines files (a desk's end-of-day
quotes) with the shipped `file` plugin, use **Test connection**, read the connector's own page, and then see what a connector that cannot connect looks like: a PostgreSQL connector with TLS and
a pool size, aimed at a port where nothing listens, so it never touches a real database.

## Time to complete

About 30 minutes.

## Before you start

- [Tutorial 1, Part A](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on) done, with the token for the command line (`DRISHTI_SERVER` and `DRISHTI_TOKEN` set). You sign in as the development administrator: connectors are an administrator's page.
- The sample data of this tutorial, in the repository: `docs/tutorials/data/desk-quotes/` (ten business days, one `desk-quote.jsonl` of six quotes in each day's folder) and the connector files
  in `docs/tutorials/data/connectors/`. Start the server from the repository root (the run configurations do): the connector's `root` is relative to the folder the server runs in.
- The kind is called `desk-quote`, not `quote`: `quote` already belongs to the `news-and-markets` pack (its market quotes), and two packs cannot own one kind.

## What you will learn

- what a connector file holds, and that its **file name is the connector's name**;
- how to create one in the page (Form, YAML, Test, History tabs) and from the command line (`connector apply`);
- what **Test connection** reports, in words;
- the rule that a connector never holds a password, and what to write instead;
- TLS settings, the outbound proxy block, the connection pool, and the retry line of a connector that is down.

## Step 1 · Look at the data

**From the command line** (nothing here is Drishti's yet; it is the folder the connector will read). **In the UI:** none; **the YAML:** none, this step only reads.

```text
$ ls docs/tutorials/data/desk-quotes | head -3
2026-09-17
2026-09-18
2026-09-21
$ head -2 docs/tutorials/data/desk-quotes/2026-09-30/desk-quote.jsonl
{"ID": "Q-EURUSD", "INSTRUMENT": "EUR/USD", "CURRENCY": "USD", "BID": 1.0832, "ASK": 1.0837, "MID": 1.0835, "VENUE": "Reuters", "AS_OF": "2026-09-30T17:00:00Z"}
{"ID": "Q-GBPUSD", "INSTRUMENT": "GBP/USD", "CURRENCY": "USD", "BID": 1.2771, "ASK": 1.2776, "MID": 1.2774, "VENUE": "Reuters", "AS_OF": "2026-09-30T17:00:00Z"}
```

You should see folders named for business dates (`2026-09-17`, `2026-09-18`, ...), and two JSON documents: a quote with an `ID` (`Q-EURUSD`), an `INSTRUMENT`, a `BID`, `ASK` and `MID`, a `VENUE` and an
`AS_OF` time, all UPPER_SNAKE as production data is. The `file` plugin reads exactly this layout: one folder for each business date, a `<kind>.jsonl` inside.

## Step 2 · Open Admin → Connectors

Choose **Admin**, then **Connectors**. Type `feed` in the filter box.

You should see every connector, one row each, with its origin (`pack` is a pack's template, read in memory; `admin` a connector saved in Admin, kept in the database; `file` a file you placed in the connector folder, `config/connectors/`: the server only reads it), plugin, kinds, state, which packs use it and
when it last changed. Filtered by `feed` there are five, all used by the market_data pack and all `disabled` until you switch them on: `ecb-estr-feed`, `ecb-fx-feed`, `fred-feed`, `nyfed-sofr-feed` and `us-treasury-feed`.

**From the command line** the same list is `connector list` (Step 7 shows it whole); `connector list --status <state>` narrows it. **The YAML:** each row is a connector file (`config/connectors/<name>.yaml`), a pack's template or an Admin override; the page's *origin* column says which.

## Step 3 · Create the file connector

Press **New connector**. In the **Form** tab choose the plugin `file`, name it `desk-quotes`, describe it, set **root** to `./docs/tutorials/data/desk-quotes`, **id-field** to `ID`
and **lookback-days** to 60, and add the kind `desk-quote` (type it and press **Add kind**).

![New connector: name, plugin, description, the kind desk-quote, and the file plugin's settings](img/t04/02-new-connector.jpg)

You should see a form generated from the plugin's own settings, grouped (connection, what it reads, tuning), each field with its description and the default as its hint. The **YAML** tab is the same draft as
text; leaving a tab carries the draft to the other. Now press **Test connection**.

![Test connection: reachable, and for each kind the newest business dates and how many documents](img/t04/03-test-connection.jpg)

You should see *Reachable: health UP* with the time it took, an amber note, and a table: kind `desk-quote`, business dates `2026-09-30`, `2026-09-29`, `2026-09-28` and 6 rows each.
The note says `kind 'desk-quote' is not owned by a loaded pack`: Drishti reads the data, but no pack yet knows what a desk quote *is*, so no screen exists for it. Tutorial 19, Part A builds
that pack. Test never changes what runs. Press **Save**. **The YAML** of this step is the **YAML** tab (the definition shown below); **from the command line** Step 4 does the same with `connector apply`.


You should see `desk-quotes` in the list as origin `admin`, plugin `file`, state `running`. The server applied it without a restart. Saved here, it is kept in the database as an Admin override: the server writes no connector file (connectors are read only; a file in `config/connectors/` is yours to place). Its definition, as text:

```yaml
plugin: file
kinds: [desk-quote]
description: Desk quotes from the tutorial folder
settings:
  id-field: ID
  root: ./docs/tutorials/data/desk-quotes
  lookback-days: '60'
  rescan-seconds: '30'
```

Click the connector's name for its own page.

![The page of desk-quotes: plugin, origin, state, the definition as text, and its history](img/t04/05-detail.jpg)

You should see its summary (plugin, where it is defined, whether it is switched on, its status and when it changed), the kinds it serves, the settings in effect, the definition as read-only text and the history of kept versions, with **Edit**, **Test connection**, **Disable** and **Delete** under the summary.

## Step 4 · The same from the command line

Everything the page does has a command. First, what the `file` plugin reads:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```text
$ python3 tools/drishti.py connector plugins file
plugin file
  setting               type                    default             what it is
  --------------------  --------------------    ----------------    ----------------------------------------------------------------------------------
  layout.*              string                                      Per-kind promoted columns: layout.<kind>.columns: a, b, c
  root                  path                    <data dir>/feeds    Folder of documents; default: the feeds folder of the data directory
  domain                string                                      Domain
  id-field              string                                      Field holding the entity id
  rescan-seconds        int                                         Rescan interval
  lookback-days         int                                         Days of history to index
  business-zone         string                  America/New_York    Time zone whose today is the business date the health check compares the folders with (the 0-rows warning)
  max-load-rows         int                                         Documents to load at most
  max-document-mb       int                                         Largest document
  max-nesting-depth     int                                         Deepest nesting
  index-cache-mb        int                                         Index cache size
  index.days            int                     1                   Business days of ids kept for type-ahead (1 = the newest day only)
  index.max-memory      string                  600MB               Most memory the kept days may use; older days drop early above it (600MB, 2GB; 0 = no cap)
  ...
  source-name           string                                      The name documents carry as their provenance (default: the connector's name)
  mode.*                string                                      Per-kind read mode (mode.<kind>)
  stale-after           duration                                    Mark the source stale when it has received nothing for this long (15m, 2h, 1d)
  union                 boolean                 false               This connector holds one slice of its kinds (one source system of several, ids unique across them): reads, searches, type-ahead and BI tables ask every union connector of the kind together
```

(`union` is for a kind served by several connectors, each holding one slice of it: reads, searches and type-ahead then ask them all together.) Delete the connector you just made
(`python3 tools/drishti.py connector delete desk-quotes`) and make it from the file in the repository instead, **testing first**: `--test-first` starts a
throwaway instance and applies the file only if it works.

```text
$ python3 tools/drishti.py connector apply docs/tutorials/data/connectors/desk-quotes.yaml --test-first
applied desk-quotes: running; changed (new connector), id-field, root, lookback-days, rescan-seconds; version 8d514db5f63a52da
  note kinds: kind 'desk-quote' is not owned by a loaded pack (loaded: the kinds of the packs that are on)
```

You should see `applied desk-quotes: running`, which settings changed, a version (the file's ETag), and the same note about the kind. `connector get` shows what is in effect and keeps the
file's text in its history:

```text
$ python3 tools/drishti.py connector get desk-quotes
connector desk-quotes   origin admin   plugin file   running   version 8d514db5f63a52da
  kinds desk-quote
  settings (credentials masked):
  setting         value
  --------------  ---------------------------------
  id-field        ID
  root            ./docs/tutorials/data/desk-quotes
  lookback-days   60
  rescan-seconds  30
  1 earlier version(s) kept: `connector history desk-quotes`
```

And `connector test` is Test connection:

```text
$ python3 tools/drishti.py connector test desk-quotes
desk-quotes (file): reachable, health UP, 2 ms
  note: kinds: kind 'desk-quote' is not owned by a loaded pack (loaded: the kinds of the packs that are on)
  kind        business date  rows  note
  ----------  -------------  ----  ----
  desk-quote  2026-09-30     6
  desk-quote  2026-09-29     6
  desk-quote  2026-09-28     6
```

## Step 5 · A connector never holds a password

**The YAML** that is refused is `password: hunter2` in `desk-ledger-literal-password.yaml`. **In the UI** the form refuses a literal password before it sends anything. **From the command line**: the file `desk-ledger-literal-password.yaml` has `password: hunter2` in it. Apply it:

```text
$ python3 tools/drishti.py connector apply docs/tutorials/data/connectors/desk-ledger-literal-password.yaml
drishti: the server said 422 DRS-5031: DRS-5031 the connector is not valid: settings.password: a credential is never written into a connector file; use an environment reference such as ${PASSWORD} or a file: reference such as file:/run/secrets/password
[exit 1]
```

You should see the server refuse with `DRS-5031` before anything is written, and say what to use instead. A credential is always an environment reference, `password: ${DESK_LEDGER_PASSWORD}`, or a file
reference, `password: file:/run/secrets/desk-ledger-password`. (If you set the environment variable on the server, a file with the reference starts; an unset variable refuses the
file and the last good one keeps running.)

## Step 6 · A connector that cannot connect: TLS, a pool, Test and retry

`desk-ledger.yaml` is a PostgreSQL connector (`jdbc` plugin) with `tls: enabled: true` and `pool-size: 5`, aimed at the closed port `59997` of this same machine (`127.0.0.1`, a single-machine stand-in; a real connector names the database host), where nothing listens. It is a stand-in for a database you do
not have, so it can fail safely. Test first:

```text
$ python3 tools/drishti.py connector apply docs/tutorials/data/connectors/desk-ledger.yaml --test-first
desk-ledger (jdbc): PROBLEM: DOWN: Connection to 127.0.0.1:59997 refused. Check that the hostname and port are correct and that the postmaster is accepting TCP/IP connections. (reconnecting)
  note: kinds: kind 'ledger-entry' is not owned by a loaded pack (loaded: the kinds of the packs that are on)

not applied: the test failed
[exit 1]
```

You should see the test fail in words, with the reason, and `not applied: the test failed` (exit 1). The server itself explains: `Connection ... refused. Check that the hostname and port are correct`. Now apply
it anyway, as you would a connector for a database that is down for maintenance, and look at it:

```text
$ python3 tools/drishti.py connector apply docs/tutorials/data/connectors/desk-ledger.yaml
applied desk-ledger: running; changed (new connector), url, user, table, pool-size, pool-connection-timeout, tls.enabled; version 086f9413013aa740
  note kinds: kind 'ledger-entry' is not owned by a loaded pack (loaded: the kinds of the packs that are on)
```

![Test connection on desk-ledger: a problem, in words, with the reason](img/t04/07-ledger-test.jpg)

You should see the same words in the page's Test tab: a red problem line, `DOWN: Connection to 127.0.0.1:59997 refused`, and `reconnecting`. A connector that fails does not stop the server: it is
**retried** with a growing wait. Open its own page, the connector's name in the list.

![The page of desk-ledger: status down, a retry line, the connection pool and TLS lines](img/t04/08-ledger-retry.jpg)

You should see, in the summary: the status `down`, a **Retry** line (*failed: next retry in 5 s (attempt 1)*, the last error, and a **Retry now** button), the **Connection pool** line and
the **TLS** line. The pool line is the one to read when a database is slow:

![The connection pool line: 0 of 5 in use, idle, open, waiting, and the longest current borrow](img/t04/09-pool-line.jpg)

It says how many of the pool's 5 connections are in use, idle, open and waiting, and how long the longest borrow has lasted. The pool size defaults to 20; this connector set 5 itself. A connection is
borrowed for one piece of work and handed back at once, and one held for over a minute is logged with the code that holds it. The same numbers are in Admin → Health. The TLS line says whether TLS is
on, which protocols it offers, whether the host name is checked, and when each certificate you configured expires. On a phone the page is one column:

![The connector page on a phone](img/t04/06-detail-phone.jpg)

The server's side of the same story, from the command line:

```text
$ python3 tools/drishti.py connector test desk-ledger
desk-ledger (jdbc): PROBLEM: DOWN: Connection to 127.0.0.1:59997 refused. Check that the hostname and port are correct and that the postmaster is accepting TCP/IP connections. (reconnecting)
  note: kinds: kind 'ledger-entry' is not owned by a loaded pack (loaded: the kinds of the packs that are on)
[exit 1]
```

### The outbound proxy

A connector that speaks HTTP (`rest`, `feed`, the cloud stores) can go through a proxy. It is another block in `settings:`, shown as a **Proxy** section of the form; the password is an environment reference like any credential:

```yaml
settings:
  url: https://api.example.com/v1
  proxy:
    url: http://proxy.example.com:3128
    username: svc-drishti
    password: ${PROXY_PASSWORD}
    no-proxy: [localhost, .internal.example.com]
```

The page then shows the effective proxy, masked, and where it came from; **Test connection** goes through it and says so. [DATA_GUIDE.md section 10 (proxy)](../guides/DATA_GUIDE.md#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers) is the reference.

## Step 7 · Look at all of it, then tidy up

**In the UI**, Admin → Connectors without a filter. **From the command line:**

```bash
python3 tools/drishti.py connector list          # --origin takes file, pack or application; the connectors saved in Admin show the origin admin
```

You should see the number of connectors and, for each, its name, origin, plugin, kinds, state, the pack that uses it and its problems: the stores of the packs over the demo lakes (`market-store`, `macro-store`, `civic-store`, `centralbank-store` and the others), the feeds that are off until you switch them on, `desk-quotes` running and, if you
left it, `desk-ledger` down. The packs' connectors come from their templates, read in memory (the server writes no connector file). Every apply is kept in the connector's
history (in the database), and `connector history` lists the versions, which you can restore in the page's **History** tab or with the API:

```text
$ python3 tools/drishti.py connector history desk-quotes
  version             kept at                         bytes
  ------------------  ------------------------------  -----
  20261017T213952520  2026-10-17T21:39:52.519270886Z  826
```

Switch the ledger connector off, then delete it (a connector a pack uses asks first; one that is not used goes at once, its earlier text kept in the database's history):

```text
$ python3 tools/drishti.py connector disable desk-ledger
desk-ledger is off (disabled)
```

```text
$ python3 tools/drishti.py connector delete desk-ledger
desk-ledger is deleted
```

You should see both commands answer in one line. Keep `desk-quotes`: tutorial 19, Part A builds the pack that reads it.

## Next steps

- [Tutorial 19, Part A · Build a pack from your data](19-build-a-pack-and-a-screen.md#part-a--build-a-pack-from-your-data) gives the `desk-quote` kind a screen.
- [../guides/DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors) is the reference, with an example for every store; [DATA_GUIDE.md section 10](../guides/DATA_GUIDE.md#10-tls-and-the-outbound-proxy) the shared TLS settings;
  [the jdbc plugin's README](../../plugins/drishti-plugin-jdbc/README.md) the real thing, with its own pool and a loader.
- A connector reads a source; where Drishti's own lake lives is a different choice, and PostgreSQL and Aerospike are full lake stores equal to Delta ([the stores guide](../guides/stores/README.md)); the newest dates of any store can be kept in memory ([hot memory](../guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates), `drishti.py hot ...`).
- To try a real PostgreSQL, start your own throwaway container and point a connector at it; never aim a tutorial at a database that matters.

## If something goes wrong

| You see | Meaning |
|---|---|
| `DRS-5031 ... not valid` | the file has a literal credential, a key that is not allowed, or bad YAML; the message names it |
| `DRS-5032` | the file changed since you read it (another editor), or a connector that packs use would be switched off: repeat with `--confirm` if you mean it |
| `DRS-5033` | no such connector |
| Test says `kind ... is not owned by a loaded pack` | the data is readable but no pack defines the kind; deploy one (tutorial 19, Part A) |
| Test says rows 0 | the `root` is wrong (the path is relative to where the server was started), the files are not named `<kind>.jsonl`, or the date folders are outside `lookback-days` |

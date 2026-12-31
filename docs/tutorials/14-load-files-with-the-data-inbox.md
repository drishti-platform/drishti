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
# Tutorial 14 · Load files with the data inbox

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Your ETL writes JSON Lines files; Drishti can load them by itself. In this tutorial you turn the data inbox on, write a routing rule,
drop a day of exchange rates with its `.ready` marker, watch it on the Inbox screen (Admin → Data loads → Inbox) from *waiting* through
*loading* to *loaded*, release two files at once with `ready.all`, see a file fail, fix the rules and Retry it, and read the outbox's
reports. Each step shows the UI, the command line (`drishti.py dataload status|run|retry`) and the YAML behind it.

## Time to complete

About 30 minutes.

## Before you start

- The demo lakes built (`drishti.py lake demo`), a personal token in `DRISHTI_TOKEN` and signed in as an administrator ([tutorial 1, step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line)).
- A personal token needs `loads:write` for `dataload run` and `retry`.
- Run the commands from the server's working folder (the repository): the inbox is in `data/dataload/`.

## What you will learn

- how the inbox is switched on and configured (`config/engines/dataload.yaml`) and where its folders are;
- how a routing rule in `config/dataload.yaml` sends a file to a pack, a kind and a table, and why a file is never guessed;
- the hand-shake: a data file, its `.ready` marker, or one `ready.all` for every file;
- what one cycle does, and how the Inbox screen shows each file's way through `inbox/`, `inprocess/` and `outbox/`;
- what a failure looks like, how Retry puts a file back, and what the outbox and the ledger keep.

The reference is the [data guide, section 7](../guides/DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load); the design is [DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md#31-the-data-inbox).

## Step 1 · Turn the inbox on

The inbox is an engine, off as shipped.

![Admin, Engines: the Data inbox on](img/t36/01-engine-on.jpg)

**The UI.** Admin → Engines → **Data inbox** → On, with a reason. The row says whether it took effect at once or needs
a restart; once on, **Admin → Data loads** gets an **Inbox** tab.

**The command line.**

```bash
python3 tools/drishti.py server engines on dataload --reason "tutorial 14"
python3 tools/drishti.py dataload status
```

You should see `dataload on (live). Written to ./config/engines/dataload.yaml.`, then the status: `data inbox on`, your server's node name, the cycle interval as an ISO-8601
duration (`PT10M`, ten minutes), the inbox folder, the time of the next cycle, `waiting: none`, `failed: none` and `last cycles: none since the server started`.

**The YAML.** The switch is written to `config/engines/dataload.yaml`; every other key is edited there by hand. For this tutorial shorten
the wait before a file is taken, so you do not wait half a minute at each step:

```yaml
drishti:
  engines:
    dataload:
      enabled: true                  # or DRISHTI_DATALOAD_ENABLED=true; Admin -> Engines records its switch in the switch ledger, not here
  dataload:
    owner: true                      # this node runs the cycles (in a cluster: one node only)
    dir: ./data/dataload             # inbox/, inprocess/, outbox/, failed/, ledger/
    interval: 10m                    # a cycle every ten minutes; Load now starts one at once
    stable-seconds: 5                # tutorial only: the shipped 30 is the safe value for a real landing folder
```

The switch takes effect at once, but the other keys of this file are read when the server starts: **restart the server** after
changing `stable-seconds` (until then the inbox waits the shipped 30 seconds: *not stable yet: changed less than 30 s ago*).

**You should see** the engine on and the Inbox tab on Admin → Data loads. The folders are made by the inbox's cycles, not by the
switch: run one cycle now (**Load now**, or the command below; with nothing to load it makes `inbox/` and `ledger/`); `inprocess/`,
`outbox/` and `failed/` appear the first time a file goes through them:

```bash
python3 tools/drishti.py dataload run
ls data/dataload
```

You should see `Load now: a cycle started` and, from `ls`, the folders `inbox` and `ledger`.

The lake the inbox writes to is a lake file of `config/lakes/` (`drishti.dataload.lake`, `demo` by default), and that lake may be Delta, Iceberg, PostgreSQL or Aerospike: the inbox, the rules and the markers are the same for every store ([the stores guide](../guides/stores/README.md)).

## Step 2 · Write a routing rule

A file goes to the table its rule names. The shipped `config/dataload.yaml` has no rules (`rules: []`), so every file would fail: a
file is **never guessed**.

![Admin, Loads, Inbox: the routing rules](img/t36/02-rules.jpg)

**The YAML.** Edit `config/dataload.yaml`. So that the demo lake stays as `lake demo` built it, the rule writes to a scratch lake of
its own (`lake:`); without that key the file loads into the demo lake and replaces that business date there.

```yaml
dataload:
  rules:
    - match: "fx-rates.*.jsonl.gz"         # a glob on the file's name
      pack: market_data
      kind: fx-spot
      connector: market-store              # the connector whose table the kind is loaded into
      date-from: name                      # the YYYY-MM-DD in the name is every row's business date
      lake: ./data/tutorial-14/delta       # tutorial only: a lake of its own
  unmatched: fail
```

The rules are read again at every cycle: no restart. With `date-from: name` the file's name must be `<name>.<YYYY-MM-DD>.jsonl.gz`
(the date after a dot): a file named `fx-rates-2026-09-30.jsonl.gz` carries no date the inbox reads and fails with *... carries none
(<table>.<YYYY-MM-DD>.jsonl.gz): rename it, or give business-date: in its .ready file*.

**The UI.** Admin → Data loads → Inbox, **Routing rules in effect** (read-only) shows the rule as a row: its number, the pattern, the pack and kind, the connector and *from the name (required)*, then *anything else: unmatched: fail, to failed/ with the reason, never guessed*.

**You should see** your rule listed, numbered 1, and *unmatched: fail* under it.

## Step 3 · Drop a file, then its marker

**The command line.** Copy one day of exchange rates from the demo data into the inbox under a name the rule matches:

```bash
cp data/testdata/market_data/fx-spot/fx-spot.2026-09-30.jsonl.gz data/dataload/inbox/fx-rates.2026-09-30.jsonl.gz
python3 tools/drishti.py dataload status
```

You should see the file under `waiting (1)` with its size, the business date `2026-09-30` *from the name*, and the words *no fx-rates.2026-09-30.jsonl.gz.ready (or fx-rates.2026-09-30.ready) yet*.

**The UI.** The **Waiting** column shows the file, its size and *no marker*: a file without its `.ready` is never taken, however long
it sits there. Now say it is complete:

```bash
touch data/dataload/inbox/fx-rates.2026-09-30.jsonl.gz.ready
```

The state becomes *not stable yet* for a few seconds, then *ready*; `dataload status` then says *ready: the next cycle takes it*.

**The YAML.** The marker may stay empty, or say how to load this one file, over the rules; with `rows` or `sha256` a file cut short is
refused before anything is written:

```yaml
# data/dataload/inbox/fx-rates.2026-09-30.jsonl.gz.ready (optional content)
pack: market_data
kind: fx-spot
connector: market-store
business-date: 2026-09-30
mode: replace-date                 # or append; replace-date replaces the business dates the file holds, so a day may be sent again
```

**You should see** the file go from *no marker* to *ready*, with its business date from the name beside it.

The same marker from the command line, checked before it is pushed (`--check` prints the `.ready` and the checks and writes nothing):

```bash
python3 tools/drishti.py dataload ready --inbox fx-rates.2026-09-30.jsonl.gz --table fx-spot --date 2026-09-30 --mode replace-date --check
```

You should see the exact `.ready` text and one line for each check, ending with whether it would be pushed.

### The same step from a screen: Admin → Data loads → Upload

Instead of writing the `.ready` by hand, use **Upload** (DATA_LAKE_GUIDE section 3.5).

**In the console:** Admin → Data loads → **Upload**. Drop the file, or under **Already in the inbox folder** pick one. **Table** fills from the file name; the pack, kind and connector show beside it. The `.ready` updates on the right as you change the form. Read the checks below; a refusal blocks **Push to inbox**. A replace of a date that already has rows needs its tick.

**On the command line:**

```bash
export DRISHTI_TOKEN=...      # a token with loads:write
python3 tools/drishti.py dataload ready --inbox fx-spot.2026-11-03.jsonl --table fx-spot --check
python3 tools/drishti.py dataload ready --inbox fx-spot.2026-11-03.jsonl --table fx-spot --mode append --push
```

The load mode is one of two words, `append` (the default for `dataload ready`) or `replace-date` (replace the business dates the file holds); `--mode replace-date` writes the second. **The `.ready` it writes:**

```yaml
table: fx-spot
business-date: 2026-11-03
mode: append
key: PAIR
sha256: ...
rows: 2
```

## Step 4 · Load now and watch it load

A cycle runs every ten minutes; you need not wait.

![The Inbox screen: waiting files, the last cycles and the ledger](img/t36/03-inbox.jpg)

**The UI.** Press **Load now**. The file leaves **Waiting**; **Loading** shows the run (its id, the start time and node), its table *loading 1 of 1*
and the loader's heap, then *committed 1 of 1* with the date's version and rows. The page redraws itself every 5 seconds while a run loads. **Last cycles** then shows the run *loaded*: files,
tables, dates, rows, rejects, time.

**The command line.**

```bash
python3 tools/drishti.py dataload run
python3 tools/drishti.py dataload status
```

You should see `Load now: a cycle started`, then a status with `waiting: none`, `failed: none` and, under *last cycles*, the run with `1 loaded`.

Press **Load now** again while a run still loads and the answer is *skipped: run … still loading*: runs never overlap, and the waiting
files stay for the next cycle.

**You should see** the run go from *loading* to *loaded* with one table, one date (2026-09-30) and its rows, and a new load on
Admin → Data loads made by `dataload` (*inbox:* and its file).

## Step 5 · Release several files at once with ready.all

**The command line.** Drop two days without markers, then one `ready.all`:

```bash
cp data/testdata/market_data/fx-spot/fx-spot.2026-09-28.jsonl.gz data/dataload/inbox/fx-rates.2026-09-28.jsonl.gz
cp data/testdata/market_data/fx-spot/fx-spot.2026-09-29.jsonl.gz data/dataload/inbox/fx-rates.2026-09-29.jsonl.gz
touch data/dataload/inbox/ready.all
python3 tools/drishti.py dataload status
```

You should see the line `ready.all is in the inbox: every file there loads at the next cycle` and both files under `waiting (2)`, each *ready: the next cycle takes it* with its business date from the name.

**The UI.** **Waiting** shows both files *ready via ready.all* and since when `ready.all` is there. Press **Load now**: both files go
to one loader run (one table), each business date one commit. `ready.all` moves to that run's outbox folder, so it applies once.

**You should see** one run with two files and two dates in **Last cycles**, and `ready.all` gone from the inbox.

## Step 6 · A file that fails, and Retry

**The command line.** Drop a file whose name no rule matches:

```bash
cp data/testdata/market_data/fx-spot/fx-spot.2026-09-25.jsonl.gz data/dataload/inbox/rates.2026-09-25.jsonl.gz
touch data/dataload/inbox/rates.2026-09-25.jsonl.gz.ready
python3 tools/drishti.py dataload run
python3 tools/drishti.py dataload status
```

You should see the file under `failed (1; drishti.py dataload retry <file>)` with the reason *rates: no pack, kind or table of that name (known: ...)*, and the last run as `1 failed`.

A name no rule matches is read as `<table>.<YYYY-MM-DD>.jsonl.gz`, so the reason names what the inbox looked for (a pack, kind or
table called `rates`) and lists the known ones. **The UI.** Before the cycle, **Waiting** shows the file *ready*: the route is decided
by the cycle. After it, **Failures** shows the file with its
run, time, the reason in words, a link to its `.failed.json`, and **Retry**; the Inbox tab carries the count of failed files.

**The YAML.** Fix the cause first: add a second rule to `config/dataload.yaml` (read again at the next cycle):

```yaml
    - match: "rates.*.jsonl.gz"
      pack: market_data
      kind: fx-spot
      connector: market-store
      date-from: name
      lake: ./data/tutorial-14/delta
```

Then press **Retry** on the failure, or:

```bash
python3 tools/drishti.py dataload retry rates.2026-09-25.jsonl.gz
python3 tools/drishti.py dataload run
```

You should see `rates.2026-09-25.jsonl.gz: back in the inbox (from failed/<day>/<run>/...); the next cycle loads it (or Load now).`, then `Load now: a cycle started`.

**You should see** the file back in **Waiting**, then loaded in the next run (*1 loaded*) and gone from **Failures**. Drop
the first file again (Step 3) and it is not loaded twice: it goes straight to the outbox as *already loaded in run …*, listed under
**Duplicates today**.

## Step 7 · The outbox, the reports and the ledger

Every loaded file ends in `outbox/<day>/<run>/` with its marker and its report; a failed one in `failed/<day>/<run>/` with
`<file>.failed.json`; every step of every file is a line of the ledger.

```bash
ls data/dataload/outbox/*/*/
python3 -m json.tool data/dataload/outbox/<day>/<the first run>/fx-rates.2026-09-30.jsonl.gz.loaded.json | head -30
tail -n 5 data/dataload/ledger/ledger-*.jsonl
```

You should see, in each run's outbox folder, the loaded files with their markers and a `<file>.loaded.json` report (and `ready.all` where one released the run). The report holds the `file`, the `run`, the `node`, the time, the `outcome`
(`loaded`), the `sha256` and `size`, and a `route` block: the pack, kind, lake, format, the rule that matched (`by`), the `batch`, the connector, how the date was read (`dateBy`) and the `mode`. Each ledger line is one step of one file: `claimed`, `loaded`, `retried`, `duplicate` (with the reason *already loaded in run ...*) and so on.

**The UI.** On **Last cycles** and **Failures**, a file's report opens from its link (`GET /api/v1/admin/dataload/report?path=...`);
**Settings** shows every setting in one line and today's outbox, failed and ledger folders.

**You should see** each loaded file with its `.loaded.json` in the outbox, the failed file's first `.failed.json` in `failed/`, and the
ledger listing every step of all four files.

## Step 8 · Tidy up

```bash
rm -rf data/tutorial-14                    # the scratch lake
```

Remove the two rules from `config/dataload.yaml` (back to `rules: []`), put `stable-seconds: 30` back, and switch the engine off if you
do not want it: Admin → Engines → Data inbox → Off, or `python3 tools/drishti.py server engines off dataload --reason "tutorial 14 done"`.
The Inbox tab then disappears and `/admin/loads/inbox` answers 404.

**You should see** `data/tutorial-14` gone, Admin → Data loads → Inbox showing no rules (*unmatched: fail* only), or, with the engine
off, no Inbox tab and `drishti.py dataload status` exiting 3 (`DRS-1020`).

#### What you did

You turned the data inbox on, routed a file by a rule, handed it over with its `.ready` marker, watched it load on the Inbox screen,
released a batch with `ready.all`, fixed a failure and retried it, saw a duplicate skipped, and read the reports the outbox and the ledger
keep. The reference is the [data guide, section 7](../guides/DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load); the design is
[DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md#31-the-data-inbox).

## Next steps

- [the data lake guide, section 3.1](../guides/DATA_LAKE_GUIDE.md#31-the-data-inbox): every part of the Inbox screen and where each figure comes from.
- The parallel lake loader the inbox runs: [CLI_REFERENCE.md, section 7.13](../guides/CLI_REFERENCE.md#713-the-parallel-lake-loader).
- [Data guide, section 7](../guides/DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load): the inbox's settings and the `.ready` file.

## If something goes wrong

- A file stays *no marker* or *not yet stable*: its `.ready` is missing, or the file or the marker is still changing (`stable-seconds`).
- A file fails with *<name>: no pack, kind or table of that name*: no rule's `match` fits it and its marker names no pack and kind; add a rule and Retry.
- A file fails with *... carries none (<table>.<YYYY-MM-DD>.jsonl.gz)*: its rule says `date-from: name` but the name has no date after a dot; rename it, or give `business-date:` in its `.ready`.
- A file fails because it holds *lake rows* or *loader rows*: the inbox loads documents only (data guide, section 7.3).
- **Load now** answers *skipped*: a run is still loading, or busy protection says the server is short of memory or disk; the files wait.
- `drishti.py dataload` exits 3 (`DRS-1020`): the inbox is off on every server; turn it on (Step 1).

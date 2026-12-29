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
# Tutorial 33 · Data quality: checks, a data hold and an issue

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Every load of a kind is checked against the rules of its data contract. In this tutorial you read the rules of the demo `trade` kind,
make one of them hold in your site's override, announce a load whose trade ids repeat, watch the date become **held**, see an official
publish refused, work the issue, and release the hold by a passing reload. Each step shows the UI, the command line and the YAML. The
reference is [DATA_QUALITY.md](../guides/DATA_QUALITY.md).

## Time to complete

About 25 minutes.

## Before you start

- The server running with the demo lakes ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), signed in as an administrator; a token with administrator rights for the command line (`DRISHTI_TOKEN`).
- A domain module that publishes an official result from the trades, for step 5 (without one, steps 1 to 4 and 6 still work).

## What you will learn

- where the rules come from (the contract, the fields it implies, your override);
- what the load's `quality` step does and the six states of a kind on a date;
- what a data hold stops, and the two ways it is released;
- the issue of a failed rule: acknowledge, assign, resolve or waive.

## Step 1 · Read the rules of a kind

**In the UI.** Open **Watch → Data quality** (or the address `/quality?kind=trade`), type `trade` and choose the newest date. The rules table lists each rule in words, with
`warn` beside every one: a pack only warns.

**On the command line.**

```bash
python3 tools/drishti.py quality rules trade
```

You see one line per rule, implied ones marked `(implied)`, for example `unique:TRADE_ID  warn  the key TRADE_ID is unique per business date`.

**The YAML.** The rules are the contract's `validation:` list (`.../packs/<pack>/contracts/trade.contract.yaml`); you never edit it.

## Step 2 · Make a rule hold

**The YAML.** Create `<data>/quality/config/<pack>.yaml` (the pack that owns `trade`; `drishti.py quality rules trade --json` names it):

```yaml
kinds:
  trade:
    owner: admin
    rules:
      unique:TRADE_ID: { on-fail: hold }
```

**In the UI.** Refresh the Data quality page: `unique:TRADE_ID` now says `hold`. **On the command line**, `quality rules trade` shows the same.

The file is read when it changes; no restart.

## Step 3 · Announce a load and watch the checks

Load a day whose file repeats one trade id (copy a trade line of the demo day and append it), then tell Drishti it landed:

```bash
python3 tools/drishti.py data landed --pack <pack> --kind trade --date 2026-10-06 --rows 48214
```

The load's steps end with `quality  ok  12 rules of trade 2026-10-06 queued`. A moment later:

```bash
python3 tools/drishti.py quality state trade 2026-10-06
# trade 2026-10-06: held  (1 hold, 0 warn, 0 not run, 11 pass)
#   held H-...: the rule unique:TRADE_ID failed: 1 of 48,214 rows: the key TRADE_ID is seen more than once
```

**In the UI.** Every panel and grid of trades for that date shows the red **Held** pill; the Data quality page shows the hold banner.
The pill opens the failed rule in words, who placed the hold and links to the issue.

## Step 4 · The issue

**In the UI.** Open **Watch → Issues** (or the address `/issues`). The chosen issue opens in a drawer beside the table (on a phone, full screen with a way back). The issue `unique:TRADE_ID failed` is open, owned by `admin`, due the next business day.
Acknowledge it with a note.

**On the command line.**

```bash
python3 tools/drishti.py issues list --state open
python3 tools/drishti.py issues acknowledge ISS-1 --reason "looking at the feed"
```

## Step 5 · An official publish is refused

Ask for the module's official result of the date (its capture action, or its `official` endpoint for `2026-10-06`). The
record is captured; its `published` line says `not published: DRS-4091 trade 2026-10-06 is under a data hold (H-..., placed by the rule
unique:TRADE_ID ...)`, and **Admin → Audit** records that the publish was refused.

## Step 6 · Release the hold

Either way works:

- **A passing reload.** Fix the file (remove the duplicate line) and announce again. The run passes, the hold is released by the load
  and the issue resolves by itself.
- **By a person.** On the Data quality page choose **Release**, give a reason. Or:

```bash
python3 tools/drishti.py quality release H-... --reason "duplicate confirmed harmless with the desk"
```

With `drishti.quality.release.four-eyes: true`, the release waits in **Approvals** for a second person.

Capture the official result again: it is published.

## Next steps

- Add `row-count` and `total` rules to your own contracts ([DATA_QUALITY.md section 2](../guides/DATA_QUALITY.md#2-rules)).
- Grant `quality:release` and `issues:manage` to your data operations role (**Admin → Roles**).

## When something goes wrong

| You see | Why | What to do |
|---|---|---|
| `quality  skipped  no data quality rules run for trade` | The kind's contract has no rules, or `drishti.quality.enabled` is false | Check the contract and the setting |
| A rule is `not-run` | It cannot run (a column the source lacks, the time limit, a field inside a record); the reason is in its words | Fix the source or the rule; a not-run rule never holds |
| `the site's override names the rule 'x'` | A name in your override the contract does not have | `quality rules` lists the names |
| `DRS-4092 four-eyes: admin placed H-... and cannot release it` | Four-eyes is on | Ask a second person with `quality:release` |

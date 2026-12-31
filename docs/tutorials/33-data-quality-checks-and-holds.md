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
minutes: 15
level: intermediate
-->
# Tutorial 33 · Data quality: checks, a data hold and an issue

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Every load of a kind is checked against the rules of its data contract. In this tutorial you read the rules of the demo `counterparty`
kind, make one of them hold in your site's override, load a day in which one counterparty names an economy that does not exist, watch
the date become **held**, work the issue and release the hold. Each step shows the UI, the command line and the YAML. The reference is
[DATA_QUALITY.md](../guides/DATA_QUALITY.md).

## Time to complete

About 25 minutes.

## Before you start

- The server and console running on the demo lakes (`drishti.py start all --demo`, [tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), signed in as an administrator. The demo profile has the data inbox on ([tutorial 14](14-load-files-with-the-data-inbox.md)).
- A personal token ([tutorial 1, step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line)) with the scopes `loads:write` and `quality:write`, in `DRISHTI_TOKEN`.
- The newest business date of your demo lake, the one the date picker shows. The examples use `2026-12-29`; use yours.

Loading the file of step 3 replaces that date's counterparties in the demo lake; step 6 puts them back.

## What you will learn

- where the rules come from (the contract, the fields it implies, your override);
- that a load is checked by itself, and how a kind stands on a date;
- what a data hold stops, and the two ways it is released;
- the issue of a failed rule: acknowledge, assign, resolve or waive.

## Step 1 · Read the rules of a kind

**In the UI.** Open **Watch → Data quality** (or the address `/quality?kind=counterparty`), type `counterparty` and choose the newest
date. The rules table lists each rule of the kind, with `warn` in **On fail**: a pack only warns. Choose a rule for its words.

**On the command line.**

```bash
python3 tools/drishti.py quality rules counterparty
```

**The YAML.** The rules are the contract's `validation:` list and the ones its `fields:` imply
(`modules/reference_data/packs/core/contracts/counterparty.contract.yaml`); you never edit it. The one used here is:

```yaml
validation:
  - rule: link
    field: ECONOMY
    kind: economy
```

**You should see** one line for each rule, its on-fail word and its words, for example
`link:ECONOMY   warn  ECONOMY names a known economy`; implied rules say `(implied)`.

## Step 2 · Make a rule hold

**The YAML.** Create `data/quality/config/core.yaml` under the server's data folder (`core` is the pack that owns `counterparty`):

```yaml
kinds:
  counterparty:
    owner: drishti-dev-admin
    rules:
      link:ECONOMY: { on-fail: hold }
```

**In the UI.** Refresh the Data quality page. **On the command line**, run `quality rules counterparty` again. The file is read when it
changes; no restart.

![The rules of the counterparty kind: link:ECONOMY says hold, the others warn](img/t33/01-rules.jpg)

**You should see** `link:ECONOMY` with `hold` and every other rule still with `warn`.

## Step 3 · Load a day and watch the checks

**The file.** Take the newest day of the demo's counterparties, give the first one an economy that does not exist, and put the file in
the data inbox under the date you chose:

```bash
DAY=2026-12-29
SOURCE=data/testdata/core/counterparty/counterparty.2026-09-30.jsonl.gz
mkdir -p data/dataload/inbox
gzip -dc $SOURCE | sed '1s/"ECONOMY":"ECON-[A-Z]*"/"ECONOMY":"ECON-XXX"/' > data/dataload/inbox/counterparty.$DAY.jsonl
```

**On the command line.** Check the file, mark it ready and load it. The inbox waits until a file has been still for 30 seconds:

```bash
python3 tools/drishti.py dataload ready --inbox counterparty.$DAY.jsonl --mode replace-date --push --yes-replace
sleep 30
python3 tools/drishti.py dataload run --wait
python3 tools/drishti.py quality state counterparty $DAY
```

**In the UI.** **Admin → Data loads → Inbox** shows the file and its run ([tutorial 14](14-load-files-with-the-data-inbox.md)). Then
open the Data quality page of the date and choose the failed rule.

**The YAML.** The `.ready` marker that `dataload ready` writes beside the file says how to load it:

```yaml
table: counterparty
mode: replace-date
rows: 24
```

![The Data quality page: the red Held banner, the state of the date, and link:ECONOMY failed with the key of the failing row](img/t33/02-held.jpg)

**You should see** `counterparty 2026-12-29: held`, with the line `held H-...: the rule link:ECONOMY failed: 1 of 24 rows: ECONOMY
names no economy`, and on the page the red **Held** banner with **Release…** and the sample key of the failing row. Every answer of
counterparties for that date now carries the **Held** mark.

## Step 4 · The issue

**In the UI.** Open **Watch → Issues** (or the address `/issues?kind=counterparty`) and choose `link:ECONOMY failed`. It opens in a
drawer beside the table (on a phone, full screen with a way back). Write a reason and choose **Acknowledge**.

![The issue of link:ECONOMY: acknowledged, severity hold, its due date, owner, the failing row and the actions](img/t33/03-issue.jpg)

**On the command line.** Use the id that the list shows (here `Q-2`):

```bash
python3 tools/drishti.py issues list --kind counterparty
python3 tools/drishti.py issues acknowledge Q-2 --reason "looking at the feed"
```

**The YAML.** The issue's owner is the `owner:` of the kind in your override (step 2); the due date is one business day for a hold rule
and five for a warn rule (`drishti.quality.issue.due.hold` and `.warn`).

**You should see** the issue `ACKNOWLEDGED`, owned by `drishti-dev-admin`, with severity `hold`.

## Step 5 · What the hold stops

A data hold stops an **official publish** that reads the kind on that date. The framework on its own publishes no official result: a
domain module does. Pages, grids and builds keep working.

**In the UI.** With such a module, run its capture of the official result for the date, then open **Admin → Audit**.

**On the command line.** The hold itself is listed with:

```bash
python3 tools/drishti.py quality holds --kind counterparty
```

**The YAML.** `drishti.quality.hold.enabled: false` turns holds off; leave it on.

**You should see** the hold in the list as `held`. With a module that publishes, the result is captured, its record says
`not published: DRS-4091 ...` with the hold, and the audit log records the refusal.

## Step 6 · Release the hold

**In the UI.** On the Data quality page choose **Release…**, give a reason and confirm.

![The Release dialog: what placed the hold, what releasing allows, and the reason](img/t33/04-release.jpg)

**On the command line** (instead of the button; use your hold's id):

```bash
python3 tools/drishti.py quality release H-... --reason "the unknown economy was confirmed with the data owner"
```

**The YAML.** With `drishti.quality.release.four-eyes: true`, the release waits in **Approvals** for a second person.

![The history of the date: the check, the hold placed by the rule, and the release with its reason](img/t33/05-released.jpg)

**You should see** the banner gone and, under **History**, the release with your reason.

**Put the day right.** The other way to end a hold is a passing reload: load the file again without the change, as in step 3 but with
`gzip -dc $SOURCE > data/dataload/inbox/counterparty.$DAY.jsonl`. The checks run, `link:ECONOMY` passes and its issue resolves by
itself. A hold placed by a rule that is still standing is released by that load.

## Next steps

- Add `row-count` and `total` rules to your own contracts ([DATA_QUALITY.md section 2](../guides/DATA_QUALITY.md#2-rules)).
- Grant `quality:release` and `issues:manage` to your data operations role (**Admin → Roles**).

## When something goes wrong

| You see | Why | What to do |
|---|---|---|
| `quality  skipped  no data quality rules run for counterparty` | The kind's contract has no rules, or `drishti.quality.enabled` is false | Check the contract and the setting |
| `refused  ... required fields are missing` when you push a file | The inbox checks required fields before it takes a file | Correct the file and push it again |
| `quality state` says `not-checked` after `dataload run` | The file had not been still for 30 seconds, so the cycle left it | Run `dataload run --wait` again |
| A rule is `not-run` | It cannot run (a column the source lacks, the time limit, a field inside a record); the reason is in its words | Fix the source or the rule; a not-run rule never holds |
| `the site's override names the rule 'x'` | A name in your override the contract does not have | `quality rules` lists the names |
| `DRS-4092 four-eyes: ... cannot release it` | Four-eyes is on | Ask a second person with `quality:release` |

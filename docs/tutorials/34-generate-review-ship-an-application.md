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
track: build-apps
minutes: 30
level: intermediate
-->
# Tutorial 34 · Generate, review and ship an application

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments). The `curl` lines are written for a POSIX shell.

An **application** is a folder of pages that work together. An agent, a small local model or a person makes it; a second person reviews it;
the approved version is what everyone runs, with no model needed. In this tutorial you take the sample application *Large exposures and
connections* through that whole life: store it as a draft, try it on invented rows, propose it, review and approve it as a second person,
use it, and put it into the module so another installation gets it. The reference is [GENUI_GUIDE.md](../guides/GENUI_GUIDE.md), sections [12](../guides/GENUI_GUIDE.md#12-actions-the-changes-a-screen-may-ask-for) to [15](../guides/GENUI_GUIDE.md#15-drive-and-test-synthetic-rows-dry-runs-only).

## Time to complete

About 30 minutes, after the module's sample data is loaded.

## Before you start

- The server and console running with sign-in on, on the demo lakes ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)).
- The **Large exposures** module installed with its sample data (steps 1 and 2 of its own tutorial, in the module's documentation).
- A checkout of the modules repository (`<drishti-modules>` below): the sample application is in `<drishti-modules>/modules/large_exposures_py/examples/apps/le-connection-note/`.
- Two administrators: you, and a second one to review (step 4 shows how to make one). Nobody may approve their own version.
- A personal token ([tutorial 1, step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line)) with the scopes `read`, `genui:use` and `genui:drive`, in `DRISHTI_TOKEN`.

```bash
export B=http://localhost:18480/api/v1
export SAMPLE=<drishti-modules>/modules/large_exposures_py/examples/apps/le-connection-note   # your checkout of the modules repository
```

## What you will learn

- what an application folder holds, and what the server writes into it;
- how a draft, a proposal, an approval and a retired version differ;
- how to try an application on invented rows without touching data;
- how to promote an approved application into a module.

## Step 1 · Turn GenUI and write-back on

The application lets a person send a note for approval, so write-back must be on as well as GenUI.

**The YAML.** In your site's settings file, and in `config/edit/edit.yaml`:

```yaml
drishti:
  genui:
    enabled: true
```

```yaml
# config/edit/edit.yaml
edit:
  enabled: true
```

**On the command line.** Restart the server and the console, then check:

```bash
curl -s -o /dev/null -w '%{http_code}\n' $B/genui/apps -H "Authorization: Bearer $DRISHTI_TOKEN"   # 200
python3 tools/drishti.py edits status                                                          # "enabled": true
```

**In the UI.** The Views menu now offers **Applications** (the address is `/genui/apps`).

You should see the page say *There is no application you may see.*

<!-- picture: img/t34/01-applications-empty.jpg -->
*(screenshot filled in the heavy run)*

## Step 2 · Store the application as a draft

**The YAML.** The folder holds one application document, one Sutra per page and, when you write them, scenarios. The application
document names its pages, the navigation and the actions it may use:

```yaml
rachana: 1.10
app: le-connection-note
version: 1
title: Large exposures and connections
start: groups
pages:
  groups: {sutra: le-connection-note-groups@1, title: Groups}
  group: {sutra: le-connection-note-group@1, title: Members}
  note: {sutra: le-connection-note-note@1, title: Connection note}
nav:
- label: Large exposures
  entries:
  - {page: groups}
events:
  note-sent: {id: text}
actions: [le-counterparty.note-connection]
```

The note page's form does not write anything itself: it asks for the module's **action** `le-counterparty.note-connection`, which goes
through the module's own form with `save:` and waits for one approver.

**On the command line.** Work on a copy, with one scenario of your own in `tests/` (a scenario holds steps, never rows):

```bash
rm -rf data/tmp/le-app && mkdir -p data/tmp/le-app/tests && cp -r $SAMPLE/*.app.yaml $SAMPLE/pages data/tmp/le-app/
cat > data/tmp/le-app/tests/connection-note.scenario.yaml <<'YAML'
scenario: connection-note
steps:
- {open: groups}
- {follow: {panel: groups, row: 1}, expect: {page: group}}
YAML
python3 - <<'PY'
import json, pathlib
root = pathlib.Path("data/tmp/le-app")
files = {p.relative_to(root).as_posix(): p.read_text(encoding="utf-8") for p in root.rglob("*.yaml")}
pathlib.Path("data/tmp/le-app.json").write_text(json.dumps({"files": files, "note": "First version"}), encoding="utf-8")
PY
curl -s -X POST $B/genui/apps -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' -d @data/tmp/le-app.json
```

You should see `"state": "draft"` and a `version` of 64 characters: the SHA-256 of the files and of the `app.lock` the server wrote. A
refused folder answers `422` with each problem by file. Keep the version:

```bash
export V=<the version printed>
```

**In the UI.** There is no page that uploads a folder: a draft comes from an agent, the local model or the command line. Reload **Applications**: the
application is listed under **Yours** as *draft*. Open it: the pages are down the left, under the banner **Generated; not reviewed. Only
you can see it.** A draft is its author's alone; not even an approver sees it.

<!-- picture: img/t34/02-draft-shell.jpg -->
*(screenshot filled in the heavy run)*

## Step 3 · Drive it on invented rows

A driven session runs the application over rows made from the data contracts' sample values. Nothing is read from a lake, and every write is
a dry run.

**On the command line.**

```bash
curl -s $B/genui/drive/le-connection-note/versions/$V -H "Authorization: Bearer $DRISHTI_TOKEN"
curl -s -X POST $B/genui/drive/le-connection-note/versions/$V/actions/le-counterparty.note-connection \
  -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' \
  -d '{"entity":"CP-1","input":{"connection_note":"Controlled through a voting agreement"},"reason":"Quarterly review"}'
```

The first answer holds the capability (what the application may do), your scenario with any problem, and the synthetic rows
(`"synthetic": true`).

You should see the second answer `"dry_run": true, "driven": true`: the call was checked against the action and its form and
**nothing was submitted**.

**In the UI.** The console has no page for driving: it is what an agent or a test uses. The draft's pages (step 2) are drawn from your own
data as you may read it.

## Step 4 · Propose it, and review it as a second person

**In the UI.** Make a second administrator: **Admin**, **Users**, **New user**, user name `reviewer`, role `admin`
([tutorial 4, step 1](04-share-and-collaborate.md#step-1--make-a-colleague)). Back on the draft, press **Propose for review** in the banner,
then **Propose for review** on the review page. Sign in as `reviewer`, open **Applications**, and choose **Review** under **Waiting for you**.
The review reads top to bottom:

1. **What it may do: changes first**: the tables it reads and the action it may ask for;
2. **Custom code** (only when a page has a code panel);
3. **What changed**, page by page, with the full text differences under *Advanced*;
4. **Checks**: the server's check, run as you, and *Application compiler: Compiled*;
5. **Decision**: **Approve version …** or **Reject** (with words).

<!-- picture: img/t34/03-review.jpg -->
*(screenshot filled in the heavy run)*

<!-- picture: img/t34/04-decision.jpg -->
*(screenshot filled in the heavy run)*

Press **Approve version**. You should see the state become *Approved*; the version it replaces, if any, becomes *Retired*.

**On the command line.** Proposing and approving are a person's call: a personal API token is refused. With sign-in on, the command line
acts as a person with a **signed token** made from the server's token secret in
`DRISHTI_TOKEN_SECRET` ([OPERATIONS_GUIDE.md, security checklist](../guides/OPERATIONS_GUIDE.md#11-security-checklist): whoever holds the secret can act as
anyone, so an operator keeps it):

```bash
person() { PYTHONPATH=tools python3 -c 'import os, sys, servicecred as s; print(s.token_as(os.environ["DRISHTI_TOKEN_SECRET"], sys.argv[1], ["admin"]))' "$1"; }
curl -s -X POST $B/genui/apps/le-connection-note/versions/$V/propose -H "Authorization: Bearer $(person drishti-dev-admin)" \
  -H 'Content-Type: application/json' -d '{"note":"First version"}'
curl -s -X POST $B/genui/apps/le-connection-note/versions/$V/approve -H "Authorization: Bearer $(person reviewer)" \
  -H 'Content-Type: application/json' -d '{"comment":"Reads the two tables and asks for one note"}'
```

Approving as `drishti-dev-admin`, who proposed it, answers `403 DRS-4003` (four eyes).

**The YAML.** The review record is written by the server, not by you; it travels with the application when you promote it (step 6).

## Step 5 · Use it

**In the UI.** Open **Applications** and the application: no banner now. On **Groups**, the first table is the groups over the limit; follow
a group to its **Members**, then a member to **Connection note**. Type a note and a reason, then **Send the note for approval**. A
confirmation shows the action's words above the server's summary of the change; confirm it. Sign in as the other administrator and approve
it in **Approvals**. You should see the note on the record.

<!-- picture: img/t34/05-groups.jpg -->
*(screenshot filled in the heavy run)*

<!-- picture: img/t34/06-note-confirm.jpg -->
*(screenshot filled in the heavy run)*

**On the command line.** The approved version and one page's view, drawn as you:

```bash
curl -s $B/genui/apps/le-connection-note -H "Authorization: Bearer $DRISHTI_TOKEN"
curl -s $B/genui/apps/le-connection-note/pages/groups/view -H "Authorization: Bearer $DRISHTI_TOKEN"
```

## Step 6 · Put it into the module

**In the UI.** There is no page for export: it is an approver's call on the command line or the API.

**On the command line.** Export the approved version, add it to a copy of the module folder, and pack it:

```bash
curl -s -X POST $B/genui/apps/le-connection-note/versions/$V/export -H "Authorization: Bearer $(person reviewer)" -o data/tmp/le-connection-note.export.json
rm -rf data/tmp/large_exposures_py && cp -r <drishti-modules>/modules/large_exposures_py data/tmp/large_exposures_py
python3 tools/drishti.py module app-add data/tmp/le-connection-note.export.json --module data/tmp/large_exposures_py
python3 tools/drishti.py module pack data/tmp/large_exposures_py --out data/tmp/dist
```

**The YAML.** `app-add` writes `apps/le-connection-note/` (the pages, `app.lock`, `review.json`) and names it in the module's manifest:

```yaml
apps:
  - le-connection-note
```

You should see `data/tmp/dist/` hold the module's new package, with `apps/le-connection-note/` inside it.

Install the package as any module release. The server serves the application only while it still matches the installed actions, kinds and
layers; an approver sees a refused one, with its reasons, at `GET /api/v1/genui/promoted`.

## What you should have now

- an approved application that everyone entitled can open, with no model running;
- a note that waited for a second person;
- the module package holding the reviewed application.

## When something goes wrong

| You see | Do this |
|---|---|
| `404` on every `/genui` address | `drishti.genui.enabled` is false: step 1 |
| `422` with `RGK-111` or `RGK-203` when storing | a table or an action is not offered to you: the module is off or not yours, or write-back is off |
| the **Approve** button is greyed | the review page waits until every code panel passes the static check |
| `403 DRS-4003` | you made or proposed the version: another person approves |
| `the server does not compile` in Checks | the server has no application compiler; versions with Elements or code layers cannot be approved there |

## Next steps

- [GENUI_GUIDE.md section 13](../guides/GENUI_GUIDE.md#13-applications-a-folder-of-pages-versions-review): versions, layers and code panels;
- [GENUI_GUIDE.md section 8](../guides/GENUI_GUIDE.md#8-outside-agents-with-a-fixed-token): let an agent make the drafts.

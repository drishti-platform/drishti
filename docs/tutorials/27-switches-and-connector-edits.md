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
track: operate
minutes: 10
level: intermediate
-->
# Tutorial 27 · Switches and connector edits

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Every on/off an administrator sets at run time is an entry of one **ledger** in the Drishti database, and an administrator's edit of a connector is a row of the **override store**.
Nothing is written to your files. In this tutorial you switch an engine off and on and read its history, see which layer decides a switch, edit a connector and see its layers,
reset and restore it, delete a connector that a site file defines and read the answer, and restart to see both kept. Each step shows the UI, the command line and the YAML. The
reference is [SWITCHES.md](../architecture/SWITCHES.md); the click paths are in [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md) and the connector how-to in [DATA_GUIDE.md](../guides/DATA_GUIDE.md).

## Time to complete

About 25 minutes.

## Before you start

- The server running on the demo lakes with sign-in on ([tutorial 1](01-first-15-minutes.md)), signed in as an administrator; a token with `packs:admin` for the command line.
- Only the shipped demo data is used.

## What you will learn

- what a switch is and which layer decides it (launch setting, ledger, site file, release file, shipped default);
- that a switch in Admin leaves your files as they are, and that a hand edit of a file under a ledger entry is "not applied";
- how an Admin edit of a connector is stored, and how reset and restore work;
- what deleting a connector that a file defines does.

## Step 1 · Switch an engine off and on

**In the UI.** Admin → Engines. Pick the **pivot** engine, press **Switch off**, give a reason ("tutorial 27") and confirm. The card says what happened in words (`live`, or `restart needed`).
Open **History**: one line with who, when and why. Press **Switch on** and read the second line.

![Admin, Engines: an engine switched off](img/switches/01-engine-off.jpg)

**From the command line.** Administrators only; a reason is required:

```bash
python3 tools/drishti.py admin engines off pivot --reason "tutorial 27"
python3 tools/drishti.py admin engines history
python3 tools/drishti.py admin engines on pivot --reason "tutorial 27"
```

The same over REST (`POST /api/v1/admin/engines`):

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"reason":"tutorial 27","changes":[{"engine":"pivot","on":false}]}' http://localhost:18480/api/v1/admin/engines
```

**You should see** an answer naming the outcome and the layer that decided, and in `history` the line with your reason.

**The YAML.** The engine's file is untouched; check it:

```bash
git status --short config/engines/pivot.yaml
```

**You should see** nothing: the switch is a row of the ledger (`drishti_switch`), not an edit of `config/engines/pivot.yaml`.

## Step 2 · See which layer decides

**In the UI.** On the engine's card the **source** column names the layer that decided: `setting`, `ledger: this node`, `ledger: all nodes`, `site file`, `release file` or `shipped`.

![Admin, Modules: the modules and what each one switches](img/switches/03-modules.jpg)

**On the command line.** Start the server with the launch setting that wins over everything else, as a Java system property:

```bash
java -Ddrishti.engines.pivot.enabled=true -jar lib/drishti-server-*-exec.jar
```

Switch the engine off in Admin again (or `drishti.py admin engines off pivot --reason "tutorial 27"`).

**YAML.** The launch setting is the key `drishti.engines.pivot.enabled` (environment variable `DRISHTI_PIVOT_ENGINE_ENABLED`); in a settings file it reads `drishti: { engines: { pivot: { enabled: true } } }`.

**You should see** the card say the switch is **recorded** and the source `setting`: the launch setting still decides; the ledger entry is kept and takes effect when the setting is gone.
The order is the launch setting, the ledger entry for this node, the ledger entry for every node, your site file, the release's file, the shipped default.

## Step 3 · Edit a connector in Admin

**In the UI.** Admin → Connectors, pick the `macro-store` connector, **Edit**, change the `description:` line, **Save**. The page shows the layers it is built from: the pack's template,
your site file (read only), your Admin override, and the secrets layer. **Save** stores only what differs from the layers below.

![Admin, Connectors: the connectors and where each one is defined](img/switches/02-connectors.jpg)

**On the command line.**

```bash
python3 tools/drishti.py connector get macro-store
python3 tools/drishti.py connector export macro-store --effective --out macro-store.effective.yaml
python3 tools/drishti.py connector history macro-store
```

**You should see** the effective settings (credentials masked), the effective document written to the file, and the kept earlier texts of the override.

**The YAML.** The override holds only your difference:

```yaml
description: "tutorial 27"
```

## Step 4 · Reset and restore

**In the UI.** Press **Reset**: the override is withdrawn and the layers below decide again. Open **History** and press **Restore** on the earlier text: it is saved as a new edit. (Restore is a button only; the command line reads the history with `connector history` and writes a text back with `connector apply`.)

**On the command line.**

```bash
python3 tools/drishti.py connector reset macro-store
python3 tools/drishti.py connector history macro-store
```

**You should see** the override gone from `connector get`, and the history keeping every earlier text (the newest 50 for a name).

**YAML.** None written: the override row is withdrawn; the layers below (the pack's template, your site file) are untouched.

## Step 5 · Delete a connector that a file or template still defines

**In the UI.** In Admin → Connectors choose a connector that a file or a pack template still defines and press **Delete**.

**On the command line.**

```bash
python3 tools/drishti.py connector delete macro-store
```

**YAML.** None: no file is written or removed. The connector's `enabled` state is a ledger entry; the file or template that defines it stays as it is.

**You should see** the answer in words: `<name> is switched off and hidden; <where> still defines it: remove that file ...`. Drishti never removes your file: the connector is switched
off and hidden, and you remove the file yourself when you want it gone. Enable it again with `connector enable macro-store`.

## Step 6 · Restart and see both kept

**In the UI.** Stop the server and start it again as in [tutorial 1](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on), then open Admin → Engines and Admin → Connectors.

**On the command line.**

```bash
python3 tools/drishti.py admin engines list
python3 tools/drishti.py connector get macro-store
```

**YAML.** None: both choices live in the Drishti database, not in a file.

**You should see** the engine you switched off in Step 1 still off in Admin → Engines (the ledger is read once at start, before any file), and the connector edit of Step 3 still in
Admin → Connectors. A database the server cannot read stops the start in words; it never falls back to files.

## Next steps

- Read [SWITCHES.md](../architecture/SWITCHES.md) for the six scopes and how nodes of a cluster share the ledger.
- [Tutorial 22](22-a-cluster-of-three.md) shows the same switches on three nodes.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| a hand edit of an engine file is "not applied" | a ledger entry says otherwise | reset the switch in Admin, or change it there |
| the switch says `recorded` | the launch setting still decides | remove the setting and restart |
| `DRS-1025` on a module | the module is not loaded on this node | restart after switching it on |
| a literal password refused in a connector edit | secrets come from the secrets layer | name the secret, never write it into the edit |

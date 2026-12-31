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
track: start
minutes: 15
level: beginner
-->
# Tutorial 26 · Your Home

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments). The Homes have no `drishti.py` command; the
> API calls below use `curl` with a token (see [tutorial 1](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line), step 9).

**Your Home** is the page you land on when you sign in: the panels of your role, drawn from figures the server already holds for you. In this tutorial you open
your Home, pick another layout, arrange and hide a panel, read the YAML behind a Home, add a layout of your own in a site copy, put a panel from the library into it
with `requires`, and see the same Home on a phone. Each step shows the UI, the command line (a `curl` call: the Homes have no `drishti.py` command) and the YAML. The reference is
[ROLE_HOME_SUTRAS.md](../architecture/ROLE_HOME_SUTRAS.md); the user's page is [USER_GUIDE.md](../guides/USER_GUIDE.md#your-home).

## Time to complete

About 20 minutes.

## Before you start

- The server and the console running on the demo lakes, with sign-in on ([tutorial 1](01-first-15-minutes.md)), signed in as an administrator (an administrator is offered every Home whose modules are on).
- For Step 4 and later, a copy of the Homes folder you can edit (Step 4 makes it).

## What you will learn

- what the status line, the key figures, the panels and the launch bar of a Home are, and where each comes from;
- how to pick a layout and arrange, hide and bring back a panel, and where the server keeps your choice;
- how a Home file names a template, a measures file and layouts, and how a layout places panels in areas;
- how a panel's `requires` leaves a panel out when a function is switched off;
- what a phone shows.

## Step 1 · Open your Home

**In the UI.** Sign in. `/` opens your Home. Read it from the top: the **status line** (business date, the cut-off, sources up, loads late and failed, engines and
modules up, each toned), the **key figures** (each with its change, a 30-day line and its limit or what it is counted against), then the panels in columns, exceptions
and what needs you first, and the **launch bar** of your commands at the bottom. Click any row: it opens its function.

![Your Home: the panels of your role](img/yourhome/01-home.jpg)

**From the command line.** The Homes you are offered, the one to open first marked, and the Home built for you:

```bash
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:18480/api/v1/homes
curl -s -H "Authorization: Bearer $TOKEN" "http://localhost:18480/api/v1/homes/view?home=operations"
```

**You should see** a list of Homes with one marked first, and a document with the Home's rows read as you (a row you may not see is not in it).

**The YAML.** Which Home a role opens is one setting, `drishti.homes.roles` (role to Home names, first is the default), preset by the distribution and edited in Admin → Roles:

```yaml
drishti:
  homes:
    roles:
      <role>: [operations]
      <admin role>: [administrator]
```

## Step 2 · Pick a layout

**In the UI.** The page head has **Layout**: the Home's variants, for example the operations Home's **Wall** (shown first) and **Cockpit**. Pick **Cockpit**; the same panels are placed with the exceptions first.
Your choice is kept on the server, so it follows you to every browser.

**From the command line.**

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"action":"layout","panel":"cockpit","keys":["operations"]}' http://localhost:18480/api/v1/homes/state
```

**You should see** the state after the change, with `layouts` holding `operations: cockpit`.

**The YAML.** The variants are the Home file's `layouts`; `layout` names the one shown first:

```yaml
layout: wall
layouts:
  wall:                          # the 14-day strip by table beside the load log
    columns: [6, 3, 3]
    areas: ["days log side", "days log more"]
    panels: { days: [table-days], log: [load-log], side: [exceptions, needs], more: [health, components, activity] }
  cockpit:                       # exceptions first
    columns: [4, 5, 3]
    areas: ["side days more", "log days more"]
    panels: { side: [exceptions], days: [table-days], more: [needs, health, components], log: [load-log, activity] }
```

## Step 3 · Arrange and hide a panel

**In the UI.** Press **Arrange my Home**. Each panel shows its own buttons in its header: **Pin**, **Up**, **Down**, **Hide** and, on a panel that needs attention, **Snooze for 4 hours**.
Press **Hide** on the engines and modules panel: it leaves the page, and **Hidden: Show components** above the page brings it back. **Reset layout** puts the Home's own layout back.

![Arrange: move, hide and show the panels](img/yourhome/03-arrange.jpg)

**From the command line.**

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"action":"hide","panel":"components"}' http://localhost:18480/api/v1/homes/state
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"action":"show","panel":"components"}' http://localhost:18480/api/v1/homes/state
```

**You should see** `hidden` in your state hold `components`, then empty again. What you pin, hide, move or snooze is **your own setting** on the server: nobody else sees it.

**The YAML.** `arrange: allow` in the Home file lets a person do this; `arrange: locked` takes the buttons away for everyone.

## Step 4 · The YAML behind a Home

**In the UI.** Admin → Roles shows which Home each role opens; the Home picker in the page head lists the Homes you are offered, and **View as** (an administrator's) opens another Home for a while:

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"action":"viewas","panel":"administrator"}' http://localhost:18480/api/v1/homes/state
```

Anyone but an administrator is refused (`FORBIDDEN`).

**From the command line.** A Home is three files beside each other under `config/homes/<module>/`: the Home, its measures, and the panel library of its module and the kernel.
Read the operations Home's:

```bash
sed -n 17,50p config/homes/core/operations.home.yaml
sed -n 17,28p config/homes/core/operations.measures.yaml
```

**You should see**, in the Home file, `template: home@1`, `measures:`, `layout:` and `layouts:`, and in a measures file the `kpis` (each with `label`, `engine`, `measure`, `limit`,
`fmt`, `open`), `follow` and `events`. Now make a site copy you can edit:

```bash
mkdir -p <site folder> && cp -r config/homes <site folder>/homes
export DRISHTI_HOMES_DIR=<site folder>/homes      # then start the server as in tutorial 1
```

**What it uses.** `drishti.homes.dir` (`DRISHTI_HOMES_DIR`) is the folder the server reads; the shipped one is `<config>/homes`.

## Step 5 · Add a layout of your own

**YAML.** In `<site folder>/homes/core/operations.home.yaml` add a third variant under `layouts`, placing panels of the library in areas:

```yaml
  focus:
    columns: [6, 6]
    areas: ["attention days", "health log"]
    panels:
      attention: [exceptions]
      days: [table-days]
      health: [health]
      log: [load-log]
```

**From the command line.** Ask the server to read the Home files again (administrator):

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" http://localhost:18480/api/v1/homes/admin/reload
```

**In the UI.** Reload the page: **Layout** now lists **focus**. Pick it. **You should see** your four panels in two columns. A mistake in the file (a layout that names a panel no library has) is refused in words when the file is read, and the shipped Home stays.

## Step 6 · A panel from the library, with `requires`

**YAML.** The panel library is the `*.panels.yaml` beside the Homes; a panel is a table, the home tables it reads, an optional mnemonic it `requires` and how it is drawn
(`place`). **From the command line**, read the kernel's first panel:

```bash
sed -n 15,40p config/homes/core/core.panels.yaml
```

**You should see** keys `tables`, `place{present, draw, rows, open}` and `sutra`, and, on a panel that has one, `requires`. **In the UI**, Admin → Functions switches a mnemonic on or off for the site or a role; reload the Home to see the panel come and go. A panel with `requires: <mnemonic>` is left out while that mnemonic is not active for the site or the role (Admin → Functions); a panel whose table nobody serves is left out too, and its neighbours take its room (the `calendar` and `news` panels are absent until a module serves their tables).

## Step 7 · The same Home on a phone

**In the UI.** Open your Home on a phone, or narrow the window under 640 pixels. The panels stack in the order the layout lists them, the buttons are 44 pixels tall, and nothing scrolls sideways.

![The same Home on a phone](img/yourhome/07-phone.jpg)

**You should see** one column of panels, no sideways scroll, and the same status line and figures as on the desktop.

**From the command line:** none; the console draws the phone page. **YAML:** none; the order of the panels is the order the layout lists them (Step 2). A Home's figures follow the live-data rule: a page redraws at most four times a second, with the newest values.

## Next steps

- Read [ROLE_HOME_SUTRAS.md](../architecture/ROLE_HOME_SUTRAS.md) for the Homes and the home tables.
- Add a panel of your own to a module's library ([BUILD_GUIDE.md](../guides/BUILD_GUIDE.md)).

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| no Layout picker | the Home has one layout | add a variant under `layouts` (Step 5) |
| your new layout is not listed | the file was not read again, or it was refused | `POST /api/v1/homes/admin/reload`; read the server log for the file's message |
| a panel is missing | its table is not served, or its mnemonic is off | switch the function on in Admin → Functions; check the module is on |
| `FORBIDDEN` on View as | only an administrator may | sign in as an administrator |

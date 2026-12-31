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
minutes: 15
level: intermediate
-->
# Tutorial 24 · Customize a live page

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

When an administrator has switched the **Sutra designer** on, much of the workbench's work is simpler on a page that already exists: open it, press **Customize** in the page header and change it on the real page with real data. The result is kept as a design in **My drafts** on the Build home, like the workbench's, so the same `design` commands work on it. You take the page of an economy, rearrange it, refresh one panel every 30 seconds with a pause button, keep the result as your own page and reset it, then look at it in **Outline** and **Grid**. The references are [RACHANA_REFERENCE.md › section 3.31, the Sutra designer](../guides/RACHANA_REFERENCE.md#331-the-sutra-designer-customize-describe-outline-and-grid) and [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#11-what-a-sutra-is-and-when-one-applies).

## Time to complete

About 25 minutes.

## Before you start

- [Tutorial 1, Part A](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on) done: a running server and console with the `world-economy` pack (on by default) and the demo lakes, signed in. Anyone may design; saving a design to make it live for everyone needs a reviewer.
- The designer switched on. It is off by default; in the console's settings file set `ui.designer: true`, or start the console with `DRISHTI_UI_DESIGNER=true` ([CONFIGURATION.md](../admin/CONFIGURATION.md)), and restart the console. Off, there is no **Customize** button.
- For the command-line parts: `export B="$DRISHTI_SERVER/api/v1"` (the server's address, the way `DRISHTI_SERVER` is set in [tutorial 15](15-connect-your-data.md)) and an API token in `DRISHTI_TOKEN`.

## What you will learn

- how **Customize** moves, hides and adds panels on a live page, and what it writes;
- how to make a panel **refresh**, and how readers pause it and read its freshness;
- how your page is kept, found, checked and reset from the command line;
- how **Outline** and **Grid** show the same draft.

## Step 1 · Open the page and press Customize

**In the UI.** Open `/v/economy/ECON-ABW`: the page of Aruba's economy. Press **Customize** in the page header. A yellow bar
says *Customizing · only you see changes until you share*, with **Cancel** and **Done**; every panel gets a dashed outline, a handle
and its tools; the side panel on the right lists what you can do. The data stays live and is read as you (your roles and masks).

![The page of an economy in Customize: the yellow bar, a dashed outline on every panel and the side panel](img/t24/01-customize.jpg)

Try the basic tools: drag a panel's handle onto another panel (or use ↑ and ↓) to **move** it; **Hide** a panel (it is listed under
*Hidden*, where **Show** brings it back). **Add to this page** searches the UI kit by what a part shows (*chart*, *note*, *map*): click a
card or drag it onto the page.

**You should see** the yellow bar, a dashed outline and tools on every panel, and the side panel with *Refresh* and *Add to this page*. A
part you add opens its **settings** at once; a part you added has **Remove** (with **Undo** for a few seconds), the pack's panels have
**Hide**.

**What it writes.** **Show the Sutra**, at the foot of the side panel, shows the whole YAML read-only. Your page has its own name, so
it never stands for the pack's Sutra:

```yaml
# My page, saved by the Sutra designer (Customize). Only I see it until I share it; Reset goes back to the pack's page.
rachana: 1.2
sutra: my-economy
version: 1
match: { kind: economy }
panels:
  - { use: series-line@1, with: { id: growthPath, ... } }   # the pack's own fragments, as on the pack's page
  - { use: ranked-bars@1, with: { id: sectors, ... } }
  - { use: explainer-note@1, with: { id: note } }           # added from the kit
```

A hidden panel is kept in the design's notes, not in the Sutra, so *Show* restores it exactly.

**From the command line.** The pack's page as your token sees it, in text tables, and which Sutra draws it and why:

```bash
python3 tools/drishti.py view get economy/ECON-ABW
python3 tools/drishti.py view explain economy/ECON-ABW
```

**The YAML** of this step is the page's own Sutra, the block above. Your change is drawn at once but not kept until **Done** (step 3).

## Step 2 · Refresh every 30 seconds

**In the UI.** In the side panel, **Refresh** *[Real GDP growth ▾]* every *[30 seconds ▾]* (*never (off)* removes it). The panel's data is fetched
again every 30 seconds without reloading the page: only panels that changed are redrawn. In the panel's header: **pause/resume**,
**every …** (only as slow as the Sutra's interval or slower) and how fresh it is, *updated 12 s ago*, ticking. **Pause all**, above the
panels, pauses the page.

When a source is behind, the panel says *stale* in amber; when it fails, the panel keeps what it showed and names the source and the time
of what it shows.

A live page follows one rule: a panel redraws at most four times a second and always with the newest values, however fast data arrives, so a quick feed never makes the page flicker.

**You should see** *updated … s ago* ticking in the panel's header, and the panel fetched again every 30 seconds with the page left where
you scrolled.

**What it writes.** On the panel (or on the use, or the whole Sutra):

```yaml
  - id: growthPath
    kind: line
    refresh: 30                 # or { every: 30, user-can-pause: false }
```

Never faster than the console's `views.refresh_min_seconds` (default 5).

**From the command line.** Your pause and interval choices are kept for you, per screen, in your settings:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" $B/me/settings            # ... "refresh": {"economy/my-economy": {...}}
curl -s -X PATCH -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' \
     -d '{"refresh": {"economy/my-economy": {"panels": {"growthPath": {"paused": true}}}}}' $B/me/settings
```

## Step 3 · Done: your page

**In the UI.** Press **Done**. The page now opens with your version, marked *Your page* in the header (that link opens the pack's page).
Customize again to go on; **Share** makes a read-only link to your design; **Reset to the pack's page** removes your version.

**You should see** the page without the yellow bar, with *Your page* in its header and your changes in place.

**From the command line.** Your page is an ordinary design in **Create → Build home → My drafts**, so the `design` commands work on it, and a flag says
which design is your version of each kind's page:

```bash
python3 tools/drishti.py design list                                    # find your page and its id
python3 tools/drishti.py design get <id> --yaml -o my-page.sutra.yaml   # the Sutra the designer wrote
python3 tools/drishti.py sutra lint my-page.sutra.yaml                  # the same checks the server runs
python3 tools/drishti.py design check <id>                              # run it against its samples
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" $B/me/pages            # {"economy": "<id>"}
curl -s -X DELETE -H "Authorization: Bearer $DRISHTI_TOKEN" $B/me/pages/economy   # Reset: the pack's page again
```

**The YAML** is `my-page.sutra.yaml`, the file above. Edit it in your editor and `design save <id> my-page.sutra.yaml` puts it back: the page shows your edit.

## Step 4 · Outline and Grid: the same draft, other views

The modes of the designer (Customize, Describe, Outline, Grid) edit one draft; the switcher carries it from one to the other.

![Outline: the screen as a list of sections and panels](img/t24/02-outline.jpg)

![Grid: the screen as a spreadsheet of cells](img/t24/03-grid.jpg)

**In the UI.** **Outline** shows the screen as a list: its sections, the panels in each, with a line in plain words. Drag to reorder; each
item has its width, area, section and refresh interval. **Grid** shows the screen as a spreadsheet: columns A, B, C (each header says its
width, such as *7/12*) over the Sutra's `layout.areas`, and each cell's panels written as formulas. A screen without areas is one column;
**Make it a grid** gives each panel an area. Drag the edge between two column headers to change the widths (`layout.columns`). On a phone
Grid offers Outline.

**You should see** the same draft in each mode: a change made in Outline is there in Grid and in Customize.

**From the command line.** The mode you open first is a setting of yours (`customize`, `describe`, `outline` or `grid`; **Open first** beside
the modes does the same):

```bash
curl -s -X PATCH -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' \
     -d '{"designerMode": "grid"}' $B/me/settings
```

With Grid or Outline, Customize on a page then opens that mode with the page's draft. **The YAML** of Outline and Grid is the same Sutra: Grid writes `layout.areas` and `layout.columns`, Outline the order of `panels:` and each panel's `area` and `refresh`.

#### What you have, and what comes next

Your own version of an economy page, in **Create → Build home → My drafts**, seen by nobody else. To make it live for everyone, open it in the
workbench and **Submit for review** ([RACHANA_REFERENCE.md › Screen designer and the Build workbench, section 3.22](../guides/RACHANA_REFERENCE.md#322-saving-and-proposing)),
or `drishti.py design propose <id>`. The designer also builds a screen from one line (**Describe**), opens a linked record on a click and
lets people edit records in a form: see the reference.

## Next steps

- [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#331-the-sutra-designer-customize-describe-outline-and-grid): every mode of the designer in full; [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md) lists every option of every panel and control.
- [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#201-fragments-events-children-refresh-and-forms) writes a screen by hand.
- [REPORTS.md](../guides/rupaka/REPORTS.md): how a report page hosts Sutra panels (the Rūpaka guide and tutorial of the report page, Part 3, cover it step by step).

## If something goes wrong

| You see | Meaning |
|---|---|
| no **Customize** button; `/designer/...` answers 404 | the designer is off: `ui.designer: true` (or `DRISHTI_UI_DESIGNER=true`) and restart the console |
| a refresh interval faster than 5 s is not offered | the console's `views.refresh_min_seconds` (default 5) |
| `DRS-2057` in `sutra lint` | an event or source reads a panel that does not exist (a renamed panel id) |
| `DRS-2059` | the `layout:` names an area the picture does not have |

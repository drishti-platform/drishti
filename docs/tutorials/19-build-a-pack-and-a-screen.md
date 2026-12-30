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
minutes: 35
level: intermediate
-->
# Tutorial 19 · Build a pack and a screen

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

From your own data to a pack and a screen. Part A turns a schema and a folder of data into a pack and deploys it. Part B reads a shipped screen with a map panel and opens it in the Build workbench. The next tutorials continue on the same page: [the Sutra designer on a live page](24-customize-a-live-page.md) and [computed panels](25-computed-panels.md). Every step shows the UI, the command line and the YAML. (A pack can also carry Python: a Python module or engine from the module template is built the same way and deployed as a `.dmod`; see [DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md) and the [module SDK](../guides/DEVELOPER_GUIDE.md#16-the-module-sdk).)

## Time to complete

About 35 minutes in all; each part can be done on its own day.

- Part A · Build a pack from your data: About 20 minutes.
- Part B · Design a screen in the workbench: About 15 minutes (steps 8 and 9).

## Before you start

- [Tutorial 15](15-connect-your-data.md) done: the connector `desk-quotes` exists and runs (check with `python3 tools/drishti.py connector get desk-quotes`: origin `admin`, state `running`).
- Signed in as the development administrator. The server needs `DRISHTI_STUDIO_SAVE=true` ([tutorial 1, step 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), and deploying a pack needs the administrator.
- The console's Python for the command-line part (the interpreter you already run Drishti with; nothing is installed for you, `python3 tools/drishti.py setup` only checks it): it has the Drishti Lake wheel and `pyarrow`, which `pack make` uses to write its Delta store, and the server's jar (Java 25) for the Sutra drafts.
- The data: `docs/tutorials/data/schemas/desk-quote.schema.json` (a JSON Schema titled *Desk quote*, with a description for every field) and `docs/tutorials/data/desk-quotes/` (the ten day folders, one `desk-quote.jsonl` each).
- For Part B (the workbench): a running server and console with the `world-economy` pack (on by default), signed in, and the server started with `DRISHTI_STUDIO_SAVE=true`.

The country pages of the map step are the `world-economy` pack's, published data from the World Bank (CC BY 4.0), UNDP (CC BY 3.0 IGO) and the CIA World Factbook (public domain), plus IMF forecasts that are **internal only**, fetched by `drishti.py feed run world-economy`. Each source, its licence and how to refresh it: [External data](../guides/WORLD_DATA_GUIDE.md).

## What you will learn

**Part A · Build a pack from your data**

- what **Create → New pack** does with schemas and a folder, in five steps;
- how the schema's descriptions, enums and formats become labels, help text and the look of the screen;
- how to read the checks the server runs before it deploys, and what a deploy changes;
- how to roll a pack back, and what is kept for it;
- `pack make`, `pack verify`, `server packs deploy`, `history` and `rollback`.

**Part B · Design a screen in the workbench**

- the **`map`** panel: a country highlighted, its regions, a click that opens the country's page;
- how a design is saved as a draft and how it goes live.

### Part A · Build a pack from your data

A **pack** teaches Drishti about one kind of thing: what a desk quote is, which field is its id, how its screen looks, what each field means. In tutorial 15 you connected a folder
of desk quotes, but no pack knew what a desk quote is. Now you build that pack from a JSON Schema and the folder itself, check it, deploy it without a restart, roll it back, and
do the same from the command line with `pack make`.

## Step 1 · Bring the sources

**In the UI.** Open **Build**, then **New pack**. Choose the file `desk-quote.schema.json`, then **Choose a folder** and pick `docs/tutorials/data/desk-quotes`.

![Step 1: one schema and ten data files read in the browser, with their rows, sizes and a sample of each](img/t05/01-sources.jpg)

You should see the schema listed, then the ten `desk-quote.jsonl` files with their rows (6 each), sizes and *6 documents sampled*, and a total line: `1 schema, 10 data files, 60 rows read`. **Your files are
read in your browser**: a reservoir sample of each, with the counts and the schema, goes to the console, never the whole folder. Press **Next**.

**From the command line** the whole of Steps 1 to 5 is one command (schema first, then the data folder; the options are in [BUILD_GUIDE.md section 8.6](../guides/BUILD_GUIDE.md#86-the-command-line)):

```bash
python3 tools/drishti.py pack make --schema docs/tutorials/data/schemas/desk-quote.schema.json docs/tutorials/data/desk-quotes/2026-09-30/desk-quote.jsonl \
    --name desk-quotes --code DQP --mnemonic desk-quote=DQ --connector desk-quotes --out build/desk-quotes-schema
```

You should see the key, the date and the Sutras it drafts and the closing line `pack check passed, pack verify passed`, as in Step 7. **The YAML:** none yet; the sources are the schema file and the JSON Lines, and the step only reads them.

## Step 2 · Read what was detected

![Step 2: one kind, desk-quote, with its key, business date and mnemonic](img/t05/02-kinds.jpg)

You should see one kind, **desk-quote** (named from the schema's title, *Desk quote*), with every data file matched to it (by its file name), and a card: **Key field** `ID`
(chosen because it is named id, and required), **Business date field** `AS_OF` (a date-time named like a business date), the **mnemonic** `DQ`, links to other kinds (none), and
the field list (8 fields). The amber line says `no id-like field is unique in all 60 sample documents: ID`. That is a heads-up, not an error: every day has a quote with the same
id, because each day is a snapshot of the same six instruments. Within one day `ID` is unique, and the business date separates the days.

The card is where you decide: rename the kind, pick another key, split into Sutras by a field (a Sutra is one screen layout) or add links. Every change redoes the plan. **From the command line** the same choices are `--kind`, `--key`, `--date`, `--match` and `--mnemonic`; **in the YAML** they end up as `kinds:` and `graph.fields` in `pack.yaml` (Step 5). Had you
named the kind `quote`, the card would flag it: *another pack already defines it* (`news-and-markets`). Press **Next**.

## Step 3 · Name the pack

![Step 3: the pack's name, code, title, version and description; the kind's source and connector name](img/t05/03-pack.jpg)

Set name `desk-quotes`, title `Desk quotes`, a description, leave the version `1.0.0` and set the code `DQP` (typed alone on the command line, `DQP` opens the pack's overview).
**From the command line** these are `--name`, `--title`, `--version`, `--code` and `--connector`. **The YAML** is the head of `pack.yaml`: `name`, `title`, `version`, `code`, and the `connectors:` and `routes:` that name the connector (a pack's template, read in memory; the site's own file or Admin override of the same name decides over it, [DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors)). In the table of kinds set the **Source** of `desk-quote` to *File connector (JSON Lines per day)* and its **connector name** to `desk-quotes`: a pack refers to its data by a
logical connector name only, and that is the connector you made in tutorial 15. You should see the table read `desk-quote | DQ | File connector | desk-quotes`. Press **Next**.

## Step 4 · Preview every screen

**From the command line** the drafts are `sutra design` (inside `pack make`), and `python3 tools/drishti.py sutra preview <file>` renders one on its samples. **The YAML** is the Sutra, shown in the Sutra tab below.

![Step 4: one Sutra drafted, rendered on a real sample, with tabs Preview, Sutra, About text, Samples and Checks](img/t05/04-preview.jpg)

You should see the server draft the screen (a background job with a progress bar), then a list with one entry, `desk-quote-default`, badged *ok*, and its **Preview**: the real
view of a desk quote built from a real sample (`Q-BUND10Y` or another), with a strip of bid, ask and mid and a *Details* panel. The `df4` format on `BID`, `ASK` and `MID` is in the
schema (`x-drishti-format`), because a price of 1.0835 must not show as `1`. The tabs: **Sutra** is the YAML, **About text** is what *About this page* will say, **Samples** and
**Checks** show each panel against each sample.

![The Sutra tab: the YAML the wizard wrote, ready to edit](img/t05/05-sutra.jpg)

You should see the screen as text: a `match` (kind desk-quote), a `title`, a `strip` and a `kv` panel whose labels come from the schema, each bound to an UPPER_SNAKE path
(`bind: $.MID`). A Sutra is just a file; *Open in the workbench to refine* makes a design of it (Part B).

## Step 5 · Output and deploy

**From the command line:** `pack bundle`, `pack verify` and `server packs deploy` (Step 7 has them with their output). **The YAML:** `pack.yaml` (kinds, mnemonics, `connectors:`, `routes:`), `sutras/<kind>/*.sutra.yaml`, `config/about.yaml` ([BUILD_GUIDE.md section 8.7](../guides/BUILD_GUIDE.md#87-the-pack-that-comes-out)).

**In the UI.**
![Step 5: the bundle with its checksum, how to verify it, and the hand-off to Admin → Packs](img/t05/06-output.jpg)

You should see the **bundle** `desk-quotes-1.0.0.tar.gz` with its SHA-256 and the command that verifies it (`drishti.py pack verify`). Press **Check and deploy in Admin → Packs**.

![Admin → Packs: the server's checks of the archive, and what a deploy would change](img/t05/07-deploy-checks.jpg)

You should see the server unpack the archive and check it: checksum, unsigned (a note, not an error), no path leaves the pack folder, `pack.yaml`, every file listed and matching, the server version it
needs, `sutra lint` and `sutra test` passed, and the dependencies. Under **What it changes**: `desk-quotes 1.0.0 is a new pack: it is loaded when you deploy it`, with counters
for breaking, selection, layout and other changes (all 0 for a new pack). Press **Deploy desk-quotes 1.0.0** and confirm in the page's own dialog (the version must be X.Y.Z, as here).

![The history: a deploy of desk-quotes 1.0.0 by you](img/t05/08-deployed.jpg)

You should see, after a moment, a line in **History and roll back**: `deploy desk-quotes 1.0.0`. The pack is in use now, with no restart. Open one of its quotes:

```text
DQ Q-EURUSD <GO>
```

![The view of a desk quote: bid, ask and mid with four decimals, and the details](img/t05/09-quote.jpg)

You should see the quote's view: `Q-EURUSD` with the title pill `Desk quote · Q-EURUSD`, the strip (mid, bid, ask), the panel of details (id, instrument, currency, bid, ask, mid, venue,
when it was struck). The panel *How this view was built* names the layout (`Sutra desk-quote-default v1`) and the source that served the view: `desk-quotes`, the connector of
tutorial 15. The figures are the ones of the desk's quotes of tutorial 15. Type `DQP` alone to see the pack at a glance.

If the deploy is refused with `DRS-5001 cannot load 'desk-quotes': kind quote is defined by both pack 'news-and-markets' and pack 'desk-quotes'`, the kind was left as `quote`:
the server puts the old files back by itself (the history says *reverted*); rename the kind in Step 2 and build again.

## Step 6 · Deploy again, and roll back

**In the UI.** Build the pack a second time with the version `1.1.0` (it takes the same steps) and deploy it. Admin → Packs now keeps the version it replaced.

![Versions kept for a rollback, and the history of deployments](img/t05/10-versions-kept.jpg)

You should see a table **Versions kept for a rollback**: `desk-quotes 1.0.0`, with a **Roll back to this** button, above the history. Press it and confirm in the dialog. The running version is never offered here, and a version deployed twice is kept once.

![After the rollback the history shows it, and the pack is back at 1.0.0](img/t05/11-rolled-back.jpg)

You should see a new line in the history, `rollback desk-quotes 1.0.0`, replacing `1.1.0`. A rollback is itself kept, so it can be undone. If a new version cannot be started the server puts the old
files back by itself, and the history says *reverted*.

**From the command line**, Steps 5 and 6 are `server packs deploy` (`--preview` first) and `server packs rollback desk-quotes --version 1.0.0` on the bundle the page downloaded; `server packs history --pack desk-quotes` lists the deploys and the versions kept ([BUILD_GUIDE.md section 10.1](../guides/BUILD_GUIDE.md#101-after-pack-make-the-folder-verify-preview-deploy-history-and-rollback) shows them with real output). **The YAML:** only `version:` in `pack.yaml` changes between the two builds.

## Step 7 · The same from the command line: `pack make`

**In the UI** this is the wizard of Steps 1 to 5. **The YAML** it writes is the folder `build/desk-quotes/pack/desk-quotes` (`pack.yaml`, the Sutras, tests and `config/about.yaml`).

Without the page: one command turns a folder of JSON Lines into one folder you can deploy: the pack, the data in a Delta Lake partitioned by business date, a checksummed bundle, a server
configuration and start scripts. `pack make` wants the ids in what it reads to be unique, so give it one day's file (later days are added with `data ingest`):

Run these from the Drishti folder (the repository root, or the install folder of a release).

```text
$ python3 tools/drishti.py pack make docs/tutorials/data/desk-quotes/2026-09-30/desk-quote.jsonl --kind desk-quote --match VENUE --name desk-quotes --version 1.2.0 --out build/desk-quotes
read 6 desk-quote document(s)
key:   ID  (named id, present and unique in all 6 documents)
date:  AS_OF  (date-valued, named like a business date, 1 distinct date(s))
6 documents, 1 kind(s), 2 group(s)
drafting 2 Sutra(s) with one `sutra design --each` run ...
kind            group                                          docs samples  sutra
desk-quote      VENUE=Reuters                                     6       5  desk-quote-reuters
desk-quote      (all)                                             6       5  desk-quote-default
  desk-quote 2026-09-30: 6 rows
kind                business date        rows
desk-quote          2026-09-30              6
total rows: 6
Dated store (delta): 6 rows written to build/desk-quotes/data/delta (domain desk-quotes); 0 document(s) without a date or id skipped
pack written to build/desk-quotes/pack/desk-quotes
sutra lint: exit 0
ok      build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-default.v1.sutra.yaml
ok      build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-reuters.v1.sutra.yaml
sutra test: exit 0
     desk-quote-default: help coverage 7/7 (100%)
ok   build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-default.v1.sutra.yaml (5 samples)
     desk-quote-reuters: help coverage 7/7 (100%)
ok   build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-reuters.v1.sutra.yaml (5 samples)

== pack check
== desk-quotes: sutra lint: exit 0
ok      build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-default.v1.sutra.yaml
ok      build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-reuters.v1.sutra.yaml
== desk-quotes: sutra test: exit 0
     desk-quote-default: help coverage 7/7 (100%)
ok   build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-default.v1.sutra.yaml (5 samples)
     desk-quote-reuters: help coverage 7/7 (100%)
ok   build/desk-quotes/pack/desk-quotes/sutras/desk-quote/desk-quote-reuters.v1.sutra.yaml (5 samples)

== pack bundle
bundled desk-quotes 1.2.0: 19 files
  build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz
  sha256 2ef97e13fb4c877ccacb3e784fac0e9155de9035db937dd793283c5a42940d5c

== pack verify
verify build/desk-quotes/bundle/desk-quotes-1.2.0.tar.gz: desk-quotes 1.2.0
  checksums ok
  schema    ok
  server    ok
  sutra     ok
verified

pack make: build/desk-quotes
  2 Sutra group(s) for 6 desk-quote document(s), 1 date(s) in data/delta; pack check passed, pack verify passed
next: read build/desk-quotes/README.txt; to start a server on this folder alone, the lines of its step 3; on a running one, copy build/desk-quotes/pack/desk-quotes into its ...
```

You should see it choose the key and the date and say why, one Sutra for each venue (Reuters has one of its own, plus a catch-all), then run `pack check` and `pack verify` and finish with
`pack check passed, pack verify passed`. (`pack make` reads the data only, not the schema: its Sutras show the prices with the default number format. The page of Steps 1 to 5 reads the
schema's `x-drishti-format: df4` too.) The folder it made (the pack, a checksummed bundle, a server configuration, start scripts), verifying and previewing the bundle, the deploy, the history and the rollback from the command line
are in the [build guide, section 10.1](../guides/BUILD_GUIDE.md#101-after-pack-make-the-folder-verify-preview-deploy-history-and-rollback).

### Part B · Design a screen in the workbench

A screen in Drishti is a **Sutra**: a small YAML file that says which entities it applies to and what to show. The Build workbench makes one from your own sample documents, with a live preview. Here you read a screen that ships, a country page with a **map** panel, open the map example in the workbench as your own copy, and see how a design goes live.

## Step 8 · A map on a screen

**From the command line:** `python3 tools/drishti.py view get jurisdiction/JUR-AUS` prints the page as text tables. **The YAML** is the Sutra panel below.

A panel of kind **`map`** draws a world map from a country code in the document, with shapes that ship with the console (no tiles, no map service, nothing fetched from the internet). Look at one that is already in the world-economy pack: type `JUR JUR-AUS` and press Enter, the jurisdiction of Australia.

![The page of JUR-AUS: the strip (Australia, Canberra, population 27.61, area), the panel "Where it is": the world map with Australia in the accent colour and its name, small countries as dots, and "Open a country" under it](img/t06/12-map-live.jpg)

You should see, in the panel **Where it is**, the world with **Australia highlighted** and named, the small island states as **dots** (they are too small for the world shapes, but they can still be clicked), and **Open a country** under the map: the same countries as a list, for the keyboard and for screen readers. Move the pointer over another country.

![The pointer over Indonesia: the country turns blue and a tooltip says "Indonesia, click to open"](img/t06/13-map-hover.jpg)

You should see the country change colour and a tip, `Indonesia · click to open`. Click it.

You should see **Indonesia's own page** (`JUR-IDN`), with the map now highlighting Indonesia. The panel that did all of this is three lines of the pack's Sutra, `modules/external_data/packs/world-economy/sutras/politics-and-society/jurisdiction.v1.sutra.yaml`:

```yaml
- id: geography
  kind: map
  title: Where it is
  highlight: $.ISO3                                   # the country to colour: an ISO alpha-3 or alpha-2 code, or its English name
  link: { kind: jurisdiction, id: "JUR-{iso3}" }      # a click on a country opens this entity (the id is built from the country's code)
  height: 11
```

`highlight` takes the country (or a list of them) from the document; `region: $.ISO3` draws the **regions** of a country instead (its states, provinces or counties, from ISO 3166-2 codes such as `AU-NSW`); `link` makes a click open another entity (`{iso3}` is the map's own code of the country clicked), and a `shade: { kind: economy, field: $.GDP_PER_CAPITA, by: $.ISO3, fmt: amount0, label: GDP per capita (USD) }` colours the countries by a figure read across a kind (the economy page of the same pack does exactly that). Now build one yourself in the workbench: **Build**, **New screen**, the tab **Examples**, and open **map**: it opens as **your own copy**, with its own sample document.

![The workbench with the map example: the sample map.json, the palette on the left with metric, map, kv, status ..., and the canvas with the two panels The world and Its regions](img/t06/14-map-workbench.jpg)

You should see the canvas with **two map panels** (the world with Australia in the accent colour, and Australia's regions: Northern Territory, Queensland, Western Australia, South Australia, New South Wales ...) and a **Facts** panel below them. The **palette** on the left, **Add a panel**, lists the kinds; `map` is the one with the globe.

![The palette: metric, map, kv, status, provenance, markdown, table, ladder, pivot, tabs, line, area, each with an Add button](img/t06/15-map-palette.jpg)

You should see `map` among the kinds with an **Add** button (or drag it onto the canvas); the **YAML** tab shows the lines above, and the **Inspector** takes `highlight`, `region`, `link` and `shade` as boxes. In the example's YAML the two panels are `highlight` and `region` on the same country field: the same field, two views of it. [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) and [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one) have the rest of the options, and the reports have a map visual of their own ([the reports tutorial, Part A](../guides/rupaka/REPORTS.md#part-a--your-first-bi-report)).

## Step 9 · Save it, and how it goes live

**The YAML:** a design is a Sutra (`design get <id> --yaml` prints it; `design save` replaces it with a file).

The design is yours (see **My drafts** on the Build home). To make it live for everyone: **Submit for review**, a reviewer with the approve power reads the diff and the evidence, and approves; or export it as a pack
fragment (**Ship**) and put it in a pack. [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) walks through proposing and approving as two people; from the command line,
`drishti.py design create|save|check|propose` and `drishti.py approvals approve` do the same over REST ([CLI_REFERENCE.md](../guides/CLI_REFERENCE.md)).

You should see, under **Create → Build home → My drafts**, your copy of the map example with the status *draft* and your edits listed.

#### On a live page: the Sutra designer

When an administrator has switched the **Sutra designer** on, much of the workbench's work is simpler on a page that already exists: open it, press **Customize** in
the page header and change it on the real page with real data. The result is kept as a design in **My drafts** on the Build home, like the workbench's, so the same `design`
commands work on it.

## Next steps

- [Tutorial 24 · Customize a live page](24-customize-a-live-page.md): change an existing page in plain words.
- [BUILD_GUIDE.md section 8](../guides/BUILD_GUIDE.md#8-the-pack-designer-create--new-pack) lists every rule (keys, links, formats, enums, splitting a kind); [CLI_REFERENCE.md](../guides/CLI_REFERENCE.md) the commands; [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md) how a pack is laid out; [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#8-deploy-promote-and-roll-back-by-copying) how to promote a pack between servers.
- Where the pack's data may live: [the stores guide](../guides/stores/README.md) (Delta, Iceberg, PostgreSQL and Aerospike are equal lake stores); to keep the newest dates in memory, see [hot memory](../guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates).
- [Tutorial 14 · Load files with the data inbox](14-load-files-with-the-data-inbox.md) keeps the screens' data fresh.
- [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) is the workbench reference; [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one) shows each of the 22 panel kinds with a picture.
- [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#11-what-a-sutra-is-and-when-one-applies) is the language guide; its [section 20.1](../guides/BUILD_GUIDE.md#201-fragments-events-children-refresh-and-forms) writes a screen by hand.

## If something goes wrong

| You see | Meaning |
|---|---|
| the amber `no id-like field is unique` | your ids repeat across days; with a business-date field that is correct. If the ids should be unique, pick another key in the card |
| a kind flagged *another pack already defines it*, or `DRS-5001 ... kind quote is defined by both pack ...` | rename your kind in the card (`desk-quote`): two packs cannot own one kind |
| the deploy checks show a red line | read it: a checksum, a `pack.yaml` problem or a Sutra that fails its tests; the pack is not deployed |
| `DQ` does not open anything | the pack is not loaded: look at Admin → Packs; and the connector must run (tutorial 15) |
| `pack make` says no unique key | pass `--key FIELD`, or give it one day's file |
| the workbench says the design changed in another tab | reload it: the other tab's edit wins, nothing is lost (Versions) |

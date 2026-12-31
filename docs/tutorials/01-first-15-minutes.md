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
# Tutorial 1 · Your first 15 minutes

From nothing to a running Drishti: install it, build the demo lakes, start the server and the console with sign-in on, sign in, open an economy, search, try the search form, look at business intelligence and make a token for the command line. Every step says what to do in the UI, on the command line and, where there is one, in YAML. The next four tutorials build on it: [look up anything](02-look-up-anything.md), [query by form](03-query-by-form.md), [share and collaborate](04-share-and-collaborate.md) and [an entity over time](05-an-entity-over-time.md).

**Someone already runs a demo server for you?** Skip steps 1 and 2: ask for its address, start at [Step 3](#step-3--sign-in) and use [Step 9](#step-9--make-a-token-for-the-command-line) for your token. Steps 1 and 2 are the install, done once per machine.

## Time to complete

About 25 minutes after the one-time build and the demo lakes.

## Before you start

You need a Linux, macOS or Windows machine with Java 25, Python 3.13 ([the minimum](../guides/OPERATIONS_GUIDE.md#21-prerequisites)) and git ([uv](https://docs.astral.sh/uv/) only when you build Drishti Lake's wheel from a git clone; the source zip and the wheel pack carry it). Nothing else: no database, no Docker. On Windows follow [OPERATIONS_GUIDE.md (Windows)](../guides/OPERATIONS_GUIDE.md#4-drishti-on-windows) for the same steps in PowerShell, and write every `python3 tools/drishti.py ...` below as `py -3.13 tools\drishti.py ...`.

These tutorials run on the **quick-start environment** of [data/testdata/README.md](../../data/testdata/README.md): the packs of the stock modules (`external_data`, `market_data`, `news_and_events`, `reference_data`) reading the **demo lakes**, built from the test data. The market data holds sixty business days; the public-data packs (world economy, central banks and the others) hold a snapshot, loaded as of its own date. The world data and its licences are in [WORLD_DATA_GUIDE.md](../guides/WORLD_DATA_GUIDE.md).

In these tutorials `<GO>` means "press Enter", commands are run from the repository root, and the server and the console are the two programs of [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine): the **server** reads the data (port 18480), the **console** is the web pages you open (port 17480).

## What you will learn

- how to build Drishti, build the demo lakes and start it with sign-in on (the way every tutorial here runs);
- how to sign in, and what the home page and the top bar offer;
- how to open an entity by typing a command (`ECON ECON-CAN`), and what a view is made of;
- how to find entities by what they contain, and by filling in a form;
- where business intelligence (BI) lives;
- how to make a token so the command line can use your server.

<a id="part-a--install-start-and-look-around"></a>

**Install, start and look around**

Install Drishti, build the demo lakes, start it, sign in, open an economy, search, try the search form and look at business intelligence. At the end you will also have a token that lets the command line talk to your server, which the data and build tutorials use.

## Step 1 · Install, build and check the machine

**In the UI.** In IntelliJ IDEA run **Drishti: build all**, then in PyCharm run **Drishti: build demo lakes** ([IDE_GUIDE.md](../guides/IDE_GUIDE.md#13-the-maven-build-launchers)).

**From the command line:**

```bash
# in the platform folder: the source zip, or `python3 clone_all.py --release <release>` (QUICKSTART_DEVELOPERS.md sections 1 and 2); a clone of drishti alone cannot build
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64     # your Java 25
export PATH="$JAVA_HOME/bin:$PATH"
python3 build_all.py --release <release> --skip-tests    # the products, then Drishti's jar AND modules (Windows: py -3.13 build_all.py ...)
cd drishti                                               # or, in drishti/ alone later: python3 tools/drishti.py build all
(cd drishti-console && python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt)                          # your pip command 1
(cd drishti-console && python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r ../config/compute/locks/python.lock)       # your pip command 2
python3 tools/drishti.py setup        # checks them: "Drishti is ready."
```

(The Python is yours: the system's, a dedicated one, or a virtual environment you made yourself; Drishti makes none.)

Then build the demo lakes, sixty business days ending on today's business date, so that past dates and **Compare** work ([tutorial 2](02-look-up-anything.md)). The lake tool also tells a
running server that the data changed (when none is running it leaves a note the server reads at its first start):

```bash
python3 tools/drishti.py lake demo
```

You should see a line for each table it writes, then a `Demo lake ready` line with the lake's folder, its number of tables and the business dates it holds, which end on *your* today's business date. The test data's own dates are 2026-07-08 to 2026-09-30 (`--as-of data` keeps them); the public-data packs hold one snapshot.

Now ask the machine whether it is ready: `python3 tools/drishti.py doctor` prints green, yellow and red lines, each red or yellow with a fix.

You should see no red line and `doctor: all clear` (the exit is 0). The two `port` lines say what is on the ports: with nothing started they say *free*; once the server and the console run they say
*in use by Drishti*.

## Step 2 · Start the server and the console with sign-in on

**In the UI.** Run **Drishti: run server (demo)**, then **Drishti: run console**. The first reads the lakes with the samples off (`DRISHTI_DEMO_ENABLED=false`), with
security on and a development administrator; the second signs people in with the same token secret.

**From the command line.** In the repository root, `tools/drishti.py` starts both with the same settings as the run configurations
(`--demo`: the lakes with the samples off, security on, a development administrator, the same token secret for the two):

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
python3 tools/drishti.py start server --demo --background     # Windows: py -3.13 tools\drishti.py start server --demo --background
python3 tools/drishti.py start console --demo --background    # Windows: py -3.13 tools\drishti.py start console --demo --background
python3 tools/drishti.py status
```

The secrets `--demo` uses are the development ones of the run configurations, and the command says so: fine on your own machine, never on
a shared one (production checklist). Every option: [DEPLOYMENT_AND_QA_GUIDE.md › section 7](../DEPLOYMENT_AND_QA_GUIDE.md#7-start-the-server-and-the-console).

You should see `server: up on http://<this machine's address>:18480` and `console: up on http://<this machine's address>:17480`, then
`status` listing both `running` and `UP`. In the server's log, `data/logs/server.log`, you should see `Started DrishtiApplication`. Check the
server from the command line too:

```bash
curl -s localhost:18480/actuator/health
```

You should see `{"status":"UP","groups":["liveness","readiness"]}`. `python3 tools/drishti.py stop all` stops both when you are done.

(`DRISHTI_STUDIO_SAVE=true` lets the Build pages of tutorial 19 save work. Tutorial 4 needs two people, so all the tutorials run with sign-in on.)

## Step 3 · Sign in

Open <http://localhost:17480>. You are sent to the sign-in page. On the very first start the server makes a development administrator for you: the user
`drishti-dev-admin`, password `drishti-dev-admin123`. Type them in.

![The sign-in page with the user name and password filled in](img/t01/01-sign-in.jpg)

You should see the page above, then, after **Sign in**, your Home with your name at the top right. (The page tells you to change the development password: do that
under **My account** before you ever put real data in; tutorials here leave it so that the screenshots match.)

## Step 4 · Find your way around your Home

You should see, from left to right in the top bar: the **command line** (the rounded box), the **business date** box, the menu icons
(**Views**, BI, Build, Admin, Help), the bell for your inbox, the packs icon with a count, the theme button, the round **Live** button and your name.
Signed in, you land on **your Home**, the page made for your role: a status line, the key figures of your role, then the panels, with the launch bar of your commands at the bottom (the tutorial [Your Home](26-your-home.md) goes through it).

The command line is the heart of Drishti. A command is a **mnemonic** (a short code for a kind of thing: `ECON` is an economy) and an **identifier**:

```text
ECON ECON-CAN <GO>
```

Press `/` anywhere to jump to the command line. Type `ECON ECON-C` and stop: do not press Enter yet.

You should see a dropdown of the economies whose id starts with what you typed (`ECON-CAN`, `ECON-CHE`, ...), each with its mnemonic. Use the arrow keys to move, `Tab` to copy a
suggestion into the box and `Enter` to open it.

## Step 5 · Open an entity

Clear the box, type `ECON ECON-CAN` and press Enter.

You should see the **view** of Canada's economy: the title line, the **strip** of key figures under it (region `North America`, income group `High income`, GDP in USD bn, GDP per capita, growth, inflation, unemployment, debt to GDP and the other fields of the record), then the panels the pack draws from the record, such as the growth path. Blue names are links: click one (the labour market `LABR-CAN`, the fiscal position `FISC-CAN`, the outlook `FCST-CAN-WEO`, the group `ECG-NAC`) to open that entity; the function keys at the bottom jump to a panel or another page. On a phone the same view is one column.

**From the command line.** The view has a twin, `view get`, which prints it as text. It needs the token of Step 9:

```bash
python3 tools/drishti.py view get economy/ECON-CAN
```

You should see the title, then the key figures as a two-column table. Each label is the meaning of an UPPER_SNAKE field of the record (`GDP (USD bn)` is `GDP_USD_BN`); press `?` on the page for the glossary.

## Step 6 · Search by what is inside

Press `/` and type:

```text
ECON where GROWTH > 5 order by GDP_USD_BN desc limit 50
```

Press Enter.

You should see a page headed **Search by value** with the search in a box, a line saying how many economies match and how long it took, then a table with
one row per economy, the biggest GDP first. Click an id to open it, sort by a heading, or type in **Filter rows**. **CSV** downloads the table;
**Watch as a monitor** keeps the first rows as a live list. `and`, `or`, `not`, `contains`, `startswith` and `matches()` work too. Field names are
the document's own (`GROWTH`, `INFLATION`, `REGION_NAME`); one that does not exist is refused with `DRS-4004` and the fields it has.

**From the command line** the same search is one REST call (with the token of Step 9):

```bash
curl -s -G -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/search --data-urlencode "q=ECON where GROWTH > 5 order by GDP_USD_BN desc limit 50" \
    | python3 -c "import json,sys; d=json.load(sys.stdin); print(d['matched'], 'of', d['scanned'], 'match;', len(d['rows']), 'rows')"
```

## Step 7 · Fill in a form instead

If you would rather click than write, open **Views** (the first icon in the top bar) and choose **Forms**.

You should see **Forms** open **All forms**: one card for each pack that offers a form. Pick **World economy**, kind **Economy**.

You should see a form with a box, a list or a set of tick boxes for each field people search by: the economy id, name, ISO3 code, region, income group, GDP, GDP per capita, growth, inflation, unemployment and debt to GDP. [Tutorial 3](03-query-by-form.md)
uses it. The form is written in the pack (`form:` in `modules/external_data/packs/world-economy/pack.yaml`):

```yaml
form:
  economy:
  - { path: ECONOMY_ID, label: Economy id, type: id }
  - { path: REGION_NAME, label: Region, type: enum }
  - { path: GROWTH, label: Real growth (%), type: number }
  # ... and the rest
```

## Step 8 · Look at business intelligence

Click the **BI** icon (or type `BI` and press Enter).

You should see the BI home: a menu on the left (Home, Catalogue, My workspace, Datasets, Insights and so on) and, in the middle, the sections *Recent*, *Favourites*, *Certified for you* and *Shared with me*, which fill as you use BI. Business intelligence is Drishti's second front: reports and boards built on models and datasets, with their own guide ([../guides/rupaka/README.md](../guides/rupaka/README.md)) and tutorial
([the reports tutorial, Part A](../guides/rupaka/REPORTS.md#part-a--your-first-bi-report)). The shipped models read the same lakes.

**From the command line** (with the token of Step 9) `python3 tools/drishti.py bi catalogue list` prints the catalogue, one model or dataset a line.

## Step 9 · Make a token for the command line

The command line (`tools/drishti.py ...`) talks to your server over REST, and a server with sign-in on wants a token. Open **My account** (click your name), scroll to **API tokens**,
name a token `tutorials`, set **Days** to 30 and tick the four write scopes the tutorials use: `design:write`, `loads:write`, `packs:admin` and `bi:write`. (A token with a write scope must
expire, and it can never do more than you can.)

![The API tokens form: a name, days, and the scopes ticked](img/t01/10-api-tokens.jpg)

Press **Create token**.

![The secret, shown once, with a Copy button](img/t01/11-api-token-secret.jpg)

You should see the secret (it starts `drk_`). It is shown **once**: copy it now and keep it in a file only you can read, then point the command line at it:

```bash
mkdir -p <token folder> && cat > <token folder>/tutorial.token     # paste the secret, press Enter, then Ctrl+D
chmod 600 <token folder>/tutorial.token
export DRISHTI_SERVER=http://localhost:18480
export DRISHTI_TOKEN=$(cat <token folder>/tutorial.token)
```

(The IDE's QA walk keeps it in `data/qa/token.txt` instead: [IDE_GUIDE.md](../guides/IDE_GUIDE.md). The folder `data/` is git-ignored.)

Without a token a signed-in server says no, in plain words:

```text
$ python3 tools/drishti.py server health        # no token
drishti: the server said 401 DRS-5010: DRS-5010 missing bearer token (no or bad token: set DRISHTI_TOKEN or --token-file)
[exit 1]
```

With it, `doctor` checks the token too: run `python3 tools/drishti.py doctor --server http://localhost:18480` and you should see a `server` line (`status UP`), a `token` line saying the token is accepted and acts as `drishti-dev-admin` with the scopes you ticked, and `doctor: all clear`. `python3 tools/drishti.py server health` then lists every source (a connector to a store) with its state ([tutorial 15](15-connect-your-data.md) shows a connector that is not up).

## Next steps

- [Tutorial 2 · Look up anything](02-look-up-anything.md): mnemonics, type-ahead, links, a past date, Compare.
- [Tutorial 3 · Query by form](03-query-by-form.md): the form in depth, and keeping a search.
- The [User guide](../guides/USER_GUIDE.md) describes every feature of the console; [CLI_REFERENCE.md](../guides/CLI_REFERENCE.md) every command; [data/testdata/README.md](../../data/testdata/README.md) the test data and its demo pages.

## If something goes wrong

| You see | Do this |
|---|---|
| The build says `Drishti needs Java 25` | `JAVA_HOME` is older than 25; point it at a Java 25 and run the build again |
| `lake demo` says `No module named 'drishti_lake'` | the same Python lacks the libraries: run the two pip commands of Step 1 (or the line `setup` prints); Drishti installs nothing |
| The sign-in page says the password is wrong | the development password is `drishti-dev-admin123` until you change it; five wrong tries lock the account for 15 minutes |
| Every page says `DRS-5010 missing bearer token` | the console was started without `DRISHTI_TOKEN_SECRET` (or with another value than the server's): start it as in Step 2 |
| A view says *No data held for that date* | the demo lakes are not built, or were built for other dates: run `lake demo` again (a running server re-reads them) |
| `address already in use` | something else holds 18480 or 17480; set `DRISHTI_PORT` (server) or `DRISHTI_CONSOLE_PORT` (console), and tell the console where the server is with `DRISHTI_SERVER` |

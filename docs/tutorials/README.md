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
# Drishti tutorials

Hands-on, one worked example per major feature. The tutorials use the data that ships with Drishti: the stock packs of the modules (reference data, market data, news and events, and the public data of the external-data packs), the **demo lakes** that `drishti.py lake demo` builds from
[data/testdata](../../data/testdata/README.md), and a few small files in [data/](data/). Each step says what to do **in the UI**, gives the command wherever one exists, shows the YAML it produces, and tells you what you should see. Each ends with next steps and what to do when something goes wrong.
A tutorial is one task of 15 to 30 minutes; the few that have two parts say so, and each part can be done on its own day. Every tutorial numbers its steps from 1.

They are written for someone who has never used Drishti. The reference documents ([USER_GUIDE.md](../guides/USER_GUIDE.md), [CLI_REFERENCE.md](../guides/CLI_REFERENCE.md) and the rest of [guides/](../guides/)) say everything;
the tutorials say what to do first. A module brings its own tutorials with its application's documentation.

## The tutorials

The tutorials are grouped in tracks, numbered in track order; inside a track, read them in the order listed. A number that is missing is a tutorial that
became part of its feature's one document (BI, the world data): the document's last part.

### Start

For everyone: sign in, find anything, share it, see an entity over time. Begin here.

| # | Tutorial | You will | Status |
|---|---|---|---|
| 1 | [Your first 15 minutes](01-first-15-minutes.md) | install, build the demo lakes, start with sign-in on, sign in, open an entity, search, try the form, look at BI, make a token for the command line | written |
| 2 | [Look up anything](02-look-up-anything.md) | mnemonics, type-ahead, one entity or a pick list, links, a past date against Live, Compare | written |
| 3 | [Query by form](03-query-by-form.md) | a search by filling in boxes, the search the form wrote, a regular expression, a saved search and a monitor | written |
| 4 | [Share and collaborate](04-share-and-collaborate.md) | a second user, a filtered view shared, the recipient's access, a discussion with a mention, a reply | written |
| 5 | [An entity over time](05-an-entity-over-time.md) | a range after an id, the history table, changes only and DIFF, a day as it was, the `history:` block, export and a link, limits | written |
| 26 | [Your Home](26-your-home.md) | open your Home, pick a layout, arrange and hide a panel, read the Home's YAML, add a layout of your own | written |

### BI and analysis

The pivot engine, tables and models, reports and dashboards, the Notebook and Python and the computed groupings are in the
[BI guide](../guides/rupaka/NOTEBOOK_AND_PYTHON.md), each part with its tutorial: [pivot](../guides/rupaka/PIVOT.md#tutorial-pivot-functions-and-explain), [tables and models](../guides/rupaka/TABLES_AND_MODELS.md#tutorial-virtual-tables-and-models),
[reports](../guides/rupaka/REPORTS.md#tutorial-your-first-bi-report), [the Notebook](../guides/rupaka/NOTEBOOK_AND_PYTHON.md#tutorial-the-notebook-and-python) and [groupings](../guides/rupaka/GROUPINGS_AND_ANALYTICS.md#tutorial-groupings-and-analytics-computed).

| # | Tutorial | You will | Status |
|---|---|---|---|
| 10 | [The AI assistant](10-ai-assistant.md) | needs the Drishti AI add-on, off by default: the mock provider, describe a report, ask the data, explain a number, the AI policy, Test connection | written |

### Data in and out

Connecting a source, loading files, news in memory, and data out to any client. The world's public data is in the [world data guide](../guides/WORLD_DATA_GUIDE.md#21-worked-example-from-a-feed-to-a-screen).

| # | Tutorial | You will | Status |
|---|---|---|---|
| 13 | [One file per lake](13-one-file-per-lake.md) | a lake file, a connector that names a lake, a load that follows the lake file, a contradicting `--partition-by` refused, an append table, `lake check` | written |
| 14 | [Load files with the data inbox](14-load-files-with-the-data-inbox.md) | the inbox on, a routing rule, a file and its `.ready` marker, `ready.all`, a failed file retried, the outbox and the ledger | written |
| 15 | [Connect your data](15-connect-your-data.md) | a file connector in Admin → Connectors and from the command line, no password in a connector, TLS, a proxy, a pool, Test and retry | written |
| 17 | [Data out: from a token to a pandas DataFrame](17-data-out-with-arrow-flight.md) | Arrow Flight on, a token with `data:read`, a kind in pandas, Admin → Data out | written |
| 18 | [News held in memory only](18-news-held-in-memory.md) | `mem://news`, the replenish jobs and the warm-up, what the guard refuses, a refill, the cap and Health, back to the disk lake | written |
| 32 | [A live table from an MCP stream](32-live-tables-from-an-mcp-stream.md) | the MCP client on, a feed bound in the server file, the live table that names it, the states of a feed, who calls and who may read, Health | written |
| 33 | [Data quality: checks, a data hold and an issue](33-data-quality-checks-and-holds.md) | the rules of a kind, a rule made to hold in your override, a load checked, the date held and an official publish refused, the issue, the release | written |

### Build

Packs and screens, the Python functions and frames a pack and an engine use, and Drishti inside your own applications.

| # | Tutorial | You will | Status |
|---|---|---|---|
| 19 | [Build a pack and a screen](19-build-a-pack-and-a-screen.md) | a pack from a schema and a folder, deployed and rolled back, `pack make`; a map on a screen; save it and how it goes live | written |
| 24 | [Customize a live page](24-customize-a-live-page.md) | the Sutra designer: Customize, Refresh, Done and Reset, Outline and Grid | written |
| 25 | [Computed panels: a reactive connector](25-computed-panels.md) | the compute workers and the sample pack, a panel that computes, the same from the command line, a refused parameter, an event that recomputes | written |
| 29 | [Python functions in a pack](29-python-functions-in-a-pack.md) | the compute workers on, a pack function in Admin and on the command line, its code and its declaration, a call from an expression, a refused call, a switched-off function, a function of your own | written |
| 30 | [Frames and table steps](30-frames-and-table-steps.md) | which frame engine serves, Java or Polars, a plan, a table step over the Data Protocol as the caller, the `frame-run` audit line, the same plan from an engine | written |
| 20 | [Embed Drishti](20-embed-drishti.md) | a host application registered, a view and a report in its page under a strict CSP, tokens and limits, search and About elements | written |

### Operate

Several servers as one, with health and a rolling upgrade; the kept builds of the engines. The single-server production checklist (security, users, tokens, backups, memory, health, upgrade, taking something out) is section 13 of the [deployment and QA guide](../DEPLOYMENT_AND_QA_GUIDE.md).

| # | Tutorial | You will | Status |
|---|---|---|---|
| 22 | [A cluster of three (Drishti\*net)](22-a-cluster-of-three.md) | `config/net/` with the CLI and the UI, three servers from one seed, a record only one holds, a console with several servers, who may reach which node, drain and stop a node | written |
| 27 | [Switches and connector edits](27-switches-and-connector-edits.md) | switch an engine off and on and read its History, the layer that decides, edit a connector, reset and restore, delete one a file defines, restart | written |
| 31 | [Kept builds and the build queue](31-kept-builds-and-the-build-queue.md) | the kept folder and its caps, the one build queue, a first open that waits for a slot, a build that streams its rows to the disk, the disk guard, a pre-warm of the newest dates | written |
| 28 | [The phone top bar](28-the-phone-top-bar.md) | read the one-row bar on a narrow window, go to a page, pause live updates, choose a business day, the theme and search, close a sheet by finger and by key | written |

## What you need once

Tutorials 1 to 5 need only [tutorial 1](01-first-15-minutes.md): Java 25, Python 3.13 ([the minimum](../guides/OPERATIONS_GUIDE.md#21-prerequisites)), git, the demo lakes built (`lake demo`), and
the server and console started with sign-in on: the quick-start environment of [data/testdata/README.md](../../data/testdata/README.md). Later tutorials say what else they need. For the command line you need a
personal API token ([tutorial 1, step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line)) in `DRISHTI_TOKEN`.

Run commands from the repository root with the console's Python (`python3 tools/drishti.py ...`). The pictures are made, not drawn: `tools/docs/screenshots.py --guide tNN` (one script per picture folder, tools/docs/shots/tNN.py) drives a scratch stack with a real browser and writes them to `img/tNN/`. When the screens change, run it again.

## The sample data

Files of [data/](data/) that a tutorial in this folder or a BI guide part names; each tutorial says which it uses.

| File or folder | What it is |
|---|---|
| `data/desk-quotes/<date>/desk-quote.jsonl`, `data/schemas/desk-quote.schema.json` | ten business days of six quotes each, and the JSON Schema of a quote (tutorials 15 and 19) |
| `data/connectors/` | a file connector, a PostgreSQL connector aimed at a port where nothing listens, and a file Drishti refuses (tutorial 15) |
| `data/ai/mock.yaml`, `data/ai/local-model.yaml` | the mock AI provider with rules for the tutorial, and a provider with nothing listening (tutorial 10) |
| `data/pools.py` | the connection-pool sum (the [production checklist](../DEPLOYMENT_AND_QA_GUIDE.md)) |
| `data/smtp-catcher.py` | a mail catcher for trying subscriptions and alerts (the reports tutorial) |

Everything else is the demo lake (`data/delta/demo`, built by `lake demo`) and the packs you already have. The `world-economy` pack holds published data from the World Bank, UNDP, the CIA World Factbook and the IMF
([../guides/WORLD_DATA_GUIDE.md (world-economy)](../guides/WORLD_DATA_GUIDE.md#the-world-economy-data-in-detail)); the IMF part is for internal demonstration only. Where every external source comes from, its
licence and the script that refreshes it, with examples: [External data](../guides/WORLD_DATA_GUIDE.md).

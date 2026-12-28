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
# Business intelligence


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

Business intelligence (BI) in Drishti, called **Rūpaka** (type `BI <GO>` or choose the bar-chart icon in the top bar), is one engine from a table to a
dashboard: slice any table in the **pivot**, describe it once as a **table** and a **model**, make a **report** that is published, scheduled, put on a
wall, sent as a statement or watched by an alert, and go further in the **Notebook** with SQL and Python. Every number is computed on the server, as the
person looking: their row rules and masks apply to every grid, visual, export, mail, alert. The browser only draws.

BI is a section of eleven pages and this index, not one long guide. Each page is a guide followed by its tutorial, so a topic is read, then done, in one place. This
index is the map.

## The pages and where each tutorial is

| Page | What it covers | Its tutorial |
|---|---|---|
| [Pivot](PIVOT.md) | The one grid for slicing and totalling any table: the View picker, nested rows, top N with a correct Others, totals made from their own members, provenance, custom functions, why did it move, what-if, BI on the pivot engine | Part A, the pivot engine; Part B, functions, why did it move, what-if |
| [Pivot at scale](PIVOT_SCALE_AND_CUBES.md) | Sketches, rollups, progressive answers, the cluster, the screen's switches, live pivots, cell comments and presets | scale, live pivots and presets |
| [Tables and models](TABLES_AND_MODELS.md) | Virtual tables and semantic models over the data: definitions, expressions, materialisation, who sees what, checks, lineage and the editors | virtual tables and models |
| [Reports and the designer](REPORTS.md) | What a report is, the BI menu, the four powers, the catalogue and workspaces, the viewer, which date a report reads, BI Studio and the designer | Part A, your first BI report |
| [The report file, formatting and statements](REPORT_FILE_FORMAT_STATEMENTS.md) | The report YAML, visuals and their wells, filters, slicers, the Format pane, conditional formatting, themes, field parameters, paginated statements | Part C, statements and field parameters |
| [Models and datasets for reports](TABLES_AND_MODELS.md#models-and-datasets-for-reports) | What a report reads: the Models page, relationships and how a question joins, measures, row rules and masks, live tables, expected values, worked examples | Part B, several datasets in one report |
| [Live reports, boards and background runs](LIVE_REPORTS_AND_BOARDS.md) | Live reports and standing queries, boards of live tiles, kiosk mode, background runs for long questions | Part F, live BI and boards |
| [Distribution, subscriptions and alerts](DISTRIBUTION_AND_ALERTS.md) | The Reports page, scheduled searches, export, subscriptions, webhooks and texts, alerts on numbers | Parts D and E, BI that runs itself; scheduled searches and subscriptions |
| [Governing BI and AI in BI](GOVERNANCE_AND_AI.md) | Report from words, ask the data, explain this number; versions, review, certification, lineage, impact, environments | Part G, govern BI |
| [The Notebook and Python](NOTEBOOK_AND_PYTHON.md) | SQL and Python cells, Python measures and visuals, Transforms, the sandbox, limits, turning Python on | the Notebook and Python |
| [Calc: Python in your own browser](CALC.md) | The Labs scratch pad: Python beside a view on its rows, the panel and its keys, the `drishti` module, packages, roles, the security model, limits | a first session in the guide |
| [Groupings and analytics](GROUPINGS_AND_ANALYTICS.md) | LEIG, LEIC, SIC, ECG, PXH and the USEQ ratios, computed instead of stored: the data contract and how they are computed | groupings and analytics, computed |

Each page numbers its own sections from 1, so a reference names the page and the section ("Reports and the designer, section 7").

## Where to start

| You want to | Read |
|---|---|
| **Learn by doing** | [Reports, Part A](REPORTS.md#part-a--your-first-bi-report) (a first report: map, bar, slicer, publish, filters, several models, relative dates, a tablet); then [BI that runs itself](DISTRIBUTION_AND_ALERTS.md#part-d--bi-that-runs-itself) (refresh, subscriptions, alerts, export, expected values), [live reports and boards](LIVE_REPORTS_AND_BOARDS.md#part-f--live-bi-and-boards), [governance](GOVERNANCE_AND_AI.md#part-g--govern-bi), several facts in one report, [statements and field parameters](REPORT_FILE_FORMAT_STATEMENTS.md#part-c--statements-and-field-parameters), [the Notebook](NOTEBOOK_AND_PYTHON.md), [tables and models](TABLES_AND_MODELS.md), [AI](../../tutorials/10-ai-assistant.md), [embedding](../../tutorials/20-embed-drishti.md) |
| Slice a table now | [Pivot](PIVOT.md) |
| Try each step with real answers, four people and row rules at work | [Models and datasets for reports, worked examples](TABLES_AND_MODELS.md#19-worked-examples-the-shipped-models-row-rules-and-masks) |
| Find your way round the pages, powers and workspaces | [Reports, sections 2 to 4](REPORTS.md#2-getting-in-the-bi-menu-the-rail-and-bi-go) |
| Write or read a table or a model | [Tables and models](TABLES_AND_MODELS.md); what reports need of them: [Tables and models, section 1](TABLES_AND_MODELS.md#1-models-and-datasets-what-a-report-reads) |
| Design a report | [BI Studio](REPORTS.md#7-bi-studio-and-the-report-designer); the file: [The report file, section 1](REPORT_FILE_FORMAT_STATEMENTS.md#1-the-report-file-pages-visuals-filters-and-slicers) |
| Put a wall of tiles on a screen | [Boards](LIVE_REPORTS_AND_BOARDS.md#2-boards-report-pages-of-live-tiles) |
| Follow a long question that runs in the background | [Background runs](LIVE_REPORTS_AND_BOARDS.md#3-background-runs-long-bi-questions) |
| Publish, review, certify, trace lineage, move content between servers | [Publishing and governance](GOVERNANCE_AND_AI.md#2-publishing-and-governance-versions-review-certification-lineage-impact-environments) |
| Export, subscribe, schedule, alert | [Distribution](DISTRIBUTION_AND_ALERTS.md#1-distribution-the-reports-page-export-and-subscriptions), [alerts](DISTRIBUTION_AND_ALERTS.md#2-alerts-on-numbers) |
| Compute a measure or a visual in Python | [The Notebook and Python](NOTEBOOK_AND_PYTHON.md) |
| Open a group, a sector or a correlation computed from the data | [Groupings and analytics](GROUPINGS_AND_ANALYTICS.md) |
| Grant the powers, set the limits | [ADMIN_GUIDE.md](../ADMIN_GUIDE.md#34-bi-powers-rupaka), [CONFIGURATION.md](../../admin/CONFIGURATION.md) |
| Call it from a program or the command line | [API_REFERENCE.md](../API_REFERENCE.md), [CLI_REFERENCE.md](../CLI_REFERENCE.md#bi-workspaces-and-the-catalogue-rupaka) |
| What it does, and what is not built yet | [What Drishti BI does, and what it does not yet](#what-drishti-bi-does-and-what-it-does-not-yet) |
| Fix a problem | [Reports, settings, limits and problem codes](REPORTS.md#9-settings-limits-and-problem-codes), [OPERATIONS_GUIDE.md](../OPERATIONS_GUIDE.md#21-troubleshooting) |

A good first hour: read [Reports, sections 2 to 4](REPORTS.md#2-getting-in-the-bi-menu-the-rail-and-bi-go), set up the stack of the
[worked examples](TABLES_AND_MODELS.md#19-worked-examples-the-shipped-models-row-rules-and-masks), then do the reports tutorial, Part A.

## A short tour

1. **Slice.** Open `PIVOT development-profile <GO>`: the one grid for any table. Drag fields, open a row, take the top 10 with a correct **Others**; a total is never a sum of
   what is shown when it cannot be ([Pivot](PIVOT.md)). Save the view and share it.
2. **Describe.** A **table** says which documents and paths make rows; a **model** joins tables and owns the measures ("GDP per capita") once, for
   every report ([Tables and models](TABLES_AND_MODELS.md), [what a report reads](TABLES_AND_MODELS.md#models-and-datasets-for-reports)).
3. **Report.** Make a report in **BI Studio**: cards, a map you can drill, a bar, a slicer on a 12-column grid, then publish it to a workspace and the
   catalogue ([Reports](REPORTS.md), [the report file](REPORT_FILE_FORMAT_STATEMENTS.md)).
4. **Keep it alive.** Let it refresh, subscribe a colleague, alert on a number, export to PDF or Excel, put it on a wall
   ([Distribution](DISTRIBUTION_AND_ALERTS.md), [Live](LIVE_REPORTS_AND_BOARDS.md)).
5. **Govern it.** History, review, certification, lineage, what breaks if a field goes, moving content between servers
   ([Governing BI](GOVERNANCE_AND_AI.md)).
6. **Go further in code.** SQL and Python in the Notebook, Python measures and visuals, Transforms ([Notebook](NOTEBOOK_AND_PYTHON.md)); and the groupings and
   analytics Drishti computes when you open them ([Groupings](GROUPINGS_AND_ANALYTICS.md)).

## Conventions of these pages

- Each page opens with its **Contents**, then **Guide** (what you see and what you do, then the YAML, the API and the settings), then **Tutorial** (steps that
  each end with what you should see). A tutorial step shows the UI, the command line where there is one, and the YAML.
- The tutorial of a topic that spans pages (Pivot, Reports) keeps its set-up under **Before you start** on its first page; the others link to it.
- One home per fact: a page links to the page that owns a fact rather than repeating it.

## What Drishti BI does, and what it does not yet

Each item below is built and checked. None of them is a claim about speed.

1. **A number carries its provenance.** Each pivot answer has a provenance id with the members, data version, filters, statements run and cache hits. Excel exports include a Provenance sheet.
2. **Security follows the reader into the output.** Row rules and masks run before joins and aggregation. Subscriptions are made as each recipient, so each recipient sees only their own rows.
3. **It refuses rather than guesses.** A field a fact cannot reach, or a measure that cannot apply a row rule, is refused with a code (`DRS-9156`, `DRS-9020`) rather than answered with repeated or blank values.
4. **Exact or approximate is stated.** A sketched `distinct` or `percentile` reports its error in the answer, and you can ask for exact.
5. **Business dates and time travel are in the engine.** As-of questions, business-day calendars and date comparisons are language functions and calendars ([Reports and the designer, section 6](REPORTS.md#6-which-date-a-report-reads)).
6. **It runs fully on your own machines**, with AI optional and provider-neutral.
7. **The same data is the terminal.** A chart opens the entity behind it, with its links and history.

**Not built yet**, stated as plainly:

1. **Visual breadth.** About 30 built-in types, no custom-visual SDK, no marketplace; no decomposition tree, key influencers, forecasting or anomaly detection visuals.
2. **Measure patterns.** `calc` covers the filter-context patterns, and the [measures cookbook](../RACHANA_REFERENCE.md#measures-cookbook) with its converter handles the common formula patterns; the converter names what it cannot convert.
3. **Relationships.** Both-ways filtering and many-to-many through a bridge are built; a table beyond a bridge is brought onto the bridge's near side with a look-up.
4. **Data preparation.** No visual tool. Python is powerful but excludes analysts who do not code.
5. **Connectors.** Tens, not hundreds, with no packaged SaaS connectors; the REST plugin is the route to those.
6. **Office.** Export only: no live PivotTable, no add-in, no slide export. A chat channel receives a comment and a link rather than an interactive tab.
7. **AI.** The BI AI covers the defined steps of [Governing BI, section 1](GOVERNANCE_AND_AI.md#1-ai-in-bi-report-from-words-ask-the-data-explain-this-number).
8. **Mobile.** Responsive web only; no store apps or device management.
9. **Proof at scale.** BI has been benchmarked only by its [scale gate](../../admin/BENCHMARK.md#6-the-bi-scale-gate), 20,000 rows on one workstation. The [pivot scale run](../../admin/BENCHMARK.md#4-the-pivot-engine-at-scale) is a plan still to be measured.
10. **Sign-on options, sensitivity labels, Git integration.** OIDC only today (SAML, LDAP, Kerberos planned); no sensitivity labels; Git is manual.

### Clustered compute behind BI

A Drishti\*net cluster is your own servers acting as one ([Cluster guide](../CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)). Each server states what it can serve, and a request goes to a node that can answer it ([section 1.7](../CLUSTER_GUIDE.md#17-where-a-request-goes)). Servers can specialise: BI and reporting, shard owners, data-serving, loaders ([section 4.2](../CLUSTER_GUIDE.md#42-the-roles-at-a-glance)).

| Work | How it is spread | Status |
|---|---|---|
| **A pivot view** large enough to need it and mergeable | Every live node reads its share of the files (rendezvous hashing, so caches stay warm) or a row shard, computes partial states per cell key as the same person, and a coordinator merges them in a fixed order. Counts and sketch registers match one node exactly, sums to the last digits. A late node's share is asked of another; a missing share refuses the view rather than answering from the rest ([Pivot at scale, section 1.4](PIVOT_SCALE_AND_CUBES.md#14-the-cluster-partial-states-from-every-node-merged-in-order)) | Built |
| **A pivot view with a custom or holistic function** | Computed on the node asked | Built |
| **A BI report question** | Answered by one node that lists the report and holds its data. Totals are one `GROUPING SETS` statement on that node. **A model is not joined across nodes** | Built, one node per question |
| **A heavy BI run** | Goes to the model's owner by rendezvous; another node adopts it when a lease lapses, with a shared database ([section 5.1](../CLUSTER_GUIDE.md#51-other-aggregations-in-a-cluster)) | Built |
| **More BI capacity** | Add BI servers; the first limit is DuckDB memory and threads ([section 4.6](../CLUSTER_GUIDE.md#46-how-each-role-scales)) | Built |
| **Scattering a BI model question as partial states** | Not built; no row of the plan names it | **Not built** |

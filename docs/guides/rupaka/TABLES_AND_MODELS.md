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
# Tables and models


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

<!-- nav:begin -->
Business intelligence: [Index](README.md) · [Pivot](PIVOT.md) · [Pivot at scale and the risk cubes](PIVOT_SCALE_AND_CUBES.md) · **Tables and models** · [Reports and the designer](REPORTS.md) · [The report file, formatting and statements](REPORT_FILE_FORMAT_STATEMENTS.md) · [Models and datasets for reports](TABLES_AND_MODELS.md#models-and-datasets-for-reports) · [Live reports, boards and background runs](LIVE_REPORTS_AND_BOARDS.md) · [Distribution, subscriptions and alerts](DISTRIBUTION_AND_ALERTS.md) · [Governing BI and AI in BI](GOVERNANCE_AND_AI.md) · [The Notebook and Python](NOTEBOOK_AND_PYTHON.md) · [Calc: Python in your own browser](CALC.md) · [Groupings and analytics](GROUPINGS_AND_ANALYTICS.md)
<!-- nav:end -->

Virtual tables and semantic models: where definitions live, a table key by key, paths and expressions, a model, materialisation, who sees what, checks, lineage, the editors and measures in a model; with the tutorial.

## Virtual tables and models

A **virtual table** is a named, typed table defined once by configuration over any kind any connector serves (a lake table, a database
table, an in-memory table), a SQL query, a Python transform, a model's answer or another virtual table. A **model** relates virtual tables
and defines measures over them. Every consumer reads them the same way: BI, the pivot, Arrow Flight and alerts. This guide is the
reference: every key, every check, the command line; the hands-on walk-through is the
[virtual tables tutorial](TABLES_AND_MODELS.md). The design, with its decisions, is
[ARCHITECTURE.md section 24](../../architecture/ARCHITECTURE.md#24-virtual-tables-the-central-table-layer); how BI reads the layer is
[ARCHITECTURE.md §28 section 18](../../architecture/ARCHITECTURE.md#281-the-table-layer-and-models-in-rachana).

The examples read the shipped tables and models in `config/tables/bi` (`world-economics`, `region-economics`) and the world-economy pack's test
data (`data/testdata/world-economy`, the sample of 2026-11-27); the tutorial adds its own tables and model beside them.

### Contents

1. [Where definitions live](#1-where-definitions-live)
2. [Names](#2-names)
3. [A table, key by key](#3-a-table-key-by-key)
4. [Paths and expressions in a table](#4-paths-and-expressions-in-a-table)
5. [A model, key by key](#5-a-model-key-by-key)
6. [Materialisation](#6-materialisation)
7. [Who sees what](#7-who-sees-what)
7a. [Reading a table: dates and shared reads](#7a-reading-a-table-dates-and-shared-reads)
8. [Checks, preview and lineage](#8-checks-preview-and-lineage)
10. [Problem codes](#10-problem-codes)
11. [The editors](#11-the-editors)
12. [Measures in a model: filter context, and what is refused](#12-measures-in-a-model-filter-context-and-what-is-refused)

### 1. Where definitions live

| Where | What |
|---|---|
| `config/tables/<folder>/<name>.table.yaml` | one virtual table per file, in a folder named for the group it belongs to (`config/tables/economy/growth_path.table.yaml`) |
| `config/tables/<folder>/<name>.model.yaml` | one model per file (the shipped samples are in `config/tables/bi/`; a module's own are in `config/tables/<module>/`, read only while that module is on) |
| the item store (`drishti_bi_item`, kinds `table` and `model`) | stored definitions, governed as BI's items are: workspaces, review, versions (no schema change) |

The catalogue reads both, checks every definition and the catalogue as a whole, and is replaced in one step when a definition changes. The
module is `drishti-tables` (plain Java); BI depends on it, never the reverse.

Every file starts with `rachana: 3`, the language version of the layer's files: expressions are Rachana. A file in BI's old form
(`rachana: 2`, `dataset:`, `datasets:`) is refused (`DRS-9614`); write it as a table or a model.

### 2. Names

| Kind | Rule | Example |
|---|---|---|
| table | `<folder>.<name>`: lower case, letters, digits, underscores, starting with a letter; the first part is the file's folder | `economy.growth_path` |
| BI table | the folder `bi`, hyphens as underscores | `world-economics-economies` is `bi.world_economics_economies` |
| pack-generated table | the pack's name as the folder, hyphens as underscores | `pack.world-economy.economy` is `world_economy.economy` |
| model | the model's name (reports, boards and bookmarks bind it by name and major) | `world-economics@1` |
| a table's former name | `was: world-economics-economies` in the file: the old name resolves for one release, with a warning wherever it is used | |
| reference with a version | `@^1` (or `@1`): the major asked for | `world_economy.economy@^1` |
| personal table | `personal:<name>`: one person's own table, never a file of the tables folder or a stored item; the same id names each person's own table | `personal:sales` |

A table's name is unique across virtual tables and stored tables: a virtual table named like a lake table or a kind is refused when it is
defined (`DRS-9616`; `tables check --stored NAME,...` checks against a list, the server against its lakes and packs). Many tables may read
one source, each with its own columns, grain and filter (`economy.economies` and `economy.growth_path`, both `from: { kind: economy }`).

**Personal and shared tables.** Every table above is *shared*: one table for everyone who may see it. A *personal* table
(`personal:<name>`) belongs to one person and is resolved for each viewer: only its owner sees it, in the catalogue, a read, the pivot, a model
query, the editors' list, the AI's list of tables and its search. Someone else asking for `personal:sales` gets their own, or "no table". The
id `personal:` is reserved: a file or stored item that takes it is not read (`DRS-9601`), and a shared table or model that reads a personal
table (`from`, a lookup, an input, a model's table, or the lake `personal`) is not read either (`DRS-9609`), since it would answer differently
for each person. A personal table may read shared tables it is allowed to see.

### 3. A table, key by key

```yaml
rachana: 3
table: economy.sector_shares
version: 1.0.0
title: "Economies: sector shares"
from: { kind: economy }
grain: $.SECTORS[*]                          # one row per sector of every economy
columns:
  ISO3:   { path: "$.ISO3", type: string }   # the economy's own field
  NAME:   { path: "$.NAME", type: string }
  SECTOR: { path: "@.SECTOR", type: string } # the grain's element
  SHARE:  { path: "@.SHARE", type: decimal, format: pc2 }
materialize: on-load
```

| Key | Value | Notes |
|---|---|---|
| `rachana` | `3` | required: the language version |
| `table` | the name (section 2) | required |
| `was` | the name before a rename | optional; resolves for one release |
| `version` | `major.minor.patch` | `1.0.0` when not given; consumers bind by major |
| `id`, `title`, `description`, `owner`, `sample`, `endorsement`, `tags`, `ai`, `layout` | as BI's items have them | kept as written |
| `from` | `{ kind, pack, connector }`, `{ lake, table }`, `{ table }` (a table over a table), `{ connector, query, params }` (SQL), `{ python, inputs, params }`, `{ model, query }` (a summary table) | exactly one form; `from: economy` is `from: { kind: economy }` |
| `grain` | a path from `$` ending in a list: `$.SECTORS[*]`, `$.GROWTH_PATH[*]` | omitted: one row per entity; only over documents (a kind, a lake table, a table) |
| `filter` | a row-scope condition over the source | rows that do not meet it are not in the table |
| `columns` | name to `path`, `expr` or `python` (exactly one), with `type`, `role`, `meaning`, `references`, `unit`, `additive`, `aggregate`, `format`, `key`, `masked`, `hidden-for`, `description` | `NAME: $.PATH` is the short form of a path column |
| `keys` | the columns that identify a row (with `business_date`) | a column with `key: true` or `role: key` is added |
| `keep` | `{ latest: COLUMN }`: of the rows with the same keys, the one with the greatest value; or a number of business dates (`30`) or days (`90d`) kept | de-duplication is explicit, never a silent distinct |
| `says` | what one row is, in words | |
| `materialize` | `none`, `on-load`, `{ live: { rows, age } }` | section 6 |
| `as-of` | `business-date` or `latest-load` | |
| `refresh` | `{ on-load: true, schedule: ... }` | |
| `rules` | `- { role: analyst, where: "$.REGION_NAME in user.desks" }` | section 7 |
| `rows` | `open`: every reader of the source kind sees every row, also a person whose row rule shows them part of it | without rules and without `rows: open`, such a person sees no rows (section 7) |
| `hidden-for` | roles that see none of the table | |
| `tests` | `unique`, `not-null`, `references-exist`, `agg` | the item's own tests |

**Built-in columns.** Every table has `id`, `business_date`, `index` (under a grain: the element's place in its list), and a live table
`update_seq` and `updated_at`. They are never declared (`DRS-9602`).

**Types.** `string`, `integer`, `decimal`, `boolean`, `date`, `timestamp`.

### 4. Paths and expressions in a table

| Root | Names | Needs |
|---|---|---|
| `$` | the entity (or the source row) | always |
| `@` | the grain's element (the row) | a grain |
| `^` | the element's parent (the element of the outer list) | a grain two lists deep; one list deep, `^` is the entity: write `$` |
| `^^` | the parent's parent | a grain three lists deep |

A path holds one value: a list (`[*]`) in a column is refused (`DRS-9603`); an aggregate of a list in an expression is Rachana's list form
(`sum($.SECTORS[*].SHARE)`), not a measure. Indexes are written in brackets (`$.GROWTH_PATH[0].GROWTH`).

A **calculated column** (`expr`) and the `filter` are row-scope Rachana over the **source**, never over another column: write
`$.GDP_USD_BN * 1000`, not `GDP_USD_BN * 1000` (`DRS-9127`), so a column means the same whatever order columns are read in. Aggregates of rows
belong in a model's measures (`DRS-9127`); `ctl.x` and the other display concerns of a Sutra are refused (`DRS-9127`); `user.x` belongs in a
rule. A look-up of another table is `related(economy.economies.INCOME_NAME, on = $.ISO3)`.

A column whose expression reads a masked column's path is masked too.

**The null rule.** A comparison with a missing value follows Rachana: `null != 'X'` is true, `null == 'X'` is false, `null == null` is
true. Write `$.INCOME_NAME != 'High income' && $.INCOME_NAME != null` to leave rows with no income group out.

**Checked mode.** Every expression of a table or model is checked by Rachana's checked mode, with the types of the table's columns (a
path a column reads has that column's type) or the model's `alias.COLUMN`: the scope's rules, the types, `in` and lists, named arguments,
`^`. Its codes are the language's: `DRS-9127` (type or scope), `DRS-9129` (not yet), `DRS-9152` (unknown name). A definition reads the
source as it is: masks are its readers'. An aggregate is a measure's, not a column's: `greatest(a, b)` is the larger of two values in a
row.

### 5. A model, key by key

```yaml
rachana: 3
model: world-economics
version: 1.0.0
tables:
  economies: { table: bi.world_economics_economies, role: fact }
measures:
  GDP (USD bn):    { expr: "sum(economies.GDP_USD_BN)", format: amount0 }
  Large economies: { expr: "calc(count(economies), where = economies.GDP_USD_BN > 1000 && economies.GDP_USD_BN != null)" }
  GDP rank:        { expr: "rank(sum(economies.GDP_USD_BN))" }
hierarchies:
  Region and income: [economies.REGION_NAME, economies.INCOME_NAME]
```

A model with several tables names them as aliases, relates them (`- { from: years.ISO3, to: economies.ISO3 }`, the many side first) and may tighten who sees
what (`security: { may-see-all: { economies: [regional-analyst] } }`); the tutorial builds one.

| Key | Value | Notes |
|---|---|---|
| `tables` | alias to `{ table, role }` (`fact` or `dimension`) | measures, fields and rules name `alias.COLUMN` |
| `relationships` | `{ id, from, to, cardinality, direction, active, name }`, from the many side | both ends real columns of one type (`DRS-9122`); one active relationship per pair of aliases |
| `measures` | name to `{ expr, format, description, currency, additive, id, title, display, folder, hidden }`, or a Python measure `{ python, inputs, by }` | aggregate scope: `alias.COLUMN` inside aggregates, `measure('name')`, `param.x`; no document path (`DRS-9127`); an inactive relationship is `calc(..., via = 'r_5')` |
| `hierarchies` | name to its levels (a date field's `.month`, written `alias.DATE.month`, is a field) | |
| `security` | `rows` per alias, `masked`, `may-see-all`, `propagate` | only tightens what the tables' rules allow |
| `scan-warn-rows` | a whole number of rows above zero | this model's own threshold for the warning on a join across connectors; without it, `drishti.tables.scan-warn-rows` |
| `calc-groups`, `parameters`, `calendars`, `fx`, `tests`, `rollups`, `history` | as BI's models have them | `history` samples measures of a live table |
| `id`, `title`, `description`, `owner`, `tags`, `sample`, `endorsement`, `lifecycle`, `layout`, `ai`, `golden`, `contract`, `perspectives`, `fields` | kept as written | |

The model query (MQ, `mq: 1` and `mq: 2`) asks a model as it always has; a table's implicit model is `table:<name>`.

### 6. Materialisation

| `materialize` | Means |
|---|---|
| `none` (default) | read on demand; the compiler pushes work to the fastest route (a promoted column, a connector's column scan, SQL to the source) |
| `on-load` | Parquet per business date under `<store>/<folder>/<name>/v<major>/<date>/part-*.parquet`, rebuilt when the source's data-load signal arrives; a query reading the previous file goes on (each build writes a file of its own) |
| `{ live: { rows, age } }` | in memory by key, maintained from what the source pushes; bounded by `rows` and `age` (`30s`, `15m`, `2h`, `1d`, or ISO-8601); needs `keys`; only over a kind |

A live table's rows are worked out from each pushed entity through the table's own definition; a row whose values did not change keeps its
`update_seq`. An on-load build writes a new file and moves it in, so a query reading the previous file goes on.

Materialised files are a cache: rebuilt at will, never the truth, never written into a lake's own tables. A model's `rollups:` keep partial
states per date. The materialised files live in the layer's store folder, under `<data>/tables`.

### 7. Who sees what

| Layer | Applies to | Notes |
|---|---|---|
| the table's `rules` | every reader of the table: BI, the pivot, Flight | a reader with several roles sees the rows any of their rules allows; a role no rule names sees none |
| the table's masked columns | readers without the raw power (a role with `raw`) | they see `•••`, whatever the installation's own field masks (`drishti.security.redact`) are, even none; a filter, sort or grouping on a masked column is refused |
| the model's `security` | readers through the model | only tightens; `may-see-all` stops a fact's rule reaching a dimension |

`$.REGION_NAME in user.desks` is strict: a reader with no desks sees no rows.

A rule on one fact also limits another fact of a model through `related_rows('alias')`: `- { role: regional-analyst, where: "related_rows('economies')" }`
on a labour-market table keeps the labour rows that share a key (a dimension both reference, or a reference between the two) with the
economies the analyst sees, so she sees the labour market of the economies of her region and nothing more. BI's engine works it out over
the other table with that table's own rules; a model where the two share no key refuses the question, and a table with such a rule read
on its own shows that role no rows. Write it wherever a rule names
another table (ARCHITECTURE.md §28 8.5). A live table's history follows its table's rules the same way,
on its group columns.

Before the table's own rules, a read is a read of the source as the reader: their row rules and masks on the source kind apply to every
document. A table hidden from a role (`hidden-for`) gives that role no rows; a column hidden from a role is left out of what they read.

**A table without rules is closed to a limited view.** A person whose row rule shows them part of the source kind sees **no rows** of a
table that has no rules of its own, on every path (pages and panels, the pivot, Sutras, GenUI code panels, BI and SQL), unless the table
declares it is meant for everyone:

```yaml
rows: open      # public reference data: every reader of the kind sees every row
```

Write `rows: open` only for data every reader of the kind may see whole (economies, regions, market prices); give any other table rules.
A table has rules or `rows: open`, not both. A table over a table declares it itself. A person with no row rule is unaffected. The
editor's checks, `tables check` and the server's catalogue check warn of a table over a kind that has neither, so the author and the
approver see it before it is published (a module's tables and an administrator's file the same way).
Administrators and BI authors (the power to edit BI tables) define tables and models; definitions are audited and versioned like BI's
items.

### 7a. Reading a table: dates and shared reads

| Point | Rule |
|---|---|
| business date | every read names one; none means the source's latest; a date the source does not hold is refused (`DRS-9615`) |
| undated source | gives its current rows, dated today |
| known-at time | passed to a source that keeps history; refused by one that does not (`DRS-9615`) |
| shared reads | within one request (a pivot view, a model query, a Flight read, a Sutra page) a source is read once per business date, and every table over it is computed from that read |
| a table over a table | reads its base's source with the base's grain and filter, its own filter added, the base's columns and its own |
| a condition | a reader's condition (a Sutra's `where:`, Flight's `filter`) is Rachana over the table's columns, bare or as `@.X`; a masked column cannot filter (`DRS-9615`) |
| size | a read of more rows than `drishti.tables.read-max-rows` (2,000,000) is refused in words, never cut short |
| reading again | a read's version is the table's scope (shared, or the owner of a personal table), the definitions, the table, the date, the source kind's data version and who reads; a consumer keeps what it staged while the version holds (the pivot does), and a source without a data version is read every time |
| caches | every cache of table data or catalogue answers keys its entries with the scope: a viewer's catalogue, the pivot's opened tables, staged rows and partial states, the model query's result cache and its security signature. A personal table, or a join of personal and shared data, is never kept where another person's request can find it |
| sources read here | a kind and a lake table; a SQL, Python or model source is computed by its runner |
| models across connectors | a model may relate tables from different connectors; the engine joins them, and the scan estimate warns when a side is larger than the model's `scan-warn-rows`, else `drishti.tables.scan-warn-rows` (1,000,000), and unfiltered |
| Sutra pages | a panel's `source: { table: economy.growth_path, where: "@.ISO3 == $.ISO3", limit: 50, as-of }` reads the table for the page's viewer on the page's date (or `as-of`); `where` keeps rows (`@` the row, `$` the page's document, the page's events), at most `limit` (default 20, at most 200); the rows are `$src`. Each viewer gets their own rows and masks; a page built for nobody in particular (an audience's snapshot) shows the panel's reason instead |

### 8. Checks, preview and lineage

The command line reads definitions and sample files only; it starts no server. Run it from the repository (or installation) folder:
`config/tables` is read by default (`--root` for another folder).

Run these from the Drishti folder (the repository root, or the install folder of a release).

```text
$ drishti.py tables list
table  bi.region_economics_regions@1.0.0  from kind, 9 columns, materialize on-load
table  bi.world_economics_economies@1.0.0  from kind, 10 columns, materialize on-load
model  region-economics@1.0.0  1 tables, 3 measures
model  world-economics@1.0.0  1 tables, 7 measures
2 table(s), 2 model(s)

$ drishti.py tables check
2 table(s), 2 model(s): 0 error(s), 0 warning(s)
```

A table over a table (`from: { table }`) has its base's columns; `0 columns` counts only those it adds.

`tables check` checks every table (name and folder, source, grain, paths, columns, types, keys, materialisation, rules, expressions in their
scopes), every model (aliases, tables found at the major asked, relationships, measures, hierarchies, security) and the catalogue (two
definitions with one name, `was:` names, references between tables, `related(...)`, tables over tables that come back to themselves). It
exits 1 when it finds an error. With `--sample TABLE=FILE.jsonl` it also checks the table against sample documents: keys unique per
business date, every path present in some row.

```text
$ drishti.py tables preview bi.world_economics_economies --sample economies.jsonl --limit 3
id	business_date	NAME	ISO3	REGION_NAME	INCOME_NAME	GDP_USD_BN	GDP_PER_CAPITA	GROWTH	INFLATION	UNEMPLOYMENT	POPULATION_M
row-1		Aruba	ABW	Latin America & Caribbean	High income	4.16759	38590.6	6.81078	4.25746		0.108785
row-2		Afghanistan	AFG	Middle East, North Africa, Afghanistan & Pakistan	Low income	17.7785	416.871	1.87319	-6.60119	13.351	43.8441
row-3		Angola	AGO	Sub-Saharan Africa	Lower middle income	122.175	3129.48	3.13354	20.162	14.108	39.04
3 row(s) from 213 document(s)
```

A sample is JSON Lines (plain or `.gz`), one entity a line: the document itself, or `{ id, business_date, doc }` as the lake keeps it.
The preview expands the grain, walks `$`, `@` and `^`, evaluates filters and calculated columns with Rachana, and shows at most 10,000 rows.
A sample has no entity id or business date unless it is in the lake's form: the preview numbers its documents (`row-1`). `related(...)`
reads another table's sample given with `--related TABLE=FILE.jsonl` (repeatable), and `fx(...)` the spot rates of `--fx FILE.jsonl`
(documents with `PAIR_NAME: "EUR/USD"` and `MID`, the market_data pack's [`fx-spot`](../../contracts/packs/market_data.md#fx-fx-spot-rate-fx-spot): a pair as quoted, its inverse, or through USD); without
them `related` finds nothing and only a currency to itself converts.

```text
$ drishti.py tables lineage bi.world_economics_economies
used by  model world-economics: reads it as economies (fact)
```

Lineage lists who uses a table: models that read it (and as which alias), tables over it, columns that look it up; BI's reports, alerts
and Flight add theirs once BI reads the layer. Every command takes `--json`.

#### Offering a table for new data

A table a data load creates (a new lake table, DATA_LAKE_GUIDE.md section 5.6) is offered a flat virtual table; nothing is defined until
someone accepts it. `tables offer` reads a sample of the new documents and suggests one column per scalar field (a nested object's
fields one level down, `$.OWNER.NAME` as `OWNER_NAME`), each typed from its values (`integer`, `decimal`, `boolean`, `date`,
`timestamp`, else `string`), the id field (`id` or a name ending `_ID`) as the key when it is unique in the sample, and names each list
of objects as a grain to choose instead (`--grain '$.MOVES[*]'`: one row per element, its fields as `@` paths). `--write` accepts it: a
new file under `config/tables/<folder>/`, refused when the name is taken (a table, a `was:` name, or `--stored`).

```text
$ drishti.py tables offer economy.economies --sample economies.jsonl --kind economy
rachana: 3
table: economy.economies
version: 1.0.0
description: "Offered from a sample of 213 documents; review the columns before accepting."
from: { kind: economy }
keys: [ECONOMY_ID]
columns:
  ECONOMY_ID:              { path: "$.ECONOMY_ID", type: string }
  NAME:                    { path: "$.NAME", type: string }
  ISO3:                    { path: "$.ISO3", type: string }
  ...
  GDP_USD_BN:              { path: "$.GDP_USD_BN", type: decimal }
  ...
  PROVENANCE_SOURCE:       { path: "$.PROVENANCE.SOURCE", type: string }
  PROVENANCE_RETRIEVED_AT: { path: "$.PROVENANCE.RETRIEVED_AT", type: date }
  ...
materialize: none
# offered from 213 document(s); grains you may choose instead: [$.GROWTH_PATH[*], $.GDP_PATH[*], $.SECTORS[*]]
```

### 10. Problem codes

| Code | Meaning |
|---|---|
| `DRS-9600` | the definition cannot be read (YAML, an unknown key, a required key missing), or an expression does not read |
| `DRS-9601` | a name breaks the naming rule, or the file is not in its own folder |
| `DRS-9602` | a built-in column declared |
| `DRS-9603` | a grain or path that is not one |
| `DRS-9604` | a column with none, or several, of `path`, `expr`, `python` |
| `DRS-9605` | an unknown type |
| `DRS-9606` | keys and `keep` |
| `DRS-9607` | materialisation |
| `DRS-9608` | a rule without a role or a condition |
| `DRS-9609` | a table, model, column, measure or alias the catalogue does not hold |
| `DRS-9610` | two definitions with one name, or one `was:` name twice |
| `DRS-9611` | tables over tables in a circle |
| `DRS-9613` | a sample check |
| `DRS-9614` | BI's old form where the layer reads |
| `DRS-9615` | a read refused: a date the source does not hold, known-at on a source without history, too many rows, a source its runner computes, a condition on a masked column, a reader no rule names |
| `DRS-9616` | a virtual table named like a stored table |
| `DRS-9127`, `DRS-9129`, `DRS-9152`, `DRS-9122` | the language's (checked mode): a type or scope, not yet, an unknown name; a relationship's ends |

### 11. The editors

**Build › Tables & models** (`/build/tables`; also from BI's rail) is one screen for every table, virtual table, semantic model and
Python-driven table. The designs and the chosen mock-ups are in [EDITORS.md](../../architecture/THIN_CONSOLE_DESIGN.md#86-the-editors-one-pattern-for-every-object-people-author). Opening it needs
the `bi` power; saving and proposing need `bi-author` (or an administrator); a person without it reads the YAML and the preview but cannot
change them.

#### 11.1 The shell

| Part | What it does |
|---|---|
| **Objects** (left) | every table, Python-driven table and model you may open, in three groups, with a search over name, title, form and connector. A definition shipped under `config/tables/` is read-only here (*Shipped*); **Copy as a draft** starts an editable copy |
| **Editor** (middle) | the visual editor of the object, and **below it the live YAML**: a visual edit rewrites the YAML at once (the layer's own writer, the file's comment header kept) and the line being edited is highlighted; a YAML edit is checked as you type and shows in the visual side. An invalid YAML is marked at its line and kept as typed; the visual side keeps the last valid version and the switch to **Visual** waits until it reads |
| **Preview and checks** (right) | read on the server as you may see the source, on the source's latest business date (or one you choose): the first 20 rows, the **totals of the number columns computed by the pivot engine** over every row read, the checks (name unique, key unique, empty values, dates follow the source, the read's own problems), the cost of a join across connectors, and *Used by* |
| **Visual / YAML / Both** | the views; your choice and whether the YAML panel is open are remembered for you on the server (`PUT /api/v1/tables/editor/prefs`) |
| **Validate** (Ctrl+Enter) | the layer's checks now, every problem listed with its line (click it to go there) |
| **Preview** | reads the preview again |
| **History** | the saved versions and reviews of a stored object |
| **Impact (n)** | what uses it: models, tables over it, look-ups, and BI's reports, boards and notebooks that bind it |
| **Save draft** (Ctrl+S) | saves a draft in a workspace (your own, or a shared one); nothing goes live |
| **Propose for review** | asks a second person to approve it (four eyes: BI's review, the same approve power and notifications); approving runs the layer's checks and refuses a definition with an error |
| **+ New** | guided steps that land in the editor: a table (name, source, the columns suggested from a sample of the source, check), a model (the four questions below), a Python-driven table (name, then a template, a notebook or an empty function) |

The panes are resized with the shared handles (remembered per person; off on a phone, where the panes stack). Every button is reachable by
keyboard; the model's tabs move with the arrow keys.

#### 11.2 Tables and virtual tables

**The source and its look-ups** are rows: the source (a kind any connector serves, or another table) and each **look-up**: one row of
another table by a key for each row (`related(economy.economies.INCOME_NAME, on = $.ISO3)`, many to one). A table never multiplies its rows:
combining tables row by row is a model's relationships. **+ Look-up** picks the table, the key and the
columns to bring in. When the two sides are served by different connectors, the cost shows under the sources: the rows each side read now,
the memory they take and the time the read took; above `drishti.tables.scan-warn-rows` (1,000,000) on a side and with no filter, readers
are asked to filter first.

**Columns** are a checklist: the source's own fields unticked until you tick them, each with the name here, where it comes from (a path such
as `$.GDP_USD_BN`, or a Rachana formula: a computed column), its type and whether it is a key. **+ Computed column** adds a formula; the function
catalogue and the columns complete as you type. `business_date` is built in and follows the source. The **Rows** card holds the filter, the
grain and the materialisation.

**Text** shows the same table as one Rachana statement, read back as you type:

```text
table economy.growth_view from economy
grain $.GROWTH_PATH[*]
select $.ISO3 as ISO3: string key,
       @.YEAR as YEAR: string key,
       @.GROWTH / 100 as GROWTH_RATE: decimal,
       related(economy.economies.INCOME_NAME, on = $.ISO3) as INCOME_NAME: string
where @.GROWTH != null
```

Every other key of the table (formats, masks, rules, materialisation) is kept as it was. A table whose source is SQL, Python or a model's
answer is edited in the visual view or the YAML.

#### 11.3 Semantic models

Tabs with counts: **Overview**, **Tables** (aliases, their tables and roles, and the relationships from the many side, with the join cost
across connectors), **Fields** (every `alias.COLUMN`), **Measures**, **Hierarchies**, **Row rules**, **Masks** and **Access**.

- **Overview** answers four questions: what it is about, what people look at it by, what numbers it gives, who may see what. The same four
  questions are the *+ New model* steps.
- **Measures**: each with its formula, format and **Adds up?**. That answer is the engine's: each aggregate is looked up in the pivot
  engine's functions, and a total adds up only when every aggregate in it is a plain sum of its parts (`sum`, `count`) and they are only
  added, subtracted or scaled by a number. An average, a ratio or a distinct count is computed per total.
- A measure's **?** opens its card: the formula, the formula in words (from the function catalogue), a worked test value (the measure's total
  over every row you may see, from the preview), whether it adds up and why, and the measures that use it.
- **Access** is the matrix of every role against the rows it sees (the tables' rules and the model's, `all`, or `none`), the columns masked for
  it (none for a role with the raw power) and whether it may edit.
- The preview pane is the model's live answer: each measure's grand total, read as you.

#### 11.4 Python-driven tables and models

A Python-driven table is a table whose source is a build function: `from: { python: <item>, inputs: { alias: table }, params: { pool, runs } }`.
Its **output contract** is the table's columns (names, types, keys) and tests (`not-null`, `unique`); its code is kept in the build
function's item (a BI Python item: `interface: transform`, `entry: build`, `target: server`, with its time and memory limits) and saved with
the table.

```yaml
rachana: 3
table: economy.growth_stats
from:
  python: economy-growth_stats
  inputs: { growth: economy.growth_path }
  params: { pool: default, runs: on-demand, by: INCOME, value: GROWTH }
columns:
  GROUP: { type: string, key: true }
  N:     { type: integer }
  MEAN:  { type: decimal }
tests:
  - { not-null: MEAN }
```

| Part | What it does |
|---|---|
| **Build function** | `build(inputs, params)`: the inputs by alias, each a table as you may see it; returns one table with the contract's columns |
| **Output contract** | the columns, types, keys and *never empty*; **Contract from the code** proposes it from the columns the code assigns and selects |
| **Inputs** | the tables it reads, read as the person the run is for |
| **Runs** | on demand and kept per business date, or on each load of an input; the compute pool and the time and memory limits |
| **Templates** | join and derive, resample a series, statistics per group, a file or feed from an approved source: each writes the code, the inputs and the contract |
| **Notebook → Turn into table** | cells become the build function: `drishti.table("economy.growth_path")` becomes an input, the imports move to the top, the last expression is returned, and the contract is proposed |
| **Sample run** | reads each input as you may see it (a table by name, or a model query), runs the build function on the server's compute pool `python` (the strict sandbox of [NOTEBOOK_AND_PYTHON.md section 3](NOTEBOOK_AND_PYTHON.md#3-python-measures-and-visuals), section 7), and checks the rows against the contract: each contract column there and of its type, the keys unique and the never-empty columns filled, each failure said in words in the checks; the first 20 rows show. Needs `bi-author`; where the server cannot run Python safely (compute off, Windows) the button is off and says why. The Notebook's **Run cells on the server** turns the cells into a build function and runs it the same way |

**Where the code runs.** On the server's compute pool `python`, never in the console or the browser, in the strict sandbox of
[the one Python runtime](../../architecture/ARCHITECTURE.md#291-one-python-runtime): the inputs read as the person the run
is for (their row rules and masks), the pinned libraries only (`config/compute/locks/python.lock`), the build function's time and memory limits, no
network (a file or feed from an approved source is read by the server and handed in as an input), files only in its own folder; every run is audited.
When BI reads the table, the same function runs for the reader and its rows are checked against the contract: a column missing or of another type is
refused in words (`DRS-9075`). Where the server cannot run Python safely (compute off, a Windows server), the table answers `DRS-9074` with the reason.

A Python **model** is a model whose measures are Python measures (`{ python, inputs, by }`): the Measures tab lists them with the engine's "adds up?" (computed per total), and their keys are edited in the YAML; they run on the same pool.

#### 11.5 The editor API

Everything the screen shows is computed on the server, for the person who asks: `/api/v1/tables/editor`.

| Call | What it answers |
|---|---|
| `GET /objects` | the tables, Python tables and models you may open, with where each comes from and its status; whether you may edit |
| `GET /object?kind=table&name=` (or `&item=`) | the YAML, the document, the problems at their lines, the statement, the build function of a Python table |
| `POST /check` `{kind, yaml}` or `{kind, yaml, doc}` | the layer's checks as typed; a `doc` is written back as YAML |
| `POST /statement` `{statement, yaml}` | the Text toggle's statement read onto the table |
| `POST /preview` `{kind, yaml, date}` | a table's rows, totals (pivot engine), checks and cost; a model's measures with their totals and "adds up?" |
| `POST /access` `{yaml}` | a model's Access matrix |
| `GET /impact?kind=&name=`, `GET /history?item=` | what uses it; its versions |
| `POST /suggest` `{kind, name}` | + New: a table over a kind with columns from a sample |
| `POST /save`, `POST /propose` | a draft saved in a workspace; proposed for review |
| `GET`/`PUT /prefs` | your view (`visual`, `yaml`, `both`) and the YAML panel |
| `GET /python/templates`, `POST /python/notebook`, `POST /python/contract` | the Python table's templates, a notebook turned into a build function, a contract proposed from code |
| `POST /python/run` `{yaml, source, date?, timeout?, memory?, inputs?}` | the sample run on the compute pool, checked against the contract (`bi-author`) |
| `GET /python/runtime` | whether the sample run runs on this server, and why not |

The same definitions are checked on the command line by `drishti.py tables check` (section 8); a saved draft is a BI item of kind `table` or
`model` in the layer's form (`rachana: 3`).

### 12. Measures in a model: filter context, and what is refused

**Filter direction, bridges and named paths.** A relationship has a `direction: single` (one way, the default) or `both`. A many-to-many is declared with `bridges:` naming its bridge table; each measure can follow a named or inactive relationship once for all of its expression with `via: name` (`calc(..., via = 'name', filter = 'one_way')` overrides one relationship's direction for one measure). A model where a table reaches another by two paths and one is both-ways or across a bridge is refused at save with both paths and the fix; see [section 1.3 below](#13-relationships-and-how-a-question-joins).

**Measure functions.** `functions: { share: { params: [a, b], expr: "a / b" } }` lets a measure write `share(sum(x.V), sum(x.W))`; a call is expanded before the checks, so it is exactly the expression it stands for.

Every expression is written in one of four scopes, decided by where it stands: **row** (a column's `expr`, a `filter`), **rule** (a
table's `rules`, a model's `security.rows`), **aggregate** (a model's measures, MQ `define` and `having`) and **context** (the first
argument of `calc`, `share_of`, `parent_of`, `as_of`). What each scope may name: [ARCHITECTURE.md §28 section
18.2](../../architecture/ARCHITECTURE.md#284-the-expression-language-del-and-its-checks). Every function, with its arguments and where it runs:
[FUNCTIONS.md](../FUNCTIONS.md).

A measure is evaluated per group of the answer in four layers: the reader's **security** (fixed: no function touches it), the **query**
(MQ `where`, report, page and visual filters, slicers, drill, cross-filter), the **group** (the current group's values) and the
**measure**'s own `where =` and `calc` edits. The context functions edit the query and group layers:

```yaml
measures:
  GDP (USD bn):      { expr: "sum(economies.GDP_USD_BN)" }
  Large economies:   { expr: "calc(count(economies), where = economies.GDP_USD_BN > 1000 && economies.GDP_USD_BN != null)" }
  GDP all regions:   { expr: "calc(measure('GDP (USD bn)'), ignore = [economies.REGION_NAME])" }   # the region filter dropped
  GDP % of total:    { expr: "share_of(measure('GDP (USD bn)'), over = ALL)", format: share }       # of everything you may see
  GDP % of parent:   { expr: "parent_of(measure('GDP (USD bn)'), hierarchy = 'Region and income')" }
  GDP against the previous load: { expr: "measure('GDP (USD bn)') - as_of(measure('GDP (USD bn)'), shift_date(asof(), -1))" }
  Latest GDP:        { expr: "latest(sum(economies.GDP_USD_BN), economies.business_date)" }
```

`ignore = ALL` means everything **you** may see: security is never in scope. `share_of` and `parent_of` drop filters, so a region's share
of the total stays a share of everything you may see whatever the slicers say; the pivot's `pct_of_total` and `pct_of_parent` are shares
of the totals the answer shows. Context functions nest at most three deep; iteration is explicit (`avg_by(sum(economies.GDP_USD_BN), by = [economies.REGION_NAME])`),
never a silent context transition. A literal mapping reads better as `switch(economies.INCOME_NAME, 'High income', 'H', 'Low income', 'L', null)`
than as a chain of `? :`.

**What is refused, and why.**

| Refused | Why |
|---|---|
| any function that edits the security layer or adds rows a rule removed | nothing adds rights |
| an aggregate in a column, a filter or a rule; a bare column outside an aggregate in a measure (`DRS-9127`) | a column is one value per row, a measure one value per group |
| a document path in a measure (`sum(economies.SECTORS[*].SHARE)`) | add the path as a table column, so every consumer reads the same figure |
| a filter, sort, `in` or grouping on a masked column (`DRS-9161`) | a hidden value must not be inferred from what a filter keeps |
| `reduce` with `+` over a list | an aggregate is the engine's (`sum`) |
| `as_of` with a date that depends on a row (`DRS-9166`), or on a live table (`DRS-9157`) | the second plan is bound to one date before the query runs |
| context functions nested deeper than three | the plans stay bounded and readable |
| `ctl.x`, `link`, `fmt` in tables and models | display concerns of a Sutra; a column or a measure has a `format` |

## Tutorial: Virtual tables and models

A virtual table turns documents into rows and typed columns, once, for every reader. In this tutorial you define an economy's growth years as a
table, preview it over sample documents, add a column that names the phase of each year and the income group looked up in a table of
economies, give a regional analyst only their own region's rows, and relate the years to the economies in a model with measures. Each step shows the YAML, the command line and the screen. The reference is the guide above.

The outputs below are real: the world-economy pack's test data of 2026-11-27 (`data/testdata/world-economy`) and the shipped
`config/tables/bi`.

### Time to complete

About 30 minutes.

### Before you start

- A checkout of the repository and the server's exec jar built (`./mvnw -q -DskipTests package`): the `tables` commands run from it
  without starting a server ([CLI_REFERENCE.md](../../guides/CLI_REFERENCE.md)).
- Sample documents as JSON Lines, one entity a line, in the folder you work in:

  ```text
  $ zcat data/testdata/world-economy/economy/economy.2026-11-27.jsonl.gz > economies.jsonl
  ```

- Run every command from the folder that holds `config/tables` (the repository's folder, or a copy of it to try things in): the tables live
  under `config/tables`, one folder per group (`bi` holds the shipped ones; the tutorial adds `economy`).

### What you will learn

- how a table's grain, paths and columns turn an economy's growth years into rows, and what `$` and `@` name;
- why a calculated column reads the source, never another column, and how `related` reads another table;
- how a table's rules and masks apply to every reader, and what a reader no rule names sees;
- how a model relates tables and defines measures in Rachana;

### Step 1 · A table of the growth years

An economy document holds its growth in `GROWTH_PATH`, ten entries each with `YEAR` and `GROWTH`; `ISO3` and `NAME` are the economy's own.
Write `config/tables/economy/growth_path.table.yaml`:

```yaml
rachana: 3
table: economy.growth_path
from: { kind: economy }
grain: $.GROWTH_PATH[*]                   # one row per year of every economy
keys: [ISO3, YEAR]
columns:
  ISO3:   $.ISO3                          # the economy's own field
  NAME:   { path: $.NAME, type: string }
  YEAR:   { path: "@.YEAR", type: string }
  GROWTH: { path: "@.GROWTH", type: decimal, format: pc2 }
materialize: on-load
```

Check it (the catalogue also holds the two shipped tables and models of `config/tables/bi`):

```text
$ python3 tools/drishti.py tables check
3 table(s), 2 model(s): 0 error(s), 0 warning(s)
```

You should see `0 error(s)`. Write `$.GROWTH_PATH[0]` as the grain and the check names the grain and every path that needed it:

```text
$ python3 tools/drishti.py tables check
economy/growth_path.table.yaml: error DRS-9603 grain: a grain is a path from $ that ends in a list: $.LEGS[*] or $.LEGS[*].CASH_FLOWS[*]
economy/growth_path.table.yaml: error DRS-9603 columns.YEAR.path: @ names the grain's element: this table's grain is the entity (use $)
economy/growth_path.table.yaml: error DRS-9603 columns.GROWTH.path: @ names the grain's element: this table's grain is the entity (use $)
3 table(s), 2 model(s): 3 error(s), 0 warning(s)
```

On the screen: the Pivot reads the same grain from the economies today. Rows `$.GROWTH_PATH[*].YEAR` count one row per year, as the table will.

### Step 2 · Its rows over sample documents

```text
$ python3 tools/drishti.py tables preview economy.growth_path --sample economies.jsonl --limit 5
id	business_date	index	ISO3	NAME	YEAR	GROWTH
row-1		0	ABW	Aruba	2015	3.61148
row-1		1	ABW	Aruba	2016	1.23434
row-1		2	ABW	Aruba	2017	3.49343
row-1		3	ABW	Aruba	2018	3.21247
row-1		4	ABW	Aruba	2019	1.22914
5 row(s) from 213 document(s)
```

Add `--json` for the rows as JSON. Check the keys on the sample:

```text
$ python3 tools/drishti.py tables check --sample economy.growth_path=economies.jsonl
3 table(s), 2 model(s): 0 error(s), 0 warning(s)
```

You should see one row per year (Aruba has ten), the built-in columns `id`, `business_date` and `index` first (a sample file has
no entity id or business date: the preview numbers its documents `row-1`, `row-2` ...), and no `DRS-9613` (the keys are unique on each
business date).

### Step 3 · The phase of each year and the income group

Add two calculated columns. A column's expression reads the source (`@.GROWTH`), never another column (`GROWTH`):

```yaml
  PHASE:  { expr: "@.GROWTH < 0 ? 'contraction' : 'growth'", type: string }
  INCOME: { expr: "related(economy.economies.INCOME_NAME, on = $.ISO3)", type: string }
```

`related` reads the `INCOME_NAME` of the `economy.economies` row whose key is the economy's `ISO3`. Write
`config/tables/economy/economies.table.yaml`:

```yaml
rachana: 3
table: economy.economies
from: { kind: economy }
keys: [ISO3]
columns:
  ISO3:        { path: $.ISO3, type: string }
  NAME:        { path: $.NAME, type: string }
  INCOME_NAME: { path: $.INCOME_NAME, type: string }
```

then preview again, the economies' sample beside the growth years' (`--related` gives a table's sample, `--fx` the spot rates; without
`--related`, `related` finds nothing):

```text
$ python3 tools/drishti.py tables preview economy.growth_path --sample economies.jsonl --related economy.economies=economies.jsonl --limit 6
id	business_date	index	ISO3	NAME	YEAR	GROWTH	PHASE	INCOME
row-1		0	ABW	Aruba	2015	3.61148	growth	High income
row-1		1	ABW	Aruba	2016	1.23434	growth	High income
row-1		2	ABW	Aruba	2017	3.49343	growth	High income
row-1		3	ABW	Aruba	2018	3.21247	growth	High income
row-1		4	ABW	Aruba	2019	1.22914	growth	High income
row-1		5	ABW	Aruba	2020	-23.9401	contraction	High income
6 row(s) from 213 document(s)
```

You should see 2020 named a contraction and the income group of the economy on every row. Write `GROWTH * 2` instead and the check refuses it
with the path to write:

```text
economy/growth_path.table.yaml: error DRS-9152 columns.DOUBLE.expr: no field 'GROWTH'; did you mean @.GROWTH?
economy/growth_path.table.yaml: error DRS-9127 columns.DOUBLE.expr: 'GROWTH' is a column of this table: an expression reads the source, so write the column's path (@.GROWTH)
```

### Step 4 · Who sees which rows

Add rules to `economy.growth_path`, and a column masked for readers without the raw power to `economy.economies`:

```yaml
  REGION: { path: $.REGION_NAME, type: string }     # in economy.growth_path
...
rules:
  - { role: regional-analyst, where: "$.REGION_NAME in user.desks" }
  - { role: analyst, where: "true" }
```

```yaml
  CAPITAL: { path: $.CAPITAL, type: string, masked: true }     # in economy.economies
```

The rules apply to every reader of the table: BI, the pivot, Arrow Flight; `tables check` reads each rule in Rachana's checked mode (a
rule reads the row and `user`). You should see `0 error(s)` from the check and, once BI reads the layer, a regional analyst whose **Desk**
field holds `Europe & Central Asia` see the growth years of that region's economies, analysts every row, and a role no rule names none,
told so (`DRS-9131`). A list attribute is strict: a rule `$.REGION_NAME in user.desks` holds nothing for a reader with no desks. On the
screen, a model's Security tab shows a row rule per role and the masked columns of its tables.

### Step 5 · A model over the years and the economies

Write `config/tables/economy/growth.model.yaml`:

```yaml
rachana: 3
model: growth
tables:
  years:     { table: economy.growth_path, role: fact }
  economies: { table: economy.economies, role: dimension }
relationships:
  - { from: years.ISO3, to: economies.ISO3 }
measures:
  Average growth:    { expr: "avg(years.GROWTH)", format: pc2 }
  Years:             { expr: "count(years)" }
  Contraction years: { expr: "calc(count(years), where = years.GROWTH < 0 && years.GROWTH != null)" }
  Contraction share: { expr: "measure('Contraction years') / measure('Years')" }
hierarchies:
  Income and economy: [economies.INCOME_NAME, economies.NAME]
security:
  may-see-all: { economies: [regional-analyst] }
```

```text
$ python3 tools/drishti.py tables check
4 table(s), 3 model(s): 0 error(s), 0 warning(s)
$ python3 tools/drishti.py tables lineage economy.growth_path
used by  model growth: reads it as years (fact)
$ python3 tools/drishti.py tables lineage growth
reads  years  economy.growth_path
reads  economies  economy.economies
```

You should see `0 error(s)`, and the lineage name the model `growth` and what it reads. Asked by `economies.INCOME_NAME` or by economy, the
layer compiles each measure with Rachana's one compiler and the pivot engine's aggregates: one row per year underneath, each income group's
subtotal and the grand total.

### Step 5a · A bridge, both ways, and a measure along another path

**In the Console.** Open the model, **Tables** tab. Under **Many-to-many bridges** add a row: left key `economies.ISO3`, right key `groups.GROUP_ID`, bridge table `economy_group` (a table of your own with one row per economy and group it belongs to). In **Relationships** set a relationship's **Filter** to **Both ways** only if a one-side measure must be filtered by the many side. If the save is refused, the two paths and the fix buttons appear with the paths drawn; **Show the paths** draws them at any time. **Convert a measure formula** at the bottom of the tab turns a pasted measure formula (`CALCULATE`, `ALL`, `SUMX` style) into Rachana and names what it cannot convert.

**In YAML** (a table of your own that carries two years, joined to a `calendar` table):

```yaml
relationships:
  - { name: year, from: years.YEAR, to: calendar.YEAR }
  - { name: base_year, from: years.BASE_YEAR, to: calendar.YEAR, active: false }
bridges:
  - { name: economy_group, left: economies.ISO3, right: groups.GROUP_ID, through: economy_group }
measures:
  Growth by base year: { expr: "avg(years.GROWTH)", via: base_year }
```

**At the prompt:** `tools/drishti.py bi formula "CALCULATE(AVERAGE(years[GROWTH]), USERELATIONSHIP(years[BASE_YEAR], calendar[YEAR]))"`

You should see group rows by group that do not add to the total when an economy sits in two groups: the total counts each year once.

### Next steps

- Every key, check and code: the guide above, in Help beside this tutorial.
- The language: [RACHANA_REFERENCE.md](../../guides/RACHANA_REFERENCE.md) (paths, `in`, the null rule, checked mode).
- The design and what is built: [ARCHITECTURE.md section 28.1](../../architecture/ARCHITECTURE.md#281-the-table-layer-and-models-in-rachana).

## Models and datasets for reports


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

<!-- nav:begin -->
Business intelligence: [Index](README.md) · [Pivot](PIVOT.md) · [Pivot at scale and the risk cubes](PIVOT_SCALE_AND_CUBES.md) · [Tables and models](TABLES_AND_MODELS.md) · [Reports and the designer](REPORTS.md) · [The report file, formatting and statements](REPORT_FILE_FORMAT_STATEMENTS.md) · **Models and datasets for reports** · [Live reports, boards and background runs](LIVE_REPORTS_AND_BOARDS.md) · [Distribution, subscriptions and alerts](DISTRIBUTION_AND_ALERTS.md) · [Governing BI and AI in BI](GOVERNANCE_AND_AI.md) · [The Notebook and Python](NOTEBOOK_AND_PYTHON.md) · [Calc: Python in your own browser](CALC.md) · [Groupings and analytics](GROUPINGS_AND_ANALYTICS.md)
<!-- nav:end -->

What a report reads: the Models page, fields, perspectives and the contract, relationships and how a question joins, measures, row rules and masks, layers and refresh, live tables, expected values and worked examples.

### Contents

- [Guide](#guide)
  - [1. Models and datasets: what a report reads](#1-models-and-datasets-what-a-report-reads)

### Guide

#### 1. Models and datasets: what a report reads

A report reads **one model** (`model: world-economics@1`). A model relates **tables** (BI's "datasets") and defines measures, hierarchies,
parameters and tighter security over them; a table is one governed table over a pack kind, a SQL query, a Python transform, a model's
answer or another table. Both are files of the table layer (`config/tables/<folder>/<name>.table.yaml` and `.model.yaml`, `rachana: 3`)
or stored items of kind `table` and `model`, and both are written in **Build › Tables & models** (`/build/tables`), one editor with the live
YAML below it, a preview read as you, "adds up?" from the engine, and review before live. **Every key, check and command of tables and
models is in the [Virtual tables and models](#virtual-tables-and-models) guide above**; this section is what a report author needs of them, and the BI pages that show them.

BI reads only the table layer's form, and only Rachana in it. A file in BI's older dataset or model form under `config/rupaka/datasets` or
`config/rupaka/models` is refused with `DRS-9196`: write it as a table or a model of the layer (the guide above).
A pack carries its BI tables and models as `config/rupaka/tables/*.table.yaml` and `config/rupaka/models/*.model.yaml` in the layer's form (**Build →
New pack** writes them).

##### 1.1 The Models page and a table's page

**Models** in the rail (`/bi/models`, *Start from your data*):

* **Tables from the packs.** Every kind of every pack you may open is already a table, with its promoted columns, the vocabulary's meanings
  and the packs' references, certified by its pack, read-only, versioned with the pack. Nobody builds them. A card shows the pack, the time
  mode and the number of columns, and the kind's own description; **Use** starts a report on it at once.
* **Your tables** (the ones you may read, and your drafts) and **Models** (model items you may read).
* **New model** and **New table** open **Build › Tables & models**; **Make it a model** (below) writes a table's implicit model out.

**A table's page** (`/bi/ds/<name>`) says what one row is (*One row per economy per business date*), the keys, the time mode (*snapshot: a
query without a date reads the latest business date with rows*), the source, every column with its type, role, meaning, the kind it
references (`REGION_GROUP →`), its unit, whether it adds up and its default measure, the security, the YAML, its **Refresh** ([section 1.6](#16-layers-rollups-and-refresh)) and its
**Expected values** ([section 1.8](#18-expected-values-tests)). Its buttons: **Start a report on it**, **Make it a model**, and **Narrow it** (a table of your own over this
one: extra computed columns, a row filter, more masks; the pack's own stays read-only). **Datasets** in the rail lists the tables reports read,
with their refresh.

**The implicit model.** A report may start from a bare table: its **implicit model** (`model: table:<name>`; the older `dataset:<name>` is still read) is the
table as the fact, its pack dimensions one hop away (an economy's `REGION_GROUP` brings the country-group table) and **default measures** (one per
column with an aggregation, `Sum of GDP_USD_BN`, and `Count of <alias>`; amounts formatted `amount2`, counts `integer`). **Make it a model** writes
that implicit model out as a **shared** draft model and binds the report to it; when the workspace already has a model written out from the
same table, the report is bound to that one, and the reports on the same table are offered the move too. A model is shared, never a
per-report copy: deleting a report never touches its model, and a model is **not deleted while anything reads it** (`409 DRS-9004` names
what does; `GET /api/v1/bi/models/{ref}/consumers` lists the reports, boards, notebooks, tables, alerts and live subscriptions that read it).

##### 1.2 Fields, perspectives and the contract

Field properties are written **once, in the model** (`fields:`) and inherited by every report, board and answer on it: each field's
**display name**, **description**, **format**, **folder**, **hidden**, **sort by**, **data category** and **default summarisation**, and
each measure's description, format, folder and hidden. A **perspective** (`perspectives:`) is a named field list for one audience; a report
keeps its choice as `perspective:`. A perspective is a convenience, not security: what a role may not see, the model hides from it
(`hidden-for`), and the server leaves it out of `describe`, SQL and AI (naming it is *not found*).

The model's **Fields** tab lists a row per field with its display name, description, format, folder, hidden, sort by and category, and the perspectives above it.

```yaml
measures:
  Sum of GDP: {expr: sum(economies.GDP_USD_BN)}
  GDP per economy: {expr: measure('Sum of GDP') / count(economies.ISO3)}
fields:
  economies.GDP_USD_BN: {description: 'Gross domestic product at current prices, USD billions', folder: Output}
  economies.GDP_PER_CAPITA: {hidden: true}
perspectives:
  output-view: {title: Output view, fields: [economies.REGION_NAME], measures: [Sum of GDP]}
```

**The contract.** A model has a semver `version`; reports pin a major (`world-economics@1`). Each change since the published version needs a
version: removing or redefining a measure, hiding a field or removing a relationship is **major**; adding is **minor**; a description or a
format is **patch**; security needs none (it is audited). A published model refuses a breaking change without a new major (`DRS-9126`), and
the change lists the items that read the published major.

The model's **Contract** tab lists the changes since the published version (for example a measure redefined: major) and the items that read the published major, and proposes the new version.

**The security safeguard.** When a role is restricted on one table of a model but no rule restricts another, the model cannot be published
until it is answered (`DRS-9130`): add a rule for that role on the other table, or say so with `may-see-all: { regions: [regional-analyst] }` (an
audited note). Check also names the readers no row rule matches (`DRS-9131`, a warning: leaving a role out may be the point); such a reader's
answer is empty and says *you have no access to rows of economies in this model: no row rule names your roles*, so the viewer shows that instead
of *No rows for this selection*.

##### 1.3 Relationships and how a question joins

**Many-to-many.** Declare the bridge once; the bridge table's own rows are not repeated into the facts.

```yaml
bridges:
  - name: economy_group
    left: economies.ISO3
    right: groups.GROUP_ID
    through: economy_group        # optional: left-key, right-key, left-name, right-name, left-filter, right-filter
```

A dimension across a bridge filters and groups by a semi-join: a fact row is counted once per value of what is asked, never once per bridge row, so group rows may not add to the total (an economy in two groups) and the total is from its own rows. Row rules and masks on the bridge and the far table are applied inside the semi-join, as the reader, before any join; a restricted far table reaches the facts too. A measure that reads a table beyond the bridge is refused in words: bring the column onto the near side with a look-up.

**Both ways.** `direction: both` on a relationship lets a filter on the many side reach the one side; it is read as a semi-join, so a one-side measure is never repeated. A model where a table can reach another by two paths and one of them is both-ways or across a bridge is refused when saved, naming both paths and the fix (`Two filter paths ... make 'economy_group' inactive and name it with via: ..., or turn off both ways on 'bridge_economy'`). A measure names the other path with `via: base_year`.

A model's relationships go from the many side to the one side (`{ from: years.ISO3, to: economies.ISO3 }`), and the packs' links are suggested
for you. A question joins along **active** relationships, many-to-one, `LEFT JOIN`ed from the table the measures aggregate, so a measure is
never counted twice:

* **A measure is aggregated at its own table.** When a question mixes measures of different tables (`Average growth` of `years` and `GDP (USD bn)`
  of `economies`), each is computed alone at the question's fields and the answers are joined on them, so a "one"-side figure is never
  repeated by the many side. A measure that only combines measures (`measure('GDP (USD bn)') / measure('Years')`) is worked out over each
  at its own grain.
* **Several facts in one question.** Facts that share dimensions (growth years and labour-market rows, both by economy) are not joined to each other: each is
  aggregated alone at the shared fields and the parts are full-outer-joined on them (a null equals a null), so an economy one fact lacks still
  shows with the other's figures. With no fields the totals sit side by side. A filter on a shared dimension reaches every fact.
* **Refused, safely** (`DRS-9020`, `DRS-9156`): a field one fact cannot reach many-to-one; a measure that mixes two unrelated facts in one
  expression; a window measure with another fact; two lists of one document (sector shares and growth years, siblings under an economy) in one question; and a **row rule that reads
  a fact** the other cannot reach: the question is refused rather than answered with other readers' data.

A relationship may also be proposed from the data with its match rate (profiling, no AI; `drishti.analytics.query.infer-min-match`, 0.8; links a pack
already declares are never proposed). Relationships are written in the model's **Tables** tab ([section 11.3](#113-semantic-models)); a
model's relationships drive joins and cross-filtering only and never change a pack.

**A parent and its child kinds.** When `pack new` or the Pack designer makes an array of records a child kind (a bond's `COUPONS` as `bond-coupon`,
[BUILD_GUIDE section 8.1.4](../BUILD_GUIDE.md#814-child-tables-an-array-of-records-as-a-kind-of-its-own)), it writes a table per kind and a model
relating them into the site's `tables/<pack>/`, and the pack's link graph names the link (`ISIN` is a bond), so a model started from the
packs finds the same relationship ready-made:

```yaml
rachana: 3
model: bonds
tables:
  bond:        { table: bonds.bonds, role: dimension }
  bond_coupon: { table: bonds.bond_coupons, role: fact }
relationships:
  - { from: bond_coupon.ISIN, to: bond.ISIN, cardinality: many-to-one, direction: both, name: bond_coupon_bond }
measures:
  "Bonds": { expr: count(bond) }
  "Coupon payments": { expr: count(bond_coupon) }
  "Coupon amount": { expr: sum(bond_coupon.AMOUNT), format: amount0 }
```

Each coupon joins its bond many-to-one, so *Coupon amount* by `bond_coupon.DATE` sums every coupon once and by `bond.RATING` adds each
coupon to its bond's rating. Both ways, a filter on the child reaches the parent as a semi-join: *Bonds* with
`bond_coupon.DATE = 2027-09-15` are the bonds having **any** coupon on that date, each counted once (a bond with two coupons on that date is not counted
twice). Two child kinds of one parent (coupons and price history) are siblings: one question reads one of them (the rule above).

##### 1.4 Measures: the expression language

Measures are **Rachana** expressions in aggregate scope ([RACHANA_REFERENCE.md › Rachana-EL expressions](../RACHANA_REFERENCE.md#rachana-el-expressions),
every function in [FUNCTIONS.md](../FUNCTIONS.md); filter context and what is refused: [section 12](#12-measures-in-a-model-filter-context-and-what-is-refused)).
They compile to SQL on the server and are never run as code; every value is a bound parameter. The expression editor completes fields,
measures (writing `measure('…')`), functions with their signature and an example, and named arguments, shows the server's problems as you
type with the fix as a button, and **Try it** answers on the saved draft, as you.

```yaml
measures:
  GDP (USD bn):         { expr: "sum(economies.GDP_USD_BN)", format: amount0 }
  GDP per capita (USD): { expr: "ratio(sum(economies.GDP_USD_BN), sum(economies.POPULATION_M)) * 1000" }
  Share of GDP:         { expr: "measure('GDP (USD bn)') / calc(measure('GDP (USD bn)'), ignore = ALL)" }
  Large economies:      { expr: "calc(count(economies), where = economies.GDP_USD_BN > 1000 && economies.GDP_USD_BN != null)" }
  GDP rank:             { expr: "rank(sum(economies.GDP_USD_BN))" }
  Growth, 3-year average: { expr: "moving_avg(avg(years.GROWTH), 3, years.YEAR)" }
  Growth, year on year: { expr: "avg(years.GROWTH) - lag(avg(years.GROWTH), 1, years.YEAR)" }
```

A measure must aggregate (a column outside an aggregate is `DRS-9127`, *wrap it: `sum(economies.GDP_USD_BN)`*). What a report author needs to know of
the families:

* **Time intelligence** (`ytd`, `mtd`, `qtd`, `prior_period`, `same_period_last_year`, `running`), over a table with a date field, restricts **the rows the question reads**,
  ending on the as-of date (the end of the question's dates, else the newest date read); `prior_period` and `same_period_last_year` follow
  the pack's business-day calendar. With partitions that hold only each day's rows, the report's dates must reach back to the start of the
  window. `running` needs the date as a **field** of the visual, cannot be filtered on, and takes one `sum`, `count`, `min` or `max`. A rollup
  cannot hold a time measure.
* **Window functions** (`lag`, `lead`, `rank`, `dense_rank`, `percent_rank`, `moving_avg`, `moving_sum`, `moving_min`, `moving_max`,
  `cumulative`) are worked out **over the rows the question returns**, after the reader's row rules, filters and grouping, so a rank is a rank
  among the rows this reader may see. The order column must be a field of the visual; a window cannot be filtered on; a "row" is a row of the
  visual, not a calendar day (`lag(..., 1, years.YEAR)` is the previous year that has rows).
* **Filter context** (`calc`, `share_of`, `parent_of`, `as_of`): security is never in scope, so `share_of(…, over = ALL)` is a share of
  everything **you** may see. The Fields pane badges a measure that uses time intelligence or a window (`ytd`, `running total`, ...).

##### 1.5 Row rules and masks in practice

Who sees which rows and fields is set on the tables and tightened by the model ([section 7](#7-who-sees-what)).
For a report it means:

* **Row rules** run on the server, for each reader, as a predicate the question cannot remove. A reader gets the rows any of their rules
  allows; a reader no rule names gets **no rows**, and the answer says why. `user.desks` is strict: a reader with no desks sees no rows.
* **Masks** apply to readers without the `raw` power, **before aggregation**: a masked field reads `•••` in every row and is **not grouped
  on** (its values cannot be told apart, so a bar by a masked name is one bar); a measure over a masked column is `null`; a filter or sort on
  a masked column is refused (`403 DRS-9021` in a report, `DRS-9161` in a model query).
* **Fail closed.** If a visual's measures cannot reach a rule's table many-to-one, that visual answers `DRS-9020`, naming the rule, rather
  than other readers' data.

##### 1.6 Layers, rollups and refresh

A table is answered from the smallest layer that covers the question: a model's **rollup** (per-date components of its measures at a coarser
grain: sums, counts, minimums and maximums; `avg` as a sum and a count), else the **columns layer** (typed Parquet per business date, built on
the first question and again when a data-load signal names the date), else the **source** itself. Every answer says which (`layer`,
`rollup`); `"layer": "columns"` in a question forces the columns layer. A rollup answers a question of one table whose fields, filters and
row-rule columns are among its `by` columns and whose measures it holds; `distinct`, `percentile`, a condition inside an aggregate and
time measures are not rollup material. A heavy question asked often is offered as a rollup ([Live reports and boards, section 3.14](LIVE_REPORTS_AND_BOARDS.md#314-rollup-suggestions)).

**Refresh.** A data-load signal for a kind ([DATA_GUIDE.md](../DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)) rebuilds that date of every
published table that reads it, and only that date. `refresh:` on a table says when it is rebuilt on its own: `daily 06:00`, `weekdays 18:30`,
**`business-days 07:30`** (the pack's holiday calendar), `weekly mon 07:00`, `monthly last 18:00 business`, `hourly`, a cron, or
**`after-load`** (optionally `after-load economy`). Times are in the business-date zone. A refresh builds the current business date; when the
source holds nothing for it, it builds the **latest date the source holds** and says so (`warning: 0 rows for 2026-10-14; latest data
2026-10-09`). A failed refresh is retried with the shared retry policy (`drishti.retry.bi.*`), then `failed` until its next time.

The table page's **Refresh** section lists the schedule, the status (`never`, `waiting`, `running`, `ok`, `retrying`, `failed`, `invalid`),
the last and next refresh, rows, time and failures, **Recent refreshes** (when, started by, result, date, rows, time, error), **Refresh now**
for `bi-author` (audited `bi-dataset-refresh`) and **Set a schedule** for a table with none. The state survives a restart; a time missed
while the server was down runs once at start (`schedule (catch-up)`). From the command line: `drishti.py bi dataset refresh ID --now`; over
the API: `GET` and `POST /api/v1/bi/datasets/{id}/refresh`.

![The table page's Refresh section](../img/rupaka-visuals/dataset-refresh.png)

##### 1.7 Live tables

A table with `materialize: { live: { rows, age } }` is the **current state of a kind**, kept in memory and updated by key as the source
pushes changes ([section 6](#6-materialisation)); reports and boards over it redraw as it changes
([Live reports and boards, section 1](LIVE_REPORTS_AND_BOARDS.md#1-live-reports-and-standing-queries)). What a report author sees:

* A batch of changes is applied in one step, so a question never sees half a batch; a model's **rollups over a live table are kept by group**
  as rows change (a sum or count moves by the difference; a minimum or maximum is read again when the row that held it changes).
* **Retention:** `rows` bounds the table (the rows changed longest ago go first; `drishti.analytics.live.max-rows` is the ceiling) and `age` drops rows
  that have not changed for that long. Every live table also has `updateSeq` and `updatedAt`.
* **History:** a live table holds only now, so a model's `history:` samples chosen measures every few seconds into a bounded table
  (`history.ts` and one column per measure, with a generated `<measure> history` measure): a line of an average price over the last hour is
  `axis: [history.ts], values: [Average price history]`. It lives while the table runs and starts empty after a restart; a reader whose role has a row
  rule on the live table is refused the history (`DRS-9020`), since it cannot be filtered by that rule.
* **How it is doing:** the table page's **Layers** table (and `GET /api/v1/bi/datasets/{id}/layers`) shows each live table's `state`
  (`starting`, `live`, `stale`, `failed`, `closed`), rows, entities followed and how many push, and the last change. A connector that cannot
  push is read again every `drishti.analytics.live.resync` (`pushes: false`). A table nobody uses for `drishti.analytics.live.idle-close` (10 minutes) is
  closed and starts again on the next use.

##### 1.8 Expected values: `tests:`

A table, a model or a report may declare what a number should be. **Check** runs the tests (the table page's *Expected values*, the designer's
Check, `POST /api/v1/bi/items/{id}/tests`, `drishti.py bi item tests ID`), and **publishing is refused while one fails** (`409 DRS-9043`)
unless a `bi-admin` forces it.

```yaml
tests:
  - name: About two hundred economies
    measure: Economies
    expect: { min: 200, max: 260 }               # a number, a range { min, max } or [low, high]
  - { name: High income economies, measure: Economies, filters: [{ field: economies.INCOME_NAME, op: eq, values: [High income] }], expect: { min: 50 } }
  - { name: East Asia and Pacific, measure: GDP (USD bn), by: [economies.REGION_NAME], row: { economies.REGION_NAME: East Asia & Pacific }, expect: { min: 10000 } }
```

`by` groups the answer and `row` picks one row (without it the answer must be one row); `filters` are report filters; `date` is the business
date; `tolerance` widens a number or a range; `role` runs the test as a role. Each result is `pass`, `fail` (with the figure found) or `error`
(why it could not run). A report's tests are in [The report file, section 1.12](REPORT_FILE_FORMAT_STATEMENTS.md#112-expected-values-in-a-report).

##### 1.9 Worked examples: the shipped models, row rules and masks

The tutorials teach reports in order. This section keeps the recipes they do not repeat: a stack with three people so row rules and masks can
be seen at work, and the shipped models queried. The shipped models read the world-economy pack's kinds `economy` and `region-economy` through
the connector `macro-store`, which the demo lakes hold (`drishti.py lake demo`), so your figures are those of the data you loaded.

| Sample model | What it teaches | Tables (aliases) |
|---|---|---|
| `world-economics` | the "hello world": one table over a pack kind, a count, sums, a ratio and averages, a map by ISO 3166-1 alpha-3 code | `economies` |
| `region-economics` | a second table, a hierarchy (country and region) and a map one level down by ISO 3166-2 region code; illustrative figures, not for reporting | `regions` |

###### Set up

The quick start of [data/testdata/README.md](../../../data/testdata/README.md) (clone, install, `lake demo`, start, open), or with the IDE's run
configurations **Drishti: build demo lakes**, **Drishti: run server (demo)** and **Drishti: run console**. From a terminal at the repository root:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 tools/drishti.py lake demo
DRISHTI_DEMO_ENABLED=false DRISHTI_SECURITY_ENABLED=true DRISHTI_TOKEN_SECRET=drishti-dev-only-token-secret-change-me-0123456789 \
  DRISHTI_SEED_ADMIN=true DRISHTI_SEED_USERNAME=drishti-dev-admin DRISHTI_SEED_PASSWORD=drishti-dev-admin123 \
  java -Xmx4g -jar lib/drishti-server-*-exec.jar
python3 drishti-console/run_drishti_web.py --server.port=17480 --backend.url=http://127.0.0.1:18480
```

Open http://localhost:17480 and sign in as `drishti-dev-admin` / `drishti-dev-admin123` ([OPERATIONS_GUIDE.md](../OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine)). Then make
three people (a copy of a model with the rule `economies.REGION_NAME in user.desks` names these roles: `regional-analyst` sees the regions in their **Desk** field; `analyst` sees every row):

1. **Admin → Roles → New role** where one is missing: `bi-writer`, `analyst`, `regional-analyst` (tick **Opens every kind**, and **See every
   field unmasked**, the raw power, for `bi-writer` and `analyst` only).
2. **Admin → BI settings**: tick `bi` for `analyst` and `regional-analyst`, and `bi` and `bi-author` for `bi-writer`, **Save** on each row.
3. **Admin → Users → New user**, three times: `wes` (`bi-writer`), `ann` (`analyst`), `hana` (`regional-analyst`, **Desk** `Europe & Central Asia`),
   each with a password of at least ten characters with letters and digits, *Must change at first sign-in* unticked.

So **wes** writes, **ann** sees everything and **hana** reads one region without raw
(the browser tests seed people by API: `seed_cast` in `drishti-console/tests/wb_live.py`, the cast in `tools/lane_profile.py`). Use a second browser or a private window to be two people at once.

###### The Models page and `world-economics`

`BI <GO>`, then **Models** (and **Datasets**) in the rail. The samples show as *promoted* and *sample*. `GET /api/v1/bi/models` lists what you
may read; `drishti.py bi model list` prints it; `drishti.py bi model describe world-economics` prints every table, column and measure.

Open **World economics**: its table with every column and type, the measures with their expressions, the security and the layers.
`config/tables/bi/world-economics.model.yaml` and `world_economics_economies.table.yaml` are the files.

Ask it by `economies.REGION_NAME` for *Economies*, *GDP (USD bn)* and *Average growth*:

```
POST /api/v1/bi/mq
{"mq": 1, "model": "world-economics@1", "select": {"fields": ["economies.REGION_NAME"], "measures": ["Economies", "GDP (USD bn)", "Average growth"]}}
```

From a terminal: `drishti.py bi mq --model world-economics@1 --select economies.REGION_NAME --measures "Economies,GDP (USD bn),Average growth"`, or in SQL,
`drishti.py bi sql "SELECT economies.REGION_NAME, MEASURE('GDP (USD bn)') FROM economies GROUP BY economies.REGION_NAME" --model world-economics@1`. The first question built the
columns layer; ask again and the result cache answers (`cached: true`). `time: {as-of: "2026-11-27"}` (a report's date picker) asks another
day. `options: {explain: true}` shows the compiled SQL to an author: names quoted from the model, **no value in the text**.

###### `region-economics`: a hierarchy and a second map level

Its table reads the kind `region-economy` through the same connector. The hierarchy *Country and region* groups by `regions.COUNTRY_NAME` and `regions.NAME`:

```
{"mq": 1, "model": "region-economics@1", "select": {"fields": ["regions.COUNTRY_NAME"], "measures": ["Population", "GDP (USD bn)", "GDP per head (USD)"]}}
```

The measure *GDP per head (USD)* is a ratio of two sums, worked out after each sum, so a country's figure is its regions' total GDP over their total
population, never an average of per-region ratios.

###### Row rules and masks with two readers

The shipped models carry no row rule. Open **World economics** in **Build › Tables & models**, **Copy as a draft**, and give the copy the table rule
`- { role: regional-analyst, where: "$.REGION_NAME in user.desks" }` and the rule `- { role: analyst, where: "true" }`, and mask `economies.NAME` for
readers without the raw power (`masked: true`). Save, propose and publish it. The same question, by `economies.REGION_NAME`, *Economies*, *GDP (USD bn)*:

**ann** (analyst, raw): every region.

**hana** (regional analyst, **Desk** `Europe & Central Asia`, no raw): one row, her region. She did not filter; the rule did, on the server.

Grouped by `economies.NAME`, hana reads one row `•••` with every economy of her region in it (a masked name is not grouped on), and a filter on it is
refused:

```
403 DRS-9161 'economies.NAME' is masked for you: it cannot be filtered on      (a report's visual says DRS-9021)
```

A model with a second table that no rule restricts is refused at publish until the note says so (`may-see-all`, the safeguard of section 1.2).
Without that note the rule on one table would be joined into every question that reaches it, and a table it cannot reach many-to-one would
be **refused** (`422 DRS-9020`).

###### Change a measure in a copy, and a definition that is wrong

Shipped files are read-only: open one in **Build › Tables & models**, **Copy as a draft**, add a measure such as
`Large economies: { expr: "calc(count(economies), where = economies.GDP_USD_BN > 1000)" }`, save, and ask it by `economies.REGION_NAME`. Your draft is yours until
published. A mistake is answered with its code and the names that exist:

```
drishti.py bi expr validate "sum(economies.gdp_usd_bn)" --model world-economics
INVALID  (del2, aggregate scope, type any)
  error   DRS-9152  at 4-24: no field 'economies.gdp_usd_bn'; did you mean economies.GDP_USD_BN?
```

###### Start a model from the packs

Choose kinds (here `economy`, `labour-market` and `fiscal-position` of the world-economy pack): each is a pack table, **the packs' link graph becomes
relationships, across packs**, and relationships the data suggests are proposed with their match rate. The model starts with the
links the packs declare (an economy's `LABOUR` is a labour-market record, its `FISCAL` a fiscal position); a link the packs do not declare is
proposed only when enough of its values match (`drishti.analytics.query.infer-min-match`).

The pages work at 390 px: the rail scrolls sideways, forms stack, tables scroll inside their frame, targets are 44 px.

##### 1.10 A table of your own, step by step

For what a pack does not give, a table of your own narrows a pack table (`from:` another table, with a filter, a grain, computed columns and
masks) or reads another source: a SQL query in a SQL connector, a Python transform, a model's answer, or a **Drishti SQL** statement over a
model. **Build › Tables & models → + New** walks through it with the server's checks beside each step ([section 11.2](#112-tables-and-virtual-tables)).
The steps of a narrowed table: the rows kept (the editor completing a column), what one row is and which duplicate
wins (never a silent distinct), a computed column, a grouping to one row per region, the server's preview as you, and the save with the masked
columns; then a table whose source is a SQL statement over a model, and its preview.

Check a row filter or a formula before you save it, against a table's implicit model:

```bash
drishti.py bi expr validate "INCOME_NAME != 'High income'" --scope row --model table:pack.world-economy.economy
drishti.py bi expr validate "GDP_USD_BN * 1000" --scope row --model table:pack.world-economy.economy
```

##### 1.11 A run's result as a table snapshot

A finished background run of a model query or SQL statement can be **promoted** ([Live reports and boards, section 3.10](LIVE_REPORTS_AND_BOARDS.md#310-promote-a-run)): its result is frozen as a snapshot and
becomes a draft table (and optionally a draft report on it) you build on.

```yaml
rachana: 3
table: bi.growth_by_region_2026
version: 1.0.0
title: "Growth by region 2026 (snapshot of run r-java-1-01JA…, as of 2026-11-27)"
from: { run: growth-by-region-2026, params: { version: 1, token: 9f3c… } }   # the snapshot, pinned to a version; the token binds it to this table
columns:
  region: { type: string, title: "economies.REGION_NAME", role: dimension }
  growth: { type: decimal, title: "Average growth", role: amount, aggregate: avg }
  income: { type: string, title: "economies.INCOME_NAME", masked: true, role: dimension }   # masked for the promoter: masked always
keys: [region, income]
provenance: { run: "r-java-1-01JA…", computedAs: "wes", asOf: "2026-11-27" }
```

* **The rows are what the promoter could see.** A column masked for them holds the mask and is declared `masked`, so it stays masked for every
  reader; their row rules are baked in. Add `rules:` for readers on top.
* **It is a draft** until reviewed and published; the reviewer sees `provenance` (whose rights computed it).
* **Only this table reads the snapshot** (another gets `DRS-9108`). Promoting again under the same name is version N+1; the newest
  `promote.versions-keep` (5, `config/runs/runs.yaml`) are kept, outside the result store's budget; `promote.enabled: false` turns it off.

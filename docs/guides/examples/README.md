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
# Examples

Nine small, working Sutras, each with a JSON document to run it against and a note on what it shows. Together they use all twenty-two panel kinds, nested pivot groups and tree rows. Each opens in the workbench as a copy (**Create → New → Examples**, or **File → Open** with its two files) and is listed under **Help → Examples**.

Each example is `<name>.sutra.yaml` (the layout), `<name>.json` (a self-contained document, a few dozen rows at most) and `<name>.md` (what it shows, what to look for, which lines to copy). The documents are small teaching documents that use the production attribute names in UPPER_SNAKE (`$.POSITIONS`, `$.BOOK`), as the shipped packs, their Sutras and every other guide do. A Sutra reads field names exactly as the document writes them.

| Example | Shows | Panel kinds |
|---|---|---|
| [all-panels-showcase](#all-panels-showcase) | Every panel kind on one screen | all twenty-two |
| [metric](#metric) | Big-number tiles: a toned figure, its change, unit and caption | `metric` |
| [level-1-2-panels](#level-12-panels) | The kinds of levels 1.1 and 1.2: grid, tree, chart, treemap, bullet, form, live | `grid`, `tree`, `chart`, `treemap`, `bullet`, `form`, `live` |
| [map](#map) | A country on the world map and its own regions | `map`, `kv` |
| [pivot-row-groups](#pivot-with-row-groups) | Nested row groups with subtotals and expand | `pivot` |
| [tree-table](#tree-table) | Rows that hold child rows | `table`, `ladder` |
| [market-charts](#market-charts) | Prices, closes and a volatility surface | `candlestick`, `line`, `surface` |
| [relationships](#relationships) | Group graph, grouping tabs, linked entities | `graph`, `tabs`, `links` |
| [operations-status](#operations-status) | Status, lifecycle, coupon ladder, notes | `status`, `timeline`, `ladder`, `markdown`, `provenance` |

A test (`drishti-console/tests/test_examples.py`; the Java `SutraCliTest` also runs `sutra test` over this folder) checks every example parses, that together they cover all twenty-two kinds, and that they include a nested pivot and a tree table, so the set cannot rot.

Three folders are not Sutra examples: [schemas/](schemas/) holds the JSON Schemas and JSON Lines of [Schema to pack](../BUILD_GUIDE.md#8-the-pack-designer-create--new-pack) (`pack make --schema docs/guides/examples/schemas`), [embed/](embed/) the host page and framework wrappers that embed a Sutra, [lake-push/](lake-push/) the push-inbox sources (Java and Python), and [pack/helpdesk/](pack/helpdesk/) is the help-desk pack of the [Pack developer guide](../BUILD_GUIDE.md). The teaching source plugin of the [Connector developer guide](../DEVELOPER_GUIDE.md#1013-a-worked-example-the-dayfolder-plugin) is a Maven module of its own, [examples/connector](../../../examples/connector/) (built and tested by the testkit contracts, not shipped).

## The examples, one by one

<!-- example: all-panels-showcase -->
## All panels showcase

All twenty-two panel kinds on one screen, reading one self-contained bond trade.

**Panel kinds:** `kv`, `STATUS`, `waterfall`, `line`, `hbar`, `gauge`, `ladder`, `TIMELINE`, `table`, `tabs`, `graph`, `area`, `pivot` (nested `BY` list), `scatter`, `histogram`, `candlestick`, `surface`, `provenance`, `markdown`, `links`.

**Open it:** in the workbench, **Create → New → Examples** and pick `all-panels-showcase`: it opens as a copy (this Sutra, the JSON as samples, this note as notes) and a new scratch design opens on it by default. Or **File → Open** in the workbench with `all-panels-showcase.sutra.yaml` and `all-panels-showcase.json`.

**What to look for:** the number in each panel title is its place in the list; the kind is named after it. The `links` panel resolves ids it finds in the document against the live reference catalogue, so it shows entries only where your packs know them.

**Lines to copy:** each panel is a block of its own. Copy one under `panels:` and change its `rows`, `bind` and field names to your document's.

See [RACHANA_REFERENCE.md](../RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one) for what each kind means and when to use it, and [the reference](../RACHANA_REFERENCE.md) for every option.

<!-- example: metric -->
## Metric

A desk's headline numbers as big-number tiles: one large formatted, toned figure each, with a small change, a unit and a caption.

**Panel kinds:** `metric`, `hbar`.

**Open it:** in the workbench, **Create → New → Examples** and pick `metric`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `metric.sutra.yaml` and `metric.json`.

**What to look for:** the MTM tile shows a signed figure toned by its sign, with the change since yesterday in its own tone beside it; a change can be toned `neg` whichever way it moves; the limit-use tile has a caption built with `${...}`; the last tile is a plain count; the bars below say where the MTM comes from.

**Lines to copy:** `value` (an expression, required), `fmt` and `tone` for the figure, `delta` with `deltaFmt` and `deltaTone` for the change, `unit` and `caption` for the small texts.

<!-- example: level-1-2-panels -->
## Level 1.2 panels

The panel kinds of Rachana language levels 1.1 and 1.2 on one desk screen, each reading the document in `level-1-2-panels.json`;
[all-panels-showcase](#all-panels-showcase) has the other twenty-two.

**Panel kinds:** `grid`, `tree`, `chart`, `treemap`, `bullet`, `form`, `live`.

**Open it:** in the workbench, **Create → New → Examples** and pick `level-1-2-panels`, or **File → Open** with `level-1-2-panels.sutra.yaml` and `level-1-2-panels.json`.

**What to look for:** the grid groups the trades by book and sorts them by notional; the tree adds a value up the nodes; the chart sums
notional by book; the treemap sizes issuers by exposure and colours them by P&L; the bullet shows the net delta inside its two-sided
limit; the form's Set writes the quantity into the screen's `state`; the live panel reads the table its `data:` entry names
(`live-orders`, key `ORDER_ID`) and stays empty until a live table of that name is served.

**Lines to copy:** `rows` with `rowKey`, `group`, `sort` (grid); `node`, `parent`, `label` (tree); `x`, `y`, `agg` (chart); `group`,
`label`, `value`, `color` (treemap); `value`, `lower`, `upper` (bullet); `form:` and `on: { submit }` (form); `data:` and `rows: $.<name>` (live).

<!-- example: map -->
## Map

A country on the map: the world with the country highlighted, and the same country's regions (states, provinces, counties) beside it.

**Panel kinds:** `map`, `kv`.

**Open it:** in the workbench, **Create → New → Examples** and pick `map`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `map.sutra.yaml` and `map.json`.

**What to look for:** the left map draws the world with Australia in the accent colour (`highlight: $.ISO3` takes an ISO alpha-3 or alpha-2 code, or the English name); the right map draws Australia's states and territories (`region: $.ISO3`, ISO 3166-2 codes such as `AU-NSW`); small territories are dots so they can still be clicked. Both are drawn from shapes shipped with the console: nothing is fetched from the internet.

**Lines to copy:** `highlight` and `region` (expressions), and, on a server that holds the entities, `link: { kind: jurisdiction, id: "JUR-{iso3}" }` so a click on a country opens its page, and `shade: { kind: economy, field: $.gdpUsdBn, label: "GDP (USD bn)" }` to colour the countries by a figure.

<a id="pivot-row-groups"></a>

<!-- example: pivot-row-groups -->
## Pivot with row groups

A pivot whose `by` is a list: desks hold books, books hold product families, each level with a subtotal.

**Panel kinds:** `pivot` (three of them: a three-level `by`, a two-level one with `expand: all`, and a flat one with `heat`).

**Open it:** in the workbench, **Create → New → Examples** and pick `pivot-row-groups`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `pivot-row-groups.sutra.yaml` and `pivot-row-groups.json`.

**What to look for:** in the first pivot only the desks show, each with a subtotal and a triangle; click a triangle to open the books, then the families. The second opens every level at once. Heat shading shows on the flat pivot only: nested pivots are not shaded.

**Lines to copy:** `by: [desk, book, family]` for the nesting, `expand: 1` (or `2`, or `all`) for the levels open at first, `across: currency` for the columns.

<!-- example: tree-table -->
## Tree table

Tables and ladders whose rows hold their own children: an organisation of units, each with sub-units, to any depth.

**Panel kinds:** `table` and `ladder`, both with `CHILDREN` and `expand`.

**Open it:** in the workbench, **Create → New → Examples** and pick `tree-table`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `tree-table.sutra.yaml` and `tree-table.json`.

**What to look for:** a triangle beside each unit that has children; it opens in place, indented. The table opens to the second level (`expand: 2`), the ladder opens everything (`expand: all`). The `Total` adds up only rows without children, so nothing counts twice. Type in the filter: parents of the rows found stay.

**Lines to copy:** `children: "@.CHILDREN"` (an expression per row, giving the rows nested under it) and `expand`.

<!-- example: market-charts -->
## Market charts

Market data: daily bars, a line of closes and a volatility surface.

**Panel kinds:** `candlestick`, `line`, `surface`.

**Open it:** in the workbench, **Create → New → Examples** and pick `market-charts`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `market-charts.sutra.yaml` and `market-charts.json`.

**What to look for:** 30 bars with volume under them (scroll inside the chart to zoom); the surface opens as a 3D plot you can rotate (`view: 3d`; leave it out for a heatmap).

**Lines to copy:** `volume: volume` on a candlestick; `y: month` plus `columns:` (one per point across) on a surface.

<!-- example: relationships -->
## Relationships

How entities relate: a group and its agreements as a graph, groupings as tabs, and the entities a document refers to.

**Panel kinds:** `graph`, `tabs`, `links`.

**Open it:** in the workbench, **Create → New → Examples** and pick `relationships`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `relationships.sutra.yaml` and `relationships.json`.

**What to look for:** the group at the top of the graph and the groupings at the bottom; one tab per grouping, each a small `kv`. The `links` panel resolves ids in the document against the live reference catalogue, so it lists entries only where your packs know them.

**Lines to copy:** `NODES`, `EDGES`, `layout: tree` on the graph; `each`, `tabTitle` and `body` on tabs.

<!-- example: operations-status -->
## Operations status

The back office on one screen: where a trade stands and what comes next.

**Panel kinds:** `STATUS`, `TIMELINE`, `ladder`, `markdown`, `provenance`.

**Open it:** in the workbench, **Create → New → Examples** and pick `operations-status`: it opens as a copy (this Sutra, the JSON as samples, this note as notes). Or **File → Open** in the workbench with `operations-status.sutra.yaml` and `operations-status.json`.

**What to look for:** coloured status lights (`tone: status`); the timeline in date order with the pending event in amber; the coupon ladder with the next payment highlighted and a total; the note and provenance in the right-hand column.

**Lines to copy:** `highlight: "#index == $.NEXT_INDEX"` on the ladder, `label` and `detail` on the timeline, `area: right` to put a panel in the side column.

<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.6, the analytic profile

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.14 of its document model, kept in a file of its own so that
each file stays readable. Every convention, section number and code of SPEC.md holds here. It ships in Rachana 1.7.

### 2.14 Level 1.6: the `analytic` profile: a Sutra that reads a semantic model [since 1.6]

Level 1.6 adds one **host profile**, named `analytic` (SPEC 1, 2.1 rule 5): a named set of keys, chart types, control kinds, effects and codes that a
host registers (`Rachana.with(options, Profile.core(), AnalyticProfile.profile())`). It adds; it never changes what Core means.

- **A host without the profile** answers `RCH-2060` with words that name it ("'wells' on a panel belongs to the profile 'analytic' (a Sutra that
  reads a semantic model); this host has not loaded it"), for a Sutra that declares 1.6.
- **A host with the profile, a Sutra below 1.6**: every name of this section is `RCH-2008` with the usual words (2.1 rule 4).
- **Nothing here changes a Sutra of level 1.0 to 1.5**: the same text gives the same compile result, byte for byte.

The profile is for a Sutra whose data is a **model's** (named fields, measures, hierarchies, perspectives), not a table of `data:`. A panel names
what it shows in **wells**; the compiler **lowers** each panel with wells to one model query (2.14.7). A Sutra never writes a query, a SQL text or a
connection, and the model's names are the host's to check.

#### 2.14.1 Document keys [since 1.6]

| Key | Type | Meaning |
|---|---|---|
| `model` | `name`, `name@major`, `table:<name>` | the model every panel reads (a panel's own `model:` overrides it) |
| `links` | list of lists of fields | fields of different models that mean the same thing, so a choice on one reaches the other |
| `perspective` | name | the perspective whose fields and measures the panels may name (the lowered query is `mq: 2`) |
| `measures` | map name to expression, or `{ expr, format?, description? }` | measures this document adds; lowered to the query's `define`. The expression is the model checker's, not Rachana-EL |
| `theme` | `{ use }` or `{ palette, background }` | the colours of the document; a painter reads it |
| `dates` | `{ from, to }` | each a date `2026-01-31` or a relative name `month-end` |
| `as-of` | `per-table`, `aligned`, a date or a relative name | the business date read |
| `selection` | `single` or `crossfilter` | how a mark chosen on a panel reaches the others |
| `filters` | list of filters (2.14.4) | on every panel, first in the order of authority |
| `bookmarks` | list of `{ name, page?, controls?: { id: values }, filters? }` | named states a reader returns to; applied by the effect `apply-bookmark` |
| `tablet` | `{ order, hide, span, wide }` | the tablet display; panel ids; `span` maps an id to 1 to 12 columns |
| `tests` | list of mappings | expected values, run by check and publish (level 1.7 types the items, SPEC 2.15.11) |
| `board`, `statement` | mapping | carried as written and checked by the host (a board's rotation, a statement's paper) |
| `pages` | list (2.14.2) | the pages |

`title` is the Core entity header; a report's title is `page.title` (2.11.2). The governance fields of a report file (`sample`, `endorsement`, `tags`,
`owner`, `audience`) are properties of the workspace item, not of the document. `doc` stays Core's closed block.

#### 2.14.2 `pages:` [since 1.6]

`pages:` is a list of 1 to 30 pages, **exclusive with a top-level `panels:`** (`RCH-2300`). A page is `{ id, title, filters, args, tooltip,
drill-target, layout, interactions, phone, tablet, panels }`:

| Key | Meaning |
|---|---|
| `id` | lower-case kebab, 1 to 64 characters, unique |
| `title` | a template |
| `filters` | the page's filters, after the document's |
| `args` | the page's arguments (2.11.1) |
| `tooltip` | `true`: the page is a tooltip, left out of the tabs and shown over a panel's marks (`tooltip: <page id>` on a panel) |
| `drill-target` | the fields a drill-through carries into this page (empty: the page is no target) |
| `layout` | `grid`, `board` or `statement`, or a mapping; `{ grid: placed }` makes `at:` valid on the page's panels |
| `interactions` | `{ source panel: { target panel: filter \| highlight \| none } }`; the default is `filter`; at level 1.7 and above it is `RCH-2311`: write `interact` on the source panel (LEVEL-1.7.md 2.15.5) |
| `phone`, `tablet` | `{ order, hide, span, wide }` (and `default`, `summary` for the phone) |
| `panels` | the page's panels. Their ids are unique **across the Sutra** |

Every page's panels are panels of the Sutra: a reference such as `drill-to` or `goto-page` names an id.

#### 2.14.3 Panel keys [since 1.6]

| Key | Meaning |
|---|---|
| `wells` | `{ well: name or [names] }`: the fields and measures the panel shows (below) |
| `filters` | the panel's filters, last in the order of authority |
| `sort`, `limit` | **with `wells`**: the query's order (`field`, `{ by, desc }` or a list) and the most rows asked (1 to 100000) |
| `hierarchy` | a hierarchy of the model: the panel drills down along it |
| `drill-to` | `{ page, field? }`: a click opens that page, carrying the field |
| `interacts` | `false`: the panel neither takes nor gives a selection; at level 1.7 and above it is `RCH-2312`: write `interact: none` (LEVEL-1.7.md 2.15.5) |
| `tooltip` | the id of a tooltip page |
| `format` | the display settings of the panel's visual (a mapping; its family's schema is `spec/1/analytic-format/`) |
| `at` | `{ x: 0-11, y, w: 1-12, h }` on the 12-column grid; `x + w` at most 12; valid on a page whose layout is `{ grid: placed }` (`RCH-2305`) |
| `model` | a model for this panel in place of the document's |
| `alt` | the words a screen reader says (every panel) |

**Wells.** A well is `axis, legend, split, rows, columns, details, location, latitude, longitude, key` (fields) or `values, secondary, target, x, y,
size, colour` (measures). Each holds a name (`table.column`, a measure's name) or a list, or `{ param: <control id> }` for a field parameter. At most
12 names a well; a tree's `axis` at most 5, a treemap's 2. A panel with `wells` takes no `rows:` (`RCH-2303`) and needs a model (document or panel).

| Kind | Wells |
|---|---|
| `chart` | `axis, legend, split, values, details`; `secondary` for `type: combo` |
| `line`, `area` | `axis, legend, values` |
| `hbar`, `waterfall` | `axis, values` |
| `scatter` | `details, legend, x, y, size` |
| `histogram` | `values` |
| `treemap` | `axis, legend, values` |
| `tree` | `axis, values, colour` (a sunburst or icicle: `mode:`) |
| `metric`, `gauge`, `bullet` | `values, target` |
| `pivot` | `rows, columns, values` |
| `table`, `grid` | `columns` (fields and measures; the host splits them by the model's kind: `classify` in the lowered query) |
| `map` | `location, latitude, longitude, details, values, legend` |

**Chart types.** `chart` takes four more types: `combo` (a `secondary` well), `funnel`, `box`, `calendar`.

#### 2.14.4 Filters [since 1.6]

`filters:` at document, page and panel level is a list of `{ field, op, values }`. `op` is one of `eq, ne, in, not-in, lt, le, gt, ge, between,
contains, starts-with, has, any-of, all-of, is-null, not-null, top`. `between` takes two values; `is-null` and `not-null` none. `op: top` is
`{ field, op: top, n: 1-1000, by: <measure>, dir: asc | desc }` (default `desc`). `where:` keeps its Core meaning (an expression on a panel); `filters:`
is the one word for the list at every level. `RCH-2302` is a malformed filter.

#### 2.14.5 Controls and effects [since 1.6]

| Name | Meaning |
|---|---|
| control kind `relative-date` | a window of the business calendar the host computes; `windows: [names]`, `default: <window>` |
| control `field` | the model field the choice filters (`table.column`); a list control with a `field` may leave out `options` |
| control `style` | `list`, `dropdown`, `tiles` |
| control `scope` | `page` (the default) or `report` |
| control `sync` | a group name: controls of one group keep one choice |
| control `page` [since 1.7] | the id of the one page the control belongs to: its choice reaches that page's panels only and the control is shown on that page only; without it, the control is on every page, as at 1.6 |
| control `field-parameter` | the model's parameter the choice sets; used in wells as `{ param: <control id> }` |
| effect `goto-page: <page>` | opens a page of this Sutra |
| effect `apply-bookmark: <name>` | applies a bookmark of this Sutra |

The two effects reach the ViewModel as the host effect `analytic.goto-page` or `analytic.apply-bookmark` with the name as its argument (contract
1.5, unchanged). A reference to a page or bookmark the Sutra does not hold is `RCH-2304`. A bad control key is `RCH-2308`, a bad effect `RCH-2309`.

A control's `page` [since 1.7] is a page id (`RCH-2308` when it is not, and when the control has `scope: report`, which reaches every page); a page the Sutra does not
hold is `RCH-2304`; below 1.7 it is `RCH-2008`. A control with a `page` is given as a `ctl.<id>` slot (2.14.7) to the panels of that page only, and the
ViewModel's control carries `page` (contract 1.7, 2.15.4), so a painter shows the control on its page only. A synced group (`sync`) needs no further rule: the host keeps one choice
per group, so the control of the group that sits on a panel's own page carries it.

#### 2.14.6 What stays a host kind

Kinds the profile does not interpret are carried by the host's own kind manifests (2.11.14): the decomposition tree, `python`, `vega-lite`,
`entity-view`, `tile`, the Perspective chart. `board` and `statement` are carried as blocks and checked by the host.
A host kind's panel (2.11.14) also takes the profile's panel keys (`wells`, `filters`, `format`, `at`, `sort`, `limit`, `hierarchy`, `drill-to`,
`interacts`, `tooltip`, `model`): Core reads their shape, and the host checks what the wells name (any well of 2.14.3 may be written). At level 1.7 and
above `interacts` is refused on a host kind's panel too (`RCH-2312`), as on every panel (2.15.5); a host kind's panel joins linked brushing by the rule of 2.15.6.

#### 2.14.7 The lowering to model queries [since 1.6]

A pure step, the same in every runtime (conformance vectors); it runs nothing and never rewrites the Sutra's text. The data plan (`rachana explain
--format json`) gains `queries`, in panel order, one for each panel with `wells`; a Sutra without such a panel has none, and its plan is as before.

```
{ "panel": id, "page": id | null, "entry": id, "rows": "$.<id>",
  "mq": { "mq": 1 | 2, "model", "define"?, "perspective"?,
          "select": { "fields": [...], "measures": [...] },
          "where": [...], "having": [], "time"?, "sort": [...], "limit"?, "drill"?,
          "options": { "layer": "auto", "explain": false, "format": "json" } },
  "slots": [...], "steps": [...], "classify": [...], "order"?: "rank" | "none", "time-rules"? }
```

- `mq` is the model query (`mq: 1`; `2` when a perspective is named). `select.fields` takes the field wells and `select.measures` the measure wells,
  each name once, in the order of the wells in 2.14.3. `define` is the document's `measures`. `time` holds `as-of` and `dates` when they are literal
  dates; a relative name is in `time-rules` for the host to resolve.
- `where` holds the filters **written** at document, page and panel level, in that order of authority. A filter on a measure is moved to `having` by
  the host's model checker (the compiler does not know a name's kind); so is the split of a `classify`'d well.
- `slots` are what a person or a page supplies at run time, which the host fills: `ctl.<id>` (a control with a `field`; `op` `in`, `between`,
  `relative`, `contains` or `eq`, with its `scope` and `sync`; at 1.7 a control with a `page` is given to the panels of that page only), `select.<panel>` (a mark chosen on another panel of the page, `mode` from the page's
  `interactions`, left out for `none`), `arg.<field>` (a drill-through argument), `drill.<panel>` (the drill-down path of a `hierarchy`),
  `@param.<id>` (a field parameter used in a well).
- `steps`: for each `top` filter `{ resolve: first, where: <index in where> }`: the host answers it first, in the context of the other filters (at 1.7:
  those the host moves to `having` included, each applied at the top field's grain), and substitutes an `in` list.
- The panel itself reads `rows: $.<panel id>`, the entry the host fills with the answer. A lowered panel applies no further aggregate to its rows.
- The order of a query that writes no `sort`, and its limit when none is written, are the host's. **Below 1.7:** a date axis in date order, else the
  first measure descending.
- **Order by kind [since 1.7].** The query gains `"order": "rank" | "none"`, and a query that writes no `sort` is ordered by the host as follows: (1) the
  first field is a date: that field ascending (every kind); (2) else `order` is `rank`: the first measure descending; (3) else no order is asked (the host's
  own, stable for one snapshot, never a sort on a masked column). `order` is `none` for the panel kinds `table`, `grid`, `pivot`, `histogram` and `map` and
  for a `chart` of type `box`, `heatmap` or `histogram`: the rows of those are not a ranking, and with a default limit the order decides which rows are
  kept. Every other panel with a measure is `rank` (a host kind's panel included). An author who wants an order writes `sort`. The host never reads the
  panel's kind for this, only the word. A Sutra below 1.7 has no `order` and its plan is byte for byte as before (the host keeps the 1.6 rule for it).

#### 2.14.8 Errors

| Code | Raised for |
|---|---|
| `RCH-2300` | `pages:` and a top-level `panels:` in one Sutra |
| `RCH-2301` | a page: its id, its keys, its shape |
| `RCH-2302` | a filter |
| `RCH-2303` | wells (an unknown well, a well the kind does not take, `rows` with `wells`), a panel with wells and no model, a `hierarchy` without wells |
| `RCH-2304` | a reference to a page, bookmark, control or field parameter the Sutra does not hold |
| `RCH-2305` | `at:` out of the grid, or on a page that is not `{ grid: placed }` |
| `RCH-2306` | `format:` that is not a mapping |
| `RCH-2307` | a document key (`model`, `measures`, `theme`, `dates`, `as-of`, `selection`, `bookmarks`, ...) |
| `RCH-2308` | a control key or control kind of the profile |
| `RCH-2309` | the effects `goto-page` and `apply-bookmark` |
| `RCH-2310` | a phone or tablet tier (`order`, `hide`, `span`, `wide`) |
| `RCH-2311` | a page's `interactions` |
| `RCH-2312` | another panel key (`tooltip`, `interacts`, `alt`, `drill-to`, `sort`, `limit`) |

```yaml
rachana: 1.6
sutra: sales-report
version: 1
model: sales@2
pages:
  - id: overview
    title: Overview
    panels:
      - { id: revenue, kind: chart, type: bar, title: Revenue by region,
          wells: { axis: [sales.region], values: [Revenue] }, sort: { by: Revenue, desc: true }, limit: 10 }
```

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
# Views guide: pages written as Sutras, at language level 1.4

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments). The calls below are `curl` against
> the server: `B` is the server's API root (`https://<server>/api/v1`) and `TOKEN` a personal API token.

A **view** is what Drishti draws for one record or one page: a title, a strip of figures and panels, built by the server from a Sutra and the reader's own data. Since
language level 1.4 a Sutra can say what a whole page says, not only its panels: the arguments the page takes, what it asks of the host's chrome (title, breadcrumb,
banners, tools), groups repeated per element, documents, dialogs and drawers, a button on every row and links to other pages. This guide is how those constructs work in
Drishti and what Drishti answers for each. Writing the constructs is the Rachana guide [Writing whole pages](../products/rachana/v1.5.0-i9d-SNAPSHOT/docs/PAGES_AT_LEVEL_1_4.md);
the Sutra file format, matching and the panel kinds are [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md); generated screens are the [GenUI guide](GENUI_GUIDE.md).

## 1. One way to build a view

Every view, whatever asked for it (the console, `GET $B/views/{kind}/{id}`, a live stream, a click, a form, Studio's preview, a GenUI board), is built by one
pipeline. Drishti fetches the record through the lakes and connectors as the reader, applies the row rules, picks and merges the Sutra, finds the linked entities
and then hands **compile and bind to Rachana's own builder**. Nothing in Drishti re-implements the language, so a construct works the same in Drishti, in a Rachana
host of your own and in the conformance suite. What Drishti adds is only what a host owns: the data, the caches, who may see what, and the words for a refusal.

A Sutra keeps the language level it declares. The packs' own Sutras are written at 1.2 and 1.3 and are read with the rules of their level; a view of an older Sutra
is the view it always was. Write `rachana: 1.4` to use anything in this guide; below it the same words are `DRS-2008` ("'page' needs Rachana 1.4; this Sutra is written for 1.3 (declare rachana: 1.4 or later at its top)").

## 2. A page, end to end

This Sutra is a review page for a government-bond trade. It takes an argument, asks the host for a title, a breadcrumb, a banner and a head tool, declares a drawer, and
shows a table with a second line in a cell, a button on the panel and a button on each row, a card per netting set and a short document. It is saved like any Sutra (as
`trade-review.v1.sutra.yaml` in a pack's `sutras/` folder or in `drishti.rachana.dirs`) and matches a trade whose `PRODUCT_TYPE` is `GOVT_BOND`.

```yaml
rachana: 1.4
sutra: trade-review
version: 1
description: A review page for a government-bond trade, written at level 1.4.
doc:
  summary: "A review page for one government-bond trade: its books, a note and a row action."
  description: "Shows the books the trade sits in with a second line and row actions, a card per netting set, and a short note."
  category: Review
  tags: ["trade", "review", "level 1.4"]
  use-when: "A reviewer reads one bond trade and wants its books and netting sets side by side."
  avoid-when: "The trade's full terms are needed: use the trade's standard page."
  data:
    in-words: "One trade record (kind trade, PRODUCT_TYPE = GOVT_BOND)."
  keywords: ["trade", "review"]
  since: "2.9.11"
match: { kind: trade, where: "$.PRODUCT_TYPE == 'GOVT_BOND'", priority: 5 }
args:
  focus: { type: text, default: books, options: [books, netting], label: Focus, doc: "which block is read first" }
state:
  picked: { type: text }
title:
  pill: "Review"
  id: $.TRADE_ID
strip:
  - { label: Notional, bind: "$.CURRENCY + ' ' + fmt($.NOTIONAL, 'amount0')" }
  - { label: Focus, bind: "args.focus" }
page:
  title: "Review of ${$.TRADE_ID}"
  section: trading.review
  breadcrumb: [ { label: Trades, link: { route: trading.home } }, { label: "${$.TRADE_ID}" } ]
  notices: [ { id: unreviewed, tone: warn, text: "This review is a draft", dismiss: true } ]
  tools: [ { id: reopen, label: Reopen, icon: refresh, do: [ { set: { state: picked, to: "''" } } ] } ]
overlays:
  about-book:
    kind: drawer
    title: "About ${state.picked}"
    panels: [ { id: about-text, kind: prose, text: "Book **${state.picked}** belongs to the ${$.DESK} desk." } ]
panels:
  - id: books
    kind: table
    title: Books
    rows: "$.BOOKS"
    columns:
      - { label: Book, bind: "@.ID", sub: "${@.TRADES} trades" }
      - { label: MTM, bind: "@.MTM", fmt: signed0, tone: sign }
    actions:
      - { id: trade-notes, label: Open notes, icon: info, do: [ { set: { state: picked, to: "$.TRADE_ID" } }, { open: about-book } ] }
    row-actions:
      - { id: about, label: About, icon: info, do: [ { set: { state: picked, to: "@.ID" } }, { open: about-book } ] }
  - id: nets
    kind: group
    each: "$.NETTING_SETS"
    groupTitle: "${@.ID}"
    layout: columns
    panels:
      - { id: net-mtm, kind: metric, label: Net MTM, value: "@.NET_MTM", fmt: signed0, tone: sign }
  - id: note
    kind: prose
    text: "## Reading this page\n\n${count($.BOOKS)} ${plural(count($.BOOKS), 'book')} hold the trade. Open the notes from the Books panel."
```

Check it before it goes anywhere (the pack folder is the one that holds the Sutra; `ok` per file, a problem as `<file>:<line> <code> <message>`):

```bash
python3 tools/drishti.py sutra lint path/to/pack
```

Try it without saving: Sutra Studio renders an unsaved Sutra against a real record or against pasted JSON, and takes the same address parameters as a real view
([section 3](#3-what-a-request-asks-of-a-page)):

```bash
jq -n --rawfile y trade-review.sutra.yaml --slurpfile d docs/guides/examples/all-panels-showcase.json \
  '{yaml: $y, kind: "trade", id: "DEMO-BOND-1", document: $d[0]}' \
  | curl -s -X POST "$B/studio/preview?args.focus=netting" -H 'Content-Type: application/json' -d @- | jq -c '{args, page: .page.title, overlays: [.overlays[].id]}'
```

You should see `{"args":[{"id":"focus","value":"netting","given":true,"reads":["strip"]}],"page":"Review of DEMO-BOND-1","overlays":["about-book"]}`. In the console the
same Sutra opens in the Build workbench ([BUILD_GUIDE.md](BUILD_GUIDE.md#25-the-build-workbench)); the page below is that preview.

![The review page: the table with a second line in each Book cell, a card per netting set, and the document](img/views/v01-review-page.jpg)

Pressing **Open notes** (a panel action) writes the trade's id into state and opens the drawer, which reads that state; a row action does the same for the row's own book. A page that has
an overlay is bound again with `overlay=about-book` to fill the drawer ([section 3](#3-what-a-request-asks-of-a-page)).

## 3. What a request asks of a page

A page is built for one request. The request may carry, in its address, what the page needs; the reader's rights come with it and are never in the address.

| Parameter | Means | Read by |
|---|---|---|
| `args.<id>=<text>` | the value of page argument `<id>` (a list's items joined by commas) | every route that builds a view: `GET $B/views/{kind}/{id}`, the stream, events, forms, Studio's preview |
| `chrome=full\|bare\|embed\|print` | the chrome mode wanted; the request decides, whatever the Sutra asked for in `page.chrome`, and the view says which mode was built | the same routes |
| `overlay=<id>` | bind the panels of this overlay (an overlay's panels come without data until it is asked for) | the same routes |
| `sutra=<name>` | draw the view with another Sutra of the record's kind | as before |

A `chrome` that is none of the four modes, or an `overlay` that is not an id, is `400 DRS-5001` with the words ("chrome is one of full, bare, embed, print, not 'weird'"),
never a silent default. An argument whose value does not fit its type, bounds or `options` counts as not given.

**Arguments and `needs-args`.** An argument is read as `args.<id>`. Not given, the `default` stands; with no default the value is empty. A `required` argument that is not given
means the page is not built: no table is read, `panels` is empty, and the view carries the whole-page state `needs-args` with the argument's `missing` words:

```bash
curl -s -X POST "$B/studio/preview" -H 'Content-Type: application/json' -d @required.json | jq -c '.pageState'
```

```json
{"is":"needs-args","tone":"warn","text":"Choose what to read first"}
```

![A page that needs an argument: one banner, "Choose what to read first", in place of the body](img/views/v02-needs-args.jpg)

## 4. What Drishti decides, and what a Sutra only asks

The chrome of a page (top bar, menus, rail, section tabs, footer, account) is Drishti's: the console builds it per reader and draws it. A Sutra never describes
chrome; with `page:` it **asks**.

| A Sutra writes | Drishti's answer |
|---|---|
| `page.title`, `breadcrumb`, `section`, `notices`, `tools` | the view carries `page` with every text rendered and every action as a panel's; the console's shell reads it (the title, the breadcrumb, which navigation entry is current, banners, head tools). A painter with no shell, an embedded view, a stream and a generated answer ignore `page` and lose nothing of the body |
| `page.chrome`, or `?chrome=` | the request wins; `embed` and `print` are what the console and the embed routes ask for |
| a route link (`link: { route: trading.home }`) | the console's route table builds the address; a route it cannot build is dropped and its words stay |
| `requires: admin.purge` on an action | answered when the view is built, from the reader's roles: held, the action is written as it was; granted to some role but not to this reader, the action is written **disabled** with the words "Needs the permission admin.purge: ask an administrator for a role with it (Admin -> Roles)" and a press runs nothing; granted to no role at all, the action is left out. A request that presses a disabled or left-out action is refused whatever the painter drew |
| `brand.name` | the installation's product name, from `drishti.branding.product` only (empty when none); one Sutra serves every brand |
| `image` with a handle | shown only when a resolver of the installation knows the handle and the reader may see it; otherwise the panel is empty and its `alt` text is shown |
| a record's `ref` column | a link to the record, through the link map of [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtilinks--entity-links-where-a-record-opens) |

**Forms.** A form panel is sent with `POST $B/views/{kind}/{id}/panels/{panel}/form` (body `{trigger, values}`). The server checks the form and runs its effects as the reader and answers
one shape: `{outcome: sent|refused|cancelled, problems?, effects?, notice?, go?}`, where `notice` is Drishti's words ("Sent.", "Not sent: put right what the form says at its fields.",
"Cancelled: nothing was sent.") and `go` is the page to open next when a `host` effect named a route. A password field's value is never written into a view, and a file is
handed to the host, which keeps it and gives back a handle; neither the Sutra nor the page ever holds a sign-in or a token.

**History.** A view of an earlier business day is built with the point read: the view is marked `historical`, and a painter then offers no action, form or live subscription.

## 5. A module's own panel kind

A module that brings a tool surface of its own (a report viewer, a designer, a pivot workbench) declares it in `META-INF/drishti/host-kinds.yaml` inside the module: a kind
named `<module>.<name>` with its options, the events it fires and a text alternative. The server registers it when the module starts and removes it when the module stops. The kernel's own
three are always there:

| Kind | Options | Event |
|---|---|---|
| `bi.report` | `report` (required), `page` | `visual-click` |
| `bi.designer` | `report`, `dataset` | `report-saved` |
| `pivot.workbench` | `table` (required), `rows`, `col-fields`, `measures` | `pivot-cell-click` |

A Sutra places one by writing the dotted name as the panel's `kind`, with the options as keys, an `alt`, and `on:` for its events; a kind nobody declared is a load problem that lists the
kinds there are. The panel is a host panel in the view, drawn by the console's component for that kind. A generated Sutra may never place one (`RGK-134`).

## 6. Checking, errors and what changes for the packs

| You see | Meaning and fix |
|---|---|
| `DRS-2008` "needs Rachana 1.4" | the Sutra declares a lower level; write `rachana: 1.4` |
| `DRS-2130` | `page`, `args` or `overlays` in a fragment, a block or a library file: a page is asked for by a screen only |
| `DRS-2131`, `DRS-2132`, `DRS-2133` | an argument declaration that cannot stand; `open` or `close` of an overlay the Sutra does not hold; groups more than four deep |
| `DRS-2135`, `DRS-2136`, `DRS-2137`, `DRS-2138` | an icon name outside the set or an address as an image source; a link of the wrong shape; `row-actions` on a kind that takes none; `sub` on a column that takes none |
| `DRS-2021` | a panel kind that neither Rachana nor a module declared; the message lists the kinds the server has |
| `400 DRS-5001` | a `chrome` or `overlay` the request cannot mean |

The packs' Sutras need no change: a Sutra of 1.2 or 1.3 compiles to the same view, and the one meaning that moves at 1.4 (`brand.name` as a path) applies to Sutras of 1.4 only.
The only differences a reader of an older Sutra can see come from what Rachana's builder always did and the earlier pipeline did not: a masked value says why, a panel can carry a
notice, and a view of an earlier day says it is historical.

## 7. Where each part is documented

| For | Read |
|---|---|
| writing the constructs (every key, with examples) | the Rachana guide [Writing whole pages](../products/rachana/v1.5.0-i9d-SNAPSHOT/docs/PAGES_AT_LEVEL_1_4.md) and its specification [LEVEL-1.4](../products/rachana/v1.5.0-i9d-SNAPSHOT/spec/1/LEVEL-1.4.md) |
| the Sutra file, matching, panel kinds, libraries | [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md) |
| the routes and the ViewModel | [API_REFERENCE.md section 2.2](API_REFERENCE.md#22-views) and [VIEWMODEL.md](../architecture/VIEWMODEL.md) |
| how the painter draws a page, the shell and the table tools | the Drishti Elements guide [VIEWS.md](../products/elements/v3.6.0-dev/docs/VIEWS.md) |
| generated screens and what a model may write | [GENUI_GUIDE.md section 10](GENUI_GUIDE.md#10-links-and-what-a-generated-screen-may-contain) |

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Writing whole pages: language level 1.4

Level 1.4 lets a Sutra say what a whole page says, not only its panels: the arguments the page takes, what it asks of the host's
chrome, nested and repeated groups, documents, dialogs, pictures, links to other pages, a button on every row, and the forms a page
sends. This guide shows each construct as a Sutra you can paste and check. The normative text of every rule, every error code and every
compile result is [LEVEL-1.4.md](../spec/1/LEVEL-1.4.md); the sections named below (2.11.x) are its sections.

Every example that begins with `rachana: 1.4` is a whole Sutra. Save it as `<name>.sutra.yaml` and check it:

```text
node js/packages/rachana-cli/bin/rachana.js lint <name>.sutra.yaml
```

A clean file prints `1 file(s), 0 failing problem(s)`. A problem prints `<file>:<line> <code> <message>`; the code is explained in
[SPEC.md section 6](../spec/1/SPEC.md). `rachana lint` reads each Sutra at the level it declares.

## 1. Declare the level

Write `rachana: 1.4` at the top. Every name in this guide needs it: below 1.4 the same name is `RCH-2008` ("'page' needs Rachana 1.4;
this Sutra is written for 1.3"). A Sutra of level 1.0 to 1.3 compiles to the same ViewModel it always did, byte for byte; nothing is
rewritten to a later level.

**The split every construct keeps.** The chrome of a page (top bar, menus, rail, footer, account) belongs to the host. A Sutra never
describes chrome; with `page:` it only asks. The server computes, the painter draws, the host owns navigation and addresses.

## 2. Arguments: `args:` (2.11.1)

A page takes up to 16 arguments, given by the request. Declare each with a `type` (`text`, `integer`, `number`, `boolean`, `date`,
`list`) and read it as `args.<id>`.

```yaml
rachana: 1.4
sutra: order-search
version: 1
title: { id: "'Orders'" }
args:
  q:    { type: text, doc: "the words searched" }
  kind: { type: text, required: true, options: [buy, sell], label: Side, missing: "Choose a side to list its orders" }
  page: { type: integer, default: 1, min: 1 }
data:
  orders: { table: orders, where: "@.side == args.kind" }
panels:
  - { id: found, kind: table, rows: "$.orders[?contains(@.name, args.q ?? '')]", columns: [ { label: Order, bind: "@.name" } ] }
```

- A value that does not fit its type, `min`, `max` or `options` counts as not given.
- Not given: the `default` stands, or the value is empty.
- A `required` argument (never together with `default`) that is not given means the page is not built. No table is read, there are no
  panels, and the view carries the page state `needs-args` with the `missing` words (section 7).
- A Sutra never sets an argument. A page changes its own arguments only through a link (section 9).
- A field of your data named `args` is read as `$.args` or `@.args`.

## 3. What the page asks of its chrome: `page:` (2.11.2)

`page:` asks the host for a title, a breadcrumb, the current navigation entry, banners and head tools. The host decides what it draws.

```yaml
rachana: 1.4
sutra: users
version: 1
title: { id: "'Users'" }
state: { picked: { type: text } }
data:
  users: { table: users }
  site: { table: site, as: record }
overlays:
  new-user: { kind: dialog, title: New user, panels: [ { id: new-note, kind: prose, text: "Fill in the form on the next page." } ] }
page:
  title: "Users - ${count($.users)}"
  section: admin.users
  breadcrumb: [ { label: Admin, link: { route: admin.home } }, { label: Users } ]
  notices: [ { id: default-password, tone: warn, text: "The default password is still set", when: "$.site.defaultPassword" } ]
  tools:
    - { id: new, label: New user, icon: plus, requires: admin.users.write, do: [ { open: new-user } ] }
    - { id: export, label: Export, icon: download, menu: [ { label: CSV, do: [ { host: export.csv } ] } ] }
panels:
  - { id: list, kind: table, rows: "$.users", columns: [ { label: User, bind: "@.name" } ] }
```

| Key | What it asks |
|---|---|
| `title` | the page's name in the chrome and the browser (default: the Sutra's `title`) |
| `breadcrumb` | up to 8 entries, outermost first; the last is the page itself |
| `section` | which navigation entry is current, a dotted name the host owns (`admin.users`) |
| `notices` | up to 8 banners; `tone` is `muted`, `ok`, `warn`, `bad` or `accent`; `dismiss: true` lets the reader close one |
| `tools` | up to 12 head tools, each an action or a menu of actions (no menu inside a menu) |
| `chrome` | `full` (default), `bare`, `embed` or `print` |

**The request decides the chrome.** A Sutra asks for a mode; a host that opens the view embedded or for print builds that mode
whatever the Sutra asked, and the view says which it built. `bare` is the page alone under the host's theme, `embed` is `bare` inside
another application with links handed to that application, `print` is `bare` laid out for paper with no controls, actions or overlays
and folded panels open. A painter with no shell, an embedded view and a generated answer ignore `page:` and lose nothing of the body.
`page:` is written by a screen only, never in a fragment, a block or a library file (`RCH-2130`).

## 4. Nesting and repetition: `group` and `each` (2.11.3)

A `group` holds panels. Without `each` it is one group. With `each` it is written once and bound once per element, in the list's order:
`@` is the element, `#index` its place in the data, `^` what it is in.

```yaml
rachana: 1.4
sutra: desk-pnl
version: 1
title: { id: "'Desks'" }
data:
  desks: { table: desks }
panels:
  - id: by-desk
    kind: group
    each: "$.desks"
    groupTitle: "${@.name}"
    layout: grid
    limit: 20
    panels:
      - { id: desk-pnl, kind: metric, span: 4, label: P&L, value: "@.pnl", fmt: signed0, tone: sign }
      - { id: desk-books, kind: table, span: 8, rows: "@.books", columns: [ { label: Book, bind: "@.code" } ] }
```

- `layout` is `stack` (default), `columns` or `grid` (the inner panels' `span` over 12 columns). `limit` is 1 to 200 (default 50);
  `more` counts the elements left out.
- Groups nest four deep. A group may hold `tabs`; it is not written inside a tab.
- The id of an inner panel is `<id>/<n>`, `n` the element's index in the data (`desk-pnl/2`). An outermost group makes at most 500 panels.
- Inside a group a panel takes no `requires`, `refresh`, `load`, `select`, `form`, `key`, `area`, `order`, `section`, `collapsible`,
  `phone` or wiring, and is not `live`; inside `each` also no `on:`, `actions` or `row-actions` (`RCH-2023`).

## 5. Documents: `prose` (2.11.4)

`prose` takes Markdown in `text` and draws headings, paragraphs, emphasis, code, quotes, lists, tables and links. The server parses it
into blocks; **no HTML travels**. Raw HTML in the text you write is `RCH-2134`; HTML that arrives from data is carried as plain
characters.

```yaml
rachana: 1.4
sutra: help-loading
version: 1
title: { id: "'Loading a file'" }
panels:
  - { id: help, kind: prose, toc: true, level: 2,
      text: "# Loading a file\n\nDrop the file on **Load**. See [the formats](route:help.article?name=formats#jsonl).\n\n| Format | Read |\n|---|---|\n| JSONL | yes |" }
```

A link address is `http:`, `https:`, `mailto:`, an anchor of the same document (`#heading`) or a route (`route:<name>?<arg>=<value>`);
any other scheme drops the link and keeps its words. An image source is a handle (section 8), never an address. `toc: true` adds a
contents list; `level` is the heading level a `#` is drawn at.

## 6. Dialogs and drawers: `overlays:` (2.11.5)

Declare up to 12 overlays; open and close them with the effects `open: <overlay>` and `close: <overlay>`. An overlay takes no
arguments: write state first, then open it.

```yaml
rachana: 1.4
sutra: item-list
version: 1
title: { id: "'Items'" }
state: { picked: { type: text } }
data:
  items: { table: items }
overlays:
  about: { kind: drawer, side: right, size: m, title: "About ${state.picked}", panels: [ { id: about-text, kind: prose, text: "Details of the item you picked." } ] }
panels:
  - { id: list, kind: table, rows: "$.items", columns: [ { label: Item, bind: "@.name" } ],
      on: { row-click: [ { set: { state: picked, to: "@.name" } }, { open: about } ] } }
```

`kind` is `dialog` or `drawer`; `size` is `s`, `m` (default) or `l`; `dismiss` (default `true`) lets Escape and a click outside close
it; `on: { open, close }` are effect lists. At most two are open, the second over the first. A form inside an overlay closes it with
`close` in its `submit` or `cancel` list. An overlay's panels are written without data and filled by a request that names the overlay.
`open` or `close` of an overlay the Sutra does not hold is `RCH-2132`.

## 7. Whole-page states: `alert` and `core/page-state` (2.11.6)

A page that cannot show its content is one `alert` across the page. `is` is one of `not-found`, `denied`, `unavailable`, `needs-data`,
`needs-args`, `not-yet`, `soon`, `error`, `info`; the compiler writes the tone, so no painter chooses one. The core library's
`core/page-state@1` is that panel.

```yaml
rachana: 1.4
sutra: share-denied
version: 1
libraries: [core@1]
title: { id: "'Share'" }
panels:
  - use: core/page-state@1
    with: { is: denied, heading: "'You cannot open this share'", text: "'The owner has not shared it with you.'", code: "'DRS-4031'",
            links: [ { label: Home, link: { route: home } } ] }
```

`heading`, `text` and `hint` are templates; `code` is the host's own code, shown as written; `links` takes up to four `{label, link}`
entries. A fragment use can also pass `actions` (buttons drawn beside the links).

## 8. Icons and images (2.11.7)

`icon: <name>` is accepted on a panel, an action, a head tool, a breadcrumb entry, a notice, an `alert` and a tab (`tabIcon`). A name is
one of the closed set in [icons.yaml](../spec/1/icons.yaml) (semantic names such as `limit`, `breach`, `counterparty`, `gene`); the set
only grows. An icon never stands alone: whatever carries one keeps its `label`. An icon may also be a template, `icon: "${@.icon}"`;
words that are not an icon name give no icon.

The kind `image` takes a **handle**, never an address: `src` is an expression giving a text that the host's resolver turns into a
picture the reader may see. `alt` is required (`alt: ''` with `decorative: true` for a picture that says nothing).

```yaml
rachana: 1.4
sutra: issuer-card
version: 1
title: { id: "'Issuer'" }
data:
  issuer: { table: issuer, as: record }
panels:
  - { id: logo, kind: image, src: "$.issuer.logoHandle", alt: "Logo of ${$.issuer.name}", caption: "${$.issuer.name}", fit: contain, icon: building }
```

`fit` is `contain` (default), `cover` or `none`. A handle the resolver does not know, or the reader may not see, leaves the panel
empty and the painter shows `alt`. A name outside the icon set or an address written as `src` is `RCH-2135`.

## 9. Route links (2.11.8)

A link names a page of the host by its **route**, a dotted name. The host owns the route table and builds the address, so a Sutra
never writes one.

```yaml
rachana: 1.4
sutra: guide-index
version: 1
title: { id: "'Guides'" }
args:
  page: { type: integer, default: 1, min: 1 }
data:
  guides: { table: guides }
panels:
  - id: guides
    kind: table
    rows: "$.guides"
    columns:
      - { label: Guide, bind: "@.title", link: { route: help.page, args: { id: "@.id" }, anchor: "measure-${@.id}" }, sub: "${@.summary}" }
      - { label: Next, bind: "'Next page'", link: { args: { page: "args.page + 1" } } }
```

- `link: { route, args?, target?, anchor? }`. `target` is `same` or `new`. `args` are expressions; `anchor` is a template naming a place
  in the page (letters, digits, `- _ . :`), written with or without `#`.
- `link: { args: { ... } }` without `route` is this page with those arguments changed (a pager).
- In a column of a `table` or `ladder` the link is a route link where it was `true` (the entity link). A column has one link. A `kv`,
  `grid` or `live` column takes none (`RCH-2138`).
- A link of the wrong shape is `RCH-2136`. A route the host cannot build is dropped and its words stay.

## 10. A button on every row, and a second line in a cell (2.11.10, 2.11.11)

`row-actions:` (up to 6) on a `table` or `ladder` is read once per row: `label` and `confirm` are templates over the row, `when` is an
expression over the row (a false `when` leaves the action out for that row), and `do` is an effect list. A row action takes no `bulk`
and no `menu`. A column's `sub` is a quieter second line under the cell's text.

```yaml
rachana: 1.4
sutra: user-admin
version: 1
title: { id: "'Users'" }
state: { picked: { type: text } }
data:
  users: { table: users }
panels:
  - id: users
    kind: table
    rows: "$.users"
    columns: [ { label: User, bind: "@.name", sub: "${@.email}" }, { label: Status, bind: "@.status", tone: status } ]
    row-actions:
      - { id: edit, label: Edit, icon: pencil, do: [ { set: { state: picked, to: "@.id" } } ] }
      - { id: disable, label: Disable, tone: bad, confirm: "Disable ${@.name}?", when: "@.status == 'active'",
          requires: admin.users.write, do: [ { host: users.disable, with: { id: "@.id" } } ] }
```

`row-actions` on another kind, more than 6, or `bulk` or `menu` in one is `RCH-2137`; `sub` on a `grid`, `live` or `kv` column is
`RCH-2138`. A masked value read in `sub` prints as `•••`.

## 11. Counting and joining words (2.11.12, 2.11.19)

| Function | Gives | Example |
|---|---|---|
| `plural(n, one, other?)` | the word that goes with a count; the template places the number | `"${count($.orders)} ${plural(count($.orders), 'order')}"` gives `3 orders` |
| `string(v)` | a value as the text it prints; empty stays empty | `string(2)` gives `2` |
| `join(list, sep?)` | a list as text, skipping empty elements; `", "` by default | `join(['a', null, 'c'], ' / ')` gives `a / c` |
| `string_agg(list, field?, sep, distinct?)` | the values of a list's rows joined by `sep` | `string_agg($.orders, 'desk', ', ', true)` |

```yaml
rachana: 1.4
sutra: order-count
version: 1
title: { id: "'Orders'" }
data:
  orders: { table: orders }
panels:
  - { id: n, kind: metric, label: Open, value: "concat(count($.orders), ' ', plural(count($.orders), 'order'))" }
  - { id: desks, kind: metric, label: Desks, value: "string_agg($.orders, 'desk', ', ', true)" }
```

A list or object given to `string` or `join` as an element is `RCH-2102`.

## 12. Forms and the form answer (2.11.13)

Level 1.4 adds six field types to a form: `password`, `checklist`, `radio`, `file`, `code` and `hidden`.

```yaml
rachana: 1.4
sutra: account
version: 1
title: { id: "'Account'" }
data:
  me: { table: me, as: record }
panels:
  - id: account
    kind: form
    form:
      fields:
        - { id: user, label: User, type: hidden }
        - { id: password, label: New password, type: password, required: true, max-length: 128 }
        - { id: notify, label: Tell me by, type: checklist, options: [mail, chat, phone], min: 1 }
        - { id: theme, label: Theme, type: radio, options: [light, dark] }
        - { id: avatar, label: Picture, type: file, accept: [image/png, .jpg] }
        - { id: query, label: Query, type: code, language: sql }
    initial: { user: "$.me.id" }
    on:
      submit: [ { host: account.save, with: { user: event.user, password: event.password, theme: event.theme } } ]
```

| Type | Value | Notes |
|---|---|---|
| `password` | text, never written into a view | no `default` or `initial`; only a `host` effect may read it |
| `checklist` | the chosen options, in the options' order | `options` required; `min` and `max` count the choices |
| `radio` | one option | `options` required |
| `file` | the host's handle for the file, never the file | `accept`: up to 16 media types or `.ext` endings |
| `code` | text, up to 100,000 characters | `language` only colours the editor |
| `hidden` | the value given by `default` or `initial` | the server's: a sent value is replaced by the bound one |

**One answer shape.** Every form the host sends gets back a `FormAnswer`: `outcome` (`sent`, `refused` or `cancelled`), `problems`
(each with an optional `field`, a `message` and a `severity` of `error` or `warn`), the `effects` run, a `notice` with the host's own
words ("Saved") and an optional `go`, a route link to open next. Core writes `outcome`, `problems` and `effects`; the host adds `notice`
and `go`. The host posts the values with its own sign-in and tokens; neither the Sutra nor the painter ever holds one. A `set` or a
`notify` that reads a password is `RCH-2058`.

## 13. A module's own panel kind: host kinds (2.11.14)

A host kind is a panel kind a module of the host brings: a pivot workbench, a report viewer, a designer. The module hands the host a
**kind manifest**; a Sutra places the kind by writing its dotted name as `kind`.

```text
kind: bi.report
label: BI report
options:
  report: { type: text, required: true, doc: "the report's id" }
  page:   { type: expression }
  mode:   { type: text, values: [view, present] }
events: [ page-change ]
alt: "A BI report"
```

```text
- { id: q3, kind: bi.report, report: q3-sales, page: "args.page", alt: "The Q3 sales report",
    on: { page-change: [ { set: { state: shown, to: event.page } } ] } }
```

Option types are `text`, `integer`, `number`, `boolean`, `list`, `expression` (evaluated over the screen) and `template`. The panel
compiles to kind `host` with the kind's name, its evaluated options and its text alternative; a painter that has the component draws
it, and one that has not draws the `alt` words. A host kind is a panel of the screen, not inside a tab or a group with `each`. A kind
the host did not declare is `RCH-2021`; the examples above need a host that registered the manifest, so they are not checked by `lint`
alone.

## 14. `requires` answered with a reason (2.11.15)

An action that names a permission with `requires` is answered by the host when the view is built. If the reader holds it, the action
is written as it was. If the reader does not and the host gives words, the action is written **disabled** with those words (the
painter shows them; a press runs nothing). If the host gives no words, the action is left out. A request that presses a disabled or
left-out action is refused whatever the painter drew. The words are the host's, never Core's.

## 15. The host's name: `brand.name` (2.11.16)

`brand.name` is the name the host is branded with, from its configuration, and empty when it gives none. It lets a page say
"Welcome to `${brand.name}`" without writing a product name, so one Sutra serves every brand. A data field `brand` holding a `name` is
read as `$.brand.name`.

## 16. Links from data: columns the data host marks (2.11.20)

A data host says, in its table schema, which kind of record a column names: `ref: { kind, id? }`, with `id` naming the sibling column
that holds the id when this column is the label (`CPTY_NAME` with `id: CPTY`). You write nothing: a cell of such a column in a Sutra of
level 1.4 becomes a link value, with its id taken from the cell or from the column `ref.id` names.

```yaml
rachana: 1.4
sutra: counterparty-exposure
version: 1
title: { id: "'Exposure'" }
data:
  exposure: { table: exposure }
panels:
  - { id: top, kind: table, rows: "sort($.exposure, @.EXPOSURE)", columns: [ { label: Counterparty, bind: "@.CPTY_NAME" }, { label: Exposure, bind: "@.EXPOSURE", fmt: amount0 } ] }
```

- The reference travels with the value through `@.col`, `map`, `sort`, `take`, `first`, `let`, `if`, `??`, a `[?...]` filter and a
  fragment's column renames. A value you compute (a comparison, arithmetic, `concat`, a format) is text or a number and nothing else.
- The kind belongs to the data host. A Sutra, a fragment and a model never write a kind or an address.
- **The link map.** A host that can say where a record opens publishes one document, `GET {base}/links`, naming a template per kind
  (`{base}/v/trade/{id}`). A reader builds every address from that document and from nothing else; a kind missing from the map has no
  address and stays text. The map is per reader: a kind the caller may not open is absent, and its `ref` is left off too. The format
  is [PROTOCOL.md section 4.1](../spec/1/PROTOCOL.md).
- Below level 1.4 a `ref` is read and ignored, so every view of an older Sutra is unchanged.

## 17. Mixing levels (2.11.17)

- A Sutra of 1.4 uses fragments of any level up to its own. A fragment keeps the meaning it had at its own level (a `timeline` keeps the
  order of its level); the one exception is a field path written `brand.name`, which 1.4 reads as the host's brand.
- A fragment of a later level than the Sutra is `RCH-2008`. A Sutra of 1.2 or 1.3 uses fragments of its own level only.
- A link drawn from a `ref` follows the Sutra's level, not the fragment's.
- A timeline of 1.4 keeps the producer's order, keeps the last 500 events and says "N earlier events not shown"; sort in the Sutra when
  you want dates in order (`rows: "sort($.events, @.date)"`). Table search is on unless you write `search: false`.

## 18. Writing fragments at level 1.4 (2.11.17, 2.11.18)

A typed fragment of level 1.4 may declare parameters of type `actions` (a list of up to 8 actions) or `links` (up to 8
`{label, link}`), placed whole where `%{name}` is written (`actions: "%{acts}"`, `links: "%{links}"`), and checked as that key is.

- An optional parameter the use leaves out leaves out its key, instead of writing null.
- `arg.max-af` names the parameter `max-af`; a column whose name has a hyphen is written `@['variant-id']`.
- An `enum` parameter is also a value: `arg.rows[?@.kind == arg.pick]`.
- A fragment used twice on a screen without `as:` is named `<fragment>-<k>` from its second use.
- A column's `label`, a status field's `label`, a metric's `label` and every `tone` may be a template:
  `tone: "${if(@.gap < 0, 'bad', 'ok')}"`.
- Every `fmt:` is checked against the formats the host knows; an unknown one is `RCH-2020` with the nearest name.

**Discovery keys of a fragment's `doc:` block**, read by the GenUI kit's search ([FRAGMENT_LIBRARIES.md](FRAGMENT_LIBRARIES.md)):

| Key | Holds |
|---|---|
| `questions` | one to eight questions, four words or more each, that the fragment answers; the strongest search signal |
| `combines-with` | a list of `{fragment: library/name, how: words}`; partners (`see-also` names alternatives) |
| `status` | `draft`, `stable` (default) or `deprecated`; `replaced-by` names the successor and goes with `deprecated` only. A draft or deprecated fragment is left out of search but still compiles |
| `kind` | `fragment` (default) or `recipe`, a page template whose slots are filled by other fragments |

A library's `vocabulary.yaml` holds `terms: {term: {synonyms, abbreviations, columns, doc}}`, the words of its domain written once.

## 19. What a generated Sutra may write (2.12)

A Sutra a model wrote and a host accepts through the GenUI kit describes a body, never a page. It may use `args`, `group`, `prose`,
`alert`, `core/page-state`, icons, `row-actions`, `sub`, route links, `plural()`, `string()`, `join()`, `string_agg()`, form fields,
`requires` and `brand.name`; `image` and route links only with handles and routes the host offered. It may not write:

| Refused | Code |
|---|---|
| a `page:` block | `RGK-131` |
| a chrome mode | `RGK-132` |
| `overlays:`, or the effects `open` and `close` | `RGK-133` |
| a host kind | `RGK-134` |
| a link written as an address, or built from a column | `RGK-135` |

## 20. Checking your work

`rachana lint` reports every problem of a file at once. To see the compiled page, preview it against data:

```text
node js/packages/rachana-cli/bin/rachana.js preview <name>.sutra.yaml --data <folder-of-tables>
```

The commands and the rest of the CLI are in [IN_YOUR_APP.md](IN_YOUR_APP.md#command-line-and-sdks); the language in [WRITING_SUTRAS.md](WRITING_SUTRAS.md);
every panel kind in [PANEL_KINDS.md](PANEL_KINDS.md).

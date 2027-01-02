<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.4

**Normative.** This file is part of [the Rachana specification](SPEC.md): sections 2.11 and 2.12 of its document model, kept in a
file of their own so that each file stays readable. Every convention, section number and code of SPEC.md holds here; a reference
such as "2.8 item 6" or "Translation 3.18" names a section of SPEC.md, and "2.11.x" a section of this file. What each construct
writes is ViewModel contract 1.5 ([SPEC.md, Contract 1.5](SPEC.md#contract-15)).

### 2.11 Level 1.4: pages, arguments, nesting, documents, overlays, pictures

Level 1.4 lets a Sutra say everything a whole page says, not only its panels. Every name of this section has `since: 1.4`: in a Sutra
that declares a lower level it is `RCH-2008` with the usual words ("'page' needs Rachana 1.4; this Sutra is written for 1.3 (declare
rachana: 1.4 or later at its top)", 2.1 rule 4), and at a host below 1.4 it is not offered. **Nothing here changes a Sutra of level
1.0 to 1.3**: the same text gives the same ViewModel, byte for byte (7.2 rule 2). What each construct writes is ViewModel contract 1.5
([Contract 1.5](SPEC.md#contract-15)). The codes `RCH-2130`..`2138` are new (6.2), `2139` reserved; every other code named here keeps its meaning.

**The split that every item keeps.** A page's chrome (top bar, menus, rail, section tabs, footer, account) is the **host's**: the host
builds it per reader and its shell draws it. A Sutra never describes chrome; with `page:` it only **asks**. The server computes and
decides, the painter draws, the host owns navigation and addresses.

#### 2.11.1 `args:` (page arguments) [since 1.4]

**Grammar.** A top-level mapping id → `{type, default?, required?, options?, min?, max?, label?, missing?, doc?}`, at most 16. An id is
written as a state id is (2.8 item 1). `type` is `text`, `integer`, `number`, `boolean`, `date` or `list` (a list of text). `default`
is a literal of the type; `required: true` says the page cannot be shown without the value (never together with `default`); `options`
(a `text` or `list` only) is the closed list of values; `min` and `max` bound an `integer`, `number` or `date`; `label` names the
argument to a reader (default: the id); `missing` is a template, the words shown when a required value is not given.

**Reading.** In a Sutra that declares `args:`, `args.<id>` in any expression is the value (a field named `args` is then read as
`$.args` or `@.args`, as for `state`, 2.8 item 2); a `let` may read it, a function's body and a typed fragment may not. An argument is
given by the request and never written by the Sutra: no effect sets one. A page changes its own arguments only through a link (2.11.8).

**The bind.** A request carries the values as `args.<id>=<text>` (a list's items joined by commas); the host keeps them in the address
under names of its own choosing. A value that does not fit the type, the bounds or `options` is treated as not given. Not given: the
`default` stands; without one the value is empty; for a `required` argument the page is not built: no `data:` entry is read, `strip`
and `panels` are `[]`, and the view carries the whole-page state `needs-args` (2.11.6).

**Compile result.** `ViewModel.args`: `[ArgView {id, value, given, reads}]` in declared order: `value` in the argument's type (`null`
when empty), `given` `true` when the request's value was taken, `reads` as `StateView.reads`.

**Errors.** `RCH-2131`: a declaration that cannot stand: an unknown `type`, a `default`, `options` entry, `min` or `max` that is not a
literal of the type, `required` with `default`, `options` on a type that takes none, more than 16. `RCH-2024`: an id named like a
control, a state value, a `let` or a `data:` entry. `RCH-2101`: `args.<id>` for an id the Sutra does not declare (the message names
those it declares), or read in a function's body. `RCH-2117`: read in a typed fragment. `RCH-2130`: `args:` in a fragment, a block or
a library file.

```yaml
rachana: 1.4
sutra: order-search
args:
  q:    { type: text, doc: "the words searched" }
  kind: { type: text, required: true, options: [buy, sell], label: Side, missing: "Choose a side to list its orders" }
  page: { type: integer, default: 1, min: 1 }
data:
  orders: { table: orders, where: "@.side == args.kind" }
panels:
  - { id: found, kind: table, rows: "$.orders[?contains(@.name, args.q ?? '')]", columns: [ { label: Order, bind: "@.name" } ] }
```

#### 2.11.2 `page:` (what a page asks of its chrome) [since 1.4]

**Grammar.** A top-level mapping; every key is optional:

| Key | Type | Meaning |
|---|---|---|
| `title` | template | the page's name in the host's chrome and the browser; default: the text of the Sutra's `title` |
| `breadcrumb` | list (≤ 8) of `{label, link?, icon?, when?}` | the trail, outermost first; `label` a template, `link` a route link (2.11.8); the last entry is the page itself |
| `section` | dotted name (`admin.users`) | which entry of the host's navigation is current; the host owns the names |
| `notices` | list (≤ 8) of `{id, text, tone?, icon?, when?, dismiss?}` | banners above the body: `text` a template, `tone` `muted` (default), `ok`, `warn`, `bad` or `accent`, `dismiss: true` lets the reader close it |
| `tools` | list (≤ 12) | the head tools: each an action of 2.8 item 6 (`{id?, label, icon?, tone?, confirm?, requires?, when?, do}`), or a menu `{id?, label, icon?, when?, menu: [actions]}` (≤ 12 actions, no menu inside a menu) |
| `chrome` | `full` (default), `bare`, `embed`, `print` | the chrome mode asked for |

Templates and `when` are read over the screen (the record, controls, state, arguments, lets), with no row; an entry whose `when` is
false, masked or failing is left out. **Chrome modes.** `full`: all of the host's chrome. `bare`: the page alone under the host's theme
(sign-in, a state page): no navigation, no head tools, no breadcrumb. `embed`: `bare` inside another application: links and host
actions are handed to the embedding host. `print`: `bare` laid out for paper: no controls, actions, overlays or live subscriptions, and
folded panels are open. A Sutra asks; **the request decides**: a host that opens the view embedded or for print builds it in that mode
whatever the Sutra asked, and the view carries the mode actually built.

**Compile result.** `ViewModel.page`: `PageView {title, breadcrumb?: [Crumb {label, link?, icon?}], section?, notices?: [Notice],
tools?: [ActionView], chrome}`, every text rendered, every action as a panel's (`ActionView`, with `icon` and `menu` added). The host's
shell reads `page`; a painter with no shell, an embedded view, a streamed fragment and a generated answer ignore it and lose nothing
of the body. `page` never carries a menu, a brand, a user or a role: those are the host's shell model, not this contract.

**Errors.** `RCH-2130`: `page:` in a fragment, a block or a library file (a page is asked for by a screen only). `RCH-2011` an unknown
key; `RCH-2012` more entries than allowed, a menu inside a menu, `set: <control>` in a tool; `RCH-2020` a `section` that is not a
dotted name; `RCH-2024` a notice or tool id written twice; `RCH-2029` a `chrome` or `tone` word outside its list; `RCH-2135` an icon
(2.11.7); `RCH-2136` a link (2.11.8).

```yaml
page:
  title: "Users - ${count($.users)}"
  section: admin.users
  breadcrumb: [ { label: Admin, link: { route: admin.home } }, { label: Users } ]
  notices: [ { id: default-password, tone: warn, text: "The default password is still set", when: "$.site.defaultPassword" } ]
  tools:
    - { id: new, label: New user, icon: plus, requires: admin.users.write, do: [ { open: new-user } ] }
    - { id: export, label: Export, icon: download, menu: [ { label: CSV, do: [ { host: export.csv } ] } ] }
```

#### 2.11.3 `group` with `each` (nesting and repetition) [since 1.4]

**Grammar.** A panel kind. Requires `panels` (a list of panels and `{use: …}` entries). Accepts `each` (an expression giving a list),
`groupTitle` (a template), `layout` (`stack`, the default; `columns`; `grid`: the inner panels' `span` over 12 columns), `limit`
(1..200, default 50) and `empty`. Without `each` it is one group: its panels, nested. With `each` it is written once and bound **once
per element**, in the list's order: `@` is the element, `#index` its place in the data, `^` what the element is in (in a group inside
a group, the outer element; 4.3). The panel's `where` filters the elements (R-ROWS). An inner panel's `when` and templates read `@`.
A group may hold groups, **four deep** at most; it may hold `tabs`; it is not written inside a tab. Inner ids are unique in the Sutra as
every id is. A panel inside a group binds as a panel inside a tab does: at this level it takes no `requires`, `refresh`, `load`, `select`,
`form`, `key`, `area`, `order`, `section`, `collapsible`, `phone` and no wiring (`source`, `emits`, `waits`, `children`), and is not `live`
(`RCH-2023`); inside a group with `each` also no `on:`, `actions` or `row-actions` (`RCH-2023`).

**Compile result.** `PanelView.data`: `Group {layout, groups: [GroupItem {title?, panels: [PanelView]}], more}`. Without `each`:
one item, the panels with their ids as written. With `each`: one item per element kept, up to `limit`; `more` counts the elements left
out; the id of an inner panel is `<id>/<n>`, `n` the element's index in the data (`legs/2`; nested `flows/2/0`, outermost first), and
a dataset an inner panel names takes the same suffix, so every panel and dataset of a view still has one id. An inner panel is bound
as any panel is (3.0), its states its own (Translation 4). An outermost group makes at most 500 panels (its own and its inner groups'):
beyond that it is in the state `error`. `empty`: no item, or every inner panel of every item empty.

**Errors.** `RCH-2022` no `panels`; `RCH-2133`: a group more than four deep (fragments expanded), or written inside a tab; `RCH-2023`
the keys refused inside `each`; `RCH-2029` a `limit` or `layout` outside its values.

```yaml
- id: by-desk
  kind: group
  each: "$.desks"
  groupTitle: "${@.name}"
  layout: grid
  panels:
    - { id: desk-pnl, kind: metric, span: 4, value: "@.pnl", fmt: signed0, tone: sign }
    - { id: desk-books, kind: table, span: 8, rows: "@.books", columns: [ { label: Book, bind: "@.code" } ] }
```

#### 2.11.4 `prose` (a document) [since 1.4]

**Grammar.** A panel kind. Requires `text` (a template whose result is Markdown). Accepts `toc` (`true`: a contents list of the
headings) and `level` (1..4, default 2: the heading level a `#` is drawn at). `markdown` (2.3) is unchanged: plain text.

**The server parses, the painter draws blocks, and no HTML ever travels.** The Markdown read is CommonMark's headings, paragraphs,
emphasis, strong, strike-through, code spans, fenced and indented code (with its language word), block quotes, ordered and unordered
lists (four deep), tables with column alignment, thematic breaks, hard line breaks, links and images. **Raw HTML is never passed on**:
a tag, a comment or an entity that would make one is carried as the characters written, to be drawn as text. A link's address is
`http:`, `https:` or `mailto:`, an anchor of the same document (`#heading`), or a route (`route:<name>?<arg>=<value>`, 2.11.8); with
any other scheme the link is dropped and its words stay. An image's source is a handle (2.11.7), never an address; an image the host
does not resolve becomes its alternative text.

**Compile result.** `PanelView.data`: `Prose {blocks: [Block], toc?: [{level, text, anchor}], more}`. A `Block` has `is` and the
fields of its kind: `heading {level, anchor, spans}`, `para {spans}`, `list {ordered, start?, items: [[Block]]}`, `code {lang?,
text}`, `quote {blocks}`, `table {columns: [{spans, align?}], rows: [[[Span]]]}`, `rule {}`, `image {image: ImageView}`. A `Span` is
`{text, em?, strong?, strike?, code?, br?, href?, route?: RouteRef, image?: ImageView}` (`br: true` a hard line break, its text empty). A heading's `anchor` is its text in lower
case with every run of other characters than letters and digits a `-` and none at either end (`section` when nothing is left), a repeat numbered (`-2`). At most 2,000 blocks and 200,000
characters of text; `more` counts the blocks left out. `empty`: no block.

**Errors.** `RCH-2022` no `text`. `RCH-2134`: the text **written in the Sutra** (outside `${…}`) holds raw HTML, or a link or image
address prose does not take. Text that comes from data is never a problem: it is made safe as above when the panel binds.

```yaml
- { id: help, kind: prose, toc: true,
    text: "# Loading a file\n\nDrop the file on **Load**. See [the formats](route:help.article?name=formats).\n\n| Format | Read |\n|---|---|\n| JSONL | yes |" }
```

#### 2.11.5 `overlays:` (dialogs and drawers) [since 1.4]

**Grammar.** A top-level mapping id → `{kind, title, panels, size?, side?, dismiss?, on?}`, at most 12; an id is written as a panel id
and is unique among panels and overlays. `kind` is `dialog` or `drawer`; `title` a template; `panels` a list of panels and `{use: …}`
entries (a library gives a dialog's body as a fragment; the Sutra declares the overlay); `size` `s`, `m` (default) or `l`; `side`
(a drawer) `right` (default) or `left`; `dismiss` (default `true`) lets Escape and a click outside close it; `on: { open: […], close:
[…] }` are effect lists over the screen. Two effects (2.8 item 4) are built at this level: **`open: <overlay>`** and **`close:
<overlay>`** (`close: true` closes the one on top). An overlay takes no arguments: what it shows it reads from state, so a row is handed
over by writing state first (`[ { set: { state: picked, to: "@.id" } }, { open: detail } ]`). At most two are open, the second over
the first; opening a third closes the top one. A form panel inside an overlay closes it with `close` in its `submit` or `cancel` list.

**Compile result.** `ViewModel.overlays`: `[OverlayView {id, kind, title, size?, side?, dismiss, panels: [PanelView], on?}]` in
declared order. An overlay's panels are **not** in `ViewModel.panels` and are written **without data**: a bind request that names the
overlay (`overlay=<id>`) fills them, as `load: visible` does a panel (2.3). The effects are `EffectView {do: open, overlay}` and
`{do: close, overlay?}`. The painter draws the overlay, holds the focus inside it, returns the focus on close and names it by its
title; whether it is open is the painter's fact, never in the ViewModel. A `print` or historical view carries no overlays.

**Errors.** `RCH-2132`: `open` or `close` names an overlay the Sutra does not hold (the message names those it holds), or an overlay's
own `open` list opens itself. `RCH-2022` an overlay without `title` or `panels`; `RCH-2024` an id written twice; `RCH-2029` a `kind`,
`size` or `side` word; `RCH-2012` more than 12; `RCH-2130` `overlays:` in a fragment, a block or a library file.

```yaml
state: { picked: { type: text } }
overlays:
  about: { kind: drawer, title: "About ${state.picked}", panels: [ { id: about-text, kind: prose, text: "${$.about}" } ] }
panels:
  - { id: list, kind: table, rows: "$.items", columns: [ { label: Item, bind: "@.name" } ],
      on: { row-click: [ { set: { state: picked, to: "@.name" } }, { open: about } ] } }
```

#### 2.11.6 Whole-page states: the kind `alert` and `core/page-state` [since 1.4]

**Grammar.** A panel kind `alert` requires `is` and `text`; accepts `heading`, `code`, `hint`, `icon` and `links` (≤ 4 of `{label,
link}`, 2.11.8). `is` is one word of the closed list `not-found`, `denied`, `unavailable`, `needs-data`, `needs-args`, `not-yet`,
`soon`, `error`, `info`; `heading`, `text` and `hint` are templates; `code` is the host's own code, shown as written. The core
library's fragment **`core/page-state@1`** (parameters `is`, `text`, `heading?`, `code?`, `hint?`, `links?`) is one `alert` panel
across the page: a Sutra that *is* a state page (not found, access denied, module off, needs data, under construction) is that use.

**Compile result.** `PanelView.data`: `Alert {is, tone, heading?, text, code?, hint?, icon?, links?: [{label, link}]}`. The compiler
writes the tone, so no painter chooses one: `denied`, `error` → `bad`; `not-found`, `unavailable`, `needs-args` → `warn`;
`needs-data`, `info` → `accent`; `not-yet`, `soon` → `muted`. The same record is **`ViewModel.pageState`**: written by the compiler
when a required argument is not given (`is: "needs-args"`, `text` each missing argument's `missing` words, else "`<label>` is needed
to show this page", one per line), and by a host that has a whole-page fact and no Sutra to show for it. A view with `pageState` has
`panels: []`; a painter draws the state in place of the body and announces it as an alert. A panel's own states (Translation 4) are
unchanged: `alert` is content an author wrote, a panel state is what happened to a panel.

**Errors.** `RCH-2022` no `is` or `text`; `RCH-2029` an `is` outside the list (`expected` names it); `RCH-2012` more than 4 links.

```yaml
panels:
  - use: core/page-state@1
    with: { is: denied, heading: "'You cannot open this share'", text: "'The owner has not shared it with you.'", code: "'DRS-4031'",
            links: [ { label: Home, link: { route: home } } ] }
```

#### 2.11.7 Icons and images [since 1.4]

**Grammar.** `icon: <name>` is accepted on a panel (drawn in its header), an action, a head tool, a breadcrumb entry, a notice, an
`alert` and a tab (`tabIcon`). A name is one of the closed set the generated `rachana.lang.json` lists under `icons` (semantic names, `[a-z][a-z0-9-]*`: `limit`, `breach`, `counterparty`, `gene`) and, under `iconIds`, the
Bootstrap Icons id each is drawn as; both are written from one table, `spec/1/icons.yaml`. The set only grows: a name is never removed or re-pointed
within a major version, and a renamed name stays as an alias. A profile may add names. An icon never stands alone: whatever carries one keeps its `label`,
which is its name for a reader who cannot see it. The kind **`image`** requires `src` and `alt`; accepts `caption` (a template), `fit`
(`contain`, the default; `cover`; `none`) and `link`. `src` is an expression giving a **handle**: a text the host's `ImageResolver`
turns into a picture the reader may see. A Sutra never holds a picture's address or bytes. `alt` is a template; a picture that says
nothing is written `alt: ''` with `decorative: true`.

**Compile result.** `icon` (the name) on `PanelView`, `ActionView`, `Crumb`, `Notice`, `Alert` and a tab; a painter that does not have
the name draws no icon. `PanelView.data`: `Image {image?: ImageView {url, width?, height?}, alt, caption?, fit, link?}`; a handle the
resolver does not know, or one the reader may not see, leaves `image` out and the panel is `empty` (the painter shows `alt`).

**Errors.** `RCH-2135`: an icon name outside the set (the message names the nearest, until `expected` comes, 6.1); an `src` or a prose image written as an address
(a scheme, `//` or a leading `/`); `alt` empty without `decorative: true`. `RCH-2022` no `src` or `alt`.

```yaml
- { id: logo, kind: image, src: "$.issuer.logoHandle", alt: "Logo of ${$.issuer.name}", fit: contain, icon: building }
```

#### 2.11.8 Route links [since 1.4]

`link: { route: <name>, args?: { <name>: <expression> }, target?: same | new, anchor?: <template> }` names a page of the host by its **route**, a dotted
name; the host owns the route table and builds the address, so a Sutra never writes one. `link: { args: { … } }` without `route` is
this page with those arguments changed (a pager: `{ args: { page: "args.page + 1" } }`). It is accepted where this section says a
link is (a breadcrumb entry, an `alert` link, an `image`, a prose `route:` address, a table or ladder column, below). **Compile result:**
`RouteRef {route?, args?, target?, anchor?}`, the arguments evaluated to text (an argument that is masked or fails is left out); a painter
hands it to the host, which navigates.

**A route link in a cell.** A column of a `table` or a `ladder` takes `link` as a route link where it took `true` (the entity link, unchanged):
`{ label: Guide, bind: "@.title", link: { route: help.page, args: { id: "@.id" } } }`. Its arguments are expressions and its `anchor` a
template, read with `@` the row; the route link is read and checked as every other (`RCH-2136`, `RCH-2011` for a key it does not take). The
cell keeps its text, tone and `sub`, and gains **`Cell.route`** (a `RouteRef`, contract 1.5), left out when the cell's text is empty: a
painter draws the text as a link and hands `Cell.route` to the host's `links.route`, as for the other sites. A column has one link, so
`link: true` and a route link are not both written; several links in one cell are several columns, or a `prose` or `group` panel. A
`kv`, `grid` or `live` column takes no route link (`RCH-2138`). A build for a painter of contract 1.4 leaves `route` out of a cell, as it
leaves out `sub`: the text stands alone. Below level 1.4 a column's `link` is a boolean, as it was.

**An anchor.** `anchor` is the place in the page that the address ends at (`measure`, `subscriptions`, `examples`): a template, written with
or without a leading `#` (`anchor: "measure-${@.id}"`), at every site above; in a prose address `route:name?arg=value#place`. It is a name
(letters, digits, `- _ . :`) after the template parts are filled in; `RCH-2136` for anything else at load. **`RouteRef.anchor`** (contract
1.5) is the text without the `#`, left out when it renders empty. The host builds the whole address, fragment included, from the route's
own pattern; a painter and a Sutra never write a `#`. **Errors:** `RCH-2136` a link of the wrong shape (neither `route` nor `args`, an argument that is not a name with an
expression) or a route that is not a dotted name; a route the host's table does not have, where the host gave its table to the compile
(`expected` names the nearest) [planned: no host hands a table to the compile yet]; without a table the link is checked when the host
builds the address, and one it cannot build is dropped, its words staying.

#### 2.11.9 Table search, timeline order, message tables [since 1.4: items 1 and 2; item 3 planned]

1. **Table search is on unless the Sutra says `search: false`** (`table`, `ladder`, `grid`, `live`; every level, as the reference
   always did). **The compiler writes the answer into the ViewModel**: `search: true` in the panel's data when it is on (`Table.search`
   is always written; `Grid.search` is left out when `false`). A painter offers the search box exactly when the data says `true`: it
   never decides from the kind, the row count or a default of its own.
2. **A timeline keeps the producer's order from level 1.4.** The events are the kept rows in the order `rows` gives them: neither the
   compiler nor a painter sorts them, and a Sutra that wants dates in order says so (`rows: "sort($.events, @.date)"`). Over the
   maximum (500) the **last** 500 of that order are kept, `more` counts those left out and the compiler writes the words in
   `Timeline.moreLabel`: "`N` earlier events not shown" ("1 earlier event not shown"), `N` in the `amount0` format (`1,250`). A painter shows those
   words, or the same words made from `more` when a document has none, and no others. A Sutra of level 1.0 to 1.3 keeps the order of
   Translation 3.18 (by `date` as text): the level decides, so no existing screen changes.
3. **`messages` is reserved.** The top-level key `messages` is kept for a Sutra's message tables (its words in other languages). It is
   not built: at every level it is `RCH-2011` with the words "'messages' is reserved for a later version of Rachana (message tables)",
   and no profile may define it. A Sutra's words are written in one language at this level.

#### 2.11.10 `row-actions:` (an action on each row) [since 1.4]

**Grammar.** A panel option of `table` and `ladder`: a list (≤ 6) of actions, each `{id?, label, icon?, tone?, confirm?, requires?, when?,
do}` as a header action (2.8 item 6) but read **once per row**: `label` and `confirm` are templates over the row (`@` the row, `#index`
its place in the data, `^` and the screen as in a column); `when` is an expression over the row, and an action whose `when` is false,
masked or failing is left out **for that row** (a Disable button on the rows that are enabled); `do` is an effect list of 2.8 item 4
evaluated for the row exactly as a `row-click` list is (`set: <control>` is `RCH-2012`); `id` (default: the action's place, `0`, `1`, …)
is unique in the list. `requires` names a permission the host answers, as for a header action. A row action is one of its row: it takes
no `bulk` and no `menu`. Every row the table makes from its data has its row actions: a tree's children and a drill table's rows (each
node with `@` that node) too; the total row has none. Not in a tab and not inside a group with `each` (`RCH-2023`, as `actions`).

**Compile result.** `Row.actions` (contract 1.5): the actions kept for the row, in written order, each an `ActionView` `{id, label,
icon?, tone?, confirm?, requires?, effects}` with its texts rendered for the row and its effects evaluated for it (`EffectView`); left
out of a row that keeps none. A painter draws them at the end of the row (or in a row menu where there is no room) and hands a click to
the host with the row's effects, as for a header action. A build for a painter of contract 1.4 refuses a view with row actions
(`RCH-5004`): an action the reader cannot see is not cut silently.

**Errors.** `RCH-2137`: `row-actions` on a kind other than `table` and `ladder`, more than 6, or a row action with `bulk` or `menu`.
`RCH-2011` an unknown key; `RCH-2022` an action without `label` or `do`; `RCH-2024` an id written twice; `RCH-2023` in a tab or
inside a group with `each`; `RCH-2135` an icon (2.11.7).

```yaml
- id: users
  kind: table
  rows: "$.users"
  columns: [ { label: User, bind: "@.name", sub: "${@.email}" }, { label: Status, bind: "@.status", tone: status } ]
  row-actions:
    - { id: edit, label: Edit, icon: pencil, do: [ { set: { state: picked, to: "@.id" } } ] }
    - { id: disable, label: Disable, tone: bad, confirm: "Disable ${@.name}?", when: "@.status == 'active'",
        requires: admin.users.write, do: [ { host: users.disable, with: { id: "@.id" } } ] }
```

#### 2.11.11 A cell's second line: `sub` [since 1.4]

**Grammar.** A column of a `table` or `ladder` takes `sub`, a template read as the column's other words are (`@` the row): a second,
quieter line under the cell's text (an e-mail under a name, a code under a title, "since 3 May" under a status). It adds to the cell;
`bind`, `fmt`, `tone` and `link` keep their meaning.

**Compile result.** `Cell.sub` (contract 1.5, after `masked`): the rendered text, left out when it is empty. A masked value read in it
prints `•••` as in any template (4.9); the cell's own value and its mask are unchanged. A total row's cells have none. A painter draws
`sub` under the text, smaller and muted, and never formats or tones it. A build for a painter of contract 1.4 leaves `sub` out: the
cell's text stands alone.

**Errors.** `RCH-2138`: `sub` on a column of another kind (a `grid` or `live` column names a field, a `kv` field is one line).
`RCH-2101` a template that does not compile.

#### 2.11.12 `plural()` [since 1.4]

`plural(n, one, other?)` (Text, 5.4) gives the word that goes with a count: `one` when `n` is 1 or −1, `other` for every other number
(0 included), and without `other` the word `one` with `s` added. It gives the word only, so a template places the number itself:
`"${count($.orders)} ${plural(count($.orders), 'order')}"` → `3 orders`; `plural(1, 'entry', 'entries')` → `entry`; `plural(0,
'entry', 'entries')` → `entries`. Empty `n` gives empty, a masked one masked (5.1); a value that is not a number is `RCH-2102`. Below
level 1.4 `plural` is the reserved name it was (`RCH-2101` "'plural' is reserved for a later version of Rachana", 4.15); `reserved.yaml`
lists it under `defined` with its level. The words of 2.11.9 item 2 ("1 earlier event not shown") follow the same rule.

#### 2.11.13 Form fields of level 1.4 and the form answer [since 1.4]

**Grammar.** A form's field (a `form` panel's and a table's `form:`, 2.8 item 5) takes six more `type` words at this level, beside
`text`, `number`, `date`, `enum`, `bool`, `textarea` (a text of several lines), `lookup`, `money`, `datetime` and `entity`:

| `type` | What the reader enters | Its value | Keys it takes beside the common ones |
|---|---|---|---|
| `password` | a secret, never shown back | text | `max-length`, `pattern`; no `default`, no `initial` |
| `checklist` | any number of the `options` (as an `enum`'s), each a check box | a list of the chosen values, in the options' order | `options` (required), `min` and `max` (how many may be chosen) |
| `radio` | one of the `options`, every one shown | one of the values | `options` (required) |
| `file` | a file, handed to the host, which keeps it and gives back a **handle** | the handle (text), never the file | `accept` (≤ 16 media types or `.ext` endings) |
| `code` | text in an editor for a language | text, at most 100,000 characters | `language` (a lower-case name: `yaml`, `json`, `sql`, `python`, `rachana`, …), `max-length` |
| `hidden` | nothing: carried with the form, never shown | as given by `default` or `initial` | no `required`, `readonly`, `placeholder` or `editable-by` |

**The rules.** A password's value is never written into a view: `FormPanel.values` has it `null`, and an effect may hand it to the host
only (`host` … `with: { secret: event.password }`); a `set` or a `notify` that reads it is `RCH-2058`. A file is never read by Core: the
painter hands it to the host with the field's `accept`, the host keeps it and answers a handle, and the handle is the value checked and
sent (a `required` file field needs one). A checklist's `required` asks for one choice at least; its `min` and `max` count the choices.
**A hidden field's value is the server's**: a sent form's hidden values are replaced by the values the form was bound with before it is
checked, so a reader cannot change one. A `code` value is checked as text (`max-length`, `pattern`); its `language` only tells the
painter's editor how to colour it.

**The form answer.** Every form the host sends to its server (a `form` panel's `submit` or `cancel`, an edited row) gets **one answer
shape** back, `FormAnswer` (contract 1.5): `{outcome, problems?, effects?, notice?, go?}`. `outcome` is `sent` (the checks passed and the
effects ran), `refused` (an error among the problems: nothing ran) or `cancelled`; `problems` are the failing checks, each `{field?,
message, severity}` (`error` or `warn`); `effects` the effects run, in order, as `EffectView`s with the sent values filled in (the state
writes go into the next bind request; `notify`, `open`, `close` and `host` are the painter's and the host's); `notice` the host's own words
about what it did (`{text, tone?}`: "Saved"); `go` a route link (2.11.8) the host opens next. Core writes `outcome`, `problems` and
`effects` (`ScreenWire.submit`); the host adds `notice` and `go`. **The host posts.** The painter hands the values to its host; the host
sends them to its server with its own sign-in and tokens (a cookie, a CSRF token, a bearer): neither the Sutra nor the painter ever holds
one.

**Errors.** `RCH-2058` a field that cannot stand: a type word below 1.4 (with the words of 1.3: "type is one of text, number, …"), an
option on a type that takes none, a `password` with a `default` or an `initial`, a `set` or `notify` that reads a password, `accept`,
`language` or a checklist's `min`/`max` of the wrong shape, a `hidden` field with a key it does not take.

```yaml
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

#### 2.11.14 Host kinds: a module's own panel kind [since 1.4]

A **host kind** is a panel kind a module of the host brings: a tool surface its own component draws (a pivot workbench, a report viewer, a
designer, an upload). Core does not draw it and does not bind its data: it checks the panel against the module's **kind manifest**,
evaluates its options over the screen, and writes them for the painter, which draws the component the host registered for the kind
(`registerKind(<kind>, definition)`).

**The manifest.** The module hands its manifest to the host's profile (`Profile.Builder.hostKind`); a manifest that cannot stand is
refused when the profile is built, as a function whose name Core holds is (7.4). A manifest is:

| Key | Type | Meaning |
|---|---|---|
| `kind` | `<module>.<name>` | the kind's name, a dotted name (`bi.report`), so it never meets a kind of Core; unique in the host |
| `label` | text | what an author and a reader call it |
| `options` | mapping (≤ 24) name → `{type, required?, values?, min?, max?, doc?}` | the panel's own keys: `type` `text`, `integer`, `number`, `boolean` (a literal), `list` (of text), `expression` (Rachana-EL, evaluated over the screen) or `template`; `values` the closed list of a `text`; `min` and `max` bound an `integer` or a `number`. A name is a panel key's form and is none of the common keys (`id`, `kind`, `title`, `span`, `when`, …) |
| `events` | list (≤ 8) of names | the triggers the component fires; the panel's `on:` may use them, each effect reading the event's values as `event` (as `submit` does, 2.8 item 5) |
| `alt` | template | the **text alternative**: the words a painter shows where it does not have the component, and that assistive technology reads; a panel may write its own `alt` |
| `doc` | text | what the kind is for (an editor's help) |

**How a Sutra places one.** Core declares no host kind of its own (a Core kind of the same use would be a second way to do the job, and a
Sutra would then name a component Core cannot check): the host registers its modules' manifests, and a Sutra places a declared kind by
writing its dotted name as the panel's `kind` with the manifest's options, as a Core kind is written. The tool surfaces of a host (a BI
report, a designer, a pivot workbench) are placed this way once their module's manifest is registered. A kind the host has not declared is
`RCH-2021` (the message lists the host's kinds), and a generated Sutra may not place one (`RGK-134`, 2.12). Level 1.4 needs no other syntax
for it.

**Grammar.** At level 1.4 a panel whose `kind` is a host kind of the host takes the manifest's options, the common keys of every panel
(`id`, `title`, `icon`, `span`, `height`, `when`, `requires`, `doc`, …), `alt` and `on:` with the manifest's events. It is a panel of the
screen: not inside a tab or a group with `each`.

**Compile result.** `PanelView.kind` is `host` (one kind of the contract for every module's kind, so a painter dispatches on the data);
`PanelView.data`: `HostPanel {kind, options, alt, on?}`: `kind` the host kind's name (`bi.report`), `options` name to value in written order (a literal as written, an `expression` evaluated, `null` when it fails or is masked, a `template` rendered), `alt` the text
alternative rendered, `on` trigger to `[EffectView]` (the event's values filled in when it fires). A painter that has the kind draws its
component registered under `HostPanel.kind` (`registerKind`) with `options`, `on` and the panel's id; one that has not draws `alt` as muted
words. The word `host` is never written as a Sutra's `kind` (`RCH-2021`). A build for a painter of contract 1.4
refuses a view with a host kind (`RCH-5004`).

**Errors.** `RCH-2021` a kind that neither Core nor the host has (the message names the host's kinds too); `RCH-2008` a host kind in a
Sutra below 1.4; `RCH-2011` a key that is neither the manifest's nor a panel's; `RCH-2022` a `required` option missing; `RCH-2029` an
option's value that is not of its type, outside its `values`, `min` or `max`; `RCH-2023` a trigger the manifest does not list, or the
kind inside a tab or a group with `each`. A generated Sutra may not use a host kind (2.12, `RGK-134`).

```yaml
# the manifest a BI module hands to its host
kind: bi.report
label: BI report
options:
  report: { type: text, required: true, doc: "the report's id" }
  page:   { type: expression }
  mode:   { type: text, values: [view, present] }
events: [ page-change ]
alt: "A BI report"
---
# a Sutra that mounts it
- { id: q3, kind: bi.report, report: q3-sales, page: "args.page", alt: "The Q3 sales report",
    on: { page-change: [ { set: { state: shown, to: event.page } } ] } }
```

#### 2.11.15 `requires` answered with a reason [since 1.4]

An action (a header action, a row action, a head tool or a menu entry of `page.tools`) that names a permission with `requires` is, at
level 1.4, **answered by the host when the view is built**, not left for the painter to ask. The host's answer (`Masker.denied`) is one of
three: the reader holds it (the action is written as it was, `requires` kept); the reader does not, **with words** (the action is written
**disabled**: `disabled` holds the words, which the painter shows on it, and `effects` is `[]`, so a press runs nothing); or the reader does
not and the host gives no words (the action is left out, as a panel with `requires` is). The words are the host's ("Only an administrator
adds users"), never Core's. A request that presses a disabled or left-out action is refused (`RCH-5001`), whatever the painter drew. A
panel's own `requires` (2.8 item 8) is unchanged. A Sutra below 1.4 keeps the behaviour of its level: `requires` carried, the painter
asks the host.

**Compile result.** `ActionView.disabled` (contract 1.5, after `bulk`): the words why the reader may not use it; left out of an action the
reader may use.

#### 2.11.16 `brand.name` [since 1.4]

`brand.name` in an expression or a template is the **name the host is branded with** (a white-label product name, from the host's
configuration), text; empty when the host gives none. It is how a page says "Welcome to ${brand.name}" without writing a product's
name. At level 1.4 the two words `brand.name` (not followed by a call or a further path) are this name in every Sutra; any other use of
`brand` reads a field as before, and a field `brand` holding a `name` is read as `$.brand.name` or `@.brand.name`. Below 1.4 `brand.name`
is a field's path as before. The host gives
the name with the request (`Request.withBrand`); it is never in the Sutra, so one Sutra serves every brand.

#### 2.11.17 Fragments at level 1.4: lower levels, structured parameters, optional keys, icons from values [since 1.4]

1. **A Sutra of level 1.4 uses fragments of any level up to its own.** Levels add; a fragment written for 1.2 or 1.3 (the core and
   finance fragments) is used by a 1.4 Sutra beside fragments of 1.4. Its text is read at the Sutra's level, and it keeps the meaning it
   had at its own: a `timeline` it brings keeps the order of its level (Translation 3.18 below 1.4, 2.11.9 item 2), and nothing else
   that a lower level wrote changes meaning at 1.4 (`plural` was a reserved name, the effects `open` and `close` were refused; the one
   exception is a field path written `brand.name`, which 1.4 reads as the host's brand, 2.11.16). A fragment of a later level than the
   Sutra's stays `RCH-2008`, and a Sutra of level 1.2 or 1.3 keeps the rule of its level: fragments of its own level only (`RCH-2008`,
   words unchanged).
2. **Structured parameters.** A typed fragment of level 1.4 may declare a parameter of the type **`actions`** (a list of at most 8
   actions of 2.8 item 6, each `{id?, label, icon?, tone?, confirm?, requires?, when?, do}`) or **`links`** (a list of at most 8
   `{label, link}`, `link` a route link of 2.11.8). The use writes the list; the fragment places it whole as the value of a key
   (`actions: "%{acts}"`, `row-actions: "%{acts}"`, `links: "%{links}"`: a structure parameter is placed where `%{name}` is written, as a name parameter is), where it is checked as that key is
   (`RCH-2137`, `RCH-2136`, …). A value that is not a list of mappings is `RCH-2116`. Below level 1.4 the two types do not exist (the
   words of the type list are those of the fragment's level).
3. **An optional parameter left out leaves out its key.** In a typed fragment of level 1.4, any key of a panel (or of an entry inside
   one) whose whole value is an optional parameter the use leaves unbound (`arg.x`, `%{x}`) is left out, not written as null: `title`,
   `icon`, `links`, `heading`, `hint`, `row-actions` and every other key. Below 1.4 only the fixed list of keys of that level is.
4. **An icon from a value.** Where an icon is accepted (2.11.7) it may be written as a template, `icon: "${@.icon}"`: it is rendered when
   the panel binds (for each element of a `group` with `each`, for each row of a row action) and is the icon only when the words are
   one of the icon names; any other words give no icon (the painter draws none, the label stays). A literal name is still checked when
   the Sutra loads (`RCH-2135`); a fragment's `icon` parameter is a literal and is checked so after the use is expanded.

#### 2.11.18 Fragment authoring at level 1.4: names, rows, templates, formats, discovery [since 1.4]

What the first domain libraries asked of the language. Items 1 to 6 hold in a typed fragment of level 1.4 (or, for 5 and 6, a Sutra of
1.4); a fragment or a Sutra of 1.2 or 1.3 keeps the rule of its level, and the same text gives the same ViewModel, byte for byte.

1. **`arg.<name>` with hyphens names the parameter.** `arg.max-af`, written with no space, is parameter `max-af` (the longest declared
   name the text starts with, as it is substituted), never `arg.max` minus a column `af`: its later parts are not read as bare column
   names (`RCH-2121`). A field name in an expression has no hyphen (`@.variant-id` is `@.variant` minus `id`, at every level), so
   a column whose name has one is written `@['variant-id']`, and the caller's mapping reaches it as it reaches `@.<column>`; in a typed
   fragment of 1.4, `@.variant-id` written with no spaces where `variant-id` is a column of the row's table is `RCH-2121` with that
   fix. Below 1.4 the parts after a hyphen are still read as names.
2. **An `enum` parameter is a value too.** Besides `%{x}` where a name is placed, `arg.x` reads the chosen option as text in any
   expression (`arg.rows[?@.kind == arg.pick]`). Below 1.4 an enum is placed by `%{x}` only (`RCH-2048`).
3. **Rows that keep the table.** Besides `arg.<table>`, its filters and `sort`, `take`, `drop`, `unique`, `difference`, `intersect`,
   `union` and `|>` over it, the rows a panel reads (and the list `group` and `map` take) may be `if(c, A, B)` whose two branches give
   the rows of one table parameter (or one of them the empty list `[]`), and `let(n = A, ..., body)` whose body gives them, a name bound
   to such rows read as those rows: the caller's column mapping reaches `@.<column>` through them. Any other derivation stays
   `RCH-2121` with the words of its level.
4. **A fragment used again is named.** The second and later uses of one fragment on a screen that write no `as:` are named
   `<fragment>-<k>` (`k` = 2, 3, … the use's place among the uses of that fragment), so their panel ids start with `<fragment>-<k>-` as
   with a written `as:` (LIBRARIES 6.3), and the screen may hold one fragment several times. A panel id that two different fragments
   bring is still `RCH-2024`; the words add "name its use with as: <name>".
5. **Labels and tones as templates.** A column's `label` (table, record, tabs), a `status` field's `label`, and a `metric`'s `label`
   may be a template (`"${arg.unit} exposure"`), rendered once when the panel binds, in the screen's context. A `tone` of a column,
   a `status` field or a `metric` may be a template too, rendered per row for a column and in the screen's context otherwise; the
   words are the tone only when they are one of the tone names (2.6), and no tone otherwise: `tone: "${if(@.gap < 0, 'bad', 'ok')}"`
   replaces several `when` variants and the words-based `status` tone. A panel that a fragment of a lower level brings keeps its
   level's meaning (the label as written, a templated tone no tone).
6. **Formats are checked.** Every `fmt:` a Sutra writes, after its fragments are expanded, names a format the host knows (Core's,
   its profiles', its packs'): an unknown name is `RCH-2020` with the nearest name as a hint ("unknown format 'pct1' (did you mean
   'pct0'?)"). Below 1.4 it is an advisory (a warning: the value is written plain, as before). A fragment's `format` parameter is
   checked once it is filled; a `fmt` written as a template is not checked, nor the columns of a `live` panel (the live
   grid formats them).
7. **Discovery doc keys** (SPEC 2.9; the doc lint `RCH-2093` checks them when written, at every level, since a doc block is never
   compiled):
   - `questions`: one to eight questions a user would ask that it answers, each four words or more. The strongest search signal,
     and each one a retrieval case of LG10.
   - `combines-with`: a list of `{fragment: library/name, how: words}`, the fragments that sit well beside it (`see-also` names
     alternatives, this names partners).
   - `status`: `draft`, `stable` (the default) or `deprecated`; `replaced-by`: the successor, only with `deprecated`. A draft or
     deprecated fragment is left out of search; it still resolves, compiles and paints.
   - `kind`: `fragment` (the default) or `recipe`. A recipe is a page template: a typed fragment whose panels place its slots, each
     slot's doc a doc block whose `see-also` lists the fragments that fill it (the first the default). The data reaches the slot
     fragments directly, so a recipe takes no tables of its own.

   A library may hold a **`vocabulary.yaml`**: `terms: {term: {synonyms: [...], abbreviations: [...], columns: [...], doc}}`, the words of
   its domain written once (not per fragment). **The ranker** (one, the GenUI kit's `search_fragments`) scores a request against the
   name, questions, keywords, summary, use-when, tags, category and description of each fragment, rarer words more, a request close to
   one of a fragment's questions with a bonus, and a word of a library's vocabulary more inside that library; a synonym or
   abbreviation is read as its term. A fragment is not offered when its matched words carry less than a fifth of the request's
   weight, or less than half when the request names a vocabulary term of another library that its own lacks: a question of another
   domain that shares a word or two returns nothing. A recipe comes first for a page-shaped request (page, dashboard, overview, …)
   and lists per slot its suggested fragments; each result carries its `combines-with`.

   **Gates** (`python -m drishti_rachana_genui.gates <libraries>`, the kit's ranker): **LG10 retrieval**, every question of a fragment finds it
   in the first three results of a search within its library; **LG11 distinctness**, two fragments of a library with the same data
   shape and close doc words fail unless each names the other in `avoid-when`.

Not changed, after checking: a `grid` panel fires no `row-click` (the painter, Drishti Elements 3.5.1, raises it for `table` and
`ladder` only; `RCH-2023` names them); a column bound to a field named `total` beside a column with `total: true` binds and totals as
written.

#### 2.11.19 `string()`, `join()` and `string_agg()` [since 1.4]

Three text functions make a list of words one expression (Text 5.4, Aggregates 5.9; `functions.yaml` holds each with its examples):

1. `string(v)` is a value as the text it prints: a number as it prints (`2`, `0.5`, no format applied), text as it is, `true` or `false`,
   a date as its ISO text. Empty stays empty (where `concat(v)` gives empty text); a masked value stays masked; a list or object is `RCH-2102`.
2. `join(list, sep?)` is the elements of a list as text, in the list's order, between `sep` (`", "` when it is left out). An empty element is
   skipped, so a separator never doubles or ends the text; a list of nothing gives empty text; a value that is not a list reads as a list of
   one; an element that is a list or an object is `RCH-2102`. `join(['a', null, 'c'], ' / ')` → `a / c`.
3. `string_agg(list, field?, sep, distinct?)` is the aggregate over a list's rows: the values (of `field`, when given) joined by `sep` in text
   order, each once when `distinct` is true; empty values are skipped, and a list of more than 1,000 values gives empty. It has answered
   in Core and in a host's engine alike since 1.0; level 1.4 lists it among Core's functions (the language files name it Core from 1.4 and the
   Drishti profile's below), with the same words and the same answers at every level.

Below level 1.4 `string` and `join` are reserved names, as `plural` is (`RCH-2101` "'string' is reserved for a later version of Rachana", 4.15;
`reserved.yaml` lists them under `defined`); an author's own `let` or function of that name wins, as for every Core name. The Java and the JavaScript
runtimes give the same text for the same input (conformance `sutra/level-1-4/functions`).

#### 2.11.20 Reference links: a column the data host marks [since 1.4]

A data host says which kind of record a column's values name, in its table schema: `ref: { kind, id? }` on the column (PROTOCOL 2;
`id` names the sibling column that holds the id when this column is the label, `CPTY_NAME` with `id: CPTY`). The kind is the host's
alone: a Sutra, a fragment and a model never write it, and a Sutra never writes an address (the host's link map, PROTOCOL 4.1, turns a
kind and an id into one, outside the view).

1. **The rows reader.** In a Sutra of level 1.4 or later, a cell of a `table` entry's column with `ref` reads as the link value of R-LINK,
   `link(id, kind, label)`: the id is the cell's text, or the text of the column `ref.id` names; the label is the cell's text when it is not
   the id. A cell that is empty or masked, one whose id is empty or masked (a masked id column), and a column with no `kind` read as they
   did: no link. Rows written in the Sutra (`rows:`, `record:`) and the host's record carry no schema and no reference.
2. **The reference travels with the value**, as a mask does: through `@.col`, a record or list literal, `map`, `sort`, `take`, `drop`,
   `unique`, a `[?…]` filter, `first`, `last`, `let`, `if`, `??`, `coalesce`, a fragment's column renames (`rows: {from, columns}`,
   decision L-21) and the `label` of `group(list, key, …)` when the key is a reference (not cut by `month` or `year`). Everywhere a value
   is **computed** it is its text or number and nothing else: a comparison, a sort or grouping key, arithmetic, a concatenation, a text
   function, a format, an event payload, a state value and a filter sent to the host. So `concat('#', @.TRADE_ID)` is text.
3. **The binder** places it as it places a link value (R-LINK): every cell it makes (a table, ladder, `kv` or strip cell, a metric's
   value), a scatter point's label and a pivot head whose value is a reference get `LinkView {kind, id, mnemonic?}`, with no `link: true`
   and no fragment edit. A fragment of a lower level used by a
   Sutra of 1.4 draws the links too: the Sutra's level decides, not the fragment's. The cell's text is the value's own text; a link cell
   takes no format, as a link value's never did.
4. **Below level 1.4** a `ref` is read and ignored: the cells are their plain values and every view of a Sutra of 1.2 or 1.3 is byte for
   byte what it was. Conformance `sutra/level-1-4/references`.

`LinkView.from` (the name of the data entry a reference was read from, for a board that reads more than one data host) is reserved in
contract 1.5: written by nothing yet, and a painter ignores it.

#### 2.11.21 Starting values: the `text` control, a control's `initial` and `label` template, a form field's `initial` [since 1.4]

**Grammar.** Three additions to a control (2.5, 2.10) and one to a form panel's field (2.11.13). All are level 1.4's; below it a control
with kind `text` is `RCH-2034` (with the kinds of the level), a key `initial` is `RCH-2011`, and a `label` with `${` is text as written.

| Key | Where | Meaning |
|---|---|---|
| `kind: text` | a control | a line of text the reader types, drawn as a plain text input (a `search` control is drawn as a search box); `ctl.<id>` is text, at most 200 characters, empty when nothing is typed; it takes no `options` |
| `initial` | a control | an expression over the screen (the record, `args`, state, lets; never a control) for the starting value |
| `label` | a control | a template over the same screen (`"Search ${$.section.name}"`); the text as written when it cannot be rendered |
| `initial` | a field of a `form` panel | an expression over the screen (as the panel's own `initial: { <field>: <expression> }`, which wins over it) for the field's starting value; a password has none |

**The rules.** A control's `initial` is read when the request carries no value for the control; it then stands where `default` stood: a
value that fits the kind (2.10 `RCH-2039`'s test: a dropdown's option, a date, a number) is the starting value, any other result (nothing,
a mask, an error, a value the kind cannot hold) leaves `default` in force. A list reads as its values joined by commas (a `multi-select`'s
starting choices). A request's value always wins. `initial` and `label` read no `ctl.<id>` (`RCH-2034`: they are read before the controls are
known); a field's `initial` in a table's form, or on a `password`, is `RCH-2058`. A field's `default` (a value, or `=<expression>` over
the other fields) is as it was; a form field's `initial` is evaluated before `default`, which applies only to a field left without a value.
The compiler checks each `initial` expression and `label` template (`RCH-2101`).

**Contract.** A view with a control of kind `text` speaks contract 1.5 (`ControlView.kind` takes the word `text`); a painter of an older
contract ignores a control kind it does not know, as it does any addition. Nothing else changes in the ViewModel: the starting value is
`ControlView.value` and the rendered label `ControlView.label`.

The `core/entry-form@1` fragment takes the same per-field keys (`default`, `initial`, `placeholder`, `pattern`) and, at level 1.4, the types
of 2.11.13 (a `password`, `checklist`, `radio`, `code` field). Conformance: `sutra/level-1-4/controls-and-form-starts`,
`problem/level-1-4-controls-and-form-starts`.

#### 2.11.22 Landmarks, a submit for the controls, a table's caption and its declared row actions [since 1.4]

**Grammar.** Five additions, all level 1.4's; below it a landmark, a submit and a caption are refused with the words of the level (`RCH-2008`) and a `code` with `${` is text as written.

| Key | Where | Meaning |
|---|---|---|
| `landmark: { role, label }` | any panel (a `group` too, which is how a region of a page is named) | a named region for assistive technology: `role` one of `navigation`, `region`, `form`, `search`; `label` the accessible name, a template over the panel's context (`"Pages of ${$.section.name}"`), 1 to 200 characters |
| `submit: { label }` or `submit: [ { label, controls: [ids] } ]` | the top of the Sutra, beside `controls:` | the controls apply on a button, not live: their values are applied when the button is pressed or Enter is pressed in one of them. The mapping is one button for every control; the list is one button for each group of controls (a search form and a second form beside it), each control named once (`RCH-2034`). `label` a template, 1 to 60 characters; at most 6 buttons; a Sutra with no controls cannot have one (`RCH-2034`) |
| `caption` | a `table` or `ladder` | the table's own accessible caption, a template, which may differ from the panel's title |
| `code` | any panel but an `alert` | the short code at the heading's right is a template over the panel's context (`"${count($.items)}"` says a count), the words as written when it cannot be rendered; below 1.4 it is as written |
| `row-actions` (2.11.10) | a `table` or `ladder` | as before, and now also the Actions column of a table in which no row shows one (`Table.rowActions`) |

A landmark with an unknown role, without a label or with another key is `RCH-2029` (`RCH-2011` for the key); the label, a caption, a code and a submit's
words are checked as templates (`RCH-2101`).

**Contract.** A view carries `PanelView.landmark` (`{role, label}`, the label rendered), `ViewModel.submit` (`[{label, controls?}]`, the labels rendered, `controls` absent when the button applies every control; left out when
the Sutra has none or no controls), `Table.caption` (rendered) and `Table.rowActions` (true when the panel declares `row-actions` and no row
carries any (no rows, or none the viewer may see); left out otherwise). All four are contract 1.5. A painter draws the landmark as the element or role of that name (a `navigation` as `nav`, a `form` as
`form`, a `search` as a `search` region, a `region` as a labelled `section`), a submit as one button after the last control it applies (those values are held
by the painter and sent on it and on Enter in one of them), the caption as the table's `caption` and the Actions column header when `rowActions` is true.
A painter of contract 1.4 is refused a table that declares row actions (`RCH-5004`) and is given the rest cut: no landmark, no caption, no submit.

Conformance: `sutra/level-1-4/landmarks-submit-captions`, `problem/level-1-4-landmarks-submit-captions`.

### 2.12 Generated Sutras: what a model may write [since 1.4]

A **generated Sutra** is one a model wrote and a host accepts through a GenUI path (the kit's `check_sutra` and `publish_ui`, a host's
own check of a streamed answer). It is a fragment of someone else's page, so it describes a body and never a page. The accepting host
checks these rules **before** the compiler runs and answers with the kit's codes (`RGK-…`, a host's codes, 6.2), each a problem in the
shape of 6.1 with its JSON Pointer; every host that accepts generated Sutras gives the same codes.

| A generated Sutra | Rule | Code |
|---|---|---|
| `args:`, `group` (with or without `each`), `prose`, `alert` and `core/page-state`, `icon:` names, the table `search` key, timelines, `row-actions:`, a cell's `sub`, a cell's route link and a route `anchor`, `plural()`, `string()`, `join()`, `string_agg()`, the form fields of 2.11.13, `requires` (2.11.15), `brand.name` | allowed, checked by the compiler as for any Sutra | |
| `image` | allowed with a handle the host offered to the model; any other handle resolves to nothing (2.11.7) | |
| route links (a column's too, and with an `anchor`) | allowed for routes the host offered to the model; any other is dropped by the host (2.11.8) | |
| a `page:` block, with any key | refused: the page belongs to the host that shows the answer | `RGK-131` at `/page` |
| a chrome (shell) mode: `page.chrome`, or a mode asked for with the publish request | refused: the host decides its own chrome | `RGK-132` at `/page/chrome` |
| `overlays:`, and the effects `open` and `close` | refused: a generated answer opens nothing over its host | `RGK-133` at the key or the effect |
| a host kind: a panel kind that a profile or a module registers (7.4, Translation 3.21), not one of Core's (2.3, 2.11) | refused: it mounts the host's own component | `RGK-134` at the panel's `kind` |

The refusals do not depend on the level the generated Sutra declares, and a fragment a generated Sutra uses is checked the same way
after expansion. `RGK-130` (text that looks like markup or script) is unchanged: Markdown in a `prose` text is not markup, raw HTML is.

#### 2.12.1 Generated applications [since 1.10]

From level 1.10 (2.18) a host may accept a **generated application**: an application document and its pages that come in together, are
checked whole by `checkApp` (2.18.1) and by the rules below, and are kept only as the host decides. A single generated body keeps every rule
of 2.12 unchanged; each widening below is a rule of the application path, not an exception, and applies only to a document that comes in as an
application.

| Rule of 2.12 or of the kit | In a page of a generated application | Why it is safe |
|---|---|---|
| `RGK-131` a `page:` block refused | a page may write `page.title`, `page.breadcrumb` (page links of its own application only) and `page.notices`; `page.tools` only with the effects this table allows; `page.section` stays refused | the host still owns the chrome; these are asks the host may ignore |
| `RGK-132` a chrome mode refused | unchanged | the host decides its chrome |
| `RGK-133` `overlays:`, `open`, `close` refused | allowed, at most 4 overlays a page | an overlay draws inside the page's own box; it opens nothing over the host |
| `RGK-134` a host kind refused | unchanged | – |
| `RGK-135` a link or address written by hand | `go` and page links to pages of the same application allowed; route links still only to routes the host offered | a page of the application is known to the checker; no address is written |
| `RGK-103` too many panels | per page: 60 panels; per application: 12 pages (site settings below the language limits of 2.18.1) | – |
| `RGK-140` too many attempts (3 per Sutra) | 3 checks per page, 24 rounds per application | – |
| `host:` effects | only action contracts offered to this person, named in the application's `actions:` | a model invokes nothing the person was not offered; the host's confirmation and front door still decide |
| `RGK-110` rows written by the model | unchanged (at most 200 constant rows; never official rows) | – |
| an answer is ephemeral, for its author, for 24 hours | unchanged for the application; saving or sharing it is a proposal a person decides | – |

The refusals of the application path, each a problem in the shape of 6.1 with its JSON Pointer:

| Code | Refusal |
|---|---|
| `RGK-201` | an application construct (`app:`, `go`, `fire`, a page's `on:`) in a generated body that is not part of an application |
| `RGK-202` | an application over the site's limits: pages, panels a page, overlays a page, rounds |
| `RGK-203` | a `host:`, `flow.action` or `form.action` naming an action contract not offered to this person |
| `RGK-204` | a write without a contract: an editable form or a flow without `action`, a `host:` that is not a contract |
| `RGK-205` | `optimistic: true` in a generated form (the server's answer paints) |
| `RGK-206` | a `what-if` computation not offered to this person, or a `preview` over the site's expression budget |
| `RGK-207` | `remember: user` in a generated application's state before the application is approved (an ephemeral application keeps nothing across sign-ins) |
| `RGK-208` | an `export` in a generated page where the site turned exports off for generated applications |
| `RGK-209` | a Sutra's own `confirm:` on an action whose effects invoke a write contract (2.18.9): model-written words never sit on a confirmation |

`RGK-210` and above belong to later levels and are defined with them: `RGK-210`, `211` and `214` with level 1.11 ([LEVEL-1.11.md](LEVEL-1.11.md) 2.19.10, which also widens `RGK-134` to the `el.*` kinds), `RGK-212`..`214` with level 1.12 ([LEVEL-1.12.md](LEVEL-1.12.md) 2.20.9), `RGK-250`..`254` with level 1.13 ([LEVEL-1.13.md](LEVEL-1.13.md) 2.21.15).

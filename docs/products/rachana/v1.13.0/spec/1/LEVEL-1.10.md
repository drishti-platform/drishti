<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.10, applications

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.18 of its document model, kept in a file of its own so
that each file stays readable. Every convention, section number and code of SPEC.md holds here; "2.8 item 4" names a section of SPEC.md,
"2.11.5" a section of [LEVEL-1.4.md](LEVEL-1.4.md), "2.18.x" a section of this file. Its machine forms are [app.schema.json](app.schema.json),
[action-contract.schema.json](action-contract.schema.json), and its additions in the generated [sutra.schema.json](sutra.schema.json) and
in [viewmodel.schema.json](viewmodel.schema.json) (2.18.11); its cases are the level 1.10 suites of `conformance/1/` (2.18.15).

### 2.18 Level 1.10: applications [since 1.10]

Level 1.10 lets a set of Sutras be **one working application**: several pages, the navigation between them, values the pages share, events
one page sends another, wizards and workflows whose status the server keeps, tables and grids that send changes, and what-if screens whose
answers the server computes. It adds no code and no second way to draw: every page is still a Sutra, painted by the one painter.

**The split that every item keeps** (2.11): the host owns its chrome, its addresses and every decision; a Sutra and an application document
only **ask**. The server computes, checks and stores; the painter draws, holds what the reader types until it is sent, and hands every effect
that leaves the page to its host. Nothing in this level lets a document write a figure, reach a table it was not given, or run a host action
the host did not offer.

**What is new.** One document kind (the application document, 2.18.1); one top-level key of a Sutra (`app:`, 2.18.2) and one of a page of
an application (`on:`, 2.18.4); the six effects the effect list reserved since 1.2 (`go`, `submit`, `refresh`, `fire`, `export`, `copy`,
2.18.3); one panel kind (`flow`, 2.18.5); keys added to existing constructs (a route link's `page`, 2.18.3.1; a form rule's `when` and a
field's `when`, 2.18.6; a form's `action` and `optimistic`, and `form:` on a `grid`, 2.18.7; a data entry's `what-if`, 2.18.8); and the codes
`RCH-2140`..`2157` (2.18.13; `2158` and `2159` are reserved). Every name of this section has `since: 1.10`.

**Nothing here changes a Sutra of level 1.0 to 1.9**: the same text gives the same compile result, byte for byte (7.2 rule 2; the reading
proof is 2.18.14). A name of this section in a Sutra that declares a lower level is `RCH-2008` with the usual words (2.1 rule 4), with one
exception kept for the conformance suite's sake: the six effects of 2.18.3 stay `RCH-2023` below 1.10 with the words they have today ("the
effect 'go' comes with a later step of the effect list; this level has set, toggle, clear, notify, host"), because the suite pins that
answer (`problem/state`), as it did for `open` and `close` below 1.4 (`problem/levels-1-4-b`).

**One way per job.** Where an earlier level already says a thing, this level reuses it and says so: an overlay is still the dialog of a
page (2.11.5); a selection is still `select` and `row-click` with state (2.8, 1.3); a form's fields, steps, draft, rules, hints and answer
are still the form's (2.8 item 5, 2.11.13, `FormAnswer`), and a flow is written in the form's grammar (2.18.5); a row's buttons are still
`row-actions` (2.11.10); a host action is still `host:` (2.8 item 4), now checked against the action's published contract (2.18.9); a
page's arguments are still `args:` (2.11.1); live data is still level 1.5's live entries; a trigger's value is always an effect list.

#### 2.18.1 The application document [since 1.10]

An **application document** is one YAML document in a file named `<name>.app.yaml`. Its header key is `app:` in the place of `sutra:` (as a
fragment's is `fragment:`, 2.5), so the kind of a file is read from its header, never from its name alone; a `.sutra.yaml` file is still one
screen (2.1 rule 1). It describes what the application is made of and what it asks of the host; it holds no panel. An application as an
artifact is a folder: `<name>.app.yaml`, its pages as `pages/*.sutra.yaml`, and the host's lock of what they use.

```yaml
rachana: 1.10
app: limit-breaches
version: 1
title: Limit breaches
doc: { summary: "Find a limit breach, look into it, propose an action and have it approved." }
requires: [ limits.read ]
start: list
pages:
  list:    { sutra: breach-list@1, title: Breaches }
  detail:  { sutra: breach-detail@1, title: Breach }
  act:     { sutra: breach-action@1, title: Propose an action, requires: limits.propose }
  approve: { sutra: breach-approval@1, title: Approvals, requires: limits.approve }
nav:
  - { label: Work, entries: [ { page: list }, { page: approve, label: "Waiting for me" } ] }
state:
  desk: { type: text, remember: user, doc: "The desk the reader works on" }
events:
  breach-changed: { id: text, status: text }
actions: [ limits.propose-action, limits.approve, limits.reject ]
```

**Grammar.** The keys, in any order after `rachana:`:

| Key | Req. | Type | Default | Meaning |
|---|---|---|---|---|
| `rachana` | yes | `1.10` or later | | the level (2.1 rule 4, read as written: `1.10` is ten); an application document below 1.10 is `RCH-2008` |
| `app` | yes | text matching `[a-z][a-z0-9-]{1,63}` | | the application's name (`RCH-2020`); `name@version` identifies it |
| `version` | | integer 1..2³¹−1 | `1` | as a Sutra's |
| `title` | | template over the application's state | the name | what the host's chrome calls it |
| `doc` | | mapping | | the doc block (2.9); `summary` required for an application a library or a pack ships (`RCH-2055`) |
| `requires` | | list (≤ 8) of permission names | `[]` | what a reader must hold, every one, to open the application at all (2.8 item 8: a dotted name) |
| `pages` | yes | mapping id → page (1 to 40) | | the pages (below) |
| `start` | | a page id | the first page written | the page the application opens on |
| `nav` | | list (≤ 12) of sections or entries | every page, in written order | the navigation the host draws in its own chrome (below) |
| `state` | | mapping id → `{type, default?, remember?, doc?}` (≤ 40) | `{}` | values every page of the application shares (below) |
| `events` | | mapping name → payload (≤ 16) | `{}` | the events a page may send the others (2.18.3.4); a name matches `[a-z][a-z0-9-]{0,31}` and is not `enter` |
| `actions` | | list (≤ 64) of action names | `[]` | the action contracts the application uses (2.18.9); a page names no other |
| `libraries` | | list of `name@major` | `[]` | as a Sutra's (2.5); the pages' own `libraries:` must be among them |

A page is `{ sutra, title?, args?, requires?, icon? }`: `sutra` the page's Sutra as `name@version` (resolved by the host's resolver, as a
fragment is, never by an address); `title` a template over the application's state (default: the page Sutra's `page.title`, then its title);
`args` fixed values of the page's own arguments, a mapping name → literal (the page reads them as `args.<name>`, 2.11.1, and a link cannot
change them); `requires` one permission (a reader without it does not see the page in the navigation, and a request for it is refused,
`RCH-5001`); `icon` an icon name (2.11.7). A page id is written as a state id is (2.8 item 1).

A **nav entry** is `{ page, label?, icon?, args?, when? }`: `label` a template (default: the page's title), `args` values for the page's
arguments as expressions over the application's state, `when` an expression over the application's state (false: the entry is left out). A
**nav section** is `{ label, icon?, entries }` with 1 to 12 entries and no section inside it. Every expression and template of an
application document reads only the application's state, as `app.state.<id>` (no `$`, control, row or argument: `RCH-2101`). A page no
entry names is still a page of the application (a detail page reached by `go`); the host decides how it draws the navigation (a rail, tabs,
a menu) and its addresses.

**Navigation as the reader gets it.** Without `nav:` the navigation is **one section without a label** holding every page, in written order.
A bare entry written at the top of `nav:` (not inside a section) is **a section of its own** holding that one entry, without a label; two
bare entries one after the other are two sections, never merged. A section that has no entry left once the reader's permissions and the
entries' `when`s are applied is **left out**, not drawn empty. When the page `start` names (or the first page written) is one the reader may
not use, the application opens on the **first page in written order the reader may use**; when there is none, the application is not offered
to that reader (`RCH-5001`), as when the reader lacks the application's `requires`.

**Application state.** `state:` has the shape of a Sutra's (2.8 item 1) plus `remember`: `session` (default: kept while the reader's
sign-in lasts, across the application's pages) or `user` (kept for the reader by the host's view-state store, across sign-ins). An id is
read in every page as `app.state.<id>` and written by the effects of 2.8 item 4 naming `app.state.<id>` as their state (2.18.2). The ids of
the application's state and of a page's own `state:` are separate names (`state.<id>` and `app.state.<id>`), so one never hides the other.
A page's own state keeps 2.8 item 1 unchanged: `remember` there is still `RCH-2023`; remembered values live in the application's state only.
**Application state is reader input**, exactly as a page's state is: what the reader picked, never a right and never a figure. A host never
grants anything because of a value of it, and a server never takes it as data.

**The bind and the host.** The host reads the application document through its `AppResolver` (memory, a folder, a library or a pack; never
the network), checks it, and builds its navigation from it **per reader**: a page whose `requires` the reader lacks is not offered, a nav
entry whose `when` is false is left out, and an application whose `requires` the reader lacks is not offered at all. The host keeps the
application state per reader (per sign-in for `session`) and hands the values the page reads to each bind, as `app.state.<id>=<text>`
(beside `state.<id>`, 2.8 item 3); a value that does not fit its type is ignored and the default stands.

**Compile result.** `compileApp` gives an `AppView` (contract 1.10) for the host's shell: `{name, version, title, start, pages: [AppPage {id,
sutra, title, args?, requires?, icon?}], nav: [NavSection {label?, icon?, entries: [NavEntry {page, label, icon?, args?}]}], state:
[AppStateDecl {id, type, default?, remember}], events: [{name, payload}], actions: [names]}`, texts rendered for the reader and every entry the
reader may not use already left out. A page's own compile result is a `ViewModel` as always (2.18.2).

**The whole-application check.** `checkApp` reads the application document **and every page it names** and answers the problems of each
in one list (each problem's `file` names the file it is in). Beyond each file's own checks it holds: every page resolves (`RCH-2141`);
every page's Sutra declares `app:` with this application's name, at the application's level (`RCH-2141`); each page's fixed `args` are
arguments the page declares, of their types (`RCH-2141`); every `go` and page link names a page of the application with arguments the target
page declares and the types they have, and gives every argument the target requires that the application does not fix (`RCH-2144`); every
action a page names is in `actions:` (`RCH-2154`); and an event some page listens to that no page fires is the warning `RCH-2156`. Each page
is compiled **against this application**, whatever its own `app:` names: a page that names another application gives the one `RCH-2141` on
the application document (the page does not belong to it), never also an `RCH-2155` from the page's own compile.

**Errors.** `RCH-2140` an application document that cannot stand: a key of a screen (`panels`, `controls`, `data`, `strip`, `layout`,
`overlays`, `page`, `args`, `let`, `functions`, `keys`, `phone`, `refresh`, `on`) in it, no `pages`, more than 40 pages, a `start` that is not
a page, or `app:` and `sutra:` in one file. `RCH-2141` a page entry that cannot stand (its `sutra` is not `name@version`, it does not
resolve, a key it does not take). `RCH-2142` a nav entry or section that cannot stand (a page it names is not one, a section inside a section,
more entries than allowed). `RCH-2143` application state that cannot stand (a `remember` word outside `session` and `user`; the shape rules
of 2.8 item 1 keep their codes: `RCH-2023` a type, `RCH-2020` a default, `RCH-2012` more than 40). `RCH-2145` an event name that does not
match its pattern or is `enter`, a payload field type outside the list of 2.18.3.4. `RCH-2130` `app:` as a header in a fragment, a block or a
library's fragment file. `RCH-2024` a page id or event name written twice; `RCH-2011` an unknown key.

#### 2.18.2 A page of an application: `app:` in a Sutra [since 1.10]

**Grammar.** A Sutra's top-level `app: <name>` says it is a page of the application of that name. Membership is written twice on purpose:
the application document lists its pages and each page names its application, so that a page compiles alone (its `go`, its state and its
actions are checked against the application) and `checkApp` holds the two together (2.18.1). A screen two applications need is a fragment.

**What it opens.** In a Sutra that declares `app:` and only there:

1. `app.state.<id>` reads the application's state in any expression (a field named `app` is then read as `$.app` or `@.app`, as for
   `state`, 2.8 item 2); an id the application does not hold does not compile (`RCH-2101`, naming the ids it holds). A function's body and a
   typed fragment may not read it (`RCH-2101`, `RCH-2117`), as for `state`.
2. The effects `set`, `toggle` and `clear` (2.8 item 4) take `app.state.<id>` where they take a state id: `set: { state: app.state.desk, to:
   "@.desk" }`. A state the application does not hold is `RCH-2020`, as for a screen's.
3. The effects `go` and `fire` (2.18.3), a route link's `page` (2.18.3.1) and the page's `on:` (2.18.4).
4. `host:`, `form.action`, `flow.action` and `what-if` name only actions in the application's `actions:` (2.18.9).

The page is otherwise an ordinary Sutra: it keeps its `args:`, `page:`, `state:`, `overlays:`, controls and panels with every rule of its
level. The compile reads the application document through the host's `AppResolver` to check the first four items. In a Sutra of 1.10 that
declares no `app:`, `app.x` is a field path as at every earlier level (2.18.14).

**Compile result.** `ViewModel.app`: `AppRef {name, version, page}` (contract 1.10), `page` the page's id in the application. The application
state the page reads is listed in `ViewModel.state` beside its own, each with the id `app.state.<id>` and `remember` (`StateView.remember`,
contract 1.10; absent for the page's own state); `reads` as before.

**Errors.** `RCH-2155` `go`, `fire`, a page link or a page's `on:` in a Sutra that declares no `app:` ("'go' opens a page of an application:
this Sutra declares no app: (a page of the host is opened by a route link)"), and a page whose application the host cannot resolve ("this
page belongs to the application 'limit-breaches', which this host does not have"); `RCH-2020` `app:` that is not a name; `RCH-2130` `app:` in
a fragment, a block or a library file (a page belongs to an application, a fragment does not).

#### 2.18.3 The six effects [since 1.10]

Level 1.2 reserved them in the closed list of the effect list (2.8 item 4); level 1.10 builds them. Each is one mapping of the list, takes
`when:` as every effect but `set: <control>` does, and is evaluated where the list is (a row's, a mark's, a form's, a flow's, an action's,
a control's; a page's `on:` takes only the effects of 2.18.4). Each reaches the view as an `EffectView` whose `do` is the effect's name
(contract 1.10). A painter **runs none of them itself** except `copy`: it hands `go`, `submit`, `refresh`, `fire` and `export` to its host,
which decides, exactly as it hands `host:`.

##### 2.18.3.1 `go`: open a page of the application

```yaml
on: { row-click: [ { set: { state: app.state.desk, to: "@.desk" } }, { go: detail, args: { id: "@.id" } } ] }
```

`go: <page>` names a page of the application (2.18.1); `args:` maps the target page's argument names to expressions (read as the list's
other values are: `@` the row for a row's list, `event` for a form's); `target:` is `same` (default) or `new` (a new tab or window, where the
host has one). The host opens the page with those arguments, keeps them in the address under names of its own, and writes the application
state the page reads into its bind; the current page's own state and overlays end with it. An argument that is masked or fails is left out;
the target page then treats it as not given (2.11.1: its default, or `needs-args`).

**A page link in a cell** (master–detail made linkable): a route link (2.11.8) takes `page:` where it takes `route:`, with the same `args`,
`target` and `anchor`: `{ label: Breach, bind: "@.id", link: { page: detail, args: { id: "@.id" } } }`. It is accepted at every site a route
link is (a column of a `table` or `ladder`, a breadcrumb entry, an `alert` link, an `image`, a prose address `page:detail?id=7`). `route` and
`page` are never both written (`RCH-2136`).

**Compile result.** `EffectView {do: go, page, args?, target?}`, the arguments evaluated to text; a page link is `RouteRef {page, args?,
target?, anchor?}` (`RouteRef.page`, contract 1.10). The host turns the page into its address.

**Errors.** `RCH-2144` a page the application does not have (the message names those it has), an argument that is not a name with an
expression; `RCH-2029` a `target` word outside its list; `RCH-2136` a page link with both `route` and `page`; `RCH-2155` outside a page of an
application. Arguments the target page does not declare, or one of the wrong type, are found by `checkApp` (`RCH-2144`), since the target
page is another file.

##### 2.18.3.2 `submit`: send a form or a flow from elsewhere

`submit: <panel>` names a `form` panel or a `flow` panel (2.18.5) of the same page, or of an overlay of the page: it acts as the panel's own
submit button (a head tool "Save" over a long form). The panel's checks run first; a refused form runs nothing and its problems are shown at
the form (2.8 item 5); a sent one runs the panel's own `submit` list and its `FormAnswer` comes back as always (2.11.13). A list that holds
`submit` runs the effects after it only once the answer's `outcome` is `sent`. A flow is sent only from its last shown step (2.18.5).

**Compile result.** `EffectView {do: submit, panel}`. **Errors.** `RCH-2146` a panel that is not a form or a flow of the page (the message
names those it has), a `submit` in the list of the panel it names (it would send itself again), or a `submit` in a typed fragment.

##### 2.18.3.3 `refresh`: read data again

`refresh: page` reads every data entry and panel of the page again; `refresh: { panels: [ids] }` the named panels (each with the entries it
reads), `refresh: { data: [names] }` the named `data:` entries and every panel that reads them. The host asks its server again with the same
bind (state, arguments and controls as they stand); nothing is computed in the painter. A live entry (1.5) needs no refresh and is left
alone. A list that holds `refresh` after a `submit` reads the data after the answer, so a sent change shows as the server keeps it.

**Compile result.** `EffectView {do: refresh, scope, names?}`: `scope` `page`, `panels` or `data`. **Errors.** `RCH-2147` a panel or entry
the page does not have (the message names them), an empty list, a shape other than these three.

##### 2.18.3.4 `fire`: send an application event

`fire: <event>` with `with: { <field>: <expression> }` sends an event the application declares in `events:` (2.18.1) to every page of the
application that is open **for the same reader**, this one included; a page listens to it in its `on:` (2.18.4). Changes other readers make
reach a page through live entries (1.5) or `refresh`, never through events. A payload is a record of the fields `events:` declares, each
`text`, `number`, `boolean`, `date` or `list` (as state types, 2.8 item 1); every field is given (an expression that fails or is masked
gives an empty value: `null` in the payload, for every type, and empty text where a template renders it); no other field is given. An event carries values the page already holds, never rows: at most 16 fields and 4 KB of
text once evaluated (a longer payload is not sent, and the host says so in its log). An event is a notice between pages of one reader's
screen, not a message to the server or to another reader.

**Compile result.** `EffectView {do: fire, name, payload}`, the payload evaluated. **Errors.** `RCH-2145` an event the application does not
declare (the message names those it declares), a field it does not declare, a declared field not given; `RCH-2155` outside a page of an
application.

##### 2.18.3.5 `export`: the server writes a file of a panel

`export: { panel: <id>, format: csv | xlsx | pdf, name?: <template> }` asks the host for a file of a panel's data **as the server holds it**
for the reader (masks, row rules and the panel's `where` applied by the server), never of what the painter shows; `name` is the file's name
without its ending (default: the page's title and the date). A panel that reads a what-if entry (2.18.8) exports its scenario figures with
the scenario mark in the file's head; a preview (2.18.8) is never exported. The host decides whether the reader may export at all
(`requires` on the action that holds the effect answers it as always). Rows leave a page this way only: the server writes them.

**Compile result.** `EffectView {do: export, panel, format, fileName?}`, `fileName` the `name` rendered. **Errors.** `RCH-2148` a panel the
page does not have, a panel kind with no data (`markdown`, `prose`, `image`, `alert`, `group`, a host kind), a `format` word outside its list.

##### 2.18.3.6 `copy`: put words on the reader's clipboard

`copy: <template>` renders the template over the list's context (a row's, the screen's) and the painter writes the text to the reader's
clipboard on the reader's own gesture (a click, a key); the template's result is at most 10,000 characters: the compile gives the **whole** rendered text in `EffectView.text`, and the
**painter** cuts a longer one to 10,000 characters and says so. It is the one effect a painter runs itself. Copy is text only: rows of a panel are exported, not copied (2.18.3.5).

**Compile result.** `EffectView {do: copy, text}`. **Errors.** `RCH-2148` a value that is not a template (a mapping, a list); a template is
checked as every template (`RCH-2101`).

#### 2.18.4 A page's `on:`: entering the page and hearing an event [since 1.10]

**Grammar.** A page of an application (2.18.2) takes a top-level `on:` mapping a trigger to an effect list (2.8 item 4). The triggers are
`enter` (the page has been opened and its first bind painted; `event` is empty) and the name of every event the application declares
(`event.<field>` reads the payload). A page hears its own `fire`. The list is evaluated over the screen (no row).

**`event.<field>` is typed.** In `on.<event>`, `event.<field>` reads a field of the payload the application declares for that event
(2.18.1 `events:`), with the declared type; a field the event does not declare is `RCH-2145` ("the event breach-changed carries id, status:
'event.colour' is not one of them"). `enter` carries no event: any `event.<field>` under `enter` is `RCH-2145`. `event` is therefore a
reserved field id in a form or flow of a 1.10 Sutra (2.18.6).

**Who evaluates the list: the bind, for one trigger.** `ViewModel.on.<trigger>` is evaluated by the bind (its `when`s, its values), never by
the painter. A bind made without an event evaluates every list with an empty `event`, so only its `on.enter` means anything. The contract
between painter and host is:

1. On the first bind of a page the painter runs `on.enter` of that answer, once, and nothing else of its `on`.
2. When a declared event comes (a `fire` of this page or of another page of the application, for the same reader), the painter hands
   `{name, payload}` to its host; the host binds the page again **with that event** (a `fire` case step `{event, payload}`, FORMAT 5.15) and the painter
   runs only `on.<name>` of **that** answer.
3. A painter never runs `on.<name>` of a bind made without the event: its `when`s over `event.<field>` were evaluated over an empty event
   (`event.id == args.id` would drop the effect, `event.status != 'draft'` would keep it), so that list says nothing about the event.

**Only what no gesture needs.** A page's `on:` runs because data arrived or the page opened, not because the reader did something; an action
or a navigation started that way could run unseen, and `go` or `fire` there could loop. So a page's `on:` takes only `set`, `toggle`,
`clear`, `notify`, `refresh`, `open` and `close`. `go`, `fire`, `submit`, `host`, `export` and `copy` there are `RCH-2157`; `set: <control>`
is `RCH-2012`. Every other effect list (a row's, a mark's, an action's, a control's, a form's, a flow's `next`, `back` and `on:`) is started
by the reader's gesture and keeps the full list.

```yaml
on:
  breach-changed: [ { refresh: { data: [ breaches ] }, when: "event.status != 'draft'" } ]
  enter: [ { set: { state: app.state.desk, to: "args.desk" }, when: "args.desk != ''" } ]
```

**Compile result.** `ViewModel.on` (contract 1.10): trigger to `[EffectView]`, evaluated for the trigger the bind was made for (above).
**Errors.** `RCH-2145` a trigger that is neither `enter` nor an event the application declares, an `event.<field>` its event does not
carry (any under `enter`); `RCH-2157` an effect of the list above; `RCH-2155` `on:` at the top of a Sutra of 1.10 that declares no
`app:`; below 1.10 the key is `RCH-2008` (2.1 rule 4).

#### 2.18.5 Flows: the panel kind `flow` [since 1.10]

A **flow** is a form in steps that a reader walks through, with a draft the server keeps and a status the server owns: a wizard, a request,
an approval. It is one form, written in the form's own grammar (2.8 item 5, WRITING_SUTRAS 11): one flat list of fields, each naming its
step, one set of rules and hints, one draft, one send, one `FormAnswer`; its steps divide it. A form of one step is a `form` panel: a flow of
one step is refused, so each job has one construct. The four flow kinds of level 1.3 (`spans`, `sequence`, `thread`, `board`) draw rows that
flow; the panel kind `flow` is a form in steps. The names share a word and nothing else (`FlowOptions` of 1.3 and `FlowPanel` of this
section are different records).

```yaml
- id: propose
  kind: flow
  flow:
    action: limits.propose-action
    key: "args.id"
    steps:
      - { id: what, label: What happened }
      - id: action
        label: Action
        rules:
          - { rule: "new_limit > $.breach.limit", message: "A new limit is above the current one", fields: [ new_limit ], when: "kind == 'raise-limit'" }
      - id: review
        label: Review
        panels:
          - { id: summary, kind: kv, fields: [ { label: Cause, bind: "flow.values.cause" }, { label: Action, bind: "flow.values.kind" } ] }
    fields:
      - { id: cause, label: Cause, type: enum, options: [ market-move, new-trade, limit-change, data-error ], required: true, step: what }
      - { id: note, label: Note, type: textarea, max-length: 2000, step: what }
      - { id: kind, label: Action, type: radio, options: [ reduce, hedge, raise-limit ], required: true, step: action }
      - { id: new_limit, label: New limit, type: money, currency: USD, when: "kind == 'raise-limit'", required: true, step: action }
  submitLabel: Send for approval
  on:
    submit: [ { fire: breach-changed, with: { id: "args.id", status: "'submitted'" } }, { go: detail, args: { id: "args.id" } } ]
```

**Grammar.** `kind: flow` requires `flow:` (`RCH-2022`) and accepts the common panel keys, `submitLabel`, `cancelLabel`, `initial` (as a form
panel's, 2.8 item 5) and `on:`. `flow:` takes the keys a form panel's `form:` takes, with their meaning (`fields`, `steps`, `rules`, `hints`,
`title`, `roles`; a field's `step` names one of `steps`, the first step when it names none), and adds:

| Key | Req. | Type | Meaning |
|---|---|---|---|
| `steps` | yes | list (2 to 12) of steps | in order; a step is the form's `{id, label}` and, in a flow, also takes `when`, `panels`, `rules`, `next`, `back` (below) |
| `fields` | yes | list (≤ 60) of form fields | the form's fields (2.11.13), flat, each naming its `step` |
| `action` | | an action name (2.18.9) | the write contract the sent flow goes to; without it the flow raises `submit` for its `on:` only, as a form panel does |
| `key` | | expression over the screen | what the flow is about (a breach's id): the draft and the status are kept per flow, key and reader; without it one draft per flow and reader |
| `readonly-when` | | list of status words | the statuses in which the reader sees the values and cannot change them (default `[submitted, approved, rejected]`) |
| `cancel` | | `keep` or `discard` | what a cancel does with the draft (default `keep`): `discard` has the host's server throw the draft away |

A **step of a flow** is `{ id, label, when?, panels?, rules?, next?, back? }`: `id` unique in the flow (as the form's steps, `RCH-2058`);
`label` a template; `when` an expression over the screen and the values typed so far (`flow.values.<field>`; false: the step is skipped and
its fields are neither asked nor sent, their values dropped); `panels` panels shown in the step (no `flow`, `form` or `live` inside); a step
that no field names has panels (`RCH-2149`); `rules` form rules checked when the reader leaves the step forward; `next` and `back` effect
lists run when the reader leaves the step forward (after its rules pass) or back. The last step has no `next`: its forward button is the
send (`submitLabel`). A drawer form's `steps` (a table's `new: drawer`) are unchanged at 1.10: `{id, label}` only.

**Reading.** Inside a flow panel (its steps' templates, `when`s, rules and panels, and its `on:` lists) `flow.values.<field>` is the value typed
so far, `flow.step` the current step's id, `flow.status` the status the server gives (below) and `flow.key` the key's value. A field id is read
bare inside a rule, as in a form's rules. Outside its panel `flow` is a field name as before.

**The draft.** What the reader types is the form's draft (2.8 item 5): the painter holds it, the host keeps it on its server per flow, key and
reader (as a form's draft is kept), and the bind gives it back, so a reader who leaves and comes back finds the step and the values. A step's
`rules` and each field's own checks run when the reader leaves the step forward; every rule of every shown step and the flow's `rules` run
again at the send, and **the server checks everything again** (2.18.6): the painter's checks only spare the reader a round trip.

**The status.** The server owns it, and its words are closed at this level: `draft` (nothing sent), `submitted` (sent and accepted),
`approved`, `rejected` (decided by a person, on another page or by the host's own approvals). A painter treats the word as an open set (4.15
rule 3), so a later level may add words. Nothing in a Sutra writes it (`RCH-2150`); a decision is not a construct of Rachana but a write
contract like any other, named by `host:` on an ordinary page (2.18.9). The host gives the status with the draft at each bind, and with the
answer to a send (`FormAnswer.status`). In a status of `readonly-when` the flow shows every shown step's values read only, with the status, and
offers no send. **The server refuses a send in any status but `draft` or `rejected`**, whatever `readonly-when` says, and the host's own
`readonly` always wins. A send goes to `action` through the host's front door for writes, confirmed by the host as every write contract is
(2.18.9): the person's rights, reasons and approvals apply there, never in the painter.

**Triggers.** `submit` (after the send is accepted: `outcome: sent`), `cancel` (the reader leaves without sending; the draft is kept or thrown
away as `cancel:` says, then the list runs) and `step` (the reader arrived at a step; `event` is its id). Each is an effect list, as every
trigger is.

**Compile result.** `PanelView.kind` `flow`; the form itself (fields, rules, hints, steps) in `PanelView.form` as a form panel's; `PanelView.data`:
`FlowPanel` (contract 1.10), `FormPanel`'s fields (`values`, `submitLabel?`, `cancelLabel?`, `on?`) plus `{action?, key?, status, step,
readonly, cancel?, steps: [FlowStep]}`, where `FlowStep` is the form's step (`id`, `label`) plus `{shown, panels?: [PanelView], next?, back?}`:
`status` from the host (`draft` when it gives none), `step` the current step (the draft's, else the first shown), `shown` false for a skipped
step, `values` the draft as a form's (a password `null`), `readonly` true in a status of `readonly-when`, `cancel` written only when `discard`,
a step's panels bound as a form's are. A painter draws the flow with the form's painter (a stepper and one step at a time), never decides which
steps are shown (`shown` says so; it reads again after each step through `ScreenWire.submit` with the draft) and sends through its host.

**Errors.** `RCH-2149` a flow that cannot stand: fewer than 2 or more than 12 steps, a step no field names and with no panels, a key a step does not take
(`fields` inside a step among them: a flow's fields are the form's one flat list), `next` on the
last step, a `flow`, `form` or `live` panel inside a step, `readonly-when` with a word outside the four, `cancel` outside `keep` and `discard`.
The form's own checks keep their code: a field or step named twice, a field whose `step` names no step, a rule's `fields` naming no field, and
`edit`, `new` or `new-label` in `flow:` (as in a form panel's `form:`, those open a table's form) are `RCH-2058` as in every form. `RCH-2150` a `set`, `toggle` or `clear` naming
`flow.status` or `flow.step` (the server keeps them; a reader moves between steps only with the flow's own buttons). `RCH-2154` an `action`
that is not in the application's `actions:` or not a write contract. `RCH-2022` no `flow:`, no `steps` or no `fields`. A flow is a panel of the
screen or of an overlay: not inside a tab, a group with `each` or another step (`RCH-2023`).

#### 2.18.6 Cross-field rules [since 1.10]

Cross-field rules exist since 1.0: a form's `rules:` (`{rule, message, severity, fields}`, an expression over the fields that must hold,
WRITING_SUTRAS 11). Level 1.10 keeps that construct and its meaning, and adds three things to it, so there is still one place a form says
what must hold together:

1. **A rule reads the screen.** At 1.10 a rule's expression may read, beside the fields, `args.`, `state.`, `app.state.`, `ctl.`, a `let`
   and the record (`$`) as the form was bound: `rule: "amount <= $.limits.headroom"`. It reads no row (`@`, `^`, `#index`: `RCH-2151`).
2. **`when:` on a rule**: an expression over the same names; false (or failing or masked) leaves the rule out. A rule that names a field
   whose step is skipped, or a field whose own `when` is false, is left out too.
3. **`when:` on a field** (a form's and a flow's): an expression over the fields and the screen; false hides the field, which is then
   neither checked nor sent. A `required` field is required only while shown.

**Names that a level bump would make ambiguous.** Because a rule at 1.10 reads the screen, a bare field id must never be a first name of the
screen's context: in a form or flow of a 1.10 Sutra a field id equal to `args`, `state`, `app`, `ctl`, `flow`, `input` or `event` (the payload a page's
`on:` and a form's lists read, 2.18.4) is `RCH-2151`. A form
of a lower level is read at its level, where those ids stay fields.

**The server is the judge.** The painter evaluates rules as the reader types and says each failing one in its words; the host's server
evaluates them **again** on every send, over the values it received and the bind it holds (the screen values at bind time, never values the
painter claims), and answers with the one `FormAnswer` (2.11.13): a rule of severity `error` that fails makes the outcome `refused` and nothing
runs. A hidden field's value and a field shown only by a `when` the server finds false are dropped before the check, whatever the painter sent.

**Compile result.** In `PanelView.form` (contract 1.10): a rule's `when` and a field's `when` as compiled expressions, and a field's `shown`
(the field's `when` over the bound values); rules over the screen are evaluated for the bound values and carried as today. **Errors.**
`RCH-2151` a rule or a `when` that reads a row, a `when` on a `hidden` field, a field id of the list above; expressions as always (`RCH-2101`);
a rule's `fields` naming no field of the form or flow keeps `RCH-2058`.

#### 2.18.7 Editable tables and grids: `form:` with an action [since 1.10]

A table that people edit has been a `table` with `form:` since 1.0: `edit: cells` (typing in the cells) or `edit: beside` (a form beside the
table), `new: drawer` (a guided New), the fields binding the record's columns, drafts, rules (WRITING_SUTRAS 11). Level 1.10 keeps it and
adds what a full application needs: where an edited row goes, the same on a `grid`, and how a change is drawn while it travels. There is no
`edit:` panel key: `form:` is the one way a table or grid is edited.

| Key of `form:` | Type | Default | Meaning |
|---|---|---|---|
| `action` | an action name (2.18.9) | | the write contract that receives each edited or new record: the host sends `{key, values, version?}` through its front door for writes |
| `optimistic` | boolean | `false` | `false`: a sent cell shows *pending* and keeps the value the server last gave until the answer comes; `true`: the painter shows the typed value at once, marked pending, and puts back the server's value if the change is refused |

- **On a `grid`** (2.3, 1.1) `form:` is accepted from 1.10 with the same keys as on a `table`; `edit: cells` edits the grid's cells,
  `edit: beside` opens the form beside it. The grid's `rowKey` is the record's key (`form.key`, when written, must be the same field,
  `RCH-2152`) and **need not be one of the form's fields**: the row key identifies the record, it is not a value people change.
  `RCH-2058` ("form.key names one of the form's fields") stays for every other form, a `table`'s included. Its columns stay the grid's; a field binds a column by its field name.
- **Columns.** The fields of `form:` are the columns people may change; every other column stays read only. A field the reader may not change
  (the host's write rights, `editable-by`, `readonly`) is shown locked with its reason, as today.
- **Every change is a change request.** The painter never writes a figure it was not given back: it sends, the host confirms it (2.18.9: for
  `edit: cells` the host may gather one row's changes into one confirmation, never skip it), the host's server decides through its front door
  for writes (the person's rights, masks, reasons, approvals, the record's version), and the answer is the one `FormAnswer` (2.11.13): `sent`
  with the server's own values for the row (a following bind carries them), `refused` with the problems shown at the cells. A change that waits
  for an approval shows as *pending approval* until the server's data says otherwise. `optimistic: true` changes only the drawing while a
  change travels, never what is kept.
- **Without `action`** the form raises its `submit` action for the host exactly as before (2.5; the `drishti` profile's `form.save` keeps its
  meaning), so a Sutra of level 1.0 to 1.9 is unchanged.
- **`live`** keeps its own `edit` word (`cells`, `beside`; 1.2): a live table's edit path is the table's own guarded write (PROTOCOL 16), which
  already is its contract; `form:` is not accepted on `live` (`RCH-2023`, as before).

**Compile result.** `PanelView.form.action`, `PanelView.form.optimistic` (contract 1.10, `optimistic` written only when `true`), on a table's
and a grid's form; a grid's `PanelView.form` as a table's. **Errors.** `RCH-2152` an `action` on a `form` panel's `form:` (a form panel sends
with its `on: submit`, a flow with `flow.action`), `optimistic` that is not a boolean or written without `action`, a grid's `form.key` that is
not its `rowKey`; `RCH-2154` an action that is not in the application's `actions:` or not a write contract; `RCH-2008` `form:` on a grid below
1.10.

#### 2.18.8 What-if: a data entry the server computes from the reader's inputs [since 1.10]

A **what-if entry** is a `data:` entry (2.4) whose rows or record a server computation gives from inputs the reader sets: a shock to a curve,
a hedge size, a scenario's weights. The answer is a **scenario**, never an official figure: it is marked as such wherever it is drawn and
exported, and it is never stored, compared with a limit or sent to an action as a figure.

```yaml
controls:
  - { id: shock, kind: segmented, label: Parallel shift (bp), options: [ "-50", "-25", "0", "25", "50" ], default: "0" }
state: { hedge: { type: number, default: 0 } }
data:
  pnl:
    what-if: risk.shock-pnl
    inputs: { shift_bp: "value(ctl.shock)", hedge: "state.hedge", book: "args.book" }
    as: rows
    preview: { pnl: "@.pnl_base + @.dv01 * input.shift_bp * -1" }
panels:
  - { id: by-desk, kind: chart, rows: "$.pnl", x: desk, y: pnl, type: bar, fmt: amount0 }
```

**Grammar.** `what-if` is the fifth source of the "exactly one" rule of 2.4: an entry with `what-if:` takes no other source (`table`, `url`,
`rows`, `record`; `RCH-2073`) and accepts:

| Key | Req. | Type | Meaning |
|---|---|---|---|
| `what-if` | yes | an action name (2.18.9) | a contract of mode `compute`: the computation, its typed inputs and the columns it answers |
| `inputs` | yes | mapping input → expression over the screen (no row) | the inputs; each is one the contract declares, every required one given, literal values checked against its type |
| `as` | | `rows` (default) or `record` | the answer's shape, as a `table` or a `record` entry is read |
| `preview` | | mapping column → expression | a quick estimate drawn while the server computes (below) |
| `every` | | milliseconds 200..10,000 | the least time between two computations while the reader moves an input (default 500) |
| `fields`, `key` | | as for a `table` entry | the answer's columns and key, checked against the contract's output where it gives one |

**The answer.** The host asks its server for the computation with the evaluated inputs, as the reader, at the bind and whenever an input's
value changes (no sooner than `every`); the server answers rows (or a record) that the panels read as `$.<entry>` like any entry's. Inputs
travel; rows never travel from the painter. A failed computation is the panels' failed state (6.4), with the server's words. A computation is
never confirmed: it changes nothing.

**The preview.** `preview` maps an answer column to an expression the **painter** evaluates, while a new answer is on its way, over the last
answer's row (`@`) and the new inputs (`input.<name>`); it reads nothing else (`$`, `ctl.`, `state.`, `args.`: `RCH-2153`) and calls only Core
functions and the functions of the libraries the page names in `libraries:` (which the application lists), so a preview is reproducible from
the files alone. Previewed values are drawn with the **preview mark** and replaced by the server's answer as soon as it comes; they are never
exported, printed, kept, compared with a limit or handed to an effect. A painter that cannot evaluate a preview (it lacks the library) waits
for the answer.

**Marks.** Every panel that reads a what-if entry, directly or through a `let`, is a scenario panel: `PanelView.scenario: true` (contract
1.10), drawn by the painter with the scenario mark (the host's words, by default "Scenario: not an official figure"); while a preview stands,
its dataset carries `preview: true`. An `export` of such a panel writes the scenario mark in the file (2.18.3.5); `print` keeps the mark.

**Compile result.** `Dataset.whatIf` (contract 1.10): `{action, inputs: {name: value}, every, preview?: {column: <expression text>}}`, the
inputs evaluated for the bind; the rows of the answer as for any entry. **Errors.** `RCH-2153` a `what-if` that is not a contract of mode
`compute` the host offers, an input the contract does not declare, a required input not given, a literal input of the wrong type, a preview
column the answer does not have, a preview that reads outside `@` and `input.`, an `every` outside its bounds; `RCH-2154` in a page of an
application, a `what-if` the application's `actions:` does not list (2.18.9); `RCH-2073` a second source in the entry. A what-if entry may
not be `live` (`RCH-2073`).

The reserved function names of the what-if family (`what_if`, `goal_seek`, `sensitivity`, `grid`; reserved.yaml X37) stay reserved: the key
`what-if` is a key of a data entry, not a call, and a later level may define those functions over the same contracts.

#### 2.18.9 Action contracts as a Sutra sees them [since 1.10]

An **action contract** is what a module or pack of the host publishes for each action it offers: the action's name (a dotted name), its
inputs and their types, the permission it needs, the words of its confirmation, its approval policy and its audit name. The host's own
manifest format declares it (the host's business); a Sutra and an application see a contract through the host's `ActionResolver` in this
shape ([action-contract.schema.json](action-contract.schema.json)):

| Field | Type | Meaning |
|---|---|---|
| `name` | dotted name | what `host:`, `flow.action`, `form.action` and `what-if` write |
| `mode` | `write` or `compute` | `write`: changes something, through the host's front door for writes; `compute`: answers rows or a record and changes nothing (2.18.8) |
| `label` | text | what a reader calls it |
| `input` | mapping name → `{type, required?, values?, min?, max?, doc?}` | the inputs: `type` `text`, `integer`, `number`, `boolean`, `date`, `list` (of text) or `record` (a form's values) |
| `output` | `{as: rows\|record, fields: {name: type}}` | `compute` only: what the answer holds |
| `requires` | permission name | what the reader must hold; answered at the bind as 2.11.15 (disabled with the host's words, or left out) |
| `confirm` | text | `write` only: the words the host's confirmation shows, filled in by the server from the inputs |
| `approval` | `none`, `four-eyes` or a policy name | `write` only: who must decide before the change takes effect |

**Naming one.** A page of an application names a contract only if the application lists it in `actions:` (`RCH-2154`). `host: <name>` with
`with:` is how a Sutra invokes a write contract (2.8 item 4; no second effect): the `with:` names are the contract's inputs, every required
input is given, a literal is checked against its type, `values`, `min` and `max` (`RCH-2154`), and an expression is checked by the server when
the action runs. The server enforces a contract's `mode`, not the Sutra: a `write` sent as a computation, or a `compute` invoked as a write,
is refused at the host whatever the compile said. A Sutra that declares no `app:` keeps `host:` exactly as 1.2 defines it: the host's own
action, checked by the host when it runs, and checked against a contract only where the host's resolver has one of that name.

**The confirmation and the gesture.** A write contract **always asks**, and the **host** draws the question: the server's words come
**first** (the contract's `confirm`, filled in by the server from the inputs), and the host runs the action only on a real gesture of the
reader on that confirmation. A Sutra's own `confirm:` on the action that holds the effect is shown **after** the server's words, as plain
text marked as the page's words, at most 200 characters: the view carries the Sutra's `confirm` **whole**, and the **host** cuts a longer one
when it draws the question; it never replaces the server's words and an action without
one still asks. The sends of `form.action` (2.18.7) and `flow.action` (2.18.5) are confirmed by the host exactly as `host:` is; for
`edit: cells` the host may gather one row's changes into one confirmation, never skip it. A `compute` contract never confirms. The change
then goes through the host's front door for writes: rights, masks, reasons and the contract's `approval`.

**Compile result.** `EffectView.contract` (contract 1.10): `{mode, approval?}` on a `host` effect whose action is a contract, so a painter
knows the host will ask; `ActionView.disabled` as 2.11.15 when the reader lacks the contract's `requires`.

**Errors.** `RCH-2154` an action not in the application's `actions:`, a name no contract has where the host gave its contracts to the compile
(`expected` names the nearest), an input the contract does not declare, a required input not given, a literal of the wrong type, a `compute`
contract named by `host:`, `form.action` or `flow.action` (a contract named by `what-if` is checked by 2.18.8, `RCH-2153`, but one the
application does not list is `RCH-2154` here too). Without a resolver
the host checks the same when the action runs and answers with the same code.

#### 2.18.10 Master–detail: no new construct [since 1.10]

A list with a detail is written with what earlier levels hold: a `table`, `grid` or `ladder` whose `row-click` (or `select`, 1.3) writes state
and opens an overlay (2.11.5) in the page, or goes to a detail page with arguments (2.18.3.1), or a page link in the cell. The detail page reads
`args.<id>` (2.11.1) and its data entries filter on it. Level 1.10 adds only `go` and the page link, which make the detail linkable; it adds
no master–detail key. The `analytic` profile's `goto-page` (2.14) stays the profile's: it moves between the pages of one analytic Sutra, a
different scope.

#### 2.18.11 The machine forms: schemas and grammar [since 1.10]

| File | Normative for |
|---|---|
| [app.schema.json](app.schema.json) | the application document (2.18.1) |
| [action-contract.schema.json](action-contract.schema.json) | an action contract as the `ActionResolver` hands it to a compile (2.18.9); the `actions.yaml` files of the conformance cases are fixtures in this shape, not a Rachana document kind |

`sutra.schema.json` and `rachana.lang.json` are generated from the compiler's tables at the newest level built, and `viewmodel.schema.json` is
the compiler's own: the level 1.10 additions to a Sutra's structure (the effects, a page's `app:` and `on:`, the kind `flow`, the form keys, a
what-if entry) are in the first, ViewModel contract 1.10's additions (2.18.12) and `AppView` in the last (one home per fact). `app.schema.json` and `action-contract.schema.json` stay. In `app.schema.json` the level is read as written,
as in `sutra.schema.json` (a bare `1.1` is level 1.1, never 1.10).

**Rachana-EL.** Level 1.10 adds **no token and no syntax**: [rachana-el.ebnf](rachana-el.ebnf) is unchanged. The new names an expression
reads are paths over names, parsed by Part B as every `state.<id>` and `args.<id>` is, and recognised by the checker only in their scope
(4.3). Written in the grammar's notation, for reading only:

```ebnf
(* Part E (level 1.10, informative): names an expression reads in their scope; parsed as Part B's name paths.       *)
app-state-ref = "app", ".", "state", ".", identifier ;            (* a page of an application (2.18.2)              *)
flow-ref      = "flow", ".", ( "step" | "status" | "key"
                             | "values", ".", identifier ) ;      (* inside a flow panel (2.18.5)                   *)
input-ref     = "input", ".", identifier ;                        (* inside a what-if entry's preview (2.18.8)      *)
(* Outside its scope each first name is an ordinary field name, as before: app.x, flow.y and input.z read @ or $.    *)
```

**Every expression is checked, once, the same way.** Each expression and template level 1.10 adds goes through the one expression check
of 4.3 (`RCH-2101`, reported at its own node), exactly as every earlier expression does: a nav entry's `label`, `when` and `args` (2.18.1);
`go`'s `args`, `fire`'s `with`, `export`'s `name`, `copy`'s text and every effect's `when` and values, wherever the list is (a panel's, an
action's, a head tool's, a page's `on:`, a flow's `next`, `back` and `on:`; 2.18.3, 2.18.4); a step's `label` and `when` and `flow.key`
(2.18.5); a rule's and a field's `when`, read as the form's rules are (2.18.6); a what-if entry's `inputs` and `preview` (2.18.8). An unknown
function, a syntax error or a name out of its scope in any of them makes the document refused, never a broken view (pinned one position each
by `problem/level-1-10-expressions` and `app/level-1-10`).

The context table of 4.3 gains three rows at this level: `app.state.<id>` (a page of an application; empty when not set), `flow.<name>`
(inside a flow panel; outside it a field) and `input.<name>` (inside a preview; nowhere else).

#### 2.18.12 ViewModel contract 1.10 [since 1.10]

Appended to 1.9 by the same rules (optional, after the fields of its record, left out when unused; new definitions carry `x-since: "1.10"`).

| Field | Where | What |
|---|---|---|
| `ViewModel.app` | last (after `submit`) | `AppRef {name, version, page}` (2.18.2) |
| `ViewModel.on` | last (after `app`) | trigger to `[EffectView]`: `enter` and the application's events, evaluated for the trigger the bind was made for; a painter runs only that trigger's list (2.18.4) |
| `StateView.remember` | after `reads` | `session` or `user` for an application state (`app.state.<id>`); absent for a page's own |
| `EffectView.do` | | adds `go`, `submit`, `refresh`, `fire`, `export`, `copy` (2.18.3) |
| `EffectView.page`, `args`, `target` | `go` | the page, its arguments as text, `same` or `new` |
| `EffectView.panel` | `submit`, `export` | the panel's id |
| `EffectView.scope`, `names` | `refresh` | `page`, `panels` or `data`; the names |
| `EffectView.name`, `payload` | `fire` | the event and its evaluated payload |
| `EffectView.format`, `fileName` | `export` | the format; the file's name rendered (the Sutra's `name`) |
| `EffectView.text` | `copy` | the rendered text (the field `notify` already uses) |
| `EffectView.contract` | `host` | `{mode, approval?}` when the action is a contract (2.18.9) |
| `RouteRef.page` | last (after `anchor`) | a page of the application (2.18.3.1) |
| `PanelView.kind` `flow`, `FlowPanel`, `FlowStep` | | 2.18.5: `FlowPanel` is `FormPanel`'s fields plus `{action?, key?, status, step, readonly, cancel?, steps}`; `FlowStep` is the form's step plus `{shown, panels?, next?, back?}` |
| `FormAnswer.status` | after `go` | a flow's status after the send (2.18.5) |
| `PanelView.form.action`, `.optimistic`; a grid's `PanelView.form` | | 2.18.7 |
| a form rule's `when`, a form field's `when` and `shown` (in `PanelView.form`) | | 2.18.6 |
| `PanelView.scenario` | last (after `srcLine`) | `true` for a panel that reads a what-if entry (2.18.8) |
| `Dataset.whatIf`, `Dataset.preview` | last (after `feed`) | 2.18.8 |
| `AppView` and its parts | `compileApp` | 2.18.1; not part of a page's `ViewModel` |

**Older painters.** A build for a painter of contract 1.9 or below **refuses** a view that carries a 1.10 effect, a flow, a form with
`action` or a what-if dataset (`RCH-5004`): an action, a step or a scenario mark the reader cannot see is not cut silently. It cuts `app`,
`StateView.remember` and `RouteRef.page` (a page link then draws as its text alone, as a route link does for a painter of 1.4). A view of a
page that uses none of these is the view of 1.9.

#### 2.18.13 Codes of level 1.10 [since 1.10]

The range `RCH-2140`..`2159` is the applications family (6.2 gains the row); `2158` and `2159` are reserved. Each code has one meaning.

| Code | Meaning |
|---|---|
| `RCH-2140` | an application document that cannot stand (2.18.1) |
| `RCH-2141` | a page entry that cannot stand or does not resolve, or a page that does not belong to the application that lists it (2.18.1) |
| `RCH-2142` | a nav entry or section that cannot stand (2.18.1) |
| `RCH-2143` | application state that cannot stand: `remember` (2.18.1) |
| `RCH-2144` | a `go` or page link that cannot reach its page with those arguments (2.18.3.1) |
| `RCH-2145` | an event that is not declared, a payload that does not fit, an event name that cannot stand, a page trigger that is not one, an `event.<field>` its event does not carry (2.18.1, 2.18.3.4, 2.18.4) |
| `RCH-2146` | a `submit` that names no form or flow of the page (2.18.3.2) |
| `RCH-2147` | a `refresh` that names what the page does not have (2.18.3.3) |
| `RCH-2148` | an `export` or a `copy` that cannot stand (2.18.3.5, 2.18.3.6) |
| `RCH-2149` | a flow that cannot stand (2.18.5) |
| `RCH-2150` | a Sutra that writes what the server owns: `flow.status`, `flow.step` (2.18.5) |
| `RCH-2151` | a cross-field rule, a field's `when` or a field id that cannot stand at 1.10 (2.18.6) |
| `RCH-2152` | a form's `action` or `optimistic` that cannot stand (2.18.7) |
| `RCH-2153` | a what-if entry that cannot stand (2.18.8) |
| `RCH-2154` | an action contract named where it is not offered, or with inputs that do not fit it (2.18.9) |
| `RCH-2155` | an application construct in a Sutra that is not a page of an application, or a page whose application the host cannot resolve (2.18.2) |
| `RCH-2156` | warning: an event some page hears and no page fires (`checkApp`, 2.18.1) |
| `RCH-2157` | an effect a page's `on:` does not take: `go`, `fire`, `submit`, `host`, `export`, `copy` (2.18.4) |

**One node, one code.** When one construct breaks two rules (an `on:` holding `go` in a Sutra that declares no `app:`, a `submit` naming a
missing panel inside a list that may not hold `submit`), the compile reports the **outer** construct's code only (`RCH-2155` for the `on:`)
and does not check its body further; a fix of the outer problem may then reveal the inner one.

Every other code named in this section keeps its meaning (`RCH-2008`, `2011`, `2012`, `2020`, `2022`, `2023`, `2024`, `2029`, `2055`,
`2058`, `2073`, `2101`, `2117`, `2130`, `2136`, `5001`, `5004`).

#### 2.18.14 Why no earlier Sutra changes meaning (the reading proof) [since 1.10]

7.2 rule 2 asks that every valid Sutra of level 1.0 to 1.9 keep its compile result byte for byte. Each addition, read against what an earlier
document can hold:

| Addition | What an earlier document holds there | Why its meaning cannot change |
|---|---|---|
| the application document (`<name>.app.yaml`, header `app:`) | nothing: a file without `sutra:` or `fragment:` is not a Sutra (`RCH-2010`) | it is a new kind of file, read only at 1.10 and above; no earlier Sutra is one |
| `app:` at the top of a Sutra | refused (`RCH-2011`, unknown key) | no valid earlier Sutra writes it; below 1.10 it stays refused (`RCH-2008`) |
| `on:` at the top of a Sutra | refused (`RCH-2011`) | as above, and only in a page of an application |
| the effects `go`, `submit`, `refresh`, `fire`, `export`, `copy` | refused at every level (`RCH-2023`, 2.8 item 4; pinned by `problem/state`) | no valid earlier Sutra writes one; below 1.10 the same `RCH-2023` and words stay |
| `app.state.<id>` | a path over a field named `app` | read as the application's state only in a Sutra of 1.10 that declares `app:`; elsewhere, and at every lower level, a field path as before |
| `flow.<name>` | a path over a field named `flow` | read so only inside a `flow` panel, a kind no earlier Sutra has (`RCH-2021`) |
| `input.<name>` | a path over a field named `input` | read so only inside a what-if entry's `preview`, a key no earlier entry has |
| panel kind `flow` | refused (`RCH-2021`) | new kind; below 1.10 `RCH-2008`; the `expected` lists of `RCH-2021` at lower levels are unchanged |
| a route link's `page` | refused (`RCH-2136`, a link of the wrong shape) | no valid earlier link writes it |
| `form.action`, `form.optimistic` | refused (`RCH-2058` in `form:`) | without them a form raises `submit` exactly as before (2.18.7) |
| `form:` on a `grid` | refused (`RCH-2023`) | below 1.10 it stays refused (`RCH-2008`); no released case pins `RCH-2023` there |
| a form rule's `when`, a field's `when` | refused (`RCH-2058`) | a rule or field without `when` is checked exactly as before |
| a form rule reading the screen (`args.`, `state.`, `ctl.`, `$`) | at 1.0 to 1.9 such a name in a rule is read as a field of the form (bare name) or refused | widened only in a Sutra that declares 1.10: a rule of a lower level is read at its level (2.1 rule 4) |
| a field id `args`, `state`, `app`, `ctl`, `flow`, `input`, `event` | a field id like any other | refused only in a form of a 1.10 Sutra (`RCH-2151`); a lower level reads it as before |
| a data entry's `what-if`, `inputs`, `preview`, `every` | refused (`RCH-2073`, an entry with no source; `RCH-2011`) | new keys; no valid earlier entry has them |
| codes `RCH-2140`..`2159` | unused (6.2) | new codes; no code changes meaning |

**Against reserved.yaml.** Level 1.10 defines no Rachana-EL token and no function, so nothing leaves `tokens` or `names`, and `defined`
gains nothing. The words it adds are YAML keys and effect names (`app`, `on`, `go`, `submit`, `refresh`, `fire`, `export`, `copy`, `flow`,
`what-if`, `inputs`, `preview`, `every`, `action`, `optimistic`, `readonly-when`, `cancel`) and three scoped names (`app.state`, `flow`,
`input`): none is a reserved token, and none is a reserved function name called as a function. The nearest reserved names (`what_if`,
`grid`, `select`, `selection`, `viewer`) stay reserved and are not called by anything here. The reserved top-level key `messages` (2.11.9) is
untouched.

**Against the profiles.** The `analytic` profile's `pages:`, `goto-page` and `apply-bookmark` (2.14) are pages of one analytic Sutra and keep
their meaning; `go` opens a page of an application, a different scope. The `drishti` profile's `form.save` keeps its meaning where a form has
no `action` (2.18.7).

#### 2.18.15 Conformance [since 1.10]

The cases of this level are in `conformance/1/`, each file `since: "1.10"`, run on every runtime of 1.10 and reported `unsupported` by a
runtime of a lower level:

| Suite | What it pins |
|---|---|
| `app/level-1-10` | the case kind `app` (CONFORMANCE 5.17): `compileApp` and `checkApp` over an application document and its pages: the `AppView`, every refusal of 2.18.1, the whole-application checks, the worked example of four pages |
| `problem/level-1-10-pages` | `app:`, `app.state`, a page's `on:` and its effect list (2.18.2, 2.18.4) |
| `problem/level-1-10-effects` | the six effects and their refusals (2.18.3) |
| `problem/level-1-10-flows` | the kind `flow` in the form's grammar, `cancel`, the status (2.18.5) |
| `problem/level-1-10-forms` | cross-field rules, a field's `when`, the field ids of 2.18.6, `form.action`, `optimistic`, `form:` on a grid (2.18.6, 2.18.7) |
| `problem/level-1-10-what-if` | the what-if entry (2.18.8) |
| `problem/level-1-10-expressions` | every expression position of 1.10 through the one expression check, one unknown function each (2.18.11) |
| `problem/level-1-10-actions` | action contracts: naming, inputs, mode (2.18.9) |
| `problem/level-1-10-levels` | below 1.10: the six effects keep `RCH-2023` and today's words; every other name is `RCH-2008`; a Sutra of 1.9 is unchanged (2.18, 2.18.14) |
| `sutra/level-1-10/*` | the view each construct gives (contract 1.10) |
| `fire/level-1-10` | the effects run on a mark and handed to the host; a flow's steps, send and cancel; a page hearing `enter` and an event |

A case gives the application document and the action contracts the way a host's resolvers serve them: `files` holds `<name>.app.yaml` (the
`AppResolver`), `actions.yaml` (the `ActionResolver`, in the shape of action-contract.schema.json) and, for `checkApp`, the pages as
`<name>.v<N>.sutra.yaml` (CONFORMANCE 5.7, 5.17).

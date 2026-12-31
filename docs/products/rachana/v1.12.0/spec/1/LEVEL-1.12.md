<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.12, the `code` profile (code panels)

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.20 of its document model, kept in a file of its own so
that each file stays readable. Every convention, section number and code of SPEC.md holds here; "2.18.x" names a section of
[LEVEL-1.10.md](LEVEL-1.10.md), "2.19.x" one of [LEVEL-1.11.md](LEVEL-1.11.md), "2.20.x" one of this file. It is written against the
**GenUI L3 contract 1.0**, which is binding and which this level may not widen: its four machine files are copied byte for byte into
[l3-contract/](l3-contract/) (`declaration-1.schema.json`, `messages-1.schema.json`, `http-1.schema.json`, `render-vocabulary-1.json`) and
"contract 6.2" names a section of that contract. Its own machine forms are `sutra-1.12.schema.json` (now merged into the generated schema) and
`viewmodel-1.12.schema.json` (now merged into the generated schema) (2.20.10); its cases are the level 1.12 suites of `conformance/1/` (2.20.12).

### 2.20 Level 1.12: the `code` profile [since 1.12]

Level 1.12 adds one **host profile**, named `code`, with one panel kind: **`kind: code`**, a panel of a page of an application whose content
is drawn by a generated script (the **bundle**) running in a dedicated worker inside a sandboxed frame on another site. The Sutra declares
everything the bundle may touch (what it reads, the state it reads and writes, the events it sends, the actions it may ask for), and wires
the panel to the rest of the application with ordinary effect lists, so that a reviewer reads the whole capability in the Sutra. The bundle
draws through the closed render vocabulary of the contract and asks through its bridge; the server decides every read and request from the
**stored declaration** (2.20.6), never from the message. This level adds no code to Rachana: it adds the declaration and its checks.

- **A host without the profile** answers `RCH-2060` with words that name it ("'code' is a kind of the profile 'code' (a panel drawn by
  generated code in the sandbox); this host has not loaded it"), for a Sutra that declares 1.12 or later.
- **A host with the profile, a Sutra below 1.12**: `kind: code` is `RCH-2008` with the usual words (2.1 rule 4).
- **Nothing here changes a Sutra of level 1.0 to 1.11**: the same text gives the same compile result, byte for byte (the reading proof is
  2.20.11). Every name of this section has `since: 1.12` and the profile `code`.

**Who turns it on.** The host loads the profile only where it may offer code panels: in Drishti, `drishti.genui.layers` holds `code`, the
sandbox origins are set and the sandbox reports healthy (contract section 8). A layer that is off is absent from the language card the
tools hand the model (2.20.8) and from the compile (`RCH-2060`). Rachana only reports which profiles a document uses.

**The ladder.** A code panel is the escape hatch, never the product: Core first, then an offered element (2.19), then code. A code panel
writes why no element serves (`why:`, required, kept in the audit and shown to the reviewer), and the generated path refuses one where Core
or an offered element covers the need (`RGK-212`, 2.20.9).

#### 2.20.1 A code panel [since 1.12]

```yaml
rachana: 1.12
sutra: curve-page
version: 1
app: curves
title: { id: "'Curve'" }
state:
  picked: { type: text }
  bump:   { type: number }
data:
  curve: { table: curve_points, key: TENOR }
panels:
  - id: curve-editor
    kind: code
    title: Curve editor
    bundle: "sha256:3f1c0d2a9b8e7f6a5d4c3b2a1908f7e6d5c4b3a29180f7e6d5c4b3a291807f6e"
    why: "Drag points of a curve with the pointer; no element and no Core kind offers it"
    alt: "Curve editor: the points of the curve as a table below"
    reads: { points: curve }
    state: { in: [ picked ], out: [ bump ] }
    emits: { point-moved: { tenor: text, value: number } }
    actions: [ curves.propose-shift ]
    on:
      point-moved: [ { set: { state: picked, to: "event.tenor" } }, { refresh: { data: [ curve ] } } ]
```

**Grammar.** A panel `kind: code` takes these keys and no other (`RCH-2180`, `expected` naming them):

| Key | Req. | Type | Meaning | Stored as (contract 6.1) |
|---|---|---|---|---|
| `id` | yes | text matching `[a-z][a-z0-9-]{0,39}` (narrower than a Core id: the contract's) | the panel | `id` |
| `kind` | yes | `code` | | `kind` |
| `bundle` | yes | `sha256:` and 64 lower-case hex digits | the one script, named by the SHA-256 of its bytes (contract 6.3) | `bundle` |
| `why` | yes | plain text, 10 to 300 characters (not a template) | why no Core kind and no element serves | `why` |
| `alt` | yes | plain text, 3 to 300 characters (not a template) | the text alternative: drawn on every refusal or stop, read by assistive technology, printed | `alt` |
| `reads` | | mapping local name (`[a-z][a-z0-9-]{0,39}`) → `data:` entry id, at most 8 | what `drishti.read(name)` may read (2.20.3) | `reads` (`{}` when absent) |
| `state` | | `{in?, out?}`: lists of state ids, `in` at most 16, `out` at most 8 | what `drishti.state.get` may read (`in` and `out`) and `set` may write (`out`) (2.20.3) | `state {in, out}` (`[]` each when absent) |
| `emits` | | mapping event (`[a-z][a-z0-9-]{0,39}`) → `{field: text \| number \| boolean \| date}`, at most 8 events of at most 12 fields | what `drishti.emit` may send (2.20.3) | `emits` (`{}` when absent) |
| `actions` | | list of action names, at most 4 | what `drishti.request` may ask for (2.20.3) | `actions` (`[]` when absent) |
| `on` | | mapping emitted event → effect list | the wiring (2.20.3) | `on` (left out when absent) |
| `title`, `description`, `area`, `order`, `section`, `span`, `height`, `collapsible`, `when`, `requires` | | as for every panel (2.3, 2.8 item 8) | the panel's frame and place; `height` is grid rows, the painter's slot (the frame's own height stays between the host's `minHeight` and `maxHeight`, set by the bundle's `size`) | not stored |

On a code panel the keys `emits` and `actions` have the meanings above; the common panel key `emits` (wiring) and a header's `actions`
(buttons, 2.8 item 6) are not offered on it. The keys `key`, `code`, `icon`, `phone`, `refresh`, `props`, `data`, `bind` and every Core kind
option are refused (`RCH-2180`).

#### 2.20.2 Where a code panel may sit [since 1.12]

1. **Only in a page of an application** (2.18.2): the host mounts it by application, version, page and panel, and its `actions` and `on`
   are checked against the application. In a Sutra that declares no `app:`: `RCH-2180`.
2. At the **top level** of the page's `panels` (a panel the page's `layout.tabs` shows as a tab included: contract 6.2 rule 1's "tab") and
   in a **`group` without `each`** (with the keys a panel in a group takes, 2.11.3). **Not** in an overlay, the panels of a flow step, a
   `group` with `each` or a `tabs` panel (both repeat their panels per element), a fragment (one place to review a code panel: the page), or
   another code panel (it holds no panels): `RCH-2180`.
3. At most **three** code panels in a page, counted after `when` is ignored (the language limit, contract O13; a site's
   `drishti.genui.code.panels-per-page` lowers it for the host, and the host library counts again at run time): the fourth and every later
   one is `RCH-2189`.

#### 2.20.3 The declaration and its checks [since 1.12]

Each part names what the page already holds; nothing in a declaration creates a table, a state, an event or an action.

- **`reads`** (`RCH-2183`): each value is the id of an entry of the page's `data:` (2.4) whose source is a server `table:` (the bridge reads it
  a page of rows at a time, through the services every screen uses: rights, row rules, masks). An entry that is `rows:`, `record:`, `url:`, a
  live table or a `what-if` is refused, as is an id the page does not have, a local name that does not match its pattern, or more than 8.
  At 1.12 an entry named by `reads` is exactly `{table}` with an optional `key` and nothing else: `where`, `limit`, `as`, `fields`,
  `refresh`, `as-of`, arguments or any other key of the entry is `RCH-2183` at the `reads` value, so no page compiles and then fails when the
  bridge reads (the bridge accepts an entry whose keys are within `{table, key}`, and the page's other panels may use another entry over the
  same table).
- **`state`** (`RCH-2184`): each id is a state of the page (2.8) or of the application (2.18.1), named by its bare id; an id that both hold
  is refused as ambiguous. Its type is `text`, `number`, `boolean`, `date` or `list` (contract 5, the bridge's types). An id in both `in`
  and `out` is refused (write it once, in `out`: an `out` id is readable too); so is an id written twice in one list, or more than allowed.
- **`emits`** (`RCH-2185`): event names match `[a-z][a-z0-9-]{0,39}`; each field's type is `text`, `number`, `boolean` or `date`; at most 8
  events and 12 fields an event. An emitted event is the panel's own trigger, not an application event (2.18.3.4).
- **`actions`** (`RCH-2186`): each name is in the application's `actions:` (2.18.9) and is a contract of mode `write` (a `compute` contract is
  a what-if entry's, 2.18.8); at most 4, none twice. The bundle may only ask: the host draws the confirmation with the server's words, on a
  real gesture of the person, and the server checks the input again (contract 4.2, 5).
- **`on`** (`RCH-2187`): each key is an event of `emits`; each effect is **`set`, `refresh` or `fire`** (contract 6.2 rule 3) with the rules
  of its level (2.8 item 4, 2.18.3.3, 2.18.3.4), and a `when`; `event.<field>` reads the emitted detail, typed as `emits` declares it (an
  undeclared field, `event` alone, or any other effect: `RCH-2187`). Every other gesture (go, submit, host, export, copy, notify, open, close,
  toggle, clear) is the page's, wired to Core panels the reader sees.

#### 2.20.4 Output taint (contract 6.2 rule 4, case W9) [since 1.12]

Whatever the bundle produces is **tainted**: it may feed the page's own logic and the server's checked paths, never leave through an address.

**Tainted values.** Every `state.out` id of a code panel (the state itself, wherever it is read); every `event.<field>` in a code panel's
`on:`; and, transitively: a state that a `set` writes from a tainted value; a `let` (2.7) that reads a tainted value; an application state
written from a tainted value in any page (by `checkApp`, 2.18.1); a `fire` payload field filled from a tainted value, and therefore that
event's `event.<field>` in every page that hears it (by `checkApp`); a page argument `args.<name>` that a `go` or a page link anywhere in the
application fills from a tainted value (by `checkApp`). An expression or a template is tainted when it reads a tainted name.

**Where a tainted value may go:** `set`, `fire`, `refresh`; a data entry's arguments and `where` (the server reads them as filters); the
input of a `host:` action (the server validates it); `go` to a page of the application and its `args`; a title, a label, a cell, a `notify`
and every other plain text and value a Core panel or an element panel shows.

**Sinks it may never reach** (`RCH-2188`, at the sink): a route link (2.11.8) or its arguments, on a column, a cell or a breadcrumb; a
link value: `link()` (5.2, R-LINK) whose id, kind or label is tainted, and a cell or column with `link: true` whose value is tainted (the
contract's "link"); a picture's handle or source (2.11.7); an option of a module's host kind (2.11.14: the compiler cannot know which of its options is an address);
the text of a `prose` or `markdown` panel (a painter turns Markdown into links); the text of `copy` (2.18.3.6); the file name of `export`
(2.18.3.5); and any target or address a later level adds unless that level says otherwise. (An element's `x-host` places are never written at
all, 2.19.3.)

`checkApp` reports a sink reached through another page once, in the file of the sink, with the path of the sink. A `go` and its `args`
are allowed places, but they carry the taint into the page they open: there `args.<name>` is tainted. A page link (`link: {page, args}`,
2.18.3.1) carries it as a `go` does, and so does a nav entry's `args` that reads a tainted application state. `checkApp` runs the pages
to a fixpoint: until a round adds nothing, for any number of pages (at most 40).

#### 2.20.5 What the bundle may do [since 1.12, informative]

The bundle is one classic worker script (contract 6.3) that uses the `drishti` object only (contract 3): `h`, `render`, `measure`, `focus`,
`ready`, `size`, `read`, `state`, `emit`, `request`. The hygiene check of a bundle, `check_code`, refuses what contract 6.4 lists and answers
the codes `RCH-2190`..`2199`; it is one implementation both backends call, and it reads the declaration this level stores. Those codes are a
bundle's, not a Sutra's: they never appear in a compile's problem list. A host publishes a bundle only with a `check_code` pass for the
panel's stored declaration.

#### 2.20.6 The stored form [since 1.12]

The compile gives, beside the view, the **stored form** of each code panel: the object of `l3-contract/declaration-1.schema.json` ›
`codePanel`, which the server stores, compares, hashes for approval and serves; the review's capability diff is the diff of this form. Two
spellings of one panel store the same bytes:

1. Keys absent in the Sutra are written empty: `reads: {}`, `state: {in: [], out: []}`, `emits: {}`, `actions: []`; `on` is left out
   when the Sutra writes none; `height` is never written by this level.
2. The layout keys (`title`, `span`, `height`, …) are not stored.
3. The `state` lists and `actions` are sorted by code point (their order means nothing); mapping keys are sorted by code point at every
   depth; the effect lists of `on` keep their written order.
4. Each effect of `on` is stored as the effect's mapping as written, with its expressions and templates as written.
5. The bytes are the canonical JSON of FORMAT 8 (keys in the order of rule 3, no space, UTF-8, numbers in FORMAT 9's form); the
   **declaration hash** is `sha256:` and the lower-case hex SHA-256 of those bytes. There is one implementation (`CodeDeclarations.hash`, of the stored form of
   whatever spelling is given); [l3-contract/declaration-hash-vectors.json](l3-contract/declaration-hash-vectors.json) pins it for every host.

A declaration with a key outside the schema is refused, never ignored (`RCH-2180`, contract I23). Conformance: a `problem` case expects
`declarations`, the stored form by panel id (CONFORMANCE 5.8).

#### 2.20.7 Compile result: ViewModel contract 1.12 [since 1.12]

A code panel is a host kind's panel in the view (2.11.14): `PanelView.kind` is `host` and `PanelView.data` is `HostPanel {kind: "code",
options: {}, alt, on?}`, `alt` as written and `on` its effect lists (the event's detail filled in when it fires, as for an element). Appended
to contract 1.11 by the same rules (`x-since: "1.12"`):

| Field | Where | What |
|---|---|---|
| `HostPanel.why` | after `bind` | the panel's `why`, for the host's bar ("What it may do") |

Its place is `PanelView.span` and `PanelView.height` as for every panel. **The view never carries** the bundle's text, the frame's address or
token (they exist only in the `mount` answer of the server, contract 2 rule 2), the declaration's `reads`, `state`, `emits` or `actions` (the
host library learns them from the same answer), or any row the bundle reads. The painter mounts the panel with `DrishtiSandbox.mount(box,
{app, version, page, panel, store, effects})` from `ViewModel.app` and the panel's id, hands it the page's state store, and runs the panel's
`on` list when the host library calls `effects(event, detail)` (contract 2 rule 6).

**Older painters.** A build for a painter of contract 1.11 or below cuts `HostPanel.why`; such a painter has no kind registered under
`code` and draws `alt` as muted words (2.11.14). Nothing runs.

#### 2.20.8 The language card [since 1.12]

The tools' `get_language` card lists the `code` profile (the kind, its keys, the bridge, the limits) only when the host would load it for
this person: the layer is on, the sandbox is available (`status.ok`) and the person holds `genui:code` (contract addendum A1). Otherwise the
card leaves the profile out entirely; it never shows it as "off".

#### 2.20.9 Generated Sutras: the ladder and the refusals [since 1.12]

A generated page of an application may hold a code panel only through the host's own check, which adds to 2.12.1 and 2.19.10:

| Code | Refusal | At |
|---|---|---|
| `RGK-212` | **the ladder**: a code panel where Core or an offered element covers the need. Decided from the bundle's `check_code` report: a bundle that lists no input event (`on` in `h` props), no `capture`, no `canvas` and no `measure`, and nothing the check could not see (props that are not an object literal, spread props, a computed prop name, `drishti.h` passed as a value: `facts.interactive`), draws without interaction, and is refused with the Core construct its `reads` suggest (one `rows` read: `table` or `grid`; several, or none: Core panels or an offered element), or the words to say in `why` what is needed; `check_code`'s report answers this decision as `ladder` (null when the bundle interacts), so every host reads the one implementation. A nudge of the generated path, never a control | the panel's `bundle` |
| `RGK-213` | a code panel in a generated page whose author does not hold `genui:code` | the panel's `kind` |
| `RGK-214` | the `code` layer switched off for this person, or the sandbox not available (as 2.19.10) | the panel's `kind` |

Every other rule of the generated path holds: `RGK-203` for an action not offered to the person, `RGK-202` for the site's limits (code
panels a page and an application), and a generated code panel is ephemeral and seen only by its author until a person with `code-approver`
approves it (four eyes always; contract addendum A1).

#### 2.20.10 The machine forms [since 1.12]

| File | Normative for |
|---|---|
| `sutra-1.12.schema.json` (now merged into the generated schema) | a code panel as written (2.20.1) |
| `viewmodel-1.12.schema.json` (now merged into the generated schema) | contract 1.12's addition (2.20.7) |
| [l3-contract/declaration-1.schema.json](l3-contract/declaration-1.schema.json) | the stored form (2.20.6), byte for byte the contract's; a guard compares the four contract files by hash with the contract's own copies |
| [l3-contract/declaration-hash-vectors.json](l3-contract/declaration-hash-vectors.json) | declarations, their stored forms and their hashes (2.20.6), read by the JVM and the Node tests; not a contract file |

The first two are transitional, as for 1.10 and 1.11. Rachana-EL is unchanged; 4.3 gains the row "`event.<field>`: in a code panel's
`on:` (2.20.3), the field `emits` declares".

#### 2.20.11 Why no earlier Sutra changes meaning (the reading proof) [since 1.12]

| Addition | What an earlier document holds there | Why its meaning cannot change |
|---|---|---|
| a panel `kind: code` | refused (`RCH-2021`: no Core kind, no host kind and no `el.*` kind is named `code`) | read only with the profile at 1.12; below 1.12 `RCH-2008`; the `expected` lists of `RCH-2021` at lower levels do not change |
| the keys `bundle`, `why`, `reads`, `state`, `alt` on a panel | refused on every Core kind (`RCH-2023`; `alt` is already an option of Core `image`), on a host kind (`RCH-2011`); `alt` is an element panel's key from 1.11 | `bundle`, `why`, `reads`, `state` are taken only on a code panel; `alt` keeps its meaning on `image` and on an element panel |
| `emits` and `actions` on a code panel | the common key `emits` and header `actions` on every other panel | only a code panel reads them with the meanings of 2.20.1; on every other panel they keep theirs |
| the common key `code` (a header tag) | unchanged | a code panel does not take it; the word `code` as a key keeps its meaning on every other panel |
| output taint (2.20.4) | no earlier Sutra has a code panel, so nothing in it is tainted | the rule refuses only documents that hold a code panel. A page below 1.12 in an application whose other page holds one may receive a tainted value (an application state, an event, a page argument): `RCH-2188` there is reported by `checkApp` only, never by that page's own compile, so its compile result does not change |
| codes `RCH-2180`..`2199` | unused (6.2) | new codes; no code changes meaning |

**Against reserved.yaml.** No token and no function: nothing leaves `tokens` or `names`, `defined` gains nothing. **Against 1.11.** An element
panel never sits inside a code panel and a code panel never inside an element (neither holds panels); `el.*` kinds inside a code panel are
not designed.

#### 2.20.12 Codes and conformance [since 1.12]

The range `RCH-2180`..`2199` is the `code` profile (6.2 gains the row): `2180`..`2189` the compile's, `2190`..`2199` `check_code`'s
(contract 6.4; `2197`..`2199` reserved there). Each code has one meaning.

| Code | Meaning |
|---|---|
| `RCH-2180` | a code panel that cannot stand or sits where it may not: a key it does not take, a Sutra that is not a page of an application, an overlay, a flow step, a `group` with `each`, a `tabs` panel, a fragment (2.20.1, 2.20.2, 2.20.6) |
| `RCH-2181` | `bundle` missing or not `sha256:` and 64 lower-case hex digits (2.20.1) |
| `RCH-2182` | `why` or `alt` missing, not plain text, or outside its length (2.20.1) |
| `RCH-2183` | `reads` that cannot stand (2.20.3) |
| `RCH-2184` | `state` that cannot stand (2.20.3) |
| `RCH-2185` | `emits` that cannot stand (2.20.3) |
| `RCH-2186` | `actions` that cannot stand (2.20.3) |
| `RCH-2187` | `on` that cannot stand: a trigger not emitted, an effect other than `set`, `refresh`, `fire`, an `event.<field>` not declared (2.20.3) |
| `RCH-2188` | a tainted value at a sink (2.20.4) |
| `RCH-2189` | more code panels in the page than allowed (2.20.2) |

**The bundle's codes** (`bundleCodes` in the language tables and in `rachana.lang.json`: `check_code`'s, carried by a bundle, never by a
Sutra, so never in a compile's problem list):

| Code | Meaning |
|---|---|
| `RCH-2190` | not one classic worker script: not parseable, a module form, too large, not UTF-8, a byte-order mark, a hashbang, `with`, nested too deeply |
| `RCH-2191` | a barred name (contract 6.4) read as a global or a member, declared at the top level, or written as text where it is a key; a global outside the allowed set |
| `RCH-2192` | talking past the SDK: `postMessage`, `onmessage`, a `message` listener, the global object by a computed name or as a value, top-level `this`, `var` or `function`, a member the SDK lacks |
| `RCH-2193` | a `read`, `state`, `emit` or `request` name the stored declaration does not list |
| `RCH-2194` | such a name that is not a literal, or a call the check cannot follow (`drishti` as a value or shadowed) |
| `RCH-2195` | a literal tag, attribute, style property, class or event outside the render vocabulary |
| `RCH-2196` | a `canvas` without `alt` or `onCanvas` |

**One node, one code.** A code panel refused where it sits (`RCH-2180`) is not checked further; a declaration part refused as a whole is not
checked inside. Every other code named here keeps its meaning (`RCH-2008`, `2012`, `2021`, `2060`, `2101`, `2145`, `2147`, `2154`).

**Conformance.** The cases are in `conformance/1/`, each file `since: "1.12"` and `profile: [core, code]` (a host without the profile is a
`core` case). A case gives the application and its action contracts as the 1.10 cases do (`files`: `<name>.app.yaml`, `actions.yaml`):

| Suite | What it pins |
|---|---|
| `problem/level-1-12-code` | the keys, the declaration parts and their refusals (a `reads` entry beyond `{table, key}` included), placement, the panel limit (2.20.1–2.20.3) |
| `problem/level-1-12-taint` | every sink of 2.20.4 (route links, link values, pictures, a host kind's options, `prose`, Markdown, `copy`, `export`), directly, through a `set` chain and through a `let`; the places a tainted value may go |
| `app/level-1-12-taint` | a sink of another page reached through a page argument and through an application event (`checkApp`) |
| `problem/level-1-12-stored` | the stored form: `declarations` by panel id; two spellings, one form (2.20.6, contract I21) |
| `problem/level-1-12-levels` | `kind: code` below 1.12 (`RCH-2008`), the code panel's keys on a Core kind (2.20, 2.20.11) |
| `problem/level-1-12-no-profile` | a host without the profile (`RCH-2060`); a `core` case |
| `sutra/level-1-12/code` | the view of a code panel: `HostPanel {kind: code, options: {}, alt, on, why}`, nothing of the bundle (2.20.7) |
| `problem/level-1-12-taint-elements` | element laundering: an element panel whose props or binds read a tainted name taints its `event.*`, its bind writes and `@<panel>` |
| `code/level-1-12-bundles` | `check_code` (contract I19): each of `RCH-2190`..`2196` with a bundle that passes and one that is refused, against one stored declaration |

The generated-path refusals (`RGK-212`..`214`) are in `spec/1/genui/generated-layers-cases.json`, shared by the kit and a Drishti server;
`RGK-212` is the `ladder` of `check_code`'s report. Cross-page taint (through an application event, application state or a page argument)
is `checkApp`'s: `app/level-1-12-taint` holds the first two cases; more are recorded with the compiler, whose order of report the expected
answers follow.

#### 2.20.13 Answers to the open questions

The fourteen questions this level was written with are answered; the text above follows the answers:

1. Application state by its bare id; an id held by both page and application is refused; no contract change.
2. The Sutra never writes the stored `height` (the `mount` answer gives the default, the bundle sets `size`); no surface key.
3. The contract's names `emits` and `actions` stay: a code panel takes neither common meaning, so each key keeps one meaning there.
4. `reads` from server `table:` entries only, narrowed to `{table, key}` (2.20.3).
5. No code panel in a fragment.
6. `prose` and Markdown text are taint sinks (stricter than the contract; no contract change).
7. Every option of a 1.4 host kind is a sink until its manifest marks addresses.
8. `RGK-212` is decided from `check_code`'s report.
9. Cross-page taint is `checkApp`'s; its `app` cases are recorded with the compiler.
10. The bundle checker's codes get their own heading in the language tables. 11. One canonical-JSON helper for the declaration hash,
    shared by compiler and store. 12. `alt` and `why` stay plain text. 13. The panel limit is a static count.
14. "A tab" is a `layout.tabs` tab.

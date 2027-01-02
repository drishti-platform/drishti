<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.11, the `elements` profile

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.19 of its document model, kept in a file of its own so
that each file stays readable. Every convention, section number and code of SPEC.md holds here; "2.11.14" names a section of
[LEVEL-1.4.md](LEVEL-1.4.md), "2.18.x" a section of [LEVEL-1.10.md](LEVEL-1.10.md), "2.19.x" a section of this file. Its machine forms are
`sutra-1.11.schema.json` (now merged into the generated schema) and `viewmodel-1.11.schema.json` (now merged into the generated schema) (2.19.11); its input files are
an Elements release's kind manifest and option schemas (2.19.1); its cases are the level 1.11 suites of `conformance/1/` (2.19.13).

### 2.19 Level 1.11: the `elements` profile [since 1.11]

Level 1.11 adds one **host profile**, named `elements` (SPEC 1, 2.1 rule 5, as `analytic` is, 2.14): a Sutra panel whose `kind` is an
**Elements kind** `el.<name>` places one custom element of Drishti Elements, typed by the kind manifest and the option schema that Elements
generates for it. It is the **host kind** of level 1.4 (2.11.14) with generated manifests and four widenings, not a second mechanism: the
manifest is read from the Elements release, the options sit under one key `props:`, rows arrive through `data:`, and a property may be bound
two ways to a state. Everything an element panel says is a value or a Rachana expression: no function, no markup, no address.

- **A host without the profile** answers `RCH-2060` with words that name it ("'el.grid' is a kind of the profile 'elements' (the custom
  elements of Drishti Elements); this host has not loaded it"), for a Sutra that declares 1.11 or later.
- **A host with the profile, a Sutra below 1.11**: an `el.*` kind is `RCH-2008` with the usual words (2.1 rule 4), and the `expected` list
  of `RCH-2021` at a lower level holds no `el.*` kind.
- **Nothing here changes a Sutra of level 1.0 to 1.10**: the same text gives the same compile result, byte for byte (7.2 rule 2; the reading
  proof is 2.19.14). Every name of this section has `since: 1.11` and the profile `elements`.

**Who turns it on.** Rachana only reports which profiles a document uses. Whether a site offers the `elements` layer to a person is the
host's setting (`drishti.genui.layers`); a host that offers the layer loads the profile, and a host that does not leaves it out,
so a Sutra that uses it answers `RCH-2060`. A generated Sutra meets the layer switch first, in the host's own check (`RGK-214`, 2.19.10).

**One way per job.** An element panel never does what a Core kind or a fragment does for the same request: the compile refuses the kinds
whose manifest names the Core construct to use (`RCH-2161`, 2.19.8), and the generated path refuses an offered kind where Core covers the
request's shape (`RGK-210`, the ladder, 2.19.10). Rows still come from the Sutra's `data:` entries (2.4) as datasets (contract 1.1); an
effect is still an effect list (2.8 item 4); state is still `state:` and `app.state` (2.8, 2.18.2); a header button is still `actions:`
(2.8 item 6). The schema check is the one Elements ships with its schemas (`check_props`, schema subset 1), with its eleven frozen codes
mapped one to one onto codes of this level (2.19.3).

#### 2.19.1 The manifest and the schemas the profile reads [since 1.11]

The profile reads **input files of an Elements release**, served by the host's `ElementsResolver` (memory, a folder, the release tree; never
the network): `drishti_kinds.json`, the kind manifest, and each library's option schema at the path the manifest's `schemas` and each kind's
`schema` name, relative to the manifest (a reader never writes a schema file's name itself). Rachana keeps no copy and edits none; the GenUI sample re-vendors them in lockstep with Elements. The format is Elements
option-schema format 1 (Elements `tools/elements/option_schemas/README.md`), frozen with schema subset 1.

**The head** (`manifestVersion`, `elementsVersion`, `schemaSubset`, `schemas`): `manifestVersion` must be `1` and `schemaSubset` `1`;
`schemas` maps each schema file (relative path) to the lower-case hex SHA-256 of its bytes.

**A kind manifest** (one entry of `kinds`), as the profile uses it:

| Field | Used for |
|---|---|
| `kind` | the panel's `kind`, `el.<name>` matching `el\.[a-z][a-z0-9-]{0,47}`; unique in the manifest |
| `label`, `doc` | the language card and the `RCH-2021` message |
| `tag`, `library` | the custom element and the library the painter loads (through the library's own manifest; no new field) |
| `stability` | only `stable` kinds are read; any other entry is left out when the profile is built |
| `genui`, `genuiWhy` | `offered` or `not-offered` (with why): the generated path only (2.19.10) |
| `use` | the Core construct or fragment to write instead: such a kind is placed by no Sutra (`RCH-2161`, 2.19.8) |
| `schema` | a pointer `<file>#/$defs/<tag>`, `<file>` one of the head's `schemas`: the element's schema; an option's schema is `<schema>/properties/<name>` |
| `options` | name → `{class, type, required?, host?, loose?, untyped?, values?, doc?}`: the class decides how `props:` may write it (2.19.3) |
| `events`, `eventDetail` | the triggers of the panel's `on:` and each event's detail in one of the forms below, its fields typed, `x-loose` or `x-code` (2.19.6) |
| `bind` | property → `{event, detail}`, declared at the source: the two-way binds `bind:` may name; `detail` a field of the event's detail, or `.` for the whole detail (2.19.5) |
| `data` | `[{path, shape}]`: the places rows fill, `shape` `rows`, `record` or the name of a `$defs` type of the library's schema (2.19.4) |
| `slots` | `[{name, holds, doc}]`: a container's places for content (2.19.8) |
| `alt`, `altRequired` | the default text alternative; `true` for an element that paints no text of its own (2.19.7) |

**Event detail forms.** An event's `detail` is one of: a **closed object** (`"type": "object"` with `"additionalProperties": false`); **`null`**
(`{"type": "null"}`: the event carries nothing, and every `event.<field>` of it is `RCH-2175`); a **`$ref`** to a closed object among the `$defs`
of the kind's schema file; **`anyOf` of exactly one closed object and `null`** (its fields read with their types, empty when the detail is null).
A kind with any other detail (an open object, a bare `{"type": "object"}`) is **left out** when the profile is built, as a kind that is not
`stable` is, and the host's `health()` names it; a Sutra that places it answers `RCH-2021`. **The order:** a kind that carries `use` or
`slots` is kept whatever its details are (its events are never read) and answers `RCH-2161` (2.19.8), so it gives one answer before and after
its details are closed; the leave-out applies only to a kind a Sutra could place. A left-out kind that is `genui: offered` is a defect of the
Elements release: the fixture copied at a release tag leaves out no kind for its details (a kit assertion checks it).

**Fields a reader does not know.** A reader ignores a manifest field it does not know (a later format may add fields), and refuses (as below)
a schema keyword outside subset 1 or an `x-` mark the format does not define.

**Loading.** The host builds the profile from these files once; a manifest that cannot stand is refused **when the profile is built**, as a
host kind's manifest is (2.11.14), never as a problem of a Sutra: another `manifestVersion` or `schemaSubset`; a schema file whose SHA-256
is not the head's; a `schema` pointer that does not resolve; a schema keyword outside subset 1 (`$ref` inside its file, `type`, `enum`,
`const`, `anyOf`, `properties`, `required`, `additionalProperties`, `items`, `minItems`, `maxItems`, `minimum`, `maximum`, `pattern`, the
annotations and the format's `x-` marks); a kind name written twice. A host that cannot build the profile does not have it (its Sutras answer `RCH-2060`) and says why in its `health()`.

**The pin.** The **elements pin** of a Sutra is `{elementsVersion, manifestVersion, schemaSubset, schemas}` with `schemas` restricted to the
files of the libraries its element panels use. The compile writes it into the view (`ViewModel.elements`, 2.19.9); an application's lock
(2.18.1) records it per page, and the host that promotes or serves the application refuses a lock whose pin differs from the loaded manifest
(a host rule; Rachana compares nothing it does not hold).

#### 2.19.2 An element panel [since 1.11]

```yaml
rachana: 1.11
sutra: limit-board
version: 1
title: Limits
state:
  picked: { type: text }
  scale:  { type: number, default: 100 }
data:
  limits: { table: var_limits, key: DESK }
  bands:  { table: limit_bands, as: record }
panels:
  - id: board
    kind: el.grid
    title: Limits by desk
    props:
      columns:
        - { field: DESK, header: Desk }
        - { field: USED, header: Used, type: number, format: amount0, cellRules: [ { when: { op: gt, value: 0.9 }, class: warn } ] }
      pivot: { rows: [ DESK ], values: [ { colId: USED, agg: sum } ] }
      density: compact
      title: "'Limits of ' + ctl.region"
      statusItems: [ rows, selected ]
    data: { rows: limits }
    on:
      drill-through: [ { set: { state: picked, to: "event.context.coords.DESK" } } ]
    alt: "Limits by desk, with use and headroom"
```

**Grammar.** A panel whose `kind` is an Elements kind of the loaded manifest takes these keys and no other (`RCH-2160`, `expected` naming them):

| Key | Req. | Type | Meaning |
|---|---|---|---|
| `id`, `kind` | yes | as every panel | `kind` an `el.<name>` of the manifest (`RCH-2021` for one it does not have, the message naming the host's kinds) |
| `props` | | mapping option name → value | the element's options (2.19.3); `{}` when absent |
| `data` | | mapping data path → `data:` entry id | the rows of its data places (2.19.4) |
| `bind` | | mapping property → state | two-way binds the manifest declares (2.19.5) |
| `on` | | mapping event → effect list | the element's events (2.19.6) |
| `alt` | see 2.19.7 | template | the text alternative (2.19.7) |
| `title`, `description`, `key`, `code`, `icon`, `area`, `order`, `section`, `span`, `height`, `collapsible`, `phone`, `when`, `requires`, `actions` | | as for every panel (2.3, 2.8 item 6 and 8, 2.11.7) | the panel's frame, place and header; `height` is grid rows, as for every panel, never the element's own `height` option (which is written in `props`) |

The element's options sit under `props:` and never beside the panel's keys: the options of real elements share names with the common panel
keys (`title`, `height`, `layout`, `columns`, `label`, `disabled`), and a key keeps one meaning in a panel. (This differs from a 1.4 host kind,
whose options are panel keys: a host kind's manifest names at most 24 options and none of the common keys; an element's does not promise it.)

**Where it may sit.** In the body (a panel the page's `layout.tabs` shows as a tab included), a `group` without `each` (with the keys a
panel in a group takes, 2.11.3), an overlay (2.11.5), the panels of a flow step (2.18.5) and a fragment's panels (expanded as every fragment
is). Not inside a `group` with `each` nor inside a `tabs` panel, both of which bind their panels once per element (`RCH-2160`): an element is
one component with one state, never repeated per row. This widens 2.11.14, where a host kind is a panel of the screen only.

#### 2.19.3 `props`: the element's options [since 1.11]

`props` maps an option name of the manifest to a value. The option's **class** (and its marks) decides what may be written:

| The option | In `props` | Code |
|---|---|---|
| class `value` | a literal: a YAML scalar, list or mapping, checked whole against the option's schema; a string is text, never an expression | the schema codes below |
| class `expression` | a literal checked against the option's schema (a number, `true`, `false`, `null`, a list, a mapping, or a string that is one word of the option's `values`), or a **Rachana-EL expression** (any other string), evaluated over the screen at bind (4.3) | the schema codes below; `RCH-2101` for an expression that does not compile |
| class `data`, or a place marked `x-class: data` inside a structure | refused: rows come from `data:` (2.19.4) | `RCH-2166` |
| class `code-only`, or a place marked `x-code` inside a structure | refused: a page's script sets it, a Sutra never | `RCH-2163` |
| `host: true`, or a place marked `x-host` inside a structure | refused: an address, a folder or a storage key the host chooses, never a Sutra | `RCH-2164` |
| `untyped: true` | refused until Elements types it | `RCH-2165` |
| `loose: true` | accepted; each `x-loose` place takes any JSON value (the element checks it against its own schema when it runs) | – |
| a name the manifest does not have | refused (`expected`: the options a Sutra may write) | `RCH-2162` |

A string written for an `expression` option is read as an expression, as for every expression key of Core and a host kind's `expression`
option (2.11.14): text is written quoted, `title: "'P&L by desk'"`. The one exception is a closed word list: for an option with `values`, a
string in the form of a word (`[a-z][a-z0-9-]*`) is a word, and must be one of them (`density: compact`; `layout: tiles` is `RCH-2170`); an
expression for such an option is written in a form no word has (`$.layout`, `state.layout`, a call, an operator). When an expression option
whose schema is a string does not compile, `RCH-2101` ends with the fix: "text is written quoted: `"'Desk'"`", quoting what was written.

**The schema check** of a literal, and of an evaluated value at bind, is the reading of schema subset 1 that Elements ships as its reference
(`check_props`), applied to the option's schema in the library's file. Its eleven codes are frozen; each maps to one code of this level, and
the problem's `path` is the JSON Pointer of the place (`columns[0].cellStyle.color` is `/panels/N/props/columns/0/cellStyle/color`; a missing
key points at the mapping that lacks it):

| `check_props` | Code | Meaning |
|---|---|---|
| `unknown` | `RCH-2162` | an option, or a key of a closed object inside an option, the schema does not have |
| `code-only` | `RCH-2163`; `RCH-2164` when the option or the place is `x-host` | code, or a place the host chooses |
| `code` | `RCH-2163` | a function as a value (cannot be written in YAML; kept for the one mapping) |
| `untyped` | `RCH-2165` | an option the schema could not type |
| `data` | `RCH-2166` | rows written by hand |
| `required` | `RCH-2168` | a required option, data place or key missing |
| `type` | `RCH-2169` | a value of the wrong JSON type, or one that matches none of an `anyOf`'s forms |
| `value` | `RCH-2170` | outside an `enum` or unequal to a `const` |
| `range` | `RCH-2171` | under `minimum`, over `maximum`, fewer than `minItems` or more than `maxItems` items |
| `pattern` | `RCH-2172` | text that does not match `pattern` (Unicode regular expressions, matched anywhere unless anchored) |
| `deep` | `RCH-2173` | nested deeper than 64 levels |

Every reader of the schemas passes the cases Elements ships beside them (`option_schema_cases.json`): a runtime of this profile gives, for
each case's `props` written as literals, exactly the expected problems under the mapping above.

**Expressions.** An expression option is checked when it compiles by its static type where the checker knows it (checked mode, 4.14): a
type that can never fit the schema's `type` is `RCH-2169`. At bind the value is evaluated and checked against the schema; a value that fails,
fails to evaluate or is masked is written `null` and the element keeps its default, as a host kind's option is (2.11.14). A run-time state
is not a problem (6.4).

**Required.** An option the manifest marks `required` must be written in `props` (class `value` or `expression`) or given in `data:` (class
`data`): `RCH-2168` at `/panels/N/props` for an option (`/panels/N/data` for a data place), or at `/panels/N` when that key is absent.

#### 2.19.4 `data`: rows for the element's data places [since 1.11]

`data` maps a **data path** of the manifest (`rows`, `spec.data`, `data`; written as the manifest writes it, dots included) to the **id of an
entry of the Sutra's `data:`** (2.4), written bare (no `$.`). The entry's rows become a **dataset** of the view (`ViewModel.datasets`,
contract 1.1) under the entry's id, with the entry's `key`, `where`, `limit` and the host's masks, exactly as for the dataset kinds; the
painter puts them at the path (inside a structure too: a chart's `spec.data`). Rows never travel inside `props`.

| The place's `shape` | The entry |
|---|---|
| `rows` | an entry that gives rows (`as: rows`, the default) |
| `record` | an entry that gives one record (`as: record`, or a `record:` source) |
| a type name (`GraphData`) | a mapping of the type's properties that are lists of objects to entries that give rows: `data: { data: { nodes: graph-nodes, edges: graph-edges } }`; the type's required lists must be given; its other properties keep their defaults |

**Errors.** `RCH-2167`: a path that is not a data place of the kind (`expected`: its paths); an id that is not an entry of `data:`; an entry
whose shape does not fit the place; a key of a type's mapping that is not one of its lists of objects. `RCH-2168`: a required data place
(the option's `required`, or `required` in the schema at that place) given no entry.

#### 2.19.5 `bind`: a property bound two ways to a state [since 1.11]

`bind` maps a **bind name** of the manifest (a property: `value`) to a state: `state.<id>` (the Sutra's own, 2.8) or, in a page of an
application, `app.state.<id>` (2.18.2). The bind is two-way and runs in the painter: at bind the property is set from the state's value; when
the element fires the bind's event, the painter writes the bind's detail field to the state, exactly as an effect `set` would (2.8 item 4: a
value that does not fit the state's type is not written). The property is then written in `HostPanel.options` with the state's value.

The detail field must fit the state's type: `type: string` is `text` (a string whose `pattern` is the ISO date `^[0-9]{4}-[0-9]{2}-[0-9]{2}$`
is also `date`), `number` or `integer` is `number`, `boolean` is `boolean`. Wider forms:

- `anyOf [T, null]` fits a state that `T` fits; a `null` writes the state's empty value.
- A union of scalars (`anyOf` of `string`, `number`, `boolean`, perhaps `null`) fits a state whose type is one of its members; a value of
  another member is not written (2.8 item 4).
- An array whose items are a scalar or such a union fits `list`.
- The detail `.` is the whole detail: bindable only when it is itself a scalar or a list. Under the detail forms of 2.19.1 it is an object,
  so at this level it is `RCH-2174`, with words that point at `on:` and `event.<field>`.

Any other field (an object, an `x-loose` or an `x-code` field) cannot be bound at this level: there is no state of a record type, and an
object's values leave through `on:` (`el.form`: `on.submitted` with `event.values.<field>` into a `host:` contract).

**Errors.** `RCH-2174`: a name the manifest's `bind` does not have (`expected`: its names); a target that is not `state.<id>` or
`app.state.<id>`, or a state the Sutra or its application does not hold; a detail field whose type does not fit the state's; the property also
written in `props` (one source for a value).

#### 2.19.6 `on`: the element's events [since 1.11]

`on` maps an **event of the manifest** (`events`) to an effect list. The effects are those a Core panel's `on:` takes at the Sutra's level,
with their rules (2.8 item 4, 2.11.5 and, in a page of an application, 2.18.3); `set: <control>` is not offered (`RCH-2012`, as in a header
action, 2.8 item 6).

**`event.<field>`** reads the event's typed detail in any expression of the list (a `to:`, a `with:` value, a `when`, a `go`'s
`args`, a `fire`'s `with`, a `notify` template):

- a field the detail declares, with a type: read with that type (`string` as text, `number`/`integer` as a number, `boolean`, an array as a
  list); an `enum` field is text; a field that is an object is read by a deeper path, each step typed as its schema says (a declared property
  with its type, any other key as `additionalProperties` says: `event.context.coords.DESK` of the grid's `drill-through` (the example's grid starts as a pivot, `pivot:`, so a cell has members), whose `context` holds a pivot cell's members in `coords`, a group row's in `path` and a plain row's record in `data`);
- a field whose schema is `x-loose`, or an object whose other keys are any JSON (a form's `values`): read as written, a deeper path allowed
  (`event.values.limit`), its type unknown to checked mode;
- the fields of a `$ref` detail as the closed object it names; the fields of a nullable detail (`anyOf` object and `null`) with their types,
  empty while the detail is null; a `null` detail has no field;
- a field marked `x-code` (a live object: `ready.grid`, `ready.chart`): never read;
- `event` alone, or a field the detail does not declare: refused.

**Errors.** `RCH-2175`: a trigger that is not an event of the manifest (`expected`: its events); `event.<field>` that is not read as above
(an unknown field, an `x-code` field, `event` alone). An effect that its level refuses keeps its own code (`RCH-2023`, `RCH-2155`, …).

#### 2.19.7 `alt`: the text alternative [since 1.11]

`alt` is a template (4.11) over the screen, at most 300 characters as written, rendered at bind: what a painter shows where it does not have
the element, what assistive technology reads, and what a print shows beside the panel's datasets. Without `alt` the manifest's `alt` stands;
for a kind whose manifest says `altRequired: true` (an element that paints no text of its own: a chart, a graph) the panel must write it.

**Errors.** `RCH-2176`: no `alt` where the manifest requires one, an empty `alt`, or one over 300 characters.

#### 2.19.8 Kinds no Sutra places: `use` and slots [since 1.11]

- A kind whose manifest names **`use`** (a container whose job the Core language already has: tabs, groups, steps; a host of Sutras such as
  the view or the shell) is placed by no Sutra: `RCH-2161` with the words of `use` ("'el.tabs' is written as the Core kind 'tabs'").
- A kind whose manifest lists **`slots`** is a container that holds other content. Level 1.11 has no grammar for slot content: a container
  with no Core equal comes to a later level (each read with its slots), and until then it is `RCH-2161` too ("'el.split' holds
  content in slots, which this level cannot write").
- A kind that is `not-offered` for any other reason (held for a gate, a required option no Sutra can write) is placed by a hand-written
  Sutra under every rule of this section, and refused on the generated path (`RGK-211`).

#### 2.19.9 Compile result: ViewModel contract 1.11 [since 1.11]

An element panel is a host kind's panel in the view (2.11.14), so a painter dispatches it on the path it already has: `PanelView.kind` is
`host`, `PanelView.data` is `HostPanel {kind, options, alt, on?}` with `kind` the `el.<name>`, `options` the `props` in written order (a literal
as written, an expression evaluated, `null` when it fails or does not fit) followed by the bound properties (2.19.5), `alt` rendered and `on`
the effect lists of its events. Appended to contract 1.10 by the same rules (optional, after the fields of its record, left out when unused;
new definitions carry `x-since: "1.11"`):

| Field | Where | What |
|---|---|---|
| `HostPanel.tag`, `HostPanel.library` | after `on` | the custom element and its library (from the manifest), so a painter loads it without reading the manifest |
| `HostPanel.data` | after `library` | `[ElementData {path, shape, dataset?, parts?}]`: each data place with the dataset that fills it (`dataset` the entry id), or for a type shape `parts` mapping each list to a dataset |
| `HostPanel.bind` | after `data` | `[ElementBind {prop, event, detail, state}]`: each two-way bind; `state` written `state.<id>` or `app.state.<id>` |
| `ViewModel.elements` | last (after `on`) | the elements pin (2.19.1) when the view holds an element panel |

A painter runs a bind as written: it sets `prop` from the state and, on `event`, writes `detail` of the event's detail to the state and
binds again as for a `set`. It fills each data place from its dataset before it hands the options to the element.

**Older painters.** A build for a painter of contract 1.10 or below cuts `tag`, `library`, `data`, `bind` and `ViewModel.elements`. Such a
painter has no kind registered under `el.*` and draws `alt` as muted words (2.11.14): nothing the reader must act on is lost, because an
element panel holds no write of its own (a write is a `host:` contract in its `on:`, which the painter of 1.10 does not run without the
element's event).

#### 2.19.10 Generated Sutras: the ladder and the refusals [since 1.11]

A generated Sutra (2.12) keeps every rule of 2.12 and 2.12.1, with one widening: **`RGK-134` (a host kind refused) does not apply to an
`el.*` kind** in a host that offers the `elements` layer to the person; it still applies to every other host kind. The host's own check, before
the compiler runs, adds:

| Code | Refusal | At |
|---|---|---|
| `RGK-210` | **the ladder**: an element panel where a Core kind covers the request's shape; the message names the Core kind to write (the table below), or the offered fragment the host lists for the kind | the panel's `kind` |
| `RGK-211` | an Elements kind the host does not offer to this person: `genui: not-offered`, or not in the site's offer list, or one the person's language card leaves out | the panel's `kind` |
| `RGK-214` | a layer switched off on the host: an `el.*` kind where the site does not offer `elements` to this person (and, from level 1.12, a code panel where it does not offer `code`) | the panel's `kind` |

**The ladder table.** An element panel of a kind in this table is refused (`RGK-210`) when everything it writes is covered: each option in
`props` is in the kind's covered list, `data` names only its rows, and it writes no `bind` and no `on`. Writing one option, data place, bind or
event beyond the list is the reason to climb, and is accepted. A kind not in the table has no Core equal and is not refused by the ladder.

| Kind | Core kind named | Covered options (anything else climbs) |
|---|---|---|
| `el.grid` | `grid` (2.3 since 1.1; its layout words 2.15.11, 2.17) | `columns` (keys `field`, `header`, `type`, `format`, `width`, `pinned`, `hidden`, `agg`), `title`, `subtitle`, `label`, `density`, `layout`, `rowNumbers`, `filterRow`, `pinRows`, `statusItems`, `sidePanel`, `groupFooters`, `grandTotalAt`, `pivot`; data place `rows` |
| `el.chart` | `chart`, or the Core kind its `spec.kind` names: `line`, `area`, `scatter`, `histogram`, `waterfall`, `candlestick`, `gauge`, `treemap`, `map` | `spec` whose `kind` is `bar`, `line`, `area`, `scatter`, `pie`, `donut`, `heatmap`, `histogram`, `waterfall`, `candlestick`, `gauge`, `treemap`, `map` or `calendar` and whose other keys are `title`, `x`, `y`, `series`, `stack`, `orient`, `legend`; `height`; data place `spec.data` |
| `el.graph` | `graph` | `title`, `layout`, `height`; data place `data` with `nodes` and `edges` |
| `el.form` | `form` (2.8 item 5; with `action`, 2.18.7) or `flow` (2.18.5) when it writes `steps` | `schema`, `value`, `submitLabel`, `cancelLabel`, `label`, `layout`, `readOnly`, `steps` |
| `el.select` | control `dropdown` (`controls:`, 2.8) | the input options below |
| `el.multiselect` | control `multi-select` | the input options below |
| `el.switch` | control `toggle` | the input options below |
| `el.button-group` | control `segmented` | the input options below; `buttons` stands for `options` when its items write only `value` and `label` (any other item key climbs) |
| `el.date` | control `date` | the input options below |
| `el.date-range` | control `date-range` | the input options below |
| `el.tree-picker` | control `cascading` | the input options below; `nodes` stands for `options` only when the list is flat (the same item keys, no `children`): a literal tree has no Core equal, since `cascading` takes its levels from chained controls over data |
| `el.button` | a header action (`actions:`, 2.8 item 6) | `label`, `variant` (the action's `tone`) and one `on.click` with the effects a header action takes; `disabled` written as anything but the literal `false` climbs (a header action has no such key; `requires` is a permission) |
| `el.tree` | `tree` (2.3; a data entry with `node` and `parent` or `path`) | `title`, `label`, `density`, `openDepth`, `emptyText`, and `mode` written as the literal `grid` (the org chart, sunburst and icicle modes, `modes`, measures and editing climb); data place `data`. Offered from Elements 5.3 |
| `el.tabs` | `tabs` (a tabs panel: `each`, `tabTitle`, `panels`), or `layout.tabs` on the screen | `tabs`, `value`, `label` (a vertical `orientation`, `manual`, `disabled` and the `close` event climb). Offered from Elements 5.3 |
| `el.split` | `layout.split` (`between: [left, right]`, `resizable`) | `panes` with exactly two items, `direction` written as the literal `horizontal`, `label` (a vertical split, more panes, `step`, `value` and the `resize` events climb). `persistKey` is the host's (a storage key, `x-host`): a Sutra never writes it (`RCH-2164`), so it neither covers nor climbs. Offered from Elements 5.3 |
| `el.accordion` | `layout.sections` with `collapsed` (collapsible sections of the screen) | `sections`, `collapsible`, `label` (`single`, `level`, `value` and the `change` event climb). Offered from Elements 5.3 |

**The input options** (the seven control rows): `label`, `value`, `options`, `default`, `disabled`, `required`, `min`, `max` (those the kind
has), and at most one `bind`, or one `on.change` whose effects are only `set` of a state. Anything beyond climbs.

**No Core equal.** Every other kind the manifest offers is listed here and is never refused by the ladder: `el.code`, `el.code-diff`,
`el.column-map`, `el.combobox`, `el.datetime`, `el.filter-bar`, `el.masked`, `el.nav-list`, `el.number`, `el.sequence`, `el.slider`,
`el.spans`, `el.tags`, `el.threads`, `el.time`. An offered kind of the loaded manifest in neither list is a defect of this table, which the
kit's test finds (a new Elements kind comes with its row here). A row marked "Offered from Elements 5.3" applies once the loaded manifest
offers the kind; with an older manifest the kind is not offered (`RGK-211`) and its row waits.

The kit reads the table and the list from this section; a host may add a row for a kind its own fragments cover (naming the fragment), never
remove one.

#### 2.19.11 The machine forms [since 1.11]

| File | Normative for |
|---|---|
| `sutra-1.11.schema.json` (now merged into the generated schema) | the element panel as written (2.19.2–2.19.7): its keys and their shapes. The option values are checked against the Elements schemas, not here |
| `viewmodel-1.11.schema.json` (now merged into the generated schema) | contract 1.11's additions (2.19.9) |

Both are transitional, as the 1.10 files were: the compiler build of level 1.11 writes them into the generated `sutra.schema.json` and
`rachana.lang.json` (where the profile's names carry `profile: elements`) and into `viewmodel.schema.json`, and deletes them. Rachana-EL is
unchanged: `event.<field>` is a name path parsed by Part B, recognised in its scope by the checker (4.3 gains the row "`event.<field>`: in an
element panel's `on:` (2.19.6), the event's typed detail").

#### 2.19.12 Codes of level 1.11 [since 1.11]

The range `RCH-2160`..`2179` is the `elements` profile (6.2 gains the row); `2177`..`2179` are reserved. Each code has one meaning.

| Code | Meaning |
|---|---|
| `RCH-2160` | an element panel that cannot stand or sits where it may not: a key it does not take, `props`, `data`, `bind` or `on` not a mapping, inside a `group` with `each` or a `tabs` panel (2.19.2) |
| `RCH-2161` | an Elements kind no Sutra places: one whose manifest names `use`, one with `slots` (2.19.8) |
| `RCH-2162` | an option, or a key of an option's closed structure, the schema does not have (`unknown`, 2.19.3) |
| `RCH-2163` | code: a `code-only` option, an `x-code` place, a function as a value (2.19.3) |
| `RCH-2164` | a place the host chooses: an `x-host` option or place (an address, a folder, a storage key) (2.19.3) |
| `RCH-2165` | an option the schema could not type (`untyped`, 2.19.3) |
| `RCH-2166` | rows written by hand: a `data` option or place in `props` (2.19.3) |
| `RCH-2167` | `data:` that cannot stand: not a data place, not an entry, a shape that does not fit (2.19.4) |
| `RCH-2168` | a required option, data place or key missing (2.19.3, 2.19.4) |
| `RCH-2169` | a value of the wrong type (2.19.3) |
| `RCH-2170` | a value outside its words or unequal to its constant (2.19.3) |
| `RCH-2171` | a number or a list out of its bounds (2.19.3) |
| `RCH-2172` | text that does not match its pattern (2.19.3) |
| `RCH-2173` | a value nested deeper than 64 levels (2.19.3) |
| `RCH-2174` | a `bind` that cannot stand (2.19.5) |
| `RCH-2175` | an `on:` trigger that is not an event of the element, or an `event.<field>` its detail does not offer (2.19.6) |
| `RCH-2176` | an `alt` missing where required, empty or too long (2.19.7) |

**One node, one code.** An option refused by its class (`RCH-2163`..`2166`) is not checked further; a structure is checked to its first
refusal at each place, and every place is reported in document order. Every other code named here keeps its meaning (`RCH-2008`, `2012`,
`2021`, `2023`, `2060`, `2101`, `2155`).

#### 2.19.13 Conformance [since 1.11]

The cases of this level are in `conformance/1/`, each file `since: "1.11"` and `profile: [core, elements]` (a case about a host without the
profile is a `core` case, `given.profiles: []`), run on every runtime of 1.11 that has the profile and reported `unsupported` elsewhere. A
case names the manifest its host loads with `given.elements`: a fixture folder below `conformance/fixtures/elements/` (CONFORMANCE 5.1):

| Fixture | What |
|---|---|
| `kinds-format-1` | the 37 real kinds, byte for byte from Elements format 1 (the copy of its release candidate; copied again at the Elements release tag), with their sixteen schema files and `option_schema_cases.json` |
| `synthetic-format-1` | seven kinds of a synthetic library `drishti-test-kit` in the same format, for what the real kinds do not show: a kind with `use`, a container with slots, a host of Sutras, binds to a number and to a list, a record data place, an `x-host` and an `untyped` option, a nullable detail bound whole, a `$ref` and a `null` detail, an open detail, a manifest field the format does not know |

| Suite | What it pins |
|---|---|
| `problem/level-1-11-props` | the option classes and marks, the eleven schema codes, required options, expressions in `props` (2.19.3) |
| `problem/level-1-11-wiring` | `data`, `bind`, `on` and `event.<field>`, `alt`, placement, kinds no Sutra places (2.19.2, 2.19.4–2.19.8) |
| `problem/level-1-11-levels` | an `el.*` kind below 1.11 (`RCH-2008`), `props` on a Core kind, a Sutra of 1.10 unchanged, the profile with no manifest (2.19, 2.19.1, 2.19.14) |
| `problem/level-1-11-no-profile` | a host without the profile (`RCH-2060`); a `core` case, as every `RCH-2060` case is |
| `sutra/level-1-11/elements` | the view of an element panel: `HostPanel` with `tag`, `library`, `data`, `bind`, the dataset, `ViewModel.elements` (2.19.9) |

The generated-path refusals (`RGK-210`, `RGK-211`, `RGK-214`) are a host's, not the compiler's: their cases are in the kit's
`spec/1/genui/generated-layers-cases.json` (on the class path of rachana-core as `rachana/genui/generated-layers-cases.json`), which every host of generated Sutras reads.

#### 2.19.14 Why no earlier Sutra changes meaning (the reading proof) [since 1.11]

| Addition | What an earlier document holds there | Why its meaning cannot change |
|---|---|---|
| a panel `kind: el.<name>` | `RCH-2021` (no Core kind is named `el.<name>`, and no module registers an `el.*` host kind; from this level a host refuses, when it builds its profiles, a module manifest that claims the prefix `el.`, which belongs to this profile) | read only with the profile at 1.11; below 1.11 `RCH-2008`, and the `expected` lists of `RCH-2021` at lower levels do not change |
| the panel keys `props`, `data`, `bind`, `alt` on an element panel | `props`, `data`, `bind` refused on every Core kind (`RCH-2023`); `alt` already an option of Core `image` | taken only on an `el.*` panel; on every other kind `props`, `data` and `bind` stay refused with today's words, and `alt` keeps its meaning on `image` |
| `event.<field>` in an element panel's `on:` | an element panel has no earlier meaning | the form panel's `event.<field>` (2.8 item 5) and a page's (2.18.4) keep theirs |
| codes `RCH-2160`..`2179` | unused (6.2) | new codes; no code changes meaning |

**Against reserved.yaml.** Level 1.11 defines no Rachana-EL token and no function: nothing leaves `tokens` or `names`, `defined` gains
nothing. **Against the profiles.** The `drishti` and `analytic` profiles name no `el.*` kind; a 1.4 host kind keeps 2.11.14 unchanged
(options as panel keys, a panel of the screen only, `RGK-134` on the generated path).

#### 2.19.15 Answers to the open questions

The fifteen questions this level was written with are answered; the text above follows the answers:

1. The fixture is the 37 kinds of the Elements release candidate (2.19.13), copied again at the release tag.
2. `elementsVersion` is whatever the release writes; the fixture is a copy and is not edited.
3. A string in an `expression` option is an expression, closed words the one exception; no template reading (a second way). `RCH-2101`
   carries the quoted-text fix (2.19.3).
4. `props:` stays: the real collisions include `title`, `height`, `label`, `layout`, `columns`, `data` (`el.button`) and `actions` (`el.form`).
5. No record state at 1.11: `el.form`'s `value` bind is `RCH-2174`; values leave through `on.submitted` and `event.values.<field>`.
6. Grid editing is refused through its class in Elements (code-only until a typed edit event); plain editing is Core `grid` with `form.action`.
7. Data entries by id only. 8. A type shape's scalar properties keep their defaults. 9. Own fragments yes, a library's no, until a library
   can declare a profile. 10. The ladder's four rows are confirmed and extended by the inputs (2.19.10). 11. `tag`, `library` and the pin stay
   in the view. 12. A value that fails at bind is `null`. 13. The usual `more` limit. 14. `el.` belongs to the profile (a host rule).
15. A `group` without `each` and a `layout.tabs` tab; never inside a `tabs` panel.

Still with Elements before its release (they change the fixture, not this text): `use` on the view, the shell and the inert wrapper (then
`RCH-2161`); the shell's open details closed; the inputs that give no value given a detail and a bind, and the ISO date pattern on dates;
`@bind … .` for the date range and the filter bar.

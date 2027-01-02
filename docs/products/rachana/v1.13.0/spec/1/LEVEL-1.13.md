<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.13, complete applications

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.21 of its document model, kept in a file of its own so
that each file stays readable. Every convention, section number and code of SPEC.md holds here; "2.8 item 4" names a section of SPEC.md,
"2.11.13" a section of [LEVEL-1.4.md](LEVEL-1.4.md), "2.18.x" one of [LEVEL-1.10.md](LEVEL-1.10.md), "2.19.x" one of
[LEVEL-1.11.md](LEVEL-1.11.md), "2.20.x" one of [LEVEL-1.12.md](LEVEL-1.12.md) and "2.21.x" one of this file. Its machine forms are
[action-contract.schema.json](action-contract.schema.json) and [app.schema.json](app.schema.json) (extended at this level),
`sutra-1.13.schema.json` (now merged into the generated schema) and `viewmodel-1.13.schema.json` (now merged into the generated schema)
(2.21.16); its cases are the
level 1.13 suites of `conformance/1/` (2.21.19).

### 2.21 Level 1.13: complete applications [since 1.13]

Level 1.13 lets a **new** application do what business screens do beyond reading and editing a record: start long work and watch it, take a
file, hear what the server tells the reader, change many rows in one request, take line items in a form, have the server check a field
while it is typed, move things by dragging them, and link to another application. It adds no code, no markup and no second way to draw:
every construct is Core, painted by the one painter, and every one of them stands on an **action contract** the host publishes (2.18.9,
extended in 2.21.1). A level of the language replaces no screen of any host: a host decides on its own which of its screens, if any, it
ever writes as an application.

| # | Job | Construct (one way each) | Section |
|---|---|---|---|
| 1 | long-running work | `host:` on a `job` contract; the data source `job:`; the panel kind `progress` | 2.21.2 |
| 2 | a secret the reader types | a contract input of type `secret`, fed by a `password` field only | 2.21.3 |
| 3 | a file | `upload:` on a `file` field | 2.21.4 |
| 4 | notices from the server | `notices:` in the application document; the page trigger `notice` | 2.21.5 |
| 5 | many rows, one change | `form.bulk` on a table or grid; `each:` as a `records` input's value | 2.21.6 |
| 6 | line items in a form | the field type `rows` | 2.21.7 |
| 7 | a field the server checks while it is typed | `check:` on a field | 2.21.8 |
| 8 | drag and drop | `on: move`, `on: reorder`, `drag:` with `on: drop` on Core kinds | 2.21.9 |
| 9 | links between applications | `go: { app, page }`, a page link's `app:`; `links:` and `entry: true` | 2.21.10 |
| 10 | other languages | top-level `messages:`: **planned**, nothing specified at this level | 2.21.11 |

**The split that every item keeps** (2.11, 2.18): the server computes, checks, stores and decides; the painter draws and holds what the
reader types until it is sent; every effect that leaves the page goes to the host. No construct here lets a document write a figure, name
an address, hold a file's bytes, see a secret, or run what the host did not offer. A job's progress is a read, a file is a handle, a notice
is data, a drag is an input gesture whose effects are ordinary effects; nothing is drawn as moved, saved or done before the server says so.

**Nothing here changes a Sutra or an application document of level 1.0 to 1.12**: the same text gives the same compile result, byte for
byte (7.2 rule 2; the reading proof is 2.21.17). Every name of this section has `since: 1.13` and the profile `core`; a name of this section
in a document that declares a lower level is `RCH-2008` with the usual words (2.1 rule 4), with one exception: `notice` in a page's `on:`
is an event name below 1.13, so there it keeps the answer of 2.18.4 (`RCH-2145` for an event the application does not declare). The codes of this level are `RCH-2330`..`2339`
(2.21.18; `2340`..`2379` are reserved for it).

**The last level of major 1.** Level 1.13 is the last language level of `rachana: 1`: no level 1.14 is planned, and what
follows is fixes to this text, conformance cases and the hosts' own work. Text catalogues (2.21.11) stay planned and come, if
ever, through a decision of their own.

**One way per job.** Where an earlier level already says a thing, this level reuses it and says so: a write is still `host:` with `with:`
(2.8 item 4, 2.18.9), and a job is started the same way; a page's reactions are still its `on:` (2.18.4) and keep its list of effects; live
data is still level 1.5's; an event between the pages of one reader is still `fire` (2.18.3.4), and a notice from the server is a different
thing with a different name; a table or grid is still edited through `form:` (2.18.7), and a bulk change is one more key of it; a selection
is still `select: multi` (1.3); a form's fields, rules, drafts and answer are still the form's (2.11.13, 2.18.6), and a file field and a
password field are still 1.4's field types with what this level adds to them.

**Where the constructs may sit.** Each construct of this level that names an action contract (`job:`, `progress`, `upload:`, `check:`,
`form.bulk`, `each:`, a notice trigger, `go: {app, page}` and a page link's `app:`) sits only in a page of an application (2.18.2): elsewhere
it is `RCH-2155` with the words of 2.18.2, and the contract it names must be in the application's `actions:` (`RCH-2154`, 2.18.9). The field
type `rows` (2.21.7) and the drag constructs (2.21.9) are accepted in every Sutra of 1.13; whatever action they reach is checked as every
action is.

#### 2.21.1 Action contracts at level 1.13 [since 1.13]

A contract keeps the shape of 2.18.9 and gains two modes, three input types and the keys they need
([action-contract.schema.json](action-contract.schema.json)):

| Field | Mode | Type | Meaning |
|---|---|---|---|
| `mode` | | adds `job`, `upload` | `job`: an action that takes long, started as a write is and watched as a read (2.21.2); `upload`: the door through which a file reaches the server (2.21.4) |
| `input.type` | `write`, `job` | adds `secret`, `file`, `records` | `secret`: a value the reader types and nobody sees again (2.21.3); `file`: an upload's handle (2.21.4); `records`: a list of records (2.21.6, 2.21.7). A `compute` contract takes none of the three; an `upload` contract takes no input |
| `input.of` | | mapping name → input | `records` only (required): the fields of each record, each an input of the types of 2.18.9 (no `secret`, `file` or `records` inside) |
| `input.max` | | integer 1..500 | for `records` (required): the most records one request carries; 500 is the language's ceiling (a body over it is refused by the host as well) |
| `input.from` | | list of contract names (1..8) | `file` only (required): the upload contracts whose handles the input accepts |
| `changes` | `job` | boolean, default `true` | `true`: the job changes something, so its start is confirmed by the host as a write is (2.18.9); `false`: it only computes, and its start is not confirmed |
| `watch` | `job` | permission name | a reader who holds it sees every person's runs of the job (`scope: all`, 2.21.2); without it a reader sees their own |
| `cancel` | `job` | permission name | who may cancel a run beside the person who started it |
| `confirm`, `approval` | `write`, `job` that `changes` | as 2.18.9 | a job that changes something is confirmed and approved as a write is |
| `output` | `job`, `compute` | as 2.18.9 | `job`: the typed record a finished run carries as `result` |
| `result` | `job` | table name | the table the job writes its result to, read as any table |
| `accept` | `upload` | list (1..16) of media types or `.ext` endings | what the door takes (required) |
| `max-bytes` | `upload` | integer ≥ 1 | the largest file (required) |
| `max-files` | `upload` | integer 1..64 | the most files one field may hold (required) |
| `partial` | `write`, `job` with a `records` input | boolean, default `false` | `false`: all or nothing; `true`: the server may answer an outcome per record |
| `once` | `write` | boolean, default `false` | the write makes a value the reader sees once; the host shows it, the page never has it (2.21.3) |

A contract with a `secret` input has no `approval` other than `none` (a waiting request would hold the secret). A contract that says `once`
has no `approval` other than `none` and no `records` input. A `records` input has `of` and a whole `max` of 1 to 500, a `file` input has
`from`, and `once` is `true` or `false`. A contract outside these shapes is not read (a page that names it has `RCH-2154`), and a notice kind
with a field named `title` or `at` is not read either (`RCH-2334` where a page or the application names it). A `job` contract may carry
`confirm` and `approval` when it `changes`; an `upload` contract carries neither, nor `output`.

**Notice kinds.** The same document lists the notice kinds the host publishes: `notices: [ {kind, title, fields: {name: type}, requires?} ]`
(`kind` a dotted name, `fields` at most 16, each of the types of an event's payload, 2.18.3.4, and none named `title` or `at`). The host's
`ActionResolver` serves them with the contracts; the conformance cases give them in `actions.yaml` (2.21.5).

**Read at the document's level.** A compile of a document below 1.13 reads the contracts **narrowed**: a `job` or `upload` contract, and a
contract with a `file` or `records` input, is left out (as a contract the host does not offer: `RCH-2154` where a page names it), an input
of type `secret` is read as `text`, the keys of this level (`once` among them) are dropped and the notice kinds are not read. A document of
1.10 to 1.12 reads a `once` contract as a plain write, which is safe because the host removes the value whatever the document's level. So a document of 1.10 to 1.12
compiles as before against a host that publishes 1.13 contracts; the server keeps every rule of this level whatever the document's level.

**Compile result.** `EffectView.contract` (contract 1.10) gains `mode: job` on a `host` effect that starts a job, and `changes: false` when
the job changes nothing (2.21.13).

#### 2.21.2 Jobs [since 1.13]

A **job** is an action that takes long: a load, a recalculation, an export of a large book. A page starts it, watches its runs and reacts
when one ends; the server runs it, keeps its runs and decides who sees them.

```yaml
data:
  runs: { job: loads.run, scope: mine, last: 5 }
panels:
  - id: start
    kind: form
    form: { fields: [ { id: file, label: File, type: file, upload: loads.file, required: true } ] }
    on: { submit: [ { host: loads.run, with: { file: event.file } } ] }
  - id: load-progress
    kind: progress
    rows: "$.runs"
    steps: [ Read, Check, Write ]
    cancel: true
    on:
      done:   [ { refresh: { data: [ history ] } }, { notify: "The load finished" } ]
      failed: [ { notify: "${@.words}", tone: bad } ]
```

**Start.** `host: <job contract>` with `with:`, exactly as a write (2.18.9): the inputs are checked the same way, the host confirms the
start with the server's words when the contract `changes`, and the server answers with the run's id and nothing else. There is no `start`
effect. `form.action`, `flow.action`, `form.bulk`, `what-if` and `check:` never name a job (`RCH-2331`).

**Read: the data source `job:`.** The sixth source of the "exactly one" rule of 2.4 (`RCH-2073` for a second source in the entry):

| Key | Req. | Type | Default | Meaning |
|---|---|---|---|---|
| `job` | yes | an action name | | a contract of mode `job` the application lists |
| `scope` | | `mine` or `all` | `mine` | `mine`: the reader's own runs; `all`: every person's, for a reader who holds the contract's `watch` (the entry is empty, with the host's words, for one who does not); `all` needs the contract to declare `watch` |
| `last` | | integer 1..50 | `1` | the most recent runs read, newest first |

The entry's rows are the runs, each `{id, state, step, of, percent, words, started, ended, by, result}`: `state` one of `queued`, `running`,
`done`, `failed`, `cancelled` (a painter treats the word as an open set, 4.15 rule 3), `step` and `of` the step reached and the number of
steps, `percent` when the job reports one, `words` the server's words about the run (never row values), `started` and `ended` times, `by`
the person who started it, `result` the contract's `output` record once the run is `done`. A `job:` entry is live by nature: it takes no
`live:`, `where`, `key`, `fields` or `window`, needs no `refresh`, and a `refresh` naming it is answered by the host as a fresh read. Its rows
travel as every read's do (2.21.12).

**Draw: the panel kind `progress`.**

| Key | Req. | Type | Meaning |
|---|---|---|---|
| `rows` | yes | `$.<entry>` | a `job:` entry of the page; nothing else (no expression, no other entry) |
| `steps` | | list (1..12) of templates | the words for steps 1..n (default: the run's `words`) |
| `cancel` | | boolean, default `false` | `true`: a Cancel is offered on a running run the reader may cancel; the host runs the contract's cancel through its front door and confirms it |
| `on` | | mapping `done`, `failed`, `cancelled` → effect list | what the page does when a run ends that way |
| the common panel keys | | 2.3, 2.8 item 8 | `title`, `description`, `area`, `order`, `span`, `height`, `when`, `requires`, … |

The panel draws the newest run as a bar or as steps and earlier runs as a short list, each state in the host's words. **React:** each list
of `on` reads the run as `@` (`@.words`, `@.result.<field>`) and the screen, and takes the effects of a page's `on:` (2.18.4: `set`,
`toggle`, `clear`, `notify`, `refresh`, `open`, `close`) and, when the entry is `scope: mine`, `go`; any other effect there, and `go` under
`scope: all`, is `RCH-2330` (a run ends without the reader's gesture, so it starts no action, and another person's run never moves the
reader, as a notice never does). A list fires **once per run per open page**: the painter runs it when it first sees the run in that state,
never again for the same run, and a page opened after the run ended does not run it. A job's result is read as any data: the contract's
`result` table, or `@.result` in the list.

A `progress` panel sits wherever a panel may, except in the panels of a flow step and in a typed fragment (it reads a page's entry).

**Compile result.** `Dataset.job {action, scope, last}` on the entry's dataset; `PanelView.kind` `progress` with `PanelView.data`:
`ProgressData {dataset, steps?, cancel, on?}`: its `on` lists as every panel's lists are written, except that the words of `notify` and
`copy`, a `set`'s `to` and a `when` stay as written, for the painter to evaluate over the run when it ends (2.21.13). **Errors.** `RCH-2330` a `job:` entry or
a `progress` panel that cannot stand: a key the entry does not take, `scope` outside its words or `all` on a contract without `watch`, `last`
outside 1..50, `rows` that is not a `job:` entry of the page, `steps` of the wrong shape, a trigger other than `done`, `failed`,
`cancelled`, an effect the list does not take (`go` on a `scope: all` entry among them), the panel in a flow step or a typed fragment. `RCH-2331` a `job:` naming a contract that is
not a job, a job contract named by `form.action`, `flow.action`, `form.bulk`, `what-if` or `check:`. `RCH-2073` a second source in the entry.

#### 2.21.3 Secrets [since 1.13]

A contract input of type `secret` (a password the reader sets, a token it pastes) reaches the server and nothing else: no state, no view,
no draft, no log, no event, no answer.

**The rule.** In a page of an application, a `secret` input takes its value only from a `password` field (2.11.13) of the form or flow that
sends it:

1. in the `with:` of a `host:` in that form's or flow's `on: submit` list, written `event.<field>` where `<field>` is a `password` field of
   that form or flow; or
2. through the form's or flow's `action` (2.18.5, 2.18.7: a flow's, and a table's or grid's editing form), from the `password` field of the
   input's name; a `password` field of such a form feeds only a `secret` input.

Any other value of a `secret` input is `RCH-2332`: a literal, a state, a `let`, an argument, a control, a template or any expression
other than `event.<field>` itself, an event's payload, a `check:`'s `with`, or a field that is not a password. Three routes are closed
earlier, by one node one code: a fragment's parameter cannot reach a `secret` input because a typed fragment never names a host action
(`RCH-2117`); `event.<password>` cannot be given as a fragment argument at a use because `event` is read only in a form's lists
(`RCH-2012`); a code panel cannot ask for a contract with a `secret` input (`RCH-2186`, 2.21.12).

**And the other way round**: in a page of an application at 1.13, in an effect, `event.<field>` of a `password` field stands **only as
the whole value of a `secret` input**. Anywhere else it is `RCH-2332`: an input of any other type, a `host:` that is not a contract, a
`fire` payload, the arguments of `go` (they reach the address), `copy`, `export`, and any template or expression that reads it. 1.4's own
rule stays: a `set` or a `notify` that reads a password is `RCH-2058`. A form's own rules and `when`s may still read it (a rule "the two
passwords are the same" is checked by the painter and again by the server, and its value goes nowhere). 1.4's hand-off `host … with: {
secret: event.password }` stays as it is in a Sutra that is not a page of an application.

**Flows keep no password.** A flow's draft never holds a password (its `values` have it `null`, 2.18.5); so a `password` field of a flow that
feeds a `secret` input sits on the flow's **last** step, asked when the flow is sent (`RCH-2332` on an earlier step).

**A value shown once.** A contract may say `once: true`: its write makes a value the reader sees exactly one time (a new API token's
text). The host keeps that value away from the page. It is not in the answer the page receives, not in state, an event, a draft,
history or a log, and no expression, effect or `on:` entry can read it. The host shows the value in its own dialog, which a page cannot
open, read or style. A page learns only that the action is done, as for any write. `once`
is only on a `write` contract whose `approval` is `none` (a waiting request would hold the value) and that has no `records` input. A
code panel cannot ask for a `once` contract (`RCH-2186`, as for a `secret` input). A host that sends `once: true` on any other contract
sends a contract the compile refuses to read, as it does any contract outside the schema.

**Compile result.** Nothing new: a password's value is `null` in `FormPanel.values` (contract 1.4) and the effect carries the expression
text `event.<field>`, filled in by the host when the form is sent and never written back. **Errors.** `RCH-2332` as above.

#### 2.21.4 Upload [since 1.13]

A **file field** (2.11.13) takes the upload contract its files go through. The painter hands the chosen files to its host; the host sends
the bytes to the server's door for that contract and gives back the server's typed reply; the field's value is the reply's **handle**.

```yaml
fields:
  - { id: file, label: File, type: file, upload: loads.file, accept: [ .jsonl, .gz ], required: true }
rules:
  - { rule: "file.bytes < 500000000", message: "Files above 500 MB load at night", severity: warn }
```

| Key of a `file` field | Type | Default | Meaning |
|---|---|---|---|
| `upload` | an action name | | a contract of mode `upload` the application lists |
| `multiple` | integer 1..the contract's `max-files` | `1` | the most files the field holds; above 1 its value is a list of handles |
| `accept` | list (≤ 16) | the contract's | as 1.4; each entry must be one of the contract's `accept` |

**The reply.** `{handle, name, bytes, mediaType, checks: [{name, ok, words}]}`: the handle is opaque, the reader's, bound to that contract
and alive for the contract's time; the bytes and their hash are never part of what a page reads. The form reads the reply's facts as
`<field>.name`, `<field>.bytes`, `<field>.mediaType` and `<field>.checks` in its rules, `when`s and templates and in its `on: submit` list
(`event.<field>.name`); with `multiple` above 1 each fact is a list in the order of the files. The painter draws each file's progress, the
server's check words and Remove; a file the server refuses never becomes a value.

**The handle goes to a `file` input.** A form sends the handle to a `file` input of a write or job contract, through `host:` (`with: { file:
event.file }`) or the form's `action`. The input's `from` must list the field's upload contract; a `file` input takes **only** a file
field's value (a literal, a state, an argument or a template is a handle typed by hand: `RCH-2333`).

**In a page of an application, every file field has an `upload:`** at 1.13 (`RCH-2333` without one): there is no unnamed door. A file field
outside an application, or in a document below 1.13, keeps 1.4's meaning (the host keeps the file and gives back a handle of its own).

**Compile result.** `FormField.upload {action, multiple}` and the field's `accept` as written or the contract's (2.21.13). **Errors.**
`RCH-2333` an `upload:` that cannot stand: on a field that is not a `file` field, a contract that is not an upload contract (or one named by
`host:`, `form.action`, `flow.action`, `what-if` or `check:`), `multiple` outside its bounds, an `accept` entry the contract does not take, a
`file` input whose `from` does not list the field's contract or that is fed by anything but a file field, and a `file` field without
`upload:` in a page of an application.

#### 2.21.5 Notices [since 1.13]

A **notice** is something the server tells a reader: a request waits for their approval, a load they started failed at night. The server
raises it; the host keeps it in the reader's inbox and tells the open pages that listen.

**In the application document**, `notices: [ <kind>, … ]` (at most 16, none twice) lists the kinds its pages may hear; each is a kind the
host publishes (2.21.1).

**In a page**, `on:` takes the trigger `notice`, whose value is a list (at most 16) of entries `{ kind, when?, do }`: `kind` one of the
application's `notices`, `when` an expression, `do` an effect list.

```yaml
on:
  notice:
    - kind: approvals.waiting
      do: [ { refresh: { data: [ requests ] } }, { notify: "${event.title}" } ]
    - { kind: loads.failed, when: "event.load == args.load", do: [ { notify: "The load failed", tone: bad } ] }
```

In an entry's `when` and `do`, `event.<field>` reads the notice's declared fields with their types, and `event.title` and `event.at` its
title and time. The effects are those of a page's `on:` (2.18.4: `set`, `toggle`, `clear`, `notify`, `refresh`, `open`, `close`): a notice
does not act for the reader and does not move them (`go`, `fire`, `submit`, `host`, `export`, `copy` there are `RCH-2157`, as in every
page's `on:`). **The bind, for one notice**, as for an event (2.18.4): when a notice of a listed kind comes, the host binds the page again
with it and the painter runs only the entries of that kind of **that** answer.

**Two names, two jobs.** An application event (`fire`, 2.18.3.4) passes between pages of one reader and never comes from the server; a notice
comes from the server and is never fired by a page. At 1.13 an application may not declare an event named `notice` (`RCH-2145`, as for
`enter`).

**The inbox is data.** A host publishes the reader's notices as a live table and a write contract that marks them read; a page reads them as
it reads any table. The library `core` ships the fragment `inbox` with the painter of this level: it draws the list and the unread mark and raises an event
with the notice's key when the reader opens or marks one; the page's list for that event calls the host's mark-read contract (a typed
fragment never names a host action, `RCH-2117`).

**Compile result.** `AppView.notices` (the kinds, each with its title and fields); `ViewModel.on.notice`: `[{kind, do: [EffectView]}]`
(2.21.13). **Errors.** `RCH-2334` a notice kind the host does not publish or that is listed twice, more than 16, a published kind with a
field named `title` or `at`, an entry whose `kind` the application does not list, an entry that cannot stand (a key it does not take, no
`do`), an `event.<field>` its kind does not carry. `RCH-2157` an effect the list does not take.

#### 2.21.6 Bulk changes [since 1.13]

Many rows, one change: one request, one confirmation with the server's words ("Disable 37 users"), one answer, one audit event. Two forms,
for the two ways people change many rows.

**(a) Edited cells: `form.bulk`.** On a `table` or `grid` whose `form:` has `edit: cells` (2.18.7), `bulk: <write contract>` gathers every
pending cell change (typed, pasted, filled down) as records `{key, values, version?}` and sends them together when the reader saves: the
painter shows the host's Save bar ("7 rows changed"), the host confirms once and the server answers one `FormAnswer` whose problems name
`records[i].<field>`, shown at their cells.

```yaml
- id: limits
  kind: grid
  rows: "$.limits"
  rowKey: LIMIT_ID
  form: { edit: cells, bulk: limits.update-many, fields: [ { id: limit, label: Limit, bind: LIMIT, type: money, currency: USD } ] }
```

The contract has exactly one `records` input and no other required input; the input's `of` declares `key` and `values` (type `record`), and
may declare `version`. `bulk` and `action` may both be written: `action` then serves `edit: beside` and New, and `bulk` the cells. Without
`action`, `new:` is not offered. Above the input's `max` the painter accepts no further change and says so; `optimistic` belongs to
`action` and is not applied to a bulk save.

**(b) Selected rows: `each:`.** In the `with:` of a `host:`, the value of a `records` input may be

```yaml
with: { changes: { each: queue, record: { user: "@.USER", roles: "@.PROPOSED_ROLES" } } }
```

`each` names a panel of the page with `select: multi` (1.3); `record` maps each field of the input's `of` to an expression over the
selected row (`@`) and the screen; every required field is given. The selected rows go to the server only as the values so written. An
action whose `do` holds such a `host:` is drawn disabled, with the host's words, while the selection is empty or larger than the input's
`max`; a host asked anyway refuses a body above `max` and nothing runs. 1.3's `bulk: true` on an action stays what it is
(the action's request carries the selected keys to a host action); an action does not carry both (`RCH-2335`).

**Compile result.** `PanelView.form.bulk` (the contract's name), `PanelView.form.bulkMax` (the input's `max`) and `PanelView.form.bulkInput` (the input's name: the painter sends the changes under it without asking the host); a `host` effect's
`with` value `{each, record, max}`: `each` and `record` as written, with `record` as expression texts the painter evaluates per selected row, and `max` the input's `max` (at most 500), always written, so the painter can draw the action disabled above it (2.21.13). The panel `each` names writes each row's key on the row (`Row.key`), so the painter sends the selected rows by key; a selected key with no row sends nothing (the action is refused, never sent with empty values). **Errors.**
`RCH-2335` `form.bulk` or `each:` that cannot stand: `bulk` on a form without `edit: cells` or on a panel other than a `table` or `grid`, a
contract that is not a write contract with exactly one `records` input, an `of` without `key` and `values`, a `max` above 500, `new:`
without `action`, `each:` naming a panel that is not of the page or has no `select: multi`, a `record` field the input does not declare or a
required one not given, `each:` on an input that is not `records`, on a `records` input without `max` or with one above 500, or outside a `host:`'s `with:` in an action's `do` (a row click, a submit or a drag list has no selection to send), `each:` in an action with `bulk: true`.
`RCH-2331` a job contract named by `bulk`.

#### 2.21.7 Line items in a form: the field type `rows` [since 1.13]

```yaml
- { id: lines, label: Lines, type: rows, min: 1, max: 50, key: line_id,
    fields: [ { id: account, type: enum, options: [ cash, fees, tax ], required: true },
              { id: amount, type: money, currency: USD } ],
    rules: [ { rule: "amount != 0", message: "An amount is needed", fields: [ amount ] } ] }
```

A field of `type: rows` (in a `form` panel's `form:` and a flow's `flow:`) holds a list of records the reader adds, removes and reorders.

| Key | Req. | Type | Default | Meaning |
|---|---|---|---|---|
| `fields` | yes | list (1..20) of form fields | | the fields of each row (no `rows`, `file`, `password`, `code` or `hidden` field inside) |
| `min` | | integer 0..`max` | `0` | the fewest rows; `required: true` is `min: 1` |
| `max` | | integer 1..200 | `50` | the most rows |
| `key` | | a field id of `fields` | | the field that identifies a row (kept as the reader reorders) |
| `rules` | | list of form rules | | rules over one row |
| the common field keys | | 2.11.13, 2.18.6 | | `id`, `label`, `help`, `when`, `step` (a flow's), `readonly` |

Inside `fields` and the field's own `rules` a bare name is a field of the row. A form rule reads the list by the field's id, with the list
functions of Core: `sum(lines, 'amount') == total`. The value is a list of at most 200 records; drafts keep it; a flow holds it in one step.
It maps to a contract input of type `records` whose `of` declares the row's fields; `FormAnswer` problems name `lines[3].amount`. A `rows`
field is not offered in a table's or grid's `form:` (a table is already rows).

**Compile result.** `FormField.rows {fields, min, max, key?}` (2.21.13); the value as a list of records in `FormPanel.values`. **Errors.**
`RCH-2336` a `rows` field that cannot stand: no `fields`, a field inside of a type it does not take, `min` or `max` outside their bounds, a
`key` that is not one of its fields, the field in a table's or grid's form, a row rule that reads outside the row and the screen.

#### 2.21.8 A server check while typing: `check:` [since 1.13]

```yaml
- { id: username, label: User name, type: text, required: true,
    check: { action: users.name-free, with: { username: "username" }, every: 500 } }
```

A field takes `check: { action, with?, every? }`: `action` a contract of mode `compute` whose `output` is `{as: record, fields: {ok:
boolean, message?: text}}`; `with` its inputs as expressions over the form's fields and the screen (default: the contract's one required
input given the field's value); `every` the least milliseconds between two checks while the reader types (300..5,000, default 500). The
painter shows the message at the field and holds the send while a check is open or not `ok`. **The server checks again** at the send,
always: a check spares the reader a round trip, it decides nothing.

**Compile result.** `FormField.check {action, with?, every}`, `with` as expression texts (2.21.13). **Errors.** `RCH-2337` a `check:` that
cannot stand: a contract that is not `compute` or whose output is not that record, an input it does not declare or a required one not given,
`every` outside its bounds, `check:` on a `password`, `file`, `rows` or `hidden` field. `RCH-2331` a job contract named by `check:`;
`RCH-2332` a `with` that reads a password.

#### 2.21.9 Drag and drop: typed events, keys only [since 1.13]

Dragging is an input gesture on Core kinds the painter already draws; a drop raises a trigger whose list is ordinary effects. Nothing moves
until the server's data says so: the painter shows the item *pending* at its target, and a refused move goes back with the server's words.

| On | Key that offers it | Trigger | `event.` | Typical list |
|---|---|---|---|---|
| `board` (1.3) | (always) | `move` | `key`, `from`, `to` (stage values), `lane?`, `before?` | `host: tasks.move` then `refresh` |
| `table`, `grid`, `ladder` | `reorder: true` | `reorder` | `key`, `before?` (the key it lands before; absent: last) | `host:` a write contract |
| `tree` with `parent` | `reparent: true` | `move` | `key`, `parent`, `before?` | `host:` |
| `table`, `grid`, `ladder`, `tree`, `board`, `live` | `drag: { as: <type> }` | (on the target) `drop` | `type`, `key`, `at?` | `set` state, `host:` |

- **`drop`** is written on the target panel (any Core panel kind): `on: { drop: { accepts: [ <type>, … ], do: [effects] } }`, `accepts` 1
  to 8 types, a type matching `[a-z][a-z0-9-]{0,31}`. A drop carries a key and a type, never a row; `at` is the target panel's row key under
  the pointer, when it has one. A thing of a type the target does not accept cannot be dropped there.
- **The panel that offers a drag needs a row key** (`rowKey`, a `tree`'s `node`, or, for a `table` or `ladder`, the `key` of the `data:` entry its rows read; a panel's own `key` is a function key); `reparent` needs `parent` (not `path`); a `board` always
  offers `move`.
- **The lists** are started by the reader's gesture and take the full effect list (2.8 item 4, 2.18.3); `event.<field>` reads the fields of
  the table above, typed as the panel's key (text), and the stage values of a board.
- **Every drag has a keyboard and menu way** drawn by the painter ("Move to…"), so no page is mouse-only.
- **Elements.** The element kinds `el.tree`, `el.split`, `el.tabs` and `el.accordion` become offered kinds with Elements 5.3, with these
  trigger names and typed details (2.19.6), and their rows on the ladder (LEVEL-1.11 2.19.10: each has a Core equal and climbs beyond it); `el.board` stays not offered, since Core's `board` does the job.
- **Expected Elements event names.** The painter maps the triggers to the Elements 5.3 view events it expects to be named
  `elements-view:move`, `elements-view:reorder`, `elements-view:drop` and `elements-view:move-to` (the keyboard and menu "Move to…"); the
  widget library confirms these names when it ships them, and this list follows it.

**Compile result.** `PanelView.reorder`, `.reparent` (written when `true`), `PanelView.drag {as}`, `PanelView.drop {accepts}` and the lists as
`PanelView.on.move`, `.reorder`, `.drop` (2.21.13). **Errors.** `RCH-2338` a drag, drop, move or reorder that cannot stand: `reorder` on
another kind or not a boolean, `reparent` on another kind or on a `tree` without `parent`, `drag` or `reorder` on another kind or without a single-field row key (a `table` or `ladder` that drags or reorders writes each row's key as `Row.key`), a
type that does not match its pattern, `accepts` empty or above 8, a `drop` without `do`, a `move` or `reorder` trigger the panel does not
offer, an `event.<field>` the trigger does not carry.

#### 2.21.10 Links between applications [since 1.13]

```yaml
# in the application document
links: [ access-review@1 ]
# in a page
on: { row-click: [ { go: { app: access-review, page: person }, args: { user: "@.USER" } } ] }
```

The application document lists `links: [ <name>@<major>, … ]` (at most 8, none twice, not itself): the applications its pages may open. A
page marks itself `entry: true` in its application's `pages:` when other applications may open it: an application's other pages are not
addresses for outsiders. `go:` takes `{ app, page }` beside its `args:` and `target:` (2.18.3.1), and a page link takes `app:` beside `page:`.
The compile checks that `app` is one of the application's `links`; `checkApp` checks the target's page, its `entry` and its arguments when
the host's `AppResolver` has the target; the host decides at open (the target's `requires`). Application state does not cross: the target
opens with its own. A link to a page of the host stays a route link (2.11.8). How a host lists applications in its search or command line is the host's, not
the language's.

**Compile result.** `EffectView.app` on a `go`, `RouteRef.app` on a page link, `AppView.links`, `AppPage.entry` (2.21.13). **Errors.**
`RCH-2339` a link to another application that cannot stand: `links` of the wrong shape, more than 8, itself or twice; a `go` or page link
whose `app` is not in `links`, written without `page`, or naming the application itself; for `checkApp`, a target page that does not exist
or is not `entry`, an argument it does not declare, or one it requires not given (checked when the host has the target application and its page). `RCH-2141` `entry` that is not a boolean.

#### 2.21.11 Text catalogues: planned, not specified at this level

Other languages will be written with the reserved top-level key `messages:` (2.11.9 item 3): `messages: { <key>: <text> }` holding a
document's words in its own language, a file `<name>.messages.<locale>.yaml` beside the Sutra, application or library holding a
translation, `msg('<key>', {args})` and `plural` (1.4) reading it, the host choosing the locale, number and date formats following
`formats.yaml` per locale, and right-to-left drawing the painter's. **Level 1.13 specifies none of it**: `messages:` stays `RCH-2011`, and
`msg` and `locale` stay reserved (reserved.yaml). No name of this level is `messages`, `msg` or `locale`, so none blocks it.

#### 2.21.12 What level 1.13 leaves as it is [since 1.13]

- **The `code` profile.** L3 contract 1.0 stands: a code panel cannot start a job, upload, read a `job:` entry, hear a notice, send
  `records` or touch a secret. In a document of 1.13 a code panel's `actions` (2.20.3) naming a `job` or `upload` contract or a contract
  with a `secret`, `file` or `records` input, or with `once`, is `RCH-2186`; a `job:` entry in its `reads` is `RCH-2183`. A code panel's events only set
  state, refresh or fire (`RCH-2187`), and a page's `on:` takes no `host` (`RCH-2157`): none of them starts a job, an upload or a send.
  Widening is a later contract.
- **Not in 1.13:** page-sized report layouts; the reserved functions (`selection`, `what_if` and the rest stay reserved); optimistic
  drawing for generated applications; a stream construct (1.5's `live` is it); a "my drafts" construct (a fragment over the host's drafts
  table is enough).
- **Transport.** `job:` rows, notices and every other read travel the way the host's reads travel; this level adds no row path of its own.
  A bulk send and a `rows` value are request bodies (at most 500 records), not datasets.

#### 2.21.13 ViewModel contract 1.13 [since 1.13]

Appended to 1.12 by the same rules (optional, after the fields of its record, left out when unused; new definitions carry `x-since:
"1.13"`); `contract` is `"1.13"` only when a document uses one of them.

| Field | Where | What |
|---|---|---|
| `Dataset.job` | last (after `preview`) | `{action, scope, last}` (2.21.2) |
| `PanelView.kind` `progress`, `ProgressData` | | `{dataset, steps?, cancel, on?}` (2.21.2) |
| `FormField.upload` | after `accept` | `{action, multiple}` (2.21.4) |
| `FormField.rows` | last | `{fields: [FormField], min, max, key?}` (2.21.7) |
| `FormField.check` | last | `{action, with?: {input: expression text}, every}` (2.21.8) |
| `PanelView.form.bulk`, `.bulkMax`, `.bulkInput` | after `optimistic` | the contract's name; the input's `max`; the input's name, which a painter's bulk send uses (2.21.6) |
| `PanelView.reorder`, `.reparent`, `.drag`, `.drop` | last (after `scenario`) | `true`; `true`; `{as}`; `{accepts}` (2.21.9) |
| `PanelView.on` | last (after `drop`) | the panel's gesture lists `move`, `reorder`, `drop` (new on PanelView: row triggers stay on the marks); a `progress` panel's `done`, `failed`, `cancelled` are `ProgressData.on` |
| `EffectView.contract` | `host` | `mode` adds `job`; `changes: false` for a job that changes nothing (2.21.1); it never carries `once` (the painter never needs it, 2.21.3) |
| `EffectView.with` | `host` | a `records` value `{each, record, max}` (2.21.6) |
| `EffectView.textEvent` | `notify`, `copy` in a form's `submit` list | the words as written when they read the sent form (`event.<field>`, an upload's facts): rendered over the event when the list fires (2.21.4) |
| `Row.key` | last (after `actions`) | the row's key as text, on a `table` or `ladder` that offers `reorder` or `drag` or whose rows an `each:` sends (2.21.6, 2.21.9) |
| `EffectView.app` | `go` | the application a `go` opens (2.21.10) |
| `RouteRef.app` | last (after `page`) | the application of a page link (2.21.10) |
| `ViewModel.on.notice` | | `[{kind, do: [EffectView]}]` (2.21.5) |
| `AppView.notices`, `AppView.links`, `AppPage.entry` | `compileApp` | 2.21.5, 2.21.10 |

**Older painters.** A build for a painter of contract 1.12 or below **refuses** (`RCH-5004`) a view that carries a `job` dataset, a
`progress` panel, a field with `upload`, `rows` or `check`, a `form.bulk`, a drag construct, a `notice` trigger, a `host` effect with
`mode: job` or an `each`, or a `go` or page link with `app`: an action, a file door or a move the reader cannot see is not cut silently. It
cuts `AppView.notices`, `AppView.links` and `AppPage.entry`. A view of a page that uses none of these is the view of 1.12.

#### 2.21.14 The language card [since 1.13]

The tools' `get_language` card lists the constructs of this level for a person only where the host would offer them: jobs when a job
contract is offered to them, upload when an upload contract is, notices when the host publishes a kind they may hear, bulk and `rows` when a
write contract with a `records` input is, and the rest (`check:`, drag, links, secrets) always at 1.13. It states the limits: the site's bulk
limit for generated applications (2.21.15), 500 records, 200 rows, 16 notice kinds, 8 links, `every` 300..5,000, `last` 1..50. A construct
that is not offered is absent from the card, never shown as "off".

#### 2.21.15 Generated Sutras: the refusals [since 1.13]

A generated page of an application meets every rule of this level, and the host's own check adds (to 2.12.1, 2.19.10, 2.20.9):

| Code | Refusal | Why | At |
|---|---|---|---|
| `RGK-250` | a `file` field (and, with Elements 5.3, an element's file drop) without an upload contract, or an upload contract the application's `actions:` does not list | no unnamed upload door | the field |
| `RGK-251` | a `drop`, `move` or `reorder` list that ends in neither a `host:` nor a state write | a drag that does nothing misleads | the trigger |
| `RGK-252` | a `form.bulk` or an `each:` whose contract's `records` input allows more records than the site's limit for generated applications (`drishti.genui.bulk.max-records` in Drishti, default 200) | a person can read what they confirm | the `bulk` or `each` |
| `RGK-253` | a `job:` entry with `scope: all` in an application whose `requires` does not include the contract's `watch` | no page that is empty for most readers | the entry's `scope` |
| `RGK-254` | `links:` naming an application the author cannot open | no blind links | the entry of `links` |

A notice trigger that opens another page needs no code of its own: `go` in a page's `on:` is already `RCH-2157`. `RGK-203` (an action not
offered to the author), the site's limits (`RGK-202`) and the ladder (`RGK-210`..`214`) hold as they are; `optimistic` stays refused on the
generated path. A generated application still names only actions and reads offered to its author, and is seen only by its author until a
person approves it. The cases are in `spec/1/genui/generated-apps-1-13-cases.json`.

#### 2.21.16 The machine forms [since 1.13]

| File | Normative for |
|---|---|
| [action-contract.schema.json](action-contract.schema.json) | the contract fields and notice kinds of 2.21.1 (one file for every level; the narrowing of 2.21.1 says what a lower level reads) |
| [app.schema.json](app.schema.json) | `notices`, `links` and a page's `entry` (2.21.5, 2.21.10) |
| `sutra-1.13.schema.json` (now merged into the generated schema) | the Sutra constructs of 2.21.2–2.21.10 |
| `viewmodel-1.13.schema.json` (now merged into the generated schema) | contract 1.13's additions (2.21.13) |

The last two were transitional, as for 1.11 and 1.12: the compiler build of this level wrote them into the generated `sutra.schema.json`,
`rachana.lang.json` and `viewmodel.schema.json` and deleted them.

**Rachana-EL.** Level 1.13 adds **no token and no syntax**: [rachana-el.ebnf](rachana-el.ebnf) is unchanged. The names an expression reads
are paths over names, recognised by the checker only in their scope (4.3); written in the grammar's notation, for reading only:

```ebnf
(* Part F (level 1.13, informative): names an expression reads in their scope; parsed as Part B's name paths.        *)
upload-fact = identifier, ".", ( "name" | "bytes" | "mediaType" | "checks" ) ;   (* a file field with upload: (2.21.4)  *)
event-ref   = "event", ".", identifier ;     (* a notice entry (2.21.5); a move, reorder or drop list (2.21.9)           *)
(* "@" in a progress panel's on: lists is the run (2.21.2); in an each: record, the selected row (2.21.6).                 *)
```

The context table of 4.3 gains these readings: `event.<field>` in a notice entry (the notice's fields, `title`, `at`) and in a `move`,
`reorder` or `drop` list (the fields of 2.21.9); `@` the run in a `progress` panel's lists; `<field>.name` and the other facts for a file
field with `upload:`.

#### 2.21.17 Why no earlier document changes meaning (the reading proof) [since 1.13]

7.2 rule 2 asks that every valid document of level 1.0 to 1.12 keep its compile result byte for byte. Each addition, read against what an
earlier document can hold:

| Addition | What an earlier document holds there | Why its meaning cannot change |
|---|---|---|
| the data source `job:` | refused (`RCH-2073`, an entry with no source it knows; `RCH-2011`) | new key; below 1.13 `RCH-2008` |
| the panel kind `progress` | refused (`RCH-2021`) | new kind; below 1.13 `RCH-2008`; the `expected` lists of `RCH-2021` at lower levels are unchanged |
| the triggers `done`, `failed`, `cancelled`, `move`, `reorder`, `drop` on a panel | refused (`RCH-2023`: a trigger the kind does not fire) | new triggers, read only in a document of 1.13 |
| `upload`, `multiple` on a `file` field; `check` on a field | refused (`RCH-2058`) | a field without them is read as before |
| a `file` field without `upload:` in a page of an application | valid at 1.10–1.12 (1.4's host-kept file) | refused only in a document that declares 1.13 (2.1 rule 4) |
| a `password` value sent to an input that is not `secret`, in a page of an application | valid at 1.10–1.12 (1.4's hand-off) | refused only at 1.13, where `secret` inputs exist; a lower level reads secret inputs as `text` (2.21.1) |
| the field type `rows` | refused (`RCH-2058`, a type word it does not know) | new type |
| `form.bulk` | refused (`RCH-2058` in `form:`) | new key |
| `reorder`, `reparent`, `drag` on a panel | refused (`RCH-2023`) | new keys |
| `{ each, record }` as a `with:` value | a mapping there is refused (a `with:` value is an expression) | new shape, only at 1.13 and only for a `records` input |
| `notices`, `links` in an application document; `entry` on a page | refused (`RCH-2011`, an unknown key; `RCH-2141`, a key a page entry does not take) | new keys |
| `notice` in a page's `on:` | an event named `notice` that a 1.10–1.12 application declares | **a clash**, settled by level: at 1.13 an application may not declare an event named `notice` (`RCH-2145`, as for `enter`); a 1.10–1.12 application that does keeps its meaning at its level |
| `go: {app, page}`; `app:` on a page link | `go:` takes a page id (text): a mapping is `RCH-2144`; a link with `app` is `RCH-2136` | new, unambiguous names: below 1.13 `RCH-2008` at the `app` key |
| contract modes `job`, `upload`; input types `secret`, `file`, `records`; notice kinds | not in a contract a lower level reads | a lower-level compile reads the narrowed contracts (2.21.1) |
| `<field>.name` and the other upload facts | a path over a field's value | read so only for a `file` field with `upload:`, a key no earlier field has |
| `RCH-2155` for the constructs of this level outside a page of an application | `RCH-2155`'s meaning: an application construct outside a page of an application | the meaning is the same; the constructs are new |
| `RCH-2186` and `RCH-2183` for a code panel naming 1.13 contracts or a `job:` entry | contracts and entries no 1.12 document has | refused only where they exist (2.21.12) |
| codes `RCH-2330`..`2379` | unused (6.2) | new codes; no code changes meaning |

**What raising the level costs.** Three texts valid at 1.12 are refused once their header says 1.13: a `file` field without `upload:` in a
page of an application (2.21.4), a password sent to an input that is not `secret` (2.21.3), and an event named `notice` (2.21.5). No
document of 1.0 to 1.12 is refused at its own level, so 7.2 rule 2 holds; 7.2 rule 4 (raising the header changes nothing) is not met for
these three, and each refusal's message names the repair (name the upload contract; send the password to the `secret` input; rename the
event).

**Against reserved.yaml.** Level 1.13 defines no token and no function: nothing leaves `tokens` or `names`, `defined` gains nothing. The
words it adds are YAML keys, kind and trigger names (`job`, `scope`, `last`, `progress`, `steps`, `cancel`, `done`, `failed`, `cancelled`,
`upload`, `multiple`, `notices`, `notice`, `bulk`, `each`, `record`, `rows`, `check`, `every`, `reorder`, `reparent`, `drag`, `drop`,
`accepts`, `move`, `links`, `entry`) and scoped readings (`event.<field>` in the new lists, the upload facts): none is a reserved token, and
none is a reserved function called as a function. `selection`, `msg`, `locale`, `what_if`, `grid`, `changed`, `previous` stay reserved;
`messages` stays a reserved top-level key.

**Against the profiles.** The `analytic` profile's names keep their meaning; the `code` profile is narrowed only for the contracts and
entries this level brings (2.21.12); the `elements` profile is unchanged (an element's file drop takes an upload contract with Elements 5.3,
open question 11).

#### 2.21.18 Codes of level 1.13 [since 1.13]

The range `RCH-2330`..`2379` is the complete-applications family (6.2 gains the row): `2330`..`2339` are defined, `2340`..`2379` reserved.
Each code has one meaning.

| Code | Meaning |
|---|---|
| `RCH-2330` | a `job:` entry or a `progress` panel that cannot stand (2.21.2) |
| `RCH-2331` | a job named where the contract is not one, or a job contract named by `form.action`, `flow.action`, `form.bulk`, `what-if` or `check:` (2.21.2) |
| `RCH-2332` | a secret that travels where it may not: a `secret` input fed from anything but a password field of the sending form or flow, a password sent to anything but a `secret` input in a page of an application, a flow's password before its last step (2.21.3) |
| `RCH-2333` | an `upload:` that cannot stand; a `file` input fed by anything but a file field with an upload it accepts; a `file` field without `upload:` in a page of an application (2.21.4) |
| `RCH-2334` | a notice kind not published or not listed; a notice entry that cannot stand (2.21.5) |
| `RCH-2335` | `form.bulk` or `each:` that cannot stand (2.21.6) |
| `RCH-2336` | a `rows` field that cannot stand (2.21.7) |
| `RCH-2337` | a field `check:` that cannot stand (2.21.8) |
| `RCH-2338` | a drag, drop, move or reorder that cannot stand (2.21.9) |
| `RCH-2339` | a link to another application that cannot stand (2.21.10) |

**One node, one code** (2.18.13). A construct refused as a whole is not checked further inside. `RCH-2154` keeps "a contract named where it
is not offered, or with inputs that do not fit"; this level's codes say what is wrong with a contract that is offered. Every other code named
here keeps its meaning (`RCH-2008`, `2011`, `2012`, `2021`, `2023`, `2058`, `2073`, `2136`, `2141`, `2144`, `2145`, `2155`, `2157`,
`2183`, `2186`, `5001`, `5003`, `5004`). `RCH-2186` covers, from this level, a code panel naming a contract with a `secret`, `file` or
`records` input, a `job` or `upload` contract, or a `once` contract (2.21.12).

#### 2.21.19 Conformance [since 1.13]

The cases are in `conformance/1/`, each file `since: "1.13"` and `profile: core` (the `code` cases `[core, code]`), run on every runtime of
1.13 and reported `unsupported` by a runtime of a lower level. A case gives the application and its contracts as the 1.10 cases do (`files`:
`<name>.app.yaml`, `actions.yaml`, the latter with the notice kinds of 2.21.1). Every `RCH-233x` is pinned at least twice.

| Suite | What it pins |
|---|---|
| `problem/level-1-13-jobs` | `job:`, `progress`, starting a job, the places a job is not (2.21.2) |
| `problem/level-1-13-secrets` | the secret rule both ways, the flow's last step, and the hostile routes: state, a `let`, a template, `go` arguments, a fragment parameter and a fragment argument, an event payload, a literal, a `check:`, a code panel (2.21.3, 2.21.12) |
| `problem/level-1-13-uploads` | `upload:`, `multiple`, `accept`, the handle's way to a `file` input, a handle typed by hand (2.21.4) |
| `problem/level-1-13-notices` | the notice entries of a page (2.21.5) |
| `problem/level-1-13-bulk` | `form.bulk`, `each:`, 501 records (2.21.6) |
| `problem/level-1-13-rows` | the field type `rows` (2.21.7) |
| `problem/level-1-13-checks` | `check:` (2.21.8) |
| `problem/level-1-13-drag` | the drag constructs and their events (2.21.9) |
| `problem/level-1-13-links` | `go: {app, page}` and a page link's `app` (2.21.10) |
| `problem/level-1-13-levels` | each construct below 1.13 (`RCH-2008`); the 1.12 twins that stay as they are (a file field without `upload:`, a password hand-off, a contract read narrowed, `bulk: true`, a declared event `notice`, and outside an application at 1.13) |
| `app/level-1-13` | `notices`, `links`, `entry`, an event named `notice` at 1.13 and at 1.12 (2.21.5, 2.21.10) |
| `sutra/level-1-13/views` | the view of each construct (contract 1.13) |
| `fire/level-1-13` | the wiring: a run ending, an upload reply in the form, a gathered bulk send, a selection sent with `each:` and one above `max`, a move and a reorder handed to the host, a drop, a notice heard, 501 records refused |

The generated-path refusals (`RGK-250`..`254`) are in `spec/1/genui/generated-apps-1-13-cases.json`. The cases of 1.10 to 1.12 and
`FROZEN.sha384` stay byte for byte. Each case is `verified: false` until the compiler build of this level records it (RUNNER 6) and a person
reviews it. The painter's own rules (a run's list fires once, a refused move goes back, a pending item, the keyboard way, a secret never in
the store, file bytes host-side only) are proved in a real browser by the painter build, not by these cases.

**Before the release is cut.** The compiler bundles were proved at level 1.13 on the JVM, Node and Python on V8 (every case the same). The
full bundle check, `python3 tools/js/build_js.py` (or `--check-only` on built bundles), which runs both bundles at **every** language level,
is run once at the cut, before the tag, and must be green.

#### 2.21.20 Open questions for the gate review

Each with the recommendation this text follows today.

1. **Code range.** The design proposed `RCH-2240`..`2259`; the range allocated to this level is `RCH-2330`..`2379`. *Recommendation:* use
   the allocation (2.21.18); the design's ten codes map in order (`2240` → `2330`, …, `2249` → `2339`).
2. **A form's sent values are `event.<field>`.** The design wrote `event.values.<field>`; since 1.2 a form's `on: submit` reads its sent
   values as `event.<field>` (2.8 item 5). *Recommendation:* keep the form's grammar (2.21.3).
3. **A form rule over line items** is written with Core's list functions, `sum(lines, 'amount')`; the design's `sum(lines.amount)` is not
   Rachana-EL. *Recommendation:* as written in 2.21.7.
4. **`reparent` on the `tree` kind.** Core has no tree-shaped `table` or `grid`; the tree with `parent` is the kind that holds parents.
   *Recommendation:* as written in 2.21.9.
5. **Notice kinds served with the contracts** (one resolver, one fixture file). *Recommendation:* keep; a host that serves notices from
   elsewhere still hands them to the compile in this shape.
6. **Narrowing also leaves out contracts with `file` or `records` inputs** below 1.13 (the design named only `job`, `upload` and `secret`):
   no lower-level page can feed them, so offering them would only invite a broken send. *Recommendation:* as written in 2.21.1.
7. **A password goes only to a `secret` input** (kept; the sinks are written in full in 2.21.3) in a page of an application at 1.13 (the design said the forward direction only); without
   the reverse a password could reach an audited text input. *Recommendation:* as written in 2.21.3.
8. **The generated-path row "a notice trigger that opens another page"** is the language's own `RCH-2157`; no `RGK-` code is spent on it
   (kept; a generated-path case shows it).
9. **1.3's `bulk: true` and `each:`.** Two constructs send selected rows: `bulk: true` sends keys to a host action, `each:` sends typed
   records to a contract. *Recommendation:* keep both meanings, never on one action (`RCH-2335`); a later level may retire `bulk: true` for
   pages of applications when every host action is a contract.
10. **`form.bulk` records are `{key, values, version?}`**, so the contract's `of` declares `key` and `values`. *Recommendation:* as written.
11. **An element's file drop** (`el.file-drop`, Elements 5.3) takes an upload contract, but 1.11 never lets a Sutra write an `x-host` place
    (2.19.3). *Recommendation:* Elements 5.3 marks the option with a class of its own whose value is a contract name (never an address),
    checked as `upload:` (`RCH-2333`); specified with that Elements release, not here.
12. **The `core/inbox` fragment** is named here and shipped with the painter build of this level (kept; it raises an event and the page
   calls the mark-read contract, 2.21.5).
13. **The language card's code** lives with the kit's tools; this text says what the card holds (2.21.14) and the kit build wires it.
14. **A contract's `requires`** stays one permission in the shape a compile sees (2.18.9), whatever list a host's manifest holds.

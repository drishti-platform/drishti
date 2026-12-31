<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# Rachana framed streaming

**Normative** for a host that writes a screen while the reader watches it: an agent that sends a screen panel by panel, a tool pack, a
GenUI host. It is a **host rule**: there is **no change to the language** (no key, no level) and no change to what a Sutra means. Every
convention, number and code of [SPEC.md](SPEC.md) holds here. Conformance is the `stream` kind (FORMAT 5.16, `conformance/1/stream/`),
run by the JVM, Node and Python runtimes alike.

## 1. The rule

A stream is a sequence of **frames**, each a **complete YAML document**. **Nothing is ever read half written.** Every state a reader sees is
the view of a complete, checked Sutra: the head plus the panels that have arrived. There is no parser of partial YAML, so the rule works in
every host: also in one that never sees a model's text, only its whole tool calls.

## 2. The frames

| Frame | Told by | Content |
|---|---|---|
| head | has `sutra:` (or `rachana:`) | a whole Sutra **without `panels:`**: `rachana`, `sutra`, `version`, `title`, `data`, `args`, `state`, `let`, `functions`, `libraries`, `controls`, `strip`, `layout`, `refresh` |
| plan (optional, at most one, right after the head) | has only `plan:` | `plan: [{id, title?, kind?}]`: the panels that are coming, in order. It carries no sizes: each place gets the default height of its kind |
| panel | has `kind:` (or `use:`) | one panel mapping, exactly as it would stand under `panels:`; named by its `id`, a `use:` by its `as:` (else by the reference it uses) |
| end | the carrier's end | nothing |

A head that has `panels:` is not a head (`RCH-5045`). A frame that is none of the four shapes is `RCH-5045`; so is a document that is not
YAML that reads.

**Order.** The head is first and there is one. A plan comes right after it, before any panel. Panels follow. The end is last, and nothing
follows it. A panel before the head, a second head, a late plan, and anything after the end are `RCH-5041`; a refused frame changes nothing.
Text after the end (more than blank lines and comments) is said once and never read; a finished stream (`done` or `failed`) keeps its state.

**The head is frozen.** When its frame is complete (the call arrived, or the next `---` was read) **and** it passes the ordinary check as a
Sutra with no panels (level, libraries, every data entry, every expression, and the host's own rules: the generated-Sutra rules of the
GenUI kit, `RGK-101` to `RGK-135`, are the host's compiler's), the head is **frozen**: no later frame adds data, state or controls. The host
binds its data and paints the head. A head that fails the check ends the stream (`RCH-5040`, then `error` and `done`): there is nothing to add
panels to.

**The host's own rules apply at every frame**, never only at the end: to the head, to each panel with the head (and the panels drawn), and to
the assembled Sutra before the end. A host adds them inside the compiler it gives the assembler, or, when they run beside it (the GenUI kit
runs them in Python beside the bundle), passes their problems with the call (`panel(frame, hostProblems)`, `end(hostProblems)`): an error
among them refuses the frame exactly as the check would (its problems with its `place`, counted in the attempts) before it is compiled, and no
op of it is sent. An end they refuse ends the stream as a Sutra that does not compile whole (`RCH-5046`, `error`, `done`).

**A panel** is complete when its frame is complete and it compiles against the frozen head and the panels drawn, with an id that is new, or
that is one already drawn (it **replaces** it, keeping its place). No partial panel is ever drawn. No op takes a panel away, so a frame sent
again brings the panels it drew (a `use:` sent again that brings other panel ids is `RCH-5045`: send new panels under a new `as:`). A
fragment used twice is named by `as:`, as the check asks.

## 3. The two carriers

Both carriers bring the **same frames** to the same assembler and give the **same ops**; conformance pins it.

**Tool calls** (the main way; an MCP tool pack, the sajha kit): `begin_ui {head, plan?}`, `add_panel {panel}`, `end_ui {}`. Each call is
checked and answers with its problems, so the agent mends one panel and sends it again.

**Documents** (a host that owns the model's text): the same documents separated by a line that is exactly `---`, ended by `...` or the end of
the text. In YAML such a line at column 0 always ends a document, also inside a block scalar, so the split needs no parser. The host buffers
until the next marker and hands the finished document on; a document is read when the line after it has arrived, never before. The problems
it finds are kept by the host for its own retry.

## 4. What the painter is sent

An answer carries `ops`, in order. The five **stream ops** are those of Drishti Elements (`STREAM_OPS`); `paint` is a **host action**, not a patch.

| Moment | Op |
|---|---|
| the head is frozen | `{op: paint, viewModel}`: the host paints the head's ViewModel, with no panels |
| a plan | `{op: skeleton, panels: [{id, title?, height}]}` |
| a panel is drawn | `{op: panel-add, panel, datasets?}`: `datasets` are the `{name: Dataset}` the panel reads (its own, named by its id, included) that the painter has not been given |
| a panel is sent again, or changed by the end | `{op: panel-replace, panel, datasets?}` |
| a panel refused for the last time, or held to the end | `{op: error, message, place: <panel id>}`; the stream goes on |
| the head is refused, a limit, a time-out | `{op: error, message}` then `{op: done}` |
| the end | `{op: done}` |

A panel in an op is the panel of the view of the Sutra so far (`PanelView`, the contract's). One frame is one op, except a `use:` frame that
brings several panels, which is one op for each. A reader gets one calm sentence in the place of a panel that failed, never a code; the
problems go to the agent.

**A dataset is given once.** The painter keeps the rows of a dataset name it already has (Elements: "a name the view has keeps its rows"),
and Core gives a name to the first panel that reads it, so the painter's side wins: a name is sent with the first panel that reads it and
never again. A panel sent again that reads its dataset differently (another column) is drawn over the rows first given; the end says so
(below). **`paint` never clears the host's panels:** the second `paint` at the end carries `panels: []` and repaints only the head's own
members (title, strip, `layout` places, the phone order); the panels drawn stay.

## 5. Holding, the end, and the law

**Held.** A panel that names a panel which has not arrived (`waits:`, `@panel` reads, a layout or a phone order that names it) is **held**: its
place stays reserved and nothing is drawn. It is tried again each time a panel is taken, and drawn when the panel it waited for has arrived.
A panel held at the end is not drawn: its place says so (`error`, `RCH-5044`, naming the panel it waited for).

**The end.** The assembled Sutra, the head with `panels:` the panels in the order of arrival (a panel sent again keeps its place), is
compiled **whole once**. That view is the truth: a panel whose whole view differs from the one drawn is sent again (`panel-replace`), and the
head's own members that depend on the panels (the `layout` places, the phone order) are painted again when they differ (`paint`), then
`done`. If the assembled Sutra does not compile whole, the problems are said (`RCH-5046`, an error) and the stream ends with `error` and `done`.

**The law, pinned by conformance: the view after `done` equals the view of the assembled Sutra compiled whole** (its `contract` stamp apart: a
head with no panels speaks the smallest contract it needs). The step of the end says whether it already did (`matched`: the streamed view,
before anything was sent again, equals the whole) and which panels were sent again (`replaced`); when it did not, a warning `RCH-5046` says so.
One case escapes the law, and the warning names it: a dataset the whole has differently from the rows the painter was first given (a panel
sent again with other columns); the end's `viewModel` is then the whole for the host to paint again (the GenUI kit settles the board with it).
The assembled text is the ephemeral Sutra a person can save.

**The text assembled.** Each frame's values are written as JSON on one line, which YAML reads, one `panels:` item per panel; `rachana:` stays
as written (`1.10` is ten, so it is sent as text, `"1.10"`, in a tool call).

## 6. Errors

The agent gets the ordinary problems (`RCH-…`, `RGK-…`, with `expected` and the fix) as the answer to its call, each with the `place` of the
panel it belongs to. These codes are the stream's own:

| Code | Meaning |
|---|---|
| `RCH-5040` | the head was refused by the ordinary check: the stream ends |
| `RCH-5041` | a frame out of order |
| `RCH-5042` | a limit passed: panels, characters, or a panel sent again too often |
| `RCH-5043` | time-out: quiet for too long, the stream took too long, or the agent is gone |
| `RCH-5044` | a panel held to the end: the panel it waited for never arrived |
| `RCH-5045` | a frame that is none of the four shapes, a head with panels, a plan that is not a plan, YAML that does not read, or a frame sent again that brings other panels than it drew |
| `RCH-5046` | the end: the assembled Sutra does not compile whole (error), or compiled to a view that differs from the streamed one (warning) |

A failed stream never leaves a half view: what was drawn stays, the rest is said, and `done` always comes.

## 7. Limits

Rachana's limits are about the text and the session and are always inside the painter's, so a stream Rachana accepts is never refused by the
painter. A host may lower them, never raise them past the painter's.

| Limit | Rachana (default) | Painter (fixed) |
|---|---|---|
| panels per stream (each panel drawn, all those a `use:` brings counted; and places in a plan) | 60 | 200 |
| datasets one panel reads (one `panel-add` or `panel-replace`) | 20, refused over it (`RCH-5042`) | 20 |
| ops per frame | 1 per panel | 500 |
| a place's height | the default of its kind | 4,000 px |
| error words | cut to 500 characters | 500 |
| plan title | cut to 200 characters | 200 |
| head / one panel / the whole Sutra | 32,768 / 16,384 / 65,536 characters | none |
| a panel refused and sent again | 3 times | none |
| quiet time / whole stream | 30 s / 5 min | none |
| streams per board | one at a time (the host's) | none |

Going over the panels or the whole size, or the time, ends the stream (`error`, `done`). A panel over its own size, or refused for the
third time, is refused for good (its place says so) and the stream goes on. A host's limits only lower Rachana's: a word above Rachana's
(`maxPanels: 500`) keeps Rachana's, so the painter's are never passed. Core holds the numbers once (`StreamLimits`: `DEFAULTS` and the
painter's `PAINTER_*`).

## 8. The library API

One assembler is one stream, used by one caller at a time. It holds no clock and no thread: every call is **given the time** in milliseconds
(`at`), and the host calls `tick` while it waits. It checks through the compiler it is given, so what it accepts is exactly what that compile
accepts: Core's, or a host's that adds its own rules.

| Meaning | Java (`com.ash.drishtiplatform.rachana.stream`) | JavaScript (`StreamAssembler`) | Python (`drishti_rachana.stream.StreamAssembler`) |
|---|---|---|---|
| the tool `begin_ui` | `begin(head, plan, nowMs)` | `begin(head, plan?)` | `begin(head, plan=None)` |
| the tool `add_panel` | `panel(panel, nowMs)`; `panel(panel, hostProblems, nowMs)` | `panel(panel, host?)` | `panel(panel, host=None)` |
| the tool `end_ui` | `end(nowMs)`; `end(hostProblems, nowMs)` | `end(host?)` | `end(host=None)` |
| a plan on its own | `plan(places, nowMs)` | `plan(places)` | `plan(places)` |
| time passes | `tick(nowMs)` | `tick()` | `tick()` |
| the document carrier | `feed(text, nowMs)`, `finish(nowMs)` | `feed(text)`, `finish()` | `feed(text)`, `finish()` |
| the view the painter holds | `streamedView()` | `view()` → `streamed` | `streamed_view()` |
| the whole compile after the end; the assembled Sutra | `view()`; `assembled()` | `view()` → `viewModel`, `assembled` | `view()`, `assembled()` |
| the end-of-stream equality | `StreamAssembler.sameView(a, b)` | `sameView(a, b)` | `same_view(a, b)` |
| a frame read as the assembler reads one | `StreamAssembler.readFrame(text)` | | |
| free a stream; the streams not freed | | `close()`; `rachana.stream('count', '{}')` | `close()`; `open_streams(engine)` |

Every call answers a **step**: `{accepted, state, ops, problems, held?, matched?, replaced?, assembled?, viewModel?}`: `ops` for the painter,
`problems` for the agent, `state` one of `new`, `open`, `done`, `failed`. `StreamLimits` (Java) and `limits` (open) carry the limits.
`StreamCompilers.of(rachana, today, screen)` is Core's compile; a host passes its own `Compiler` to add its rules or its data.

**The tool pack.** A tool pack serves `begin_ui`, `add_panel` and `end_ui` by calling `begin`, `panel` and `end`, returning the step's
`problems` to the agent, sending the step's `ops` to the painter's stream, and calling `tick` from its timer. The GenUI agent guide says how an
agent streams.

## 9. Conformance

`conformance/1/stream/framed-streaming.yaml`: good streams in both carriers (same ops), a bad frame mended, a panel given up, a head refused,
frames out of order, a frame of no shape, the panel and size limits, the quiet time and the whole time, a held panel (drawn, and said at the
end), the end that sends again what the whole compile says differently (a layout), a panel sent again over its first rows, a refused plan,
text after the end, and the host's own rules refusing a panel and the end.

**The generated split run** proves the law over the whole suite: the runner cuts **every `sutra` case** into frames (the head, then one frame
per panel) and streams it seven ways: tool calls without and with a plan, and the document carrier fed whole, a line at a time, and in pieces of
1, 7 and 64 characters. Each way must end `done` with the streamed view equal to the case's Sutra compiled whole, and the documents must give
the tool calls' ops (FORMAT 5.16, `split`). A case that cannot be streamed as it stands is counted, with its reason (its whole does not
compile, it has no panels, its head alone is refused, or two frames share a name). Each runtime answers the cases through the same code
(Java, compiled to the JavaScript bundles that the Node and Python runtimes run), so they agree to the byte.

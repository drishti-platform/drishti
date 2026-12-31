<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Building a screen as a GenUI agent: the catalogue, the loop and the limits

For an agent (or the person writing its prompt) that turns a request into a Rachana Sutra with the fragment libraries. The facts an agent
needs are generated, never typed here: [`fragment-catalogue.json`](fragment-catalogue.json) (kinds, keys, fragments, constraints,
examples) and the human pages [`fragments/<library>.md`](fragments). The kit's tools ([tools/sajha/docs/TOOLS.md](../tools/sajha/docs/TOOLS.md))
answer the same facts live, per caller; the catalogue file is what to put in a prompt, an MCP resource or an offline index.

## 1. What the catalogue holds

| Part | Holds | Use it to |
|---|---|---|
| `libraries` | name, version, categories, the vocabulary's terms | pick the library by domain |
| `fragments[]` | `summary`, `description`, `use_when`, `avoid_when`, `questions`, `data` (shape in words, sample row), `params` (type, required, default, `allowed`, `columns`), `slots`, `events`, `panel_kinds`, `sutra_example` (a whole working Sutra), `used_in`, `see_also`, `status`, `replaced_by` | choose a fragment, then write its `use:` |
| `kinds` and `sections` | every panel kind with its required and optional keys; every key with the level that brought it, type, allowed values, default | write a panel directly where no fragment fits |
| `constraints` | the rules a Sutra must meet | check your own output before the checker does |

## 2. Choosing: a panel kind or a fragment

1. **Look for a fragment first.** Match the request's words against `summary`, `questions` and `use_when`; match the data you were given
   (`describe_data`) against each candidate's `data` and its table `params[].columns`. Prefer a fragment whose required columns you can all map.
2. **Respect `avoid_when`.** It names the better fragment for the nearby case. Skip `status` other than `stable`; follow `replaced_by`.
3. **A whole page** (kind `recipe`): fill its `slots` with the fragments listed in `fills`, first one by default; a recipe takes no tables of its own.
4. **No fragment fits:** write a panel of a kind from `kinds`, using only keys listed for it in `sections`. Check the key's level against the Sutra's `rachana:` level.
5. Use `sutra_example.source` of the chosen fragment as the starting text: it compiles on synthetic data; change its `data:` and the column mapping.

## 3. The loop

`search_fragments` (text and your tables) -> `get_fragment` (the whole interface and a ready `use:`) -> write the Sutra -> `check_sutra`
(problems with `code`, `path`, `expected`) -> fix and check again -> `publish_ui` (needs a passing check; the token binds the exact text).
Fix the first problem first: later ones are often its consequence. `expected` lists valid names, nearest first: use it, do not guess.
Attempts per Sutra are counted; after the limit the answer says `stop` and the agent must stop and tell the person what failed.

## 4. Limits an agent must keep

The defaults are `Settings` in `tools/sajha/drishti_rachana_genui/settings.py` (a host may lower them): 64 KB of Sutra, 60 panels, 12 tables, 3
check attempts per Sutra, 200 inline rows. Rows come from the data tools, never typed by the agent; no `url:`, markup, script, `page:` or
overlay (`RGK-110` to `RGK-134`). Fragments compute no risk number and no price: every figure must arrive as data. The agent may only use
libraries the host allows and tables the caller may read. Never invent a fragment name, a parameter or a key: if it is not in the
catalogue it does not exist.

## 4a. Streaming a screen panel by panel

A screen can be drawn while the agent writes it: the reader sees the head and each panel as soon as it is whole, instead of waiting for the
last one. Streaming changes nothing in the Sutra and nothing in the loop above: the same fragments, the same checks, the same limits. The
rule ([spec/1/STREAMING.md](../spec/1/STREAMING.md)): **send whole documents, never half of one**. A stream is a head, a plan if you like, and
one document per panel.

| Step | Tool call (the main way) | What to send |
|---|---|---|
| 1 | `begin_ui {head, plan?}` | the head: a whole Sutra **without `panels:`** (`rachana`, `sutra`, `version`, `data`, `controls`, `strip`...). Send `rachana` as text (`"1.5"`). The plan is `[{id, title?, kind?}]`: the panels that are coming, in order, so the reader sees their places at once; it carries no sizes |
| 2 | `add_panel {panel}` | one panel exactly as it would stand under `panels:` (or one `use:` of a fragment; with `as:` when the fragment is used twice) |
| 3 | `end_ui {}` | nothing. The kit compiles the whole Sutra once and tells you whether what was drawn is what was meant |

Rules that keep a stream clean:

- **The head is frozen** once it passes the check: tables, state, controls and the title are decided in step 1. A panel cannot add a table or
  a control later. A head that fails the check ends the stream: mend it and begin again.
- **Each `add_panel` answers its own problems.** A refused panel changes nothing: read the first problem (it has `place`, `path` and
  `expected`), mend that panel and send it again with the same `id`. Three refusals of one panel and it is given up; the stream goes on without
  it, so say so to the person at the end.
- **A panel sent again replaces the one drawn**, in its place: use it to improve a panel, not to add a second. A `use:` sent again brings the
  same panels it drew (no panel is ever taken away); new panels go under a new `as:`. A replaced panel keeps the rows the reader was first
  given for its data; the end says so (`matched: false`) and the settled board shows the whole.
- **The host's rules come first.** Hand-written links, addresses, tables that were not offered and libraries that are not allowed are refused
  at the call that brings them (the head at `begin_ui`, a panel at `add_panel`), before anything is drawn.
- **Panel order does not matter for panels that read each other.** A panel that waits for or reads another (`waits:`, `@list.pick.id`) is held
  until that panel has arrived and is then drawn; one whose partner never arrives is said at the end (`RCH-5044`).
- **Keep to the limits** (60 panels, 16 KB a panel, 32 KB a head, 64 KB in all, 30 s between calls, 5 min in all). Over the panels, the size or
  the time, the stream ends with what was drawn kept; send nothing more.
- **End it.** `end_ui` is what makes the screen the reader's: until then it is a draft. The answer says `matched` (nothing had to be sent
  again) or lists the panels the final compile sent again; both are fine, a failed end is not (`RCH-5046`: the panels do not make one Sutra).
  Nothing is read after the end: text that follows it is said once (`RCH-5041`) and the stream stays ended.

A host that owns the model's text (no tool calls) takes the same frames as YAML documents separated by `---` and ended by `...`: the agent writes
the head, `---`, the optional `plan:`, `---`, then each panel with a `---` between them. Nothing is read until the next `---` has arrived, so
a half-written panel is never drawn. Tool calls and documents give the same screen.

## 5. Hand-over to the kit and the tool pack

The kit builds its catalogue in memory from the libraries (`drishti_rachana_genui/catalogue.py`, `RACHANA_LIBS`), so the tools and
`fragment-catalogue.json` are generated from the same fragment files and cannot disagree. A host that cannot run the tools (an MCP client
that only reads resources, a prompt builder) reads the JSON file from a checkout or from the published docs; Drishti's Rachana tool pack
(the sajhamcpserver plugin) serves the same document as its catalogue resource and calls the live tools for the caller's data.
Regenerate with `python3 tools/docs/fragment_catalogue.py --write`; `python3 tools/docs/fragment_catalogue.py` (no flag) fails when a file is stale and runs in the tests.

**Streaming in the hand-over.** The tool pack serves `begin_ui`, `add_panel` and `end_ui` over the library API of framed streaming
(`com.ash.drishtiplatform.rachana.stream.StreamAssembler` in Java; `StreamAssembler` of `drishti-rachana` in JavaScript; `drishti_rachana.stream.StreamAssembler`
in Python): `begin(head, plan)`, `panel(panel)`, `end()` and `tick()`. Each answer is a step: its `problems` go back to the agent, its `ops` to
the painter's stream, and the pack calls `tick()` from its timer so that a quiet agent ends the stream (spec/1/STREAMING.md 8).

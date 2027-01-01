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
# GenUI guide: ask in words, get a screen built from reviewed parts

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments). The calls below are `curl` against
> the server: `B` is the server's API root (`https://<server>/api/v1`) and `TOKEN` a personal API token (see [section 8](#8-outside-agents-with-a-fixed-token)).

**GenUI** lets a person (or an agent outside Drishti) describe a screen in words and receive a real Drishti view. A model composes one
[Sutra](RACHANA_REFERENCE.md) from fragments that were written and reviewed by people, Drishti checks it as the reader, and the page is drawn by
the ordinary pipeline. This guide is the one home of GenUI on Drishti: how to turn it on, how to use it, what it refuses and why, and how to run
it. The routes are in [API_REFERENCE.md section 41](API_REFERENCE.md#41-genui-for-outside-agents-apiv1genui); the outside-agent kit (the
Rachana plugin for sajhamcpserver, its two backends) is in the
[Rachana GenUI guide](https://github.com/drishti-platform/drishti-rachana/blob/v1.12.0/tools/sajha/docs/GENUI_GUIDE.md) (section 5a, the Drishti backend).

## Contents

1. [What GenUI is, and what it is not](#1-what-genui-is-and-what-it-is-not)
2. [Turning it on](#2-turning-it-on)
3. [Connecting a model](#3-connecting-a-model)
4. [Ask, step by step](#4-ask-step-by-step)
5. [Boards: ephemeral, kept, saved](#5-boards-ephemeral-kept-saved)
6. [Rights, masks, and what is refused and why](#6-rights-masks-and-what-is-refused-and-why)
7. [When Ask answers something other than a board](#7-when-ask-answers-something-other-than-a-board)
8. [Outside agents with a fixed token](#8-outside-agents-with-a-fixed-token)
9. [Administration: audit, limits, cost cap, the card](#9-administration-audit-limits-cost-cap-the-card)
10. [Links, and what a generated screen may contain](#10-links-and-what-a-generated-screen-may-contain)
11. [Troubleshooting](#11-troubleshooting)
12. [Actions: the changes a screen may ask for](#12-actions-the-changes-a-screen-may-ask-for)
13. [Applications: a folder of pages, versions, review](#13-applications-a-folder-of-pages-versions-review)
14. [Promotion: an application in a module](#14-promotion-an-application-in-a-module)
15. [Drive and test: synthetic rows, dry runs only](#15-drive-and-test-synthetic-rows-dry-runs-only)
16. [The agent's tools on Drishti: the card, Elements kinds, streaming](#16-the-agents-tools-on-drishti-the-card-elements-kinds-streaming)

## 1. What GenUI is, and what it is not

- **The model handles names only.** It sees fragment names and descriptions, table and column names and types, and the compiler's verdicts.
  It never sees a row. Rows go from the lake through Drishti to the page, as the reader.
- **Every call is the user's own.** The same rights, masks, pack switches and role rules that apply to the person at a screen apply to what GenUI
  offers, checks and draws. Nothing the person could not see by hand becomes visible. A fragment or table they may not see is absent, as if unknown.
- **A generated view is a board**: the Sutra text, private to its author, expiring after 24 hours unless kept. A second person sees a generated
  layout only after it is saved as a Sutra and approved by someone else (four eyes).
- **Drishti does not compute figures here.** A generated view shows the figures the data and the packs already hold; it may not add up a
  figure that no contract calls additive ([section 6](#6-rights-masks-and-what-is-refused-and-why)).
- **Off by default, and absent when off.** With the switches off there are no routes, no menu entry, no `ask` command, and every other part of
  Drishti works as before.

Two doors lead to the same service: **Ask** inside Drishti (the server runs the loop with the model you configure, [section 4](#4-ask-step-by-step)),
and **an outside agent** that composes with its own model and calls Drishti's tools ([section 8](#8-outside-agents-with-a-fixed-token)).

## 2. Turning it on

Two switches, both `false` as shipped. Fragment search, tables, check and boards need only the first; Ask needs both and a model.

| Switch | Turns on | Environment variable |
|---|---|---|
| `drishti.genui.enabled` | `/api/v1/genui/*` (catalogue, tables, check, boards), the console's **My boards** and board page | `DRISHTI_GENUI_ENABLED` |
| `drishti.ai.enabled` | the AI layer (model providers; Ask also needs it) | `DRISHTI_AI_ENABLED` |

Set them in the site's settings file:

```yaml
drishti:
  genui:
    enabled: true
  ai:
    enabled: true
```

Restart the server (every node of a cluster; boards live in the identity database, so any node answers for any board). Check, with any token:

```bash
curl -s -o /dev/null -w '%{http_code}\n' $B/genui/tables -H "Authorization: Bearer $TOKEN"   # 200 on, 404 off
curl -s $B/genui/ask -H "Authorization: Bearer $TOKEN"                                         # {"available":true,"max_question":400} when Ask is here
```

In the console, the Views menu now offers **My boards**. If the server answers `/genui/tables` with a server error (500) the console keeps GenUI on and logs a warning; the cause is in the server log, never "GenUI is off" (only a 404 means off). The other GenUI settings (board lifetime, cap, versions, non-additive packs, the card, rounds and
checks) are listed with their meaning in [CONFIGURATION.md](../admin/CONFIGURATION.md); [section 9](#9-administration-audit-limits-cost-cap-the-card)
says when to change them.

## 3. Connecting a model

Ask uses one OpenAI-compatible service: the organisation's own endpoint, a vLLM or LM Studio server, or a gateway in front of any model. The provider
file is `drishti-ai/config/ai/ask_model.yaml.example`; copy it without `.example`:

```yaml
type: openai_compatible
enabled: true
base-url: https://llm.example.com/v1
api-key: ${ASK_LLM_API_KEY}        # read from the environment only; a literal key is refused and never printed
timeout: 60s
default-model: ask
models:
  - name: ask
    id: the-model-id-the-service-expects
    capabilities: [chat, tool-calls]   # Ask needs tool calls
    cost-per-1k-input: 0.002           # your unit; the daily cost cap counts with these
    cost-per-1k-output: 0.006
```

Then give the feature `genui` its roles and limits in the AI policy (the whole policy is in [ADMIN_GUIDE.md section 27](ADMIN_GUIDE.md#27-ai-model-providers-and-mcp-servers)):

```yaml
drishti:
  ai:
    policy:
      cost-per-user-per-day: 5.0
      features:
        "[genui]": {roles: [analyst], per-user-per-minute: 6}
```

To pick a model other than the AI layer's default, set `drishti.genui.ask.model`. `GET /api/v1/admin/ai` lists the provider and its health;
`POST /api/v1/admin/ai/test` (administrator, scope `ai:admin`) makes one real call through the policy. With no usable provider file there is no
model, and Ask is simply absent from the command line.

**A small local model: the direct profile.** A model that cannot hold the tool loop (a few billion parameters on a local model server) answers through the
direct profile instead. The server does the finding: the caller's tables the question names (at most five, as `describe_data` would show them: names, types,
masked and not-additive marks, never a row) and the fragments the catalogue's own search matches to them (`drishti.genui.ask.direct.fragments`, 5). The model
writes **one** JSON answer, `{reasoning, panels: [{use, with}]}`, held by the model server to a schema built for that question: `use` can only be an offered
fragment and a column list only the caller's columns (Rachana's `AnswerSchema`, sent as `response_format: json_schema`). The server writes the Sutra
around the panels and checks it as the caller. A refused answer goes back with each problem's code, message, place, expected names and fix; after three
refused answers (`drishti.genui.ask.checks`) the person gets the plain table, as with the tool loop. A reasoning that starts with `DECLINED:` or `ASK:`
ends the question in words (the one panel such an answer still carries is never drawn).

| Setting | Default | Meaning |
|---|---|---|
| `drishti.genui.ask.profile` | `auto` | `tools`, `direct`, or `auto`: direct for a model whose provider file gives it `json-schema` and not `tool-calls` |
| `drishti.genui.ask.direct.card` | empty | the direct profile's prompt card, a file; Rachana's reference card is `eval/cards/sutra-direct.md`. It must teach the `DECLINED:` and `ASK:` openings; with none, or a refused one, the direct profile answers *switched off* |
| `drishti.genui.ask.direct.shots` | `3` | examples shown before the question, made from the offered fragments' own examples |
| `drishti.genui.ask.direct.seed` | `-1` | a sampling seed sent with every answer, for repeatable answers; `-1` sends none |

The model's own decoding (temperature, answer length, its thinking mode) is in its provider file: Drishti AI's `config/ai/sutra-local.yaml.example`
(off as shipped) is the reference one for a local model server. Every setting is in [CONFIGURATION.md](../admin/CONFIGURATION.md).

**A local model that drafts an application.** A small local model writes applications of the plain Sutra layer (L1) only, and never plans
one: the **server** makes the plan from a **recipe** (a page map: overview; list and breakdown; monitor; propose and approve; compare), the
caller's tables the request names (at most `drishti.genui.local-app.tables`, 3) and the caller's actions by name (a page that needs an action
is left out when the caller has none). The model then writes **one page at a time**, each as the direct profile writes an answer: the
fragments the catalogue's search finds for that page's purpose, one JSON answer held to the page's own schema (the offered fragment ids, the
plan's columns, and only that page's actions for a fragment's `action` parameter), the server's check, at most two repairs
(`drishti.genui.local-app.repairs`), then the plain table for that page. `DECLINED:` or `ASK:` on the first page ends the request in words; on a
later page only that page becomes the plain table. The server writes the application document (`<name>.app.yaml`, level 1.10) itself, then
compiles the **whole draft** (the application document and every page) with the installed modules' action contracts, as the application store
does: the answer is `built` only when it compiles, otherwise `not-compiled` with the problems in words (an action name no contract has fails
here). One request may take at most `drishti.genui.local-app.rounds` model answers (24) and `drishti.genui.local-app.deadline-seconds` in all
(300; past it no further call is made and the pages left are the plain table), and a node makes at most `drishti.genui.local-app.concurrent`
requests at once (2; one per user).
`POST /api/v1/genui/local-app` answers the draft (plan, application document, each page's Sutra, tries and seconds); keeping and proposing it
are the application store's. The prompt card is the direct profile's (`drishti.genui.ask.direct.card`); a site's recipes file
(`drishti.genui.local-app.recipes`) replaces the built-in recipes.

It is **off** unless every one of these holds: `drishti.genui.local-app.enabled` is true, the Rachana level holds applications (1.10), and the
**ship rule** passes on a measured run of the held-out tasks **for this very model** (`drishti.genui.local-app.ship-rule`, the result file of
`python tools/genui_local_eval.py`). The rule: compile within three tries on at least 80 % of the held-out tasks, a GPU median of at most 10
seconds a page, and within 10 points of a hosted model measured on the same tasks (with no hosted run that clause is pending and does not
block): **on**. From 60 % with a bar missed: **experimental**, and every draft says so. Under 60 %, another model's numbers, fewer than 100
held-out tasks that should build (`built_tasks`: tasks whose right answer is a decline are scored for their endings, not counted here), or no
file: **off**. The evaluation scores every task: a draft that declines, does not compile, or lacks a page its plan names counts as a failure,
never as skipped. Each bar is a setting (`drishti.genui.local-app.ship.*`). The numbers are taken on a measuring server,
whose `ship-rule` is the word `measure` (offered for the run only, never on a server people use); the model runs on the operator's own model
server, which Drishti never installs or starts:

```bash
export DRISHTI_TOKEN=...            # a token with scope genui:use; never printed
python tools/genui_local_eval.py --server https://HOST:PORT --tasks heldout.jsonl --split heldout --device gpu \
    --record runs/local --out ship-rule.json --report ship-rule.md
```

## 4. Ask, step by step

**Step 1: type the question.** In the console's command line type `ask` and a question, then press Enter. The line offers one row for it. Pressing Enter sends the question to the server (a form post, so it is in no address); a *link* to `/genui/ask?q=...` opens the page with the question and an **Ask** button and asks nothing until you press it. When
either switch is off, or your AI policy does not allow feature `genui`, there is no `ask` row and the words are not taken as a command.

```bash
curl -s -X POST $B/genui/ask -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"GDP growth by country for the last 10 years"}'
```

A question is at most 400 characters; a token needs the scope `genui:use`. You have **one question in flight at a time** (on a node): a second one answers `refused` until the first ends.

**Step 2: the server runs the loop.** Using the prompt card, the model searches the fragment catalogue and the tables you may use, drafts one
Sutra, and Drishti checks it as you. A failed check returns the compiler's problems and the model corrects. At most 8 model turns and 3 checks
per question; the third failed check stops the loop.

**Step 3: read the answer.** The reply is `{outcome, message, rounds, checks, board?, version?, tables?, url?}`:

```json
{"outcome":"published","message":"GDP growth by country, last 10 years.","rounds":4,"checks":1,
 "board":"b_5d1f...","version":1,"tables":["macro-indicator"],"url":"https://console.example.com/genui/boards/b_5d1f..."}
```

In the console the view opens **in place of the page you were on** (Back returns to it), under the banner **Generated; not reviewed**: the
question, when it was written and when it expires, with **Show Sutra**, a **Raw data** tab, **Keep**, **Save as Sutra** and **Delete**
([section 5](#5-boards-ephemeral-kept-saved)). Other outcomes are in [section 7](#7-when-ask-answers-something-other-than-a-board).

**Step 4: look underneath.** *Show Sutra* shows the generated text read-only with its version and hash. *Raw data* shows each table the view
reads in the console's records grid, through the Data Protocol as you: your columns, your masks.

```bash
curl -s $B/genui/boards/$BOARD -H "Authorization: Bearer $TOKEN"        # the Sutra text, the question, the versions, the tables
curl -s "$B/genui/boards/$BOARD/view" -H "Authorization: Bearer $TOKEN" # the view as you see it: your rows, your masks
```

The board's YAML is the Sutra itself, an ordinary one, for example:

```yaml
rachana: 1.4
sutra: growth-by-country
version: 1
doc: {summary: GDP growth by country}
...
```

## 5. Boards: ephemeral, kept, saved

```
 generated -> EPHEMERAL board --Keep--> KEPT board --Save as Sutra--> PROPOSAL --approve (four eyes)--> a normal Sutra
   private to its author        private, no expiry     the one Approvals queue     visible by the usual rights
   expires after 24 h           listed under My boards   evidence attached
```

| Step | UI | CLI |
|---|---|---|
| Open | Views -> **My boards**, or the link the answer gave | `GET $B/genui/boards` and `GET $B/genui/boards/{id}` |
| Keep | **Keep** on the banner: the banner reads "Kept; private; no expiry" | `PUT $B/genui/boards/{id}` with the same Sutra and `"keep": true` (a new version of the same board; `POST $B/genui/boards` always makes a new board, never a version; a version sent without `keep` leaves the board as it is) |
| Save as Sutra | **Save as Sutra**, confirm: "Proposed; in Approvals; evidence attached" | `POST $B/genui/boards/{id}/save` with `{"note":"..."}` |
| Delete | **Delete**, confirm (every version goes) | `DELETE $B/genui/boards/{id}` |

```bash
curl -s -X POST $B/genui/boards/$BOARD/save -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" -d '{"note":"weekly growth view"}'
```

Rules worth knowing:

- A board is **private to its author**: another person's link, an unknown id and an expired board all show the same not-found page.
- A user holds at most **50** live boards (`drishti.genui.board-cap`); the next publish answers `429` until one is deleted. Ephemeral boards expire
  24 hours after their last version (`drishti.genui.board-ttl-hours`); the last 10 versions are kept (`drishti.genui.board-versions`).
- **Save as Sutra** always goes through the Approvals queue, whatever the governance setting is for hand-written Sutras. The proposal carries its
  evidence (the question, the Sutra's hash, the check's verdict, the tables and fragments), the Sutra needs a doc block (`doc.summary`,
  `doc.description`, else `RGK-173`) and must pass the check again as you. A second person approves it in **Approvals** and cannot be you (`DRS-2007`): this holds whatever `drishti.governance.four-eyes` says, and the proposal's audit note is your note or "Generated view" (the question is evidence only). The saved Sutra is the board's text with `match: { kind: genui-board }` added when it has none, so it is a screen in the library and no entity page. Save is a person's step in the console: it is closed to API tokens.
  Until then only you see the board. See [ADMIN_GUIDE.md section 28](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run) for the queue.
- The board page redraws by itself when a newer version is published (an agent's next version appears without a reload).
- **Live tables fed from an MCP streaming tool.** `describe_data` says `live: true` for a table that follows a change stream and, for one an administrator bound to an MCP feed, `feed: {state, since}` (`live`, `waiting`, `stale`, `off`): the state only, never an event, a row or the tool behind it. A board's grid, chart or live chart over such a table shows the same state as one chip (Feed waiting, Feed stale, Feed off) while the feed is not live. The binding is the administrator's ([ADMIN_GUIDE.md section 27.2.8](ADMIN_GUIDE.md#2728-live-tables-from-mcp-streaming-tools)); a board never names a tool.

## 6. Rights, masks, and what is refused and why

| Refusal | Why | What you do |
|---|---|---|
| A table or fragment is "not offered" / "not in the catalogue" | It is not yours: its pack is off for you, hidden, or none of its kinds is open to your roles. It answers exactly as an unknown name | ask your administrator for the role or pack |
| `RCH-9161`, a filter, sort or group on a masked column | A column you see masked has no value to the model and cannot steer a result | choose another column |
| `RGK-114`, an aggregate over a non-additive figure | Sums and averages of a ratio, a rate or a balance are wrong unless a contract says additive. Only `count`, `count_distinct`, `distinct`, `nmiss`, `min`, `max`, `first`, `last` and `mode` are allowed; every other aggregate is refused, also over a panel's own `source: {table}`. A fragment that adds up a figure itself is refused alike (its doc `aggregates:`) | show the table; use the engine's own aggregation |
| `RGK-110`, a data source a model may not write | Rows and records written by a model, or an address, would put model-made numbers on a screen | name a table; every figure comes from Drishti |
| `RGK-171`, the server's own check failed at publish | Publishing compiles again as you; a check token is trusted for nothing | read `problems`, correct, publish again |

A column you may never see is not in its table; a masked one is named with `masked: true` and has no sample value (no route returns one). With
`drishti.genui.contract-words: false` (strict sites) tables are described by names and types only. The packs whose tables carry figures that are not additive are
named by `drishti.genui.risk-packs`. Every refusal code and its fix is in the [error code table](API_REFERENCE.md#error-code-table) and the check's codes are
listed in [API_REFERENCE.md section 41](API_REFERENCE.md#41-genui-for-outside-agents-apiv1genui).

## 7. When Ask answers something other than a board

| `outcome` | What you see | What to do |
|---|---|---|
| `published` | the board opens | nothing |
| `fallback` | a plain table of the data that fits (every column you may read, nothing computed), same banner, one line saying so | rephrase, or build on the table |
| `declined` | the server's sentence: the data is not there, the request is a total of a figure that cannot be added up, or it is not a view | ask for what exists |
| `ask` | the model asks which of two tables or columns you mean; a button puts your question back in the command line to finish | answer by naming the table |
| `refused` | the words: your role, your rate, the daily cost cap, or the board cap | wait, free a board, or ask an administrator |
| `switched-off` | no model or no usable prompt card | an administrator ([section 3](#3-connecting-a-model), [section 9](#9-administration-audit-limits-cost-cap-the-card)) |

## 8. Outside agents with a fixed token

An agent that has its own model (a chatbot on sajhamcpserver, a Python app) composes through the Rachana GenUI plugin with `backend: drishti`;
Drishti serves it the catalogue, the tables, the check and the boards as the token's owner. No model runs in Drishti for this door, so
`drishti.ai.enabled` is not needed.

1. In the console, **My account -> API tokens**, make a token with the scopes `read` and `genui:use` ([Personal API tokens](API_REFERENCE.md#28-personal-api-tokens)).
2. Give it to the agent as **configuration, never in source**: the environment variable `RACHANA_GENUI_DRISHTI_TOKEN` of the plugin, or the
   sajha configuration key the kit names (see the kit guide above), together with the server's URL.
3. The agent searches, checks and publishes; each publish answers a `url` that opens the board in the console, where the reader sees their own rows.
4. To stop the agent, **revoke the token** under My tokens. It acts only as its owner, with their roles at the time of each call, and only while
   the owner is enabled.

```bash
export RACHANA_GENUI_DRISHTI_TOKEN=drk_...   # from the operator's secret store
curl -s -X POST $B/genui/fragments/search -H 'Content-Type: application/json' -H "Authorization: Bearer $RACHANA_GENUI_DRISHTI_TOKEN" -d '{"query":"limits"}'
```

A token without `genui:use` can search the catalogue, describe the tables and check a Sutra, but it does not see boards at all (every board route answers `404`) and cannot store, replace or delete them. One token is one person: a host that serves several people waits for the sign-in flow, because every user of such a host would act as the token's owner. An agent acts with the token it is given.

**What a token reads, and what the scope adds.** A token never exceeds the person it belongs to: whatever it reads, it reads as that person, through
the same rights and masks. Every personal API token reads (`GET`, `HEAD`) without a scope, so a token without `genui:use` may read the fragment
catalogue (`/genui/fragments/**`), describe the tables its person may open (`/genui/tables/**`), check a Sutra, and ask whether Ask is here
(`GET /genui/ask`, which runs no model and answers server-wide facts only). Three things need the scope on top of that, because they are the person's
to hand to an agent and not to every token: the person's boards (list, read, view and version answer `404` without it), asking a question
(`POST /genui/ask`, which spends the cost cap) and every write. Save as Sutra is never a token's call, with any scope. The scope is one switch for the
agent's whole footprint: grant `genui:use` only to a token that should see the person's boards and ask in their name.

## 9. Administration: audit, limits, cost cap, the card

- **Audit.** Every board step is one access-log event (kind `genui-board`): `genui.publish`, `genui.read`, `genui.list`, `genui.delete`,
  `genui.expire`; each Ask answer is `genui.ask` with the user, the board, the card's hash, the model, rounds, checks, tokens and cost, **never the
  question, the model's words or a row**. Read them in Admin -> Audit log. The AI layer adds its own `ai` row per model call.
- **Limits.** Per-minute and per-day rates and the feature's roles are the AI policy's ([section 3](#3-connecting-a-model)); as shipped the feature `genui` is held to 24 model calls a minute per user (about three questions: `drishti.ai.policy.features."[genui]".per-user-per-minute`), and a user has one question in flight at a time. **These counters and the cost cap are per node**, kept in memory (a restart clears them, and a cluster allows each limit once per node); the cost cap counts only models that have `cost-per-1k-*` prices, so a site that switches Ask on sets prices and `cost-per-user-per-day`; `drishti.genui.ask.rounds`
  (8) and `drishti.genui.ask.checks` (3) bound one question; `drishti.genui.board-cap`, `board-ttl-hours` and `board-versions` bound the store.
- **Cost cap.** `drishti.ai.policy.cost-per-user-per-day`, in the unit of the models' `cost-per-1k-*` prices. The call that crosses it completes;
  the next is refused with the limit, what the person spent and what to change (`refused` in Ask).
- **The prompt card.** The model's instructions are the card `genui/ask_card.md`, built in. A site may replace it: point
  `drishti.genui.ask.card` (`DRISHTI_GENUI_ASK_CARD`) at a file with the card's text. A replacement is held to the built-in card's checks; a card
  that fails them **switches Ask off** (Ask then answers `switched-off`, in words that point to the server log, never a file path) and the reason is logged once at start-up at WARN. With no usable card or no model the console's probe says so and the command line offers no `ask`. Each answer's audit event carries the
  card's hash, so you can tell which card produced a view.
- **Cluster.** Boards are one table of the identity database; the Ask limits, the one-question bound and the check's attempt counts (kept per person, a bounded list of Sutra names each, so one person's tries never reset another's) are per node, and so are the one-question bound, the AI policy's rate and cost counters and the board cap's count of boards made at the same moment on different nodes; boards, versions and expiry are the shared identity database's; every node answers for every board and one node records each expiry sweep.
- **Links to Drishti pages.** Where a record opens is one setting, `drishti.links.entity` over `drishti.links.base`; see [section 10](#10-links-and-what-a-generated-screen-may-contain).
- **Where to link boards.** Set `drishti.genui.board-url` to `https://<console>/genui/boards/{id}` when agents run away from the server's own address.

## 10. Links, and what a generated screen may contain

**What a model may write.** A generated Sutra describes the body of a screen, never the page around it. It is written at Rachana language level 1.4 and may use
`group` (with `each`), `prose`, `alert` and `core/page-state`, `args:`, icons, row actions, a cell's second line (`sub`), `plural()`, `string()`, `join()`, the
form fields of 1.4, `requires` and `brand.name`, beside the ordinary panels and fragments; the compiler checks them as it checks any Sutra. It may **not** write:

| Refused | Code | Why |
|---|---|---|
| a `page:` block | `RGK-131` | the page belongs to the host that shows the answer |
| a chrome mode (`page.chrome`) | `RGK-132` | the host decides its own chrome |
| `overlays:`, or the effects `open` and `close` | `RGK-133` | a generated answer opens nothing over its host |
| a panel kind that a module registers (`bi.report`, `pivot.workbench`, ...) | `RGK-134` | it would mount the host's own component |
| a link, a link's kind or an address | `RGK-135` | links come only from the data; see below |

The refusals do not depend on the level the Sutra declares, and a fragment it uses is checked the same way after it is expanded. A refused Sutra gets the
code with its place in the text, and the model corrects it as it corrects any problem ([section 6](#6-rights-masks-and-what-is-refused-and-why)).

**Links.** A country, an issuer or any other id of a known kind on a generated screen opens its Drishti page when its column names a kind, and nobody writes the link:

1. **The data names the kind.** A table's description (`GET $B/genui/tables/{name}`, or `GET $B/rdp/tables/{name}`) carries `ref: {kind}` on the columns that
   hold ids of a kind the reader may open (the fields `drishti.graph.fields` names; for a label column, `ref: {kind, id}` names the sibling column that holds
   the id). The model only reads `ref`; it never writes a kind.
2. **The compiler makes the link.** In a Sutra of level 1.4 a cell of such a column is a link to the record, with no `link` key and no change to the fragment, even in a
   fragment of an older level. The model maps the table's columns to the fragment as usual; a fragment that reads only the label column of a pair keeps its link because the
   id column travels with it.
3. **One setting says where it opens.** `drishti.links.entity` (a template of `{base}`, `{kind}` and `{id}` only, `{base}/v/{kind}/{id}` unless changed) over
   `drishti.links.base`, the console's address as other machines reach it (never `localhost`, `127.0.0.1` or `0.0.0.0`; empty means this machine's primary address on
   `drishti.links.console-port`). Both are in [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtilinks--entity-links-where-a-record-opens). Changing the template moves every link, in
   every board, at the next paint. A kind can open in another system: `drishti.links.kinds.<kind>` is an address template that replaces `entity` for that kind alone
   (`drishti.links.kinds.trade: https://trading.example.com/deal/{id}`; the same names in braces, `{id}` required, **http or https only**; a bad template stops the server at start and
   names the key). It is applied where the map is built, so boards, pages, grid cells, exports, Help and agents all follow it.
4. **Everyone reads the same map.** The server publishes the settings, per reader, as `GET $B/rdp/links`: `{links: 1, version, base, kinds: {kind: {address}}}`, only the kinds
   this reader may open, with an `ETag` and `304`. The console, boards and outside agents build every address from it. A kind the map does not name is plain text, and a person
   who arrives from another application signs in on Drishti's own page and returns to the record: no token is ever in an address.

```bash
curl -s $B/rdp/links -H "Authorization: Bearer $TOKEN"
```

**Outside agents.** The Rachana plug-in for sajhamcpserver gives an agent six tools: `describe_data` (which says which columns are links), `search_fragments`,
`get_fragment`, `check_sutra`, `publish_ui` and `describe_links`. `describe_links` answers the map above (with `backend: drishti` it is Drishti's own, for the token's
owner) and is for the host application and for debugging; the model has no use for addresses and never needs it. An agent that writes a link by hand, in any form,
gets `RGK-135` from `check_sutra`: `link(...)` as a call, `link:` as a mapping with a kind, a link value with a `kind` and an `id`, an `href` that is not a literal
`http`, `https`, `mailto` or `#` address, or an address built from a column. The fix is always the same: leave the link out and map the column; the data host's `ref` makes it.
The token, its scopes and how to give it to the kit are in [section 8](#8-outside-agents-with-a-fixed-token).

## 11. Troubleshooting

| You see | Look at |
|---|---|
| `404` on every `/genui` route | `drishti.genui.enabled` is false (the routes do not exist) |
| `404` on `/genui/ask`, no `ask` row in the command line | one of the two switches is off, no chat model is configured, or the prompt card was refused. (A feature the AI policy does not allow you answers `refused` in words) |
| Ask answers `switched-off` | no provider file or `enabled: false` in it, or the card override failed its checks ([section 9](#9-administration-audit-limits-cost-cap-the-card)) |
| `404` on every board route for a token (`403 DRS-5002` on a write) | the token has only `read`; make one with `genui:use`. Save as Sutra is never a token's call |
| `RGK-182`, `RGK-183`, `RGK-180`, `RGK-181` from the Rachana kit (an outside agent) | the kit's own messages: `RGK-182` a table, fragment or board name with a character it does not send (letters, digits, `-` `_` `.`, one segment; nothing was sent); `RGK-183` `drishti.url` is plain http to a host that is not localhost (use https: the token is never sent in clear); `RGK-180` the URL or token setting is missing; `RGK-181` Drishti did not answer |
| `429 DRS-429` on publish | 50 live boards; delete some or Keep fewer |
| `404 board not found` for a link | someone else's board, an expired one, or a deleted one: all look alike by design |
| `422 RGK-172` on a board's view | the stored text no longer compiles for you (a table that is no longer yours) |
| A refusal code (`RGK-`, `RCH-`) | the fix is in [API_REFERENCE.md section 41](API_REFERENCE.md#41-genui-for-outside-agents-apiv1genui) and the [error code table](API_REFERENCE.md#error-code-table) |

## 12. Actions: the changes a screen may ask for

A screen that only reads is a board; a screen that works asks for **actions**. An action is a named change a module declares in its
manifest (`actions:`, [KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml)): for example
a module's `limit.explain-breach` (record the explanation of a limit breach) and `limit.request-increase` (ask for a temporary
increase, approved by a second person). Each action goes through one Sutra form with `save:`, so it is write-back as every form is: the form
decides where the change goes, the field types and roles, the masks, whether a reason is needed and how many people approve.

- **Offered, or absent.** You are offered an action while its module is on and yours, editing is on, you hold the edit power, may open the
  record's kind, hold one of the roles the action names, and may edit each of its fields. Anything else is not listed and answers not found.
- **Only as declared.** A request carries the record's id and the action's own fields, nothing else: no table, path or query. The server checks
  it against the action, then the form, then as you at the write-back front door, and answers the one form answer (sent, or refused with the
  reasons at the fields).
- **A person confirms.** The page shows the action's own words above the server's summary of the change; the submit is never a token's call.
  An outside agent (scope `genui:use`) may only **dry-run** an action: every check, nothing submitted, no stored value in the answer.
- **Four eyes stay.** An action that needs approval waits in the one Approvals queue, and the person who asked can never approve it.
- **Audited without values.** Each list, dry run and submit is one access-log event (kind `genui-action`) naming the action, record and fields.

**In an application.** The application compiler reads each offered action as a write contract made from its form: the input `id` (the
record's key, required), each field the action takes with its form's type, required flag and bounds, and `reason` (required where the
form's `save:` requires one, optional otherwise). A page's `host:` effect that gives another input, or leaves out a required one, is refused
at check (`RCH-2154`).

The routes are in [API_REFERENCE.md section 41](API_REFERENCE.md#41-genui-for-outside-agents-apiv1genui) (Actions). An action whose form is
missing, saves to another kind, lacks one of its fields or says other approvals than its form is not offered, and the server log says why once.

## 13. Applications: a folder of pages, versions, review

An **application** is several pages that work together (Rachana level 1.10): a list, a detail, a form, an approval. It is kept as a folder of
text, never a row:

| File | What |
|---|---|
| `<name>.app.yaml` | the application document (header `app:`): its pages, navigation, shared state, the actions it uses, the permissions it needs |
| `pages/<sutra>.sutra.yaml` | one page each, a Sutra that declares `app: <name>`; `<sutra>.v<N>.sutra.yaml` is taken too, N being the version the application gives the page |
| `brief.yaml`, `plan.yaml`, `README.md` | carried with the application: plain text within the limits, never compiled or served |
| `tests/<name>.scenario.yaml` | scenarios: steps and expectations, never rows (test data is made from the contracts' sample rows) |
| `app.lock` | written by the server, never sent: the level of each file, the hash of each file, the layers used, the pin of each action (module and contract hash), of each non-Core kind and of each code bundle, and what made it (model, card, question) |

**Versions.** Every stored folder is a version named by the SHA-256 of its files and lock. A version never changes; any edit is a new version
that names the one it was made from (its base). While an application has no approved version (none yet, or the approved one was retired) a
new draft may leave the base out; another author's unseen draft never holds the name.

**Life of a version.** `draft` → `proposed` → `approved` → `retired`.

- A **draft** is its author's alone: nobody else, not even an approver, sees it. An outside agent with `genui:use` may check and store drafts
  for its person.
- The author **proposes** it (a person's step, never a token's). When the application has an approved version, the proposal is refused
  unless its base is that version: the reviewer would compare against the wrong version. While none is approved, any draft may be proposed. Make a new version from the approved one and propose that.
- A **second person** approves or rejects (with words). The author and the proposer can never approve their own version while sign-in is on.
  Approval is refused when the approved version changed after the proposal. The version it replaces becomes `retired`. A rejection or a
  withdrawal returns the version to draft.
- The **approved** version is served to everyone who holds the permissions in the application's `requires:` (a page with its own
  `requires:` is left out for a reader without it). It is text the painter runs: the AI layer can be off.
- An approver may **retire** the approved version; nothing is served until another is approved. A draft may be deleted by its author;
  no other state is ever deleted.

**What the server checks** (at check, store, propose and again at approval where it can change): the folder's shape (one application document;
every page named resolves to a file of the folder, of this application; no stray file), no data entry with rows, a record or an address
(`RGK-110`), the site's limits (`RGK-202`: `drishti.genui.apps.max-pages`, `max-panels`, `max-files`, `drishti.genui.code.panels-per-page`; 64 KB a file), a code panel without a written `why:` or a bundle (`RGK-213`), every table read is
offered to you (`RGK-111`), every action listed is offered to you (`RGK-203`), and every layer used is on (`RGK-214`). Every page and the
application document are held to the generated path's rules, as a lone Sutra is: no text that looks like markup or script (`RGK-130`), no
panel kind that is neither Core's, an Elements kind, `code` nor a host kind this server knows (`RGK-134`), no link written by hand
(`RGK-135`; an application's `link: { page, args }` route to its own page is allowed), and, while the `elements` layer is usable, no Elements
kind this server does not offer (`RGK-211`) and no element panel a Core kind covers (`RGK-210`, the ladder: an `el.grid`, `el.chart`,
`el.graph` or `el.form` that sets only what `grid`, a chart kind, `graph`, `form` or `flow` says, with no `bind` and no `on`, names that kind).
A code panel whose stored bundle draws without interaction (no input event, `capture`, `canvas` or `measure`) is refused with `RGK-212`:
the words are the `ladder` of Rachana's `check_code` report for that bundle and its stored declaration (a bundle not stored, or not passing
the check, is not judged here). Storing a bundle is not affected.
An application's `requires` is a list of permission names and a page's `requires` one name, each a permission a role can hold on this
server (Admin, Roles); anything else is refused (`RCH-2140`, `RCH-2141`). A page view judges the layers again at every draw: a layer switched off since the approval stops that page with `RGK-214`.

**Layers.** `drishti.genui.layers` lists what this site offers: `sutra` (always), `elements` (Elements kinds, `kind: el.<name>`), `code`
(code panels in the sandbox). Default: `sutra` only. The Elements kinds come from one source: the kind manifest of Drishti Elements that
`drishti.genui.elements.manifest` names (its `drishti_kinds.json` or that file's folder), held to `drishti.genui.elements.offered` (empty:
every kind the manifest marks offered). The compiler and the tools' card read that one source, so a kind the card offers compiles and any
other kind does not (`RCH-2021`); with no manifest no element panel compiles. A manifest that cannot be read or cannot stand stops the start. A page uses a layer when it claims the profile (`profiles: [elements]`) or has a panel of
that kind, whichever says more. The `code` layer needs more than the word: sign-in must be on (`drishti.security.enabled`; without it a person is only a header name and
four eyes cannot be kept), the sandbox site (`drishti.genui.sandbox.origin`) and the
console's origins (`drishti.genui.sandbox.console.origin`) must be set and the sandbox service healthy at that moment, or a code panel is
refused with the reason.

**Code panels: stricter review.** A version that uses the code layer needs the permission `genui:code` to be stored and proposed, and is
approved only by someone with `genui:code-approve`, always by a second person. The review shows each code
panel's bundle and written `why:`; the lock pins each bundle.

**Code panels at run time.** A code panel runs in a frame of its own site (`drishti.genui.sandbox.origin`, another host than the console),
with no cookie, no network and no page or `/api` of the console; it reaches data only through the bridge, as the person who opened it.
Every answer comes from the **stored** approved version (a draft for its author, a proposal for its author and approvers) and that
person's rights now, never from what the frame sends: a read must be a name the panel declares and is read through the tables service as
the person; a change is only a confirmation the person approves once, within `drishti.genui.sandbox.confirm.ttl` seconds, and goes through
the one action front door, where the rights are checked again. Reads and requests are limited a minute per person and panel
(`drishti.genui.code.bridge.reads-per-minute`, `requests-per-minute`). A table is staged once for each version of the read (the data, the
person) and each window is cut from it; a table of more than `drishti.genui.code.bridge.max-rows` rows (default 20000) is refused
(`BR-413`), never cut short. Two first reads of one table stage it once, and the staged tables of a node hold at most
`drishti.genui.code.bridge.max-staged-rows` rows together (default 100000; the oldest go first). The frame document is served once, to a signed token of
`drishti.genui.sandbox.token.ttl` seconds (signed with the site's sign-in secret, which must be at least 32 bytes while `code` is in `drishti.genui.layers`, or the server
does not start), with a fixed content security policy (its scripts are the Elements node builder, then the frame runtime, both checked
against the release's `drishti_sandbox_manifest.json` and named by hash in `script-src`); a bundle is
served only when the code checker passed it for that very declaration (`POST /api/v1/genui/sandbox/bundles`, `genui:code`). The audit
(kind `genui-code`) names the mount, the panel, the bundle hash and each refusal code, never a row, an input value or a token.

| Route | Who | What |
|---|---|---|
| `GET /api/v1/genui/sandbox/status` | any signed-in person | whether the sandbox can run here, and why not (`code`, `reason`) |
| `POST /api/v1/genui/sandbox/mount` | the person opening the page | the panel's view and a one-time frame address |
| `POST /api/v1/genui/sandbox/bridge` | the person, through the console | `read` a declared name; `request` a declared action (answers a confirmation) |
| `POST /api/v1/genui/sandbox/confirm` | the person who was asked | `approve` or `cancel` a confirmation, once |
| `GET <sandbox site>/frame/v1/<token>` | the browser's frame only | the frame document, once; no cookie, no identity |

The console serves the sandbox site's frame path itself when the sandbox site's host name points at it, relays the four calls as the
person at `/api/genui/sandbox/*`, and allows the sandbox site in its pages' `frame-src` only while the sandbox is healthy.

**Review as data.** `GET /api/v1/genui/apps/{name}/diff?to=<version>` (`from` defaults to the version's base) answers the capability diff
(pages, tables read, actions, layers, kinds, code panels, permissions: each added and removed), `widens` when the newer version asks for more,
and each changed file with its line diff.

| Route | Who | What |
|---|---|---|
| `POST /api/v1/genui/apps/check` | person or token | the check, stores nothing |
| `POST /api/v1/genui/apps` | person or token (`genui:use`) | store a draft (`files`, `base`, `note`, `provenance`) |
| `GET /api/v1/genui/apps`, `/{name}`, `/{name}/versions`, `/{name}/versions/{version}`, `/{name}/diff` | person or token (`genui:use`) | list, the approved application, versions, one version, the diff |
| `POST /api/v1/genui/apps/{name}/versions/{version}/propose`, `/approve`, `/reject`, `/withdraw`; `POST /api/v1/genui/apps/{name}/retire` | a person only | the lifecycle |
| `DELETE /api/v1/genui/apps/{name}/versions/{version}` | the author (or their token) | delete a draft |
| `GET /api/v1/genui/apps/{name}/pages/{page}/view[?version=]` | person or token (`genui:use`) | one page's compiled view, drawn as the caller (approved by default) |
| `GET /api/v1/genui/apps/{name}/versions/{version}/code` | the author or an approver, in a session | each code panel, its script and `check_code`'s report |

**In the console.** *GenUI › Applications* (`/genui/apps`) lists the applications the person may see. An application opens in a shell of
its own (`/genui/apps/{name}`, a page at `/genui/apps/{name}/pages/{page}`, a version with `?version=`): its pages down the left, each drawn
from the server's compiled view, with a "generated, not reviewed" banner until a second person approves. A proposed version is reviewed on
one page (`/genui/apps/{name}/review/{version}`), read top to bottom: what it may now do that it could not before, custom code with its
written reason, its script and the static check (Approve waits until every code panel passes), what changed page by page and line by line,
the server's check, and the decision (approve, reject with words, withdraw for its author). Every answer and every decision is the server's,
asked as the person; the console compiles, computes and mounts nothing, and no screen of it loads the code-panel host library.

Every step is one access-log event of kind `genui-app` naming the application, version, state, tables, actions and layers; never a file's
text, never a row. The whole application is compiled by Rachana (`checkApp`: every page as a page of its application, the code panels'
declarations `RCH-2180`..`2189` and the output taint `RCH-2188`) at check and again at propose and at approval, as the person deciding. On a
server without the compiler the answer says `compiled: false`, the host's checks above are what ran (`compiled` is true only when the compile
ran: when the host's checks find problems first it is false and the note says so), and a version that uses the `elements`
or `code` layer is not proposed or approved there. A code panel is served in the stored form the compile writes, hashed by Rachana's one
writer; the server never rebuilds it from the text.

## 14. Promotion: an application in a module

An approved application lives on the server that approved it. **Promotion** puts it into a module, so that every other installation gets it
by the normal module release path, and runs it with the AI layer off.

1. **Request** (optional). An agent with a token holding `genui:drive`, or a person, asks that the approved version go into a module:
   `POST /api/v1/genui/apps/{app}/versions/{version}/promotion` with `{module, note}`. A request changes nothing; approvers see it in
   `GET /api/v1/genui/promotions` and may decline it with words.
2. **Export.** A person who may approve (and holds `genui:code-approve` when the application has code panels) takes the approved version as
   a folder: `POST /api/v1/genui/apps/{app}/versions/{version}/export`. Only the approved version is exported, never a token's call. The
   folder holds the application's files, its `app.lock`, a `review.json` (who proposed and who decided, when, the decision's words, the
   capability; never a row) and, for each code panel, its bundle as `bundles/<sha-256>.js`. The same version always gives the same folder.
   The answer's `folder` says where the files go: `apps/<app>/` of a module, or `<app>/` of the core's applications folder when the newest
   request names `core`. The version's open requests close as `exported`.
3. **Into the module.** Save the answer as a file and run `python3 tools/drishti.py module app-add <file> --module <module folder>`: the
   folder is written to `apps/<app>/` of the module (replaced whole) and `apps:` of its `module.yaml` names it
   ([KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml)).
   An application of the core itself (the Jobs page) goes into the core's applications folder instead, with `--kernel kernel/apps`:
   written to `kernel/apps/<app>/` (replaced whole), served from the setting `drishti.genui.kernel-apps.dir` (default `<home>/kernel/apps`)
   under the same rules at install, with no manifest and nothing to pack.
4. **Pack and release.** `python3 tools/drishti.py module pack <module folder>`: the one module packager. The module verifier refuses a
   name in `apps:` whose folder lacks its document, `app.lock` or `review.json`, and a folder under `apps/` that `apps:` does not name.

**At install.** Each application of a module that is on is read by the same reader as a stored version and served only while it still
stands on this server:

| Rule | Refused when |
|---|---|
| the folder | a file it may not hold (only the application's files, `app.lock`, `review.json`, `bundles/<sha-256>.js`), a link, a file over the limit, a shape problem of section 13 |
| the files are the reviewed ones | a file not in the lock, a file whose hash differs from the lock, a file of the lock missing; the version is not the hash of files and lock; `review.json` does not record the approval of that version |
| the installed contracts | an action it lists is not installed here, or its contract changed since the review (the lock pins the module and the contract's hash); a non-Core kind changed; a layer it uses is off or, for code, the sandbox is not healthy |
| one name | two modules ship an application of the same name: neither is served |
| the code | a shipped bundle is not passed by this server's `check_code` against the stored form its page compiles to here (the folder's own word is never taken) |

A refused application never refuses its module: the module loads, and `GET /api/v1/genui/promoted` shows an approver each refused application
with its reasons. A changed contract is fixed by reviewing the application again on a server that has the new contract and promoting the new
version. The actions, kinds and layers are judged at every call: a module switched off, or a sandbox that went down, refuses at once.

**Who opens it.** A reader opens a promoted application when its module is on and theirs and they hold every permission in its `requires:`;
a page with its own `requires:` is left out for a reader without it, as for a stored version. `GET /api/v1/genui/apps/{app}` answers the
site's own approved version first, and the promoted one (`source: module <id>`) only when the site has no approved version of that name
(whoever asks: a reader who may not open the site's version gets not found, never the module's). Nothing needs the AI layer.

## 15. Drive and test: synthetic rows, dry runs only

A **driven session** is how an agent, a test or a person runs an application without touching data: the server side of `drive_app` and
`test_app`. A token needs the scope `genui:drive`.

- `GET /api/v1/genui/drive/{app}/versions/{version}` opens a version the caller may see (their draft, a proposal they review, the approved
  one, or a promoted one). The answer holds the files, the capability, each scenario read with its problems, and **synthetic rows** for each
  table the application reads that is offered to the caller: made from the data contract's samples of the table's kind (each field's
  `example`, then its `enum`; five rows, the same on every call; a key column made unique; a masked column empty), never read from a lake.
  A table not offered to the caller is named in `not_offered` and never filled: a driven session never widens what the caller sees.
- `POST /api/v1/genui/drive/{app}/versions/{version}/actions/{action}` is a write of the session: always a **dry run of the checks** of the call
  against the action and its form (fields, types, limits, required, roles), never the write-back front door, never a submit, never a record
  read. Only an action the application lists.

**Scenarios** (`tests/<name>.scenario.yaml`) use one format, the one of the application tasks of the Rachana evaluation: `{scenario: <name>,
steps: [..]}`, each step one map with one verb and, beside it or alone, an `expect`:

| Verb | Example |
|---|---|
| `open` | `{ open: list }` (the first step) |
| `follow`, `click` | `{ follow: { panel: items, row: 1 } }` (rows of the synthetic data, from 1) |
| `edit` | `{ edit: { panel: grid, row: 2, field: limit, value: 5 } }` |
| `set` | `{ set: { control: shock, value: 10 } }` |
| `submit`, `next`, `complete` | `{ submit: { panel: respond, values: { cause: market-move } }, expect: { outcome: sent, dryRun: true } }` |
| `action` | `{ action: Respond }` |
| `leave`, `close` | `{ leave: true, expect: { draft: kept } }`, `{ close: help }` |
| `as` | `{ as: a reader without limits.approve }` |
| `expect` | assertions over the ViewModel: `page`, `panel`, `state`, `rows`, `cell`, `outcome` (`sent`, `refused`, `confirm`, `cancelled`), `dryRun` (always `true`), `args`, `overlay`, `navigation`, `open`, `step`, `draft`, `status`, `confirmation`, `scenario`, `file` |

A scenario holds no rows (section 13 refuses held data, a list or map under `rows` or `record`, in it; `expect: { rows: ... }` is an
assertion and passes); every problem names its step.

## 16. The agent's tools on Drishti: the card, Elements kinds, streaming

An agent with its own model uses the Rachana GenUI kit's tools with `backend: drishti` (section 8). Every tool answers as the token's person
and no answer carries a row. The kit asks the server for what it must not decide alone:

- **The card** (`get_language`): `GET /api/v1/genui/language` answers the layers this person may use now, the Elements kinds offered, whether
  AI is on and the application limits. `sutra` is always there. `elements` is there when `drishti.genui.layers` has it and at least one
  kind is offered (the one Elements source: `drishti.genui.elements.manifest`, narrowed by `drishti.genui.elements.offered`; the compiler reads the same source). `code` is there when the layer is on,
  the sandbox site is healthy and the person holds `genui:code`. A layer that is off is left out of the card, never described as off.
- **Elements kinds** (`search_elements`, `get_element`): `GET /api/v1/genui/elements` and `/elements/{kind}` answer the offered kinds
  (props by class, events, binds, data, alt, the option schema). A kind the manifest does not offer answers `404` with the Core construct to
  write instead. With the elements layer off for the caller, the search answers `RGK-214`.
- **Checks and drafts** (`check_sutra` with `files`, `propose_app`): the server's check of section 13. `compiled: true` only when this
  server compiled the folder. `compiled: false` comes with `compiled_note`, which says the host's checks alone ran. `propose_app` stores
  a draft; proposing it is a person's step.
- **Drive and test** (`drive_app`, `test_app`, `request_promotion`): sections 14 and 15. A token without `genui:drive` gets `RGK-216`.
- **Streaming** (`begin_ui`, `add_panel`, `end_ui`): `POST /api/v1/genui/streams` with `{head, plan?, title?}`, then
  `/streams/{id}/panels` with `{panel}` for each panel, then `/streams/{id}/end`. The server assembles the frames with Rachana's stream
  assembler and compiles every frame as the caller. The agent gets the problems, never an op; the ops go to the stream's owner
  (`GET /streams/{id}/ops`). The end checks the assembled Sutra again and stores it as the caller's board, as `POST /boards` does.
  A stream belongs to its caller and lives on one node: a quiet stream ends after `drishti.genui.streams.quiet-seconds`, and a user holds at
  most `drishti.genui.streams.max-open` streams (`429 RGK-196`). With `drishti.ai.enabled` false nothing new is streamed (`RGK-215`).
  An unknown, ended or foreign stream answers `404 RGK-195`.

Codes the tools add (Rachana's kit, the same on both backends): `RGK-215` AI is off, `RGK-216` the token lacks `genui:drive`, `RGK-217` no
such application or version (or a stale `base`), `RGK-218` promotion needs a Drishti server, `RGK-219` a scenario that cannot run.

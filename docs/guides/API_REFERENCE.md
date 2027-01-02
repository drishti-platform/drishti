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

# API reference

Every endpoint of the Drishti server, grouped by what it is for, with a `curl` command you can paste and an abbreviated copy of a
real answer, and the table of every error code. How to call the server (the base URL, tokens, clients in Python and Excel,
authentication, roles and field masks, the business date, errors and Arrow answers) is in
[INTEGRATION_GUIDE.md section 3](INTEGRATION_GUIDE.md#3-the-api-calling-the-server-from-scripts-notebooks-and-excel).

The server answers at `http://localhost:18480` (`server.port`); every path below is under `/api/v1` unless it says otherwise. The
examples set `B=http://localhost:18480/api/v1` once and use `$B`; they were captured against a development server, so your ids,
numbers and times will differ. Commands that need a sign-in send a token as `-H "Authorization: Bearer $TOKEN"` (the examples name it `$TOKEN`, `$T`, `$CHECKER` or `$DRISHTI_TOKEN`; a personal API token is the usual one). The OpenAPI document is at `/api/docs` and the Swagger UI at `/api/docs/ui`.

## Contents

- [1. Conventions](#1-conventions)
- [2. Entities, views, search and administration](#2-entities-views-search-and-administration)
- [3. Business intelligence: `/api/v1/bi`](#3-business-intelligence-apiv1bi)
- [4. Datasets and the query engine: `/api/v1/bi`](#4-datasets-and-the-query-engine-apiv1bi)
- [5. Models and the model query language: `/api/v1/bi`](#5-models-and-the-model-query-language-apiv1bi)
- [6. Expressions: `/api/v1/bi/expr`](#6-expressions-apiv1biexpr)
- [8. Drishti SQL: `/api/v1/bi/sql`](#8-drishti-sql-apiv1bisql)
- [9. BI runs: `/api/v1/bi/runs`](#9-bi-runs-apiv1biruns)
- [10. Reports: `/api/v1/bi/reports`](#10-reports-apiv1bireports)
- [11. Boards: `/api/v1/bi/boards`](#11-boards-apiv1biboards)
- [12. Export and subscriptions: `/api/v1`](#12-export-and-subscriptions-apiv1)
- [13. Approvals: `/api/v1/approvals`](#13-approvals-apiv1approvals)
- [14. Alerts: `/api/v1`](#14-alerts-apiv1)
- [15. Publishing and governance: `/api/v1/bi`](#15-publishing-and-governance-apiv1bi)
- [16. AI and MCP: `/api/v1/ai` and `/api/v1/admin/ai`](#16-ai-and-mcp-apiv1ai-and-apiv1adminai)
- [17. Compute workers (Admin → Compute)](#17-compute-workers-admin--python-workers)
- [18. Explain any number](#18-explain-any-number)
- [23. Pivot engine: `/api/v1/pivot`](#23-pivot-engine-apiv1pivot)
- [24. Embedding views in another web application](#24-embedding-views-in-another-web-application)
- [25. Statements: `/api/v1/bi/reports/statement`](#25-statements-apiv1bireportsstatement)
- [27. The console's own JSON routes](#27-the-consoles-own-json-routes)
- [28. Personal API tokens](#28-personal-api-tokens)
- [29. A field over time](#29-a-field-over-time)
- [30. How fresh a view is](#30-how-fresh-a-view-is)
- [31. Share with a note, the directory and the inbox](#31-share-with-a-note-the-directory-and-the-inbox)
- [32. Comment threads](#32-comment-threads)
- [33. Shared workspaces](#33-shared-workspaces)
- [34. BI with AI: `/api/v1/bi/ai`](#34-bi-with-ai-apiv1biai)
- [35. Scheduled reports](#35-scheduled-reports)
- [36. The access log (administrators)](#36-the-access-log-administrators)
- [37. A phrase as a search](#37-a-phrase-as-a-search)
- [38. Module APIs: `/api/v1/<module>`](#38-module-apis-apiv1module)
- [39. Hosted engines and lifecycle](#39-hosted-engines-and-lifecycle)
- [40. Role Homes](#40-role-homes)
- [41. GenUI for outside agents: `/api/v1/genui`](#41-genui-for-outside-agents-apiv1genui)
- [42. Routes for the console (stability `console`)](#42-routes-for-the-console-stability-console)
- [Error code table](#error-code-table)

## 1. Conventions

Conventions in the tables: `{kind}` is an entity kind such as `economy` or `country-group`; `{id}` is its id;
"as-of" means the endpoint follows the business date (below); "admin" means the caller needs a role
with `admin: true` (otherwise `403 DRS-5002`).

**Stability (API 1.0).** Every route under `/api/v1` has one stability in the published surface, the file `spec/http/surface-1.0.txt`
of drishti-api: `stable` (kept until 2.0; a minor release only adds), `preview` (may change in a minor release) or `console` (serves the
console only, section 42). A build of the server fails when a `stable` route goes or a route is served with no line there.

**An id a path cannot carry.** Every endpoint that names an entity as `{kind}/{id}` (views and their panel
records and streams, raw documents, history, impact, notes, Studio's inferred Sutra) also takes `~` in place of the id
and the id as the `id` query parameter. Use it for an id with a `/` or `\` (the server refuses them percent-encoded in a
path, as `%2F`, and so do servlet containers), or an id that is `.` or `..`; any id works this way:

```bash
curl -s -G "$B/entities/economy/~/raw" --data-urlencode "id=sl/ash-6" | jq -c .ref     # {"kind":"economy","id":"sl/ash-6"}
curl -s -G "$B/views/economy/~" --data-urlencode "id=sl/ash-6" | jq -c .ref
```

`~` without an `id` parameter is the id `~` itself. The console and the Python client switch to this form by
themselves when an id needs it.

**The business date.** `GET /business-date` answers `{current, selected, live, previous, calendar, zone}` (and `knownAt` when one
is asked) for the date the request names with `X-Drishti-As-Of` or `?asOf=`, and `X-Drishti-Known-At` or `?knownAt=`; a weekend or
holiday rolls back to the previous business day, and a future date or one before the history window is `400 DRS-4003`. Every read
below follows it; the rules are in [Which day: the business date](INTEGRATION_GUIDE.md#35-which-day-the-business-date).
BI's tables and layers read the calendar date asked, with no roll-back (each date is its own partition: a holiday or a weekend is read as
itself); a future date or one before the history window is still refused.

| Method | Path | Does |
|---|---|---|
| `GET` | `/business-date` | the business date the request names: `{current, selected, live, previous, calendar, zone}` (and `knownAt`) |

**The API's version.** The routes under `/api/v1` carry one version, `major.minor`, reported by `GET /api/v1/version` (open, so it can be asked before
any sign-in) and as `api` in `GET /public/about`. A **minor** step only adds (a route, a field, a code); a client written for an earlier minor of the same
major keeps working. A **major** step may remove or change, and ships beside the older major's routes for as long as `minSupported` says. A client
declares the range it supports and compares: the console does it at start (`core/api_compat.py`: it supports API 1.0 to 1.99) and **refuses to start
against a server outside that range, with one line**, for example `[FAIL] the server at http://s:18480 speaks API 2.0, newer than this console
supports (API 1.0 to 1.99): use the console of the server's release, or upgrade this console`; a server that is away is not a refusal (the console may
start first), and the console's watch checks again at every probe (Admin → Health shows `api` and `apiProblem`; `GET /readyz` is `503`, so a load
balancer sends no traffic to a console whose server it cannot speak to). A server that answers no `api` is refused
the same way. `backend.require_compatible_api: false` (`DRISHTI_CONSOLE_REQUIRE_API=false`) skips the start check.

## 2. Entities, views, search and administration

### 2.1 Command line and type-ahead

| Method | Path | Notes |
|---|---|---|
| `POST` | `/command` | body `{"text": "ECON ECON-CAN <GO>"}` → `{"ref": {"kind", "id"}, "mnemonic"}`; `400 DRS-4001` if the text cannot be read; `403` if the caller may not open the kind |
| `GET` | `/command/suggest?q=&limit=` | as-of. Up to `limit` suggestions (default `drishti.commands.suggest-limit`, 25; at most 50), filtered to kinds the caller may open. For a caller with [field masks](INTEGRATION_GUIDE.md#field-masks), each entity's `title` and `subtitle` are its view title as the caller sees it (`Rates · Interest rate swap (fixed/float) · •••`), and an entity is offered only when the text typed is in its id or in that subtitle. With `partial=true` the answer is `{suggestions, failed: [{source, reason}]}`: when `q` names a kind the caller may open, `failed` lists the sources whose listing of it is not whole, with why, as a search does |
| `GET` | `/command/history` | your recent commands, newest first (the up arrow on the command line): a JSON array of strings; an embedded host never writes it |
| `GET` · `PUT` | `/command/aliases` | your aliases, short words for longer commands: `{"CANADA": "ECON ECON-CAN"}`. `PUT` replaces the whole set with the body; a word that is a mnemonic or a pack code is refused. Never open to a personal API token (`token-never`) |
| `GET` | `/functions` | Functions, `FUNC <GO>` ([ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)): every command the caller can use, by pack: `{total, packs[{name, code, title, commands[{code, kind, label, description, example}]}]}`. Only commands that are on, of packs active for the caller, of kinds the caller's roles open; packs with none are left out; nothing of the switches (administrators read those at `/admin/commands`). Any signed-in user, a token too |
| `GET` | `/datamap` | The data map, `DATAMAP <GO>` ([CLI_REFERENCE.md › 20.5 The data map](CLI_REFERENCE.md#205-the-data-map)): `{businessDate, state, built, packs[{name, code, title, description, extends}], kinds[{kind, pack, code, label, title, description, grain, class, computed, count, more, example, failed}], joins[{from, field, to, declaredBy, state, why, rows, filled, values, matched, coverage, partial}]}`. Inferred from the loaded packs' data contracts (`links:`, fields' `link:`, the packs' `graph.fields`); counts and each join's coverage (`matched` of `values` ids name an entity that exists) read from the data in the background (`state`: `counting`, `checking`, `ready`; a join's `state`: `pending`, `checked`, `computed`, `unchecked` with `why`). Only kinds the caller may open, and joins whose two ends they may open. Any signed-in user, a token too |
| `GET` | `/data` | Export data, `EXPORT <GO>` ([DATA_GUIDE.md](DATA_GUIDE.md#6-export-data-download-a-dataset)): the stored datasets the caller may open, `{internalOnlyRefused, datasets[{kind, pack, code, title, description, class, connector, format, table, dated, columnCount, internalOnly, refused, dates, first, last}]}`. Off with the edition's `DATA` word (`404 DRS-4023`) or `drishti.data-view.enabled` (`403 DRS-5002`). Any signed-in user, a token too |
| `GET` | `/data/{kind}` | one dataset's facts, `columns[{name, type, description}]` less the caller's masked ones (`masked`: how many are left out) and `dates` (every date it holds); `404 DRS-1002` for a kind no pack stores, `403` for one the caller may not open |
| `GET` | `/data/{kind}/count?date=&columns=&where=` | a selection's row count before download: `{date, columns, lines, words, sql, pushdown, rows, total, complete, bytes, gzipBytes, read}`; `where` repeated, one filter line each (`REGION_NAME = Africa`, `GDP_USD_BN > 1000`; the operators are in DATA_GUIDE section 6.2); `complete: false` when `drishti.data-view.count-budget` ran out (*at least*). `400 DRS-5001` for a line it cannot read or a column the dataset lacks, `403 DRS-5002` for a filter on a masked column, `400 DRS-4003` for a date the dataset does not hold |
| `GET` | `/data/{kind}/rows?date=&columns=&where=` | the selected rows of the day as JSON Lines, gzip-compressed (`application/gzip`, `<kind>_<date>.jsonl.gz`), streamed and never held whole; pushed down to the connector's column read where it can; masked columns left out; an internal-only dataset refused where the edition or `drishti.data-view.internal-only-download` says so (`403 DRS-5002`); audited (`data.download`: dataset, date, selection, rows) |

The command is what the console's command line sends when you press Enter. The mnemonic (`ECON`) is mapped to
a kind (`economy`); the id is matched against the configured id patterns. `<GO>` is optional.

```bash
curl -s -X POST $B/command -H 'Content-Type: application/json' -d '{"text": "ECON ECON-CAN <GO>"}'
```

```json
{"ref":{"kind":"economy","id":"ECON-CAN"},"mnemonic":"ECON","list":null,"matched":null,"pack":null,"history":null}
```

Type-ahead: each suggestion is either a mnemonic (`id` is null) or an entity. `complete` is the text to put
in the command line when the user picks it.

```bash
curl -s "$B/command/suggest?q=econ&limit=3" | jq -c '.[]'
```

```
{"type":"mnemonic","mnemonic":"ECON","kind":"economy","id":null,"title":"ECON","subtitle":"Economy","complete":"ECON "}
{"type":"recent","mnemonic":"ECON","kind":"economy","id":"ECON-CAN","title":"ECON-CAN","subtitle":"Economics · Economy","complete":"ECON ECON-CAN"}
{"type":"entity","mnemonic":"ECON","kind":"economy","id":"ECON-ABW","title":"ECON-ABW","subtitle":"economy · macro-store","complete":"ECON ECON-ABW"}
```

Entities the caller opened recently (per `X-Drishti-User` or token subject) are offered first.

### 2.2 Views

| Method | Path | Notes |
|---|---|---|
| `GET` | `/views/{kind}/{id}` | as-of. The `ViewModel`, with the caller's [field masks](INTEGRATION_GUIDE.md#field-masks) (`"text":"•••"`); `404 DRS-1001` (no such entity), `404 DRS-1002` (no source serves the kind), `502 DRS-1003` (source failed), `504 DRS-1004` (source timed out); `403 DRS-5002` if the caller may not open the kind |
| `GET` | `/views/switched-off/{kind}` | The source systems switched off that feed the kind (`{kind, excludes[]}`): the console opens a link to a record of one of them as a plain "source X is switched off" page. |
| `POST` | `/views/{kind}/{id}/ask` | Ask about this page, optional and off by default. Body `{question, locale?}`; answer `{answer, sources[]}` (plain text). `404 DRS-4007` when Ask is off globally or for the page's pack, `502`/`504 DRS-4008` when the model endpoint fails or is slow, `429 DRS-4009` over the per-user rate, `400` for an empty or too long question, `403 DRS-5002` as the view. See [Ask about this page](#ask-about-this-page) |
| `GET` | `/views/{kind}/{id}/explain` | as-of. About this page, layers 3 and 4 ([design](RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help)): where the data came from and why the page looks as it does, for exactly what the caller sees. Query `panel` (narrows to a panel of the view, else `404 DRS-4006`) and `generation` (the generation your page shows; a newer one on the server adds `"newer":true`). Same rules as the view: `403 DRS-5002`, `404 DRS-1001`, `400 DRS-4003`. See [Explaining a view](#24-explaining-a-view) |
| `GET` | `/viewmodel/schema` | The JSON Schema (draft 2020-12, `application/schema+json`) of the `ViewModel`, its panels' `data` and the live stream's frames (`$defs.Frame`), generated from the server's own records. Read only. See [VIEWMODEL.md section 9](../architecture/VIEWMODEL.md#9-the-json-schema) |

Opening a view also records it in the caller's recent list. A view is formatted for display: every value
comes as text with a tone, so all clients show `−1,403,091` the same way.

```bash
curl -s $B/views/economy/ECON-CAN | jq -c '{ref, mnemonic, title, strip: .strip[0:2], provenance, timings}'
```

```json
{"ref":{"kind":"economy","id":"ECON-CAN"},"mnemonic":"ECON","title":{"pill":"Economics · Economy","id":"ECON-CAN","with":null},"strip":[{"label":"Economy","text":"Canada","path":"$.NAME"},{"label":"Region","text":"North America","path":"$.REGION_NAME"}],"provenance":{"layout":"Sutra economy v1 + inference","fingerprint":"3878…d028","source":"macro-store","generation":0,"fetchedAt":"2026-12-06T04:20:44.666590118Z","live":false,"businessDate":"2026-12-04","updatedAt":"2026-12-06T04:18:57.315Z","staleAfter":null,"stale":false,"sutra":"economy","masked":0,"maskedPanels":[]},"timings":{"fetch":1.44,"layout":3.29,"links":2.44,"bind":6.08,"total":13.25}}
```

List the panels:

```bash
curl -s $B/views/economy/ECON-CAN | jq -c '.panels[] | {id, kind, title, key, area}'
```

```
{"id":"geography","kind":"map","title":"Where it is","key":null,"area":"main"}
{"id":"growthPath","kind":"line","title":"Real GDP growth, % a year","key":"F2","area":"main"}
{"id":"sectors","kind":"hbar","title":"Output by sector, % of GDP","key":"F3","area":"right"}
{"id":"gdpPath","kind":"line","title":"GDP, USD bn","key":"F4","area":"main"}
{"id":"source","kind":"kv","title":"Data source and licence","key":null,"area":"right"}
{"id":"built","kind":"provenance","title":"How this view was built","key":null,"area":"main"}
{"id":"refs","kind":"links","title":"Linked entities","key":null,"area":"right"}
```

The full shape is in [The ViewModel in detail](#229-the-viewmodel) and, as a contract, [VIEWMODEL.md](../architecture/VIEWMODEL.md).

A page of language level 1.4 also reads `args.<id>=<text>` (its arguments), `chrome=full|bare|embed|print` and `overlay=<id>` from the address, on every route that builds a view
(`400 DRS-5001` for a chrome or overlay that cannot be meant): [VIEWS_GUIDE.md](VIEWS_GUIDE.md#3-what-a-request-asks-of-a-page).

`?sutra=<name>` draws the view with another Sutra of the entity's kind (the newest version; `400 DRS-5001` for one of another kind):
`GET /api/v1/views/lei-group/ALL?sutra=lei-browse`. `?design=<id>` draws it with one of the caller's own Designs (the
Sutra designer's saved page, [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#331-the-sutra-designer-customize-describe-outline-and-grid)): only the owner's
(`404 DRS-5006` for anyone else's), and only of the entity's kind (`400 DRS-5001`). Events and child panels take it too.

### 2.3 Events and child panels (Sutra Next)

A Sutra Next screen's clicks are evaluated on the server, as the caller ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#sutra-next-fragments-events-children-sources-layout-and-forms) sections 7, 8).
A wired panel carries `wire` (`emits`, `children` with `place` and `show`, `source`, `parent`, and `waits` while it waits); a
clickable row or bar carries `ev`, its place in the panel's data. A click is `POST /api/v1/views/{kind}/{id}/events`:

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  "$B/views/lei-group/ALL/events?sutra=lei-browse" \
  -d '{"panel":"groups","event":"open","row":0,"selections":[]}'
```

```json
{"selection": {"panel": "groups", "event": "open", "token": "tok_…", "payload": {"id": "<LEI>", "ref": "US"}},
 "panels": [{"id": "picked-group", "...": "..."}],
 "children": [{"parent": "groups", "group": 0, "place": "detail-right", "show": "on-select", "hidden": false, "panels": [{"id": "picked-group"}]}],
 "cleared": []}
```

A form panel is sent with `POST /api/v1/views/{kind}/{id}/panels/{panel}/form`, body `{trigger, values}` (`trigger` is `submit` or `cancel`): the server checks the form and runs its effects as the caller, and answers Core's one answer with Drishti's notice and the page to open next. A refused form is a `200` with its problems, shown at their fields; a body with no trigger is `400`; `403 DRS-5002` as the view.

`payload` is what the caller saw (a masked field `•••`); `panels` are only those that read the event; `cleared` the panels whose own
selections the click made stale. Send every `token` you hold in `selections` with the next click, and as `sel` to
`GET /api/v1/views/{kind}/{id}/panels/{panel}/children?sel=tok_…` (a panel's groups, lazily; `hidden` when its parent has no
selection). A token resolves only for the person it was issued to, on the same screen, while it lives (`drishti.views.selection-ttl`,
30 minutes, renewed on use); otherwise `403 DRS-5002`. A panel, event or row the screen does not have is `400 DRS-5001`. Tokens are
held by the node that issued them. Controls travel as `ctl.<id>` query parameters, as for the view.

| Method | Path | Does |
|---|---|---|
| `POST` | `/views/{kind}/{id}/events` | a click `{panel, event, row, selections}`: `{selection, panels, children, cleared}` |
| `POST` | `/views/{kind}/{id}/panels/{panel}/form` | a form panel's `{trigger, values}`: the one form answer |
| `GET` | `/views/{kind}/{id}/panels/{panel}/children?sel=` | a panel's groups for the selections held, lazily |

### 2.4 Explaining a view

`GET /views/{kind}/{id}/explain` answers *can I trust this page, and why does it look like this* (the data behind the
[About this page](RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help) drawer: [how a user reads it](USER_GUIDE.md#about-this-page), [how it works inside](RACHANA_REFERENCE.md#about-this-page-end-to-end)). It rebuilds the view for the caller, with the same field masks, the
same right to open kinds and the same restricted links, and derives the answer from that, so it tells nothing the view does not:
a masked field's value is in no part of it, and a panel the caller may not open is named only by its title and the kind of
entity it names. Every block is omitted when empty; answers are cached per user, page and generation for
`drishti.explain.cache-ttl` (60 s; `/admin/caches` purges them). Nothing is computed while a view is built.

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" $B/views/economy/ECON-CAN/explain | jq -c '{data, layout: (.layout | {label, sutra, candidates, noData, masked, noAccess})}'
# captured on the demo lakes (abridged):
# {"data":{"source":"world-economy","generation":3,"businessDate":"2026-11-27","current":true,"live":false,"stale":false,"health":"up",
#          "linked":{"fetched":1,"pending":0,"denied":0,"budgetMs":40}},
#  "layout":{"label":"Sutra economy v1","sutra":{"name":"economy","version":1,"pack":"world-economy","priority":10,
#            "where":null,...},
#            "candidates":[{"name":"economy","where":null,"result":"true","chosen":true}]}}
```

| Block | Fields |
|---|---|
| `ref`, `mnemonic`, `locale`, `generation`, `newer` | the page; `newer` is present (true) only when the server holds a newer generation than `?generation=` |
| `about` | the pack's words, rendered over the document the caller may see (a field masked for them reads `•••` in `text`): `pack` (`name`, `title`), `kindTitle`, `text`, `sutraDescription` (the Sutra's `description` as written, never evaluated) and `panels` (`id`, `title`, `description`). Authored in the pack's `config/about.yaml` ([pack guide](BUILD_GUIDE.md)); absent when neither the pack nor the Sutra wrote anything |
| `data` | `source`, `generation`, `fetchedAt`, `businessDate`, `current`, `live`, `updatedAt`, `staleAfter`, `stale`, `health` (`up`, `degraded`, `suspended` or `down`: the state the health board holds for the connector that serves the page; [LIFECYCLE.md section 7](../architecture/LIFECYCLE.md#7-health-and-stats)) and `linked` (`fetched`, `pending`, `denied`, `budgetMs`) |
| `layout.sutra` | the Sutra chosen: `name`, `version`, `priority`, `where` (its source text), `description` (the author's plain text) |
| `layout.candidates` | every Sutra of the kind in priority order, **the chosen one included** (`chosen: true`; a view that no Sutra matched has none and is inferred), each with its `where` and `result`: `true`, `false`, `error`, or `masked` (the answer depends on a field the caller may not see, so it is not told; the chosen Sutra's own `where` is already in `layout.sutra`) |
| `layout.label`, `fingerprint`, `inferred`, `inferredPanels` | how the layout was built, and the panels inference added |
| `layout.noData`, `errors` | panels with nothing to show (`why`: `missing`, `null`, `empty list`, `masked`, `no values`, `no data`; and the `path` looked at) and panels that failed |
| `layout.masked` | fields shown as `•••` for the caller: `key` (document path), `label`, `panels` |
| `layout.noAccess` | panels the caller may not open: `title` and `kind` only |
| `next` | `keys` (the view's function keys, links restricted) and `panelKinds` (kinds of the panels the caller can see) |
| `timings` | `view` and `explain`, milliseconds |

The explain answer carries `"ask": {"enabled": true|false}`: whether the box may be drawn for the page's pack.

#### Ask about this page

`POST /views/{kind}/{id}/ask` with `{"question": "…"}` answers `{"answer": "…", "sources": ["this page's context", "the glossary (5 entries)", "the pack guide"]}`.
It is off unless an administrator sets `drishti.explain.ask.enabled` and lists the page's pack. The server builds the prompt from the
caller's own explain answer (so field masks are already applied: a masked value is never sent), the glossary and the pack's guide
text, and nothing else; labels only unless `values: shown`. The model gets no tools. Limits are per user (`DRS-4009`). Questions are
recorded in the access log (action `ask`); answers are not stored. Settings: [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiexplainask--ask-about-this-page-optional-off-by-default).

The explain answer also carries `glossary`: an entry for each field the page shows, `[{key, label, shownIn[], term, means, origin}]` (`origin` says where the words came from: `core:vocabulary.rate` is the built-in vocabulary, a pack's own entry names the pack). For authors, the same card for a design in the Build workbench is `GET` and `PUT /builder/designs/{id}/about` and `POST .../about/preview` ([Designs](#designs-your-work-kept-on-the-server)); the design is [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#api). The pack's own text problems (`DRS-2040` to `DRS-2044`) are load problems, listed by `GET /sutras/problems`; they never fail an explain call.

### 2.5 Raw documents, history and impact

| Method | Path | Notes |
|---|---|---|
| `GET` | `/entities/{kind}/{id}/raw` | as-of. `{ref, provenance, data}`: the document as the source produced it (F9 in the console). Fields listed in `drishti.security.redact` read `•••` unless the caller has `raw` |
| `GET` | `/history/{kind}/{id}?days=30` \| `range=3M` \| `from=&to=` `[&fields=&diff=true&knownAt=&order=asc\|desc]` | as-of (the date box is the default end). The entity over the business days it has data ([history queries](#26-history-queries-an-entity-over-time)): one row per day, its top-level fields, what changed from the day before, the headline numbers for market kinds. `/history/{kind}/~?id=` for an id a path cannot carry. Masked per row |
| `GET` | `/history/{kind}/{id}/diff?from=&to=&fromKnownAt=&toKnownAt=` | what changed between two points. `to` defaults to the request's as-of; `from` to the business day before `to`. At most 2,000 changes (`truncated: true` beyond) |
| `GET` | `/impact/{kind}/{id}` | as-of. F8: what depends on the entity, grouped by level and kind. With [field masks](INTEGRATION_GUIDE.md#field-masks): entities tied in only through a masked field are left out; a masked measure (`measure`) and its group's `total` read `•••` |

Raw:

```bash
curl -s $B/entities/economy/ECON-CAN/raw | jq -c '{ref, provenance, data: (.data | {ECONOMY_ID, NAME})}'
```

```json
{"ref":{"kind":"economy","id":"ECON-CAN"},"provenance":{"source":"macro-store","generation":0,"fetchedAt":"2026-12-06T04:20:44.761080145Z","live":false,"businessDate":"2026-12-04"},"data":{"ECONOMY_ID":"ECON-CAN","NAME":"Canada"}}
```

History — what changed in the economy since yesterday:

```bash
curl -s $B/history/economy/ECON-CAN/diff | jq -c '{from: .from.businessDate, to: .to.businessDate, added, removed, changed, first: .changes[0:2]}'
```

Each change has `kind` `added`, `removed` or `changed`; `delta` is set for numbers. Each side (`from`, `to`)
carries its `businessDate`, `knownAt` and `provenance`. Two explicit dates:

```bash
curl -s "$B/history/economy/ECON-CAN/diff?from=2026-09-28&to=2026-09-29" | jq -c '{from: .from.businessDate, to: .to.businessDate, changed}'
```

To see a restatement — what we knew about 29 September at 18:00 versus now — fix the date and vary "known at":

```bash
curl -s "$B/history/economy/ECON-CAN/diff?from=2026-09-29&to=2026-09-29&fromKnownAt=2026-09-29T22:00:00Z" | jq '.changed'
```

### 2.6 History queries: an entity over time

`ECON ECON-CAN 30 <GO>` reads this endpoint ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time)). The range is one of:

* `days=N`: the last N business days on which the entity has data, ending at the date box (`X-Drishti-As-Of`) or `to`;
* `range=`: `30D`, `2W`, `3M`, `1Y` (every business day of that span), `YTD`, `MTD`, `QTD`;
* `from=yyyy-mm-dd` and optionally `to=yyyy-mm-dd`.

`fields=GROWTH,INFLATION` keeps only those columns; `diff=true` adds each row's changes against the row before (as `/diff` gives them);
`knownAt=<ISO-8601>` reads every day as the store stood then (Delta Lake and Iceberg; others answer `DRS-1007`); `order=desc` gives the
newest row first (the default is oldest first).

```bash
curl -s "$B/history/economy/ECON-CAN?from=2026-09-28&to=2026-09-30" | jq -c '{shape, window: .window.mode, rows: [.rows[] | {date, growth: .values.GROWTH, changed}]}'
```

The whole answer, field by field, is the contract in
[DATA_ARCHITECTURE.md › History queries: an entity over time, section 8](../architecture/DATA_ARCHITECTURE.md#8-the-json-contract); the testkit's
`testing/drishti-testkit/src/main/resources/history/equity-EQ-CSCA-3M.json` (market shape) is
an example of it. In short: `window` (`asked`, `from`, `to`, `days`, `mode` `data-days` \| `calendar` \| `between`, the `baseline` day
compared with, the business days with no data in `missing`), `columns` (`path`, `label`, `type`, `format`, `masked`, `key`), `parts`
(top-level lists and objects, shown as counts), `chart`, `rows` (`date`, `values`, `display`, `parts`, `changed`, `changes`,
`versions`, `restated`, `generation`, `source`, `deleted`), `summary` (market kinds: `last`, `first`, `change`, `changePct`, `high` and
`highDate`, `low` and `lowDate`, `range`, `average`), `partial` and `problems` (days a connector could not read in time: `DRS-1014`),
`truncated`, `dataVersion` and `cache` (`miss`, `hit`, `off`).

Every day's document is redacted for the caller before anything is computed from it: a masked field reads `•••` on every row, is
`masked: true` in `columns`, is never in `changed` and is not in `summary`. The kind's pack shapes the answer with its `history:` block
([BUILD_GUIDE.md](BUILD_GUIDE.md)); the limits are `drishti.history.*` ([CONFIGURATION.md](../admin/CONFIGURATION.md)). Errors: `DRS-1012` (the
kind keeps no daily history here), `DRS-1013` (no data in the range), `DRS-1014` (no day read in time), `DRS-4021` (range too large),
`DRS-4022` (a range that cannot be read), `DRS-1001` (no such entity).

Impact — what depends on an economy:

```bash
curl -s $B/impact/economy/ECON-CAN | jq -c '{groups: [.groups[0:2][] | {level, kind, mnemonic, first: .items[0].ref, hidden}], elapsedMs}'
```

```json
{"groups":[{"level":1,"kind":"counterparty","mnemonic":"CPTY","first":{"kind":"counterparty","id":"CP-CASCADIA"},"hidden":0},{"level":1,"kind":"economic-forecast","mnemonic":"FCST","first":{"kind":"economic-forecast","id":"FCST-CAN-WEO"},"hidden":0}],"elapsedMs":2969.93}
```

Level 1 is what refers to the entity directly; level 2 is what those roll into. Each item is
`{ref, via, measure}`. Kinds the caller may not open are not listed, only counted in `hidden`.

### 2.7 Structured search

| Method | Path | Notes |
|---|---|---|
| `GET` | `/search?q=` | as-of. `q` is `<MNEMONIC or kind> [where <condition>] [order by <field> [asc\|desc]] [limit n]`. Default limit 100, maximum 1000. `400 DRS-4004` if `q` cannot be read; `403` if the caller may not open the kind |
| `GET` | `/search/csv?q=` | the same as CSV for spreadsheets: `kind,id,title`, then the columns' labels; values unformatted; formula-like text prefixed with `'` |
| `GET` | `/search/jsonl?q=` | the same as JSON Lines (`application/jsonl`, [DATA_GUIDE.md](DATA_GUIDE.md#2-data-formats-json-lines-is-the-standard)): one entity a line, keyed as the CSV's header (`kind`, `id`, `title`, the columns' labels), values typed; forwarded across a cluster as the CSV is |
| `GET` | `/search/compare?q=&from=&to=` | the search on two business dates: the later date's entities, each column as `{from, to, delta}` (delta for numbers), entities on one date only marked `added` or `removed` |

The condition runs on each document *as the caller may see it* ([field masks](INTEGRATION_GUIDE.md#field-masks)), so a masked field
cannot be probed: a condition on it is never true, ordering by it does not order.
`order by` sorts numbers by value and text ignoring case, numbers before text, and entities without the field last
in either direction; equal values are ordered by id, so `limit` keeps the same rows on every store and every run.
Without `order by`, rows come in id order.
Numbers accept `k`, `m` and `bn` (or `b`) suffixes (`1m` = 1,000,000). URL-encode `q`; `curl -G --data-urlencode` does it for you:

```bash
curl -s -G $B/search --data-urlencode "q=ECON where GDP_USD_BN > 1000 order by GDP_USD_BN desc limit 3" \
  | jq -c '{kind, condition, orderBy, descending, limit, columns, labels, rows: .rows[0:1], scanned, matched, partial, failed, elapsedMs}'
```

```json
{"kind":"economy","condition":"$.GDP_USD_BN > 1000","orderBy":"$.GDP_USD_BN","descending":true,"limit":3,"columns":["$.GDP_USD_BN","$.NAME","$.ISO3","$.REGION_NAME","$.INCOME_NAME","$.GDP_PER_CAPITA","$.GROWTH","$.INFLATION","$.UNEMPLOYMENT","$.DEBT_TO_GDP"],"labels":{"$.GDP_USD_BN":"Gdp USD bn","$.NAME":"Name","$.ISO3":"Iso3","$.REGION_NAME":"Region name","$.INCOME_NAME":"Income name","$.GDP_PER_CAPITA":"Gdp per capita","$.GROWTH":"Growth","$.INFLATION":"Inflation","$.UNEMPLOYMENT":"Unemployment","$.DEBT_TO_GDP":"Debt to gdp"},"rows":[{"ref":{"kind":"economy","id":"ECON-USA"},"title":"ECON-USA","values":{"$.GDP_USD_BN":30769.7,"$.NAME":"United States","$.ISO3":"USA","$.REGION_NAME":"North America","$.INCOME_NAME":"High income","$.GDP_PER_CAPITA":90026.5,"$.GROWTH":2.16138,"$.INFLATION":2.94953,"$.UNEMPLOYMENT":4.198,"$.DEBT_TO_GDP":124.4}}],"scanned":213,"matched":21,"partial":false,"failed":[],"elapsedMs":14.74}
```

`scanned` is how many documents were read, `matched` how many passed, and `partial: true` means the answer may
be missing rows: the scan limit was reached, or a source could not be read completely. `failed` names each source
that failed or did not answer in time, and why (any entry makes the search partial). A failing source never
looks like "nothing matched":

```json
"scanned":0,"matched":0,"partial":true,
"failed":[{"source":"world-economy","reason":"economy 2026-09-30 cannot be read: the native Delta engine does not decompress BROTLI Parquet pages (it reads Snappy, ZSTD, GZIP, LZ4, LZ4_RAW and uncompressed); rewrite the date with Snappy or ZSTD (tools/lake/maintain.py relayout --force --dates <date>)"}]
```

The reason is the connector's own when it says what to do (an unsupported codec, a day with unreadable lines);
otherwise only the kind of failure (`failed (SQLException; the server log and Admin → Health say more)`), since
driver and I/O messages can carry host names and paths; `did not answer within 3000 ms` for a timeout.
When nothing was read because no source holds the kind on the business date (a date not loaded yet, or before the
first), the answer adds `noData` with that date and the newest date a source holds, so a caller can offer it:

```json
"scanned":0,"matched":0,"partial":true,"failed":[],
"noData":{"businessDate":"2026-08-03","latestDate":"2026-10-16"}
```

`/search/compare` is partial when either date is, with both dates' `failed`. A condition that does not parse:

```bash
curl -s -G $B/search --data-urlencode "q=ECON where GROWTH >"
```

```json
{"type":"about:blank","title":"bad search","status":400,"detail":"DRS-4004 the condition ends early: something is missing after '>' (for example mtm > 1m)","instance":"/api/v1/search","code":"DRS-4004"}
```

Field names are read in any case (`gdp_usd_bn` is `GDP_USD_BN`). A field no entity of the kind has is
`400 DRS-4004 no economy has a field 'nosuchfield'; did you mean …?` (names are checked against the kind's columns and
key fields, then the documents the search read; when the scan was partial a name it did not meet is not reported). A
`limit` outside 1 to 1000 is `400 DRS-4004 limit must be a whole number from 1 to 1000, not '0'`.

The condition language is Rachana-EL; see [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md).

When the kind's pack opts its results into Pivot (`pivot:` in `pack.yaml`), the answer also carries `"pivot"`:
`{"source": "<kind>", "fields": [...], "view": {...}}`, the pivot engine's source, the fields on offer and the view it opens with (the
pack's arrangement). For other kinds `"pivot"` is `null`.

### 2.8 Search by form (`/forms`)

The same search as the console's `FORM <pack>` page. The server describes a kind's form and compiles criteria to a command of the search
grammar; the command is then run by `GET /search`, so masks, kinds per role, packs per user and sample-pack visibility apply as for any search.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/forms/{pack}?kind=&kindsOnly=` | The form of a pack's kind (the first kind you may open when `kind` is left out): `{pack, code, title, kinds[{kind, mnemonic, label, declared}], kind, mnemonic, form{kind, calendar?, inferred, fields[]}}`; `kindsOnly=true` answers `{pack, code, title, kinds[]}` only, reading no data (the forms home lists every pack's kinds this way). A field is `{path, label, type, operators[], default?, order?, group?, help?, required?, hidden?, values?[], indexed}`. `indexed` is true when the kind's source keeps the field as a column; the others are read from the documents ("slower: not indexed"). A pack without a `form:` for the kind gets fields inferred from its search columns, the Sutra's match fields and strip fields (`inferred: true`). `400` when the pack is not switched on for you, `403 DRS-5002` when you may open none of its kinds |
| `POST` | `/forms/{pack}/{kind}/compile` | Body `{criteria[{path, op, value?, value2?, values?[], case?}], orderBy?, descending?, limit?}` answers `{command}`, for example `ECON where (GDP_USD_BN >= 100 and GDP_USD_BN <= 500) and REGION_NAME = 'Africa' order by GDP_USD_BN desc limit 50`. A criterion with no value is left out. `400 DRS-4004` for a field not in the form, an operator its type lacks, or a value that cannot be read (the message says which); `400 DRS-4010` for a refused regular expression |
| `POST` | `/forms/check` | the server checks a form's draft as people type (read-only, writes nothing; a read for a token). Body `{sutra, panel, values, checked[field…], carried{field:{…}}, step, design?, auto?[field…]}`: the form is found from the Sutra (or the person's own Design) on the server; `today` is the business date, as at save and the client sends no rule. Answers `{issues[{field, message, severity}], computed{field:value}, hints[{label, step, value, of, percent, over, text}], typed{field:value}}`: `issues` are the form's checks, `computed` every `=expression` default worked out again for the `auto` fields, `hints` evaluated and worded, `typed` each value as the server reads it (a number, true or false, text) |

Operators by type: `text` equals, contains, starts, regex (with `case: true` to match case); `number` and `amount` `=`, `between`, `>`, `<`,
`>=`, `<=` (values may be `250k`, `1.5m`, `2bn`); `date` on, between, relative (`last 5 business days`, `next 3 business days`, `last 30 days`,
`this week`, `month to date`, ...on the pack's calendar), before, after; `enum` and `id` in (a list, or for ids a pasted list, with `*` as a wildcard);
`bool` is (`true` or `false`).

The grammar gained two functions for regular expressions, usable in any search: `matches(field, 'pattern')` (ignores case) and
`matchesCase(field, 'pattern')`, and the infix `field matches 'pattern'`. They run on a linear-time engine (a Thompson NFA, so no pattern
can take exponential time): classes, groups, alternation, `* + ? {n,m}`, `^`, `$`, a leading `(?i)`. Back-references, look-around, atomic
groups, possessive quantifiers and `\b` are refused with `DRS-4010`, as are patterns over 200 characters or whose expansion passes 4,000 steps;
a value is cut to 8,192 characters and a match that takes over 50 ms is `DRS-4011`. The caps are the system properties
`drishti.search.regex.max-pattern`, `.max-program`, `.max-input` and `.timeout-ms`. The form's other limits are
`drishti.search.form.max-values` (500, an `in` list), `.max-inferred-fields` (14), `.enum-max` (12), `.sample-rows` (200) and `.enum-scan-rows` (1,000: how many rows of a kind are read to find the values of a dropdown, up to the search's own limit).

### 2.8a Live tables and blotters (`/rdp`)

One engine behind every blotter and every FORM result: Rachana's live tables on the Data Protocol; the declarations, the merge by key and
version, the edit gate and the write path are in [Live results and blotters](USER_GUIDE.md#the-api).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/rdp/tables` | the tables the caller may read |
| `GET` | `/rdp/links` | where a record of a kind opens, for this caller (Data Protocol 4.1): `{links: 1, version, base, signIn, kinds: {kind: {address, title}}}`, only the kinds the caller may open; `address` is a template of `{base}` and `{id}`, from `drishti.links.entity` (or `drishti.links.kinds.<kind>` for a kind that opens in another system: the address may then begin with `https://`) over `drishti.links.base`; `ETag` (the version), `Cache-Control: private, max-age=300`, `304` for a matching `If-None-Match`; named as `links` in the base document |
| `GET` | `/rdp/tables/{name}` | the schema for the caller: columns (masked ones marked; `ref: {kind}` on a column whose values name a kind the caller may open), key, `rowVersion`, `view`, `live`, `write` (what they may change, with the rules) or `readOnly` (why not), the profile (`kind`, `links`), `tray`, `excludes` |
| `POST` | `/rdp/tables/{name}/query` | a page: `columns`, `filter` (a filter tree), `sort`, `limit` (at most 5,000), `offset`, `group`; `{columns, values, total, version}` |
| `POST` | `/rdp/tables/{name}/write` | `{id, op, key, basedOn, set, from, reason}`; `{change, state, message}`; `403 rdp.write.forbidden` read-only (with why, audited), `409 rdp.write.conflict` a stale version, `422 rdp.write.invalid` a field rule |
| `POST` | `/rdp/tables/{name}/detail` | a chart's level of detail of the table: `{form: m4\|bins, x, y?, from?, to?, buckets?, bins?, filterModel?, quickFilter?, date?}` → at most four points per pixel column (`m4`) or one count per bin (`bins`), computed on the server after rights and masks. See [23.2](#232-server-rows-for-an-elements-grid-and-chart-level-of-detail) |
| `GET`, `POST` | `/rdp/changes` | server-sent events of a table: `msg` (a patch) and `gap`; `table`, `after`, `filter`, `window`, `everyMs` (or `conflate: {everyMs}` in a POST body: the newest row per key each interval; the console asks for `rupaka.live.min_interval_ms`). A reader that falls `drishti.live.changes-queue` frames behind is sent one `gap` and the stream ends: read the table again. With `Accept: application/vnd.apache.arrow.stream` (ranked above `text/event-stream`) the same changes as Arrow frames: `u32` length (little-endian), `u8` type (1 schema, 2 upsert, 3 delete-keys, 4 heartbeat, 5 reset, 6 event as JSON), body; a batch body is a `u32` header length, a JSON header (`id` = the SSE `id:`, `op`, `part`, `parts`, and on part 0 the change without its rows) and one Arrow IPC message read against the last schema of its slot (`rows` or `keys`); masks as `<name>$masked` columns. A stream quiet for 15 s gets a heartbeat (`: hb` on the SSE form, an empty type-4 frame on the Arrow form). JSON stays the default |
| `POST` | `/rdp/changes/{sub}/window` | the rows a windowed stream sends: `{keys, top}`; the stream's owner only |
| `GET` | `/rdp/searches` | a search as a query on a table (a FORM's result, the search page's): `q`; `{table, query, live, page, search}`, on the caller's business date |
| `GET` | `/rdp/kinds/{word}` | the table of a kind (`CRV <GO>`): `word` is its mnemonic or name; its module's declaration, else the default made from its contract |

### 2.9 Pivot of a table, a page's table or a search's matches

Pivot is the pivot engine ([Pivot engine](#23-pivot-engine-apiv1pivot), [PIVOT.md](rupaka/PIVOT.md)): a table or ladder whose Sutra says
`pivot:` carries `data.pivot.source` (`panel/<kind>/<panel>/<id>`, the panel's own rows) and a search whose kind's pack says `pivot:`
carries `"pivot": {"source": "<kind>", "fields": [...], "view": {...}}`. `POST /api/v1/pivot/query` with that source answers the pivot;
`GET /api/v1/pivot/catalogue?source=` lists its fields and the view it opens with (`defaultView`: the Sutra's or the pack's arrangement).
An author promotes a panel's view to its Sutra with `POST /api/v1/pivot/promote` `{"sutra", "view", "note", "preview"}` (`preview: true`
answers the next version's text and the changes without proposing; with review on the promotion is a proposal, `202`).

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' $B/pivot/query \
  -d '{"source": "panel/economy/groupMembers/ECG-NAC", "rows": ["REGION_NAME"], "values": ["sum(GDP_USD_BN)"]}'
```

### 2.10 Table and model editors

The API of **Build › Tables & models** ([TABLES_AND_MODELS.md section 11](rupaka/TABLES_AND_MODELS.md#11-the-editors)): every answer worked out for the caller.
Reading needs the `bi` power (else `403 DRS-9002`); saving and proposing need `bi-author` or an administrator.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/tables/editor/objects` | the tables, Python-driven tables and models the caller may open: name, title, form, connector, origin (`file` or `item`), status, version; `canEdit`, `scanWarnRows` |
| `GET` | `/tables/editor/object?kind=table\|model&name=` (or `&item=`) | the YAML, the document, the problems at their lines, each key's line, the statement (a table), the build function (a Python-driven table) |
| `GET` | `/tables/editor/sources` | the kinds the caller may open with their columns, the tables with theirs, the roles and Rachana's function catalogue |
| `POST` | `/tables/editor/check` | `{kind, yaml}`, or `{kind, yaml, doc}` (the document written back as YAML, the header kept), `original` the name before the edit → `{ok, valid, yaml, doc, problems: [{level, code, path, line, message}], lines, statement, name, nameFree}` |
| `POST` | `/tables/editor/statement` | `{statement, yaml}`: the Text toggle's statement read onto the table, then checked |
| `POST` | `/tables/editor/preview` | `{kind, yaml, date}`: a table's first rows, `totals` (the pivot engine's sums over every row read), `checks` and `cost`; a model's `measures` with their totals and `addsUp` |
| `POST` | `/tables/editor/access` | `{yaml}`: a model's roles against rows, columns and editing |
| `GET` | `/tables/editor/impact?kind=&name=` | what uses the object |
| `GET` | `/tables/editor/history?item=` | the item's versions |
| `POST` | `/tables/editor/formula` | `{formula}`: `{rachana, notConverted, notes}`: common measure-formula patterns as Rachana, with what could not be converted named |
| `POST` | `/tables/editor/suggest` | `{kind, name, grain}`: a table over a kind with columns from a sample of its documents |
| `POST` | `/tables/editor/save` | `{kind, yaml, item?, workspace?, message?, python?}`: a draft (a BI item of kind `table` or `model`; a Python-driven table's build function as its Python item) |
| `POST` | `/tables/editor/propose` | `{item, note}`: proposed for review (four eyes) |
| `GET` | `/tables/editor/prefs` | the caller's view: `{mode: visual\|yaml\|both, yamlOpen}` |
| `PUT` | `/tables/editor/prefs` | sets it (`422 DRS-9003` for another mode) |
| `GET` | `/tables/editor/python/templates` | the Python-driven table templates |
| `POST` | `/tables/editor/python/notebook` | `{cells}`: a build function and its inputs |
| `POST` | `/tables/editor/python/contract` | `{source, columns}`: the output contract proposed from the code |
| `POST` | `/tables/editor/python/run` | `{yaml, source, date?, timeout?, memory?, inputs?}`: the Python-driven table's **sample run**: each input read as you (a table by name or a model query), the build function run on the compute pool `python`, the rows checked against the table's contract: `{python, ran, columns, types, rows (the first 20), count, inputs[{name, rows, masked}], ms, matches, checks}`; needs `bi-author`; `503 DRS-9074` with the reason where Python does not run (never for a token) |
| `GET` | `/tables/editor/python/runtime` | `{runs, why}`: whether the sample run and the Notebook's cells run on this server |

### 2.11 Live streams

All three are Server-Sent Events (`text/event-stream`). Use `curl -N` (no buffering). Details, event
shapes and reconnection rules are in [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#1-live-updates).

| Method | Path | Events |
|---|---|---|
| `GET` | `/views/{kind}/{id}/stream` | as-of. `view` (the full ViewModel, id `0`), then `frame` (patches, id = sequence), both with the caller's [field masks](INTEGRATION_GUIDE.md#field-masks). For a past date or a non-live source: one `view`, then the stream closes |
| `GET` | `/me/monitors/{name}/stream` | as-of. `hello` `{rows}`, then one `row` event `{kind, id, patches, p99Ms}` per changed entity (strip patches only) |
| `GET` | `/alerts/stream` | `hello` `{user}`, then `notice` events (an alert raised is an inbox row of type `alert`), `switches`, `modules` (what the person may list changed: `{modules[]}`, ids only) and `edit` |
| `GET` | `/health/live` | not a stream: `{streams, topics, frames, p50Ms, p99Ms}` for the whole server |

All three send a comment line `:hb` when quiet (every `drishti.live.heartbeat`, default 15 s, for views;
every 15 s for monitors and alerts). View and monitor streams count against `drishti.live.max-streams`
(default 20000); beyond it a new stream is refused with `400 DRS-5001 too many live streams on this server`.

```bash
curl -s -N $B/views/economy/ECON-CAN/stream
```

You should see (data lines shortened):

```
event:view
id:0
data:{"ref":{"kind":"economy","id":"ECON-CAN"},"mnemonic":"ECON","title":{…},"strip":[…],"panels":[…],…}

event:frame
id:1
data:{"seq":1,"generation":1686,"patches":[{"op":"strip","index":4,"cell":{"label":"Real growth","text":"+1.74%","tone":"pos","emphasis":true,"path":"$.GROWTH"}},{"op":"panel",…},{"op":"provenance",…}],"latencyMs":…,"p99Ms":…}
```

Press Ctrl+C to stop. Snapshot of a past date — one event and the stream ends by itself:

```bash
curl -s -N -H "X-Drishti-As-Of: 2026-09-29" $B/views/economy/ECON-CAN/stream | head -c 300
```

The server-wide live figures:

```bash
curl -s $B/health/live
```

```json
{"streams":0,"topics":0,"frames":0,"p50Ms":0.0,"p99Ms":0.0}
```

### 2.12 Form drafts

What a person typed into a panel's `form:` ([ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run), RACHANA_REFERENCE.md › Sutra Next: fragments, events, children, sources, layout and forms, section 10), kept for them on the
server; a form whose Sutra has `save:` submits it as change requests ([Write-back: changes](#213-write-back-changes)). Only the owner ever reads a draft. The console passes these through as `/api/drafts`.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/drafts?kind=&id=&sutra=` | the caller's drafts, newest first, optionally of one page and Sutra |
| `GET` | `/drafts/{draft}` | one draft (`d-` and 12 hex digits); another person's is `404` |
| `POST` | `/drafts` | body `{kind, id, sutra, design?, panel, mode: edit\|cells\|new, title?, step?, records: [{record, values, was}]}` → `201` with the draft (`draft`, `changes`, `warnings`, `createdAt`, `updatedAt`) |
| `PUT` | `/drafts/{draft}` | the same body: replaces it (`200`); a draft stays on its page and panel |
| `DELETE` | `/drafts/{draft}` | discards it (`204`) |

Every save is checked again with the form's own rules: each changed value's type, `required`, `min`/`max`, `pattern`, `max-length` and
options, then every rule over `values` laid over `was` (for `new`, every field the drawer asks up to `step`). An error refuses the draft:
`422 DRS-2060` with `issues: [{record, field, message, severity}]` (and the `warnings`); a warning is kept with the draft. A value (in
`values` or `was`) for a field masked for the caller is `403` (*Warehouse is hidden for you: a draft cannot carry it*); a change to a
field the caller may not edit (`readonly`, or `editable-by` roles they do not hold) is `403` (*Status is locked: you can view, not change*).
An `entity` field's id is read once (within 2 s) to check it names a record of its kind: an unknown one is `422 DRS-2060`
(*Warehouse: no warehouse 'WH-NOWHERE' was found*). At most 200 drafts a person and 500 records a draft. Each save, update, discard and refusal is in the audit log
(`form-draft-saved`, `-updated`, `-discarded`, `-refused`).

An `entity` field searches as people type through `GET /forms/lookup?kind=&pack=&q=&limit=&label=&value=` (the console passes it
through as `/api/forms/lookup`): `{kind, q, results: [{id, label}]}`, the records of the kind whose id or label holds `q`, read as the
caller. The connectors' search answers first; a kind whose sources cannot search is listed (at most 500) and matched on what the caller
sees. `label` names the field shown (`NAME` when absent), `value` the field kept instead of the record's id. A masked value is never
offered and a masked label is never matched (the id is shown instead); `limit` is 20 by default and at most 50; each read has a 2 s
budget; an empty `q` answers nothing. A kind the caller may not open is `403`, a malformed kind or field `400`.

```bash
curl -s "$B/forms/lookup?kind=lei-entity&pack=gleif&q=bank&label=NAME" -H "Authorization: Bearer $TOKEN"
# {"kind":"lei-entity","q":"bank","results":[{"id":"<LEI>","label":"<legal name>"}, ...]}
```

```bash
curl -s -X POST "$B/drafts" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{
  "kind": "stock", "id": "WH-N", "sutra": "stock-desk", "panel": "stock", "mode": "edit",
  "records": [{ "record": "B12-4417", "values": { "qty": 118, "comment": "Counted again" },
                "was": { "bin_item_id": "B12-4417", "qty": 120 } }] }'
```

### 2.13 Write-back: changes

A change to a record's fields, submitted from a form's draft, the CLI (`drishti.py change`) or a program
([ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run); the forms guide, [ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run)). Off as
shipped: with `edit.enabled: false` in `config/edit/edit.yaml` every write answers `403 DRS-9301`. A field is editable only when a Sutra's
`form:` with `save:` names it; the caller needs the `edit` power on a role (Admin → Roles) and an API token the `edit` scope. The console
passes these through as `/api/changes`.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/changes/settings` | `{enabled, mayEdit, approver, kinds}`: whether this person may submit here (the console draws Submit only then) |
| `POST` | `/changes` | body `{draft, reason}` (a form's draft: one change per record) or `{kind, entity, items: [{field \| path, from, to}], reason, sutra?, panel?, businessDate?, basedOn?, override?, id?}` → `202` with `changes: [{id, kind, entity, target, state: awaiting\|queued, needed?, lane?, seq?}]` |
| `POST` | `/changes/preview` | the same body: the review and confirm sheet (per change the difference `diff: [{field, saw, now, wanted, moved}]`, `where`, `approvals`, `approvers`, `recompute`, `reasonRequired`); writes nothing (a read for a token) |
| `GET` | `/changes?state=&kind=&entity=&mine=&limit=` | changes newest first: `awaiting` (the approval queue, with `mayDecide`), `queued`, `applied`, `refused`, `conflicted`, `rejected`, `withdrawn` |
| `GET` | `/changes/{id}` | one change as the caller may see it (a masked field's values masked), with its state, lane and seq, the reason it was refused or conflicted, and a source command's state |
| `POST` | `/approvals/change/{id}/approve` · `/reject` · `/withdraw` | a change is decided in the one [Approvals](#13-approvals-apiv1approvals) queue: `{comment}`; an approver of changes (the policy's roles, else the approve power or an administrator), never the submitter (`403 DRS-9302`); the last approval needed puts it in its lane; a reject needs a reason; the submitter withdraws their own |
| `GET` | `/entities/{kind}/{id}/history` | the record's changes from the edit log, newest first, and its `version` (what a form opens on) |

What happens to a submitted change: it is checked as the person (masks: a change can never carry a masked field; the field's roles; a
read-only field; a reason when the form asks for one; a past business date needs the `restate` role; *Apply mine anyway* the `override`
role) and either waits for approval or is appended to its record's lane and acknowledged once committed (`queued`, with `lane` and `seq`).
The lane's owner then checks everything again, compares each field with what the person saw (`from`): a field that moved is
`conflicted` with the three-way difference in `stateReason`, never written over. An applied overlay shows on every read route (fetch, subscribe, documents,
columns, scans, vectors, the pivot's lake files; and the page row a form edited), named in *How this view was built*; the kind's
`dataVersion` gains `edits=<revision>`, which moves when a change of the kind is applied or withdrawn; a form's `save.stamp` fields are
written from the approvals when the change is released; a source target's command goes out through the outbox. `POST
/sources/{kind}/handover` answers `400` while corrections touch the columns asked. Search, listings, reverse links and history read the
source's index (a record is found by its source value). When the corrections cannot be read, every route that computes on a kind
(columns, scans, vectors, documents of a whole kind, the pivot, tables, engine inputs) answers `502 DRS-1003`; a single record's read
shows the source's values and says so.
Errors: `403 DRS-9301` (off), `403 DRS-9302` (refused, in words), `409 DRS-9303` (no longer awaiting), `503 DRS-9304` (the lane is full:
busy, the draft is kept), `404 DRS-9305`, `503 DRS-9306` (edits paused: the edit primary is not reachable, or the cluster has no shared
edit log). Every step is audited (`edit-submitted`, `edit-approved`, `edit-rejected`, `edit-applied`, `edit-conflicted`, `edit-refused`,
`edit-confirmed`, `edit-refused-at-source`, `form-draft-closed`).

```bash
curl -s -X POST "$B/changes" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{
  "kind": "stock", "entity": "B12-4417", "reason": "counted again",
  "items": [{ "field": "QTY_ON_HAND", "from": 120, "to": 118 }] }'
# {"changes":[{"id":"chg-01M5V6GM7NCKSR506RQ86M7YVV","kind":"stock","entity":"B12-4417","target":"overlay","state":"awaiting","needed":1}]}
curl -s -X POST "$B/approvals/change/chg-01M5V6GM7NCKSR506RQ86M7YVV/approve" -H "Authorization: Bearer $CHECKER" -H 'Content-Type: application/json' -d '{"comment":"ticket 4411"}'
```

Administrators (Admin → Record edits; the switches never for a token):

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/edits` | where the edit log lives and why (the auto rule), this node, every lane's owner, epoch, lease, depth and oldest wait, the warnings, source commands sent and not confirmed past `command-timeout`, each connector's `writes:` (commands, problems, on or off), the editable kinds |
| `GET` | `/admin/edits/overlays` | the open overlays: every correction shown over a source's value, with the source's value |
| `POST` | `/admin/edits/connectors/{name}` | `{on, reason}`: switches a connector's `writes:` on or off (audited `connector-writes-on` / `-off`) |
| `POST` | `/admin/edits/overlays/{change}/withdraw` | `{reason}`: the change's overlays stop showing (audited `edit-overlay-withdrawn`) |

Between the nodes of a cluster (signed, node-only, never for a token): `POST /net/edits/append` (a change forwarded to its lane's owner,
appended there on behalf of the person), `POST /net/edits/changed` (a change applied elsewhere: caches dropped, views and consoles told),
`GET /net/edits/follow?after=<lane>:<seq>,...` or `?change=<id>` (an edit primary's applied changes, which the other nodes copy).

### 2.14 Personal: settings, packs, workspaces, monitors, alerts

Everything under `/me` belongs to the caller (the token's subject, or `X-Drishti-User` with security off).
It is kept on the server, so it follows the user to any browser.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/me/settings` | `{theme, landing, clockZone, density, flash, searchLimit, pinned, designerMode, refresh, notify: {email: {share, mention, reply}}}` with defaults filled in (the notify events are emailed when true) |
| `PATCH` | `/me/settings` | change only the fields named; `null` resets one; unknown field or bad value → `400 DRS-5001` |
| `GET` | `/me/pages` | the Sutra designer's "my version of this page" flags: `{kind: designId}` (RACHANA_REFERENCE.md › Screen designer and the Build workbench, section 3.31) |
| `PUT` | `/me/pages/{kind}` | body `{design}`: that Design draws the kind's pages for this user; renaming the Design keeps it; bad kind or id → `400 DRS-5001` |
| `DELETE` | `/me/pages/{kind}` | clears the flag: the pack's page again |
| `GET` · `PUT` · `DELETE` | `/me/arrange/{sutra}` | the caller's own arrangement of a screen with `layout:` (RACHANA_REFERENCE.md › Sutra Next: fragments, events, children, sources, layout and forms, section 13): `{columns, collapsed, panels}` (the split's widths, the folded sections and panels, and, where the Sutra says `user-can-arrange: true`, each panel's area, width and order); never changes the shared Sutra; `DELETE` is *Reset layout* |
| `GET` | `/admin/collab/shares?user=&kind=&id=&from=&to=&limit=&after=` · `/admin/collab/threads?…` | `admin` or `compliance`: search, metadata only (no note text), `{items[], next}` paged by id (`after` = the last id); `user` matches a sender or recipient, or a thread's writers |
| `GET` | `/admin/collab/threads/{tid}` | `compliance`: the thread as the record has it (hidden and retracted comments, every revision, unscrubbed) with the chain result; audited |
| `GET` | `/admin/collab/threads/hidden?limit=&after=` | `admin` or `compliance`: the hidden comments, `{items: [{commentId, threadId, kind, entityId, author, createdAt, reason}], next}` (never the text), paged in the scan order of `/admin/collab/threads` |
| `DELETE` | `/admin/collab/threads/{tid}` | `admin`: remove a whole thread for good; `423 DRS-7010` while a legal hold covers it; audited |
| `GET` · `POST` | `/admin/collab/holds[?active=true]` | `compliance`: list; place `{scope: entity\|kind\|user\|thread\|all, kind?, id?, user?, thread?, from?, to?, reason}` → `201` (`400` for a missing field, `DRS-7011` without a reason, `DRS-7005` for an unknown thread) |
| `DELETE` | `/admin/collab/holds/{id}` | `compliance`: release (`400` if already released); the hold stays in the list |
| `POST` | `/admin/collab/retention/run?dryRun=` | `admin`: run retention now; `{dryRun, threadsPurged, sharesPurged, threadsHeld, sharesHeld}` |
| `POST` | `/admin/collab/exports` `{from?, to?, kind?, id?, user?, includeShares?, includeThreads?}` | `compliance`: `202` with the job `{id, state, counts, error}`; `GET /admin/collab/exports/{id}` polls it; `GET /admin/collab/exports/{id}/download` is the zip, once, for the requester only (shares, threads, chains, holds, inbox notices and outbox delivery rows, each with its checksum in `manifest.json`) ([OPERATIONS](OPERATIONS_GUIDE.md#123-retention-legal-holds-and-the-compliance-export)) |
| `GET` | `/admin/collab/verify?thread=` or `?kind=&id=&maxProblems=` | `compliance`: one chain `{ok, steps, firstHash, lastHash, problem}`, or every thread and share `{threads, threadsOk, shares, sharesOk, holds, holdsOk, auditOk, ok, problems[], truncated}` (problems also for changed live comment rows, removed newest revisions, holds and audit rows; an unreadable row is a problem, not an error) |
| `GET` | `/admin/collab/outbox?state=&limit=` | `admin`: `{enabled, available, dispatching, counts, items[]}`; rows name recipient, template, share, attempts, next attempt and last error, never the message |
| `POST` | `/admin/collab/outbox/{seq}/retry` | `admin`: send a dead or cancelled delivery again (`400` for any other state) |
| `GET` | `/admin/collab/bridges` | `admin`: `{enabled, renderAs, perMinute, bridges[]}`; each bridge `{name, format, usable, status, host, routes[], outbox{state: count}}`; never the URL path or the secret |
| `POST` | `/admin/collab/bridges/{name}/test` | `admin`: post a data-free test message to the bridge now; `{sent, bridge, status}`, `503 DRS-7013` with the reason when it fails, `404 DRS-7014` for an unknown name |
| `POST` | `/admin/collab/mail-test` | `admin`: mail a test message to your own address now; `503 DRS-7012` with the SMTP reason when it fails |
| `GET` | `/me/packs` | `{assigned, active}` |
| `PUT` | `/me/packs` | body `{"active": [...]}`; must be a non-empty subset of `assigned` (`403 DRS-5002` otherwise) |
| `GET` | `/me/workspaces` | names of saved workspaces |
| `GET` · `PUT` · `DELETE` | `/me/workspaces/{name}` | one workspace `{layout, panes, sizes}`; `sizes` (optional) is `{"cols": [1.4, 0.6], "rows": [1, 1]}`, one weight from 0.1 to 10 per column and row of the layout, where its dividers were dragged; `404 DRS-1001` if missing; `DELETE` answers `204` |
| `GET` | `/me/layouts` | personal layouts: `{enabled, allowed, promote, review, layouts}`; `allowed` is the `layout` power, `promote` adds `author`; each layout is read against its Sutra as it is now |
| `GET` · `PUT` · `DELETE` | `/me/layouts/{sutra}/{kind}` | the caller's layout of a Sutra. `PUT` body `{"panels": [{"id": "cashflows", "area": "main", "span": 8, "height": 10}, {"id": "built", "hidden": true}]}` in display order: only panel ids the Sutra has, `area` `main`/`right`, `span` 1-12, `height` 1-24, else `400 DRS-5001`; the Sutra must lay out `kind`. `GET` drops panels the Sutra no longer has and appends new ones (`added: true`). `DELETE` (back to the Sutra) answers `204`. `403 DRS-5002` without the `layout` power |
| `GET` | `/me/layouts/{sutra}/{kind}/promotion?dropHidden=false` | what promoting the layout would propose: `{sutra, kind, fromVersion, version, base, text, changes, review}`, the next version written from the latest one (order, `area`, `span`, `height`; the rest of the text kept). Needs `author` |
| `POST` | `/me/layouts/{sutra}/{kind}/promotion` | body `{"note": "…", "dropHidden": false}`: proposes it for review (`202` `{proposal}`), or with review off saves it (`200` `{saved}`) |
| `GET` | `/me/monitors` | names of saved monitors (watchlists) |
| `PUT` · `DELETE` | `/me/monitors/{name}` | body `{"entities": [{"kind","id"}, …]}`, 1 to 50 entities; `DELETE` answers `204` |
| `GET` | `/me/monitors/{name}` | as-of. One row per entity: `{ref, mnemonic, title, strip, live}` or `{ref, error}` |
| | `/alerts/**` | the caller's alert rules and the alerts raised for them: [Alerts](#14-alerts-apiv1) |

**Settings.** The values allowed:

| Field | Default | Allowed values |
|---|---|---|
| `theme` | `null` (console default) | `terminal`, `light`, `wallstreet`, `blue`, `green`, `crimson`, `crimson-dark`, `terminal-green`, `terminal-crimson`, `terminal-blue`, `simple`, `simple-dark` |
| `landing` | `/t` | `/t`, `/help`, `/w/<workspace>`, `/m/<monitor>`, `/v/<kind>/<id>` |
| `clockZone` | `null` | any Java time-zone id, e.g. `Europe/London` |
| `density` | `comfortable` | `comfortable`, `compact` |
| `flash` | `true` | `true`, `false` |
| `searchLimit` | `100` | 10 to 1000 |
| `pinned` | `[]` | up to 20 `{"kind","id"}` |

```bash
curl -s -H "X-Drishti-User: ash" $B/me/settings
```

```json
{"theme":null,"landing":"/t","clockZone":null,"locale":null,"density":"comfortable","designerMode":"customize","flash":true,"searchLimit":100,"notify":{"email":{"share":true,"mention":true,"reply":true}},"refresh":{},"pinned":[],"savedSearches":[],"lens":null,"homeLanding":null,"tradingView":null,"varView":null}
```

Change two settings and reset the clock zone (this writes; run it against your own account):

```bash
curl -s -X PATCH -H "X-Drishti-User: ash" -H 'Content-Type: application/json' $B/me/settings \
  -d '{"theme": "light", "density": "compact", "clockZone": null}'
```

You should see the full settings back, with `"theme":"light"` and `"density":"compact"`. A bad value:
`{"theme": "pink"}` → `400` with `detail` `DRS-5001 theme is one of [blue, crimson, crimson-dark, green, light, simple, simple-dark, terminal, terminal-blue, terminal-crimson, terminal-green, wallstreet]`.

**Packs.**

```bash
curl -s $B/me/packs | jq -c .
```

```json
{"active":["world-economy","world-development","national-statistics","oecd","central-banks","funds","us-equities","core","gleif","market_data","news-and-markets","official-news","gdelt-events"],"assigned":["world-economy","world-development","national-statistics","oecd","central-banks","funds","us-equities","core","gleif","market_data","news-and-markets","official-news","gdelt-events"]}
```

**Workspaces.** A layout (`2col`, `3col`, `2x2` or `1+2`) and 1 to 4 panes. Each pane has `ref` (an entity or
`null`), `follows` (the index of another pane whose selection it follows, or `null`) and `title` (cut to 60
characters). Panes may not follow themselves or each other in a circle.

```bash
curl -s -X PUT -H "X-Drishti-User: ash" -H 'Content-Type: application/json' $B/me/workspaces/economies \
  -d '{"layout": "2col", "panes": [
        {"ref": {"kind": "economy", "id": "ECON-CAN"}, "title": "Canada"},
        {"ref": null, "follows": 0, "title": "Detail"}]}'
```

You should see the stored workspace:
`{"layout":"2col","panes":[{"ref":{"kind":"economy","id":"ECON-CAN"},"follows":null,"title":"Canada"},{"ref":null,"follows":0,"title":"Detail"}]}`.

**Monitors.**

```bash
curl -s -X PUT -H "X-Drishti-User: ash" -H 'Content-Type: application/json' $B/me/monitors/g7 \
  -d '{"entities": [{"kind": "economy", "id": "ECON-CAN"}, {"kind": "economy", "id": "ECON-USA"}]}'
curl -s -H "X-Drishti-User: ash" $B/me/monitors/g7 | jq -c '.[] | {ref, mnemonic, live, strip: (.strip | length)}'
```

Each row is the entity's title and strip; a row that cannot be built carries `error` (a string that starts with
the error code, for example `DRS-1001` for an entity no source holds) and the other rows are unaffected.

**Alerts.** A rule on one entity is an alert rule of the one engine with a field source and the condition `rule`: see
[Alerts](#14-alerts-apiv1).

Suggestions come from the `alerts:` list in installed packs' `pack.yaml`; none of the shipped packs declares one, so the answer is `[]`
for every kind until your pack does. An entry has the shape of a rule, for instance:
`{"kind":"economy","name":"Inflation above 5","when":"$.INFLATION > 5","severity":"warn","message":"${$.NAME}: inflation ${fmt($.INFLATION, 'pc2')}"}`.

### 2.15 Python in the browser (Calc) and test entities

[CALC.md](rupaka/CALC.md). The Python runs in the user's browser; the server only says who may use it, keeps the user's snippets and serves whole columns.
Calc needs the `calc` power and `drishti.calc.enabled` (the Labs switch, off as shipped).

| Method | Path | Notes |
|---|---|---|
| `GET` | `/calc/settings` | `{enabled, allowed, maxColumnRows, maxSnippetChars}`: whether Calc is on and whether the caller may use it |
| `GET` | `/me/calc-snippets` | your saved snippets `[{name, description, kind, code, updatedAt}]` |
| `PUT` · `DELETE` | `/me/calc-snippets/{name}` | save `{code, description?, kind?}` (the name is 1 to 80 letters, digits, spaces and `. _ ( ) -`; `code` at most the server's `drishti.calc.max-snippet-chars`, 50,000) → the snippet; delete → `204`, `404 DRS-1001` when there is none |
| `POST` | `/calc/stats/{fn}` | one risk statistic, computed on the server, over the numbers in the JSON body. `fn` is `max-drawdown` (`{values}` → `{drawdown, peak, trough, series}`), `sharpe` (`{pnl, periods?}`, 252 by default), `hhi` (`{amounts}`), or one of the two standardised-approach aggregation formulas (`{ws, rho?}` for a bucket's charge; `{kb, sb, gamma?}` across buckets, `kb` and `sb` of one length; their names are the ones the `400` answer lists); the single-number statistics answer `{value}`. `403` when Calc is off or the caller lacks the `calc` power; `400` for an unknown `fn` or a bad body |
| `GET` | `/search/columns/{kind}?paths=GROWTH,REGION_NAME&limit=` | as-of. Whole columns of a kind on the business date, as the source that keeps the fields as columns holds them, masked as a search is; without `paths`, the fields kept as columns. `400 DRS-5001` when no source of the kind keeps columns. Needs Calc and the kind |
| `GET` · `PUT` | `/me/studio-tests/{sutra}` | the entities you test a Sutra against in Studio, `[{kind, id}]` (at most 30; `PUT` replaces the list; `400 DRS-5001` for an entry without a kind or id) |

```bash
curl -s $B/calc/settings
```

```json
{"enabled":false,"allowed":false,"maxColumnRows":250000,"maxSnippetChars":50000}
```

### 2.16 Catalogue: about, packs, sources, Sutras

| Method | Path | Notes |
|---|---|---|
| `GET` | `/about` | `{product, version, built, java, uptimeSeconds, sutras, sources, securityEnabled, packs, copyright}` |
| `GET` | `/version` | **Open (no sign-in).** The version of this API, which a client checks before it relies on a route: `{api, minSupported, product, version}`. `api` is `major.minor` (`1.0` here); `minSupported` the oldest API a client may have been written for and still be served; `product` and `version` the product's own (as `/about`). See *The API's version* in Conventions. No node, user, path or setting |
| `GET` | `/packs` | every installed pack `{name, version, title, description, console, sample, origin, kinds, links, python, assigned, active}` (no folder: `origin` says where it came from in words, `site`, `module:<id>` or `kernel`) (assigned/active for the caller; `links` is the pack's `graph.fields`, `{FIELD: {kind, label}}`, what the Sutra designer offers as linked records) |
| `GET` | `/market_data/landing/{part}` | Drishti Market's figures as the person, worked out by the market-data module: `desk` (the tiles and USD curves), `moves` (the biggest moves, `mode` sigma, absolute or none), `quality` (the checks, with the lens's `quality.stale-days`). `Cache-Control: no-store` |
| `GET` | `/console/bootstrap` | The installation's answer a console draws from ([THIN_CONSOLE_DESIGN.md](../architecture/THIN_CONSOLE_DESIGN.md#32-the-installations-answer-get-apiv1consolebootstrap)); the console's service identity only (`403` for a person): `{digest, schema, distribution: {id, name, title, all, modules, domains, packs, brand, theme, help-title, filter, lenses: {default, offered, specs}, settings: {layer, pinned, presets}, feature-keys, about, own}, modules: [{id, title, version, state, loaded, domain, packs, words, features, menus, docs, requires, console-menus, domain-label}], engines: [{id, title, here, cluster, words, menus, help, landings, tiles, lenses, playgrounds, console, opens, api}], under-construction: [{id, treatment, menus, help}], limits: {builder: {maxSamples, maxFileMb, maxTotalMb}, controls: {maxControls, maxKey, maxValue}, form: {maxRows}}, commands: {WORD: {pack, module, loaded}}}`, every command word of every pack the server finds (loaded or not) with whether a pack that has it is loaded. `ETag` is `digest` (also `stamps.installation` of `/public/about`); `If-None-Match` answers `304`. It holds no folder, no secret and nothing of any person. `?distribution=<name>`: the answer for a distribution the console names itself (`--distribution` on the console), compiled by the server from its own files, with `installation` the server's own digest (the stamp the console follows); `409` for a name that is not one of its distributions or a path |
| `GET` | `/admin/distributions` | Administrators: every distribution file of the installation compiled as the console draws it (the `distribution` of `/console/bootstrap`, with `running` and `start`), and `problems` for a file that does not compile (Admin -> White label). No folder |
| `GET` | `/me/console` | The person's answer: `{stamp, person: {user, roles, admin}, engines-opened: [engine ids], grants: [admin, edit, layout, calc, compliance, approve], admin-pages: [the Admin page ids the person's roles open, in the ADMIN command's order; none for a person who is not an administrator], modules: {modules, off, lenses, functions} (as `GET /modules`), packs: [{name, title, version, description, kinds, links, python, sample, assigned, active, examples, monitors, alerts, mnemonics: {CODE: kind}, forms: {kind: fields}, console: {digest}}], installation}`; `console.digest` says when to ask the pack's console answer again. `ETag` is `stamp`; `If-None-Match` answers `304`; `Cache-Control: private, no-store`. `engines-opened` is each catalogue engine's `opens:` evaluated for the caller (an administrator opens every engine); the console draws an engine's pages, words and suggestions by it and works out no access rule itself.
| `GET` | `/packs/{name}/console` | A pack's console contributions, shared by everyone it is assigned to: `{digest, schema, pack, version, workspaces: {template: {...}}, help: {guides: [{slug, title, file, category, summary, icon}], contextual: {page: slug}}, sources: [name], files: [{path, sha}]}`; `sources` the names of its README's sources, `files` the guides and the pictures beside them a console may fetch. `404` when the pack is not assigned to the caller. `ETag` is `digest` |
| `GET` | `/packs/{name}/console/files/**` | One file the pack's console answer lists, by its path in the pack (`guides/gleif.md`); any other path `404`. `ETag` is its SHA-256; `X-Content-Type-Options: nosniff` and a sandboxing `Content-Security-Policy` |
| `GET` | `/packs/{name}/overview` | as-of. One pack's start page: `{name, code, title, description, version, extends, kinds: [{kind, mnemonic, label, count, more, failed, example, columns}]}`, only the kinds the caller may open (`name` may be the pack code, `FIN`); `400` when the pack is not switched on for the caller |
| `GET` | `/packs/{name}/readme` | The pack's README (the README standard, `modules/<module>/packs/<pack>/README.md`): `{pack, title, version, meta, markdown}`, `meta` its YAML front matter (`pack`, `version`, `summary`, `kinds`, `commands`, `depends-on`, `sources` with licences and `internal-only`, `refresh`), `markdown` the text after it; the Data structures of kinds the caller may not open are left out (and from `meta.kinds` and `meta.commands`); `400` when the pack is not switched on for the caller, `404` when it has no README |
| `GET` | `/packs/{name}/coverage` | as-of; `kind` (optional). Which Sutra lays out which data: for each kind with Sutras, the fields they match on and show panels by (`when:`), and every combination of them in the data (every connector serving the kind): `{pack, kinds: [{kind, fields, combinations, none, several, failed, rows: [{values, count, example, sutras, shown, state}]}]}`, `state` `one`, `none` (inferred) or `several`. Admin → Packs → a pack shows it as *Sutra coverage* |
| `GET` | `/sources` | `{sources: [{name, version, kinds, live, search, reverseLookup, health}], failures: {name: reason}}`; `kinds: []` means the source serves any kind |
| `GET` | `/sutras` | every loaded Sutra the caller may know of `{name, latest, versions, domain, kind, where, priority}`: none of a pack whose module is not theirs, none matching a kind of such a module |
| `GET` | `/sutras/{name}/{version}` | one parsed Sutra as JSON `{name, version, domain, match, title, strip, panels, keys, location}`; `404 DRS-2003`, also for a Sutra the caller may not know of |
| `GET` | `/sutras/{name}/{version}/source` | the Sutra file as written (`text/yaml`, the whole `.sutra.yaml` file with its comments); `404 DRS-2003`, also for a Sutra the caller may not know of |
| `GET` | `/sutras/problems` | `{file: [{code, message, location}]}` for Sutras that failed to load, and for files in a Sutra folder that are not Sutras (`DRS-2004`), leaving out the files of a pack whose module is not the caller's; `{}` when all is well |
| `GET` | `/rachana/schema` | the JSON Schema (draft 2020-12, `application/schema+json`) of a Sutra in Rachana language 1, generated from the grammar, with this server's entity kinds and formats filled in and the Rachana-EL functions under `x-rachana-functions`; for editor completion and checking |
| `GET` | `/rachana/blocks`, `/rachana/blocks/{name}/{version}` | the shared panel blocks loaded (`<name>.v<N>.block.yaml`): name, version, description, params, file; one block adds its `text` (404 `DRS-2003` when unknown) |
| `GET` | `/ui-kit` | the Drishti UI kit, only the libraries offered to the caller; loaded whatever packs are enabled ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#3a-the-drishti-ui-kit)): `{fragments: [...kit fragments, as below, origin: kit], packFragments: [...the enabled packs' own, ref pack/name@N, origin: <pack>], assets: [{path, kind: icons|images|logos, type, size, hash, origin: kit|site, url}], brand: {name, tagline, logos, icons, themes: {terminal: {...}, light: {...}}, overridden, urls: {"logos.full": url, ...}}, streaming: false}`; the brand is the kit's `brand.yaml` with the site's (`drishti.ui-kit.site-dir`) over it. Read-only |
| `GET` | `/ui-kit/assets/**` | one asset by its path under `assets/` (`/ui-kit/assets/logos/drishti-logo.png`; the site's file first): a strong `ETag` (its SHA-256) and `304` for a matching `If-None-Match`; with `?v=<hash prefix>` (the `url` the listing gives) `Cache-Control: public, max-age=31536000, immutable`, otherwise five minutes. A path with `..`, a hidden name, a backslash or a link out of the folder: 404 (or 400 from the firewall). SVG is sent with a sandboxing `Content-Security-Policy` |
| `GET` | `/sutras/library`, `/sutras/library/{name}/{version}` | the fragments-only alias of `/ui-kit` (kept; only the libraries offered to the caller): the fragment library with its docstrings ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#sutra-next-fragments-events-children-sources-layout-and-forms)): `{fragments: [{ref, name, version, fragment, summary, params, doc: {summary, description, params, uses, emits, expects, examples, since}, origin, source}], count}` (origin `kit`, a pack's name, or `site`); `?blocks=true` adds the older shared blocks (`fragment: false`, their `doc` may be empty); one fragment adds its `text` (404 `DRS-2003` when unknown). For a component browser or an AI agent; read-only |

Both answer as the caller may use Rachana: no kind of a module they are not entitled to in the schema (entity kinds, panel kinds, functions), no block of a pack they may not see (one such block is `DRS-2003`, as a block that does not exist). The builder's edit, check and preview, a Design's ops, blocks, preview, check and rebase, a layout promotion and a pivot promotion compile the same way, so a name the caller may not use answers as a name that does not exist. So do the Studio preview and save (`POST /studio/preview`, `POST /sutras`) and the GenUI check, boards and streamed panels. A Sutra the caller may not know of is absent from `/sutras` and its proposals, and its name is not theirs to propose or save over (`400`: the name is taken).

```bash
curl -s $B/packs | jq -c '.[0:2][] | {name, version, title, kinds: .kinds[0:3], assigned, active}'
```

```
{"name":"world-economy","version":"1.0.0","title":"World economy","kinds":["economy","macro-indicator","economic-forecast"],"assigned":true,"active":true}
{"name":"world-development","version":"1.0.0","title":"World development","kinds":["development-profile","development-series"],"assigned":true,"active":true}
```

```bash
curl -s $B/sources | jq -c '.sources[0:2][], .failures'
```

```
{"name":"file","version":"1.0","kinds":["fixing"],"live":false,"search":true,"reverseLookup":true,"health":"UP"}
{"name":"macro-store","version":"1.0","kinds":["macro-indicator","region-economy","economy","labour-market","fiscal-position","economic-forecast"],"live":false,"search":true,"reverseLookup":true,"health":"UP (engine: native)"}
{}
```

```bash
curl -s $B/sutras | jq -c 'length, .[0]'
```

```
76
{"name":"bond","latest":1,"versions":[1],"domain":"market_data","kind":"bond","where":null,"priority":10}
```

```bash
curl -s $B/sutras/economy/1/source | grep -m1 '^rachana:'
```

The first lines of the file are the copyright comment. Every Sutra is one YAML file with a `rachana:` key (the Rachana language
level it is written in); see [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md).

The schema of the language, for an editor or a linter:

```bash
curl -s $B/rachana/schema | jq -c '{title, required, kinds: (.properties.match.properties.kind.enum | length),
  panelKinds: ."$defs".panel.properties.kind.enum, functions: (."x-rachana-functions" | keys | .[0:5])}'
```

You should see `"title":"Rachana Sutra, language 1"`, `"required":["rachana","sutra","version","match"]`, the
number of entity kinds the enabled packs serve, the twenty-two panel kinds (`kv`, `table`, … `metric`) and the first
functions (`abs`, `coalesce`, …). Any editor that reads JSON Schema can use it: in VS Code with the YAML
extension, save it next to your Sutras and add `# yaml-language-server: $schema=rachana.schema.json` as the first
line of a Sutra to get completion and checking as you type. The Build workbench's YAML editor uses the same schema.

### 2.17 Sutra Studio and governance

| Method | Path | Notes |
|---|---|---|
| `GET` | `/studio/settings` | `{save, review, approve, author}`: may the caller save, is review on, may the caller approve, does the caller's role have the author power (whether or not saving is switched on) |
| `POST` | `/studio/preview` | as-of. Body `{yaml, kind, id}` renders an unsaved Sutra against a real entity; or `{yaml, kind, id, document}` against pasted JSON. Answers a `ViewModel`; `422 DRS-2001`/`DRS-2002` with `problems` if the Sutra is bad; `400 DRS-5001` when `yaml` or `kind` is missing or not text, `id` is missing without a `document`, or the body is not a JSON object |
| `GET` | `/studio/inferred/{kind}/{id}?name=` | as-of. A starter Sutra (`text/yaml`, beginning with `rachana:` and the language level) from what inference makes of the entity; name defaults to `<kind>-custom` |
| `POST` | `/studio/inferred` | body `{kind, id, document, name}`: the same (`text/yaml`) from pasted JSON (`422 DRS-1005` if `document` is not a JSON object) |
| `POST` | `/sutras?note=` | body: the Sutra YAML, `Content-Type: text/yaml` (or `application/yaml`, `text/plain`). It is saved as `<domain>/<name>.v<N>.sutra.yaml`. Needs `drishti.rachana.studio-save: true` and an `author` role (`403` otherwise). With governance on: `202 {"proposal": {id, name, version, status}}`; off: `200` with the saved Sutra's `{name, latest, versions, …}` |
| `GET` | `/sutras/proposals?status=&name=` | `{enabled, proposals: [...]}` visible to the caller |
| `GET` | `/sutras/proposals/{id}` | one proposal plus `text` (proposed), `baseText` (what it was based on) and `liveText` (live now); `404 DRS-2005`, also for a proposal of a Sutra the caller may not know of (approve and reject answer the same) |
| `POST` | `/approvals/sutra/{id}/approve` · `/reject` · `/withdraw` | a proposal is decided in the one [Approvals](#13-approvals-apiv1approvals) queue: `{comment}` (required to reject). `403 DRS-2007` for your own proposal (four eyes); `409 DRS-2006` if already decided or the live Sutra changed since |
| `GET` | `/sutras/{name}/history` | every proposal for a Sutra, newest first |

A proposal summary: `{id, name, version, note, author, createdAt, status, reviewer, reviewedAt, comment,
newVersion, stale, mayApprove, mayWithdraw}`. `stale: true` means the live Sutra changed after it was proposed.

```bash
curl -s $B/studio/settings; echo
curl -s $B/sutras/proposals | jq -c .
```

```
{"author":true,"review":true,"save":true,"approve":true,"level":"1.4"}
{"enabled":true,"proposals":[]}
```

Start a new Sutra from an entity and preview it without saving (preview does not change anything on the
server):

```bash
curl -s "$B/studio/inferred/economy/ECON-CAN?name=my-economy" > my-economy.v1.sutra.yaml
head -6 my-economy.v1.sutra.yaml
jq -n --rawfile y my-economy.v1.sutra.yaml '{yaml: $y, kind: "economy", id: "ECON-CAN"}' \
  | curl -s -X POST $B/studio/preview -H 'Content-Type: application/json' -d @- | jq -c '{title, panels: [.panels[].id]}'
```

You should see the draft begin with `# Started from what inference makes of economy ECON-CAN. Edit freely.`, then
`rachana:` and the language level, `sutra: my-economy`, `version: 1`, a `description:` line and `match: { kind: economy, priority: 1 }`;
then the preview's title and panel ids.

Propose it (with governance on, an approver then approves it in **Views → Approvals**):

```bash
curl -s -X POST "$B/sutras?note=first%20draft" -H 'Content-Type: text/yaml' --data-binary @my-economy.v1.sutra.yaml
```

You should see `{"proposal":{"id":"…","name":"my-economy","version":1,"status":"…"}}` with HTTP `202`.

### 2.18 Using the shape API

The Screen Builder's first step turns sample JSON documents into one JSON Schema (draft 2020-12) and tells you what each
field is for. It is open to every signed-in user (designing is not saving; saving, proposing and shipping a Design need the `author` role), reads and writes nothing in Drishti, and keeps no copy of what you send.

| Method | Path | Notes |
|---|---|---|
| `POST` | `/builder/shape` | body `{"samples": [{"name": "a.json", "document": {...}}, ...]}`; answers `{schema, roles, report}` |

- `schema`: the merged JSON Schema. A field in every document is `required`; in some, optional with
  `x-drishti.presence` (the share of its records that hold it); `null` in some makes the type nullable; different
  types become `oneOf` and are flagged as a conflict; ids as keys become `additionalProperties` (a map); a list of
  records holding a list of the same records is a recursive `$ref` (a tree). Text with few repeating values gets an
  `enum`; text that is always a date, date-time, uuid, e-mail or ISO currency gets a `format`; numbers get
  `minimum`/`maximum`, and `integer` when none was fractional. Every path may carry `x-drishti.role` and
  `x-drishti.reason`.
- `roles`: `{path: {role, reason, kind}}`. Roles: `id`, `link`, `measure`, `dimension`, `status`, `date`, `series`,
  `ohlc`, `distribution`, `grid`, `steps`, `graph`, `tree`, `events`, `text`, `table` (other lists of records), `plain`.
  The reason says why, for example "named like an id, and no value repeats".
- `report`: `{samples, files, conflicts, rare, paths}`; per path the type, role, reason, presence, up to three example
  values (a masked value stays masked) and, for fields not in every file, which files had them. Conflicts come first,
  then rare fields.
- Limits (`drishti.builder.*`): 50 samples, 5 MB per document, 25 MB per request, 64 levels deep. Over a limit is
  `413 DRS-5005` naming the limit (and the file); a body that is not the right shape is `400 DRS-5001`; a caller who is
  not an author gets `403 DRS-5002`.

```bash
curl -s -X POST $B/builder/shape -H 'Content-Type: application/json' \
  -d '{"samples":[{"name":"quote.json","document":{"id":"EURUSD-2026-12-04","symbol":"EURUSD","bid":1.0841,"ask":1.0843,"asOf":"2026-12-04"}}]}' \
  | jq -c '.roles'
```

#### Operations and the check matrix (stateless)

Two endpoints for the Build workbench and the CLI, open to every signed-in user, writing nothing:

- `POST /api/v1/builder/edit` with `{yaml, ops: [...]}` answers `{yaml, applied, problems}`. Operations are applied in order to the
  Sutra's text, which keeps its comments, quoting and key order wherever an operation does not touch them. After each operation the
  result is parsed as a Sutra; an operation that fails, or would make an invalid Sutra, is skipped with a located problem
  `{op, name, code, message, line}` (`op` is its index in the list) and the text stays as it was: the answer is never a corrupted Sutra.
- `POST /api/v1/builder/check` with `{yaml, kind?, samples: [{name, document} | {name, ref: {kind, id}}]}` answers the *check matrix*:
  `{ok, samples: [{name, layout, status, message?}], panels: [{id, cells: [{status, message?}], counts}], strip: [{label, blank}], counts}`.
  A cell is `ok`, `empty` (the document lacks what the panel asks for), `error` (with the panel's message) or `noAccess` (a reference to
  a kind you may not open, or a panel whose `source` is one). References are read again with your rights and masks. An invalid
  Sutra is the usual `422` with its problems. Studio's test and auto-design's pruning use the same checker, so they agree.

| Method | Path | Does |
|---|---|---|
| `POST` | `/builder/check` | the check matrix of a Sutra over samples (above) |

The operations (`{"op": ..., ...}`, fields not listed are refused with the operation's index in the message):

| `op` | Fields | Does |
|---|---|---|
| `addPanel` | `kind`, `id?`, `at?: {area, before \| after, span, height}`, `options?` | adds a panel of one of the 22 kinds; a kind's required options (such as `rows`) must be in `options`; without `at` it goes at the end of the main column; no `id` makes one from the kind |
| `move` | `panel`, `area?`, `before? \| after?`, `span?`, `height?` | moves (and resizes) a panel through the layout editor; `span: 12` is the whole column, `height: 0` as tall as the content; omitted sizes stay |
| `setOption` | `panel`, `option`, `value` | sets one option or panel key (`title`, `key`, `code`, `area`, `span`, `height`, `columns`, the kind's options); `null` removes it; checked against the kind's options and their allowed values |
| `bind` | `panel`, `path`, `role?` | binds a path or field in a role the kind takes: its options (`rows`, `x`, `y`, `value`, `by`, `across`...) or `column` (table, ladder), `field` (kv, status), `series` (area), which append; no role: the kind's next unfilled one |
| `remove` | `panel` | removes a panel with the comment just above it |
| `setTitle` | `title: {pill, id, with?}` | the title line |
| `setStrip` | `items: [{label, bind, fmt?, tone?, emphasis?}]` | the header key figures; `[]` removes the strip |
| `setKeys` | `keys: {F2: ...}` | the function keys; `{}` removes them |
| `setMatch` | `match: {kind, where?, priority?}` | which entities the Sutra applies to |
| `text` | `yaml` | replaces the whole text (the YAML tab); comments and order are then the new text's |

Operation codes: `DRS-5020` malformed, `DRS-5021` no such panel, `DRS-5022` kind or option not accepted, `DRS-5023` value not valid,
`DRS-5024` text cannot be edited in place; a result that is not a valid Sutra keeps the parser's `DRS-2nnn`.

#### Designs: your work, kept on the server

`/api/v1/builder/designs` keeps a user's samples, Sutra and notes (the Build home's *My drafts*). Open to every signed-in
user; a design is reachable only by its owner (anyone else gets `404 DRS-5006`); limits answer `413 DRS-5005`
(`drishti.builder.designs.*`). Sample contents are never logged.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/builder/designs` | `{designs: [...], limits}`: the caller's designs, with sample names and types, size and `expiresAt` (no Sutra text) |
| `POST` | `/builder/designs` | body `{name, kind, base, sutra, notes}`, all optional (no name: a scratch design, forgotten after a day); `base` as `name@version` without `sutra` copies that Sutra; `201` with the design |
| `GET` / `PATCH` / `DELETE` | `/builder/designs/{id}` | read (touches it), change `name`, `kind`, `notes`, `sutra` (a new text is a new `rev`), `tests`; delete (and its samples) |
| `POST` | `/builder/designs/{id}/duplicate` | body `{name}` optional; a named copy with its samples |
| `GET` | `/builder/designs/{id}/blocks` | `{uses: [{item, at, line, ref, name, version, description, params, with, source, panels: [{id, kind, title, when}], problems}]}`: the shared blocks the design's Sutra uses and the panels each brings (`DRS-2048` problems when one does not resolve). `POST .../samples {pack: true}` adds the first record of the base Sutra's pack samples its match holds for, named `pack sample <id>` (404 when there is none) |
| `POST` | `/builder/designs/{id}/propose` | body `{note}` optional; author right and `studio-save`. Runs the check and proposes the design's Sutra **with evidence** (matrix, sample names, notes; `GET /sutras/proposals/{id}` returns it as `evidence`). `202 {proposal, status}`; with review off `200 {name, version, status}`. The design's `status` becomes `proposed(P-n)`, then `live(vN)` on approval |
| `GET` / `PUT` | `/builder/designs/{id}/about` | the design's About text (the pack's `config/about.yaml`) and its card over `?sample=` (`{rev, about, kind, card: {about, glossary, errors}, panels, problems, lint, coverage}`: `problems` are `DRS-2040`-`2044` with line and column, `lint` is `DRS-2045`-`2047`); `PUT {baseRev, text}` keeps the text as a step of the log (a new `rev`; `409 DRS-5007` when stale; counted with `max-notes-kb`) |
| `POST` | `/builder/designs/{id}/about/preview` | body `{text, sample?}`: the same answer for the text in the editor, nothing kept |
| `GET` / `PUT` | `/builder/designs/{id}/form` | the design's search form (the Build workbench's Form tab; the pack's `form:` section, [BUILD_GUIDE.md](BUILD_GUIDE.md)): `GET` answers the saved text with the field palette of the design's samples; `PUT` body `{baseRev, text}` keeps the text as a step of the design's log (`409 DRS-5007` on a stale revision; `422 DRS-2060` for a form that is not valid). A form change is proposed with the Sutra and travels with the proposal. Owner only |
| `POST` | `/builder/designs/{id}/form/preview` | body `{text}`: the same answer for the text in the editor, nothing kept |
| `GET` | `/builder/designs/{id}/export` | a zip pack fragment: `pack.yaml` stub, the Sutra, `tests/<sutra>/cases.jsonl` (a case a line) + `expect.yaml`, three samples, README, and `config/about.yaml` when the design has About text |
| `POST` | `/builder/designs/import` | body a zip (`application/zip`); one design per `*.sutra.yaml`, with the samples of `tests/<sutra>/` (`cases.jsonl`, or the older `.json` files) and `samples/<kind>/`; `201 {designs, skipped}` |
| `POST` / `DELETE` | `/builder/designs/{id}/share` | makes (renews) or revokes the read-only link; `{token, path}` is shown once |
| `GET` | `/builder/designs/shared/{id}?token=` | what a link holder sees: Sutra, operations, sample names (never contents or notes); a bad or revoked token is `404 DRS-5006` |
| `GET` | `/builder/designs/binding` | `{enabled, dir}`: whether `drishti.builder.file-binding` is on and the name of your development folder (never an absolute path; administrators also get `absoluteDir`) |
| `POST` / `DELETE` | `/builder/designs/{id}/bind` | body `{file}` (a path in your own development folder, `drishti.builder.dev-dir/<user>`); binds or unbinds (development servers; `403` when off; a symbolic link, `..` or a name the file system refuses is `400`) |
| `POST` | `/builder/designs/{id}/save-file` | writes the Sutra to the bound file in your development folder (`409 DRS-5007` if the file changed on disk first); never makes it live, that is `propose` |
| `POST` | `/builder/designs/{id}/sync` | reads the bound file: an outside edit becomes a step of the design (`changed: true`). A POST because it changes the design: personal API tokens (read-only) cannot call it |
| `POST` | `/builder/designs/{id}/rebase` | body `{baseRev}`; the design's base `name@v` has a newer live version (`baseMoved` on the design, on `check` and on `propose`): replays the design's operations on it. Answers the design, `replayed` and `problems` (steps that no longer apply, text edits that cannot be replayed; each says which step and why). `400` when the base has not moved |
| `DELETE` | `/builder/designs?scratch=true` | deletes all your scratch (unnamed) designs; `{deleted}` |
| `POST` | `/builder/designs/{id}/samples` | `{samples: [{name, document}]}` and/or `{refs: {kind, ids \| count}}` (stored entities, kept as references) and/or `{schema, count}` (synthetic documents generated from a JSON Schema or shape.json, labelled `synthetic`); a sample of an existing name replaces it |
| `DELETE` | `/builder/designs/{id}/samples?name=` | remove a sample by name |
| `GET` | `/builder/designs/{id}/samples/document?name=` | a kept sample document (a reference keeps none) |
| `POST` | `/builder/designs/{id}/shape` | the shape of the samples, as `/builder/shape`, plus `skipped` (references that could not be read, with the reason) |
| `POST` | `/builder/designs/{id}/ops` | body `{baseRev, ops, sample?}`: applies operations (as `/builder/edit`) to the design's Sutra and appends the ones that applied to its log; answers `{rev, yaml, status, problems, applied, preview}` (`preview` of `sample`, default the first; `previewError` if it cannot be drawn). `baseRev` is the `rev` you built on: a stale one is `409 DRS-5007` and nothing changes. The log keeps `drishti.builder.designs.max-ops` steps |
| `POST` | `/builder/designs/{id}/undo`, `/redo` | body `{baseRev?}`: moves back or forward one step along the log (a new `rev` with the earlier or later text); `409 DRS-5007` when there is no step to move to or `baseRev` is stale. A new operation after an undo drops what redo would have brought back; a text change made with `PATCH` is a step too |
| `GET` | `/builder/designs/{id}/versions`, `/versions/{n}` | the Sutra texts the design's log passes through: `{versions: [{n, at, ops, current}]}` (0 is the text before the first step the log still holds, `n` the text after step `n`), and one text as `{n, yaml}`; `404 DRS-5006` for a number the log does not hold. The workbench diffs these and restores one as a `text` operation |
| `POST` | `/builder/designs/{id}/check` | the check matrix (as `/builder/check`) over all the design's samples, plus the `rev` checked; a green matrix marks the design `checked` until the next edit |
| `GET` | `/builder/designs/{id}/preview?sample=` | the Sutra against one sample (default the first). A reference is read again through the sources with the caller's rights and masks; a kind the caller may not open is `403 DRS-5002` "no access" |
| `POST` | `/builder/designs/{id}/autodesign` | drafts a Sutra from the samples as `/builder/design` does, keeps it as the design's Sutra and answers the draft with `rev` |

#### Drafting a screen: design and suggest

| Method | Path | Notes |
|---|---|---|
| `POST` | `/builder/design` | body `{"samples": [...], "kind": "economy"}` (or `{"shape": {schema, roles}, "samples": [...]}`); answers `{yaml, reasons, alternatives, pruned, preview, samples}` |
| `POST` | `/builder/suggest` | body `{"shape": {schema, roles}, "path": "$.profile", "at": "$.rows[].GROWTH"}` (or `samples` instead of `shape`); answers `{path, at, suggestions}` |

Both are open to every signed-in user, write nothing, keep no copy and take the same limits as `/builder/shape`
(`413 DRS-5005`, `400 DRS-5001`, `403 DRS-5002`).

- `design`: `yaml` is a complete Sutra (title, strip of at most six figures, panels chosen from the fields' roles, keys
  for links, layout by the inference packing rules). `reasons` says why for `title`, `strip`, each `strip.<label>` and
  each panel id. `alternatives` maps a panel id to its runner-up kinds, each `{kind, score, reason, area, title, options,
  columns}` with the options already filled. With `samples`, the draft is rendered against each of them (Studio's preview
  path, with your masks) and `pruned` lists the panels and strip figures dropped or demoted because they were empty or
  failed for more than `drishti.builder.prune-share` of the samples, each `{panel, kind, action, to, bad, of, reason}`.
  `preview` is the view of the first sample (the view model Studio shows), `null` without samples. `kind` (default
  `sample`) is the entity kind the Sutra matches; you need to be allowed to open it.
- `suggest`: the panel kinds that suit the field at `path`, best first, each `{kind, score, reason, area, title,
  options, columns}`. With `at`, the second field of the same rows (a dimension and a measure, in either order, or two
  measures), the suggestions are for the pair: a pivot with row groups, bars, a scatter. An unknown path is `400
  DRS-5001` ("no such path in the shape").

```bash
curl -s -X POST $B/builder/design -H 'Content-Type: application/json' \
  -d "{\"kind\":\"economy\",\"samples\":[{\"name\":\"showcase.json\",\"document\":$(cat docs/guides/examples/all-panels-showcase.json)}]}" \
  | jq -r '.yaml'
```

### 2.19 Sign-in and user administration

These are summarised here; [ADMIN_GUIDE.md](ADMIN_GUIDE.md) explains users, roles, password rules,
lockout and the audit log in full. User records are held by the server's identity store; the console never
sees password hashes.

| Method | Path | Who | Notes |
|---|---|---|---|
| `POST` | `/auth/login` | console service only | body `{username, password}` → the user; `401 DRS-6004` wrong credentials, `423 DRS-6005` locked |
| `POST` | `/auth/oidc` | console service only | body `{idToken, nonce}`: single sign-on; the server verifies the provider's token and maps groups to roles; `401 DRS-6004` when refused; `403` if SSO is off |
| `POST` | `/auth/sessions` | console service only | body `{username, seconds}` (60 s to 7 days): opens a sign-in session for a user just verified → `201 {id, expiresAt, user}`; `403 DRS-5002` if the user is disabled. Only a hash of the id is stored |
| `GET` | `/auth/sessions/{id}` | console service only | the session and its user as they are now → `{expiresAt, user}` (roles, `enabled`, `mustChangePassword`); `401 DRS-5010` when it ended (signed out, expired, user disabled or deleted) |
| `DELETE` | `/auth/sessions/{id}` | console service only | ends it (sign-out) → `204`. Disabling, deleting or resetting the password of a user ends all their sessions |
| `GET` | `/auth/me` | any signed-in user | the caller's own record; `404 DRS-6001` if the caller has no user record (e.g. `anonymous` with security off) |
| `POST` | `/auth/password` | any signed-in user | body `{current, next}`; `422 DRS-6003` if `next` is too weak |
| `GET` | `/admin/users?q=` | admin | users, optionally filtered |
| `POST` | `/admin/users` | admin | body `{username, displayName, email, desk, roles, enabled, password, mustChangePassword, packs}` → `201`; `409 DRS-6002` exists |
| `GET` · `PUT` · `DELETE` | `/admin/users/{username}` | admin | read, update the profile, delete (`204`; `409 DRS-6006` for the last admin) |
| `POST` | `/admin/users/{username}/enabled` | admin | body `{"enabled": false}` |
| `POST` | `/admin/users/{username}/password` | admin | body `{"password": "..."}` |
| `GET` | `/admin/audit?limit=200&subject=` | admin | audit events `{at, actor, action, subject, detail}`, newest first; a read of a kind whose contract says `audit: every-view` is action `data.view`, subject the kind, detail `surface=…; id=…` or `query=…; rows=N; date=…; through=…` ([ADMIN_GUIDE.md section 8](ADMIN_GUIDE.md#8-who-looked-at-what-the-access-log)) |
| `GET` | `/admin/roles` | admin | role names users may be given |
| `GET` | `/admin/role-definitions` | admin | every role with what it allows: `{name, description, kinds[], raw, author, approve, admin, calc, layout, collaborate, compliance, bi[], permissions[], builtIn, updatedAt, updatedBy, users}` (`permissions`: the module permissions it holds, every one for an administrator) |
| `GET` · `PUT` · `DELETE` | `/admin/role-definitions/{name}` | admin | read; create or replace a role you define (body: `description`, `kinds`, the powers above, and `bi`, a list of `bi`, `bi-author`, `bi-steward`, `bi-admin`: leave it out to keep the role's current ones; `422 DRS-9003` for an unknown power; `permissions`, a list of the module permissions (left out keeps the role's current ones, an unknown one is `400`); delete one you defined (`204`; built-in roles come from configuration and packs and are read-only). Audited. [ADMIN_GUIDE.md](ADMIN_GUIDE.md#3-roles) has the powers in words |
| `GET` | `/admin/role-definitions/permissions` | admin | what a role may be given: `{fixed: [...], families: {"sources:declare:": [root names]}, grantable: [...]}` (`fixed` are `var:system-baskets`, `modules:install`, `sources:upload`, `quality:run`, `quality:hold`, `quality:release` and `issues:manage`; a family's choices are the source roots configured now); Admin, Roles draws one tick box per entry |
| `GET` | `/admin/status` | admin | `{defaultAdminPasswordInUse, users, forceChangeOnCreate, installedPacks}` |

A user record looks like:

```json
{"username":"drishti-dev-admin","displayName":"Drishti dev admin","email":"","desk":"Administration","roles":["admin"],
 "enabled":true,"mustChangePassword":false,"locked":false,"createdAt":"2026-09-30T17:45:57.569465251Z",
 "updatedAt":"2026-09-30T17:45:57.569465251Z","lastLoginAt":null,"passwordChangedAt":"2026-09-30T17:45:57.569465251Z","packs":null}
```

```bash
curl -s $B/admin/status | jq -c .
```

```json
{"installedPacks":["world-economy","world-development","national-statistics","oecd","central-banks","funds","us-equities","core","gleif","market_data","news-and-markets","official-news","gdelt-events"],"defaultAdminPasswordInUse":true,"users":3,"connectorSupersededFiles":0,"forceChangeOnCreate":false,"defaultPasswordUsers":["drishti-dev-admin","drishti-dev-analyst","drishti-dev-market"]}
```

`defaultAdminPasswordInUse: true` is a warning: change the seeded admin's password before production.

### 2.20 Deploying a pack archive and the pack's connectors

Admin → Packs from a script ([how it works, with pictures](OPERATIONS_GUIDE.md#9-admin--packs-deploy-an-archive-history-and-roll-back);
the CLI wraps these: `drishti.py server packs deploy|history|rollback|datasource get`). Every call needs an administrator, and a personal token the `packs:admin` scope.
Every change is audited (`pack-upload-checked`, `pack-deployed`, `pack-rolled-back`; connector changes are listed [below](#222-connectors-apiv1adminconnectors)). The settings of a pack's connectors are not in the archive: see [Connectors](#222-connectors-apiv1adminconnectors).

| Method | Path | Notes |
|---|---|---|
| `POST` | `/admin/packs/deploy` | The archive (`.tar.gz` from `pack bundle`, or `.zip`) **as the raw request body** (`Content-Type: application/octet-stream`). Optional headers: `X-Drishti-Filename`, `X-Drishti-Sha256` (the expected checksum), `X-Drishti-Signature` + `X-Drishti-Publisher` (Ed25519 over the archive bytes, base64, by a key in `drishti.packs.registry.trusted-keys`). Verifies and previews; **changes nothing**. `200` with `{ok, file, size, sha256, pack, version, checks[], preview, bi, uploadId, expiresAt}` (`bi`: the pack's `config/rupaka` content, `{items, kinds, counts, plan}` with a dry run of its import, [README.md](rupaka/README.md)): `ok` is false when any check failed (and then there is no `uploadId`). `413 DRS-5005` above `drishti.packs.deploy.max-archive-mb`; `400` for an empty body |
| `POST` | `/admin/packs/deploy/{uploadId}?acceptBreaking=false` | Deploys the verified upload: swaps the files into `drishti.packs.installed-dir` (keeping the replaced version), checks every loaded pack with it, then puts the new version to use at once, with no restart (`restarting` is `false`), putting the old files back if the pack cannot be used. The answer carries `bi: {items, loaded, importId, counts}` or `{loaded: false, problem}` when the pack held BI content (a refusal of that import does not undo the deploy; `acceptBreaking=true` also forces a dataset change that breaks others' reports, bi-admin). `409` when the preview has breaking changes and `acceptBreaking` is not `true`; `404` for an unknown or expired upload (it is used once) |
| `DELETE` | `/admin/packs/deploy/{uploadId}` | Throws a verified upload away: `{discarded}` |
| `GET` | `/admin/packs/samples` | Who sees sample packs: `{mode (visible, developers, hidden), configured, overridden, modes, samples[]}`. Admin. |
| `PUT` | `/admin/packs/samples` | `{"mode": "visible" \| "developers" \| "hidden" \| "default"}`: saves the mode (it overrides `drishti.packs.samples`; `default` removes the saved setting), applies it at once (`hidden` unloads the sample packs) and audits it (`pack-samples`). `400` for any other mode. |
| `GET` | `/admin/commands` | The switches, for the administrator's view of Functions ([ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)): every command of the loaded packs, grouped by pack, `{node, hash, newest, total, off, roles[], nodes[{node, self, state, hash, inStep}], packs[{name, code, title, on, neededBy[], since, actor, reason, commands[{code, kind, label, description, example, on, since, actor, reason}]}]}`. `description` is the data contract's; `nodes` says which version of the switches each server of the cluster holds. Admin; never a token. |
| `POST` | `/admin/commands` | `{"reason": "...", "changes": [{"scope": "command" \| "pack", "name": "regulatory-capital", "on": false}]}`: applies the batch (at most 500 changes, a reason of at most 500 characters, kept in the audit log as `command-disabled`, `command-enabled`, `pack-disabled`, `pack-enabled`); a pack another enabled pack builds on cannot be switched off. The scopes this route writes are `command` and `pack`; every scope of the ledger and who writes it: [SWITCHES.md section 2](../architecture/SWITCHES.md). Written to this server's database and spread to every server of the cluster within seconds; the answer is the list as `GET` gives it. `400 DRS-5001` for an unknown command, pack or scope. Admin; never a token. |
| `GET` | `/admin/commands/history?scope=&name=&limit=200` | The changes, newest first: `{items[{scope, name, grantee, on, reason, actor, at, node}]}` (`scope` and `name` together narrow it to one switch). Admin; never a token. |
| `GET` | `/admin/engines` | Admin → Engines ([ADMIN_GUIDE.md section 21](ADMIN_GUIDE.md#21-compute-engines-on-or-off)): every compute engine of this server, `{node, dir, running, installed, memoryBytes, heapMaxBytes, engines[{id, title, about, installed, state, reason, on, liveOn, restartNeeded, memoryBytes, threads, datesOpen, inFlight, needs[], uses[], neededBy[], usedBy[], source, alias, overridden, file, fileExists, checksum, hides{words, menus, help, bi, cli, playgrounds, ...}}], cluster{on, self, peers{node: {engine: state}}, available{engine: bool}}}`. `state` is running, off, starting, stopping, blocked (with `reason`) or not installed; `source` is where the switch's value comes from. Admin; never a token. |
| `POST` | `/admin/engines` | `{"reason": "...", "node": "", "changes": [{"engine": "regulatory-capital-sa", "on": false}], "withNeeds": false, "withDependents": false}`: the batch, checked as a whole for the dependencies (`409 DRS-1021` in words, nothing changed); each change recorded in the switch ledger for that node (no file is written) and taking effect live (off drains the requests in flight up to `drishti.engines.drain`), or `restart needed` (the in-memory lake on), or `recorded` (a launch setting above the ledger still decides). The answer is the list as `GET` gives it plus `outcomes[{engine, on, outcome, detail}]`. `node`: another node of the cluster, sent there signed (`forwardedTo` in the answer). Audited as `engine-enabled`, `engine-disabled`, `engine-refused`. A reason is required (a blank one is `400`; at most 500 characters). Admin; never a token. |
| `POST` | `/net/engines` | The same batch as `POST /admin/engines` (its `node` empty), sent by another node's Admin → Engines for an administrator there and signed with the cluster key: applied on this node, answered as `POST /admin/engines` answers. A call not signed by a node of this cluster is `403`. Node-only; never a token. |
| `GET` | `/admin/engines/history?limit=100` | The changes, newest first: `{node, changes[{at, engine, change, who, why, node, outcome, detail}]}`; an edit of the file by hand is `edited in the file` with no `who` or `why`. Admin; never a token. |
| `GET` | `/admin/modules` | every module's state and the cluster's modules x nodes matrix, for administrators (contract `admin-modules/2`, [Admin → Modules](#admin--modules-admin-modules2) below) ([ADMIN_GUIDE.md section 22](ADMIN_GUIDE.md#22-modules-on-or-off), [KERNEL_AND_MODULES.md section 19](../architecture/KERNEL_AND_MODULES.md)): `{modules[{id, title, domain, installed, licensed, enabled, on, reason, switchSource, loaded, restartNeeded, brings{engines, packs, connectors, api, words, requires, source}}], licence{customer, modules, validFrom, validTo, signed, development, source}, lenses[{id, title, modules, home}], store, warnings[]}`. Admin; never a token. |
| `POST` | `/admin/modules` | `{"module": "domain", "enabled": false, "reason": "..."}`: the switch, an entry of the switch ledger for the whole cluster (no file is written), audited as `module-switch` with the reason. A module's lenses, functions and packs follow it at once; its code loads or leaves at the next start, and the row carries `loaded` and `restartNeeded` until then. A reason is required; an unknown module is `404 DRS-1025`. Admin; never a token. |
| `GET` | `/admin/modules/status?module={id}` | the same answer as `GET /admin/modules`, narrowed to one module (its row, its problems); no `module`: all. `404 DRS-1025` for an id no node knows. Admin; never a token |
| `GET` | `/admin/modules/available` | the packages in the module folders that the module set does not name: `{contract, folders[], available[{id, version, title, file, fileName, bytes, sha256, short, requires[], addable, problem}]}`. A package that does not read has `id: null`, `addable: false` and the reason in `problem`. Admin; never a token |
| `POST` | `/admin/modules/add` | adds a package: `{"module": "acme" or "file": "/abs/path/acme-1.2.0.dmod", "reason": "...", "entitle": "admins\|everyone\|role,role", "goWithout": ["node"]}` (exactly one of `module` and `file`; `entitle` default `admins`). Answers `{contract, action, module, version, mode: applied\|proposed, state, message, proposal}`. Needs the permission `modules:install`; on a production installation `mode` is `proposed`. See [Admin → Modules](#admin--modules-admin-modules2). Never a token |
| `POST` | `/admin/modules/remove` | removes a module: `{"module": "acme", "reason": "..."}`; same answer and rules as add. `400` for the core, `409 DRS-1036` for a module another installed module requires. Never a token |
| `GET` | `/admin/modules/access` | the Access tab: `{roles[], modules[{id, entitled[], denied[], everyone, rows, policy, dependents[]}]}`: per module the roles granted and denied by the ledger's role rows, whether everyone is granted, whether any role row exists (without one `drishti.modules.entitlement.default` decides), the activation policy (`always`, `on`, `off`) and the modules that require it. The writes are `POST /admin/modules` with a `grantee` ([ADMIN_GUIDE.md section 22.2](ADMIN_GUIDE.md#222-who-may-use-a-module-grant-deny-the-default)). Admin |
| `GET` | `/admin/modules/{id}/settings` | the settings a module's manifest describes (`settings:`, read as `drishti.module.<id>.*`): `{module, prefix, settings[{key, type, group, meaning, retired, source, value}]}`, `retired` the server key the setting replaced (that old key is not read: a site that sets it does not start), `source` saying where each value comes from (`module`: the module's key is set; `default`); a module that declares none is `404`. Admin |
| `GET` | `/modules` | What the console draws for the caller ([KERNEL_AND_MODULES.md section 8](../architecture/KERNEL_AND_MODULES.md)): `modules` (loaded: `{id, title, domain}`), `off` (not loaded: `{id, title, domain, reason}`), `lenses` open to the caller (`{id, title, modules, functions, home}`) and `functions.off`: every function the caller may not use, `{word, module, reason, text}` (`text`: *MEASURE is not available to you: ask your administrator*). Anyone signed in. |
| `POST` | `/modules/word` | the `MODULE` word of the command line: `{text}` answers `{kind, module, address, text, data, bar}` for what the person may see of the modules (list, one module, its commands); `DRS-1001` when the text is not the MODULE word. Reads, writes nothing; a token may call it |
| `GET` | `/modules/{id}/commands` | one module's command words as the person may use them: `{module, commands[]}`; refused when the person is not entitled to the module |
| `GET` | `/modules/doors` | every way into every module that is on, as the caller may use it (menu entries, Home cards, command words, playgrounds, Admin pages): `{doors[{module, kind, id, title, address, state, reason, fix}], missing[...], counts{state: n}}`; a door that is not theirs says so in `reason`, never a live address |
| `GET` | `/modules/doors/open?module={id}&kind={kind}&id={door}` | where a door that picks its record opens now: `{address}`; `403` with the door's words when it is not the caller's, `404` when the module offers no such door |
| `GET` | `/modules/{id}/first-use` | the facts of a module's first-use panel for the caller; `404 DRS-1025` when the module is not theirs or is off |
| `GET` | `/admin/modules/doors` | every door of every module on the site, the missing ones listed apart: the same shape as `GET /modules/doors`. Admin |
| `GET` | `/public/modules/doors` | the addresses the console's menus and cards are drawn from, with no person and no record id: the same shape as `GET /modules/doors` |
| `PUT` | `/modules/mine/{id}` | the person's own switch `{active: true\|false}`, the same step as `MODULE <id> ON\|OFF`; answers the person's modules as `GET /modules` with `text` and `changed`. A person's own state: never a token |
| `DELETE` | `/admin/modules/activation/{user}` | support forgets one person's module choices: `{user, reset}`. Administrators, never a token |
| `GET` | `/admin/engines/{id}/impact` | What turning the engine off hides: `{engine, title, hides{...}, neededBy[], usedBy[], elsewhere[nodes running it], live}`. Admin; never a token. |
| `GET` | `/about`, `/public/about` | Also carry `engines`: `[{id, title, here, cluster}]`, each engine running on this node (`here`) and on any reachable node (`cluster`); the console shows an engine's words, menus and Help only when `cluster` is true. |
| `GET` | `/admin/commands/{code}/impact` | What turning the command off stops: `{code, kind, page, api, uses[{category, label, count, items[{name, owner, detail}]}]}` (the BI datasets that read its kind and what is built on them, saved searches, monitors, alerts, subscriptions, workspaces, shares, embed hosts). Admin; never a token. |
| `GET` | `/admin/retry` | What is failing and will be tried again, by area: `{packs{name{attempt, nextRetryInSeconds, nextRetryAt, lastError, permanent, failingSince}}, connectors{...}, ai{...}, mcp{...}, policy}`. Admin. |
| `GET` | `/admin/settings/paths` | the launch roots this server resolved at start and every other setting that names a folder, each absolute with where it came from (`{roots: [{name, path, from, exists}], anchored: [{key, path, from}]}`; a secret's file is never listed); the same as the start's `resolved paths:` block ([CONFIGURATION.md › Launch roots](../admin/CONFIGURATION.md#launch-roots)). Admin |
| `POST` | `/admin/settings/secret-keys` | which of the given keys are secrets by this server's rule: `{keys: [...]}` answers `{secret: [...]}`. Admin → Configuration asks it for the console's own keys (keys only, never a value), so the rule that masks a value has one home. Admin |
| `GET` | `/admin/settings/proposals` | Admin → Configuration's changes, newest first: `{proposals: [{id, key, area, value, was, reason, proposedBy, proposedAt, state, decidedBy, decidedAt, comment, applied, kind, revision}]}`; `kind` set, reset or restore; `state` proposed, approved, rejected or withdrawn; `applied`: its override row is written. Admin |
| `POST` | `/admin/settings/proposals` | proposes a change `{key, area, value, was, reason}` (`area` server, engines or console; a reason is required). Refused with `DRS-5001` for a secret, another area or a value of more than one line; `DRS-2006` when the key already has a change waiting. Nothing changes until a second administrator approves. Admin |
| `POST` | `/admin/settings/proposals/{id}/approve` | approves `{comment}` (optional); four eyes: never your own (`DRS-2007`). An approval is a row of `drishti_override` (scope `setting`, name `<area>/<key>`) written at once, applied in memory over the files (read at the next start for a restart setting); no file is written. Admin |
| `POST` | `/admin/settings/proposals/{id}/reject` | rejects `{comment}` (optional); four eyes as for approve. Admin |
| `POST` | `/admin/settings/proposals/{id}/withdraw` | its proposer takes it back while it waits. Admin |
| `GET` | `/admin/bindings` | Admin → Data bindings: every kind with `{kind, state, origin, read, binding, neededBy, required, usedBy, lastLoad, reason}` (`state` BOUND, AUTO, DEMO, STALE, MISMATCH, UNBOUND or COMPUTED), `counts`, `unboundRequired`, `off` (each function an unbound required need switched off, with the reason), `problems`, `deprecated` (connector files still listing `kinds:`), `connectors` and the `proposals` waiting ([ADMIN_GUIDE.md section 23](ADMIN_GUIDE.md#23-data-bindings)). Admin |
| `POST` | `/admin/bindings/reload` | reads `config/bindings.yaml` again and applies it at once (no restart); answers as the GET. Admin |
| `GET` | `/admin/bindings/map` | Admin → Data bindings → Tables read: each kind's read connectors with their layer (template or site file), plugin, lake and resolved table, and whether that table exists; a connector whose settings cannot be resolved or whose site file is unusable is listed with why. Admin |
| `GET` | `/admin/cluster/modules` | the node × module part placement matrix (CLUSTER_GUIDE.md section 1.9): `self`, `file`, `version`, `nodes` (id, tags, up), `parts` (module, part, class, memoryMb, maxNodes, placed, up, owner, status `placed`/`not-placed`/`unavailable`/`in-process`, `cells` per node `ACTIVE`/`STANDBY`/`DOWN`/`NOT_PLACED`/`IN_PROCESS`), `problems`, `placement` (the file), `plans` waiting. Admin |
| `POST` | `/admin/cluster/placement/plans` | plans a placement `{placement, reason}` (the whole file): the matrix before and after and warnings. Refused with `DRS-1030` (a heavy part over max-nodes or on every node without `allow-all`, an unknown part, a built-in module, a file that does not read). Admin, never a token |
| `POST` | `/modules/needs` | `{items: [{id, text}]}`: for each saved item whose text uses a switched-off module, `[{module, title, state, words}]` ("needs module X"); any signed-in person |
| `GET` | `/modules/route?path=/m/<id>/…` | a module console path's answer from the route table: 200, 308 or 404 (off or unknown) |
| `POST` | `/admin/cluster/placement/plans/{id}/apply` | applies the plan `{comment}`: another administrator (`DRS-2007`), refused with `DRS-1031` when the cluster changed since the plan; writes the next version, applies it at once and sends it to every member. `/reject`, `/withdraw` (the proposer) close it. Admin, never a token |
| `POST` | `/admin/cluster/placement/reload` | reads `config/placement.yaml` again; answers as the GET. Admin, never a token |
| `POST` | `/admin/bindings/proposals` | proposes a kind's binding `{kind, binding, reason}` (`binding` null removes it; a reason is required). Refused with `DRS-1029` for a computed kind, a connector no file defines, a host or credential, demo with `read`; `DRS-2006` when the kind already has a change waiting. Admin |
| `POST` | `/admin/bindings/proposals/{id}/approve` | approves `{comment}`; four eyes (`DRS-2007` for your own). Writes Drishti's own copy `<data>/admin/bindings.yaml` (the old one kept as `.bak`; `config/bindings.yaml` is never written, and while the copy exists it is the one read) and applies it without a restart; audited. Admin |
| `POST` | `/admin/bindings/proposals/{id}/reject` | rejects `{comment}`; four eyes as for approve. Admin |
| `POST` | `/admin/bindings/proposals/{id}/withdraw` | its proposer takes it back while it waits. Admin |
| `GET` | `/admin/settings/proposals/overrides` | the override rows in force: `{overrides: [{area, key, value, actor, reason, version, at}]}`; `?area=` server, engines or console. Admin |
| `GET` | `/admin/settings/proposals/overrides/history` | `?area=&key=`: the earlier values of one setting's row, newest first: `{history: [{id, value, reset, version, actor, reason, at}]}`. Admin |
| `POST` | `/admin/settings/proposals/overrides/reset` | `{area, key, reason}`: proposes withdrawing the row so the file's value is in force again (`DRS-2005` when there is none). It answers the proposal (`kind` reset, `state` proposed, `applied` false): nothing changes until a second administrator approves it (`.../{id}/approve`, `DRS-2007` for your own), the same four eyes as any change. Audited. Admin |
| `POST` | `/admin/settings/proposals/overrides/restore` | `{area, key, revision, reason}`: proposes putting an earlier value (an `id` of the history) back (`kind` restore); applied as a new row only when a second administrator approves it. Audited. Admin |
| `GET` | `/admin/settings` | the settings in effect on this server (Admin → Configuration shows them beside the defaults of [CONFIGURATION.md](../admin/CONFIGURATION.md#every-setting)): `{settings: [{key, value, origin, source, secret}], profiles}`, every key of the `drishti`, `server`, `spring`, `management`, `logging` and `springdoc` trees a file, argument or pack contributes. `origin`: `default` (the bundled `application.yaml`), `file` (`source` names it), `env` (`source` names the variable), `argument`, `system-property`, `pack` or `other`. A list's items come joined. Secrets never: a key with a word secret, password, token, key or credential in it (and the known secret settings) answers `••••` (empty when unset), and a URL's user information is masked. Admin |
| `POST` | `/admin/retry/{area}` | **Retry now**: `area` is `packs`, `connectors` (optional `?name=` for one), `ai`, `mcp` or `all`. Tries at once and answers what was tried plus the new state; audited (`pack-retry-now`, `connector-retry-now`, `ai-retry-now`, `mcp-retry-now`). Admin; a token needs the `packs:admin` scope. `400 DRS-5001` for another area. |
| `POST` | `/admin/packs/{name}/load`, `/unload` | Loads or unloads a pack at once, with no restart: `{name, added, loaded[], reloaded[], unloaded[], problems{}, restartFor[], restarting: false, note}`. `restartFor` is always empty: roles, graph, search columns, formats, hints, About pages, routes and sample folders are swapped in live too. `400` with the reason when the pack does not check out, or when an unload is refused because a loaded pack extends it. |
| `GET` | `/admin/packs` | Admin. Every pack, loaded or only on disk: `{name, title, description, version, loaded, enabled, added, sample, problem, retry, connectors[], extends[], requiredBy[], kinds[], mnemonics[], updatedAt, updatedBy}` |
| `GET` | `/admin/packs/{name}/detail` | Admin. What a loaded pack brings, for Admin → Packs → the pack: `{name, code, routes, kinds: [{kind, mnemonic, label, declaredForm, formFields[], about, glossaryTerms}], sutras, connectors, about…}`. `404 DRS-1001` for a pack that is not loaded; it reads no data, so it works while the pack is off |
| `GET` | `/admin/packs/history?pack=&limit=` | Newest first: `history[]` of `{at, action (deploy, rollback, reverted), pack, version, previous, by, detail, sha256?}`, and `kept{pack: [{version, keptAt}]}` (the versions a rollback can go to; `shipped` when an installed copy hides the one that ships with the server) |
| `POST` | `/admin/packs/{name}/rollback?version=` | Goes back to a kept version (omitted: the newest kept; `shipped`: remove the installed copy). Same safe restart. `400` when there is no such version. `{restored, replaced, restarting, note}` |
| `GET` | `/admin/packs/{name}/datasource` | **Read only.** A loaded pack's connectors: `{pack, directory, connectors[], missing[]}`, each connector `{name, state, health, plugin, kinds (from this pack), origin (file, pack, application), defined, problems[]}`; `missing` names the connectors the pack uses that nothing defines. Changes to a connector go through `/admin/connectors` |
| `POST` | `/admin/packs/deploy/{uploadId}/connectors` | The **Create connectors** step: writes `config/connectors/<name>.yaml` from the pack's templates for the connectors the site lacks (never overwrites an existing file); audited as `connector-generated`. The upload answer of `POST /admin/packs/deploy` carries `connectors: {names, missing, creatable}` so a script can see them first; deploying without this step is fine, the pack's templates are written at the next start anyway |

```bash
curl -s -X POST $B/admin/packs/deploy -H 'Content-Type: application/octet-stream' -H 'X-Drishti-Filename: my-pack-1.1.0.tar.gz' \
     --data-binary @dist/my-pack-1.1.0.tar.gz | jq -c '{ok, uploadId, checks: [.checks[] | {name, ok}], counts: .preview.counts}'
curl -s -X POST "$B/admin/packs/deploy/$ID?acceptBreaking=true" | jq -c '{deployed, previous, restarting}'
```

### 2.21 Packs from a signed registry

Admin → Packs → Registry from a script ([BUILD_GUIDE.md](BUILD_GUIDE.md) publishes to one;
[ADR 018](../architecture/DECISIONS.md) explains the signing). Administrators only; a personal token needs `packs:admin` for the `POST`s.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/registry` | `{url, configured, packs: [{name, version, title, description, requires, publisher, trusted, size, installedVersion, loadedVersion}]}`, by pack name and newest version first. With no registry configured (`drishti.packs.registry.url` empty) it is `{"url": "", "configured": false, "packs": []}` |
| `POST` | `/admin/registry/{name}/{version}/install` | downloads the archive, checks the publisher's signature against `drishti.packs.registry.trusted-keys` and the sha256, installs it into `drishti.packs.installed-dir` and loads it with no restart; audited as `pack-installed` |
| `POST` | `/admin/registry/{name}/rollback` | goes back to the version installed before the current one |

#### Admin → Modules (`admin-modules/2`)

The contract of Admin → Modules and of `module add / remove / status / list --available`
([CLI_REFERENCE.md](CLI_REFERENCE.md), [ADMIN_GUIDE.md section 22.4](ADMIN_GUIDE.md#224-adding-and-removing-a-module), design in
[KERNEL_AND_MODULES.md section 4.2.2](../architecture/KERNEL_AND_MODULES.md)). Administrators only, never a token. `admin-modules/2` is
`admin-modules/1` with the fields marked **+** added; a field is removed or renamed only with a new contract number.

`GET /api/v1/admin/modules` answers (the fields of contract 1 are in KERNEL_AND_MODULES.md; the fields added by contract 2 are marked **+**):

```json
{
  "contract": "admin-modules/2",
  "self": "drishti-main", "kernel": "…", "counts": {"modules": 10, "…": 0},
  "fingerprint": {"…": "…"}, "nodes": [{"id": "drishti-main", "…": "…", "hostLibraries": {}}],   // hostLibraries: per node, the host libraries of its modules ({module: {library: version, ready, refusal}}; KERNEL_AND_MODULES.md section 4.2.2)
  "modules": [{
    "id": "acme", "title": "Acme", "installed": true, "enabled": true, "on": true, "loaded": true, "version": "1.0.0",
    "state": "loaded", "cells": [{"node": "drishti-main", "state": "loaded", "differs": false}], "problems": [],
    "required": false,                       // + the core: it cannot be removed
    "requiredBy": ["trading"],               // + installed, on modules that require it
    "removable": false,                      // + not the core, and requiredBy is empty
    "removeNote": "required by trading: remove those first"   // + the words, or null
  }],
  "available": [{                            // + packages the module set does not name
    "id": "esg", "version": "1.0.0", "title": "ESG", "file": "/opt/drishti/modules/esg-1.0.0.dmod", "fileName": "esg-1.0.0.dmod",
    "bytes": 184320, "sha256": "…64 hex…", "short": "5d1c0b6a", "requires": ["market_data"], "addable": true, "problem": null
  }],
  "pending": [{                              // + four-eyes proposals still waiting
    "id": "mod-3f9a1c7e2b40", "action": "add", "module": "esg", "version": "1.0.0", "file": null, "entitle": "admins",
    "reason": "…", "proposedBy": "ana", "proposedAt": "2026-12-06T14:00:00Z", "state": "pending",
    "decidedBy": null, "decidedAt": null, "comment": null
  }],
  "install": {
    "modulesFolder": "/opt/drishti/modules", "steps": ["…"], "text": "…", "note": "…",     // as in version 1
    "mayInstall": true,                      // + the caller holds modules:install
    "fourEyes": true,                        // + add and remove are proposals here (production, or drishti.modules.four-eyes: on)
    "runtime": {"available": false, "says": "adding and removing while the server runs is not available on this server (it has no module set service: no override store or no module node): …"},   // +
    "folders": ["/opt/drishti/modules"],     // + the module folders offered
    "commands": ["python tools/drishti.py module list --available", "…"]                                                          // +
  },
  "licence": {}, "lenses": [], "store": {}, "warnings": []
}
```

A cell's `state` is one of `loaded`, `off`, `not-placed`, `leaving`, `refused`, `stale`, `on`, `absent`, `unknown`; the states `staged` and
`waiting-for-file` (a cluster rollout in progress) are added by the rollout and are drawn as they come. A page draws *Add* only when
`install.mayInstall` is true and an add is offered for an `available` row with `addable: true`; it draws *Remove* for a row with
`removable: true`. When `install.runtime.available` is false the actions are still offered (the server refuses them in words, below); the
page shows `install.runtime.says`.

`POST /api/v1/admin/modules/add` and `/remove` answer:

```json
{"contract": "admin-modules/2", "action": "add", "module": "esg", "version": "1.0.0",
 "mode": "applied", "state": "active", "message": "esg is added", "proposal": null}
```

`mode` is `applied` (the server did it; `state` is where the module set now has it: `staged`, `active` or `leaving`) or `proposed` (four
eyes: nothing ran; `state` is `pending` and `proposal` is the item in the Approvals inbox, kind `module`, decided with
`POST /approvals/module/{id}/approve` or `/reject` by a second administrator holding `modules:install`, never its maker).

| Status | Code | When |
|---|---|---|
| 400 | DRS-5001 | no reason (or over 500 characters); neither or both of `module` and `file`; a relative or non-`.dmod` file; a package that does not read; a bad `entitle`; the core named for removal |
| 403 | DRS-5002 | not an administrator, or no `modules:install` |
| 403 | DRS-2007 | the second administrator is the person who proposed it |
| 404 | DRS-1025 | no available package of that id; no installed module of that id; a file that is not on the server's machine |
| 409 | DRS-1036 | already installed; a requirement not installed (the words name it); a module that others require |
| 409 | DRS-2006 | a change of that module already waits for a decision; the proposal is already decided |
| 409 | DRS-1033 | the server is one of a cluster (more than one member): a module is not added or removed while the servers run; stop the cluster, change the module folder on every node and start it again. Nothing changed, nothing queued, nothing audited as done; `install.runtime` of the page's answer says `available: false, cluster: true` |
| 503 | DRS-1032 | no runtime behind add and remove on this server: *… is not available on this server (it has no module set service: no override store or no module node)*. Nothing changed, nothing is queued, nothing is audited as done |

Every step is audited: `module-add`, `module-remove`, `module-proposed`, `module-approved`, `module-rejected`, `module-withdrawn`, each
with the module, the reason and the actor. A package is added only from a module folder or from a `.dmod` an operator placed on the
server's machine: the API takes no bytes. The settings are `drishti.modules.four-eyes` (`auto`, `on`, `off`) and the folders
(`drishti.modules.home`); the permission is `modules:install` (Admin → Roles).

### 2.22 Connectors (`/api/v1/admin/connectors`)

A **connector** is a site resource: one YAML file in `config/connectors/` whose file name is the connector's name. A pack names the connectors it reads
through; it does not carry their settings ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors) is the reference; the CLI wraps these calls:
`drishti.py connector list|get|apply|delete|test|plugins|enable|disable|reset|history`). Every call needs an administrator, and a personal token the
`packs:admin` scope for the writes (the reads are administrator-only). From the console the same-origin and CSRF rules apply. Every change is audited, with setting
*names* and never values: `connector-saved`, `connector-deleted`, `connector-reset`, `connector-enabled`, `connector-disabled`, `connector-restored`,
`connector-tested`, `connector-generated` (a file written from a pack's template at start) and `connector-migrated` (an old data-source override moved into a file).

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/connectors` | Every connector: `origin` (`file`, `pack`, `application`), `plugin`, `kinds`, `enabled`, `state`, `health`, `lastUpdate`, `updated`, `etag`, `problems`, `usedBy` (the packs and kinds); plus `directory`, `watch`, `misnamed`, `fileProblems`, `deprecated`, `knownKinds` |
| `GET` | `/admin/connectors/plugins` | The plugins and the settings each reads: `name`, `type`, `required`, `default`, `description`, `secret`, `group`; `tls` says whether the shared TLS section applies |
| `GET` | `/admin/connectors/{name}` | The effective settings (credentials masked), the file `text`, `etag` (also the `ETag` header), `usedBy`, `packDefault` (the pack's template), `history`. `404 DRS-5033` for an unknown name |
| `GET` | `/admin/connectors/{name}/suggestion` | What a loaded pack suggests for a connector of that name, to pre-fill **New connector**; `404 DRS-5033` when no pack does |
| `GET` | `/admin/connectors/types/{type}/readme` | A connector type's README (the README standard: a plugin's `plugins/drishti-plugin-<x>/README.md`, carried in its jar; a built-in's `docs/connectors/types/<type>/README.md`): `{connector, meta, markdown, source}`, `meta` its front matter (`category`, `summary`, `capabilities`, `settings`, `auth`, `licence`, `windows`, `doc`); `404 DRS-5033` for a type without one |
| `PUT` | `/admin/connectors/{name}` | Create or change. Body `{"text": "<yaml>"}` or the form's fields. The edit is **data, not a file**: it is stored as the connector's Admin override, a row of `drishti_override` in the Drishti database (only what differs from the pack's template and the operator's site file; a literal credential is refused), merged over them in memory and served by every node of a cluster after one gossip round. The server never writes or removes a file in `config/connectors/`. An existing connector needs `If-Match: <etag>`; `?confirm=true` after switching off a connector packs use. Validates, applies to that one connector without a restart. `422 DRS-5031` when invalid; `409 DRS-5032` for a stale `If-Match` or a missing one on an existing connector |
| `DELETE` | `/admin/connectors/{name}` | Delete in Admin (`If-Match`; `?confirm=true` when packs use it). A connector only an Admin override defines is gone with it. A connector the operator's site file or a pack's template still defines is **switched off in the switch ledger and hidden** (no file is removed); the answer's `message` says so and names the file to remove yourself |
| `POST` | `/admin/connectors/{name}/enabled` `{"enabled": false, "reason": "..."}` | Switch on or off for the whole cluster: an entry of the switch ledger; the connector's file is never written (`?confirm=true` when packs use it) |
| `POST` | `/admin/connectors/{name}/reset` | Withdraw the Admin override: the pack's template and the operator's site file decide again; the withdrawn text stays in the history |
| `POST` | `/admin/connectors/{name}/test` | Try a draft (the same bodies as `PUT`; its `kinds`, the kinds the connector designer means to bind it to, are the kinds asked about besides those its packs and bindings give) or, with no body, the saved file: a throwaway instance is started, asked what it holds per kind (business dates and counts), and closed. Nothing that runs is changed. Failures come back in words, with a hint for TLS and network errors |
| `POST` | `/admin/connectors/{name}/preview` `{plugin, settings, kinds, kind, date?, limit?}` | The first real records of a kind from a draft's source (the connector designer's Preview): a throwaway instance reads up to `limit` records (default 20, at most 200) of `kind` on `date` (or the latest) and is closed; credentials are resolved on the server and never returned; nothing is saved. `{ok, ms, error, rows}` |
| `POST` | `/admin/connectors/{name}/validate`, `/render`, `/parse` | The findings for a draft; the YAML of the form's fields; the form's fields of a YAML. Nothing is saved |
| `GET` | `/admin/connectors/{name}/history/{id}` | The text of an earlier version of the Admin override (the newest 50 are kept in `drishti_override_log`, the same on every node). `GET /admin/connectors/{name}` carries `layers.site` and `layers.override` (each with its `text` and `settings`), `override` (true when one is in force) and `history` |
| `POST` | `/admin/connectors/{name}/restore/{id}` | Put an earlier version back: saved as a new edit and applied |

Validation: the name rule (lower case letters, digits and hyphens, at most 64; `plugins` and `history` are reserved); the plugin exists; required settings are present; types
(`int`, `boolean`, enums); a credential setting is `${ENV_VAR}` or `file:/path` (never a literal, a default inside the reference or a password inside a URL). Unknown
settings and unknown kinds are **warnings**, not refusals. A stale version:

```
$ curl -i -X PUT $B/admin/connectors/site-quotes -H 'If-Match: "0000000000000000"' -d '{"text":"plugin: file\n..."}'
HTTP/1.1 409
{"type":"about:blank","title":"connector conflict","status":409,"detail":"DRS-5032 connector 'site-quotes' changed since you read it (now 3e4b312691e95f5c, you have 0000000000000000); reload it and apply your edit again","code":"DRS-5032"}
```

A kind routed to a connector that has no file answers `404 DRS-1011` and the pack still loads (Admin → Health shows `connectorsNotConfigured`):

```
HTTP/1.1 404
{"title":"connector not configured","status":404,"detail":"DRS-1011 connector quote-archive is not configured: kind 'quote-archive' is routed to it, but no connector file quote-archive.yaml exists (create it in Admin -> Connectors)","instance":"/api/v1/views/quote-archive/Q-1","code":"DRS-1011"}
```

### 2.23 Administration: Artifacts (`/api/v1/admin/artifacts`)

Everything installed (packs, connector files, shipped BI files) in one list, what depends on each, and the safe ways out: disable, uninstall to an archive, restore,
delete for good, and a BI file upload with a dry run (an upload is kept by Drishti under `drishti.admin.bi-uploads-dir`, read after the site's own files). Guide: [OPERATIONS_GUIDE.md section 10](OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely). Every call needs an administrator, and **no personal token may call
any of it** (`* /api/v1/admin/artifacts/**` is in `drishti.security.token-never`). Every action and every refusal is audited (`artifact-disabled`, `artifact-enabled`,
`artifact-uninstalled`, `artifact-restored`, `artifact-purged`, `artifact-pruned`, `artifact-installed`, `artifact-refused`).

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/artifacts` | `{artifacts[], uninstalledDir, keepDays}`; each `{kind (pack, connector, bi), subtype (BI: dataset, report, board, notebook, python), name, title, state (on, off, not loaded, problem), origin (shipped, archive, file, ui, template, application), version, modified, problems[], link}` |
| `GET` | `/admin/artifacts/impact?kind=&subtype=&name=` | What depends on it: `{total, blocked, summary, templated, templatePack, notes[], groups[{category, label, count, more, items[{name, owner, detail}]}]}`; the first 25 names per group, the counts complete. `404 DRS-5040` |
| `POST` | `/admin/artifacts/disable` `{kind, subtype, name, cascade}` | Switches it off and keeps it (a pack off for everyone, a connector `enabled: false`, a BI file hidden from the catalogue). `409 DRS-5041` with `impact` for a pack that enabled packs extend, unless `cascade` (they go off first) |
| `POST` | `/admin/artifacts/enable` `{kind, subtype, name}` | Switches it back on |
| `POST` | `/admin/artifacts/uninstall` `{kind, subtype, name, cascade, confirm}` | Never touches an operator's file: a connector file, a pack of the site's folders or a BI file of the site is switched off and hidden and `note` names the file to remove yourself (no `archive`); a pack deployed from an archive or a BI file uploaded in Admin is moved to `drishti.admin.uninstalled-dir` (`archive`). `409 DRS-5041` (with `impact`) while anything depends on it; `cascade` takes the dependants along (extending packs uninstalled, connectors and BI files switched off) and needs `confirm` = the name (`422 DRS-5043`); `422 DRS-5044` for a connector a pack's template names, a connector with no file, or a pack named in `drishti.packs.enabled`. `{ok, impact, archive, also[], note}` |
| `GET` | `/admin/artifacts/uninstalled` | `{archives[{id, kind, subtype, name, area, rel, at, by, summary, bytes}], directory, keepDays}`, newest first |
| `POST` | `/admin/artifacts/uninstalled/{id}/restore` `{replace, confirm}` | Moves it back, into a folder Drishti keeps only (`422 DRS-5044` for an archive of an operator's file (its folder is not Drishti's to write): its `detail` names the path to copy back yourself). `409 DRS-5042` when the name exists; `replace` archives the one in the way first and needs `confirm` = the name |
| `DELETE` | `/admin/artifacts/uninstalled/{id}?confirm=<name>` | Deletes the archive for good; `422 DRS-5043` without the name |
| `POST` | `/admin/artifacts/bi/check?file=<name>.<kind>.yaml` | The file as the raw body. The dry run: `{valid, name, subtype, problems[], warnings[], exists, replacesImpact}`; writes nothing |
| `POST` | `/admin/artifacts/bi?file=&replace=false&confirm=` | The same body: checks, archives what it replaces (`replace=true`, `confirm` = the name), places the file atomically in `config/rupaka`. `422 DRS-5044` invalid, `409 DRS-5042` name in use |

### 2.24 Data loads: telling Drishti a batch landed

Your ETL loads the data; one call makes Drishti act on it (refresh, verify, evaluate alert rules, tell people) and expectations flag a batch
that did not come. Everything about it (every field, the idempotency rules, the steps, recipes for curl, Airflow, cron and DishtaYantra) is in
[DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed); the CLI is `drishti.py data landed` and `data loads`.

| Method | Path | Notes |
|---|---|---|
| `POST` | `/packs/{pack}/loads` | body `{kind, businessDate (or asOf), status: ready\|failed\|deleted, rows?, rejected?, source?, batchId?, note?}`; an administrator, or a token with the `loads:write` scope whose user's roles open the kind. `201` with the load record (`steps`, `verified`, `alerts`, `notices`, `summary`), or `200` with `duplicate: true` for the same pack, kind, date and batch announced with the same outcome again. `404 DRS-5011` unknown pack, `422 DRS-5012` unknown kind, `400 DRS-4003` bad or future date, `400 DRS-5001` bad status, counts or batch id |
| `GET` | `/packs/{pack}/loads?kind=&date=&status=&limit=`, also `/admin/loads/{pack}` | the pack's history, newest first (administrators, or users whose roles open a kind of the pack: only those kinds) |
| `GET` | `/packs/{pack}/loads/{id}`, also `/admin/loads/{pack}/{id}` | one load |
| `GET` | `/packs/{pack}/loads/expectations`, also `/admin/loads/{pack}/expectations` | what the pack expects and its state: `pending`, `on-time`, `landed-late`, `late`, `missing`, `failed` |
| `GET` | `/admin/packs/{pack}/data` | **Load data** (Admin → Packs → a pack): the kinds the browser can load and where each goes: `{pack, maxMb, kinds: [{kind, connector, folder, key, date, snapshot}]}` (a kind the File connector does not serve carries `problem`). Admin |
| `POST` | `/admin/packs/{pack}/data?kind=&date=&file=` | body: the whole file, a JSON array or JSON Lines (`application/octet-stream`), streamed: one document in memory at a time, up to `drishti.loads.upload-max-mb` (2048). Writes each document as the File connector's row under `<root>/<domain>/<business date>/<kind>.jsonl` (the date field of `ingest.<kind>` in pack.yaml, or `date` / today for a `snapshot` kind; a day loaded again is replaced, atomically), checks every row against the pack's Sutras for the kind (types with no Sutra, fields no Sutra shows), then announces a load per day (refresh, verify, alerts). `{pack, kind, connector, rows, rejected, rejections, days: {date: rows}, files, checks: [{level, type, rows, message}], loads, bytes, millis}`. `400 DRS-5001` a kind the pack does not load here (no `ingest`, not a File connector), not JSON, `413 DRS-5005` over the limit, `409 DRS-5032` another load running. Admin; a token needs `packs:admin`; audited (`data-load-upload`) |
| `GET` `PUT` `DELETE` | `/admin/loads/{pack}/config` | the expectation settings in force; save or remove the administrator's override (administrators; never a token) |

Audited as `data-load-ready`, `data-load-failed`, `data-load-config-changed` and `data-load-config-reset`. `GET /admin/health` lists
`dataLate` and is `DEGRADED` while it is not empty.

**The data inbox** (files dropped in `<data>/dataload/inbox` with a `.ready` marker, loaded by the server: [DATA_GUIDE.md section 7](DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load);
the CLI is `drishti.py dataload`). Administrators; a token needs `loads:write` for the `POST`s and the `DELETE`. While the inbox's engine is off on every
server the paths answer `DRS-1020`. In a cluster the inbox's signals reach the other members through the same
`POST /packs/{pack}/loads`, signed with the cluster key and made as the owner node (`node:<id>`, the service role), which each member takes
as an administrator's announcement.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/dataload` | `{on, owner, node, dir, interval, nextCycleAt, running: {startedAt, trigger}, lock: {run, node, pid, since, heartbeat}, waiting: [{file, size, modified, state}], markersWithoutFile, readyAll, failed: [{file, day, run, reason}], ledger: [the newest 20 lines], cycles: [{run, trigger, started, finished, state: done\|skipped\|failed, why, files: [{file, outcome, reason, pack, kind, versions, rows, rejected}], notices, signals}], settings}`. The keys Admin → Data loads → Inbox draws (every figure in words, so the page computes nothing): `zone`, `nextCycleText`, `ownerText`, `lockText`; `running` gains `{run, node, folder, elapsedText, files: [{file, size, sizeText}], fileCount, bytes, sizeText, timeoutText, heap, nice, tables: [{n, state: waiting\|loading\|committed\|failed\|returned, position, name, label, timeText, files, detail}], tableCount, tableText, summaryText, note}` (from the lock and `inprocess/<run>/load-plan.json`); `board: {waiting: [{file, size, sizeText, modified, code: ready\|ready-all\|not-stable\|no-marker\|next-cycle\|refused, label, detail, next, rule: {n, by, pack, kind, table, date, text} or {error, text}}], waitingCount, readyAll: {since, sinceText, text}, failures: [{file, day, run, reason, report, atText, pack, kind, rejectsText, rejects, retryText}], failedTotal, failedText, duplicates: [{file, run, at, alreadyRun, text, reason}], duplicatesCount}`; `lastCycles: [{time, run, trigger, outcome: loaded\|nothing\|duplicate\|failed-files\|returned\|skipped\|failed\|loading, label, text, versionsText, tookText, notices}]` (today's, newest first; the first also carries `todayCount` and `skippedToday`); `rules: {source, rules: [{n, match, pack, kind, connector, table, date, format, lake}], unmatched, unmatchedText, note}` (`rulesError` when the file cannot be read); `settings` (each key, and `text`); `folders: {outbox, failed, ledger}` |
| `GET` | `/admin/dataload/report?path=` | A report the status links to, by its path under the inbox's folder: a file's `.loaded.json` or `.failed.json`, a loader's `load-<n>.summary.json` or `load-plan.json` (JSON), or `load-<n>.rejects.jsonl` (the first 500 lines, an array). Only under `outbox/` and `failed/`; anything else `400 DRS-5001`, a report no longer kept `404` |
| `POST` | `/admin/dataload/run` | Load now: `{started: true, by}`; while a run still loads none starts: `{started: false, skipped: "skipped: run 20261103T150000Z-drishti-main still loading (12 min)"}` (recorded as a skipped cycle). `400 DRS-5001` the inbox is off here. Audited `dataload.run` |
| `POST` | `/admin/dataload/retry` | body `{file}` (or `?file=`): a failed file and its `.ready` back into the inbox: `{file, from, to, next}`. `404 DRS-1001` no failed file of that name, `400 DRS-5001` a bad name or one in the inbox already. Audited `dataload.retry` |
| `POST` | `/admin/dataload/undo` | body `{loadId}`: what undoing that load would do, nothing changed; `{loadId, confirm}` with `confirm` the same id: the load undone, its rows removed from every Delta and Iceberg table of the inbox's lake, one commit per table and date, a replace restored ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#55-undo-a-load) section 5.5): `{loadId, undone, lines: [{table, format, date, removed, restored, replaced}], text}`. `400 DRS-5001` no id, or the undo failed. Audited (`dataload.undo`). |
| `GET` | `/admin/lakes/tables` | Every table of every lake file with its figures, read from the table's own log (no data file is opened): `{tables: [{lake, root, name, kind, location, format, how, domain, folder, rows, files, bytes, partitionBy, partitions, dates, firstDate, latestDate, version, lastBuild}]}`; a table that cannot be read (on an object store, held in memory, unreadable) carries `error` instead of the figures. Administrators. The console's Admin → Lakes reads it; the console opens no lake folder |
| `GET` | `/admin/lakes/tables/detail?lake=&name=` | One table in full by its symbolic name in its lake file: the figures above and `byDate: [{date, rows, files, bytes, partitions: [[label, rows]]}]` (newest first), `columns: [{name, type, partition, promoted}]`, `partitionColumns`, `idColumn`, `loads: [{run, startedAt, status, mode, dates, rows, rejected, seconds, engine, error}]` (the lake build's run summaries under the lake root, newest 20), and the table's own log as Drishti Lake reads it: `history: [{version, committed, operation, parameters, metrics, engine}]` (newest 50, newest first), `protocol: {applicable, readerVersion, writerVersion, readerFeatures, writerFeatures, words}` (a store that keeps no protocol, such as the files store, has `applicable: false` and says so in `words`) and `properties: {name: value}`. `404 DRS-1001` no such table. Administrators |
| `GET` | `/admin/lakes/runs?limit=` | The newest lines (default 20, at most 500) of each lake root's run log: `{runs: [{lake, line}]}`. Administrators |
| `GET` | `/admin/lakes/maintenance` | Lake maintenance (Admin → Lakes → Maintain, [OPERATIONS_GUIDE.md section 16](OPERATIONS_GUIDE.md#16-lake-maintenance-and-scheduling)): `{tables: [{root, table, lake, name, domain, format, owned, owner, reason, settings, files, size, bytes, error}], schedules: [{name, when, friendly, next, lastRun, tables, paused, by}], history: [last 50 runs], configFile, historyFile, zone, vacuumSafeHours, defaults, running: [run]}`. `owned` is true for a table lake build made; any other is read only (`reason`). Administrators; `503 DRS-5062` in words when the node has no tools folder or no usable Python |
| `POST` | `/admin/lakes/maintenance/command` | `{tables: {root: [domain/table]}, dryRun}` gives `{command, configFile}`: the `drishti.py lake maintain` line doing the same |
| `POST` | `/admin/lakes/maintenance/runs` | `{tables: {root: [domain/table]}, dryRun}` starts a run on this node (`202` and the run `{id, by, dryRun, state: running|done|failed|cancelled, current, done, total, results, entry, error, cancelling, seconds}`); `403 DRS-5002` a table lake build did not make, `400 DRS-5001` a root that is not one of this server's lakes or a bad table name, `409 DRS-5060` a run is already going on that lake. Audited as `lake.maintain.run` |
| `GET` | `/admin/lakes/maintenance/runs/{id}` | One run's progress; the data-load signal of each changed table (sent as the administrator who started it) is in its results once it ends. `404 DRS-5061` no such run |
| `POST` | `/admin/lakes/maintenance/runs/{id}/cancel` | Stops the run before its next table (the table in hand finishes) |
| `PUT` | `/admin/lakes/maintenance/settings` | `{tables, settings: {keep-business-days, target-file-mb, checkpoint, vacuum-hours}}` gives `{saved, warnings, tables}` (saved per table in `<data>/lakes/lake-maintenance.yaml`) |
| `POST` | `/admin/lakes/maintenance/schedules` | `{name, tables: {root: [domain/table]}, days: [mon..sun], at: HH:MM | cron | afterBuild: true}` gives `201` and the schedule; `409 DRS-5060` the name is taken. Schedules run on the server, on the one node that owns them in a cluster |
| `POST` | `/admin/lakes/maintenance/schedules/pause` | `{root, name, paused}`; `404 DRS-5061` no such schedule |
| `POST` | `/admin/lakes/maintenance/schedules/delete` | `{root, name}`; `404 DRS-5061` no such schedule |
| `GET` | `/admin/dataload/choices` | The Upload page's pickers ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#35-upload-a-file-and-build-its-ready-admin--data-loads--upload) section 3.5): `{on, node, maxGb, accepted, newTables, defaultLake, lakes, tables: [{table, kind, pack, connector, key, label}], packs, waiting}` |
| `POST` | `/admin/dataload/upload?file=` | The data file as the raw body (`application/octet-stream`), streamed to `<dataload>/staging/`; `.jsonl`, `.gz`, `.zip`, `.tar`, `.tar.gz`. Refused: a name with a folder, `..` or a leading dot, another type (`400 DRS-5001`), over `upload.max-gb` or the disk floor (`413 DRS-5005`). `{id, file, source, state, size, sha256, rows, suggest, tar, folders}` |
| `POST` | `/admin/dataload/upload/part?file=&id=&last=` | One part of an upload relayed by another node of the cluster |
| `DELETE` | `/admin/dataload/upload/{id}` | Drops an upload not pushed |
| `POST` | `/admin/dataload/pick` | body `{file}`: a file already in the inbox folder with no marker; `{id, ...}` as an upload. Nothing is copied |
| `GET` | `/admin/dataload/item/{id}` | A file's state: `state` `inspecting`, `ready` or `failed`, progress, its SHA-256 and rows, a tar's `folders` (each table, dates, rows). Its owner's only: `404` for anyone else |
| `POST` | `/admin/dataload/ready/preview` | body the form `{item, table, pack, kind, connector, lake, businessDate, mode, newTable, key, folders, hold}`: `{text, errors: {field: words}, derived}` |
| `POST` | `/admin/dataload/ready/check` | The form with `item`: `{checks: [{status: pass\|warning\|refused, text, fix, field, value, tick}], blocked, tick, text, errors}`. `field` and `value`: a one-click fix |
| `POST` | `/admin/dataload/ready/read` | body `{text}`: a `.ready` as the form's fields, or `{refused}` |
| `POST` | `/admin/dataload/ready/push` | The form with `item` and `ackReplace`: the data file then the `.ready` into `inbox/`: `{file, marker, sha256, rows, text, hold, node, nextCycleText}`. `409 DRS-5008` a refusal, a missing tick, or that name already waiting. Audited as `dataload.push` |
| `GET` | `/admin/feeds?runs=30` | The data feeds ([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md) section 6; Admin → Data loads → Feeds): `{feeds: [{feed, title, lake, load, enabled, schedule, licence, licenceUrl, internalOnly, datasets, lastRun, lastStatus, lastExit, lastTrigger, seconds, lastSuccess, rows, businessDate, failuresSinceSuccess, failed, lastError, running}], runs: [the newest ledger lines], ledger, config, failing}`, from `config/feeds/*.yaml` and `<data>/datafeeds/ledger.jsonl` |
| `POST` | `/admin/feeds/{feed}/run` | Run now: `tools/drishti.py feed run <feed> --trigger admin` started in the background with the server's data folder: `{started: true, pid, log, by}`; while the feed's lock is held `{started: false, skipped}`. `404 DRS-1001` no such feed, `400 DRS-5001` the installation's tools are not there (`drishti.feeds.root`). Audited `feed.run` |

### 2.25 Administration: node readiness and the drain before a stop

This server as a node of a cluster ([CLUSTER_GUIDE.md](CLUSTER_GUIDE.md#71-health-endpoints)).
Administrators; a personal token needs the `node:drain` scope for the `POST`.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/node` | `{node, drained, since, safeToStop, parts: [{name (net, and each engine that holds work), draining, detail, safeToStop}], readiness: {status (UP, DOWN, OUT_OF_SERVICE), enabled, waitingFor: {gate: [line]}}}`: what `/actuator/health/readiness` waits for (joining, an engine's newest date opening, an owned shard not ready) and the drain's state |
| `POST` | `/admin/node/drain` | body `{"on": true}` (no body: on) drains Drishti\*net's forwarding and the shards of any engine at once and turns readiness `OUT_OF_SERVICE`; `safeToStop` once every part has handed its work over (the forwarding after `drishti.node.drain.settle-seconds`, the shards once none is held here). `{"on": false}` takes the node back (a restart does too). The same answer as the `GET`. Audited as `node-drain`, `node-undrain`. The server's own drain on a stop (`drishti.node.drain.on-stop`), `drishti.py node drain` and the rolling upgrade runner (`drishti.py cluster roll`) use it |

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_DRAIN_TOKEN" -H 'Content-Type: application/json' -d '{"on":true}' $B/admin/node/drain | jq '{drained, safeToStop}'
until curl -s -H "Authorization: Bearer $DRISHTI_DRAIN_TOKEN" $B/admin/node | jq -e .safeToStop >/dev/null; do sleep 5; done
```

### 2.26 Administration: health and caches

| Method | Path | Notes |
|---|---|---|
| `GET` | `/admin/health` | admin. Everything Drishti depends on, in one answer, including `disk` (`{path, totalBytes, freeBytes, guardBytes, state (ok, amber, red), folders: [{name, path, usedBytes, limitBytes, state, oldest}]}`; red makes the status `DEGRADED`), `tmp` (`{base, path, bytes, files}`: the server's temp folder `drishti-<pid>`, [CONFIGURATION.md](../admin/CONFIGURATION.md#temporary-folders-drishtitmp-dir-and-the-consoles-tmp_dir)). `server` carries `rssMb`, the process's resident memory (`VmRSS` of `/proc/self/status`; null off Linux). `ai`: `off` or `on`, the AI layer's one switch (`drishti.ai.enabled`, off as shipped). `status` is `UP`, `DEGRADED` or `DOWN`; `components[{type, name, status, reasons, checkedAt}]` lists every engine, connector, pack and module, worst first, with a part's `status` one of `UP`, `DEGRADED`, `SUSPENDED` or `DOWN` ([LIFECYCLE.md section 7](../architecture/LIFECYCLE.md#7-health-and-stats)). Cheap enough to poll every few seconds |
| `GET` | `/admin/busy` | admin. Busy protection ([OPERATIONS_GUIDE.md section 14.7](OPERATIONS_GUIDE.md#147-busy-protection-refuse-politely-never-fall-over)): `{enabled, state (fine, getting full, new heavy work waits, new sign-ins wait, everything let through, off), waitingSince, override: {mode, reason, by, since, until, minutesLeft, maxMinutes}, gauges: [{id (memory, loads, requests, disk), label, value, warn, refuse, state (ok, warn, wait), words, note, ...}], refusals: {last15Minutes, people, sinceStart, rows: [{at, who, what, why, code, retryAfterSeconds}]}}`; the same is `busy` in `/admin/health` |
| `PUT` | `/admin/busy/override` | admin, never a token. `{mode: automatic \| open \| hold, reason, minutes}`: let everything through or hold all new heavy work for 1 to `drishti.admission.override-max-minutes` minutes (a reason is required; `400 DRS-5001` without one), or back to automatic at once; audited as `busy-override`; answers as `GET /admin/busy` |
| `GET` | `/admin/alerts` | admin. Everyone's alert rules (`rules`), the board tiles that notify (`boards`) and, under `platform`, the platform alert rules (from `config/alerts/platform-alerts.yaml`, with any rule that could not be read and why), the open alerts (rule, severity, value, threshold, since) and the recent closed ones; the same alerts appear on Admin → Health and in administrators' inboxes ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md)) |
| `GET` | `/admin/caches` | admin. `{memory, disk, caches}`. `memory`: the cache budget (`budgetBytes`, `usedBytes`, `cacheShare`, `pools`) and the heap (`heapMaxBytes`, `heapUsedBytes`); `disk`: `freeBytes`, `guardBytes`, `state` and each folder's `usedBytes` against `limitBytes`; `caches`: one row each, `{name, owner, type, where (heap, mapped, disk), path, sizeBytes, limitBytes, entries, limitEntries, ttlSeconds, oldestAgeSeconds, hits, misses, freshness, dates, lastPurge {at, by, date}, stats}` (a value it cannot say is null): `engine`, `history`, `memory-budget`, every connector that caches, the caches an engine registers under its own name, `bi.results`, `bi.layers`, `security.pack-access`, `connectors.id-maps`. |
| `GET` | `/admin/lakes/files?check=false` | admin. Every lake of the lake files (`config/lakes/`, [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)) and its tables, read-only, as Admin → Lakes lists them: `{dir, lakes: [...], error?}`; a lake file the reader refuses gives `lakes: []` and the refusal in `error`, so the page always opens; `check=true` adds `findings`, each local table compared with its lake file (format, partition columns, promoted columns); `drishti.py lake show`, `lake check` |
| `GET` | `/admin/lakes/memory` | admin. The in-memory lake ([the in-memory store](stores/memory.md)): `{stores: [{name, owner, contract, format, capBytes, usedBytes, allocatedBytes, releasedBytes, files, refusals, lastRefusal, directLimitProblem}], tables: [{name, store, path, source, mode, state (empty, refilling, ready, evicted, failed, refused, remote), stateWords, since, words, bytes, fileBytes, files, decodedBytes, ratio, rows, version, lastRefill, nextRefill, pinned, evictions, refusals, compactions, savedTodayBytes, savedTotalBytes, contract}], warm, compaction: {enabled, idleOnly, rewrites, savedTotalBytes, waitedForRoom, lastRun}, health: {state, problems, host, directLimitBytes, directNeededBytes}, guard: {refusals, downloads}}`; ids and counts only, never a value of the data; `drishti.py lake memory status` |
| `GET` | `/admin/lakes/memory/jobs?table=&limit=100` | admin. The replenish jobs' runs, newest first: `{runs: [{table, at, trigger (warm-up, schedule, signal, after eviction, by <user>, compaction, eviction), outcome (ok, failed, refused, evicted), rows, bytes, version, millis, message}]}`; `drishti.py lake memory jobs` |
| `POST` | `/admin/lakes/memory/refill/{table}` | admin. Queues a run of the table's job now (`404 DRS-1001` for no such table; `400` when its store is owned by another node); audited as `lake.memory.refill`; `drishti.py lake memory refill <table>` |
| `GET` | `/admin/data-out` | admin. Arrow Flight on this node ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md), Admin → Data out, both views): `{service: {enabled, running, port, tls, mutualTls, memory: {used, cap}, problem, forms, batchRows}, nodes: [{id, host, port, self}], live: [{id, person, onBehalfOf, token, form, request, part, stream, started, rows, bytes, sequence, memory, node}], recent: [{at, person, onBehalfOf, tokenId, form, request, part, stream, rows, bytes, millis, node, refusal}], limits: {default, roles}, tokens: [{id, user, name, scopes, expiresAt, lastUsedAt}]}`; the live and recent reads are this node's (the screen asks each node listed); token ids only, never a secret |
| `POST` | `/admin/data-out/streams/{id}/stop` | admin. Ends a live Flight read after its current batch (the client gets `DRS-5610`); `404 DRS-1001` when it is not live on this node; audited as `data.flight-stopped` |
| `GET` | `/admin/capacity` | admin. The single-node capacity planner, `capacity/planner.yaml` as JSON (CLUSTER_GUIDE.md 9.7): `inputs` (`name, group, label, default, unit, kind, choices, hint`; the server jar's name with this server's version), `coefficients`, `results` (bands of `name, label, expression, unit, why`), `settings`, `jvm`, `warnings`, `calibration`, `examples`. Admin → Capacity and `drishti.py admin capacity` evaluate the expressions ([OPERATIONS_GUIDE.md 14.6](OPERATIONS_GUIDE.md#146-admin--capacity-today-against-the-plan)) |
| `GET` | `/admin/capacity/live` | admin. This server measured now: `{measuredAt, server: {java, javaVersion, heapUsedMb, heapMaxMb, heapAfterGcMb, rssMb, cpus, ramMb}, disk: {path, totalBytes, freeBytes, guardBytes, state, foldersUsedBytes, folders}, load: {usersActive, usersPeakToday, requestsPerSecond, requestsPerSecondPeakToday}, inputs: {Users, PeakRps, JavaVersion, DataFolder}}`, and under its own key the figures of each engine that contributes them; `inputs` are the planner inputs the figures stand for. A figure the server cannot tell is null (`rssMb` off Linux) |
| `GET` | `/admin/capacity.xlsx?inputs=plan\|live\|both&<Input>=<value>…` | admin. The planner workbook, streamed: the template's parts with only the Inputs sheet's values filled, every result a live formula (`fullCalcOnLoad`). Any input by its name (`Users=450`, `Collector=ZGC`); an unknown name or a non-number is `400 DRS-5001` with the list. `live` puts the measured inputs in the Inputs and the plan in a column beside them, `both` the plan in the Inputs and a *Live, measured …* column; either lists the measured figures that are not inputs under them. Audited as `capacity-workbook-downloaded` |
| `GET` | `/admin/caches/{name}/dates` | admin. The business dates a cache holds, newest first: `{date, state (open, disk, held), sizeBytes, entries or files, versions, digest, builtAt, lastUsedAt}` (what the cache can say); `[]` for a cache without dates; `404 DRS-5004` for no such cache |
| `GET` | `/admin/connectors/{name}/index` | admin. The connector's multi-day type-ahead index: `{enabled, reload: {running, trigger, total, done, current, startedAt, finishedAt, error}, auto: {enabled, everySeconds, lastCheck, nextCheck, lastChange, lastChangeWhat}, days: [{kind, date, ids, tier (heap, disk, none), bytes, builtAt, building, lastError}]}`; `enabled` is false when the connector keeps one day. `404 DRS-5033` for no such running connector |
| `POST` | `/admin/connectors/{name}/index/reload` | admin, console only (never a personal API token). Body (all optional) `{"kind": "economy", "date": "2026-10-05"}`: `date` is a business date in the window or `all`; no kind is every kind. Rebuilds those days from the source in the background (the old day answers until the new one swaps in) and answers the status plus `queued`. `409 DRS-5032` when a reload of this connector is already running, `400 DRS-5001` for a bad date, an unknown kind or a day outside the window. Audited as `index-reload` (and `index-reload-finished` with the result) |
| `POST` | `/admin/caches/{name}/purge` | admin. Purge one cache by name, or every cache with `all`; `{purged, elapsedMs, scope}`; `404 DRS-5004` for an unknown name. `?date=YYYY-MM-DD` purges one business date only (`date` echoed; a connector that cannot purge one date purges everything and is listed in `purgedWhole`; `400 DRS-5001` for a bad date); `?scope=cluster` also purges on every live Drishti\*net member (signed, on behalf of the caller; `members: [{node, status, answer}]`), default `server` (this server only). Recorded in the audit log of each member that runs it (`cache-purged`, with the date). `all` drops every cache but keeps an engine's hot files on disk (rebuilding them reads the lake); such a file cache is deleted only when named |
| `GET` | `/admin/hot` | admin. The hot memory ([OPERATIONS_GUIDE.md section 7.7](OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates)): tier totals and one row per entry `{module, target, date, variant, state, tier, pinned, leases, stamp}`; filters `module`, `target`, `date`, `variant` |
| `GET` | `/admin/hot/window?target=` | admin, `target` required. The target's window, newest first: per date its tier and state (built, building, failed with why and when it is tried again, waiting, on request, cold) |
| `GET` | `/admin/hot/budgets` | admin. The `drishti.hot.*` budgets the memory bar is drawn against: `{residentMaxBytes, diskMaxGb (0: no cap), diskMinFreePct}` |
| `GET` | `/admin/hot/health` | admin. `UP`, `DEGRADED` or `DOWN` with the reasons in words |
| `GET` | `/admin/hot/window` | admin, `target` required (preview). The target's window, newest date first: per date its tier and state (built, building, failed with why and when it is tried again, waiting, on request, cold). Build a date now with `POST /admin/hot/load`; retire one with `DELETE /admin/hot?target=&date=` (its hot files only, never the lake); `404` when the server's hot memory lists no windows |
| `GET` | `/admin/hot/schedules` | admin. `{schedules: [id]}`, the loads waiting to run |
| `POST` | `/admin/hot/load` | admin, `target` and `date` required, `variant` optional. Warms the entry now (`{state: warming}`; it joins a build in flight), or with `at` (an ISO-8601 instant) schedules it in `tier` (`mapped` by default, or `resident`): `{scheduled, tier, at}`; `400 DRS-5001` for a bad date or instant; audited |
| `POST` | `/admin/hot/pin` | admin. Pins the date (every variant) in `tier` (`resident` by default, or `mapped`) so the roll and the clean-up leave it: `{target, date, pinned}`; audited |
| `POST` | `/admin/hot/unpin` | admin. Releases the pin: `{target, date, pinned: none}`; audited |
| `DELETE` | `/admin/hot` | admin. Deletes the entries the filters (`module`, `target`, `date`, `variant`) name, or every entry with `all=true`; a filter or `all` is required. A leased entry is marked and goes on release: `{deleted, marked, bytes, refused}`; audited |

`status` is a word of the one health shape: `UP`, `DEGRADED` (a source is down or degraded, a plugin failed to start, a pack has broken Sutras or a
down connector, or the Sutra watcher has stopped) or `DOWN` (no source is up). A source's `status` is `UP`,
`DEGRADED` (it serves, but some of its data cannot be read: `health` names the table and date and why, e.g.
`DEGRADED: cannot read economy 2026-09-30: … BROTLI …`) or `DOWN`; down sources are listed first, then degraded ones.
`summary.sourcesDegraded` counts them. `sutras` is `{"hotReload": "WATCHING" | "OFF" | "STOPPED: <reason>",
"problemFiles": <n>}`.

```bash
curl -s $B/admin/health | jq -c '{status, summary, server, live}'
```

```json
{"status":"DEGRADED","summary":{"failedToStart":0,"packs":13,"sources":18,"sourcesDegraded":0,"sourcesDown":0,"packsWithProblems":0},"server":{"version":"<version>","uptimeSeconds":79,"java":"25.0.4.1","heapUsedMb":299,"heapMaxMb":4096,"threads":104,"cpus":24,"rssMb":1526,"mappedUsedBytes":8504558,"mappedCapacityBytes":8504558,"mappedBuffers":723,"directUsedBytes":2597251,"directCapacityBytes":2597251,"directBuffers":44,"directMaxBytes":805306368,"memoryStoresBytes":0,"directPercent":0,"directWarning":false,"ioPoolBytes":131072,"openFiles":139,"maxFiles":524288,"deletedOpenFiles":0},"live":{"p99Ms":0.0,"topics":0,"droppedFrames":0,"frames":0,"p50Ms":0.0,"streams":0}}
```

One source row and one pack row:

```bash
curl -s $B/admin/health | jq -c '.sources[0], .packs[0]'
```

```
{"name":"centralbank-store","version":"1.0","status":"UP","health":"engine: native","kinds":["central-bank","rate-series"],"live":false,"dated":true,"search":true,"reads":{"reads":0},"lastUpdate":"2026-12-06T04:19:03.557Z","retry":null,"staleAfter":null,"stale":false,"cache":{"documents":2,"engine":"native","columnSets":2,"idMaps":2,"timeTravel":0,"tables":2,"partitions":0,"wherePushdown":{"filesSkipped":0,"rowsReturned":0,"filesRead":0},"searchIndexEntries":7,"searchIndexBytes":833,"docsOnDiskMB":1,"docsOnDiskHits":0,"docsOnDiskMisses":2,"idMapDiskMB":0,"idMapDiskMaxGb":5.0,"idMapTtl":"off","idMapIdleRelease":"PT30M","idMapsIdleReleased":0,"idMapsExpired":0,"idMapsEvicted":0,"idMapsReplaced":0},"pool":null}
{"name":"world-economy","title":"World economy","version":"1.0.0","extends":[],"overrides":[],"kinds":13,"sutras":13,"sutraProblems":[],"connectors":["macro-store","civic-store","macro-groupings"],"connectorsDown":[],"connectorsOff":[],"connectorsNotConfigured":[],"problem":null,"sample":false,"lakes":{"demo":["macro-store","civic-store"]},"lakeWarning":null,"status":"UP"}
```

A source's `reads` grows read counts, errors, p50/p99 and the last error once it has served traffic.
`connectorsOff` lists connectors a pack expects that are disabled or failed to start.
`connectorsNotConfigured` lists connectors a pack names that no file defines (the pack is then `DEGRADED` and its kinds answer `DRS-1011`). The top level carries a
`connectors` block: `{count, failed, badFiles, problems, watch, directory, deprecated}`; `watch` is `WATCHING`, `POLLING`, `OFF` or `STOPPED: <reason>`, and a bad connector file
in `badFiles` (the last good configuration keeps running) makes the overall status `DEGRADED`.

Caches:

```bash
curl -s $B/admin/caches | jq -c '.memory, (.caches[] | select(.name == "memory-budget" or .name == "engine") | {name, where, sizeBytes, limitBytes, entries})'
```

```
{"budgetBytes":1503238553,"usedBytes":78430148,"cacheShare":0.35,"heapMaxBytes":4294967296,"heapUsedBytes":429604296,"squeezeAt":0.85,"squeezes":0,"squeezed":false,"governor":{"level":0,"since":null,"last":""},"pools":[{"pool":"connector.idmaps","weight":20,"limitBytes":300647710,"usedBytes":185088,"members":["delta.connector.idmaps"]},{"pool":"connector.columns","weight":20,"limitBytes":300647710,"usedBytes":14714502,"members":["delta.connector.columns"]},{"pool":"connector.documents","weight":6,"limitBytes":90194313,"usedBytes":3915166,"members":["delta.connector.documents"]},{"pool":"connector.parts","weight":4,"limitBytes":60129542,"usedBytes":59615392,"members":["delta.connector.parts"]},{"pool":"engine.answers","weight":20,"limitBytes":300647710,"usedBytes":0,"members":["engines.answers","pivot.states","bi.results"]},{"pool":"engine.layouts","weight":10,"limitBytes":150323855,"usedBytes":0,"members":[]},{"pool":"small","weight":20,"limitBytes":300647710,"usedBytes":0,"members":[]},{"pool":"engines","weight":0,"limitBytes":1073741824,"usedBytes":0,"members":["capacity","indicators"],"slices":[{"id":"capacity","floorBytes":8589934,"ceilingBytes":16777216,"how":"limits.memory-sh…
{"name":"engine","where":"heap","sizeBytes":null,"limitBytes":null,"entries":null}
{"name":"memory-budget","where":"heap","sizeBytes":null,"limitBytes":null,"entries":null}
```

One business date of one cache, on this server, then the dates the cache holds:

```bash
curl -s -X POST "$B/admin/caches/history/purge?date=2026-09-29"
curl -s $B/admin/caches/history/dates | jq -c '.[0]'
```

```
{"purged":["history"],"date":"2026-09-29","scope":"server","elapsedMs":4.39}null
```

Purging (writes; do it when a source's data changed under the server and you want it re-read now):

```bash
curl -s -X POST $B/admin/caches/market-store/purge
```

You should see `{"purged":["market-store"],"elapsedMs":…}`.

### 2.27 Drishti*net (`/api/v1/net`)

The cluster's endpoints ([CLUSTER_GUIDE.md section 1](CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)). While the cluster is
off on a node they answer `404 DRS-5050` (`/members` answers `{"enabled": false, "members": []}`). Two kinds of caller:

- **Another node.** Every call between nodes carries `X-Drishti-Net-Node` (the caller's id), `X-Drishti-Net-Time` (epoch milliseconds) and
  `X-Drishti-Net-Signature`: an HMAC-SHA256, base64url, with the cluster key over `METHOD\npath?query\ntime\nnode\nsha256(body)`. A call
  without it, signed with another key or more than 60 s away from the node's clock is refused `401 DRS-5051`. The node-only endpoints below
  take nothing else.
- **An administrator** (a session token with the admin power; never a personal API token: `* /api/v1/net/**` is in `token-never`), for Admin → Cluster.

A request one node forwards to another for a person (an ordinary `/api/v1/**` request) is signed the same way and carries two more headers:
`X-Drishti-Net-Hop: 1` (the receiving node answers only from itself: one hop at most) and `X-Drishti-Net-On-Behalf-Of`, a token signed with the
cluster key that names the user, the roles, the embed application, the forwarding node (`origin`), the request id, the node it is for (`aud`) and
its expiry (30 s). The receiving node serves the request as that user, refuses a token for another node or an expired one (`401 DRS-5051`), and
refuses one whose roles may not reach it (`403 DRS-5054`). None of these headers ever reaches a browser.

A request a node's own client makes for a kind another node serves (its pack is not here, is older here, or is served to peers only here) is forwarded
whole, and the client gets that node's answer unchanged: the same status, body and headers (none of the cluster's). When the node that serves it cannot
be reached the answer is `502 DRS-5052` or `504 DRS-5053`, naming it. A search (`GET /api/v1/search`) is asked of every node that holds other data of the kind and merged: its `rows` are the union (an entity once),
ordered and cut as one node would, `scanned` and `matched` summed, and a node that failed, was late or is down is in `failed`
(`{"source": "node n-c (left)", "reason": "not asked: it cannot be reached now"}`) with `partial: true`. For administrators the answer has
`nodes: [{nodeId, scanned, matched, elapsedMs}]` (or `failure`). The type-ahead (`GET /api/v1/command/suggest`) asks every node within
`suggest-budget`. Admin → Health's answer (`GET /api/v1/admin/health`) has a `net` part:
`enabled`, `running`, `nodeId`, `members` by state, `drained`, `last10Minutes` (`forwarded`, `failed`).

| Method | Path | Who | Notes |
|---|---|---|---|
| `POST` | `/net/gossip` `{"members": [...]}` | node | Push-pull: the caller's member table is merged, this node's is the answer `{"members": [...]}`; the first entry is the node itself. Each member: `nodeId`, `url`, `incarnation`, `heartbeat`, `state` (`alive`, `suspect`, `dead`, `left`), `digestHash`, `version`, `protocol`, `tags`, `since`, `drained`, `gossipPort` (the member's own gossip port on the host of its `url`, 0 for none), `switchesHash` (the hash of its switches, [ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#205-several-servers)). This, `/net/ping` and `/net/digest` are answered by the server's first filter, on its gossip port and on its own port alike (OPERATIONS_GUIDE.md › Drishti*net: running several servers as one, section 4) |
| `GET` | `/net/ping` | node | A direct probe: `{"nodeId", "state"}`. `?target=<a member's url>`: an indirect probe, `{"answered": true}` when this node reached the target (only a member's address is probed: `400 DRS-5056` otherwise) |
| `GET` | `/net/switches` | node | This node's switches ledger (the switches on Functions, `FUNC`): `{node, hash, entries[{scope, name, grantee, on, reason, actor, stamp, node, at}]}` (`stamp` a hybrid logical clock, `at` epoch milliseconds). A peer pulls it when the `switchesHash` in gossip differs from its own and merges it: the newer by (stamp, node) wins. Answered on the gossip port too ([ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#205-several-servers)) |
| `GET` | `/net/digest` | node | This node's capability digest: `nodeId`, `url`, `version`, `protocol`, `packs` (`name`, `code`, `version`, `hash`, `peerOnly`), `kinds` (`kind`, `mnemonic`, `label`, `pack`, `renders`, `sources`: `connector`, `type`, `table`, `earliestDate`, `latestDate`, `dataVersion`, `columnar`, `dated`, `live`), `load` (`requestsPerSecond`, `latencyMs`), `calendar`, `tags`, `redact`, `access`, `reports`, `builtAt`. Peers pull it when the `digestHash` in gossip changes |
| `GET` | `/net/capabilities` | node, admin | The capability table as Admin → Cluster's map shows it: `kinds` (each with `renderers`: `nodeId`, `version`, `newest`, `peerOnly`, `routable`; `holders`: `nodeId`, `connector`, `type`, `table`, `shared` (a replica), `latestDate`, `dataVersion`; `scatter`: the peers a search asks), `nodes`, `warnings` (`what`: `pack-content`, `calendar`, `redact`, `protocol`; `text`) |
| `GET` | `/net/fetch/{kind}/{id}` (`~` and `?id=` for an id with a slash) | node, for a user | One entity document as the on-behalf-of user may see it here (masked by this node's rules), read from this node's own sources only, with the request's `X-Drishti-As-Of` and `X-Drishti-Known-At`: `{"kind", "id", "provenance": {source, generation, fetchedAt, live, businessDate}, "data"}`. `404` when not held here. The asking node renders it and masks it again |
| `GET` | `/net/history/{kind}/{id}?from=&to=&dates=&fields=&lastDays=` (`~` and `?id=`) | node, for a user | One entity's days for a history query, read from this node's own sources only (one hop), each masked for the on-behalf-of user here: `{"days": [{date, versions, provenance, deleted, data}], "failed": {date: why}}`. The asking node calls it once per peer for all the dates it lacks, and masks again ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time) section 12) |
| `GET` | `/net/subscribe/{kind}/{id}` | node, for a user | The live relay's upstream: server-sent events, one `doc` event per new generation of the entity (`{"provenance", "deleted", "data"}`, masked for the user here), a comment every 10 s; open until the calling node closes it |
| `GET` | `/net/changes/{kind}` | node, for a user | Every change of a kind held here, for a live table on a peer that spans the members: server-sent events, one `doc` event per change of this node's own records (`{id, provenance, data, deleted}`, masked for the on-behalf-of user as here), until the peer closes it; a comment every heartbeat keeps it open |
| `POST` | `/net/state` `{"changes": [{user, namespace, key, value, at, origin, catchUp}]}` | node | Users' state from a peer (namespaces `settings`, `layouts`, `pivots`, `workspaces`; `value` null for a delete): applied here, the newest `at` winning; a `catchUp` change only where the key is absent. `{"applied": n}` |
| `GET` | `/net/placement` | node | This node's module placement `{version, text}`, asked by a member whose digest showed a lower placement version (CLUSTER_GUIDE.md section 1.9) |
| `GET` | `/net/modules/status` | node | What this node holds: each module of its boot with the version loaded here, its content hash, its Health row and route count |
| `POST` | `/net/placement` `{text}` | node | An applied placement from a member: adopted when its version is higher. `{adopted, version}` |
| `POST` | `/net/modules/operation/{module}/{name}` `{person: {lens, asOf, knownAt, scopes}, request}` | node, for a user | An operation placed on this node, asked by the node a typed call was made on (KERNEL_AND_MODULES.md section 2.3): run here or refused here, never sent on; the provider's answer, or its refusal `{status, code, detail}` |
| `GET` | `/net/group/{kind}/{id}` (or `/~?id=`) | node, for a user | This node's share of a grouped page (a derived kind): `{"share": {memberCount, complete, members: {id: {fields, row}}, page}}`, masked here for the on-behalf-of user; `{"share": null}` when no member is here |
| `GET` | `/net/search?q=` | node, for a user | This node's share of a scattered search: the search run on this node's data only, for the on-behalf-of user, as `GET /api/v1/search` answers it |
| `GET` | `/net/list/{kind}?limit=` | node, for a user | This node's listing of a kind for a map panel on a peer: the entities its own sources list, for the on-behalf-of user who may open the kind, asking no other node: `{"hits": [{id, title, subtitle}], "failed": {…}}` (at most 10,000) |
| `GET` | `/net/explain?kind=&id=&q=&role=&dated=` | admin | Where a request would go from this node and why: `route` (`local`, `view`, `none`), `reason`, `forwardTo` (in order), `localPack`, `dataPeers` (where its document would be read from), `scatter` (the peers a search asks), `unreachable` (nodes the role may not reach), `down` |
| `GET` | `/net/traffic?minutes=60` | admin | What this node sent to its peers: `minutes` (per peer, a row a minute: `ok`, `not-held`, `refused`, `failed`, `timeout`, `avgMs`), `slowest`, `recent` (the latest calls), `totals` (the last ten minutes) |
| `POST` | `/net/console-event` `{"from", "to", "why", "console"}` | the console, admin | A console that moved from one server to another says so; recorded in the audit log as `net-console-failover` |
| `GET` | `/net/members` | node, admin, anyone signed in | The member table. A node or an administrator gets every member with what this node knows of it (`lastHeard`, `latencyMs`), this node (`node`: id, address, tags, peer-only packs, whether the key is set, drain, the gossip timings and rounds), the seeds, `peersFile` and the files' `problems`. Anyone else (the console's discovery) gets `{"enabled", "self", "members": [{nodeId, url, state, tags, packs}]}` |
| `POST` | `/net/seeds` `{"url": "host:port", "name"?}` | admin | Saves `peers/<name>.yaml` (default name from the host and port) and tries it at once: `{"file", "url", "answered"}` |
| `DELETE` | `/net/members/{id}` | admin | Removes a dead or left member; `400 DRS-5056` for an alive or suspect one |
| `POST` | `/net/drain`, `/net/undrain` | admin | This node takes no forwarded work (its peers are told), or takes it again |
| `POST` | `/net/leave`, `/net/rejoin` | admin | Gossips `left` and serves its peers nothing; back alive with a higher incarnation |
| `GET` | `/net/access` | admin | Nodes per role: `roles` (as access.yaml says), `byRole` (each role with its `nodes`, `limited`, and the members it `reaches` now), this node's `tags` and `peerOnlyPacks`, `choices` (the members' ids and tags), the two files' `etags` |
| `PUT` | `/net/access` `{"roles": {role: [ids or tags]}, "tags": [...], "peerOnlyPacks": [...]}` | admin | Writes access.yaml (whole) and node.yaml's two settings (the rest kept), checked first (`409 DRS-5055` and nothing written when one is refused), applied at once; answers as `GET`. Audited `net-access-saved` |
| `GET` | `/net/security` | admin | `keySet`, `previousKeySet`, `previousUses` (each peer that signed with the previous key, and when), `rollover` (in words), `tls` (mutual TLS: `enabled`, `certificates` with `subject`, `source`, `notAfter`, `daysLeft`, `expired`; `warnings`), `refusals` (`at`, `address`, `node`, `reason`). Never a key |
| `GET` | `/net/files` | admin | Every file of the folder: `id`, `exists`, `etag`, `bytes`, `refused`, `problems` (`file`, `level`, `field`, `line`, `message`); `dir`, `watch` |
| `GET` | `/net/file?id=node.yaml` | admin | One file: `text`, `etag`, `problems`, `history` (`id`, `at`, `bytes`) |
| `GET` | `/net/file/revision?id=&rev=` | admin | The text of a kept earlier version |
| `POST` | `/net/file/check?id=` `{"text"}` | admin | What the server would make of the text, without writing it: `{"ok", "problems"}` |
| `PUT` | `/net/file?id=` `{"text"}` | admin | Writes the file (atomically, the previous text kept in `<data dir>/net/history/`) and applies it. `If-Match: <etag>` (`""` for a new file) refuses a stale edit; a file with an error is not written: `409 DRS-5055` with `problems` |
| `DELETE` | `/net/file?id=` | admin | Removes the file (`If-Match`); its settings go back to their defaults |

Every management call is audited (`net-seed-added`, `net-member-removed`, `net-drain`, `net-undrain`, `net-leave`, `net-rejoin`, `net-file-saved`,
`net-file-deleted`) with the node it was made on. A refused file, from the API:

```text
$ curl -s -X PUT "$B/net/file?id=gossip.yaml" -H 'If-Match: 3a1f0c9e2b7d4c51' -d '{"text":"fanout: lots\n"}'
{"code":"DRS-5055","detail":"gossip.yaml was not written: gossip.yaml:1 fanout: 'lots' is not a whole number","problems":[{"file":"gossip.yaml","level":"error","field":"fanout","line":1,"message":"'lots' is not a whole number"}]}
```

### 2.28 Outside /api/v1: OpenAPI and actuator

These paths are not under `/api/v1/`, so the token filter does not apply to them. With security on, a
separate guard does: only `/actuator/health` (and its probes) is open, `/api/docs` needs any valid token, and the
rest of `/actuator` needs an admin token or the scrape token `DRISHTI_METRICS_TOKEN` ([OPERATIONS_GUIDE.md section 11.3](OPERATIONS_GUIDE.md#113-tls-and-the-reverse-proxy)). Like `/api`,
they must be written plainly (`/actuator;x/prometheus` or `/actuator/%70rometheus` → `400 DRS-5001`). Still keep
them on your monitoring network in production.

| Path | What |
|---|---|
| `/api/docs` | the OpenAPI 3 document (JSON) for every endpoint |
| `/api/docs/ui` | Swagger UI (redirects to the UI page) |
| `/public/about` | no sign-in needed: `{product, version, notice, signIn: {required, password, singleSignOn}, manifests, stamps}`, what the console's sign-in page shows; `manifests` is the module registry's fingerprint (see `/public/modules/manifests`); `stamps` is `{installation, resolution, modules, engines, packs}`, a short digest per answer a console keeps (`installation` is the digest of `/api/v1/console/bootstrap`): a console asks an answer again only when its stamp changed |
| `/public/modules/console` | no sign-in needed: `{modules: [{id, version, state, title, console, claims, contentHash}], fingerprint}` (`contentHash`: the SHA-256 of the package's `META-INF/DMOD.MF`, the one `/api/v1/net/modules/status` carries; null for a development folder; the fingerprint changes with it, so a module reinstalled at the same version with other content is seen), every module of the registry as a console hosts it (active, off or removed; KERNEL_AND_MODULES.md 4.7), and the modules the product ships as folders with a console part while they are loaded on this server (their part handed over by `/public/modules/console/{id}/{version}` the same way): the console reads no modules folder |
| `/public/modules/manifests` | no sign-in needed: `{modules: [{id, domain, packs, words, features, menus, docs, requires}], fingerprint}`, the modules a distribution may list as this server reads them now (shipped and installed `.dmod` packages, then the manifests folder); the console's distributions read it again when `/public/about`'s `manifests` (the same fingerprint) changes |
| `/public/modules/console/{id}/{version}` | an active version's console part as a zip (`module.yaml`, `console/`, `elements/`, `docs/`), from this node's boot folder; 404 when off, unknown or another version |
| `/actuator/health` | `{"status":"UP","groups":["liveness","readiness"]}`; probes at `/actuator/health/liveness` and `/actuator/health/readiness`. readiness is its own group and means ready: `DOWN` (`503`) while the node joins Drishti\*net, while an engine's newest date opens or a shard an engine owns is not ready, `OUT_OF_SERVICE` (`503`) while drained; `/actuator/health` and liveness never wait for it ([node readiness](#225-administration-node-readiness-and-the-drain-before-a-stop)) |
| `/actuator/info` | build information |
| `/actuator/metrics` · `/actuator/metrics/{name}` | Micrometer metrics |
| `/actuator/prometheus` | the same in Prometheus text format |

```bash
curl -s http://localhost:18480/actuator/prometheus | grep -E '^drishti_(view|live)'
```

```
drishti_live_frames_total 0.0
drishti_live_latency_p99_milliseconds 0.0
drishti_live_streams 0.0
drishti_live_topics 0.0
drishti_view_seconds{quantile="0.5"} 0.008912896
drishti_view_seconds{quantile="0.95"} 0.014155776
drishti_view_seconds{quantile="0.99"} 0.014155776
drishti_view_seconds_count 3
drishti_view_seconds_sum 0.101412707
drishti_view_seconds_max 0.077757308
```

### 2.29 The ViewModel

The full contract is [VIEWMODEL.md](../architecture/VIEWMODEL.md): every field of the top level, the common types (Cell, Link,
tones, keys, provenance, `empty`/`error`/`denied`, grid), the `data` shape of all 22 panel kinds with real examples, live
frames and patches, masks, a minimal render loop, and compatibility. Its JSON Schema is served at
`GET /api/v1/viewmodel/schema`.

**Entitlements in a view.** If the caller may not open a linked kind, the link is still shown but disabled:
in a `links` panel the item has `status: "denied"` and `badge: "no access"`; a function key's label gets
` (no access)` and `action: "denied"`; the title's `with` loses its link. People learn the entity exists
without seeing it. Masked values read `•••` and `provenance.masked` counts them
([VIEWMODEL.md section 6](../architecture/VIEWMODEL.md#6-entitlements-and-masks-in-a-view)).

### 2.30 Declared tables over files (PREVIEW)

**Preview:** these routes are listed as preview in the API surface: they are outside the 1.0 promise and may change in a minor release. The design is
[DATA_GUIDE.md](DATA_GUIDE.md#declared-tables-point-at-a-file-preview); the roots and their permission are in
[ADMIN_GUIDE.md](ADMIN_GUIDE.md#232-source-roots-folders-users-may-read-external-tables-from).

A person with the permission `sources:declare:<root>` (administrators hold every one) declares a table over a file under an approved root. The scope is
always the caller's: no route names another person; `scope=shared` (an administrator only) is the one shared set. Every refusal is in words and shows no
server path (`403 DRS-5002` without the permission, `400` for a path outside the root, `404` for a table that is not yours, `409` for a name taken).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/sources/roots` | the roots the caller may declare under: `{roots: [{name, description}]}` (no folder); a signed-in caller also gets `personal` (their own upload space, `upload: true`) while uploads are on |
| `GET` | `/admin/sources/roots` | administrators: every source root with its resolved folder, permission (`sources:declare:<name>`), the names of its secrets and its health, and the lake files that look like roots but were refused, with the words |
| `POST` | `/admin/sources/roots` | administrators: `{name, root, description?, storage?}` adds a root (a file in the lake's `sources/` folder); it never overwrites a file and refuses before writing, in words, with no secret in the answer |
| `POST` | `/sources/inspect` | `{root, path, rows?}`: the file's `format`, `columns` (`[{name, type}]`), a typed `preview` of the first rows (default 20, at most 1000) and its `size`; nothing is kept |
| `POST` | `/sources/{kind}/handover` | body `{on, columns?, vectors?}` (`on` is the business date, required): a one-use ticket bound to the caller for reading the day out of the server's own store, `{kind, location, ticket, rows, stamp, releaseCode}`: a mapped file when the caller is a host-launched worker, or a Flight ticket when an endpoint is set. The caller must be allowed to open the kind; masks, limits and admission stay with the server that redeems the ticket; `404` when no source serves the kind, `400` when none hands over here |
| `GET` | `/tables/external?scope=` | the caller's personal tables and the shared ones (`scope=personal` or `shared` narrows): `{tables: [{id, name, scope, root, path, format, columns, says, declaredAt, refreshedAt, drifted, drift[]}]}` |
| `POST` | `/tables/external` | `{name, root, path, scope?, types?: {column: type}, says?, replace?}`: declares `personal:<name>` (or the shared name); `types` edits the types found; `replace: true` edits an existing one; answers the entry |
| `GET` | `/tables/external/{name}/preview?scope=&rows=` | the first rows of the declared file, cast to the declared types |
| `POST` | `/tables/external/{name}/refresh?scope=&accept=` | reads the file again: the entry with `drifted`, `drift[]` (the words naming the column and the file), `fileChanged`; `accept=true` takes the file's columns as they are now |
| `DELETE` | `/tables/external/{name}?scope=` | deletes the declaration (the file is never touched); `404` when there is none |
| `POST` | `/uploads?file=<name>` | the file as the raw body (streamed; needs the permission `sources:upload`, `403` without it): stores it in the caller's own upload space (root `personal`) and answers `{name, bytes, uploaded, used, deleteOn, notice, root, path}`; `413` past the file limit or the caller's space, `400` for a bad name or content that is not a table file, `503` on a cluster node without the shared folder |
| `GET` | `/uploads` | the caller's files, `usedBytes`, `maxUserBytes`, `maxFileBytes`, `canUpload` (and `refusal` in words when false); each file carries `notice` and `deleteOn` once retention marked it |
| `DELETE` | `/uploads/{name}?force=` | deletes a file; `409` in words naming the tables that read it unless `force=true`; `404` when it is not yours |
| `POST` | `/admin/uploads/sweep` | an administrator runs the retention pass now: `{marked[], deleted[], kept}` |

## 3. Business intelligence: `/api/v1/bi`

Business intelligence items ([README.md](rupaka/README.md)): workspaces, typed items with a YAML body
(stored and versioned; a `dataset` body is validated and queried, see the next section), publish and review, endorsement and the catalogue. There is no admin path: the BI powers on the
caller's roles and the workspace roles decide every call, from the identity on the request. A caller without the `bi` power gets `403 DRS-9002`
on every call. Items and workspaces the caller may not see answer `404 DRS-9001`. Writes by a
personal token need the scopes `bi:write`, `bi:approve` and `bi:admin` (the table under [tokens](#28-personal-api-tokens)). Every change is audited
(`bi-*`). Bodies are JSON; an item's `body` is a YAML string (at most `drishti.items.max-body-bytes`, a mapping at the top, or empty).
Item ids are `bi-<10 hex>` (shipped files: `file:<kind>:<name>`); `me` stands for the caller's personal workspace.

**Saving safely.** `GET /api/v1/bi/items/{id}` carries `etag` (the saved state the reader has). An update may send it back as `baseEtag`: when the item has been saved since, the answer is `409 DRS-9007` and nothing is written; send the update without `baseEtag` to overwrite on purpose. Every editor does this for you (the report designer, boards included, the theme designer, the Model view, the wizard in edit mode, the item page's Edit form): it offers **Reload theirs**, **Save mine as a copy** and **Overwrite with mine**. `POST /items/{id}/propose`, `/approve` and `/publish` refuse a **report that cannot be drawn** (its dataset is missing, a visual names a field that is gone) with `422 DRS-9030` listing the errors; a bi-admin may send `"force": true` (the audit trail records `FORCED over n drawing error(s)`). A draft that cannot be drawn can still be saved. `GET /api/v1/bi/datasets?drafts=1` also lists the caller's own unpublished datasets, each with its `status` and `personal`, so a picker can grey them out with the reason. A visual that has an error of its own answers `422 DRS-9034` for itself only: the other visuals of the report are still drawn.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/me` | `{enabled, powers, user, personalWorkspace, workspaceCreation, mayCreateWorkspace, kinds, roles}` |
| `GET` | `/bi/home` | `{recent, favourites, certified, shared, counts}`: lists of item cards the caller may open |
| `POST` | `/bi/sutra/ask` | a Sutra's panels answered as the caller (the personal token's user: row rules and masks apply): `{sutra, controls?: {id: [values]}, date?}` gives `{panels: [{id, rows, ...} or {id, error}]}`; `422 DRS-9035` for a Sutra that does not compile. The call is a read, so a read-scope token may make it |
| `POST` | `/bi/sutra/values` | the values a Sutra control offers, by the one function a report's slicer lists through: `{sutra, control, controls?, date?}` gives `{values: [...]}`; another control's choice narrows the list, a control's own never does; `422 DRS-9035` for an unknown control |
| `GET` | `/bi/catalogue` | published items the caller may open. Query: `q` (every word must match title, description, tags, owner, kind or workspace name), `kind`, `workspace`, `owner`, `endorsement` (`none`, `promoted`, `certified`), `tag`, `pack`, `module`, `fresh` (published within N days), `sort` (`use` default, `date`, `title`), `limit`. Answer `{total, items, facets, workspaceNames}`; certified first unless `sort=title`. Each item carries `module`, the id of the module whose BI or tables folder holds its file (`kernel` for the core, the site, an upload and an item made in BI); an item of a module the caller may not open is not listed |
| `GET` `PUT` | `/bi/settings` | `{workspaceCreation: authors\|stewards\|admins, fourEyes, dir, shippedItems, powers, roles}`; `PUT {workspaceCreation}`; needs `bi-admin` |
| `GET` `POST` | `/bi/workspaces` | the caller's workspaces (personal, member of, shipped; a `bi-admin` sees all shared) with `role` and `items`; `POST {name, description?, id?, reviewRequired?}` creates a shared one (`201`; the caller becomes its admin; the policy decides who may) |
| `GET` `PUT` `DELETE` | `/bi/workspaces/{id}` | one workspace with `members`; `PUT {name?, description?, reviewRequired?}` and `DELETE` (empty workspaces only; `204`) need the workspace admin |
| `PUT` `DELETE` | `/bi/workspaces/{id}/members/{user}` | `PUT {role: viewer\|contributor\|member\|admin}` adds or changes a member; `DELETE` removes one; never the last admin (`409`) |
| `GET` `POST` | `/bi/workspaces/{id}/items` | the items the caller may see in it; `POST {kind: dataset\|report\|board\|notebook, title, description?, tags?, body?, audienceRoles?, audienceUsers?, audiencePacks?}` creates a draft (`201`; contributor and `bi-author`) |
| `GET` `PUT` `DELETE` | `/bi/items/{id}` | the item card with `body` (the draft for contributors and above, else the published version), `bodyIs`, `draftChanges` and `can{edit, propose, publish, approve, withdraw, promote, certify, delete, move}`; `PUT` takes any of the create fields; `DELETE` is `204` |
| `POST` | `/bi/items/{id}/open` | as `GET`, and counts a view and a Recent entry (published items) |
| `POST` | `/bi/items/{id}/propose` `/withdraw` | review: `{note}`; the decision is made in the one [Approvals](#13-approvals-apiv1approvals) queue (`/approvals/bi/{id}/approve` · `/reject`, `{comment, params: {force, applyRenames}}`): a bi-steward, or a workspace member with the `approve` power |
| `POST` | `/bi/items/{id}/publish` | `{note?, force?, applyRenames?}`: the next version; not in a personal workspace, not when the workspace requires review. `applyRenames` (a dataset whose draft renames fields or measures the same way, [README.md](rupaka/README.md)) rewrites the stored reports that use the old names, in the same step |
| `POST` | `/bi/items/{id}/move` | `{workspace}`: move to another workspace (`me` for personal) |
| `POST` | `/bi/items/{id}/endorse` | `{level: none\|promoted\|certified}` on a published item |
| `PUT` | `/bi/items/{id}/favourite` | `{on: true\|false}` for the caller |
| `GET` | `/bi/items/{id}/published` | the published version as readers get it, for an author looking at a newer draft: `{id, kind, title, version, publishedAt, body, draftDiffers}`; `DRS-9001` when the item was never published. Any `/bi/reports/...` or `/bi/boards/...` call with `?as=published` reads the published version of what it opens (masks and row rules still the caller's) |
| `GET` | `/bi/items/{id}/versions`, `/versions/{n}` | the published versions (newest first), one with its `body` |
| `POST` | `/bi/items/{id}/versions/{n}/restore` | makes version `n` the draft |

A catalogue answer, as the server sent it for a reader (trimmed):

```
$ curl -s -H "Authorization: Bearer $TOKEN" "$B/bi/catalogue?q=growth"
{"total": 1, "items": [{"id": "bi-cd5f8b2cc5", "workspace": "economics", "workspaceName": "Economics", "kind": "board",
  "title": "Growth by region", "description": "Real growth and GDP by region", "owner": "ann", "tags": ["growth", "economy"],
  "status": "published", "publishedVersion": 1, "endorsement": "promoted", "endorsedBy": "ann", "audience": {"roles": ["bi-reader"], "users": [], "packs": []},
  "publishedAt": "2026-10-10T20:26:22.088Z", "views": 0, "viewsDays": 30, "favourite": false, "shipped": false, "module": "kernel", "role": "viewer",
  "can": {"edit": false, "propose": false, "publish": false, "approve": false, "withdraw": false, "promote": false, "certify": false, "delete": false, "move": false}}],
 "facets": {"kind": {"board": 1, "dataset": 1, "report": 3}, "endorsement": {"certified": 1, "none": 2, "promoted": 2}, "...": "..."},
 "workspaceNames": {"economics": "Economics", "shipped": "Shipped content"}}
```

and the refusals, with their codes:

```
$ curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{}' "$B/bi/items/bi-27def70913/publish"
{"type":"about:blank","title":"bi forbidden","status":403,"detail":"DRS-9002 cat does not hold the bi-author power (an administrator grants it on a role)","instance":"/api/v1/bi/items/bi-27def70913/publish","code":"DRS-9002"}
$ curl -s -H "Authorization: Bearer $NOBI_TOKEN" "$B/bi/home"
{"type":"about:blank","title":"bi forbidden","status":403,"detail":"DRS-9002 nobi does not hold the bi power (an administrator grants it on a role)","instance":"/api/v1/bi/home","code":"DRS-9002"}
```

Roles carry the BI powers: `GET` and `PUT /admin/role-definitions/{name}` have a `bi` list (`bi`, `bi-author`, `bi-steward`, `bi-admin`; an
unknown name is `422 DRS-9003`; a `PUT` that does not name `bi` keeps the powers the role had). From the console the same calls are under
`/bi/api/...` (same-origin JSON, passed on under the signed-in user). The command line wraps the reads and publish:
[CLI_REFERENCE.md](CLI_REFERENCE.md#bi-workspaces-and-the-catalogue-rupaka).

## 4. Datasets and the query engine: `/api/v1/bi`

See [README.md](rupaka/README.md) and [the reports tutorial, Part A](rupaka/REPORTS.md#part-a--your-first-bi-report). A dataset is a BI item of kind `dataset` (id `bi-<hex>`, or `file:dataset:<name>` for a shipped file); who may read the item is
decided as for any item (`404 DRS-9001` otherwise), what the answer shows is decided by the dataset's row rules and Drishti's masks for the caller. A personal token reaches the queries and the model reads (they change nothing); `POST .../refresh` needs `bi:write` (it is in the `bi:write` scope's allow-list; `GET .../refresh` only reads).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/datasets` | `{datasets: [{id, title, description, endorsement, tags, sample, shipped, valid, errors, tables, measures, relationships}]}`: the published datasets the caller may see (samples are left out for those who may not see sample content) |
| `GET` | `/bi/datasets/{id}` | the model for this caller: `{id, title, name, version, valid, problems[{level, code, path, message}], tables[{name, connector, kind, each, mode, access, columns[{name, path, type, key, calculated, expr, masked}]}], relationships[], measures[{name, expr, rollups}], hierarchies, security{rows[{role, where, appliesToYou}], masked, rowRulesEnforced}, rollups, layers}`; a composed or derived dataset ([README.md](rupaka/README.md)) also has `composition: {kind, sources[{alias, dataset, by, fields, measures, filters}], joins[{left, right, on, type}], frame[{name, from, type, measure}] \| transform, params}` |
| `POST` | `/bi/datasets/validate` | `{yaml}` (needs `bi-author`): `{valid, problems[], tables, measures, model}` without storing anything; `model` (when the structure parsed) is the shape the Model view draws: `{tables[{name, kind, columns[...]}], relationships[{from, to, cardinality, direction, active}], measures[], hierarchies}` |
| `POST` | `/bi/datasets/{id}/query` | answers **`410`** with `code: DRS-9150` and `mq`, the equivalent model query (the fields, measures, filters, dates, sort and limit of the body, on the model the converter made of a `rachana: 1.2` dataset, `<name>@1`, or `table:<name>` for a `rachana: 2` one); send it to `POST /bi/mq` ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)) |
| `GET` | `/bi/datasets/{id}/layers` | what the BI store holds per table: dates, rows, how each was read; for a live table `partitions` is empty and `live` holds its counters (below) |
| `POST` | `/bi/datasets/{id}/transform/run` | refused (`422`): derived datasets are not supported; a Python dataset (`source.python`) runs its Transform when it is asked |
| `GET` | `/bi/datasets/{id}/refresh` | the refresh state (any reader of the dataset): `{enabled, scheduled, zone, calendar, dataset: {schedule, status, trigger, lastRun, nextRun, lastDurationMs, lastRows, lastDate, tables[], failures, retryAt, error, runs, history: [{at, trigger, status, rows, durationMs, date, error}]}, tables: [{table, ...the same}]}`; `history` is the last `drishti.analytics.refresh.history` runs, newest first, kept in the BI store so it survives a restart; `status` is `never`, `waiting`, `running`, `ok`, `retrying`, `failed`, `invalid` or `interrupted` (the server stopped during the run); the dataset's `refresh:` schedule ([README.md](rupaka/README.md)) |
| `POST` | `/bi/datasets/{id}/refresh` | (needs `bi-author`; a token needs `bi:write`) clears the current business date's layers of this dataset and reads them again in the background; answers `{dataset, date, refreshing[], state}` at once (the state is the `GET`'s `dataset` object, `running`) and audits `bi-dataset-refresh` |
| `GET` | `/bi/model/kinds` | every kind of every pack the caller may open as a table: `{tables: [{table, pack, kind, connector, data, source, columns[{name, path, type, promoted}]}]}` |
| `POST` | `/bi/model/start` | `{kinds: [...], name?}` (needs `bi-author`): `{yaml, tables, relationships[], proposals[], warnings[]}`: a draft dataset, the links the packs declare (`crossPack` marks those across packs), and relationships proposed from the data |
| `POST` | `/bi/model/infer` | `{kinds: [...]}` (needs `bi-author`): `{proposals: [{fromTable, fromColumn, toTable, toColumn, cardinality, matchRate, matched, sampled, unmatched[], basis}]}` |
| `GET` | `/bi/engine` | (needs `bi-admin`) counters (`queries`, `cacheHits`, `rejectedBusy`, `layerBuilds`, `byLayer`), the limits in force, `live: {tables, rows, enabled}` and `transforms: {enabled, runs, cacheHits, failures, kept, maxConcurrent}` (the Python Transforms of derived datasets) |

**The dataset query body** (what a `410` translates into a model query; still the body of a report visual's `query` answer): `{"fields": ["economy.REGION_NAME", "economy.INCOME_NAME"], "measures": ["GDP", "Economies"], "filters": [{"field": "economy.INCOME_NAME", "op": "in", "values": ["High income", "Upper middle income"]}], "dates": {"from": "2026-10-01", "to": "2026-10-09"}, "orderBy": [{"by": "GDP", "desc": true}], "limit": 100, "layer": "auto"}`.
Fields are `table.column` or `table.column.part` (`year quarter month day week`); filter `op` is `eq ne in not-in lt le gt ge between contains starts-with is-null not-null`; a filter whose field is a measure name filters the aggregate;
`dates` omitted means the latest business date; `layer` is `auto`, `columns` or `rollup`. Every name is checked against the model, **every value is a bound parameter**.

**The JSON answer**, through `POST /bi/mq` (the shape of the answer, values illustrative; `hana` is an analyst without the raw power,
`Capitals` a distinct count of a masked column):

```
POST /api/v1/bi/datasets/file:model:economy-growth/query   {"fields":["economy.REGION_NAME"],"measures":["GDP","Economies","Capitals"]}
```

**The Arrow answer** (`format=arrow`): `Content-Type: application/vnd.apache.arrow.stream` (an Arrow IPC stream: text, 64-bit integer and double columns with nulls; pyarrow, pandas and DuckDB read it as it is), with `X-Bi-Layer`, `X-Bi-Rollup`,
`X-Bi-Rows`, `X-Bi-Cached`, `X-Bi-Masked` (the masked columns) and `Server-Timing`. Masks are applied before the bytes are written. A JSON answer holds at most `drishti.analytics.query.json-max-rows` rows (`413 DRS-9022` otherwise: ask for Arrow).

Refusals are the standard problem body with the code: `403 DRS-9021` (filtering a masked column), `422 DRS-9020`, `413 DRS-9022`/`9023`, `504 DRS-9024`, `429 DRS-9025`, `502 DRS-9026`, `500 DRS-9027`, and `422 DRS-9010` when the dataset itself has errors.
Every query is audited (`bi-query`: the counts, the rows, the layer). From the console the calls are under `/bi/api/datasets/...` and `/bi/api/model/...`.

## 5. Models and the model query language: `/api/v1/bi`

The model layer ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)): a **dataset** is one governed table (`rachana: 2`, item kind `dataset`), a **data model** puts
datasets in a star with relationships, measures, model security (only tighter) and a semver contract (item kind `model`, shipped files in `config/tables/<domain>/<name>.model.yaml`),
and the **model query** (`mq: 1`, YAML or JSON) is the one request for data. Every pack kind gets a read-only dataset `pack.<pack>.<kind>` without anyone writing it.
A query names its model as `name@major` (`economy-growth@1`), a catalogue id, `table:<name>` (the **implicit model** of one dataset: its default measures and, for a
pack dataset, the pack dimensions its columns reference, one hop), or the name of a model the converter made of an older dataset (the same name). A `rachana: 1` dataset is not read as a model
(`DRS-9151`); `POST /bi/datasets/{id}/query` answers `410` with the
equivalent model query.

**Every consumer asks through the model query language.** A report visual (and with it exports, subscriptions, board tiles, live tiles
and the embedded report element), a Notebook extract (a model query, `mq:<model>@<major>`), an alert, a dataset test and an AI answer build the request they always
built; the server turns it into a model query on the dataset's model (the implicit model of a `rachana: 2` dataset; a version 1 live dataset's reports
are asked through the engine) and runs it through the same validator and compiler as `POST /bi/mq`, as the reader. Their answers keep their shapes; `POST /bi/reports/{id}/query`
adds `mq`, the canonical model query the visual ran, and the query's warnings are added to `meta.warnings`. A refusal keeps the endpoint's code (`DRS-9020` for a
query the engine would not take, `DRS-9021` for a masked field) and carries the model query's problems with their own codes, paths and fixes (shapes, values illustrative):

```
POST /api/v1/bi/reports/file:report:growth-report/query  as rita   {"page":"main","visual":"by-region","state":{"dates":{"from":"2026-11-27","to":"2026-11-27"}}}
```

**A report bound to a model** (`model: economy-growth@1` in place of `dataset:`) is read by every report endpoint: validate, query (with `mq`), publish, exports,
subscriptions, board tiles and embeds. Publishing it needs the model published and passing its Check and the security safeguard (`422 DRS-9030` naming why
otherwise). **Connector-query and Python datasets** are read too: the SQL runs in its SQL-capable connector with only the four named dates bound (`DRS-9102`
when the connector is not running or has no SQL target), the Transform over its input model queries asked as the reader.

**A dataset whose source is another model's answer** (`source: { model: growth-model@1, query: { select: ... } }`) is filled, for each query that
reads it, by its inner query asked **as the reader** (at the outer query's date when it names none); its declared columns are filled by name (`path:` naming a field
or measure of the inner query, else the column's name). A model that reaches itself through such datasets is refused by Check, by the bind and at run time
(`DRS-9109`); an inner answer without a declared column is `DRS-9108`. The analyst `hana` asking a model over a dataset read from `growth-model` (shapes, values illustrative):

```
POST /api/v1/bi/mq  {"mq":1,"model":"region-view@1","select":{"fields":["regions.REGION_NAME"],"measures":["Region GDP","Region economies"]},"time":{"as-of":"2026-11-27"}}
```

| Method | Path | What it does |
|---|---|---|
| `POST` | `/bi/mq` | asks a model a model query (the body is the query, or `{yaml: "<the query as YAML>"}`); `?format=json` (default) or `arrow` (also `options.format`); `options.explain: true` adds the SQL for BI authors. Answers the shape below; refusals are `422`/`403`/`404` with `code`, `path`, `fix` and `problems` |
| `POST` | `/bi/models/{id}/query` | the same with the model in the path (the body has no `model`; `mq` may be left out) |
| `POST` | `/bi/mq/validate` | validation steps 1 to 9 without reading data: `{valid, model, warnings, currencyGuard, query, request, totals}` (`request` is the engine request it would run: a drill already a field and `eq` filters) or the refusal |
| `GET` | `/bi/models` | the models the caller may read, their own draft models included: `{models: [{id, name, version, title, status, kind: model \| implicit \| compat, draft?, owner?, workspace?, query?}]}` (`draft`, `owner` and `workspace` for model items; `query` is what to put in `model:` for a dataset) |
| `GET` | `/bi/models/{id}/describe` | what a designer, an AI or a client needs to write a query, as the caller sees it: `{id, name, version, implicit, compat, title, lifecycle, datasets[{alias, dataset, version, role, mode, fields[{field, id, type, role, meaning, references, unit, format, masked, description}]}], relationships[], measures[{name, id, expr, format, additive, currency, implicit, masked}], hierarchies, calcGroups[{name, precedence, description, items[{name, expr}]}], parameters[{name, kind, title, description, default, min, max, step, values, fields}], calendar{holidays, fiscalYearStart}, fx{rates, from, to, rate, date, base}, contract, ai}` (`calcGroups`, `parameters`, `calendar`, `fx`); masked fields marked, hidden ones (`hidden-for`) absent |
| `GET` | `/bi/models/{id}/consumers` | what reads the model (`{id}` an item id, `name@major` or `table:name`): `{consumers[{kind, id, title, status, owner, workspace}], hidden}` (the ones the caller may not see are counted in `hidden`); the same list is `usedBy` in `describe` |
| `POST` | `/bi/models/{ref}/preview-as` | body `{role, query?}` (`query` a model query without `model`; default: no fields, no measures): the answer as a reader holding **only that role** would get it (the role's access to the model, row rules, masks by its raw power, hidden fields; no user attributes, so a rule on `user.desks` gives no rows), plus `previewAs: {role, attributes, by}`; a refusal the role would get is `refused: [{code, path, message}]` with no rows (never the asker's own answer). A bi-admin or the model's owner only (`403 DRS-9002` otherwise), who sees every record and every value: a person with a limited view of the model's data, or whose values are masked, is refused (`403`), because the role's answer may hold what they may not see; audited `bi-model-preview-as` |
| `GET` | `/bi/models/roles` | the roles that may use BI, for the designer's role picker; `?model=<ref>` keeps only the roles that can read that model's datasets |
| `GET` | `/bi/layer-datasets/{id}` | a dataset item as the model layer reads it: a narrowed dataset folded with its base (columns, grain, keys, meanings, row rules) |
| `POST` | `/bi/models/validate` | (needs `bi-author`) body `{yaml}` of a model or a `rachana: 2` dataset: Check without storing: `{kind, name, version, valid, problems[{level, code, path, message}], datasets[], measures[], exposures[{dataset, role}]}` (`exposures`: the security safeguard's findings) |
| `GET` | `/bi/pack-datasets` | the pack-generated datasets of the kinds the caller may open: `{datasets: [{name, id, title, pack, kind, version, mode, endorsement, columns, query}]}` |
| `GET` | `/bi/pack-datasets/{name}` | one generated dataset's YAML (read-only): `{name, version, readOnly: true, yaml}` |
| `POST` | `/bi/mq/subscribe` | a standing query: body `{query, throttle: "1s", deliver: rows \| diff \| value}`; answers `{subscription: "sq_…" (on a cluster `sq-<node>-…`: the node that holds it; any node relays its stream and close from there, as the subscriber), throttle, deliver, answer, cursor, group: "sg_…", mode: incremental \| recompute \| tick, subscribers}` (subscriptions with the same plan and security signature are one group, evaluated once; a second subscriber gets the group's answer without an evaluation). The same person asking the very same question again (same roles, query and `deliver` `rows` or `value`) gets the same subscription back with `readers` counted up; each `DELETE` counts one down and the last one ends it. A person holds at most `drishti.model.mq.max-subscriptions-per-user` (100) distinct ones (`429 DRS-9182`) |
| `GET` | `/bi/mq/stream` | `?ids=sq_a,sq_b` (all of the caller's when absent): server-sent events, `answer` (`{subscription, cursor, rows \| diff{upsert, delete} \| value, totals?, mode}`) when a subscription's answer moved on, at most one per its throttle (pushed by the generation bus when the model's data moves; the latest state wins), and `status` (`{subscription, state: live \| throttled \| tick \| failed, throttle, cursor, mode, group, lagMillis}`) every `drishti.analytics.live.status`. The first `status` is `{subscriptions, stream: "st_…"}` (on a cluster `st-<node>-…`): the stream's id, for `POST /bi/mq/stream/{stream}`. `gone` (`{subscription, code, detail}`) for a subscription it no longer carries: an asked id that is not the caller's, one closed, or one the caller may no longer read (rights are checked again at every `status`): subscribe again. `&fresh=true` (a stream opened again after a break) sends every subscription's current answer, whole, first. `404 DRS-9180` when the caller holds none of the ids (its node restarted, or cannot be reached): subscribe again. One person's page needs one stream, however many visuals it follows: the server holds a parked virtual thread per open stream, no pool or database connection |
| `POST` | `/bi/mq/stream/{stream}` | changes an open stream while it stays open: body `{add: [ids], remove: [ids], fresh: false}`; answers `{stream, subscriptions, gone: [{subscription, code, detail}]}` (an added id the caller does not hold is `gone`, never carried). Only the person who opened the stream, with the same roles, may change it: anyone else, a stream that ended, or a stream another node holds is `404 DRS-9180` (open a new one). Preview |
| `DELETE` | `/bi/mq/subscribe/{id}` | ends a subscription of the caller (`204`; `404 DRS-9180` for one they do not hold) |

**The query** (every key, [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)): `mq: 1`, `model`, `define` (local measures), `select: {fields, measures}`
(names or stable ids), `where` (the dataset query's operators plus `relative` with a `window` such as `last-30-days` and `top` with `n`, `by`, `dir`), `having` (a measure
against one number; a `top` is ranked among the groups that pass every `having`, so a group failing it never takes one of the `n` slots), `time` (one of `as-of`, `window: {from, to}`, `window: {last: 1h}`, `live: true`), `sort`, `limit` (default `drishti.model.mq.grouped-limit`), `totals`
(`grand`, `subtotals` or `{levels}`: only the measures that do not add up are asked per level), `drill: {hierarchy, path}`, `shape: grouped | rows`,
`options: {layer, explain, format}`. **`mq: 2`** ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer))
adds `params: {name: value}` (what-if values bound as `param.name` in the model's measures, and field parameters: `param.breakdown` in `select.fields` is the field
the value names; defaults when left out; `DRS-9164`), `calc: {Group: Item}` (calculation groups applied to every selected measure, the answer keeps the measure's
name; `DRS-9165`), `perspective: <name>` (names outside it are `DRS-9153`) and `options.budget: {millis, rows}`; `mq: 1` with one of these keys is `DRS-9150`. The
parameters' values, the items applied and the local measures are part of the plan hash, so of every cache key. Validation runs ten steps in order before any data is read; the first step that fails answers with all its problems
([section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). With `drishti.analytics.plan.guards: warn` the currency guard (`DRS-9158`) and the semi-additive rule (`DRS-9159`) are warnings in
`meta.warnings`, not refusals.

**Explain and Python measures.** With `options: { explain: true }` the answer's `meta` has `explain` (the plan as a tree, each node with its
`tier`: `source` for a fragment a SQL store runs, `java`, `python` for a `PyAggregate`; each scan with its `layer`: `columns`, `live`, `history`, `direct`,
`rollup <name>`), `tiers` (nodes per tier), `timings` (`engineMillis`, `pythonMillis`, `layer`, `sourceOrJavaMillis`) and `explainText` (the indented text of
[ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). A Python measure (`python: <item>`, `inputs`, `by`) may be asked in any grouped query: the
SQL measures run first, then the rows of its inputs with the answer's fields are read as the reader and the Python runner gives one value per group (a
masked input leaves the column `None`, said in `warnings`); it has no total. It runs on the server's compute pool `python` ([NOTEBOOK_AND_PYTHON.md](rupaka/NOTEBOOK_AND_PYTHON.md)).

**An answer** (the shape, values illustrative; the model `economy-growth` has a regional-analyst rule on its one dataset,
`pack.world-economy.economy`). As `rita` (an analyst of every region) and then as `hana` (an analyst of Africa), the same query:

```
POST /api/v1/bi/mq   {"mq":1, "model":"economy-growth@1", "select":{"fields":["economy.REGION_NAME"], "measures":["GDP","Economies","GDP per economy"]}, "sort":[{"by":"GDP","desc":true}]}
```

The implicit model of a pack dataset needs no model at all (`table:pack.world-economy.economy`; its default measures are named `Count of economy`, `Sum of
GDP_USD_BN`, ...: one `Sum of` per decimal column; `drishti.py bi model describe table:pack.world-economy.economy` lists them). The shape of the answer:

```
POST /api/v1/bi/mq   {"mq":1, "model":"table:pack.world-economy.economy", "select":{"fields":["economy.INCOME_NAME"], "measures":["Count of economy","Sum of GDP_USD_BN"]}, "limit":3}
```

**A refusal** carries the step's code, the path in the query and a `fix` where one exists (the designer shows it as a one-click change; the AI repair loop sends it back once):

```
POST /api/v1/bi/mq   {"mq":1, "model":"economy-growth@1", "select":{"fields":["economy.Region"], "measures":["GDP"]}}
```

**The plan, the security signature and the result cache** ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)).
Every question, whatever asked it (this endpoint, a report visual, an alert, a pivot, Drishti SQL), becomes one **logical plan**: a `SecureScan` per
dataset read (the reader's row rules ANDed, masks, hidden columns, the query's filters pushed in), a `SemiJoin` where a dimension's security reaches a fact,
an `Aggregate` per fact grain (met on the shared fields when there are several), then `Window`, `Having`, `Sort`, `Limit`, `Answer`. `meta.plan` is the
**plan hash**: the same question in any language has the same hash (names as stable ids, keys sorted, relative dates resolved; security is not in it).
`meta.signature` is the reader's **security signature**, an opaque id of their effective security on the model (resolved predicates, masks, hidden columns,
kinds they may not open; a model that reads answers asked as the reader is personal). Answers are cached by plan, signature and the data's generation, so
two readers with identical effective security share an entry and readers with different security never do; `meta.cached` says so. With `options.explain:
true`, `meta.explain` is the plan as a tree: a scan says *that* rules applied (`rules: 1`) and which columns are masked, never a rule's text. Shapes
(`hana`, then `hugo`, both analysts of Africa; then `hana` with explain):

```
hana: "meta": {"asOf": "2026-10-08", ..., "cached": false, "plan": "p_2dab3b12b3d48475", "signature": "s_f82a28ede96c9a86", "millis": 217.2, ...}
hugo: "meta": {"asOf": "2026-10-08", ..., "cached": true,  "plan": "p_2dab3b12b3d48475", "signature": "s_f82a28ede96c9a86", "millis": 2.2, ...}
"explain": {"op": "Answer", "columns": ["economy.REGION_NAME", "GDP"], "shape": "grouped", "inputs": [{"op": "Limit", "n": 500, "inputs": [{"op": "Aggregate",
  "by": ["economy.REGION_NAME"], "fact": "economy", "measures": ["GDP"], "inputs": [{"op": "SecureScan", "alias": "economy", "columns": ["region_name", "income_name", "gdp_usd_bn"],
  "dataset": "pack.world-economy.economy", "pushed": [["economy.income_name", "eq", ["High income"]]], "time": "as-of 2026-11-27", "version": "1.0.0", "rules": 1, "masked": []}]}]}]}
```

`POST /bi/mq/validate` also returns `plan`, `signature` and `explain` (without reading data). The guards refuse
(`drishti.analytics.plan.guards: refuse`): a sum adding several currencies in a group (`422 DRS-9158`, fix: add the currency to the fields or filter one) and a
balance added across dates (`422 DRS-9159`); a balance asked alone over a window is still answered as its last date's value, with the warning.

**Model semantics and access** ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). A model may carry
**field properties** every consumer inherits, **perspectives** and **object-level security**:

```yaml
fields:
  economy.REGION_NAME: { display: Region, folder: Geography, description: The World Bank region, category: region, sort-by: economy.REGION_NAME }
  economy.GDP_USD_BN:  { display: GDP (USD bn), format: amount0, folder: Output, summarise: sum, hidden: false }
measures:
  GDP: { expr: "sum(economy.gdp_usd_bn)", display: GDP, folder: Output, hidden: false }
perspectives:
  region-view: { title: Region view, fields: [economy.REGION_NAME, economy.GDP_USD_BN, regions.*], measures: [GDP, Economies] }
security:
  hidden-for: { roles: [bi-analyst], fields: [economy.currency], measures: [Reserves] }   # or a list of these
```

`GET /models/{id}/describe` gives each field its `display`, `folder`, `hidden` (not listed; still usable), `sortBy`, `category` (one of `none`, `country`,
`region`, `state`, `city`, `postcode`, `address`, `latitude`, `longitude`, `place`, `url`, `image-url`, `currency`, `percentage`, `identifier`), `summarise`
(`sum`, `avg`, `min`, `max`, `count`, `distinct`, `none`), and `format`/`description` when the model says them; each measure its `display`, `folder` and
`hidden`; and `perspectives` (`name`, `title`, `description`). `?perspective=<name>` keeps only that perspective's fields and measures (an unknown one is
`422 DRS-9153`). A field or measure **hidden for** a role the caller holds, and every measure that reads a hidden column, do not exist for them: absent from
`describe`, unknown to DEL validation and Drishti SQL (`DRS-9171`), and a model query naming one is `422 DRS-9152` "no field" / "no measure", exactly as a
typo (for example `{"code": "DRS-9152", "detail": "no field 'economy.currency' in this model"}`). A field of `describe`:
`{"field": "economy.GDP_USD_BN", "type": "decimal", "format": "amount0", "display": "GDP (USD bn)", "folder": "Output", "hidden": false, "sortBy": null,
"category": null, "summarise": "sum", ...}`.

**Reports shared without the model (the envelope).** A reader who may view a published report but has no read on its model (not in the model's workspace or
audience) can use the report: its visuals' model queries run as them (their row rules and masks) but only inside the report's **envelope**: the fields,
measures and filterable fields its visuals, slicers, drills, filters, bookmarks and links can produce. Anything else, such as a carried filter the report
never makes, is refused:

```
POST /api/v1/bi/reports/file:report:guarded-report/query   (hana: a viewer of the report, no read on its model)
```

| Method | Path | What it does |
|---|---|---|
| `GET` | `/api/v1/bi/reports/{id}/envelope` | what the report's readers without read on its model may ask (any reader of the published report may get it; `GET /reports/{id}` opens for them too, its `dataset` the model described within this envelope, `envelope: true`): `{consumer, fields, measures, filters}` (captured: `{"consumer": "file:report:lang-guarded-report", "fields": ["economy.REGION_NAME"], "measures": ["GDP"], "filters": ["economy.REGION_NAME"]}`) |
| `GET` | `/api/v1/bi/models/{id}/impact?target=<field or measure>` | the consumers whose envelopes use it: `{model, target, consumers: [{kind, id, title, status, owner, workspace}], unknown: [...]}` (`unknown`: consumers with no envelope, such as alerts) |

**Breaking changes:** publishing a model needs a new major version (`409 DRS-9126`) when a measure is removed or **changes meaning** (its
expression compiles to another tree, or its currency or additivity changes; a reformatting or the converter's DEL v2 text does not count), a field
consumers could use is removed or retyped, a relationship is removed or made inactive, a dataset leaves the model, or a dataset's grain changes.

**Lineage**: `GET /api/v1/bi/lineage/{ref}` (a report id, a model reference, or `table:<name>`): report to model to each dataset by alias,
down its `extends` chain to its root (a pack kind and its connector, a connector query, a Python item, another model, a SQL view), as far as the caller may
read; `problems` lists a root that cannot be traced (`DRS-9110`). Example in [README.md](rupaka/README.md).

**Check and the security safeguard.** Security binds to each dataset: a rule on one dataset does not hide another dataset of the model. So that this is never a surprise,
Check flags every dataset that no row rule restricts while a role is restricted elsewhere in the same model (`DRS-9130`, a warning in Check) and publishing the model is
refused (`409 DRS-9130`) until the dataset gets a rule or the model says `may-see-all: { <alias>: [<role>] }` under `security` (the publish records it, audited
`bi-model-may-see-all`). Shapes (a second dataset added without a rule):

```
POST /api/v1/bi/models/validate   {"yaml": "...the economy-growth model with a second dataset regions..."}
```

Publishing a model or a `rachana: 2` dataset also refuses a breaking change without a new major version (`409 DRS-9126`: a measure, column or relationship removed by
its stable id, a relationship made inactive, a grain key changed). Saving one writes the stable ids it lacks into its YAML (`id: md_…`, `c_<column>`, `m_<measure>`,
`r_<n>`; existing ids are never changed); saving a generated dataset is `409 DRS-9107`.

**A standing query**: `POST /api/v1/bi/mq/subscribe {"query": {"mq":1, "model":"economy-growth@1", "select":{"measures":["Economies"]}}, "throttle":"1s", "deliver":"value"}`
answers `{"subscription": "sq_29e4946cc8662be8", "throttle": "1000ms", "deliver": "value", "answer": {...the answer, "rows": [[213]]...}, "cursor": "g-0"}`; its stream
(`GET /api/v1/bi/mq/stream?ids=sq_29e4946cc8662be8`) opens with `event:status data:{"subscriptions":["sq_29e4946cc8662be8"],"stream":"st_5d0c4a8b1e7f2936"}` and, while the data does not move,
says every five seconds `event:status data:{"throttle":"1000ms","state":"live","cursor":"g-0","subscription":"sq_29e4946cc8662be8"}`; `DELETE
/api/v1/bi/mq/subscribe/sq_29e4946cc8662be8` answers `204` and the stream ends. A subscription is evaluated again, in full and as its owner, when a dataset of its model changes data
generation (a load, a refresh, a live batch).

**Tokens.** `POST /bi/mq`, `/bi/models/{id}/query`, `/bi/mq/validate`, `/bi/models/validate` and `/bi/mq/subscribe` are reads (`token-read-posts`); ending a subscription
(`DELETE /bi/mq/subscribe/{id}`) needs `bi:write`. Every model query is audited: `bi-mq` for a model, `bi-query` for a version-1 file.

## 6. Expressions: `/api/v1/bi/expr`

See [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions) and [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer). The
Drishti expression language, DEL v2 (Python-like), has **one parser, on the server**; the console's expression editor completes from the catalogue and
checks through `validate`, it never parses for meaning. All three need the `bi` power; none reads data or stores anything (the two POSTs are open to a
read-only token).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/api/v1/bi/expr/functions` | the function catalogue (`?scope=row\|rule\|aggregate` keeps the functions allowed there): each function's `name`, `family`, `signature`, `params` (`name`, `type`, `default`, `keywordOnly`, `variadic`), `returns`, `scopes`, `status` (`built` or `planned`), `since`, `description`, `examples` (`expr`, `says`), `edgeCases`; plus `keywords`, `operators`, `literals` and `scopes` |
| `POST` | `/api/v1/bi/expr/validate` | body `{expr, scope?, model?, yaml?, alias?}`: checks one expression. `scope` is `row`, `rule` or `aggregate` (default); `model` a model reference (`name@major`) or `table:<name>` — the fields and measures are the model's **as the caller sees them** (hidden columns absent, masked ones marked); `alias` the dataset whose row is in context in row and rule scope (default: the only one). Without `model`, only the language and the catalogue are checked. `yaml` instead of `model`: the designer's **unsaved** model (`model:`) or `rachana: 2` dataset (its implicit model), its datasets resolved as published, read as the caller; the answer has `draft: true`. A measure on a model is also compiled the way publishing would, and planned the way a model query would be: a measure whose aggregates join facts with no path between them is `DRS-9156` while it is written. Always `200` |

The validate answer (the shape; `rita` on the model `growth-model`):

```json
{"expr": "calc(sum(economy.gdp_usd_bn), where=economy.region_name == 'Europe & Central Asia') / measure('m_count')", "scope": "aggregate", "type": "decimal",
 "uses": {"functions": ["sum", "measure"], "fields": ["economy.gdp_usd_bn", "economy.region_name"], "measures": ["Economies"]},
 "syntax": "del2", "valid": true, "problems": [],
 "model": {"id": "file:model:growth-model", "name": "growth-model", "version": "1.0.0", "implicit": false, "compat": false}}
```

A problem has `code`, `level` (`error` or `warning`), `message`, `fix` (or null) and `at` (`start`, `end`: character offsets into `expr`), so the editor
underlines it and offers the fix as a button:

```json
{"expr": "calc(count(economy), where=economy.capital < 'M')", "scope": "aggregate", "type": "integer", "syntax": "del2", "valid": false,
 "problems": [{"code": "DRS-9161", "level": "error", "message": "'economy.capital' is masked for you: a filter on it (<) is refused",
               "fix": "filter on a field that is not masked", "at": {"start": 20, "end": 30}}], ...}
```

`syntax` is `rachana`; a text in another syntax is not read (`valid: false`). The codes are in [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions). The CLI:
`drishti.py bi expr functions|validate` ([CLI_REFERENCE.md](CLI_REFERENCE.md)).

## 8. Drishti SQL: `/api/v1/bi/sql`

See [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer): one read-only
statement over one model, as the caller. An MQ-shaped statement is exactly one model query (same plan hash, same cache entry as the MQ); a composite one
(`WITH`, `UNION`, a subquery, a window over the answer) runs its model queries as the caller and the rest over their answers. Both need the `bi` power and
read on the model; neither changes anything (open to a read-only token). Every statement is audited as `bi-sql` with its text.

| Method | Path | What it does |
|---|---|---|
| `POST` | `/api/v1/bi/sql` | body `{model, sql, format?}`: `model` is `name@major` or `table:<name>`; `format` `json` (default), `csv`, `jsonl` (one row a line, the column names as keys, `application/jsonl`; answered at once, never as a run) or `arrow`. The answer: `sql: 1`, `model`, `columns` (each with `name`, `type`, `masked`, and for an MQ-shaped statement `kind`, `id`, `source`: the model query's column), `rows`, `rowCount`, `meta` (`shape`: `mq` or `composite`; for `mq` the model query's meta: `query`, `plan`, `signature`, `cached`, `warnings`, `asOf`, ...; for `composite` `leaves`, the leaves' plan hashes). `EXPLAIN SELECT ...` answers `{explain: true, shape, plan, signature, queries, outer (composite), tree, text}` instead |
| `POST` | `/api/v1/bi/sql/validate` | body `{model, sql}`: `{valid, shape, queries, columns: [{name, source, kind, type}] (type: a field's column type; a count, `count()` or `distinct()` an `integer`, any other measure a `decimal`), plan, signature, problems: []}` without reading data; or `valid: false` with `problems` (`code`, `message`, `fix`, `at: {start, end}`). Always `200` |

A refusal is `422` with `code` (`DRS-9170` to `DRS-9179`, or the model query's own), `path: "sql@<offset>"` and `fix: {at, write}` (captured):

```
POST /api/v1/bi/sql {"model": "growth-model@1", "sql": "SELECT economy.region_name FROM economy JOIN regions ON economy.region_name = regions.x"}
```

The answer of an MQ-shaped statement and of a composite one are shown in [RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions). The CLI:
`drishti.py bi sql "SELECT ..." --model M [--explain] [--format table|json|csv]`.

## 9. BI runs: `/api/v1/bi/runs`

Every BI question can be a bounded, visible job ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). The existing query endpoints
(`POST /api/v1/bi/mq`, `POST /api/v1/bi/models/{id}/query`, `POST /api/v1/bi/sql`, `POST /api/v1/bi/reports/{id}/query`) accept the
standard header `Prefer: respond-async[, wait=<seconds>]` (RFC 7240). With it the question is submitted as a run computed as the caller and
the server waits up to `wait` (default `inline.wait`, 2 s; at most `inline.max-wait`, 10 s): done in time, `200` with the endpoint's usual body and the run's id in the
`Drishti-Run` header (also `X-Bi-Run`); not done, `202 {run}` with `Location`, and the run keeps going, visible in the Runs tab, with a `bi-run` notice on the bell
when it ends. `wait=0` submits it as a background run at once. Without the header every endpoint answers in the foreground. The body fields
`interaction: true` (a slicer, cross-filter or drill: never becomes a job; a question too large for an interactive answer is refused
`409 DRS-9089`) and `supersedes: "<report>/<page>/<visual>"` (a newer question with the same key cancels the older) are taken off the body
before it is read, as are `confirm: true` (the confirmation given in advance; also the re-ask after a `DRS-9089` with `interaction: false`)
and `confirmToken` (confirms the waiting run it was given for). A question too large for an interactive answer (`DRS-9029`) without
`interaction` becomes a background run (`202`). An MQ with `options.explain` and SQL `EXPLAIN` answer at once. The statement endpoints
(`POST /api/v1/bi/reports/statement/preview` and `/file`) take the same header: inside the wait the same answer as without it (the file, with
`Drishti-Run`); past it `202 {run}`, and the run's result is the preview, or `{format, filename, contentType, pages, bytes}` (the file in base64).

**The planner** sizes an MQ or SQL question from metadata before anything runs (built layers' `meta.json`, the connector's row statistics:
Delta add actions, Iceberg manifests; then what earlier builds taught): an *interactive* or *known heavy* question waits inline; an *ad-hoc
heavy* one answers `202` at once, or `409 DRS-9082` with `{estimate, confirmToken, runId, run, confirm}` when its estimate passes
`confirm.above-seconds` or `confirm.above-rows` or its size is unknown; past the local engine's `engine.max-read-rows` it is refused
`413 DRS-9086`. Without `Prefer`, the synchronous `DRS-9029` comes from the same metadata, before any layer is built.

A result is reused only under the same key: the canonical question, the caller's **security signature**, the data version and the
engine semantics. The data version is the hash of the version of every table and date the question reads, so a stored result is reused
after a server restart while the data is unchanged, and never once a date is restated. A stored or running result is never served across signatures (a viewer never reads an administrator's answer, in
either order). Results are kept under `<data>/bi-runs` (`store.dir`) for `retention.days` (30) after the last open.

| Method | Path | What it does |
|---|---|---|
| `POST` | `/api/v1/bi/runs` | body `{source, options}`: `source` `{type: mq, mq}`, `{type: sql, model, sql}` or `{type: report, id, page, visual, state}`; `options` `{wait ("PT2S", or seconds; 0: background at once), interaction, supersedes, title, confirm, confirmToken}`. `200 {run, answer}` done within the wait; `202 {run}` (with `Location`); `409 DRS-9082` (above) |
| `POST` | `/api/v1/bi/runs/estimate` | body `{source}`: `{tier, engine, estimate, reuse: {key, runId} \| null, confirm, refusal}`; runs nothing and reads no data. The estimate is a range with its `basis` (`layers`, `delta-stats`, `iceberg-manifests`, `history`, `unknown`) and `why` |
| `GET` | `/api/v1/bi/runs` | `?state=done,reused&source=&q=&since=7d&limit=50&after=<run id>` (`state` comma-separated; `since` `7d`, `30d`, `12h` or an ISO date or instant): `{runs: [run], next, storage: {bytes, results}, nodes: {failed: [{node, reason}]}}`, the caller's runs newest first. **In a Drishti*net cluster** the list holds the caller's runs of every member alive (merged by `submittedAt`), a member that does not answer in `nodes.failed`; a heavy submit of a model another member owns runs there (the run's id names that member), and a run's result and actions are answered by the member that holds it, from any member (`502 DRS-5052` while it cannot be reached) |
| `GET` | `/api/v1/bi/runs/{id}` | the run object (below); the runner and owner, and a bi-admin (state only) |
| `GET` | `/api/v1/bi/runs/{id}/result` | `?format=json&offset=0&limit=5000` (`format=jsonl`: the same page as JSON Lines, the export's column names): the stored answer (the endpoint's own body shape) with `page: {offset, limit, total}`, for the runner, and for a recipient of a share as their own version (see share); `409 DRS-9083` not done, `410 DRS-9084` removed. |
| `GET` | `/api/v1/bi/runs/events` | server-sent events: `hello` (the caller's unfinished runs), then `run` `{id, state, progress, phase, rowsOut, code}` per change, `status` every 15 s |
| `POST` | `/api/v1/bi/runs/{id}/cancel` | `202 run` (`cancelled`, reason "cancelled by you"); the run's thread is interrupted, which frees its admission place and connector reads at once |
| `POST` | `/api/v1/bi/runs/{id}/rerun` | body `{data?, fresh?, wait?}`: the same question again as the caller, as `POST /runs` answers. `data`: `same` (the default: as of the run's resolved date) or `latest` (a one-date as-of resolved again now, through the same as-of rule; a range or a SQL statement is asked as it was); `fresh: true` computes a new answer (no stored result reused, no running twin joined; the run's owner only, else `403`); `wait` an ISO duration (`PT2S`). The new run has `rerunOf`, `rerunData` (`same` or `latest`; `data` keeps the data versions) and `fresh` |
| `POST` | `/api/v1/bi/runs/{id}/keep` | body `{days}` (at most `retention.max-days`): `200 run` with `expiresAt` |
| `DELETE` | `/api/v1/bi/runs/{id}/result` | `204`; the row stays, `expired` |
| `POST` | `/api/v1/bi/runs/{id}/confirm` | `{confirmToken}`: queues an `awaiting-confirm` run (`202 run`); a wrong token is `400`, a run past `confirm.ttl` is cancelled |
| `POST` | `/api/v1/bi/runs/{id}/export` | body `{format: "csv" \| "xlsx" \| "jsonl"}` (default `csv`): the result as a file (`Content-Disposition`), through the BI exporter: the caller's own version (a recipient's re-masked or recomputed answer), masked columns named in the note, cut at `drishti.distribution.export.max-rows` with a note. `parquet` and `pdf` are `400` |
| `POST` | `/api/v1/bi/runs/{id}/share` | body `{to: ["bob", "role:analysts"]}` (the owner; a finished run): `{shares: [{recipient, mode, recipientRun}]}`, one per person (`role:x` expands to its members now). `mode`: `same` (equal security signature: the stored result), `re-masked` (the same row rules and more masks: the stored result with the extra columns masked as the engine masks them), `recomputed` (anything else: a new run as the recipient, `shared.from` the original; `recipientRun` is its id; recipients with equal rights share one computation). A person who may not read the model gets `mode: null` with `code` and no share. The recipient sees the run in their list and `GET`, and reads its result as their own version, decided again at every read: rights narrowed since the share answer `403 DRS-9021` "re-run it", never the wider answer. The notice names the sharer and the title only |
| `DELETE` | `/api/v1/bi/runs/{id}/share/{recipient}` | `204`; the recipient's own recomputed run stays theirs |
| `POST` | `/api/v1/bi/runs/{id}/promote` | body `{name?, title?, to: dataset\|report}` (the runner, with `bi-author`; a finished model query or SQL run; `promote.enabled`): `201 {snapshot, version, dataset: {name, item}, report: {item}\|null, yaml}`. The rows are the runner's view (masked columns hold the mask and are declared `masked`); a draft dataset `source: {run: <name>, version: N, token}` in the runner's workspace (and a draft report on it with `to: report`). Promoting again under the same name is version N+1 of the same draft item; a name another person promoted is `409 DRS-9004`; a report visual or statement run is `400` |
| `POST` | `/api/v1/bi/runs/{id}/schedule` | body `{schedule: "business-days 07:30", data: "latest"}` (the subscription grammar: `daily HH:MM`, `weekdays HH:MM`, `business-days HH:MM`, `weekly mon 08:00`, `monthly last 18:00 [business]`; not `after-load`): `201 {id, runId, title, source, schedule, data, enabled, lastRun, nextAt, createdAt}`. Each firing asks the question again as the owner **now** (an owner who lost access gets a failure and a notice, never someone else's rights): a visible background run, confirmed in advance. The run object's `schedule` is this |
| `GET` | `/api/v1/bi/runs/schedules` | `{schedules: [schedule]}` (the caller's); `PUT /api/v1/bi/runs/schedules/{id}` `{schedule?, enabled?}` answers the schedule, `DELETE` `204` |
| `POST` | `/api/v1/bi/admin/runs/suggestions/{id}/accept` | bi-admin: a rollup suggestion (below) accepted: the drafted rollup is added to the model's draft under `rollups:` (comments kept; reviewed and published as any change); `{id, model, grain, …, status: "accepted", item}`. A pack's model is accepted with the YAML to add by hand (`item: null`) |
| `POST` | `/api/v1/bi/admin/runs/suggestions/{id}/dismiss` | bi-admin: `status: "dismissed"` |
| `GET` | `/api/v1/bi/runs/settings` | `{enabled, inlineWait: "PT2S", maxWait: "PT10S", confirmAboveSeconds: 60, retentionDays: 30, eventsUrl}` (what the console needs) |
| `GET` | `/api/v1/bi/admin/runs` | bi-admin: `{now: {slots: {interactive, standing, background: {used, cap}}, admissionWaitP95Ms}, queue: {byClass, byUser, oldestSeconds, oldestUser, queued, workers}, running: [run], storage: {resultsBytes, maxBytes, results, oldest, snapshotsBytes, snapshots, topUsers}, accuracy: {medianRatio, p10, p90, samples, basis, unknownShare}, inline: {inlineShare, jobMedianSeconds}, settings: {file, inlineWait, confirmAboveSeconds, retentionDays}, nodes: [{node, alive}], suggestions}` ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). `admissionWaitP95Ms` is the interactive admission wait over the last 5 minutes (null when none); `accuracy.basis` is `{<basis>: {medianRatio, samples}}`; `suggestions` are repeated heavy questions as rollups ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)): `[{id, model, grain, filters, runs, medianSeconds, status (suggested, accepted, dismissed, built), rollup {name, table, by, measures}, yaml, words, decidedBy, item}]`, counted per model, grain and filters' shape (never a value) past `suggest.min-runs` in `suggest.window` with a median of `suggest.min-seconds` |
| `POST` | `/api/v1/bi/admin/runs/{id}/cancel` | bi-admin: `202 run` (reason "cancelled by an administrator (name)") |

The run object (the contract with the console, [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)):
`id` (`r-<node>-<ulid>`), `title`, `source {type, id, title, model, page, visual, href}`, `runner`, `owner`, `workspace`, `params`, `asOf {from, to, dates}`,
`data {version, words, tables}`, `tier` (`interactive`, `known-heavy`, `ad-hoc-heavy`), `engine`, `class`, `state` (`planned`, `awaiting-confirm`,
`queued`, `running`, `storing`, `done`, `reused`, `failed`, `cancelled`, `expired`), `progress`, `phase`, `estimate`, `actual {rowsRead, rowsOut,
bytesOut, seconds}`, `code`, `reason`, `node`, `attempt`, `submittedAt`, `startedAt`, `finishedAt`, `expiresAt`, `reuse {of, mode} | null`,
`shared {from, with}`, `group`, `rerunOf`, `promotedTo`, `can {open, cancel, rerun, export, share, promote, schedule, keep, delete, confirm, discard}` (computed
for the caller), `links {self, result, events}`, `schedule` (the owner's schedule of the run, else null) and `confirmToken` (the owner's, while
`awaiting-confirm`). Fields are never removed. Submitting and estimating are open to a read-only token; the other
changes need the `bi:write` scope (the administrator's cancel `bi:admin`). Every answer has `Cache-Control: no-store`.

After a restart, every queued or running run of the node is started again as its runner (attempt + 1, up to `restart.max-attempts`) or failed
`DRS-9085` with a reason; each is told on the bell. Settings: `config/runs/runs.yaml` ([CONFIGURATION.md](../admin/CONFIGURATION.md#bi-runs-configrunsrunsyaml)).

## 10. Reports: `/api/v1/bi/reports`

See [README.md](rupaka/README.md) sections 14 to 16 and [the reports tutorial, Part A](rupaka/REPORTS.md#part-a--your-first-bi-report). A report is a BI item of kind `report` (id `bi-<hex>`, or `file:report:<name>` for a shipped file). Who may read the item is decided as for
any item (`404 DRS-9001` otherwise); what a visual shows is the dataset engine's answer for the caller (their row rules and masks). A personal token reaches the reads and the queries (they change nothing).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/reports/{id}` | the report for this caller: `{id, title, description, status, shipped, sample, valid, problems[{level, code, path, message}], report, dataset, mayEdit}`; `report` is the model (the YAML's structure with defaults filled in), `dataset` the model of the dataset it reads (tables with columns, measures, hierarchies, relationships; no row rules); when visuals name datasets of their own (`dataset:`), `datasets` maps each such name to that dataset's model, and `report.links` are the fields declared to mean the same across datasets ([README.md](rupaka/README.md)) |
| `POST` | `/bi/reports/{id}/query` | one visual's data: body `{page, visual, state}`; the answer is the dataset query's JSON answer plus `highlight`, `visual`, `query` (what was asked) and `mq` (the model query it ran as), `limit` (the rows it asked for; a `state.limit` above the visual's own raises it to at most 5,000: "Show all"), `period` (a time series asked by `week`, `month`, `quarter` or `year` so its whole range fits; the axis column keeps its name) or `truncated: true` with `total` (the rows in all, at most 50,000, `totalMore` past it), and, over a dataset with a live table, `live` (below); `?explain=true` adds the SQL for BI authors; `?format=arrow` answers an Apache Arrow IPC stream (a Perspective visual's rows, masked for the caller) with `X-Bi-Rows`, `X-Bi-Masked` and `X-Bi-Live` headers; `Accept: application/vnd.apache.arrow.stream` (no `format`) answers **the JSON answer itself as Arrow**: its rows the record batch, everything else in the schema's metadata ([Answers as Arrow](INTEGRATION_GUIDE.md#37-answers-as-arrow-the-accept-header), below) |
| `POST` | `/bi/reports/{id}/pages/{page}/view` | one page of the report as ONE ViewModel (the page host; stability `console`): body `{state, controls, visuals}` (`state` the report state every visual shares, `controls` the reader's control values by control id as the views painter's bind sends them, `visuals` each visual's own drill path, rows and limit by visual id); every visual asked by the same answer builder as `/query`; answers `{report, page, view, answers, errors, slicers, controlIds}`: `view` holds every panel of the page, their rows in one `datasets` map, the page's grid as `layout.areas` and the page's slicers as its `controls` row (a `multi-select`, a `number-range` or `date-range`, or a `dropdown` of relative-date windows; one control id per sync group); `answers` each visual's answer without its view; a visual that cannot be answered is a panel in words and a line of `errors`. `422 DRS-9035` (no such page, a malformed state or `controls`) |
| `GET` | `/bi/reports/{id}/live` | **SSE**: the report's live tables as they change: `hello`, `tick`, `status` (below); `429 DRS-9051` when too many streams are open |
| `POST` | `/bi/reports/query` | the same for a draft (needs `bi-author`): `{report \| yaml, page, visual, state}` |
| `POST` | `/bi/reports/validate` | `{yaml, quality?}` (needs `bi-author`): `{valid, problems[], report}`; `quality: true` adds the accessibility, layout checks |
| `POST` | `/bi/reports/format` | `{report: {...}}`: the model written as YAML the way a person writes it: `{yaml}` |
| `GET` | `/bi/reports/catalogue` | `{visuals: {type: {group, wells: {name: {kind, required, max}}}}, reserved[], slicerModes[]}`; the visuals include `bubble`, `funnel`, `histogram`, `box` and `map`, and `reserved` is `entity-view`, `shape`; the `python` visual (group `python`); the `tile` visual (group `board`), the `split` well of bar, column, line and area, and `families` (each type's format family) |
| `GET` | `/bi/reports/format-schemas` | the typed format of each visual family: `types` (type to family), `families` (per family its `types`, `order` of sections and `properties`, every `$ref` resolved, each with `type`, `enum`, `minimum`, `maximum`, `x-label`, `x-hint`, `x-group`, `x-hook`, `x-control`, `x-types`) and `schemas` (the files as written) ([README.md](rupaka/README.md)) |
| `GET` | `/bi/themes` | the theme items you may use: `[{id, name, title, palette, background, shipped, status}]` (published ones and your own drafts) |
| `GET` | `/bi/themes/{name}` | one theme (`rachana, theme, version, title, palette, background, foreground, font, good, bad, visuals`); `404 DRS-9001` when there is none |
| `POST` | `/bi/themes/validate` | `{yaml}` (needs `bi-author`): `{valid, problems[], theme}`; a bad palette, colour, font or visual default is `DRS-9036` ([README.md](rupaka/README.md)) |
| `POST` | `/bi/themes/sample` | body `{visuals: [{id, type, title, wells, format}]}` (needs `bi-author`): for each visual, the fixed sample the theme designer paints a theme on: `{columns, rows, rowCount, meta, ...}` (North, South, East and West by sales and margin; a card shows 119 million); the page paints, the server binds |
| `GET` | `/bi/reports/dataset?ref=` | (needs `bi-author`) the model of the dataset a report names (a catalogue id, a file name or the dataset's name): what the designer's Fields pane shows |
| `POST` | `/bi/reports/{id}/python` | body `{page, visual}`: what the console's runner runs for one python visual: `{id, title, version, status, draft, manifest, measure, params, run, visual}`; `manifest` holds the Python item as the caller reads it (the published version, or the draft for those who edit it) with its `source`; `measure` is `{name, inputs, by}` for a Python measure or null. A read: on the token read allow-list. `422 DRS-9035` (no such python visual), `DRS-9070` (the item is not valid) |

**Rupaka Studio routes** (`/api/v1/bi/studio`, the server half of the report canvas; each answers as the caller, so row rules and masks apply):

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/studio/libraries` | `{libraries: [{name, version, source, files}], problems, level}` (`level`: the highest language level the server reads): the fragment libraries offered to the caller (each `files` holds the manifest, every fragment and every base golden view), sorted by name; `ETag` and `304` on an unchanged offer. The Studio's catalogue reads it |
| `POST` | `/bi/studio/check` | body `{sutra}`: `{problems: [{code, severity, message, range}]}`, the server's own compiler; a library the caller is not offered is one `RCH-2110` at the `libraries:` line |
| `POST` | `/bi/studio/preview` | body `{sutra, controls?, date?}`: `{viewModel, marks}` as the caller (`marks`: masked, partial, stale, no access) |
| `POST` | `/bi/studio/suggest` | body `{fields: [{name, measure?, date?}]}`: `{visual, panel, wells}`, the best visual for the dropped fields (`visual` is null when none fits) |
| `GET` | `/bi/studio/visuals` | `{visuals: [{id, label, panel, wells}]}`: the Properties picker |
| `GET` | `/bi/studio/libraries` | `{libraries: [{name, version, source, files}], problems, level}` (`level`: the highest language level the server reads): the fragment libraries offered to the caller (manifest, fragments, base goldens); `ETag` on the answer, `If-None-Match` gets `304` while the offer is unchanged |
| `GET` | `/bi/studio/format-schemas` | `{types, families}`: each visual type's format family and each family's section `order` and resolved `properties` (the Format section is generated from them) |
| `POST` | `/bi/studio/open` | body `{body}` (an item's text): `{text, migrated, notes}`; an old report is converted for the canvas, nothing is written |
| `POST` | `/bi/studio/passage` | needs `rupaka:passage` (power `bi-author`). Body `{op, passage, text?, textDigest?, model?, models?, ...}`, `op` one of `read`, `compose`, `answer`, `describe`; answers `{state, words?, plan?, questions?, ops \| text?, conflicts?, findings?}` with `Cache-Control: no-store`. `compose`, `answer` and `describe` need `textDigest`, the SHA-256 (lower-case hex) of the text as the page holds it, and answer `RMK-808` without it. The names are the caller's offer: a masked or hidden field is absent, so it cannot be named. `state` is `none` (no passage yet), `refused` (with `code` and `words`) or the pipeline's own. The strict pipeline uses no model; the codes are in the Rachana guide `docs/products/rachana/v1.13.0/docs/WRITING_SUTRAS.md` (section "The passage pane") |

**The state** of a visual query is what the person has done on the page: `{"slicers": {"income": ["High income"], "gdp": {"from": 100, "to": 3000}}, "selections": [{"visual": "by-region", "field": "economy.REGION_NAME", "values": ["East Asia & Pacific"], "highlight": false}],
"drill": ["East Asia & Pacific"], "carry": [{"field": "economy.NAME", "op": "in", "values": ["Japan"]}], "dates": {"from": "2026-10-01", "to": "2026-10-08"}, "rows": true, "limit": 200}`. Slicers are by the slicer's visual id (a list, or `{from, to}`); selections are the marks selected on
other visuals (`highlight: true` asks a bar or column chart for the highlighted answer as well); `drill` is the values clicked down the visual's hierarchy; `carry` is what a drill-through or a bookmark carries; `rows` shows the rows behind the visual
(`true`, or `{field, values}` for one mark). Anything wrong is `422 DRS-9035`. The state may carry `params` (`{"breakdown": "economy.REGION_NAME", "scale": 0.5}`): the
reader's parameter values of a report on a model. A field parameter named in a well (`param.breakdown`) is drawn as the field or measure chosen, and the answer has `wells` (the visual's
wells as drawn); every parameter value rides on the model query as MQ v2 `params` (`422 DRS-9037` for a value a field parameter does not list; [README.md](rupaka/README.md)).

The bar of a report *Growth overview* (the shape, values illustrative; `rita` holds the raw power):

```
POST /api/v1/bi/reports/file:report:growth-overview/query   {"page": "overview", "visual": "by-region", "state": {"selections": [], "drill": []}}
```

**True totals and distributions.** The answer of a **matrix** with `format.subtotals` or a **table** with `format.totals` carries `totals`: `[{by: [fields], columns: [names], masked: [names], rows: [[...]]}]`, one entry per level, for the measures that do not add up
(a ratio, an average, a distinct count, a percentile, a minimum, a maximum, a time-intelligence measure), worked out by the engine as the caller ([README.md](rupaka/README.md) has a captured answer). A **histogram** answers with the columns `bin`, `count`, `from`, `to` and a **box plot** with the category, `min`, `q1`, `median`, `q3`, `max`, `count`, `outliers`: the server
asks the engine for the measure of every member of the axis (at most `drishti.rupaka.report.distribution-rows`) and bins or summarises it, so `meta.members` says how many it read; a masked measure has no rows and `meta.masked` names it. A **map**'s answer is an ordinary one: the location (or latitude and longitude) columns and the measure. Nothing here is a new endpoint
and nothing a token cannot already do: these are the existing reads (`POST /bi/reports/{id}/query` is on the token read allow-list).

**Live reports.** A report over a dataset with a `mode: live` table ([TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md)) has a stream, `GET /bi/reports/{id}/live` (`Accept: text/event-stream`; with security on, the caller needs the right to read the report):

| Event | Data |
|---|---|
| `hello` | the live state when the stream opens: `{generation, lastUpdate, state, at, tables: [...]}`; `state` is `live`, `stale`, `starting`, `failed`, `closed` or `none` (a report with no live table: the stream ends after it) |
| `tick` | the same, whenever the tables changed, at most one per `drishti.analytics.live.frame` (250 ms): the **latest** state, so a slow client skips ticks and never queues them. It carries **no data**: the client asks its visuals again, as itself |
| `status` | the same, every `drishti.analytics.live.status` (5 s) when nothing changed or the state changed; also the heartbeat |

Each entry of `tables` is `{table, kind, state, rows, entities, subscribed, pushes, seq, epoch, generation, lastUpdate, lastSeen, startedAt, applied, skipped, evicted, deleted, error}`: `seq` is the table's change counter (`updateSeq` of its newest row), `epoch` grows when rows leave it,
`generation` grows with every change. The shape (a live table of a feed ticking about twice a second; `curl -N` shows the same):

```
GET /api/v1/bi/reports/file:report:live-stock/live
```

A JSON answer over such a dataset also carries `live` (the same object, read **before** the query ran, so asking "since `seq`" misses nothing): `"meta": {"layer": "live", ...}`, `"live": {"generation": 99, "state": "live", "tables": [{"table": "stock", "seq": 34943, "epoch": 0, ...}]}`.
The state's `since` (a number) asks for only the rows whose `updateSeq` is above it (a `perspective-*` visual is drawn as Drishti's grid from the JSON answer). A read with `?format=arrow` names the columns as the table names them, plus `id` and, for a live table, `updateSeq`. Captured on the demo lakes (the
administrator; for a reader without `raw` the masked column's values are `•••` in the bytes and `X-Bi-Masked` names the column):

```
POST /api/v1/bi/reports/file:report:live-stock/query?format=arrow   {"page": "grid", "visual": "all-stock", "state": {"limit": 3}}
```

A live table in `GET /bi/datasets/file:dataset:live-stock/layers` (the shape): `{"table": "stock", "mode": "live", "partitions": [], "live": {"kind":
"stock", "state": "live", "rows": 2000, "entities": 2000, "subscribed": 2000, "pushes": true, "seq": 2000, "epoch": 0, "applied": 2000,
"error": "following the first 2000 stock entities of more (drishti.analytics.live.follow-max)", "aggregates": [{"rollup": "byWarehouse", "groups": 32,
...}], ...}}`, then the `history` table (`every: PT10S`, `keep: 360`). The `error` there is a note, not a failure: the table follows at most
`drishti.analytics.live.follow-max` (2,000) entities of the kind.

Refusals are the standard problem body with the code: `422 DRS-9030` to `9032` (the report), `501 DRS-9033` (not built), `422 DRS-9034` (the dataset), `422 DRS-9035` (the state), and every dataset query code (`9020` to `9027`, `403 DRS-9021` for a masked column,
`422 DRS-9020` when a row rule makes a visual unanswerable). Every query is audited like a dataset query. From the console the calls are under `/bi/api/reports/...`; the console's page asks three queries at a time (the server allows three per person) and retries a `429`.

**Python items ([NOTEBOOK_AND_PYTHON.md](rupaka/NOTEBOOK_AND_PYTHON.md)).** A Python item is a BI item of kind `python` (the ordinary item calls above), so it is versioned, reviewed and published by them; publishing checks its manifest and refuses a bad one (`422 DRS-9070`).
The server never runs Python; these calls tell the console's runner what to run, and the console's routes run it:

| Call | Needs | What it does | Token rule |
|---|---|---|---|
| `POST /api/v1/bi/python/validate` | `bi` | body `{yaml}`: `{valid, problems[{level, code, path, message}], manifest, packages}`: every problem in a manifest, nothing stored | non-GET, on `token-read-posts` (a read: a personal token may call it) |
| `POST /api/v1/bi/python/input` | `bi` | body `{input, limit?, asOf?}`, `input` a Python dataset's input (a model query, or a pack kind read through a connector `{kind, pack?, connector?, each?, fields?, where?, limit?}`): that input's rows **as the caller** (the kind's entitlements, row rules and masks), cut to `limit` (1,000) and `drishti.analytics.transform.max-input-rows`; `?format=arrow` answers Arrow IPC with `X-Bi-Rows`, `X-Bi-Masked`, `X-Bi-Model`, `X-Bi-As-Of`, else `{model, kind, columns, rows, rowCount, masked, asOf}`. `DRS-9108` a bad input (with its path), `DRS-9102` a kind no pack declares, `DRS-9026` a connector not running ([README.md](rupaka/README.md)) | non-GET, on `token-read-posts` (a read) |
| `GET /api/v1/bi/python/{ref}` | `bi`, and the right to read the item | the item (catalogue id, shipped file name or title) as the caller reads it: `{id, title, version, status, draft, manifest` (the manifest carries `tests`)`; `404 DRS-9001` | GET: read |
| `POST /api/v1/bi/reports/{id}/python` | `bi`, and the right to read the report | body `{page, visual}`: what to run for one python visual (see the reports table above) | non-GET, on `token-read-posts` (a read) |
| `GET /api/v1/bi/python/runtime` | `bi` | the Python runtime: `{runs, why, where: server, pool, packages, pins, interpreter, isolation, calls, failures, mayRun}`; `why` says in words why code cannot run here (compute off, the pool missing or not strict, Windows, a pin that differs) | GET: read |
| `POST /api/v1/bi/python/check` | `bi` | body `{yaml[, tests]}`: the manifest's checks, the source's (parsed on the pool, not run) and the item's `tests:` run on the pool (`tests: false` skips them): `{valid, problems, manifest, packages, tests: {total, passed, failed, errors, ok, results[{name, status: pass \| fail \| error, message}]}}` | non-GET, on `token-read-posts` (stores nothing; the runs are audited) |
| `POST /api/v1/bi/python/visual` | `bi`, and the right to read the report | body `{report, page, visual, state}`: the visual's Python item run on the pool over the visual's rows as the caller: `{kind: measure, by, rows}`, `{kind: echarts, option}`, `{kind: vega-lite, spec}`, `{kind: svg, svg}` or `{kind: png, png}` plus `ms`, `inputRows`, `masked`, `item`, `version`, `measure`, `target: server`; a failure is the problem of `422 DRS-9071`, `403 DRS-9073`, `413 DRS-9072`, `503 DRS-9074` (+ `traceback` for `bi-author`) | non-GET, on `token-read-posts` |
| `POST /api/v1/bi/python/profile` | `bi` | body `{extract \| input, limit?}`: the profile of rows read as the caller (no code of anyone's) | non-GET, on `token-read-posts` |
| `POST /api/v1/bi/python/cell` | `bi-author` | body `{source, extract, extracts?: [{name, dataset, fields}], params?, limit?, timeout?, memory?}`: one Notebook cell on the pool over `df` (the extract, read as the caller) and `extract("<name>")`: `{kind: cell, stdout, table \| option \| svg \| png \| value, ms, inputRows, masked, truncatedInput, extracts}` | **token-never**: the console only |
| `POST /api/v1/bi/python/steps` | `bi-author` | body `{name, source, params?, inputs: [{name, input}], asOf?, limit?, timeout?, memory?}`: a Transform's step-by-step run on the pool over the inputs read as the caller | **token-never**: the console only |
| `GET /bi/python/status` (console) | signed in | the server's `GET /api/v1/bi/python/runtime` | the console's own route: session cookie, no token |
| `POST /bi/python/run` (console) | signed in; the server decides access | body `{report, page, visual, state}`: passed to `POST /api/v1/bi/python/visual`, which runs the visual's Python item on the server's pool, on the rows the server reads for this person; answers `{kind: measure, by, rows}`, `{kind: echarts, option}`, `{kind: svg, svg}` or `{kind: png, png}` plus `ms`, `inputRows`, `masked`, `item`, `version`, `measure`, `target`; a failure is `{code, detail}` (+ `traceback` for `bi-author`) with `422 DRS-9071`, `403 DRS-9073`, `413`/`504 DRS-9072`, `503 DRS-9074` | JSON from the console's own pages only: `Origin`/`Referer` same-origin and `application/json`, else `403 DRS-5002` / `DRS-5001`; no personal token (the console's session cookie) |
| `POST /bi/python/check` (console) | signed in; the server decides access | body `{yaml[, tests]}`: passed to `POST /api/v1/bi/python/check`: the manifest's checks, the source's, and **the item's `tests:` run on the pool** (`tests: false` skips them): `{valid, problems, manifest, tests: {total, passed, failed, errors, ok, results[{name, status: pass \| fail \| error, message}]}}` | as `/bi/python/run` |
| `POST /api/v1/bi/items/{id}/publish`, `/api/v1/approvals/bi/{id}/approve` | as for any item | an item of kind `python` that carries `tests:` has them run on the compute pool first (whoever asks: the console, a token, the command line): one that fails or cannot run refuses the publish with `DRS-9076`-style words (`422`); a bi-admin may send `{"force": true}` | as publish |
| `GET /bi/notebook` (console) | signed in with the `bi` power | the Notebook ([USER_GUIDE.md › The Notebook](USER_GUIDE.md#the-notebook)); `?item=<notebook id>` opens a saved notebook; `/bi/explore` and `/pyconsole` lead here (308) | GET: a page |
| `GET /bi/notebook/status` (console) | signed in | `{limits, python{runs, why, packages, where: server, mayRun}}` (`runs` false, with `why`, where the server cannot run Python safely) | GET: read |
| `POST /bi/notebook/python` (console) | signed in with `bi-author` (the server decides) | body `{extract, extracts?, source, params?}`: passed to `POST /api/v1/bi/python/cell` with the notebook's limits: the server reads the extracts as you and runs the cell on its compute pool | as `/bi/notebook/extract` |
| `POST /bi/notebook/extract` (console) | signed in; the server decides what rows | body `{dataset, fields[, filters, dates]}` or `{report, page, visual, state}`: the reader's masked rows, cut to `rupaka.notebook.max_rows`: `{columns[{name, type, masked}], rows, rowCount, total, truncated, masked}`; `422 DRS-9070` | the console's own route: same-origin JSON and the session cookie, else `403 DRS-5002` / `DRS-5001`; no personal token. Reads through the server's model query (`token-read-posts`) |
| `POST /bi/notebook/sql` (console) | signed in | body `{extract: {...as above}, sql}`: one Drishti SQL statement over the model the extract reads, run by the server as you (`POST /api/v1/bi/sql`): `{columns, rows, rowCount, truncated, ms, engine: server, plan, masked, model}`; `422 DRS-9070`, `413 DRS-9072` (text), the server's `DRS-9170` | as `/bi/notebook/extract` |
| `POST /bi/notebook/check` (console) | signed in | body `{yaml}` or `{notebook}`: `{valid, problems, cells, notebook, yaml, notes}`: the page's way to read and write a `notebook` item's body; `notes` name the cells of a cut kind left out (a `slice`) | as `/bi/notebook/extract` |
| `POST /bi/notebook/promote` (console) | signed in | body `{to: measure \| visual, name, source, columns}` (a Python item draft), `{to: transform, name, source, extracts}` (a Python Transform draft from a cell that joins extracts) or `{to: report, name, dataset, sql}` (a report visual, with `columns` and `qualified` to map the extract's names to the model's, and `target` and `page` to add it to an existing report draft you may edit): `{kind, title, yaml, notes, target, visual}`; nothing is stored, the page saves the draft with `POST /api/v1/bi/workspaces/me/items` (new) or `PUT /api/v1/bi/items/{id}` (existing) ([NOTEBOOK_AND_PYTHON.md section 2.6](rupaka/NOTEBOOK_AND_PYTHON.md#26-promote)) | as `/bi/notebook/extract` |
| `POST /bi/notebook/profile` (console) | signed in | body `{extract: {...as above}}`: the extract's profile (no code of yours), `{kind: profile, rows, columns: [{name, type, looksLike?, nulls, nullPct, distinct, unique, min?, max?, mean?, top, histogram?}], inputRows, masked, ms}` ([NOTEBOOK_AND_PYTHON.md section 2.7](rupaka/NOTEBOOK_AND_PYTHON.md#27-profile)) | as `/bi/notebook/extract` |
| `GET /bi/transform` (console) | signed in with the `bi` power | the Transform editor ([README.md](rupaka/README.md)); `?item=<python item>&dataset=<dataset item>` opens saved drafts | GET: a page |
| `GET /bi/transform/snippets`, `POST /bi/transform/snippet` (console) | signed in | the snippets library; body `{id, params, inputs}`: the step a snippet makes, `{label, code, snippet}`, each value written as a literal (`DRS-9070` a bad value) | read |
| `POST /bi/transform/compose`, `POST /bi/transform/parse` (console) | signed in | body `{spec}`: `{spec, source, python, dataset}` (the Python item's and the Python dataset's YAML); body `{python, dataset?}`: `{spec}` (YAML read back as steps) | read |
| `POST /bi/transform/steps` (console) | signed in with `bi-author` | body `{spec, asOf?}`: passed to `POST /api/v1/bi/python/steps`: each input read as you (at most `rupaka.transform.preview_rows`), then the step-by-step run on the compute pool: `{inputs: [{name, rows, columns, head, profile, masked, asOf, cut}], keys, steps: [{index, label, first, last, rows, columns, head, profile, ms, variable}], planned, complete, failed?: {index, label, line, error, traceback}, askedMs, ms, source}` | as `/bi/notebook/extract` |

```
POST /bi/api/reports/file:report:python-growth/python   {"page": "growth", "visual": "histogram"}                    (as rita)   200
```

## 11. Boards: `/api/v1/bi/boards`

[README.md](rupaka/README.md) is the reference. **A board is a report**: a page with `layout: board` holds tiles beside the report's own visuals, and it is read, saved, published and queried as a report (`/bi/items/...`, `/bi/reports/...`). These endpoints read a board file (`file:board:<name>`) and convert one to a report. A board holds no data: each tile names a report and a visual, and its data and its live stream are that
report's (`POST /bi/reports/{id}/query`, `GET /bi/reports/{id}/live`).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/boards/{id}` | `{id, title, description, status, shipped, sample, valid, problems[{level, code, path, message}], board, tiles, mayEdit}`; `board` is the model (pages, tiles with `at` and `alert`, `rotate`), `tiles` maps `"<page id>/<tile id>"` to `{report, reportTitle, page, type, live}` (`report` is the item id the tile resolved to for **this caller**, or null) |
| `GET` | `/bi/boards/reports` | (needs `bi-author`) the reports a tile can name: the published ones you may open and your own drafts, `[{id, title, draft, status}]`. A board that names a draft report cannot be published or proposed (`DRS-9052`) |
| `POST` | `/bi/boards/validate` | `{yaml}` (needs `bi-author`): `{valid, problems[], board, tiles}`: the structure and what each tile names inside its report (`tiles` maps `"<page>/<tile>"` to `{report, reportTitle, page, type}`) |
| `POST` | `/bi/boards/convert` | `{yaml}` of a board file in the older format (needs `bi-author`): `{converted: true, yaml}`, the report with board pages it becomes (nothing is stored), or `{converted: false, problems}` |
| `POST` | `/bi/boards/format` | `{board}` (the model, as `board` in the answers above): `{yaml}`, the board written the way a person writes it, one tile to a line; read back by `validate` to the same board. A tile's `alert` may carry `hysteresis` (a number of 0 or more): how far back inside a threshold the value must be before the tile drops a level ([README.md](rupaka/README.md)) |

Validating a board with a tile off the grid, a visual that does not exist and a report that does not exist:

```
POST /api/v1/bi/boards/validate   {"yaml": "board: bad\npages:\n  - id: p\n    tiles:\n      - { report: live-stock, visual: nope, at: { x: 0, y: 0, w: 13, h: 3 } }\n      - { report: no-such, visual: v, at: { x: 0, y: 3, w: 4, h: 3 }, alert: { warn: { op: lt, value: 0 } } }\n"}
```

Publishing a board (`POST /bi/items/{id}/publish`) checks its structure and refuses `422 DRS-9052`. From the console the calls are under `/bi/api/boards/...` and the stream is the channel subscription `bilive:<report id>` ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#live-bi-a-reports-live-tables)).

## 12. Export and subscriptions: `/api/v1`

Distribution ([TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md) is the reference). The file or the mail is made for the **caller** (or, for a subscription, each recipient): row rules and masks apply as for the screen.
Errors are `DRS-9060` (an export) and `DRS-9061` (a subscription); an unreadable report is `403 DRS-9002` or `404 DRS-9001` as everywhere in BI.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/distribution/status` | what the caller can do: `{export: {enabled}, subscriptions: {enabled, perUser, mine}}`: whether exports are on, whether subscriptions are on, how many the caller owns and the most they may. The report page asks it to show Export and Subscribe only when they work and to say why when they do not. Any token (read) |
| `POST` | `/export/{format}` | `format` is `pdf`, `png`, `xlsx`, `csv` or `jsonl` (one table row a line, keyed as the CSV's header; several sections: each line has `section`). Body `{type: "report", id, page?, visual?, state?, date?}` (`state` is the report's view state: `slicers`, `selections`, `drill`, `carry`, `dates`) or `{type: "view", id: "kind/id", date?, view?}` (`view` is the query text of the control values and column filters, `ctl.x=1&f.panel.col=gt:5`). Answers the file with `Content-Disposition: attachment` and `X-Export-Rows`. `422 DRS-9060`: exports off, an unknown format, a target that does not exist, over `max-bytes`, over `timeout` |
| `GET` | `/me/subscriptions` | your subscriptions: `{name, owner, title, target, schedule, date, format, recipients, narrative, webhooks[], sms, enabled, nextRun, loadDate?, runs[]}`; a run is `{id, at, trigger, status, sent, skipped, failed, retrying, deliveries[{to, status, attempts, channel?, user?, narrative?, error?, nextAttempt?}]}` (`channel` is absent for a mail, `webhook` or `sms`; `to` is then `webhook:NAME` or `sms:USER`; `narrative` on a mail is `written` or `skipped: why`) |
| `GET` | `/me/subscriptions/{name}` | one |
| `PUT` | `/me/subscriptions/{name}` | save: `{target: {type, id, page?, visual?, state?, view?}, schedule, format: html\|pdf\|xlsx\|jsonl, recipients: [user \| role:NAME], date?: today\|previous\|load, enabled?, title?, narrative?: bool, webhooks?: [name], sms?: bool}`. `narrative: true` opens each email with a short written summary of **that recipient's own** figures (needs the AI layer on, else `422`; written only when the AI policy lets the model see values, otherwise left out and the delivery says why); `webhooks` are names an administrator defined (`GET /notify/options`; unknown: `422`); `sms: true` texts each recipient who gave a number (needs a gateway, else `422`). `422 DRS-9061` says what is wrong |
| `DELETE` | `/me/subscriptions/{name}` | delete (`204`) |
| `POST` | `/me/subscriptions/{name}/run` | run now: one render and one mail per recipient, as that recipient; answers the run. A statement page (format `pdf` or `xlsx`) is one statement per recipient: each delivery has `statement: true`, `pages` and `file` ([README.md](rupaka/README.md)) |
| `POST` | `/me/subscriptions/{name}/pause` · `/me/subscriptions/{name}/resume` | pause or resume (a resumed one is scheduled from now) |
| `POST` | `/subscriptions/preview` | `{schedule}`: `{next: [3 instants]}` (empty for `after-load`) |
| `GET` | `/notify/options` | what alerts and subscriptions may use besides mail: `{webhooks: [name], sms: {configured, maxChars, phone}}` (`phone` is the caller's own number with all but its last two digits hidden, or empty). The URLs and secrets of the webhooks are never shown |
| `PUT` | `/me/phone` | body `{phone}`: the caller's own mobile number for texts (`+` and digits, spaces, dashes or brackets; blank removes it); answers `{phone}` hidden as above. Another person's number cannot be set or read. Like every `/me/**` call it is never open to a personal API token (`token-never`) |
| `GET` | `/admin/subscriptions` | everyone's (administrators) |
| `POST` | `/admin/subscriptions/{owner}/{name}/pause` · `/admin/subscriptions/{owner}/{name}/resume` | administrators |
| `DELETE` | `/admin/subscriptions/{owner}/{name}` | administrators (`204`) |

From the console: `GET /dist/bi/<report id>.<format>?page=&visual=&state=&date=` and `GET /dist/view/<kind>/<id>.<format>` download the files; the forms are on `/reports`.

Exporting a page as Excel, and what the first lines of the response are:

```
POST /api/v1/export/xlsx  {"type":"report","id":"file:report:growth-overview","page":"overview","state":{"slicers":{}}}
```

## 13. Approvals: `/api/v1/approvals`

The one queue of every four-eyes item ([USER_GUIDE.md › Approvals](USER_GUIDE.md#approvals)). Each kind keeps its own rules (who may
decide, four eyes, what a decision does); this is the only API that decides. Kinds: `sutra`, `change`, `bi`, `compute`, `function`,
groups `data`, `screens`, `access`. Nothing is kept per person: every answer is computed for the
caller, and a question thread is shown only to someone the item's kind shows the item to.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/approvals?box=inbox\|sent\|done\|all&group=&kind=&limit=200` | `{items: [{item, label, group, dueSoon, questions}], inbox, dueSoon, kinds, unavailable}`: due-soon items first (nearest due date first), then the newest. `inbox` = waiting for the caller to decide (never their own) |
| `GET` | `/approvals/count` | `{inbox, dueSoon}`: the top bar's count |
| `GET` | `/approvals/{kind}/{id}` | `{detail: {item, diff, effect, rules, facts}, label, group, dueSoon, questions, actions}`. `diff` is `{format: lines, rows: [{op, left, right}]}` or `{format: fields, rows: [{field, before, after}]}`; `effect` and `rules` are lines; `actions` a subset of `approve`, `reject`, `withdraw`, `ask` |
| `POST` | `/approvals/{kind}/{id}/approve` · `/reject` · `/withdraw` | `{comment, params}`: the kind decides (a reason is required to reject; `403` for the maker's own; `409` when it is no longer waiting). `params`: `scope` (a pivot function), `force` and `applyRenames` (a BI item). Answers the item as it now stands; audited `approval.<action>` |
| `POST` | `/approvals/{kind}/{id}/questions` | `{text}`: a question on the item (or an answer); answers the thread. The maker is told when someone else asks, and the others who wrote are told when the maker answers: an inbox row of type `notice`, `kind: approval`, `id` the console path, never the text |

An item is `{kind, id, title, maker, at, status, reason, due, mayDecide, mine, mayWithdraw, link, decidedBy, decidedAt, stage}`; `status` is
`pending` while it waits, else the kind's word (`approved`, `rejected`, `withdrawn`, `signed`, ...). Ids with several parts are written with
colons: a pivot function `owner:name@version`. A personal API token decides with the scope of the kind
(`edit`, `design:approve`, `bi:approve`, `pivot:approve`) or `approve`; compute packages and questions are
never a token's.

```
GET  /api/v1/approvals?box=inbox
```

## 14. Alerts: `/api/v1`

The one alert engine ([USER_GUIDE.md › Alerts](USER_GUIDE.md#alerts); [README.md](rupaka/README.md) for numbers
of BI). An alert rule watches one number (or one entity's Rachana-EL rule) and is **evaluated as its owner**: their row rules and masks; a
number masked for them is never judged or put in a message. Errors are `422 DRS-9062` (a rule's expression that does not parse:
`422 DRS-2101`); an alert that does not exist is `404 DRS-1001`. These calls are **never open to a personal API token** (`/alerts/**` and
`/admin/alerts/rules/**` are in `token-never`).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/alerts?stage=open\|all` | the alerts raised for you, newest first (an administrator also gets the platform alerts): `{id, source: alert\|board\|platform, rule, title, severity, stage: raised\|acknowledged\|resolved, message, raisedAt, ackBy, ackAt, assignee, snoozedUntil, resolvedAt, resolvedBy, how: cleared\|by hand, note, link}` |
| `POST` | `/alerts/acknowledge` · `/resolve` · `/snooze` · `/assign` | `{id, note?, for?, to?}`: acknowledge (you own it), resolve by hand (with a note), snooze (`for`: 15m, 1h, 1d, at most 30d; `0` ends it; a breach while snoozed fires when it ends), assign (platform alerts, to a user). Only your own cases; audited `alert.<action>` |
| `GET` | `/alerts/rules` | your rules: the stored rule (below) plus `describe` (the condition in words), `label` (what it watches) and `link` (the console path that opens it) |
| `GET` | `/alerts/rules/{name}` | one |
| `PUT` | `/alerts/rules/{name}` | save (create, or change: an edited rule is armed afresh and keeps its history): `{title?, severity?: info\|warn\|critical, enabled?, source: {type: visual, report, page, visual, measure?, reduce?: first\|last\|sum\|min\|max\|avg\|count, state?} \| {type: dataset, dataset, measure, filters?} \| {type: model, model, query, reduce?} \| {type: field, kind, id, field}, condition: {type: threshold, op: above\|below\|between\|outside, value, high?} \| {type: change, mode: pct\|abs, op: rises\|falls\|moves, value, against: previous-run\|previous-day} \| {type: nodata, by: HH:MM} \| {type: rule} (a field source whose field is a Rachana-EL predicate), trigger: {mode: schedule, schedule} \| {mode: after-load, kind?} \| {mode: live, debounce?}, hysteresis?, cooldown?, delivery?: {inbox, email, bridge, webhooks, sms}}` |
| `DELETE` | `/alerts/rules/{name}` | delete (`204`) |
| `POST` | `/alerts/rules/{name}/check` | look now, as you; answers the rule with its new state and history |
| `POST` | `/alerts/rules/{name}/pause` · `/alerts/rules/{name}/resume` | pause, or resume (armed afresh, and looked at once) |
| `POST` | `/alerts/rules/preview` | the same body as a save: `{status: ok\|masked\|no_data\|error, value, asOf, note, condition, holds?, live}` for **you, now**; saves and sends nothing |
| `GET` | `/alerts/suggestions/{kind}` | rules the installed packs suggest for a kind (`alerts:` in `pack.yaml`) |
| `GET` | `/alerts/stream` | your notifications (server-sent events): `notice`, `switches`, `edit` |
| `GET` | `/admin/alerts` | administrators: `{rules: everyone's, boards: the board tiles that notify (the tile, its colour rule, activeFor, history), platform: the platform alert rules, open and recent}` |
| `POST` | `/admin/alerts/rules/{owner}/{name}/pause` · `/resume` | administrators |
| `DELETE` | `/admin/alerts/rules/{owner}/{name}` | administrators (`204`) |

A stored rule is `{name, owner, title, severity, enabled, source, condition, trigger, hysteresis, cooldown, delivery, createdAt, state, cases, history}`:
`state` maps a user to `{active, firedAt?, lastValue?, lastEval, note?}`; `cases` maps a user to the alert raised for them
`{stage, raisedAt, message, ackBy?, ackAt?, assignee?, snoozedUntil?, resolvedAt?, resolvedBy?, how?, note?}`; a `history` entry is `{at, user, action:
fired\|cleared\|held\|skipped, severity, trigger: saved\|schedule\|load\|live\|by hand\|resumed, value?, asOf?, reference?, delta?, message, id?,
delivered?: {inbox, email, bridge}}` (newest first; `delivered` says `ok`, `queued for 1 bridge`, `skipped: …`, `failed: …` or `off`). A firing is an
inbox row of type `alert` (`kind: alert`, `id` the console path it opens, `title` the one line), read from `GET /me/inbox?type=alert`.
A board tile with `notify` is a rule whose key is `board:<board id>/<page>/<tile>`; its state and history are under `/admin/alerts` (`boards`).

From the console: `/alerts` (the alerts raised for you and your rules), `/alerts/new` (the form: `?source=visual&report=&page=&visual=&state=`,
`?source=dataset&dataset=&measure=`, `?source=field&kind=&id=&field=`), `/alerts/measure/<name>` (edit and history), `/alerts/all`
(administrators) and `POST /alerts/preview` (the form's *Check now*).

*Check now* for the growth card of a report (the shape, values illustrative):

```
POST /api/v1/alerts/rules/preview  {"source":{"type":"visual","report":"file:report:growth-overview","page":"overview","visual":"growth"},"condition":{"type":"threshold","op":"below","value":0},"trigger":{"mode":"after-load"}}
```

and a refusal:

```
PUT /api/v1/alerts/rules/Bad  {"source":{"type":"visual","report":"file:report:growth-overview","visual":"growth"},"condition":{"type":"threshold","op":"over","value":1},"trigger":{"mode":"schedule"}}
```

## 15. Publishing and governance: `/api/v1/bi`

See [README.md](rupaka/README.md), the reference (section 17 the pages). Every answer is as the caller: drafts and saved states are for people who may edit the item (and a bi-steward while it is proposed), the published text for everyone who may read it, and a report is named in a list only if the caller could open it. Writes by a personal token need `bi:write` (restore, impact of a text), `bi:approve` (approve, reject, endorse, bundle import) as in [tokens](#28-personal-api-tokens).

| Method | Path | What it does |
|---|---|---|
| `GET` | `/bi/items/{id}/history` | `{revisions: [{seq, message, author, createdAt, origin, publishedVersion, draft, bytes}], events: [{seq, action, actor, note, revision, at}], canRestore}`, newest first; `origin` is `create`, `save`, `restore`, `publish`, `import`, `rename` or `rollback`; `events` is the review record (`request`, `withdraw`, `approve`, `reject`, `certify`, `uncertify`, `promote`, `unpromote`, `revoke`, `import`, `rename`, `rollback`) |
| `GET` | `/bi/items/{id}/history/{n}` | one saved state with its `body` |
| `POST` | `/bi/items/{id}/history/{n}/restore` | the saved state becomes the draft, as a new saved state; the item as `GET /bi/items/{id}`; `409 DRS-9004` while proposed |
| `GET` | `/bi/items/{id}/diff?from=&to=` | side by side: `{from: {ref, label}, to, identical, added, removed, changed, rows: [{op: same\|added\|removed\|changed, left, right, leftNo, rightNo}]}`; a side is `draft`, `published`, `vN` or `rN` (default `published` against `draft`); `422 DRS-9003` for another |
| `GET` | `/bi/items/{id}/review` | `{request, events, diff, check: {ok, problems}, impact, preview, mayDecide}`; `preview` is `{available, label, columns, rows, rowCount, meta}` or `{available: false, reason}`, answered with the caller's row rules and masks |
| `GET` | `/bi/items/{id}/lineage` | dataset: `{upstream: [{table, kind, packs, connector, source: {connector, plugin, masked, declared: {root\|table\|topic\|path\|...}}, each, mode}], downstream: [{id, title, status, endorsement, uses}], hidden}`; report: `{dataset, uses, upstream}` |
| `GET` | `/bi/items/{id}/impact[?remove=a,b]` | what breaks: `{change: {breaking, removed*, added*, renames: [{kind, from, to}], alters: [{kind, name, what, from, to}]}, breaksPublished, published: [{visible, id, title, uses}], drafts, altered: [...], renames, renamable, refused, canForce, wouldRevokeCertification, hypothetical}`: a removed name that a new one replaces with the same meaning is a rename (`uses` then say `[renamed to ...]`), and `altered` lists the published reports that use a name whose type or meaning changed ([README.md](rupaka/README.md)) |
| `POST` | `/bi/items/{id}/impact` | the same for `{yaml}` not yet saved |
| `GET` | `/bi/items/{id}/dependants` | what depends on an item, for a delete confirmation: `{id, kind, count, dependants: [{id, kind, title, status}]}`. A dataset has the reports that read it and the composed or derived datasets built on it; a report has the boards that show it; other kinds have none. Only items the caller may read are counted and named. Any token that may read the item (no write scope); `403 DRS-9002` / `404 DRS-9001` as everywhere in BI |
| `POST` | `/bi/items/{id}/tests` | `{role?, yaml?}`: runs the expected values (`tests:`) of a report or dataset ([README.md](rupaka/README.md)) as you, or as a role you hold (a `bi-steward` as any); `yaml` is a report draft not yet saved (needs `bi-author`). Answers `{item, kind, role, total, passed, failed, errors, ok, results: [{name, kind, target, expect, actual, status: pass\|fail\|error, message, role}]}`; queries only, stores nothing, audited `bi-tests-run`. Token: on `token-read-posts` (a read: a personal token may call it) |
| `POST` | `/bi/items/{id}/publish` (and `/approvals/bi/{id}/approve` with `params`) | `{note, force, applyRenames}`: `applyRenames` rewrites the reports that use renamed names; `force` publishes over broken reports or over failing tests and needs `bi-admin`; the item plus `warnings` (what broke, which certification was revoked); `409 DRS-9040` without it for a dataset that breaks published reports, `409 DRS-9043` without it when a report's or dataset's expected values fail or cannot run |
| `GET` | `/bi/bundle?items=a,b&workspace=w&dependencies=true` | a bundle (`drishti-bi-bundle`, format 1): items with published versions, sample flags, owner, audience and checksums, plus `skipped`; needs `bi-author` and the contributor role |
| `POST` | `/bi/bundle/import` | `{bundle, dryRun (default true), overwrite, force, workspace, workspaces: {from: to}, owners: {from: to}}`; needs `bi-steward`; `{dryRun, ok, applied, counts, items: [{id, action, workspace, owner, reasons, warnings, blocks}]}`; `422 DRS-9041`, `409 DRS-9042` |
| `GET` | `/bi/imports`, `/bi/imports/{id}` | needs `bi-steward`: the imports whose replaced states are kept (`{id, at, by, source, items, created, replaced, rolledBack}`, newest first); one with its `entries` (`{id, title, kind, created, restoresVersion, changedSince}`). `source` is `bundle` or `pack <name> <version>` |
| `POST` | `/bi/imports/{id}/rollback` | `{force}` (optional; `force` needs `bi-admin`): puts back what the import replaced and removes what it created; `{id, restored, removed, forced}`; `409 DRS-9004` when an item was edited or published since (unless forced) or the import was rolled back already |

Review notices reach the inbox ([the inbox](#31-share-with-a-note-the-directory-and-the-inbox)) as rows of type `bi-review` (to reviewers), `bi-decision` (to the author) and `bi-certification` (to the owner and the certifier); `kind` is `bi`, `id` the item and `title` a one-line summary. Alerts on numbers arrive as rows of type `alert` ([Alerts](#14-alerts-apiv1)). Refusals: `DRS-9040`, `9041`, `9042` and the item codes `DRS-9001` to `9005`.

## 16. AI and MCP: `/api/v1/ai` and `/api/v1/admin/ai`

Off by default (`drishti.ai.enabled`, `drishti.mcp.enabled`); [ADMIN_GUIDE.md › 27.1 Model providers](ADMIN_GUIDE.md#271-model-providers) and [ADMIN_GUIDE.md › 27.2 The MCP client: other servers' tools, behind Drishti's policy](ADMIN_GUIDE.md#272-the-mcp-client-other-servers-tools-behind-drishtis-policy) are the references. While a layer is off every call below answers
`404 DRS-4015`. Every call goes through the AI policy (masking, per-user limits, audit); a model or tool failure is `502 DRS-4016`, a timeout `504 DRS-4016`, a limit `429 DRS-4017`, a refusal by the policy `403 DRS-4018`, an unknown model or server `404 DRS-4019`. A personal token needs the scope `ai:use` (or `ai:admin` for the test call).

| Method | Path | Notes |
|---|---|---|
| `GET` | `/ai/models` | any signed-in user: the models features may name, `[{name, provider, id, kind, capabilities, maxTokens, …}]` |
| `POST` | `/ai/chat` | body `{model?, system?, messages: [{role, content}] or prompt, temperature?, maxTokens?, jsonMode?, timeoutSeconds? (1-120, default 30), feature?}` → the answer with `text`, `model` and `usage`. `feature` is recorded as `api:<feature>` |
| `POST` | `/ai/mcp/{server}/tools/{tool}` | body `{arguments?, feature?}` → the tool's result, if the server and tool are allowed for the caller's roles |
| `GET` | `/admin/ai` | admin: `{enabled, dir, types, defaultModel, providers[{name, type, enabled, baseUrl, keySet, health, retry, models}], fileErrors, mcpEnabled, mcpDir, mcpServers[], mcpFileErrors}` (never a key) |
| `POST` | `/admin/ai/test` | admin; body `{model?, prompt?}`: one real call → `{ok, text, model, usage, millis}`; audited as `ai-test` |
| `GET` | `/admin/mcp/{server}/tools` | admin: the tools an MCP server offers |

```bash
curl -s $B/admin/ai
```

```json
{"enabled":false,"dir":"…/config/ai","types":["openai","anthropic","mock","gemini","cohere","ollama","bedrock","openai_compatible","groq","together","fireworks","deepseek","xai","openrouter","perplexity","huggingface","vllm","lmstudio","mistral","azure_openai"],"defaultModel":"","providers":[],"fileErrors":{},"mcpEnabled":false,"mcpDir":"…/config/mcp","mcpServers":[],"mcpFileErrors":{}}
```

```bash
curl -s -X POST $B/ai/chat -H 'Content-Type: application/json' -d '{"prompt":"hi"}'
```

```json
{"type":"about:blank","title":"ai off","status":404,"detail":"DRS-4015 the AI layer is switched off (drishti.ai.enabled)","instance":"/api/v1/ai/chat","code":"DRS-4015"}
```

## 17. Compute workers (Admin → Python workers)

Administrators only ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#15-compute-workers)); every decision is audited (`compute-approve`, `compute-reject`, `compute-revoke`,
`compute-build`, `compute-cancel`).

| Method and path | What it does |
|---|---|
| `GET /api/v1/admin/compute` | the switch, settings origin and data folder; per pool its workers (busy, idle, starting, on other nodes), queues by class, served, crashed, recycled, failures, latency and readiness; workers busy now; recent requests; environments; approval requests with their items; `functions`: one row per function of the catalogue (`ref`, `owner`, `source`, `version`, `pool`, `state`, `reason`, `pure`, `mergeable`, `result`, `calls`, `failures`, `retries`, `p50`, `p95`, `lastError`, `lastErrorAt`, `lastCallAt`, `switchedOff`) |
| `POST /api/v1/approvals/compute/{id}/approve` · `/reject` | `{comment}` (the reason, required): decided in the one [Approvals](#13-approvals-apiv1approvals) queue; refused (`DRS-9202`) for the person who asked (four eyes); `compute.approval.roles` may narrow who decides |
| `POST /api/v1/admin/compute/requests/{id}/revoke` | `{reason}`: the approval stops covering its items; connectors needing them stop |
| `POST /api/v1/admin/compute/pools/{pool}/build` | builds the pool's approved locked environment (offline, by hash) and answers its id and log; `DRS-9202` when not approved or the build fails |
| `POST /api/v1/admin/compute/pools/{pool}/test` | runs the sample engine on the pool as the caller: the worker that answered and the times |
| `POST /api/v1/admin/compute/functions/clear` | `{ref, reason}`: switches a function that was switched off (three failures in a row) on again; audited as `function-clear`; `DRS-9206` when it is not switched off, `409 DRS-9202` without a reason (as the approval decisions) |
| `POST /api/v1/admin/compute/functions/recheck` | `{pack, reason}`: runs the pack's package check again and registers its functions anew; audited as `function-recheck`; `DRS-9206` when the pack declares no functions, `409 DRS-9202` without a reason |
| `POST /api/v1/admin/compute/running/{id}/cancel` | stops a waiting or running computation on this node (`DRS-9206` when it is not there) |

### 17.1 Reactive connectors

Computed kinds are read through the views like any kind (`GET /api/v1/views/{kind}/{id~param=value}`); these are for the live channel
and for programs ([the reactive type's README](../connectors/types/reactive/README.md#the-http-api)). Requests and sandboxes are the caller's
own: another person's is `DRS-9206`, as if it did not exist.

| Method and path | What it does |
|---|---|
| `POST /api/v1/compute/{connector}/{kind}` | `{id, params, asOf, wait}`: the answer `{state, requestId, connector, id, message, progress, result}`; `state` is `ready`, `computing`, `stale`, `failed` or `refused` (a refusal is an answer in words, not an error) |
| `GET /api/v1/compute/requests/{id}/stream` | the request's events (server-sent): `hello`, `progress`, `state`, `done`, `failed`, `updated`; heartbeat every 15 s |
| `DELETE /api/v1/compute/requests/{id}` | cancels the caller's request; the computation stops when nobody else waits on it |
| `POST /api/v1/compute/events` | administrators: `{id, type, kind, entity, businessDate, watermark, by, paths, payload}` for every reactive connector's triggers (`write-back`, `live`, `data-version`, `schedule`); an id already processed is ignored; `DRS-5001` for a bad event |
| `GET /api/v1/compute/sandboxes`, `POST /api/v1/compute/sandboxes` | the caller's private what-if sandboxes; a new one `{connector, title, items}` |
| `PUT /api/v1/compute/sandboxes/{id}`, `DELETE …/{id}`, `POST …/{id}/copy` | `{items, basedOn}` (a frozen copy, or a sandbox changed since `basedOn`: `DRS-9202`); delete; `{to}` gives a frozen copy |
| `GET /api/v1/admin/compute/reactive` | administrators: each reactive connector's kinds and parameters, engine, availability, cache, coalescing, computations and latency |

Between Drishti\*net members only (forwarded, signed calls; anything else is `403`): `GET /api/v1/compute/peer/load?pool=` (this node's
workers, busy, queued), `POST /api/v1/compute/peer/run` (a fan-out chunk, run here as the viewer the call is made for) and
`POST /api/v1/compute/peer/cancel/{id}`.

## 18. Explain any number

One Explain for every number an engine or the pivot can state (`/api/v1/explain`): the same four parts for any kind, computed by the server as the caller (the entitlements, row rules and masks of the screen the number came
from: a part never names a row or an input the caller may not see, only how many are outside the view). Reads only. An engine adds its own kinds while it runs; see that engine's guide.

| Endpoint | What it answers |
|---|---|
| `GET /api/v1/explain/kinds` | the kinds that can be explained on this server (their engines running): `kind`, `title`, `measures`, `engine`; and `underConstruction`, the Explain work not built yet (registry entries `explain-*`: `id`, `about`, `release`) |
| `GET /api/v1/explain?kind=&measure=&part=&…` | one number; every other parameter is the kind's own (below). `part`: `all` (the default: the drawer and the page), `preview` (the hover card only: the head, cheap), or one part (`formula`, `inputs`, `why`, `workbook`) |
| `POST /api/v1/explain` | the same with a JSON body `{kind, measure, part, …}` (a pivot cell sends its view) |

The answer: the head (`kind`, `measure`, `subject`, `title`, `value`, `text`, `unit`, `asOf`, `stored`, `origin`, `preview`, `facts`),
then the parts asked: `formula` (`lines`, the formula with its values; `rachana`, the number's measure in Rachana when it has one),
`inputs` (`rows` of `{label, value}`; `lineage` of `{source, read, version}`), `why` (`available`; when it is: `from`, `to`, `change`,
`addsUp`, `views`, `view`, `panels` (ViewModel panels of the standard kinds, [VIEWMODEL.md](../architecture/VIEWMODEL.md)) and `answer`,
the engine's own answer; when not: `note` or `underConstruction`), `workbook` (`available`, `links` of `{label, href, api, note}`), `checks`
(`{ok, text}`: `true`, `false`, or `null` for not made), `links`, and `underConstruction` for a check not built. The as-of header (or
`asOf`) is the number's date unless `date` names one. A kind whose engine is off answers `404 DRS-1020`; an unknown kind `404`; a measure
the kind does not explain, a bad date or part `400`.

| Kind | Measures (first: the default) | Its parameters |
|---|---|---|
| `pivot` | `cell` | `POST` only: the pivot's own body (`view`, `value`, `from`, `fromDate`, `to`, `toDate`, `by`, `order`): the cell's move split by `by`'s members in steps that add up |

```bash
curl -s -H "Authorization: Bearer $T" -H 'Content-Type: application/json' "$B/explain" \
  -d '{"kind":"pivot","measure":"cell","part":"preview","view":{"source":"economy","rows":["REGION_NAME"],"values":["sum(GDP_USD_BN)"]},"from":{"REGION_NAME":"Africa"},"to":{"REGION_NAME":"Europe"},"by":"INCOME_NAME"}'
```

## 23. Pivot engine: `/api/v1/pivot`

The pivot engine ([PIVOT.md](rupaka/PIVOT.md), design [ARCHITECTURE.md section 26](../architecture/ARCHITECTURE.md#26-the-pivot-engine)): any table of Export data,
as a pivot. Every figure is computed by the analytics engine (`engine-analytics`); every total is
made from its own members; masks apply before aggregation. Every view run and export is audited, never with its values.

| Call | Does |
|---|---|
| `GET /api/v1/pivot/sources` | `{sources: [{source, title, provider}]}`: what the caller may pivot |
| `GET /api/v1/pivot/catalogue?source=&date=` | the source's `fields` (name, type), `measures` (a provider's own), `functions` (the built-ins), `date`, `dates`, `version`, `masked`, `notes`, `limits` |
| `POST /api/v1/pivot/query` | body: a view (or `{"view": {...}}`, or `{"view": "owner/name"}`); answer: `rows` and `columns` in display order, `cells` keyed `rowKey|colKey`, `measures`, `computed`, `cellCount`, `provenance` |
| `POST /api/v1/pivot/decompose` | `{source, measure, split, path: [{field, value}], date, filters, options, top}`: one split of a decomposition tree: `node`, `children` (each `value` and `component`), `additive`, `sumStandalone`, `diversification`; figures from the pivot engine for that slice |
| `POST /api/v1/pivot/blocks` | the grid's server-side block request (Elements `ServerRef`): `{source, date?, startRow, endRow, sortModel, filterModel, quickFilter, rowGroupCols, groupKeys, valueCols}` → `{rows, rowCount, kind: group\|leaf, level, totals?}`; JSON, or Arrow with `Accept: application/vnd.apache.arrow.stream`; audited `pivot.blocks`. See [23.2](#232-server-rows-for-an-elements-grid-and-chart-level-of-detail) |
| `POST /api/v1/pivot/estimate` | `{rows, bytes, columns, ofColumns, seconds, how, confirm, words}`; nothing read |
| `POST /api/v1/pivot/expand` | `{view, axis: rows, path: [[dim, value], ...], by}`: the view with that node open (only its children computed; the rest from the cache) |
| `POST /api/v1/pivot/compare` | `{view, otherDate}`: `{answer, other, diff}` (per cell: `delta` per measure, or `status` new or gone) |
| `POST /api/v1/pivot/rows` | `{view, coords, offset, limit}`: a cell's member rows, as the caller may see them, always in one fixed order (all columns left to right, nulls last); `marks` says `partial: true` with `cap`, `rowsSeen`, `cut` and `why` in words when the request asked for more rows than one page holds (10,000) |
| `POST /api/v1/pivot/chart` | a view plus `chart: {kind, measure, budget, topN}`: the pivot's series thinned once for every visual kind (lines by LTTB, areas and scatters by lowest and highest of each slice, bars, pies and the rest by top N with one honest `other`), with `marks: {partial, thinned, thinnedIn, thinnedOut, method, rule}` ([PIVOT_SCALE_AND_CUBES.md section 7](rupaka/PIVOT_SCALE_AND_CUBES.md#7-large-answers-thinned-charts-partial-marks-and-a-fixed-order)) |
| `GET /api/v1/pivot/cells/{owner}/{name}/{rest}` | the same cell as a path (`/cells/asha/growth-by-region/@3/S[REGION=Africa]`): what a spreadsheet link or a Sutra reference uses |
| `GET /api/v1/pivot/paths?source=` | an administrator's: the document paths people typed on a source, most used first, each with how it becomes a column read (promote it in the connector's `layout.<kind>.columns`, or add it to a BI dataset as `path:`) |
| `POST /api/v1/pivot/inline` | `{fields: [{name, type}], rows: [[…]], view}`: rows the caller already holds (a chart of a table's shown rows; at most 100,000) aggregated by the engine's built-ins; a bad field or too many rows is DRS-5701 |
| `GET /api/v1/pivot/cells?ref=pivot://owner/name@v/Measure[DIM=V, ...]` | one cell of a saved view by reference: `value`, `found` (false with "not in the view"), `newerVersion` |
| `GET /api/v1/pivot/provenance/{id}?cell=rowKey|colKey` | an answer's provenance, and a cell's |
| `GET /api/v1/pivot/views`, `POST /api/v1/pivot/views`, `GET /api/v1/pivot/views/{owner}/{name}`, `DELETE /api/v1/pivot/views/{name}` | saved views (`{name, view, sharedWith}`; each save a new version) |
| `POST /api/v1/pivot/export` | `{view, what: pivot\|rows\|definition, format: xlsx\|csv\|jsonl\|arrow, shape: cells\|grid, delimiter, bom, coords}`: streamed as a download |
| `POST /api/v1/pivot/query` with `"exact": true` or `false` beside the view | `distinct`, `median` and `percentile` exact on request at any size, or by their sketches (≈) at any size (by default ≈ above `sketches.approximate-above-rows`); a sketched measure carries `kind: sketch`, an id ending in `≈`, `error` (`±1.6% (HyperLogLog, 4,096 registers, one standard error)`) and `exact: false` |
| `POST /api/v1/pivot/query?progressive=true` | server-sent events: `approximate` (from a sample: each cell `approximate: true`, `intervals` per measure, "computing" notes for what a sample cannot state; never for a holistic measure; only when the estimate is over `progressive.after-ms`), then `exact`; `error` with `{error, code}` |
| `GET /api/v1/pivot/rollups` | `{definitions, built: [{id, source, grain, functions, date, version, refreshedAt, lastRefresh, rows, bytes, partitions}], advice: [{source, grain, functions, asked, averageMs, words}]}` |
| `POST /api/v1/pivot/rollups`, `DELETE /api/v1/pivot/rollups/{id}`, `POST /api/v1/pivot/rollups/{id}/refresh?date=` | administrators: define `{id, source, grain, functions, dates: latest\|all, title}` (refreshed at once in the background), remove, refresh now (`{words}`: what the incremental refresh did); audited |
| `POST /api/v1/pivot/query` with `"rollups": false`, `"progressive": false` | the screen's switches as options: no rollup answers (the table is read), no ≈ first answer. Every answer carries `computedAs`: `{asked: {exact: exact\|auto\|approximate, progressive, rollups}, sketches: [{measure, error}], topChosen: [words], routes: [words], sampled, exact, words}` (`words`: `exact`, `≈ from a sketch (D)`, `from rollup region-year`, `rollups off`, ...) |
| `POST /api/v1/pivot/live` | `{view, exact, rollups}`: a live pivot → `{id, node, answer, options, limits, words}` (exact unless `"exact": false`; never sampled); `422 DRS-5721` past a limit; audited `pivot.live.start` |
| `GET /api/v1/pivot/live` | the caller's live pivots: `{live: [{id, source, date, since, options, seq, recomputes, unchanged, streaming}], limits}` |
| `GET /api/v1/pivot/live/{id}/events` | server-sent events on the node named by `node`: `answer` `{id, seq, answer}` first; `patch` `{kind, cells: {rowKey\|colKey: cell}, removed: [keys], changed, seq, causes, provenance, computedAs, ...}`; `reshape` `{answer}`; `status` (nothing moved, and the heartbeat); `error`; `ended` `{why}`; another person's id: `404 DRS-5704` |
| `DELETE /api/v1/pivot/live/{id}` | ends the caller's live pivot (`204`); audited `pivot.live.end` |
| `GET /api/v1/pivot/views/{owner}/{name}/comments?cell=&open=` | a saved view's cell comments, oldest first: `{id, version, open, comments: [{id, cell, cellId, coords, label, measure, text, by, at, version, resolved: {by, at} \| null, older}]}`; `cell` is the coordinates' text (`REGION=Africa`, `*`) or the answer's cell key |
| `POST /api/v1/pivot/views/{owner}/{name}/comments` | `{coords: {DIM: V}, measure, text}`: a comment by anyone who may open the view; `400 DRS-5722` when refused; audited `pivot.comment.add` (never the text) |
| `POST /api/v1/pivot/views/{owner}/{name}/comments/{id}/resolve`, `POST /api/v1/pivot/views/{owner}/{name}/comments/{id}/reopen`, `DELETE /api/v1/pivot/views/{owner}/{name}/comments/{id}` | the author or the view's owner; audited |
| `POST /api/v1/net/pivot/partials` | the cluster's nodes only (signed, on behalf of the person): `{plan, parts}` or a plan with its shard; the node's partial states per cell set and key (`{sets: [[{key, members, states: [base64], scope, notes}]], stats}`) |

The estimate also answers `range` (half to twice its seconds), `nodes`, `rollup` (the rollup that covers the view, or null) and `options`
(`run`, `narrow`, `rollup`, `background`, `cancel`, each with `words` and `seconds`); its seconds come from this node's measured scan rate
once it has one.

```bash
curl -s -H "Authorization: Bearer $T" -H 'Content-Type: application/json' $B/pivot/query \
  -d '{"source":"economy","rows":["REGION_NAME"],"values":[{"measure":"count()"},{"measure":"median(GDP_USD_BN)","as":"Median"}]}'
curl -s -H "Authorization: Bearer $T" -H 'Content-Type: application/json' $B/pivot/export \
  -d '{"view":"asha/growth-by-region","format":"xlsx"}' -o growth-by-region.xlsx
```

Refusals: `DRS-5701` to `DRS-5705`, `DRS-5720` to `DRS-5722` and `DRS-9507` ([the error code table](#error-code-table)). A personal
token reads, queries, starts and streams live pivots with any scope; ending a live pivot needs `pivot:write`, changing comments
`pivot:comment`, rollups `pivot:admin`, approving functions `pivot:approve`; saving and restoring a view are console-only.

### 23.1 Pivot: custom functions, explain and what-if

Custom aggregation functions ([PIVOT.md section 19](rupaka/PIVOT.md#19-custom-functions)), the difference between two cells in steps
that add up (section 20) and what-if overlays (section 21). A view uses a function as a value `fn:owner/name@version(FIELD, ...)`.

| Call | Does |
|---|---|
| `GET /api/v1/pivot/functions` | `{functions: [{id, ref, owner, name, version, language, kind, inputs, status, approvals, withdrawn, harness, versions, mine, label}], languages: {formula, sql, python, java}, requireApproval}`: yours and those approved for you |
| `GET /api/v1/pivot/functions/{owner}/{name}?version=` | one version, its code included |
| `POST /api/v1/pivot/functions/test` | a read (`token-read-posts`): `{name, language: formula\|sql\|python\|java, code, entry, inputs: [name \| {name, type: number\|text}], kind, params, tolerance, stateBytes, sketchError, description, sample: [{...}] \| {columns, rows}, group, parts, projectRows, nodes}` → `{definition, harness: {passed, firstFailure, checks, runs, worst, onePass, nsPerRow, stateBytes}, playground: {steps, onePass, final, same, cost, pivot}}`; nothing saved; audited |
| `POST /api/v1/pivot/functions` | token scope `pivot:write`; the same body: a new version after the harness passes (`DRS-5711` with the first failure otherwise, `DRS-5710` a definition refused, `DRS-5713` a language off, `DRS-5715` an official measure's name); private |
| `POST /api/v1/pivot/functions/{owner}/{ref}/submit` | token scope `pivot:write`; `{ref}` is `name@version` (`wret@1`); `{note}`: the author asks for sharing (`DRS-5712` when the caller is not the author, `DRS-5704` no such version) |
| `POST /api/v1/approvals/function/{owner}:{name}@{version}/approve` | decided in the one [Approvals](#13-approvals-apiv1approvals) queue; token scope `pivot:approve` or `approve`; `{comment, params: {scope: everyone\|group:<name>}}`: an approver who is not the author (a Java plug-in: an administrator, its jar's SHA-256 pinned); `DRS-5712` the author, someone who is not an approver, no reason or a jar changed; `DRS-5711` no passed harness report |
| `POST /api/v1/pivot/functions/{owner}/{ref}/revoke` | token scope `pivot:approve`; `{reason}`: withdrawn by an approver, an administrator or the author; its cells say so (`DRS-5712` anyone else) |
| `POST /api/v1/pivot/whatif` | a read (`token-read-posts`; nothing is written); `DRS-5716` an empty overlay, a field that is not a number: `{view, whatIf: {exclude: {FIELD: [values]}, changes: [{field, scale \| set, where: {FIELD: [values]}}], add: [{FIELD: value}]}}` → `{whatIf, original, diff, overlay, note}` (per cell of `diff`: `delta` per measure, what-if minus original, or `status`) |
| `GET /api/v1/pivot/views/{owner}/{name}/versions`, `GET /api/v1/pivot/views/{owner}/{name}/versions/{n}` | a saved view's versions (newest first), one version (`DRS-5704` a view not shared with the caller or a version that is not there) |
| `GET /api/v1/pivot/views/{owner}/{name}/diff?from=&to=` | the definition's changes between two versions: `{id, from, to, changes: [{key, from, to}], words}` (`DRS-5704` as above) |
| `POST /api/v1/pivot/views/{name}/restore` | never a token (`token-never`: a person's saved view, in the console); `{version}`: the caller's old version saved again as the next version; audited `pivot.view.restore` |

```bash
curl -s -H "Authorization: Bearer $T" -H 'Content-Type: application/json' $B/pivot/functions/test \
  -d '{"name":"wret","language":"formula","code":"sum(r * w) / sum(w)","inputs":["r","w"],"sample":[{"r":0.01,"w":2},{"r":-0.02,"w":1}]}'
curl -s -H "Authorization: Bearer $T" -H 'Content-Type: application/json' $B/explain \
  -d '{"kind":"pivot","measure":"cell","part":"why","view":{"source":"economy","rows":["REGION_NAME"],"values":["sum(GDP_USD_BN)"]},"from":{"REGION_NAME":"Africa"},"to":{"REGION_NAME":"Europe"},"by":"INCOME_NAME"}'
```

Refusals: `DRS-5710` to `DRS-5716` ([the error code table](#error-code-table)).

### 23.2 Server rows for an Elements grid and chart level of detail

The contract Elements' `server` row model (`ServerRowModel`, `serverSideSource(url)`) and its charts meet. The server computes and the
page draws: no figure is added up in the browser. Rights and masks apply before any grouping, sorting, paging or binning, exactly as on
`POST /api/v1/pivot/query`; a masked column is never a group, a value, a filter, a sort or an axis (`403 DRS-5705` / `403`).

**`POST /api/v1/pivot/blocks`** (the pivot engine's `QueryForm` named `blocks`). Request, field for field Elements' `BlockRequest`
with the table named:

| Field | Meaning |
|---|---|
| `source` | the table or cube (required); `date`, `asOf`, `options`, `exact` as on the pivot query |
| `startRow`, `endRow` | the block, `endRow` exclusive; at most 5,000 rows a block |
| `rowGroupCols`, `groupKeys` | the row groups, outermost first (a field, or `field:group` for a date grouping), and the members of the level asked for (its parents' values; `[]` for the top). `groupKeys` shorter than `rowGroupCols` asks a **group level**; as long (or no grouping) asks the **rows** under the path |
| `valueCols` | `[{colId, agg}]`, `agg` one of `sum avg min max count count_distinct median` (default `sum`; the earlier key `aggFunc` is deprecated: read too through Elements 5.x, removed at 6.0) |
| `sortModel` | `[{colId, sort: asc\|desc}]`: blanks last, numbers as numbers, text in natural order |
| `filterModel`, `quickFilter` | Elements' filter model per column: `text` (`contains notContains equals notEquals startsWith endsWith`), `number` and `date` (`equals notEquals lt lte gt gte between`), `set` (`values` kept or `excluded`), `blank`; a quick filter keeps rows holding every word |

Answer: `{kind, level, startRow, rowCount, rows, ...}` with `rowCount` exact for the level after the filters.

* **Group level**: each row is `{[groupCol]: member, __label, childCount, [colId]: figure}` computed by the engine **for that member**
  (a distinct count, a median or a percentile is the engine's own figure, never a sum of the children); `totals` is the level's own figure
  with the filters applied; `exactness`, `notes`, `provenance` and `asOfNotices` as on the pivot query. Filters on a dimension (a set,
  or text, number, date, blank resolved to the members that pass) apply before aggregation; a filter on a value column or `childCount`
  keeps the members whose figure passes; a sort is by the group column, `childCount` or a value column. At most 20,000 members a level
  (`DRS-5702` past it).
* **Leaf rows**: each row is `{column: value}` of the columns the caller may see. With no sort and no filter the page is the engine's
  drill (`offset`, `limit`); with either, a bounded pass over the drill keeps only the first `endRow` rows in the order asked, and
  refuses in words past `drishti.pivot.blocks.max-scan-rows` (default 2,000,000, `DRS-5702`) rather than cut an answer short.
* Not answered here, refused in words (`400 DRS-5701`): `pivotMode`/`pivotCols` (a pivot's column axis is a pivot view) and `treeData`.
* **Arrow**: with `Accept: application/vnd.apache.arrow.stream` the block's `rows` are the record batch and the rest of the answer rides in
  the schema's `drishti.answer` metadata ([Arrow answers](DATA_GUIDE.md)); a block that cannot be written as Arrow is sent as JSON.

**Table steps: `POST /api/v1/rdp/tables/{name}/query` with `frame`** (Data Protocol 6.7; every table's `can` has `frame`; the steps of a Sutra entry at language level 1.8 are sent this way).
Request `{frame: {plan, sources}, limit?}`: `plan` is a plan of the frame contract (plan JSON v1: `scan`, `select`, `filter`, `with_columns`, `group_by`, `join`, `join_asof`, `sort`, `limit`,
`concat`, `pivot`, `unpivot`), `sources` maps the names its `scan` nodes read to tables of this server. Nothing else may be given beside `frame` but `limit` and `params` (`422 rdp.query.invalid`).
Each source is read as the caller: its masks and row rules apply before the plan sees a row, so a person gets the answer over what they may read. Answers `{table, version, columns, values, total}`
(at most `limit`, default and cap 10,000 rows; `total` is the whole answer; NaN and infinities are `null`). Errors: `403 rdp.forbidden` (the plan names a masked column), `422 rdp.query.invalid` (a plan that does not
fit its sources, a column of a type frames do not take, more than 32 nodes), `404 rdp.table.unknown`, `413 rdp.limit.rows` (a source above 2,000,000 rows), `504 rdp.limit.time` (above `queryMs`),
`422 rdp.query.unsupported` (a table without `frame`). The rows of a source reach the plan in the order of the table's key (a plan that needs an order sorts first). One audit line `frame-run` (user, tables, engine, rows, milliseconds; never a value).

**`POST /api/v1/rdp/tables/{name}/detail`** (the live tables' `DetailForm` port; the module that holds the table answers: the lake's
Data view for a stored kind, else the pivot engine). Request `{form, x, y, from, to, buckets, bins, filterModel, quickFilter, date}`:
`x` a number or a date or date-time column (read as epoch milliseconds, `xType: "time"`); `from`/`to` default to the data's range
(two passes over the rows); `buckets` the chart's pixel columns (default 800, at most 5,000); `bins` default 20, at most 1,000.

| `form` | Answer |
|---|---|
| `m4` | `{points: [[x, y], ...], pointCount, buckets, rows, outside, nulls, from, to, xType}`: per pixel column the first, last, lowest and highest point in x order (at most `4 * buckets`), so the line drawn from them is the line drawn from every row |
| `bins` | `{edges: [n+1], counts: [n], bins, rows, outside, nulls, from, to, xType}`: equal-width counts, the last bin closed at `to` |

`rows` counts the rows drawn, `outside` the rows beyond `from`/`to`, `nulls` the rows with no usable number. More than
`drishti.live.detail.max-rows` rows (default 5,000,000) is refused in words, never cut short. Audited `live.detail` (and `data.detail` on
the lake's read), never with values.

## 24. Embedding views in another web application

For `<drishti-view>` ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)): a host application shows live Drishti views in its own pages, and Drishti decides who may see what. Off by default; switch it on with `drishti.embed.enabled` (needs `drishti.security.enabled`; settings in [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiembed--embedded-views-for-other-web-applications)).

**1. Register the host application** (an administrator; audited as `embed-app-created`, `embed-app-changed`, `embed-app-disabled`, `embed-app-secret-rotated`):

| Method and path | What it does |
|---|---|
| `GET /api/v1/admin/embed/apps` and `/{id}` | the registered applications (never a secret) |
| `POST /api/v1/admin/embed/apps` | `{id, name, contact, origins[], kinds[], scopes[], subjectTypes[], subjectAudiences[], jwks, secret, tokenSeconds, callsPerMinute, userCallsPerMinute, enabled}`. `id`: lower-case letters, digits, hyphens. `origins`: exact (`https://portal.example.com`; no path; wildcards only with `drishti.embed.allow-wildcard-origins`). `scopes`: `embed:view`, `embed:about`, `embed:report`. `kinds`: empty = every kind and report the user's roles open; an application may only narrow; a report is `report:<id>` and every report `report:*`. `subjectTypes`: `id_token`, `jwt` (both by default). `jwks`: the host's public keys as JSON text (RSA or P-256/P-384). `secret: false` registers a key-only application. The answer holds the client `secret` **once** |
| `PUT /api/v1/admin/embed/apps/{id}` | change any of those (`null` keeps; `enabled: false` revokes at once) |
| `POST /api/v1/admin/embed/apps/{id}/rotate-secret` | `{graceSeconds}` (default 3600): a new secret, shown once; the old one works for the grace period |
| `DELETE /api/v1/admin/embed/apps/{id}` | forget the application |
| `POST /api/v1/admin/embed/apps/{id}/disable`, `/enable` | stop or resume the application without forgetting it (audited as `embed-app-disabled` / `-enabled`) |
| `GET /api/v1/admin/embed/usage` | `{since, enabled, settings, apps: {id: {tokensIssued, calls, refusals, refusalsByCode, streamsOpen, lastUsedAt}}}`: counters since this server started, and what the registration form offers (`settings.scopes`, limits) |

An application declared in `drishti.embed.apps` has `fromConfig: true` and answers `409` to every change; see [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiembed--embedded-views-for-other-web-applications). The same pages are in the console at **Admin → Embedded views**.

**2. The host's backend buys a token** (RFC 8693; never from a browser: a request with an `Origin` header is refused `403 DRS-8002`):

```
POST /api/v1/embed/token
Content-Type: application/x-www-form-urlencoded
Authorization: Basic base64(crm:<client secret>)           # or client_assertion_type=urn:ietf:params:oauth:client-assertion-type:jwt-bearer&client_assertion=<JWT>

grant_type=urn:ietf:params:oauth:grant-type:token-exchange
&subject_token=<the user's ID token, or a JWT the host signs>
&subject_token_type=urn:ietf:params:oauth:token-type:id_token   (or ...:jwt)
&audience=https://console.example.com                           # one of drishti.embed.audiences; default: the first
&scope=embed:view embed:about                                    # within the application's; default: all of them
```

- **Client authentication:** `client_secret_basic`, or `private_key_jwt`: a JWT signed with a key in the application's `jwks` with `iss` = `sub` = the application id, `aud` = the server's issuer or `…/api/v1/embed/token`, `iat`, `exp` at most 60 s later (`drishti.embed.assertion-max-age`) and a `jti` that is used once.
- **Who the user is** (there is no plain "username" field: a stolen client secret alone makes nobody): the user's **ID token** from the identity provider (verified like a sign-in: signature, issuer, expiry, audience = Drishti's OIDC client id or one of the application's `subjectAudiences`; the user is `usernameClaim` as the sign-in names them), or a **JWT the host signs** with its registered key: `iss` = the application id, `sub` = the Drishti user name, `aud` as above, `iat`, `exp` within 60 s, `jti` once. The user must exist in Drishti and be enabled.
- **Answer:** `{"access_token": "<JWT>", "issued_token_type": "urn:ietf:params:oauth:token-type:access_token", "token_type": "Bearer", "expires_in": 300, "scope": "embed:view embed:about"}`. The token is ES256, signed by the server's own key (`GET /api/v1/embed/jwks`, public), with `iss`, `aud`, `sub` (the user), `azp` (the application), `scope`, `origins`, `iat`, `exp` (at most `drishti.embed.token-max-seconds`), `jti` and `typ: drishti-embed+jwt`. It carries no roles: they are read at every call.
- **Refusals** are in RFC 6749 form `{"error": "invalid_client", "error_description": "...", "code": "DRS-8003"}`: `invalid_client` 401 `DRS-8003` (unknown or disabled application, wrong secret or key), `invalid_grant` 400 `DRS-8001` (the subject token is expired, unsigned by a registered key, used before, not for this server) or `DRS-5010` (no such user, or disabled), `invalid_target` 400 `DRS-8001` (an audience this server makes no tokens for), `invalid_scope` 400, `slow_down` 429 `DRS-8004` (`drishti.embed.limits.tokens-per-minute` per application; `Retry-After`), `access_denied` 403 `DRS-8002` (called from a browser) or `DRS-8003` (embedding is off). Every exchange is in the audit log (`embed-token`, `embed-token-refused`).

**3. Every embed call** (`Authorization: Bearer <embed token>`; the console's `/embed/v2/...` passes it on) is checked, in this order, before anything is read: the signature, `typ`, audience and expiry (`401 DRS-8001`); the host application exists and is enabled (`403 DRS-8003`); the user exists and is enabled (`401 DRS-5010`); the `Origin`, when the request has one, is one of the application's (`403 DRS-8002`); the scopes open the method and path (`403 DRS-5002`): only `GET`s of views, their stream, panel rows and `explain` (`embed:about`), the read-only `POST /api/v1/command`, `GET /api/v1/rdp/links` (the link map of the token's user) and `GET /api/v1/embed/check`, as `drishti.embed.scopes` lists; the kind is one the application may show (`400 DRS-8005`); the rates of the application and of the user (`429 DRS-8004`, `Retry-After`). The caller is then the user **with their roles as they are now and with every field mask applied, whatever the roles say**: a user with `raw` still sees `•••` through an embedded view. A typed command resolved for a host does not enter the user's command history. The access log records each view as the user's, with the detail `embed:<application>`.

**The sign-in window** (`auth: 'popup'`; [INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)): `POST /api/v1/embed/sign-in-window` (the console's service identity only; JSON `{idToken, nonce, origin, refreshed}`) is what the console calls after it ran the single sign-on in the window a host page opened. The server verifies the ID token itself (with the nonce; a renewal, `refreshed: true`, carries none), finds the enabled application that registered `origin` and answers like the exchange (`{access_token, issued_token_type, token_type, expires_in, scope}`, the application's scopes and token life), audited `embed-sign-in-window` with the origin. Refusals are the exchange's: `403 DRS-8002` an origin no application registered (named in `error_description`), `400 DRS-8001` the ID token refused, `401 DRS-5010` an unknown or disabled user, `403 DRS-8003` with `drishti.embed.sign-in-window: false`, `403 DRS-5002` for any caller but the console.

Other endpoints: `GET /api/v1/embed/check` answers `{app, user, jti, scopes, expiresAt, expiresIn}` for a token that passes every check just now (the console re-checks a long-lived stream with it every `embed.recheck_seconds`); `GET /api/v1/embed/apps/origins` (the console's service identity only) lists the origins of the enabled applications, which is the console's CORS allow-list.

**Renewal.** Tokens are short (default 5 minutes) and never refreshed by the browser: when one is about to expire the element asks the host page, whose backend repeats the exchange above for the same user (a fresh `jti`, a later `exp`); the console accepts it on the open stream only when `sub` and `azp` are the same ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)). Disabling the application or the user takes effect at the next call, and on an open stream at the next re-check.

**4. The console's embed API** (`/embed/v2`, served when the console has `embed.enabled`; the element calls it, a host rarely does; section 5 below). Every call carries `Authorization: Bearer <embed token>`; CORS answers only the registered origins. The console verifies the token's signature (the server's key from `/api/v1/embed/jwks`, cached, re-read when a key id is new), expiry, audience and origin, then passes it to the server. A stream outlives its token: at expiry the console sends `event: token`, the element posts a fresh token to `/embed/v2/channel/{cid}/token` (the same user and application, a later expiry) and the stream carries on; with none within `embed.token_grace_seconds` it ends with `gone` `DRS-8001`. Problems are `{"code", "detail"}` (`DRS-8001` to `DRS-8006`; `429` carries `Retry-After`). Responses are gzip or Brotli compressed when accepted. With `embed.lifecycle` set (one entry for the major, `"2"`) every answer carries `Deprecation` and `Sunset`, and from the sunset day its calls are `410 DRS-8006`. Console settings: [CONFIGURATION.md](../admin/CONFIGURATION.md#console-embed--the-consoles-side-of-embedded-views).

**5. The embed API** (`/embed/v2`; served when the console has `embed.enabled`; Elements 2.x
and the client-side renderer call it, [INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)).
The payload is JSON: the ViewModel and its parts.

| Path | Answer |
|---|---|
| `GET /embed/v2/views/{kind}/{id}` (`?ctl.<id>=`, `?asOf=`) | the ViewModel itself, masked for the token's user, with `"contract": "1.0"`; `Drishti-Subscribe: vm:{kind}/{id}` when it is live |
| `GET /embed/v2/views/{kind}/{id}/panels?panels=a,b&ctl.<id>=` | `{panels: [{id, kind, title, panel}], stripCells, controls}`: what a control asks for |
| `GET /embed/v2/views/{kind}/{id}/about` (scope `embed:about`) | `{explain, index}` (About this page as JSON), or `{error: {code, detail}}` |
| `GET /embed/v2/links` | the server's published link map (Data Protocol 4.1: `{links: 1, version, base, signIn, kinds: {kind: {address, title}}}`, the content of `/api/v1/rdp/links`) for the token's user: only the kinds that user may open; `ETag`, `Cache-Control: private, max-age=300`, `304` for `If-None-Match`; `404` when the server publishes none. The renderer turns an entity link into an address through it |
| `GET /embed/v2/resolve?text=` | a typed command or id to `{ref, mnemonic, title}`, read-only |
| `GET /embed/v2/channel?s=vm:{kind}/{id}`, `POST /embed/v2/channel/{cid}`, `POST /embed/v2/channel/{cid}/token` | the live channel (server-sent events: `channel`, `view`, `frame`, `gone`, `end`, `token`); a `vm:` key's panel patches are panels (JSON), with no HTML |
| `GET /embed/v2/render/{version}/{file}` | the renderer's files (`drishti-render.js`, `drishti-elements.js`, `m/*.js`, `drishti-render.css`, `drishti-render.d.ts`, `integrity.json`): immutable; one version is served (see the renderer's `VERSION`), a partial one answers `302` to it; one this console does not serve (0.1.0 to 1.1.0) is `410 DRS-8006` |
| `GET /embed/v2/elements/{2, 2.4, 2.4.0}/drishti-elements.js` | `302` to the renderer version that carries that Elements version; another version is `410 DRS-8006` (pin the one served, or the alias `2`) |
| `GET /embed/v2/sign-in/check` | the sign-in window (`auth: 'popup'`, no token): may the calling page (its `Origin`) sign in here? `{allowed, origin, product, signIn, code?, detail?}` (`DRS-8002` naming an unregistered origin, `DRS-8003` when the window is off); readable by any origin (`Access-Control-Allow-Origin: *`, no data, no credentials) |
| `GET /embed/v2/sign-in?origin=&state=&mode=popup\|tab\|redirect[&return=]` | the window itself: to the provider (`auth.oidc`, PKCE) for a registered `origin` only; `return` (same-tab mode) must be on that origin |
| `GET /embed/v2/sign-in/callback` | the provider comes back; the page gets `{type: 'drishti:sign-in', state, access_token, expires_in, user, refresh}` by `postMessage` to its exact origin (or `drishti:sign-in-failed` with `code` and `detail`); same-tab mode returns to `return#drishti-sign-in=<code>&drishti-server=<console>` |
| `POST /embed/v2/sign-in/refresh` (`{refresh}`) | a new token while the provider's SSO session lasts (`{access_token, expires_in, user, refresh}`); `401 DRS-8001` once it has ended, from another origin, or after `embed.sign_in.max_hours` |
| `POST /embed/v2/sign-in/redeem` (`{code}`) | the same-tab flow's one-time code, for its origin, within two minutes: the same answer as the callback's message |
| `GET /embed/v2/js/{name}.js`, `/embed/v2/vendor/...`, `/embed/v2/css/table-chart.css` | what the renderer loads from beside itself (the console's behaviour scripts, ECharts, the map shapes, the icon font), allow-listed; anything else `404 DRS-9404` |

Every answer carries `Drishti-Embed-Api: 2.0`; `embed.lifecycle."2"` announces this major's end.

```bash
curl -s -H "Authorization: Bearer $EMBED_TOKEN" -H "Origin: https://portal.example.com" $CONSOLE/embed/v2/views/economy/ECON-CAN \
  | jq -c '{contract, ref}'
```

```json
{"contract":"1.0","ref":{"kind":"economy","id":"ECON-CAN"}}
```

The console's own pages read the same JSON on the console's origin: `GET /v/{kind}/{id}/about?format=json` (`{explain, index}`), and
`/v/{kind}/{id}/panels`, `/events` and `/children` answer each panel's JSON (`panel`) beside its HTML, and `/panels` the strip's cells
(`stripCells`), for an embed whose renderer draws them (the console's own pages are the server's HTML).

**What a view says about masks.** `provenance.masked` (a number) and `provenance.maskedPanels` (panel ids) in every ViewModel and live `provenance` patch count the values the caller's masks replaced; both are `0` and `[]` when nothing is masked for the caller.

## 25. Statements: `/api/v1/bi/reports/statement`

A report's statement pages (`layout: statement`, [README.md](rupaka/README.md)) made for the caller, with their masks and row rules. A subscription or an export
(`POST /export/pdf` or `/export/xlsx` naming a statement page) makes the same for each recipient or the caller. Errors: `422 DRS-9038` (the statement), `DRS-9034` (a report
with errors), `403 DRS-9002` for draft YAML without `bi-author`.

| Method | Path | What it does |
|---|---|---|
| `POST` | `/bi/reports/statement/preview` | body `{report: <id>` or `yaml: <draft report>, page?, state?, date?}`: `{title, period, paper: {size, orientation, margins}, width, height, pageCount, pages: [{number, ops: [...]}], tokens, rows, cut, hint}` (`cut`: each table stopped at `max-rows` and each figure that could not be drawn whole, in words; `hint`: *No data is held for …*, the dates read and the nearest dates with data, when no band has data, else null). `state` is the view state (`params`, `slicers`, `dates`); `date` the statement's date, from which its `period` is worked out. Each op is `{t: text, x, y, size, bold, rgb, text, role}` (`role`: `header`, `footer`, `title`, `head`, `group`, `cell`, `text`, `label`, `value`, `exact`, `note`), `{t: rule, x1, y1, x2, y2, w, rgb}` or `{t: fill, x, y, w, h, rgb}`, in points from the page's lower left corner: what the PDF draws |
| `POST` | `/bi/reports/statement/file` | the same body and `format`: `pdf` (default) or `xlsx`; the file with `Content-Disposition: attachment` (*Monthly statement October 2026 wes.pdf*), `X-Statement-Pages` one `X-Statement-Cut` per line of the preview's `cut`, and `X-Statement-Hint` when no data is held (the preview's `hint`); both URL-encoded UTF-8 |

A model query (`/bi/mq`, `mq: 2`) may name a field parameter of measures among `select.measures` (`param.metric`), and `param.<name>` in `sort`, as in `select.fields`.

## 26. Drishti Jobs, the live lookup's offer and job-action runs

| Method | Path | What it does |
|---|---|---|
| `GET` | `/admin/jobs` | admin. Every job of this node by module then id, with `health` and `doctor`; `?module=<id>` gives one module's jobs (the command line's filter) |
| `GET` | `/admin/jobs/{module}/{name}` | admin. One job and its runs in flight on this node; `404` for an unknown job |
| `POST` | `/lookup/{kind}/{id}` | one id to the outside source the notice names (`data:lookup` and the kind open to the caller): `{kind, id, status, fetched, ...}`; `404` when live lookup is off for the kind. Only this call fetches; a read never does |
| `GET` | `/lookup/offer?id=&kind=` | what the caller is offered for one id (the console's Look up live and LOOKUP draw it): `{id, lookup, offered, why, notice, connector}`; without `kind`, the kind whose ids start `<KIND>-`; fetches nothing |
| `GET` | `/genui/runs/{id}` | one run of a job action the caller sees; `404 ACT-404` for a run the caller does not see, as for an unknown one |

## 27. The console's own JSON routes

Everything above is the **server's** API, on port 18480. The **console** (port 17480) has a second set of JSON routes that its pages call with `fetch`;
they are not a public API and have no stability promise, but a script that must act exactly as a browser does can use them. What they have in common:

- They are same-origin and ride the console's session cookie (`drishti_session`). A `POST`, `PUT`, `PATCH` or `DELETE` must come from a page of the console
  (its `Origin` or `Referer` names the console or an entry of `auth.allowed_origins`; a request with neither header, such as `curl`, passes) and a body must be
  sent as `application/json`; otherwise `403 DRS-5002`.
- Each one asks the server for the same thing a script would, as the signed-in user (the console adds that user's identity to the call), so the user's roles,
  packs, masks and business date apply as for the server's own endpoints. A server refusal comes back with its status and `DRS-` code; a console that cannot
  reach the server answers `503 DRS-5003`.

| Routes | What they do | Server calls behind them |
|---|---|---|
| `GET /api/search?in=command\|help\|all&q=...`, `POST /api/resolve`, `GET /api/history`, `PUT /api/aliases` | the one search (below); run a command, recent commands, aliases | `/command/suggest` (entities and commands), the BI catalogue and `/designs` (what you can build), `/command`, `/command/history`, `/command/aliases` |
| `GET /api/view/{kind}/{id}`, `GET /api/raw/{kind}/{id}`, `GET /api/series/{kind}/{id}` | a view, the raw document, a field over time | `/views/{kind}/{id}`, `/entities/{kind}/{id}/raw`, `/history/{kind}/{id}/series` |
| `GET /api/stream/{kind}/{id}`, `GET /api/channel`, `GET /api/channel/who`, `POST /api/channel/{cid}` | live updates: one stream per browser (the channel) to which views subscribe | `/views/{kind}/{id}/stream`, `/alerts/stream`, `/me/monitors/{name}/stream` |
| `GET /api/monitor-stream/{name}`, `GET /api/alerts/stream` | a monitor's and the user's notification stream | `/me/monitors/{name}/stream`, `/alerts/stream` |
| `POST /api/events-ticket` | the signed-in person's token for Drishti Events (`{token, expiresAt}`, never cached): the kept single sign-on ID token while valid, else a ticket; 404 while the console has not joined (ADMIN_GUIDE.md section 30) | `/events/ticket` |
| `PATCH /api/settings`, `POST /api/packs`, `POST /api/tokens`, `DELETE /api/tokens/{id}` | the user's settings, active packs and personal API tokens | `/me/settings`, `/me/packs`, `/me/tokens` |
| `GET` and `POST /api/notes/{kind}/{id}`, `PUT` and `DELETE /api/notes/{noteId}` | notes (deprecated) | `/notes/...` |
| `PUT` and `DELETE /api/layout/{sutra}/{kind}`, `GET` and `POST .../promotion` | personal layouts and promoting one to a Sutra | `/me/layouts/...` |
| `GET /api/pivot/sources`, `GET /api/pivot/catalogue`, `POST /api/pivot/{query, estimate, expand, compare, rows, views, promote}`, `POST /api/pivot/export`, `GET /api/pivot/provenance/{id}`, `GET /api/pivot/cells`, `GET`, `DELETE /api/pivot/views/...` | the pivot screen | `/pivot/...` |
| `GET /api/calc/snippets`, `PUT` and `DELETE /api/calc/snippets/{name}`, `GET /api/calc/search`, `GET /api/calc/columns/{kind}` | Calc | `/me/calc-snippets`, `/search`, `/search/columns/{kind}` |
| `GET /api/collab`, `GET /api/directory`, `POST /api/share`, `POST /api/share/preview-picture`, `GET /api/share/{id}/picture`, `POST /api/share/{id}/replies`, `GET /api/inbox/count`, `POST /api/inbox/read` | share with a note, the directory, the inbox | `/collab`, `/directory`, `/shares...`, `/me/inbox...` |
| `GET` and `POST /api/threads/{kind}/{id}`, `GET /api/thread-counts/{kind}/{id}`, `POST /api/thread/{tid}/comments`, `/state`, `PUT` and `DELETE /api/thread/{tid}/follow`, `PATCH /api/comment/{cid}`, `POST .../retract`, `/hide`, `/unhide`, `GET .../revisions` | comment threads | `/threads/...`, `/comments/...`, `/admin/collab/comments/{cid}/hide` |
| `GET /bi/python/status`, `POST /bi/python/run`, `POST /bi/python/check` | Python in BI, run on the server's compute pool: its state, a python visual, checking a Python item | `/bi/python/runtime`, `/bi/python/visual`, `/bi/python/check` |
| `/admin/api/...`, `/admin/connectors/api/...`, `/admin/collab/api/...`, `/admin/embedding/api/...` | the Admin pages' actions: users, roles, packs (load, unload, deploy, roll back, registry, sample mode), loads configuration, token revoke, cache purge, retry now, connectors, collaboration compliance, embedded applications | the matching `/admin/...` endpoints; administrators only |
| `/build/pack/api/...` | New pack from schemas (plan, jobs, drafts, preview, bundle) | none: the console builds the pack and hands it to the Build workbench or Deploy |
| `POST /m/api/{name}`, `/m/api/{name}/delete`, `POST /alerts/api/{name}`, `/alerts/api/{name}/delete`, `POST /w/api/{name}`, `/w/api/{name}/share`, `/w/api/{name}/delete` | save and delete monitors, rules on one entity and workspaces | `/me/monitors/...`, `/alerts/rules/...`, `/me/workspaces/...` |
| `POST /alerts/raised/{acknowledge\|snooze\|resolve\|assign}` | act on an alert raised (a form on the Alerts page) | `/alerts/{action}` |
| `GET /approvals/api/list`, `/approvals/api/count`, `/approvals/api/item/{kind}/{id}`, `POST /approvals/api/item/{kind}/{id}/{approve\|reject\|withdraw\|questions}`, `GET /approvals/api/view/sutra/{id}` | the Approvals queue (the last: a Sutra proposal's diff with its moved panels and its evidence, as HTML) | `/approvals/...` |

**The one search, `GET /api/search`.** The command line's type-ahead (`in=command`), Help's search box (`in=help`) and the global search
(`in=all`, `Alt+K`) ask this one route. It answers `{query, where, groups: [{group, label, items}], items, failed, ms}`: `groups` are the kinds
that found something (`entity`, `command`, `screen`, `help`, `build`), the best group first and each best first; `items` is the same results in
that order, each with `group`, `title`, `subtitle` and, where it opens something, `href` (an entity also carries `mnemonic`, `kind`,
`id` and `complete`; `in=all` and `in=help` rank by `score`). Only what the signed-in person may see is returned: the server's entitlements for entities, the menus' rules for screens,
Help's own rule for its pages, the BI catalogue for reports and boards, and the edition, lens and engine switches throughout. A source that fails
is named in `failed` and the others still answer; any other `in` is `400`. `in=command` keeps the server's own order (its ranking).

```bash
curl -s -b "drishti_session=$SID" 'http://localhost:17480/api/search?in=all&q=northbridge' | jq '.groups[] | {group, n: (.items | length)}'
```

The type-ahead's entities come from `GET /api/search?in=command&q=...` (read `items`), which asks the server's own
`GET /api/v1/command/suggest`.

The BI, Build, Studio, Forms, Reports and Export pages have JSON routes of their own beside their pages (under `/bi/`, `/build/`, `/studio/`, `/forms/`, `/reports/` and `/export/`);
they follow the same rules and each maps to one endpoint of the BI, Designs, Sutra or search sections above.

## 28. Personal API tokens

A person makes tokens on **My account → API tokens** for scripts, notebooks and spreadsheets
([Clients](INTEGRATION_GUIDE.md#33-clients-scripts-notebooks-and-excel)). Send one as `Authorization: Bearer drk_<id>_<secret>`. It acts as its owner (their roles
and packs at the time of each call), only while the owner is enabled. A token made without scopes (`read`) only reads: any
other method answers `403 DRS-5002 API tokens only read`, except the `POST`s that only read (pivot of a search, `/command`, BI queries, exports and subscription previews: the
allow-list `drishti.security.token-read-posts`). An unknown, wrong, revoked or expired token answers `401`.

**Write scopes.** A token may also be made with scopes (`drishti.security.token-scopes`); each opens a set of `METHOD path`
patterns, and the server decides in one filter (`TokenScopes`):

| Scope | Opens | The user must also hold |
|---|---|---|
| `read` | `GET`, `HEAD` and the read-only `POST`s (the default; what tokens always had) | - |
| `design:write` | `POST/PUT/PATCH/DELETE /builder/**` (Designs, shape, suggest, edit, check, propose, share, bind, import), `POST /studio/**`, `POST /sutras`, `POST /approvals/sutra/{id}/withdraw` | `author` |
| `design:approve` | `POST /approvals/sutra/{id}/approve` and `/reject` | `approve` or admin (not your own proposal, four-eyes) |
| `loads:write` | `POST /packs/{pack}/loads` (announce that a batch landed or failed; the data inbox's Upload endpoints, an administrator; [DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)) | the roles that open the kind (an administrator needs no more) |
| `bi:write` | Business intelligence: `POST /bi/datasets/{id}/refresh`, `POST /bi/workspaces`, `POST /bi/workspaces/{id}/items`, `POST /bi/items/{id}/open`, `/move`, `/propose`, `/withdraw`, `/publish`, `/versions/{n}/restore`, `/history/{seq}/restore`, `/impact`, `PUT /bi/items/{id}` and `/favourite`, `DELETE /bi/items/{id}` | the BI power and workspace role each call needs (`bi-author`, contributor or member) |
| `bi:approve` | `POST /approvals/bi/{id}/approve` and `/reject`, `POST /bi/items/{id}/endorse`, `POST /bi/bundle/import` and `POST /bi/imports/{id}/rollback` | `approve` and workspace member for approving (never your own proposal, four-eyes); promote: owner or member; certify: `bi-steward` |
| `bi:admin` | `PUT` and `DELETE /bi/workspaces/{id}`, `PUT` and `DELETE /bi/workspaces/{id}/members/{user}`, `PUT /bi/settings` | workspace admin, or `bi-admin` |
| `packs:admin` | `POST /admin/packs/{name}/load` and `/unload`, `PUT /admin/packs/{name}`, `POST /admin/registry/**` (install and roll back), `POST /admin/connectors/**`, deploy an archive (`POST /admin/packs/deploy`, `POST` and `DELETE /admin/packs/deploy/{id}`), `POST /admin/packs/{name}/rollback`, **Load data** (`POST /admin/packs/{name}/data`), the create-connectors step of a deploy (`POST /admin/packs/deploy/{id}/connectors`), and every write under `/admin/connectors` (`PUT`, `DELETE`, `.../enabled`, `.../reset`, `.../test`, `.../restore/{id}`), and **Retry now** (`POST /admin/retry/{area}`) | `admin` |
| `ai:use` | `POST /ai/chat`, `POST /ai/mcp/{server}/tools/{tool}` ([AI](#16-ai-and-mcp-apiv1ai-and-apiv1adminai)) and the BI hooks `POST /bi/ai/draft`, `/bi/ai/ask`, `/bi/ai/explain`, `/bi/ai/suggest`, `/bi/ai/explain-checks`, `/bi/ai/dataset-helper` ([BI with AI](#34-bi-with-ai-apiv1biai)) | any signed-in user, under the AI policy (and the BI power each hook needs) |
| `ai:admin` | `POST /admin/ai/test` | `admin` |
| `pivot:write` | `DELETE /pivot/live/{id}`, `POST /pivot/functions` and `POST /pivot/functions/{owner}/{ref}/submit` ([custom functions](#231-pivot-custom-functions-explain-and-what-if)) | the author to save and submit; any user of the pivot engine to end their live pivot |
| `pivot:comment` | `POST /pivot/views/{owner}/{name}/comments`, `POST /pivot/views/{owner}/{name}/comments/{id}/resolve` and `/reopen`, `DELETE /pivot/views/{owner}/{name}/comments/{id}` | anyone who may open the view; the author or the view's owner to resolve, reopen and delete |
| `pivot:approve` | `POST /approvals/function/{id}/approve` and `/reject`, `POST /pivot/functions/{owner}/{ref}/revoke` | an approver who is not the author (`pivot-approver` or admin) |
| `pivot:admin` | `POST /pivot/rollups`, `DELETE /pivot/rollups/{id}`, `POST /pivot/rollups/{id}/refresh` | `admin` |
| `node:drain` | `POST /admin/node/drain` (the drain before a stop, [node readiness and drain](#225-administration-node-readiness-and-the-drain-before-a-stop)); give the stop hooks' token this scope alone | `admin` |
| `jobs:admin` | Drishti Jobs: `POST /admin/jobs/{module}/{name}/run`, `/pause`, `/resume` and `/skip-next`, `POST /admin/jobs/runs/{runId}/cancel` | `admin` |
| `lookup:use` | The live lookup: `POST /lookup/{kind}/{id}` (one id to the outside source the notice names) | `data:lookup` and the kind open to you |
| `edit` | Write-back ([changes](#213-write-back-changes)): `POST /changes`, `POST /approvals/change/{id}/approve`, `/reject` and `/withdraw`. No token has it unless chosen; another write scope never implies it; Admin → Edits' switches are never open to a token | the `edit` power (and, to approve, an approver role, never your own change), the field's roles; editing must be on |

There is no `admin` scope and no `data:admin`: data is loaded by your ETL, or staged by
`drishti.py data` (`loads:write` only *announces* that a batch landed), and users, roles, tokens, sign-in, caches, installing and uninstalling artifacts (`/admin/artifacts`), the audit log, shares, comments, notes, your console workspaces (`/me/workspaces`; BI workspaces are opened by `bi:write` and
`bi:admin` above) and every `/me/**` write are **never** open to a token (`drishti.security.token-never`). A write that no scope opens answers
`403 DRS-5002 this token lacks the scope design:write` (or `API tokens only read`); one that is never open, `API tokens may not
call this endpoint`. The effective right is the scope **and** the user's roles at the time of the call, so a token never exceeds
its user; a disabled or deleted user's token answers `401`. A token with a write scope must expire (`token-write-max-days`,
90 by default). Tokens are bearer credentials, so CSRF does not apply to them. Every write is audited as `token-write`
(`token <id> POST /path -> 201`, the id and never the secret) and every refusal as `token-denied`.

| Method | Path | Does |
|---|---|---|
| `GET` | `/me/tokens` | your tokens: id, name, created, expires, last used, revoked, active (never the secret) |
| `GET` | `/me/tokens/scopes` | the write scopes on offer, in words, and `writeMaxDays` |
| `GET` | `/me/token` | **the token this call used**: `{id, user, scopes, expiresAt}` (`expiresAt` null for a read token with no expiry); `404` when the call was made with a session, not a `drk_` token. `drishti.py doctor` uses it to show the exact scopes in force |
| `POST` | `/me/tokens` `{name, days, scopes}` | makes one; `201` with `{token, secret}`: the secret appears only here. `days` 1–366 or null; `scopes` blank or `["read"]` for read-only, else names from `/me/tokens/scopes`, which require `days` ≤ `writeMaxDays`; at most 20 active per person; `403 DRS-5002` for a disabled account (a token cannot make tokens) |
| `DELETE` | `/me/tokens/{id}` | revokes yours |
| `GET` | `/admin/tokens` | (admin) everyone's |
| `DELETE` | `/admin/tokens/{id}` | (admin) revokes anyone's |

## 29. A field over time

`GET /api/v1/history/{kind}/{id}/series?path=$.GROWTH&days=30[&to=2026-09-30]`: the field (any Rachana-EL expression
over the document) on each of the last `days` business days (2–260) up to `to` (default: the request's business
date), oldest first: `{ref, path, label, dated, points: [{date, value, dataDate, source}]}`. `dataDate` earlier than
`date` means the source carried an older day; `dated: false` means no dated source holds the entity (one value).
A path that is not an expression answers `400 DRS-5001`.

| Method | Path | Does |
|---|---|---|
| `GET` | `/history/{kind}/{id}/series?path=&days=&to=` | one field over the last `days` business days, oldest first |

## 30. How fresh a view is

Every view's `provenance` has `updatedAt` (when its source last received new data, or null when the source cannot
tell), `staleAfter` (the source's `stale-after` as an ISO-8601 duration, or null) and `stale` (true when nothing new
arrived within `staleAfter`; always false on a picked business date). Admin health carries the same per connector as
`lastUpdate`, `staleAfter` and `stale`.

## 31. Share with a note, the directory and the inbox

Design: [ARCHITECTURE.md](../architecture/ARCHITECTURE.md). What travels is the sender's words and a pinned link, never data;
what a person receives is computed for that person, when they look, from what they may see now. Everything below needs the
`collaborate` power (every role has it unless an administrator took it away) and `drishti.collab.enabled` (otherwise
`403 DRS-7004`). Personal API tokens read only: they cannot send.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/collab` | what the console needs to draw the dialog: `{enabled, store, email, maxText, maxRecipients, undeliverable, onMaskedCopy, postToThread, minQuery, collaborate, compliance}`. Answers even when collaboration is off (`enabled: false`) |
| `GET` | `/directory?q=ra&limit=10&kind=economy` | the people picker: `[{type: "user", name, displayName, desk, email: true}, {type: "role", name, size}]`. `q` needs `directory.min-query` characters (`400` otherwise). Only enabled users; with `directory.scope: shared-packs` (default) only users who share at least one assigned pack with you, and roles by the number of those people they hold (`admin` and `service` are never offered). `email` says whether an address exists, never the address. With `kind` and `share.undeliverable: tell`, each user also has `reach: true/false`: may they open that kind. Limited to `limits.directory-per-minute` |
| `POST` | `/shares` | sends a share. Body `{"kind": "economy", "id": "ECON-CAN", "panel": "growthPath", "gateKind": "economy", "generation": 1674, "note": "…", "to": {"users": ["ravi"], "roles": ["analyst"]}, "channels": {"inApp": true, "email": false}, "live": false, "postToThread": false, "picture": false, "view": "ctl.legs=2&f.cashflows.Rate=gt%3A1m"}` (`view` is the sender's view state as query text: the `ctl.*` control values and the `f.<panel>.<column>` column filters, nothing else is kept, at most `share.max-view-state` characters or `400 DRS-5001`; the recipient opens the view with them and the picture shows them; `GET /shares/{id}` answers it as `view`, absent for a share sent without; `picture: true` adds a watermarked PNG, see below; `postToThread` left out: the server's `share.post-to-thread` default applies); the as-of headers (or `asOf`/`knownAt`) say which date the page showed. `201 {id, link, pin, delivered, skipped: [{name, reason}], warnings: []}`. See below |
| `POST` | `/shares/preview-picture` | the body of `POST /shares`; answers the PNG that share would carry for the recipients it would reach (nothing is sent or stored). `403 DRS-7015` when pictures are off for the kind or no recipient may open it; `503 DRS-7016` when it cannot be drawn |
| `GET` | `/shares/{id}/picture` | the share's watermarked PNG, for its sender, a recipient it reached or `compliance`, `Cache-Control: no-store`; `404 DRS-7001` for anyone else and for a share without a picture. `GET /collab?kind=` answers `snapshots: true` when a picture may be offered for that kind |
| `GET` | `/shares/{id}` | opens a share, for its sender, a recipient it reached, or a role with `compliance`; anyone else `404 DRS-7001` (the same as no such share). See below |
| `POST` | `/shares/{id}/replies` | a reply from the sender or a recipient it reached: `{"note": "…"}`; `201` with the comment. The other party is told (inbox `reply`). Anyone else, `404 DRS-7001`; you must still be able to open the shared view. Same text rules as a comment; replies are private to the share's parties (they appear in `GET /shares/{id}` as `replies`, never in the entity's discussion) |
| `GET` | `/me/shares?box=received\|sent&limit=50&before=` | your shares, newest first: `[{id, createdAt, sender, senderName, kind, entityId, panel, pin, excerpt, access, recipients}]` (`recipients` for the sent box; `entityId`, `pin` and `excerpt` are left out when you may no longer open the kind) |
| `GET` | `/me/inbox?type=&unread=false&limit=50&before=` | your notices, newest first, rendered now for your rights: `[{seq, at, type, actor, actorName, kind, id, panel, shareId, threadId, commentId, read, access, title, excerpt}]`. When you can no longer open the kind, `access` is `false`, `id`, `panel` and `excerpt` are `null` and `title` reads `(no access) Ann shared an economy view` |
| `GET` | `/me/inbox/count` | `{unread}`, for the bell at page load |
| `POST` | `/me/inbox/read` | `{"seqs": [12, 13]}` or `{"upTo": 40}`; answers `{changed, unread}` |
| `GET` | `/alerts/stream` | the one live stream (SSE): it carries `notice`, one inbox row as `GET /me/inbox` renders it, the moment it is written (from another server within `inbox.poll`) |

**Sending.** The sender must open the kind (and a shared panel's `gateKind`: `403 DRS-5002` otherwise). `to.users` must be in your
directory scope and `to.roles` mentionable (`DRS-7002` otherwise: an unknown user and one outside your packs look the same); at
most `share.max-recipients` names and `share.max-expanded` people once roles are expanded. Each person is checked at delivery:
their roles open the kind **and** the kind's pack is assigned to them (a pack they switched off still delivers, and the page offers
to switch it on). `delivered` counts those notified; `skipped` says who was not and why (`may not open economy views`,
`does not have the pack for economy views`), by name only for people in your directory scope (others are one line per role: `some
members may not open economy views`); under `undeliverable: silent` it is empty. The note is plain text, 1 to `share.max-text`
characters, and refused (`422 DRS-7011`) when it matches `text.deny-patterns`, or contains the value of a masked field and
`text.on-masked-copy` is `reject` (for an author who holds `raw`: an author without it gets the same answer whether the text copies a hidden value or not, and reads their own text as written); otherwise the value's positions are recorded and every reader without `raw` sees `•••` there,
and the sender gets a `warnings` entry. The **pin** `{businessDate, live, knownAt, generation, source}` is the page's: the date from
the as-of headers, the generation you send (at most what the server holds now, else `422 DRS-7011`; `live: true` sends a live
link). The share, its recipients, the inbox rows and the access-log `share` row are written in one transaction. More than
`limits.shares-per-minute` or `limits.shares-per-day` is `429 DRS-7003` with `Retry-After`. Asking for `channels.email` while email
is off is `503 DRS-7012`.

**Opening.** For a recipient who may open the shared view, `GET /shares/{id}` answers `{id, access: true, role, sender, senderName,
createdAt, kind, entityId, panel, pin, note}` (the note rendered for them: masked spans as `•••` unless their role has `raw`) and sets
their first-open time; the sender and `compliance` also get `recipients: [{name, addressed, state, openedAt}]`. For a recipient who
may not open it (their roles stopped opening the kind, or the pack is off) it answers `{id, access: false, reason: "no-access" |
"no-pack" | "pack-off", pack, sender, senderName, createdAt, kind}` and nothing about the entity: no id, no title, no note, no pin.
The link opens the view with `asOf` and `knownAt` taken from `pin` as request parameters (never the recipient's saved date) and the
header `X-Drishti-Share: sh_…`, which the access log records as `share:sh_…` on the `view` row.

## 32. Comment threads

Design: [ARCHITECTURE.md](../architecture/ARCHITECTURE.md). A thread is a conversation about an entity: on the whole view
(`anchor: entity`), on a panel (`panel`, with the `gateKind` of the panel's source) or on a field (`field`, with a `path` such as
`$.GROWTH`). **Who sees a thread is who may open the entity**: its kind and its pack, and for a panel the gate kind too (otherwise the
thread is not listed, not counted and `404 DRS-7005`). Every comment is stored as written, with a **pin** (business date, "known at",
generation, source) and the ranges that copy a masked field's value; each reader gets the text computed for them. Reads take the
as-of headers; writes need `collaborate` and `drishti.collab.enabled` (`403 DRS-7004`); personal API tokens read only.

| Method | Path | What it does |
|---|---|---|
| `GET` | `/threads/{kind}/{id}?anchor=&panel=&path=&state=&limit=&before=` | the threads you may see, most recent activity first, each with its first page of comments (`threads.page-size`): `[{id, anchor, panel, path, label, state, createdBy, createdByName, comments, following, muted, items: [comment], more}]`. `before` is the last thread id of the previous page |
| `GET` | `/threads/{kind}/{id}/counts` | `{entity: n, panels: {panelId: n}, fields: {path: n}}` for the badges, from the threads you may see |
| `POST` | `/threads/{kind}/{id}` | a new thread with its first comment: `{"anchor": "panel", "panel": "growthPath", "gateKind": "economy", "path": "$.GROWTH", "label": "Real GDP growth", "generation": 1674, "body": "…"}`; `201 {threadId, comment, notified, skipped: [{name, reason}], warnings: []}` |
| `POST` | `/threads/{tid}/comments` | a reply: `{"generation": 1674, "body": "…"}`; `201` as above; `409 DRS-7007` when the thread is locked |
| `PATCH` | `/comments/{cid}` | edit: `{"body": "…", "revision": 1}`. The author only, within `threads.edit-window` (`403 DRS-7008`), on the current revision (`409 DRS-7009`) |
| `POST` | `/comments/{cid}/retract` | the author withdraws a comment at any time: readers see "retracted", the text stays in the record |
| `GET` | `/comments/{cid}/revisions` | the history `[{revision, at, actor, action, body, reason}]`; `action` is `created`, `edited`, `retracted`, `hidden` or `unhidden`. Bodies are given for a live comment (scrubbed for you) and to administrators and `compliance`, never for a retracted or hidden one |
| `POST` | `/threads/{tid}/state` | `{"state": "open" \| "resolved" \| "locked"}`: the thread's participants and administrators resolve and reopen; `locked` and unlocking are for administrators |
| `PUT` · `DELETE` | `/threads/{tid}/follow` | follow (`{"muted": false}`; `true` keeps the thread but stops reply notices) or stop. Commenting follows automatically |
| `GET` | `/me/mentions?limit=&before=` | live comments that mention you or one of your roles, where you may open the entity: `[{commentId, threadId, kind, entityId, panel, author, authorName, at, excerpt}]` |
| `POST` | `/admin/collab/comments/{cid}/hide` · `/unhide` | administrators only: `{"reason": "client name"}` (required, at most 400 characters); readers see "Hidden by a moderator: client name" and no text |

A **comment** as you read it: `{id, threadId, author, authorName, createdAt, editedAt, revision, pin, state, stateReason, body, parts,
edited, mine, editable}`. `state` is `live`, `retracted` or `hidden`; `body` and `parts` are left out for a reader who may not see the
text. `parts` is the text as structured pieces so a console never builds markup: `{t: "text", v}`, `{t: "mention", v: "@ravi", target:
"user:ravi"}` and `{t: "quote", v: "•••", path: "$.GROWTH"}`.

**Text.** Plain text, 1 to `threads.max-text` characters, no control characters; refused with `422 DRS-7011` when it matches
`text.deny-patterns`, when `generation` is newer than the server holds, or (with `text.on-masked-copy: reject`) when it copies a masked
value. Otherwise a masked value typed into the text is recorded as a range and every reader without `raw` sees `•••`, and the author
gets a `warnings` entry. To cite a figure safely write a **quote**, `{$.GROWTH}`: each reader sees the value from *their own* view of the
document at the comment's pin (`•••` when their view masks it, `—` when the path is gone). Values known only from elsewhere are not
detectable: use `text.deny-patterns`.

**Mentions.** `@ravi` is a user in your directory scope; `@analyst` is a mentionable role (the roles are the groups). A name that is
neither stays plain text. A mention notifies a person **only if they may reach the entity's kind** (their roles open it and its pack is
assigned): someone who cannot see the entity is told nothing, not even that they were mentioned. Under `share.undeliverable: tell` the
response's `skipped` lists who was not told and why; under `silent` it is empty. Replies notify the thread's followers who are not the
author, not already mentioned and not muted. Each notice is an inbox row (`mention` or `reply`) rendered when read, for the reader's
rights now. More than `limits.comments-per-minute` is `429 DRS-7003`.

**The record.** Every action (`created`, `edited`, `retracted`, `hidden`, `unhidden`) is an immutable revision chained with SHA-256 per
thread; nothing is erased. Each is also in the audit log (`collab.comment.add`, `.edit`, `.retract`, `.hide`, `.unhide`,
`collab.thread.<state>`, `collab.share.reply`).

## 33. Shared workspaces

| Method | Path | What it does |
|---|---|---|
| `PUT` | `/me/workspaces/{name}/share` | shares one of yours: `{"everyone": true}` or `{"roles": ["analyst"], "users": ["ravi"]}` |
| `GET` | `/me/workspaces/{name}/share` | who it is shared with, or `404` |
| `DELETE` | `/me/workspaces/{name}/share` | stops sharing (deleting the workspace does too) |
| `GET` | `/workspaces/shared` | the workspaces shared with you: `[{owner, name, sharedAt}]` |
| `GET` | `/workspaces/shared/{owner}/{name}` | one, as its owner keeps it now: `readOnly: true`, and panes on kinds you may not open as `{"ref": null, "hidden": true}` |

## 34. BI with AI: `/api/v1/bi/ai`

Report from words, ask the data, explain this number and the authoring helpers ([README.md](rupaka/README.md)). Off with the AI layer (`404 DRS-4015`); every call goes through the AI policy under the feature names `bi-draft`,
`bi-ask`, `bi-explain`, `bi-suggest`, `bi-explain-checks` and `bi-helper` (a subscription's narrative summary is `subscription-narrative`; masks, limits, roles, audit: `403 DRS-4018`, `429 DRS-4017`, `502`/`504 DRS-4016`); an answer that cannot be used is `422 DRS-4020`; a query the engine refuses keeps the engine's
code (`DRS-9020`, `DRS-9021`, `DRS-9025`). Responses are `Cache-Control: no-store`.

| Call | Needs | What it does | Token rule |
|---|---|---|---|
| `GET /api/v1/bi/ai/status` | signed in | `{enabled, values, draft, ask, explain, assist}`: what the page may show (`values` is `labels-only` or `aggregates`; `draft` and `assist` need `bi-author`) | GET: read |
| `POST /api/v1/bi/ai/draft` | `bi-author` | body `{dataset, request}`: `{yaml, valid, problems, dataset, saved: false}`; the YAML passed the report checker; nothing is stored | non-GET, not on `token-read-posts`: scope `ai:use` |
| `POST /api/v1/bi/ai/ask` | `bi`, and the right to read the report | body `{report \| dataset, question}`: `{columns, rows, rowCount, meta, question, query, visual, values, summary}`, run by the engine as the caller | non-GET: scope `ai:use` |
| `POST /api/v1/bi/ai/suggest` | `bi-author` | body `{dataset, goal, yaml?}`: `{dataset, suggestions[{id, kind: visual\|filter, type, title, why, visual, yaml}], applied: false}`; each suggestion passed the report checker and carries the YAML to add; ids the draft in `yaml` already uses are renamed; nothing is stored or applied | non-GET: scope `ai:use` |
| `POST /api/v1/bi/ai/explain-checks` | `bi-author` | body `{yaml}`: `{valid, problems[{level, code, path, message, explain?, fix?}], explained}`: the report checker's own problems, each with a plain explanation and a fix; with no problem the model is not called | non-GET: scope `ai:use` |
| `POST /api/v1/bi/ai/dataset-helper` | `bi-author` | body `{dataset}`: `{dataset, items[{id, kind: relationship\|measure\|column, label, why, yaml, data}], applied: false}`: relationships, measures (with descriptions) and column descriptions, each checked against the dataset's model before it is shown; nothing is stored | non-GET: scope `ai:use` |
| `POST /api/v1/bi/ai/explain` | `bi`, and the right to read the report | body `{report, page, visual, measure?, state?}`: `{measure, lineage{dataset, measure, columns, sources}, value, breakdown[{dimension, members[{member, value, share}]}], values, narrative}` | non-GET: scope `ai:use` |

```
POST /bi/ai/ask  {"report": "file:report:growth-overview", "question": "GDP by region"}     (as rita)   200
```

The console passes `/bi/api/ai/*` to these (the same JSON, the signed-in identity).

## 35. Scheduled reports

| Method | Path | What it does |
|---|---|---|
| `GET` | `/me/reports` | your reports, each with `nextRun` and its last runs (`runs`: `at`, `trigger`, `status`, `rows`, `target` or `error`) |
| `GET` | `/me/reports/{name}` | one of your reports with its `nextRun` and `runs`; `404` when you have none by that name |
| `PUT` | `/me/reports/{name}` | saves one: `{"query": "ECON where GROWTH < 0", "schedule": "business-days 18:30", "deliver": "folder" \| "webhook", "webhook": "https://…", "date": "today" \| "previous", "format": "csv" \| "jsonl", "enabled": true}`; `format` (default `csv`): `jsonl` sends a webhook `application/jsonl` and writes a folder's file as `.jsonl` |
| `POST` | `/me/reports/{name}/run` | runs it now; answers with the run |
| `DELETE` | `/me/reports/{name}` | deletes it |
| `GET` | `/admin/reports` | every report on the server (administrators) |
| `DELETE` | `/admin/reports/{owner}/{name}` | an administrator removes someone's report |

A schedule that does not parse, a query that does not parse, or a webhook outside `drishti.reports.webhooks` is
`400 DRS-5001` with the reason. CSV numbers are written in full (`199000000`, never `1.99E8`).

## 36. The access log (administrators)

`GET /admin/access?user=&action=&kind=&id=&from=&to=&limit=` lists answered reads, newest first:
`[{at, user, action, kind, entityId, detail, businessDate}]`. `action` is `view`, `raw`, `history`, `search`, `export` or
`share`; `export` is a search as CSV or JSON Lines; `detail` is the search text or the history field; a `share` row (written at once, never dropped) says `sh_… to 8 (user:ravi, role:analyst)`, and a `view` opened through a share's link says `share:sh_…`; `from`/`to` take a date (`2026-09-30`) or an instant.
`limit` is 1-5000 (default 200). `GET /admin/access/stats` gives `written`, `dropped`, `queued` and `keepDays`.

## 37. A phrase as a search

`GET /phrase?text=economies with growth over 5, fastest first` answers `{query, kind, steps: [{words, meaning}], ignored,
problem}`: the structured search the words make (it does not run it; send `query` to `/search`), how each part was
read, the words not understood, and `problem` when the words name no kind. The vocabulary is the kinds the caller
may open and each kind's fields, learned from a sample of its documents (kept five minutes).

| Method | Path | Does |
|---|---|---|
| `GET` | `/phrase?text=` | the words as a structured search (not run): `{query, kind, steps, ignored, problem}` |

## 38. Module APIs: `/api/v1/<module>`

A module that carries a controller marked `@ModuleApi("<id>")` has its routes mounted by the kernel under `/api/v1/<id>/`, signed in and
limited to the people who may use the module, and answers only while the module is on. The routes are the module's own; the one shipped as an example is:

- The module archetype (`mvn archetype:generate` of `drishti-module-archetype`): `GET /api/v1/<artifactId>/greeting/{name}` answers `{name, greeting}`,
  the smallest module route a new module starts from.

## 39. Hosted engines and lifecycle

An engine JAR in `lib/engines` is served by the engine host ([ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md)); every module, pack and connector has one
lifecycle ([LIFECYCLE.md](../architecture/LIFECYCLE.md)). Errors: DRS-1036 and DRS-1037 (the table below), and the engine host's ENG- codes in the answer's `code`.

| Method | Path | Does |
|---|---|---|
| `GET` | `/engines/platform` | the platform the host offers an engine JAR: the packages it sees, the API version and the native libraries (`native`: the one OpenBLAS the server bound) |
| `GET` | `/engines/{id}` | one hosted engine: version, state with its words, inputs and the outputs it answers (what the caller may see) |
| `GET` | `/engines/{id}/health` | the engine's health as the board holds it: `{status, reasons, checkedAt, state, lifecycle}`; `status` and `state` are the one health word (`UP`, `DEGRADED`, `SUSPENDED`, `DOWN`) and `lifecycle` is the engine's lifecycle word |
| `GET` | `/engines/{id}/stats` | the engine's counters: asks, time, sessions open, triggers waiting |
| `POST` | `/engines/{id}/output` | asks an output by name, the parameters and the snapshot's dimensions in the body; the answer is the output's table. `403` `ENG-4003` for everyone but administrators when the engine's file says `access.direct: admin` |
| `GET` | `/engines/{id}/outputs/{output}` | the same ask with the parameters in the query; the same `403` |
| `GET` | `/engines/{id}/outputs/{output}/live` | the output as a live table (Data Protocol): the snapshot, then the changes; the same `403` |
| `GET` | `/admin/engines/host` | Admin → Engines: every hosted engine with its JAR, SHA-384, binding of each input, sessions and triggers waiting. A card carries `state`, `lifecycle`, `words`, `code`, `health`, `inputs[]`, `sessions`, `memoryBytes`, `pinnedBytes`, `pinnedCalls`, `stuckStarts`, `problems[]` |
| `GET` | `/admin/engines/{id}/lifecycle` | the engine's lifecycle state and the transitions it allows now |
| `POST` | `/admin/engines/{id}/lifecycle/{action}` | one transition (`start`, `suspend`, `resume`, `shutdown`); refused with DRS-1036 when the state does not allow it |
| `GET` | `/admin/engines/{id}/template` | `text/plain`: a `config/engines/<id>.yaml` for the engine from its descriptor |
| `POST` | `/admin/engines/{id}/asks/{name}` | runs one of the engine's declared asks as the administrator (Admin → Engines › Try) |
| `GET` | `/admin/lifecycle` | every module, pack and connector with its lifecycle state |
| `GET` | `/admin/lifecycle/graph` | the dependency graph between them, for a shutdown that cascades |
| `GET` | `/admin/{type}/{name}/lifecycle` | one component's state and its allowed transitions (`type`: `modules`, `packs` or `connectors`) |
| `POST` | `/admin/{type}/{name}/lifecycle/{transition}` | one transition; `cascade=true` on a pack's shutdown also shuts down the running packs that depend on it |
| `GET` | `/admin/{type}/{name}/health` | the component's health: `{status, reasons, checkedAt}` (`type`: `modules`, `packs`, `connectors` or `engines`) |
| `GET` | `/admin/{type}/{name}/stats` | the component's counters, and a connector's backlog |

## 40. Role Homes

A role's Home is built from the Home template over the home tables the server serves for the person ([ROLE_HOME_SUTRAS.md](../architecture/ROLE_HOME_SUTRAS.md)).

| Method | Path | Does |
|---|---|---|
| `GET` | `/homes` | the Homes the caller is offered, the one to open first marked (one role, one Home) |
| `GET` | `/homes/view` | the Home built over its home tables as the person, with their pins, hidden and moved panels and snoozes applied (`home` picks a Home the person is offered; **View as** is an administrator's only) |
| `POST` | `/homes/state` | one change of the caller's own Home, `{action, panel, keys}` with the action one of `pin`, `unpin`, `hide`, `show`, `up`, `down`, `snooze`, `reset`, `visited` (one visit counts per half hour), `viewas` (an administrator's) or `layout` (a templated Home's variant: `panel` the variant, `keys` [the Home]); answers the Home as it now is |
| `GET` | `/homes/{home}` | the Home as served, with `user-can-arrange` and the name the caller's arrangement is kept under |
| `GET` | `/homes/facts` | the facts of the day for the caller: `{date, facts: [home_fact row], pending}` (`ID`, `PACK`, `DOMAIN`, `TEXT`, `WHY`, `CAPTION`, `PICTURE_KIND`, `PICTURE`, `OPEN`, `WHAT`, `KNOWLEDGE`), the day's first, from the packs they have on, worked out as the caller; empty when none holds; `pending: true` while the first, cold computation is still running (the answer waits at most 5 s; ask again). A fact whose search answered only in part is left out, never shown from the part |
| `GET` | `/homes/{home}/tables/{table}` | one of the Home's tables, for the caller (rights and masks apply) |
| `GET` | `/homes/{home}/status` | the snapshot the panels stand on, and why "Since" may be empty, in words |
| `GET` | `/homes/{home}/why` | the explanation of one change: the move and each driver's share |
| `PUT` | `/homes/me` | the caller's own start Home, one they are offered |
| `POST` | `/homes/admin/snapshot` | administrator: take the snapshot now (after a late load) |
| `POST` | `/homes/admin/reload` | administrator: read the Home files again |

## 41. GenUI for outside agents: `/api/v1/genui`

An agent outside Drishti (the Rachana GenUI kit's Drishti backend, in sajhamcpserver or a Python app) asks which building blocks it may compose a screen from. Off by default: with `drishti.genui.enabled` false the routes do not exist (`404`); no model is needed or called. The answers carry names and shapes only, never a row; the user's own token is the user's rights (scope `read` for the catalogue, the tables and the check; scope `genui:use` for every board route, reads included: a token without it gets `404`, as for a board that is not there).

Every answer is filtered to what the caller sees. A fragment of a pack that is off for the caller (switched off, hidden, not active for them, or none of its data kinds open to their roles), or of a module that is not on here, is **absent, not forbidden**: a fragment the caller may not see answers exactly as an unknown one does (`404`, never `403`), so search cannot map what exists. The Rachana libraries (`core`, `finance`, `ops`, `ai`), the UI kit (library `kit`) and the site's own fragments (library `site`) are everyone's. Errors are `{"error": {"code": "DRS-nnn", "message": "..."}}`.

| Method | Path | Notes |
|---|---|---|
| `POST` | `/genui/fragments/search` | body `{query?, tables?, library?, category?, limit? (1-25, default 10)}`; a read-post, so a read token may call it. `query` is words (at most 400 characters); `tables` is the shape of the data in hand, `{name: {columns: [{name, type}], as?: "rows" or "record"}}` (names and types, never rows). Answers `{results[{id, library, name, major, origin, doc, shape, fit?, use, score}], count, categories}`. `origin` is `library`, `pack` or `module`. With `tables`, each result has `fit` (`coverage`, and per table parameter the best caller table with its column `mapping` and what is `missing`) and `use` is a ready `use:` mapped to the caller's columns |
| `GET` | `/genui/fragments/{library}/{name}` | one fragment, the newest major (`?major=N` for another): `{found, id, library, name, major, origin, doc, shape, params, slots, emits, use, libraries_line, library_version, source}`; `404 DRS-404` for an unknown or unseen one. `libraries_line` is what a Sutra declares (`core@1`), empty for the kit, site and packs |

```bash
curl -s -X POST $B/genui/fragments/search -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" \
  -d '{"query":"limits","tables":{"limit_use":{"columns":[{"name":"LIMIT_NAME","type":"text"},{"name":"LIMIT_USD","type":"number"},{"name":"USED_USD","type":"number"}]}}}'
```

(`doc` and `shape` are left out of the sample.) A fragment is named in a Sutra as the `use` says: `finance/limit-table@1` for a library, `name@N` for the kit, `pack/name@N` for a pack.

### Tables and the check of a Sutra

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/tables` | the tables the caller may use (the virtual tables whose kind they may open, that the edition shows and none of their roles is hidden from): `?query=` (words, every one must be found in a table's name, title, words or column names), `?domain=`, `?limit=` (1-50, default 20). Answers `{tables[{name, title, in-words, grain, live, dated, columns[{name, type, unit, masked, additive, in-words}], source}], more}`. `source` is `{table: name}`, what a Sutra's `data:` takes |
| `GET` | `/genui/tables/{name}` | one table, `{tables:[it], more:false}`; `404 DRS-404` for an unknown table and for one the caller may not use alike (never `403`) |
| `POST` | `/genui/check` | body `{sutra}` (at most 64 KiB); a read-post, so a read token may call it. Compiles the text **as the caller** and answers `{ok, problems[{code, severity, message, path, range{start{line, column}, end}, expected?}], summary, plan{fragments, libraries, tables}, attempt{n, max}, engine: "server", sutra_hash, check_token?, stop?, more?}`. `check_token` (the Sutra's hash, only when `ok`) carries no trust: publishing compiles again |
| `POST` | `/genui/apps/check` | body `{files, provenance?}` (an application folder); a read-post, so a read token may call it. Checks the folder **as the caller** and answers `{ok, problems, compiled, capability, version?, lock?}`; stores nothing |
| `GET` | `/genui/sandbox/status` | the code sandbox's status: `{ok, code?, reason?, contract, origin, browsers[{family, min}]}`; the console asks it before it names the sandbox's frames in its page policy |
| `POST` | `/genui/apps` | store a checked application folder as the caller's draft: body `{files, base?, note?, provenance?}`; `422` with the problems when it does not pass; scope `genui:use` for a token |
| `GET` | `/genui/apps` | the applications the caller may see (a draft is its author's only); scope `genui:use` for a token |
| `GET` | `/genui/apps/{name}` | the approved version of one application |
| `GET` | `/genui/apps/{name}/versions` | its versions with their states |
| `GET` | `/genui/apps/{name}/versions/{version}` | one version: its files, lock and capability |
| `GET` | `/genui/apps/{name}/diff` | the capability diff of a version against the approved one (pages, tables, actions, layers, permissions) |
| `POST` | `/genui/apps/{name}/versions/{version}/propose` | a person proposes their draft for approval (never a token) |
| `POST` | `/genui/apps/{name}/versions/{version}/approve` | a second person who may approve approves (four eyes; never the author, never a token) |
| `POST` | `/genui/apps/{name}/versions/{version}/reject` | an approver rejects (never a token) |
| `POST` | `/genui/apps/{name}/versions/{version}/withdraw` | the author withdraws a proposal (never a token) |
| `POST` | `/genui/apps/{name}/retire` | an approver retires the application (never a token) |
| `DELETE` | `/genui/apps/{name}/versions/{version}` | the author deletes their own draft |
| `POST` | `/genui/sandbox/mount` | the person opening a page with a code panel: the panel's view and a one-time frame address (the console's call; never a token) |
| `GET` | `/genui/sandbox/frame/{token}` | the frame document of a code panel, on the sandbox's own site: no identity, only a good, unused, unexpired one-time token; a request with a cookie or an authorisation header is refused |
| `POST` | `/genui/sandbox/bridge` | the frame's calls through the console: `read` a declared name, `request` a declared action (answers a confirmation); decided as the person (never a token) |
| `POST` | `/genui/sandbox/confirm` | the person who was asked approves or cancels a confirmation, once (never a token) |
| `POST` | `/genui/sandbox/bundles` | an author stores a code panel's bundle after Rachana's `check_code` passes: body `{script, panel}` (never a token) |

A column the caller may never see is not in its table; a column they see masked is named with `masked: true` and has no sample value (no route of the set returns a value). A figure of a table whose kind's pack is in `drishti.genui.risk-packs` (or is tagged `risk`) carries `additive: false` unless its contract says sums of it mean something. With `drishti.genui.contract-words: false` (strict sites) a table is described by names and types only, besides those protecting flags.

The check runs over the caller's own tables and fragments: a table or fragment they may not see is "not offered" or "not in the catalogue", and `expected` lists only names the caller has. The check compiles with the server as the caller may use it: a module they are not entitled to is a module that is not installed (its functions are unknown functions, its panel kinds are in no list of kinds), and a library or pack fragment they may not see is not there, also inside a fragment they may use. A fragment they may not see stops the check at `RGK-121` (the compiler never reads it), so the answer is the one for a fragment that does not exist; until that `use:` is fixed the check reports no other compiler problem. When the Sutra uses a fragment, a problem that is not placed in the caller's own YAML (a fragment's text expanded into it keeps the fragment's places) is one line, `RGK-122` "fragment '<ref>' cannot be used here", with none of the fragment's words, whatever the caller writes in comments or unused text. The same holds for `POST /api/v1/genui/apps/check`, an application page's view and a board's view (a board or page that does not compile for the viewer is `RGK-172`, with no compiler words); `GET .../versions/{version}/code` answers its author and the approvers only and compiles with the server as it is. A code panel on a page that does not compile for the reader is not theirs: mount, frame and bridge answer as for a panel that does not exist (the stored declaration stays the one compiled for everyone). On a check (not on a publish), a compiler problem (`RCH-`) may carry Rachana's certain fix, `fix: [{range: {start, end}, text}]` (places as a problem's range, with the UTF-16 `offset`): the one edit that makes that problem go without adding another. Fixes are sought only for a text of at most 16 KiB with at most 20 compiler problems, never for the kit's own `RGK-` problems or a table plan's, and a fix never writes a function a module provides. Codes: `RGK-101` larger than 64 KiB, `RGK-102` not a Sutra, `RGK-103` more than 60 panels, `RGK-110` a data source a model may not write (an address, or `rows:` or `record:`: every figure on a Drishti board comes from Drishti), `RGK-111` a table that was not offered, `RGK-112` a column the offered table does not have (or a filter on a column the caller sees masked, `RCH-9161`), `RGK-114` an aggregate over a table of non-additive figures (also one a panel reads through its own `source: {table}`) with a figure no contract calls additive: an allow-list, so only `count`, `count_distinct`, `distinct`, `nmiss`, `min`, `max`, `first`, `last` and `mode` pass; `sum`, `avg`, `mean`, `wavg`, `sumproduct`, `trimmean`, `quantile`, `group`, `agg: <anything else>` and every other aggregate are refused, `RGK-121` a fragment the caller may not see, `RGK-122` a fragment that cannot be used here, `RGK-130` text that looks like markup or script, `RGK-140` too many attempts (`stop: true`; `drishti.genui.check-attempts`, default 3, counted per caller and Sutra name, cleared by an ok check); the compiler's own problems keep their `RCH-` codes. A board names no entity, so the check reads the Sutra as a screen (no `match:` needed). YAML aliases (`&a`, `*a`) and repeated keys are not a Sutra here (`RGK-102`).

```bash
curl -s $B/genui/tables?query=limit -H "Authorization: Bearer $TOKEN"
curl -s -X POST $B/genui/check -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" -d '{"sutra":"rachana: <level>\nsutra: s\nversion: 1\n..."}'
```

### Boards: the caller's own stored views

A board is the Sutra **text** an agent published (never a row, never a snapshot): whoever opens it gets their own rows through the ordinary data views, as themselves. Ephemeral boards expire (`drishti.genui.board-ttl-hours`, default 24, counted from the last version); a board published with `keep: true` never does. A user holds at most `drishti.genui.board-cap` (default 50) live boards. The store is one table of the identity database, so every node of a cluster answers for every board. Every board route needs the scope `genui:use` for a token (reads included; without it the answer is `404`, as for a board that is not there).

| Method | Path | Notes |
|---|---|---|
| `POST` | `/genui/boards` | body `{sutra, check_token?, question?, note?, keep?}`; stores a new board (version 1). The banner's question is `question`, else `note`, as one line of plain words cut at 400 characters. The Sutra is **compiled again as the caller on this node every time**; `check_token` is accepted and trusted for nothing. Answers `200 {board, version, url, expires_minutes?, expires_at?, kept, name, fragments, tables, sutra_hash, created_at, updated_at, summary}`; `422 RGK-171` with `problems` and `summary` when the server's own check fails (nothing is stored); `429 DRS-429` at the cap |
| `PUT` | `/genui/boards/{id}` | the same body: the next version of your board; a `keep` that is not sent leaves the board as it is (a kept board stays kept), and a `keep` that changes it changes every version of the board (the last `drishti.genui.board-versions`, default 10, are kept); `409 DRS-409` when a concurrent write took the version (read and publish again) |
| `GET` | `/genui/boards` | your live boards, most recently changed first: `{boards[...], count}` (no Sutra text) |
| `GET` | `/genui/boards/{id}` | the newest version, or `?version=N`: the summary plus `sutra`, `question` and `versions[]`. `tables` names what the Sutra reads: open the rows through the data view under the reader's rights |
| `GET` | `/genui/boards/{id}/view` | the newest version (or `?version=N`) compiled as the reader by the same pipeline as every screen, answered as a ViewModel: their rows, their masks, links they may not open left out. It is what the console's board page draws; `422 RGK-172` when the stored text no longer compiles for the reader (a table that is no longer theirs). It is the one route of the set that carries rows, always as the reader (the row-rule inventory lists the controller as delegated to this pipeline). Same owner check and `404` as the rest; logs no event of its own (the page's `GET /boards/{id}` is the `genui.read`) |
| `GET` | `/genui/boards/{id}/version` | only `{version}` of your board's newest version: owner-checked, the same `404` for others, and **not** an access-log event (a page that watches for the next version asks this, so it does not fill the audit; the full `GET /genui/boards/{id}` stays the audited read) |
| `POST` | `/genui/boards/{id}/save` | **Save as Sutra**: proposes the board's newest Sutra to the one [Approvals](#13-approvals-apiv1approvals) queue, always (whatever `drishti.governance.enabled` says for a hand-written Sutra), with its evidence: the question, the Sutra's hash, the check's verdict, the tables and fragments (`GET /sutras/proposals/{id}` returns it as `evidence`; the proposal's own note is yours or "Generated view", the question is not in the audit note). The proposed Sutra is the board's text plus `match: { kind: genui-board }` when it has no `match:` (a kind no entity has: it is a screen in the library, no entity page). Body `{note}` optional. A person's call: it is in `token-never`, never a token's. Needs the author right; the Sutra needs a doc block (`doc.summary` one line, `doc.description`: `422 RGK-173`) and must still pass the check as you (`422 RGK-171`). `202 {proposal: {id, name, version, status}, board}`; nothing is live until a second person approves; four eyes always apply to a generated view, whatever `drishti.governance.four-eyes` says (`DRS-2007` for your own; with sign-in off there is no second person). Another user's board is `404` as for every route of the set |
| `DELETE` | `/genui/boards/{id}` | every version of your board: `{board, deleted: true}` |

The id is 128 random bits **and** every call checks the owner (author only): another user's board, an unknown one and an expired one all answer `404 DRS-404 board not found` with the same body. `url` is `drishti.genui.board-url` with `{id}` filled in (default: this server's `/genui/boards/{id}`). **Audit:** each step is one access-log event (kind `genui-board`, the board id as the entity): `genui.publish`, `genui.read`, `genui.list`, `genui.delete`, `genui.expire` (the sweep every `drishti.genui.board-sweep-minutes` removes the boards whose time passed; one node records each), `genui.refuse` (a publish that failed the check) and `genui.check`; the detail holds the version, the Sutra hash, the table names and the verdict codes, never the Sutra, the question or a row. A generated board offers **Show Sutra** (`sutra`) and the **raw data** (`tables`) in the console.

```bash
curl -s -X POST $B/genui/boards -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" -d '{"sutra":"rachana: <level>\nsutra: s\n...","question":"limits today"}'
curl -s $B/genui/boards/$ID -H "Authorization: Bearer $TOKEN"
```

#### The board page in the console

With `drishti.genui.enabled` on, the console offers **My boards** (Views menu, `/genui/boards`: the caller's live boards with their expiry, Delete after a confirmation) and one page per board, `/genui/boards/{id}` (point `drishti.genui.board-url` at it: `https://<console>/genui/boards/{id}`). With the switch off the console has no such route, link or menu item (it asks the server's `/genui/tables` once a minute per server and takes a 404 as "off").

The page is drawn by the Drishti Elements painter from the ViewModel of `GET /genui/boards/{id}/view`, so every row, mask and link is the reader's own. Above it sits the banner: **Generated; not reviewed**, the question that was asked, when it was written, how long it lasts, and the buttons:

| Button / tab | What it does |
|---|---|
| **Show Sutra** | opens the generated Sutra, read-only, with its version and hash |
| **Keep** (ephemeral boards) | publishes the same text again with `keep: true` (the server's one way: a new version), so the board stops expiring; the banner then reads "Kept · private · no expiry" |
| **Delete** | asks first, then `DELETE /genui/boards/{id}` and returns to My boards |
| **Raw data** tab | each table the Sutra reads, in the console's records grid through the Data Protocol as the reader (their columns, masks and refusals; a table that is no longer theirs says "not available to you") |

A board is private to its author: another person's link, an unknown id and an expired board all show the console's not-found page, the same page. The page asks `GET /genui/boards/{id}/version` every 15 seconds while it is visible and draws again when another version was published, so an agent's next version appears without a reload.

### Ask: a question becomes a board

`POST /genui/ask` runs the Ask loop on the server: a person's question is answered by a model that composes one Sutra from the fragments and tables the services above give, **as the signed-in user**. The route exists only while both `drishti.genui.enabled` and `drishti.ai.enabled` are true (otherwise `404`); the model is reached through the AI layer with feature `genui`, so the AI policy's roles, masks, per-user limits, daily cost cap and audit apply. The model sees names and shapes only (never a row) and the prompt card of the server (`genui/ask_card.md`, or the file named by `drishti.genui.ask.card`; a card that fails its checks switches Ask off).

| Method | Path | Notes |
|---|---|---|
| `POST` | `/genui/ask` | body `{question}` (at most 400 characters). One question per user at a time on a node (a second one answers `refused`, "one question at a time"). Answer `{outcome, message, rounds, checks, board?, version?, tables?, url?}`. Needs scope `genui:use` for a token. |
| `GET` | `/genui/ask` | `{available: true, max_question}`: whether Ask is here. It runs no model, writes no board and logs no event; the route exists only with both switches on, and answers `404` unless a usable prompt card and a configured chat model are there (server-wide facts, so the console may keep the answer per server). The console reads it once a minute per server to decide whether its command line offers `ask` |

`outcome` is one of: `published` (the checked Sutra is the caller's own board, `url` opens it; `message` is one sentence), `fallback` (the loop ran out of checks or rounds, or the model chose `FALLBACK: <table>`: the server drew a plain table of a table the caller was offered, every unmasked column, nothing computed), `declined` (the data is not there, or the request is a total of a figure that is not additive, or not a view: `message` says so in words), `ask` (the model asks which of two tables or columns is meant), `refused` (the AI policy or the model said no, in words: a role, a rate, the daily cost cap; or the board cap is reached) and `switched-off` (no usable prompt card or no model configured). A reply with none of the four endings is `declined`, never shown raw.

Limits: at most `drishti.genui.ask.rounds` model turns (8) and `drishti.genui.ask.checks` checks (3); each tool result tells the model `budget: {rounds_left, checks_left}`, the third failed check says `stop: true` (`RGK-140`), and the last turn has no tools. A model never writes rows (`RGK-110`), never publishes text that did not pass a check (`RGK-171`), and cannot filter, sort or group on a masked column (`RCH-9161`) or add up a figure no contract calls additive (`RGK-114`, also when a fragment does it itself: its doc `aggregates:`). The board is a normal one: author only, 24 hours, "generated" banner. One access-log event `genui.ask` per answer records the user, the board, the card's hash, the model, rounds, checks, tokens and cost, never the question, the model's words or a row.

```bash
curl -s -X POST $B/genui/ask -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" -d '{"question":"GDP growth by country for the last 10 years"}'
```

### A local model drafts an application

`/genui/local-app` lets a small local model draft an L1 application one page at a time over a plan the server makes from a recipe ([GENUI_GUIDE.md](GENUI_GUIDE.md), section 3). The routes exist only while `drishti.genui.enabled`, `drishti.ai.enabled` and `drishti.genui.local-app.enabled` are all true (otherwise `404`); with them on, a draft still answers `switched-off` until the ship rule passes on the held-out numbers for the configured model. Nothing is stored.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/local-app` | `{available, reason?, ship_rule: {state, reason, numbers}, experimental, recipes: [{id, title, doc, pages}], max_request}`. No model call, no event. `ship_rule.numbers.server_model` is the id of this server's local model, which a held-out run records |
| `POST` | `/genui/local-app` | body `{request, recipe?}` (at most 400 characters; `recipe` one of the listed ids, else chosen by the request's words). One request per user at a time on a node. Answer `{outcome, message, experimental, plan?: {app, title, recipe, tables, pages: [{id, title, purpose, actions}], actions}, app?, pages: [{id, sutra, outcome, tries, seconds, fragments, text}], rounds, model, card}`. Needs scope `genui:use` for a token |

`outcome` is `built` (`app` is the application document the server wrote; each page `written` by the model and passed by the check, or `fallback`, the plain table of the plan's first table), `declined` or `ask` (the first page's answer, in words), `refused` (the AI policy, the model server, an unknown recipe, or a second request in flight) or `switched-off` (the reason in `message`). Limits: two repairs a page, 12 pages, 24 model answers an application. One access-log event `genui.local-app` per draft records the user, the card's hash, the model, the ship rule's state, the recipe, the application's name, the tables, pages written and shown as plain tables, answers, tokens and cost; never the request, the model's words or a row.

#### Ask in the console

When Ask is available (`drishti.genui.enabled` and `drishti.ai.enabled` on, the person's AI policy allowing feature `genui`) the command line takes **`ask <question>`**: type `ask GDP growth by country for the last 10 years` and press Enter. The line offers one row for it; **when either switch is off the command line shows no `ask` row, no hint and no page**, and the words are not taken as a command.

The view opens **in place of the page you were on** (Back returns to it), under the banner **Generated; not reviewed** with the question, when it was written and when it expires. What each part does:

| Part | What it does |
|---|---|
| **Show Sutra** | the generated Sutra, read-only, with its version and hash |
| **Raw data** tab | each table the view reads, in the console's records grid as you (your columns, your masks) |
| **Keep** | the board stops expiring; still private to you, listed under My boards |
| **Save as Sutra** | asks first, then proposes the Sutra for review (`POST /genui/boards/{id}/save`): the banner then reads "Proposed · in Approvals · evidence attached", and a second person decides in Approvals, seeing the question, the hash and the check's verdict. Once approved it is a normal Sutra and the banner is gone for others; until then only you see the board |
| **Delete** | asks first, then removes every version |

What each outcome of the question looks like: **published** opens the board; **fallback** opens a plain table of the data that fits the question (every column you may read, nothing computed) with the same banner and a line saying so; **declined** shows the server's sentence (the data is not there, or the request is not a view, or it is a total of a figure that cannot be added up); **ask** shows the model's question back, with a button that puts your question in the command line to finish; **refused** and **switched-off** show the words (a role, a rate, the daily cost cap, no model or prompt card). Another person cannot open your board: the link is the console's not-found page, the same as for a board that never was.


#### Actions: the changes a screen may ask for

A module declares its **action contracts** in its manifest (`actions:`, [KERNEL_AND_MODULES.md section 3.3](../architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml)): each names
one Sutra form with `save:` of the module's packs, the fields it takes, the roles it needs, the words a person confirms and its approvals. These routes
answer only the actions **offered to the caller**: the module on and theirs, editing on, the edit power, the kind open to them, one of the action's
roles, and every input field editable by them and not masked. Any other action, and an unknown one, answers `404 DRS-404 action not found`.

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/actions` | `{actions[], count}`: per action `{id, module, title, about?, kind, target, approval (none, one, two), four_eyes, reason (required or optional), confirm, requires[], input[{id, label, type, required, min?, max?, max_length?, pattern?, options?}], dry_run}`. Names and shapes only, never a value. A read |
| `GET` | `/genui/actions/{id}` | one offered action, the same fields |
| `POST` | `/genui/actions/{id}/dry-run` | body `{entity, input: {field: value}, seen?: {field: value}, reason?, basedOn?}`. Every check as the caller (the contract: only its fields and these keys; the form: types, limits, required, rules; the write-back front door: rights, masks, reason, dates) and **nothing submitted**: `{action, dry_run: true, ok, problems[{field?, message, severity}], changes[{kind, entity, target, where, approvals, reason_required, fields[]}], confirm}`. No stored value is answered. A token needs `genui:use` |
| `POST` | `/genui/actions/{id}` | the same body: the submit a person confirmed, through the write-back front door (the change is named `via: action:<id>`). `202 {action, answer, changes[]}` where `answer` is the one form answer: `outcome: sent`, an effect per change `{do: action, action, change, state}` (`queued`, or `awaiting` approval by another person) and the host's words; `422` with `outcome: refused` and the problems, nothing submitted. **Never a token's call** (`token-never`): an agent gets the dry run |

Every call is one access-log event of kind `genui-action` (`genui.actions`, `genui.action.dry-run`, `genui.action.submit`, the last recorded at
once) with the module, kind, record id, the fields named and the verdict, never a value; the change itself is audited by write-back as every change is.

```bash
curl -s -X POST $B/genui/actions/var-limit.explain-breach/dry-run -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" \
  -d '{"entity":"VL-LL~LL-0003","input":{"explanation":"A late hedge; flat by noon"}}'
```

#### Service actions and published reads

An action may name a **service handler** instead of a form (`handler:`, drishti-api `preview.ActionHandler`): the kernel's user administration
(`kernel.users.*`) is the first. A handler belongs to one module, and only that module's contract may name it: another module's action naming it
is not offered. Its inputs are typed in the contract (`text`, `integer`, `number`, `boolean`, `date`, `list`, `record`,
`secret`, `records`); a request naming anything else is refused. Every call runs one pipeline: the action offered to the caller (the module on
and theirs, one of its `requires`), the body against the declared inputs, types and limits, the handler's checks as the caller, then for a write
the **server's words and a single-use confirmation**, the approval policy, the change, one audit event and the one form answer. A `secret` input
(a password) is never logged, audited, answered, kept in a request or given to a model; a dry run that carries one is refused, and a dry run
answers `secret: not-checked`. Refusals carry `ACT-` codes (below).

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/actions` | service actions appear beside form actions with `mode` (`write`, `compute`), `target: service`, `approval`, `four_eyes`, `approve_requires?` and typed `input[{id, type, required, options?, values_from?, min?, max?, max_length?, of?}]`, plus `confirmation` (the route below) |
| `POST` | `/genui/actions/{id}/confirm` | body `{input: {name: value}, reason?}`: every check as the caller; `200 {action, ok: true, problems[], confirm, summary, token, expires, approval}` (the summary is the server's plain words, never a secret), or `422` with the problems and no token. **Never a token's call** |
| `POST` | `/genui/actions/{id}` | body `{input, reason?, confirmation: <token>}`: runs the change only with the caller's own token for exactly this request, once, within 5 minutes (`428 ACT-428` without one, `410 ACT-410` when it is unknown, used, expired, another person's or for another request). `202` with `state: done` and the handler's words, or `state: awaiting` and the request's id when the contract (or the site) asks for an approval; `409 ACT-409` when a request of the same module naming the same user already waits (one access change at a time per user); `422 ACT-422` with the problems, nothing changed |
| `POST` | `/genui/actions/{id}/dry-run` | body `{input}`: the checks, nothing run. A token needs `genui:use` |
| `GET` | `/genui/reads` | the published reads offered to the caller: `{reads[{table, title, about?, key, live, columns[{name, type, words?, masked?}]}], count}`. **Never a token's call** |
| `GET` | `/genui/reads/{table}` | one window as the caller: query `start` (0), `size` (1 to 500, default 50), `sort` (`col` or `-col`, comma-separated), `q` (search on the read's search columns), `filter.<column>` (equality; comma-separated values mean "any of"). `{table, key, columns[], rows[], start, size, total, version}`. Anything not declared is `400 ACT-400`; a read not offered is `404 ACT-404`. **Never a token's call** |

A request that waits is an entry of the write-back change store and an item of kind `action` in the Approvals queue: its approver holds one of the
action's `approve-requires` (default: its `requires`) and is **never** the requester nor a person the request changes (`ACT-412`, whatever the
write-back policy says). Deciding (`POST /approvals/action/...`) is **never a token's call**. At the decision the request is checked again with
the requester's rights as they are then (read fresh, not from a cache), and one that no longer holds is closed (`ACT-409`). When the last approval
is given but the service then refuses or fails, the approver gets `409 ACT-409` with the service's words and the request keeps them
(`approved, not applied: ...`). A code panel's bridge runs no service write (`BR-403`: a service action is confirmed on the page); a service
`compute` may run there. A module's `reads:` is refused when the module loads: only the kernel publishes reads in this release.

The kernel's contracts (all `requires: [admin]`):

| Contract | Kind | Notes |
|---|---|---|
| `kernel.users` | read | `username, displayName, email, desk, roles, packs, enabled, locked, mustChangePassword, lastLoginAt, stale, staleWhy, reviewedAt, reviewedBy, self`; search on name, display name and email. `stale`: no sign-in for 90 days (or never), or disabled while holding a role or a pack. `reviewedAt`, `reviewedBy` come from the newest `identity.access.confirmed` audit event (neither sorted nor filtered) |
| `kernel.roles` | read | `name, users` |
| `kernel.users.create` | write, no approval | `username, display_name?, email?, desk?, enabled?, password (secret), must_change_password?`; a new user has **no roles and no packs** |
| `kernel.users.update-profile` | write, no approval | `username, display_name?, email?, desk?` |
| `kernel.users.set-roles` | write, no approval | `username, roles`; not your own `admin`; never the last enabled administrator |
| `kernel.users.set-packs` | write, no approval | `username, packs` (installed packs; grants and removals alike) |
| `kernel.users.set-roles-many` | write, no approval | `changes` (1 to 200 records `{username, roles}`): one confirmation; one atomic write of the user store, all or nothing. Every user named is a subject: none of them approves it, and none may be named by another waiting request. Not offered to code panels |
| `kernel.users.set-enabled` | write, no approval | `username, enabled`; not yourself; never the last enabled administrator; disabling signs the user out |
| `kernel.users.reset-password` | write, no approval | `username, password (secret)`; signs the user out everywhere |
| `kernel.users.delete` | write, no approval | `username`; not yourself; never the last enabled administrator |
| `kernel.users.confirm-access` | write, no approval | `username`: one audit event `identity.access.confirmed` naming the roles and packs seen; nothing else changes |

The kernel's administration contracts beyond users (each read answers what its admin route answers to the same person; each action changes
through the route's own method, with the route's audit line; the routes are unchanged):

| Contract | Kind | Notes |
|---|---|---|
| `loads.history`, `loads.expectations` | read, live | every loaded pack's loads (`id, pack, kind, businessDate, status, rows, rejected, source, receivedAt, receivedBy, durationMs, done, summary`; no counts for a reader limited on the kind) and today's expected kinds with their state |
| `loads.file` | upload | `.jsonl`, `.gz`, `.zip` (JSON Lines or an archive of them), at most 2 GB (and the site's ceiling), kept 24 h; an archive is held to the loaders' caps |
| `loads.preview` | compute | `name` and the `.ready` fields (`table, pack, kind, connector, lake, business_date, mode, new_table, key, hold`): output `{text, errors}`; nothing changes |
| `loads.push` | job, changes | `file` (from `loads.file`) and the same fields plus `ack_replace`: the file onto the ready desk, checked, pushed with its `.ready` (the route's push, audited `dataload.push`); output `{file, rows, marker, node}`. Only on the server that runs the data inbox |
| `loads.run` | job, changes | as `loads.push`, then a load cycle started (the route's Load now; none while one still loads); output `{file, rows, started, skipped?}` |
| `kernel.tokens` | read (anyone) | one's own tokens; an administrator's every token; never a token's text |
| `kernel.tokens.issue` | write, no approval (anyone), `once` | `name, days?, scopes?` for oneself, by the rules of `POST /me/tokens`; the confirmed submit answer carries the token's text once as `once: {label, value}` (see below) |
| `kernel.tokens.revoke` | write, no approval (anyone) | `id`: one's own token, or any for an administrator |
| `kernel.modules`, `kernel.packs` | read | the modules with their switch and state; the packs as `GET /admin/packs` lists them |
| `kernel.modules.set-enabled` | write, no approval | `module, enabled, reason`: the cluster's switch ledger; never the core |
| `kernel.modules.set-access` | write, no approval (an access change) | `module, role` (or `*`), `granted, reason` |
| `kernel.packs.set-enabled` | write, no approval | `pack, enabled` |
| `kernel.caches`, `kernel.memory` | read | the caches of this server; its memory figures |
| `kernel.caches.clear` | write, no approval | `cache` (or `all`), `date?`, `everywhere?` (every live member too) |
| `kernel.caches.warm` | job | `target, date, variant?`: a hot target built now |
| `kernel.health`, `kernel.members` | read, live | the server's verdict and each connector, pack, engine and module; the cluster's member table |
| `kernel.members.set-drained` | write, no approval | `drained`: this server (the one that answers) |
| `kernel.members.remove` | write, no approval | `node`: out of the member table; never this server |
| `kernel.audit` | read | the newest 1000 events, or those about the filtered `subject` |
| `kernel.sessions`, `kernel.sessions.end` | read, live; write, no approval | the standing sessions by a short reference (never an id); `username`: every session of the user ended on every node, never one's own |
| `kernel.jobs` | read, live | the jobs of this server's scheduler as `GET /api/v1/admin/jobs` lists them, with `moduleHealth` (each module's jobs in one line); their runs are rows of `kernel.job-runs` (with `trigger`, `scheduledFor` and `seconds`), cancelled by `kernel.job-runs.cancel` (audited `genui.job.cancel`); a quiet job's runs (every under 5 minutes) are not rows |
| `kernel.jobs.run`, `.pause`, `.resume`, `.skip-next` | write, no approval | `job, reason?`: the route's own method (`POST /api/v1/admin/jobs/<module>/<name>/<verb>`), audited `job-<verb>` |

An administrator's module, pack and member changes, and module access, run as soon as they are confirmed: no second approval.

**A value shown once.** A contract that declares `once: <label>` (only a write with a `handler`, `approval: none` and no `records` input;
anything else is refused at load) makes a secret the person sees one time, such as a new API token's text. `describe` answers `once: true`.
The value travels only in the body of the confirmed submit answer, as the top-level member `once: {label, value}` beside `answer` and
`changes`; never in a dry run, a confirmation, a refusal, a job, a compute, an approval decision, a read, a log line or the audit (which says
`shown-once`). The server keeps nothing: a lost answer (a dropped connection, a retry; a second submit is `ACT-410`) means the value was never
seen, and the person revokes that token and makes another. Every answer of `POST /genui/actions/{id}/confirm` and `POST /genui/actions/{id}` carries
`Cache-Control: no-store` and `Pragma: no-cache`. The console forwards both as the person at `POST /api/genui/actions/{id}/confirm` and
`POST /api/genui/actions/{id}`, with the same headers, the server's status and words, and no second try. The console's host script takes
`once` out of the answer before the page sees it. It shows the value in its own dialog: the label, the value in a read-only field, Copy, and
"Copy it now: you won't see it again." Close, Escape or leaving the page clears the value and removes the dialog. Nothing is logged or
stored, and a page never reads the value; `Drishti.once` cannot be replaced by another script, and no other script posts to an action's
confirmation or submit.

**The console's other doors for an application page** (each as the person, `Cache-Control: no-store`, the server's status and words passed
back, a write never tried twice, no body logged): `GET /api/genui/actions/{id}` (the action's description: a bulk save finds its one `records`
input there); `POST /api/genui/actions/{id}/upload?name=<file name>` (the file as `application/octet-stream`, streamed chunk by chunk to the
upload door, never held whole: the answer is the door's typed reply, `{handle, name, bytes, mediaType, checks}`); `GET /api/genui/runs?action&state&limit`
(the runs of job actions the person sees); `POST /api/genui/runs/{id}/cancel/confirm` and `POST /api/genui/runs/{id}/cancel` with
`{confirmation}` (a run's cancel, confirmed in the host's dialog); `GET /api/genui/notices?size` (the person's notices, the published read
`kernel.notices`). A field's `check:` is its compute contract submitted at once through the confirm-free path; a job whose contract says
`changes: false` is submitted without a confirmation, as the server asks. A page bound again with a notice is not offered here: the page view
route takes no event. Input names of action contracts are snake_case (`^[a-z][a-z0-9_]{0,31}$`). A Java module raises its declared notices through its own `preview.Notices` (a bean of its context,
bound to it).

Role and pack changes run as soon as the administrator confirms them: no second approval. The admin routes (`/admin/users...`) stay as
they are and call the same service, so both doors leave the same state; both are in the audit trail.

| Code | Meaning |
|---|---|
| `ACT-400` | the request names something the action or read does not take |
| `ACT-403` | you may watch this run but not cancel it (only its starter, an administrator or the contract's `cancel` roles may); a module raising another module's notice kind |
| `ACT-404` | no such action, read, request or run (also: not offered to you) |
| `ACT-409` | a request naming this user already waits; a request no longer holds; it was approved but not applied; or the run has ended |
| `ACT-410` | no such confirmation (unknown, used, expired, another person's, another request) |
| `ACT-412` | the approver cannot be the requester nor a person the request changes |
| `ACT-413` | a file over the upload's or the site's size, over the person's space, or an archive past the loaders' caps (`lake.archive.*`) |
| `ACT-415` | a file type not accepted (by its ending or its content), an empty or unreadable file, an archive entry named as a path out of it, or a scan needed and refused or not available |
| `ACT-422` | an input's type or limit, or a check of the service |
| `ACT-423` | this file is not yours, not for this action, already used, or no longer kept |
| `ACT-428` | this action must be confirmed by a person |
| `ACT-429` | too many: runs waiting or running for one person or one job, files kept for one person, or notices from one module to one person in an hour |
| `ACT-503` | the action's module or handler is not available |

#### Applications: promotion, drive and test

An approved application (the application routes are in [GENUI_GUIDE.md section 13](GENUI_GUIDE.md#13-applications-a-folder-of-pages-versions-review))
goes into a module by a request and an export, and is driven and tested over synthetic rows. Promotion:
[GENUI_GUIDE.md section 14](GENUI_GUIDE.md#14-promotion-an-application-in-a-module); drive and test:
[section 15](GENUI_GUIDE.md#15-drive-and-test-synthetic-rows-dry-runs-only).

| Method | Path | Notes |
|---|---|---|
| `POST` | `/genui/apps/{app}/versions/{version}/promotion` | body `{module, note?}`: asks that the approved version go into the module. `{id, app, version, module, note, state: requested, requested_by, requested_at}`. A token needs `genui:drive`; nothing changes until a person exports |
| `GET` | `/genui/promotions` | `{requests[], count}`: an approver sees every request, anyone else their own; each with `state` `requested`, `exported` or `declined` and who decided |
| `POST` | `/genui/promotions/{id}/decline` | body `{comment}` (required): an approver declines an open request. **Never a token's call** |
| `POST` | `/genui/apps/{app}/versions/{version}/export` | an approver (and `genui:code-approve` for a version with code panels) takes the **approved** version as the folder a module ships: `{app, version, folder: "apps/<app>/", files: {path: text}}` with the application's files, `app.lock`, `review.json` (who proposed and decided, when, the decision's words, the capability; never a row) and `bundles/<sha-256>.js` for code panels. Deterministic. Closes the version's open requests as `exported`. **Never a token's call** |
| `GET` | `/genui/promoted` | `{apps[], count, refused[]?}`: the promoted applications of the installed modules the caller may open (`source: module <id>`), and for an approver the refused ones with their reasons. A token needs `genui:use` |
| `GET` | `/genui/drive/{app}/versions/{version}` | a driven session of a version the caller may see (their draft, a proposal they review, the approved one or a promoted one): `{app, version, source, driven: true, dry_run: true, files, capability, scenarios[{file, name, steps, ok, problems}], data: {table: {table, synthetic: true, source, columns, rows}}, not_offered[]}`. The rows are made from the data contracts' samples, never read from a lake; a table not offered to the caller is named, never filled. A token needs `genui:drive` |
| `POST` | `/genui/drive/{app}/versions/{version}/actions/{action}` | the action call body (as the dry run): the checks of the call against the contract and the form only, **never the front door and never a submit**: `{action, app, version, dry_run: true, driven: true, ok, problems[], fields[], confirm}`. Only for an action the application lists. A token needs `genui:drive` |

Reads for the review and application screens:

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/apps/{app}/pages/{page}/view[?version=]` | the compiled view (ViewModel) of one page for the caller: the page compiled as a page of its application and drawn as the caller (row rules, masks, links they may open), as any Drishti screen. Without `version`: the site's approved version, or a module's promoted one only when the site has none; with it, a version the caller may see (a draft only its author's; a proposal its author's and the approvers'). A page whose `requires` the caller lacks is `404`; a page that does not compile here `422 RGK-172`. A token needs `genui:use` |
| `GET` | `/genui/apps/{app}/versions/{version}/code` | `{app, version, panels: [{file, panel, script, report: {ok, checker, problems: [{code, line, column, message}]}}]}`: each code panel, its bundle's script and the installed `check_code`'s report against the stored form the compile wrote (`BR-404` when the bundle is not stored here; `RGK-172` when the page does not compile). The version's author and the approvers only, in a session (a token's call is refused); anyone else `404` |

Each is one access-log event of kind `genui-app` (`genui.app.view`, `genui.app.code`) with the version, the page or panels and the verdict
codes, never a value or a script.

**The agent's tools** ([GENUI_GUIDE.md section 16](GENUI_GUIDE.md#16-the-agents-tools-on-drishti-the-card-elements-kinds-streaming)):

| Method | Path | Notes |
|---|---|---|
| `GET` | `/genui/language` | the caller's card facts: `{layers[], kinds[], ai: on\|off, limits: {pages, panels_per_page, files, file_bytes, code_panels_per_page}, permissions[]}` (`permissions`: those the caller holds among the ones their applications name, and `genui:code`; a driven session's reader starts with these). A token needs `genui:use`. A layer that is not usable for the caller is absent. A read |
| `GET` | `/genui/elements` | `query`, `limit` (1 to 25), `library`: `{results[{kind, label, library, doc, props[], events[], bind[], data[]}], count}`; with the elements layer not usable for the caller `{results: [], count: 0, error: {code: RGK-214}}`. A read |
| `GET` | `/genui/elements/{kind}` | one offered kind: `{found: true, kind, label, library, tag, stability, doc, props{}, code_only[], events[], event_detail{}, bind{}, data[], alt, when, schema?}`; a kind not offered `404` naming the Core construct to write. A read |
| `POST` | `/genui/streams` | body `{head, plan?, title?}`: opens a stream as the caller. `{board, accepted, state, streaming, problems[], held[]?}`, never an op. `403 RGK-215` with AI off; `429 RGK-196` beyond `drishti.genui.streams.max-open`. A token needs `genui:use` |
| `POST` | `/genui/streams/{id}/panels` | body `{panel}`: one panel frame; the same answer. `404 RGK-195` for a stream that is unknown, ended or not the caller's. A token needs `genui:use` |
| `POST` | `/genui/streams/{id}/end` | the assembled Sutra compiled whole, then checked and stored as the caller's board: `{stream, accepted, state, matched?, published, board?, version?, tables[], fragments[], problems[]}`. A token needs `genui:use` |
| `GET` | `/genui/streams/{id}/ops` | `after`: the stream's ops numbered `after` and on, for its owner only (the board page paints them): `{stream, after, from, ops[], next, state}`; `from` past `after` when the ops between were dropped (a stream keeps at most 2000 ops and 4 MiB of them, a node 32 MiB across streams); a finished stream stays readable a minute. Never a token's (`token-never`) |

Codes of the tools: `RGK-195` no open stream, `RGK-196` too many open streams, `RGK-214` a layer not on the caller's card, `RGK-215` AI is
off, `RGK-216` a token without `genui:drive`, `RGK-217` no such application or version (or a stale `base`), `RGK-218` promotion needs a
Drishti server, `RGK-219` a scenario that cannot run. `RGK-216` to `RGK-219` are the kit's answers; the server answers its own codes and
the kit maps them.


`GET /genui/apps/{app}` answers the promoted application of that name when the site has no approved version of its own. Each call is one
access-log event of kind `genui-app` (`genui.app.promotion-request`, `.promotion-decline`, `.export`, `.drive`) or `genui-action`
(`genui.action.driven`), never a file's text, a row or a value.

## 42. Routes for the console (stability `console`)

The console calls these server routes and no route this reference does not list. Their stability is `console`: they serve the console
and its embedded renderer, are **not part of the API 1.0 promise** and may change with the console in any release. The first four answer
only the console's service identity; the fifth and sixth serve the console's Drishti Events button and its Health line; the last two are the console's one call for a family of routes whose stable rows are in
sections 13 and 14.

| Method | Path | Does |
|---|---|---|
| `POST` | `/embed/sign-in-window` | the renderer's sign-in window (section 24): the server checks the single sign-on's ID token `{idToken, nonce, origin, refreshed}` and answers like the token exchange |
| `GET` | `/embed/jwks` | the server's public key for embed tokens |
| `GET` | `/embed/check` | asked every `embed.recheck_seconds` for a stream the console holds open: the token passed every check just now |
| `GET` | `/embed/apps/origins` | the origins of every enabled host application: the console's CORS allow-list |
| `POST` | `/events/ticket` | the signed-in person's five-minute Drishti Events ticket `{token, expiresAt}`, minted through the Events Java client (ADMIN_GUIDE.md section 30); 404 while `drishti.events.client.enabled` is off, 401 for no person, 503 when the Events server cannot mint |
| `GET` | `/admin/events` | the Events line of Admin, Health (administrators): `{state, words, url, signIn, status, reasons, checkedAt}`, `state` is `off` (not joined), `connected` or `unreachable` as the Events Java client finds it; `status` is `DEGRADED` while unreachable, else `UP` |
| `POST` | `/alerts/{action}` | `action` is `acknowledge`, `resolve`, `snooze` or `assign` (section 14) |
| `POST` | `/approvals/{kind}/{id}/{action}` | `action` is `approve`, `reject` or `withdraw` (section 13) |

## 43. Data quality and data issues: `/api/v1/quality`, `/api/v1/issues`

The checks a kind's contract declares, the data holds that stop official publishes, and the issues a failed check opens
([DATA_QUALITY.md](DATA_QUALITY.md)). Stability `preview`. Reading needs access to the kind; for a reader with limited, row-ruled or masked access
the answers leave out the sample keys and the masked figures. Acting needs a permission: `quality:run`, `quality:hold`, `quality:release` or
`issues:manage` (a token needs the scope `quality:write`). Errors: DRS-4091 to DRS-4094 (the table below).

| Method | Path | Does |
|---|---|---|
| `GET` | `/quality/state?kind=&date=` | a kind's date: `{kind, date, state}` with `state` one of `passed`, `warned`, `failed`, `held`, `checking`, `not-checked`, the counts and holds of the last run, and `fourEyes` (a release asks for approval) |
| `GET` | `/quality/results?kind=` | the results of each rule: `date`, or `from` and `to`, narrow them; `rule` picks one rule; `limit` (default 500) |
| `GET` | `/quality/rules?kind=` | the rules the contract declares and the ones its fields imply, each with its name, word, `on-fail` and the site's override |
| `POST` | `/quality/run` | `{kind, date}`: checks the date again (queued); answers `{kind, date, queued, state}` |
| `GET` | `/quality/holds` | the data holds: `kind` and `date` narrow them; `active=false` lists released ones too |
| `POST` | `/quality/holds` | `{kind, date, reason}`: places a data hold by hand |
| `DELETE` | `/quality/holds/{id}` | releases a data hold; the reason as `?reason=` or `{reason}`. With four-eyes on, asks for the release in Approvals (kind `data-hold`) |
| `GET` | `/issues` | the data issues the caller may open: `state`, `kind`, `mine=true` narrow them; `limit` (default 200) |
| `GET` | `/issues/{id}` | one issue with its history |
| `POST` | `/issues` | `{pack, kind, date, rule?, title, severity?}`: opens an issue by hand |
| `POST` | `/issues/{id}/{action}` | `acknowledge`, `assign` (`{user}`), `resolve`, `waive` (`{reason, until?}`) or `reopen` (`{reason}`) |

## Error code table

The complete list (from `ErrorCode` in `drishti-api`). The first digit groups them: 1 sources and data,
2 Sutras and expressions, 3 inference, 4 engine, 5 API, 6 identity, 7 collaboration. Codes are never reused.
This is the one table of every code, its HTTP status and its meaning; [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#22-error-codes) adds the cause
and the fix for the codes that need more than the meaning.

| Code | HTTP | Name (`title`) | When you see it |
|---|---|---|---|
| DRS-1001 | 404 | entity not found | no source holds that entity. When the kind's routed connector is off and others serve the kind, the message names the ones asked and the one that is off (`… (asked reference-store; world-economy, which kind 'economy' is routed to, is disabled)`): the id may live in the connector that is off |
| DRS-1002 | 404 | no source for kind | no source serves that kind. "connector news-feed-store is disabled (kind 'news' is routed to it)": nothing else serves the kind on this server. For the news-and-markets pack, build the snapshot store (`drishti.py lake demo --only news-and-markets`): the kind is then read from `news-store`, and what it lacks is `DRS-1001` naming it (a name outside the feed's list is not held until it is added to the feed's scope). Or run the feed (`feed run news-and-markets`); its store is on as shipped (`DRISHTI_NEWS_FEED_ENABLED`) |
| DRS-1003 | 502 | source failed | the source answered with an error, could not be reached, or holds the data but cannot read it; `detail` names the connector (`DRS-1003 world-economy failed reading economy/ECON-CAN`) and, when the connector says what to do, why (`…: economy 2026-09-30 cannot be read: the native Delta engine does not decompress BROTLI Parquet pages …`). The next connector is not asked: another store's data is never shown in place of a failing store's |
| DRS-1004 | 504 | source timeout | the source took longer than `drishti.sources.fetch-timeout` (default 10 s) |
| DRS-1005 | 422 | invalid json | a document (e.g. sample JSON pasted into Studio) is not valid JSON or not an object |
| DRS-1006 | 500 | plugin load failed | a connector plugin could not be loaded (see `/sources` → `failures`) |
| DRS-1007 | 400 | no time travel | `knownAt` asked of a dated store that keeps no earlier versions (only Delta Lake and Iceberg do); `detail` names the connector (`DRS-1007 recent-files keeps no earlier versions, so a read 'as known at' an instant cannot be answered from it …`). Today's data is never shown in its place; a structured search names it in `failed` and is `partial` |
| DRS-1011 | 404 | connector not configured | a kind is routed to a connector that has no file in the connector folder; the pack loads, the kind does not; create it in Admin → Connectors or `drishti.py connector apply` |
| DRS-1012 | 404 | history not kept | history queries: the kind keeps no daily history here (`history: {enabled: false}` for it in its pack, `drishti.history.enabled` off, or every connector of the kind holds today's data only and the pack declares no embedded `series:`) |
| DRS-1013 | 404 | history: no data | the entity exists but has no data in the range asked; widen the range or move the date box |
| DRS-1014 | 504 | history timeout | no day of the range was read within `drishti.history.timeout`, or `max-concurrent` history requests were running; when some days were read the answer is `200` with `partial: true` and the others in `problems` |
| DRS-1016 | 403 | command off | an administrator turned the command off (Functions, `FUNC`, as an administrator; [ADMIN_GUIDE.md (Functions)](ADMIN_GUIDE.md#20-functions-func-every-command-and-turning-one-on-or-off)): its page, its view and search endpoints, the typed command, exports, BI reads of its kind and the compute ask answer this, with `command`, `kind` and `since` in the problem; nothing of its data is sent. Ask an administrator to turn it on |
| DRS-1020 | 404 | engine off | a compute engine is not running on this server and no other server of the cluster runs it ([ADMIN_GUIDE.md section 21](ADMIN_GUIDE.md#21-compute-engines-on-or-off)): every endpoint of its API (for example `/admin/lakes/memory`) answers this with `engine` in the problem; in a cluster a node that runs it answers instead. An administrator turns it on in Admin → Engines |
| DRS-1021 | 409 | engine dependency | an engine change refused by a dependency: turning on an engine whose need is off on this server, or off one a running engine needs; the words name both. Turn them together (`withNeeds`, `withDependents`) |
| DRS-1022 | 503 | engine blocked | logged at start, never answered: an engine on in its file was not started because an engine it needs is off; Admin → Engines and Health show it `blocked` with the reason |
| DRS-1024 | 503 | engine preparing | an engine is preparing the date asked (its session is opening, or the date is being prepared at start or after a load): `busy: true`, `title` ("Preparing 2026-09-30"), `because` (the stage), `retryAfterSeconds` and `Retry-After`; pages show the busy message and ask again by itself |
| DRS-1025 | 404 | module off | the module of this path is not on here: not installed, not licensed or switched off (`config/modules/<module>.yaml`, `DRISHTI_MODULES_<MODULE>_ENABLED`, `POST /api/v1/admin/modules`; [ADMIN_GUIDE.md section 22](ADMIN_GUIDE.md#22-modules-on-or-off)); its API, new and old paths, answers in words, never 403. Everything under the `api.prefix` the module's manifest declares answers so, whether the module is installed and off or only offered and not installed ("the <id> module is off on this site: ask an administrator to turn it on"); a path under that prefix that the platform itself serves (for example the model-query and run facades under `/api/v1/bi/`) keeps working |
| DRS-1026 | 404 | function off | the function (command word) behind this path is off here: its module is off or an administrator switched it off (Admin → Functions) |
| DRS-1027 | 403 | function not allowed | the person may not use this function (there are no per-person grants or denials: every person may use every function that is on) |
| DRS-1029 | 422 | binding refused | a data binding was refused (Admin → Data bindings, `config/bindings.yaml`): a computed kind, a connector no file defines, a host or credential in the binding, or demo and real mixed (a proposer approving their own change is DRS-2007, four eyes) |
| DRS-1030 | 422 | placement refused | a module placement was refused (`config/placement.yaml`, Admin → Cluster → Modules): a heavy part over its max-nodes or on every node without `allow-all: true`, a part the module does not declare, a module built into the server, a file that does not read |
| DRS-1031 | 409 | placement plan stale | the cluster changed since the plan (a member or its labels, a module, the placement): plan again |
| DRS-1041 | — | pack not found | a pack the server or a command names is in no layer: the site (deployed packs, then `config/packs`), the modules that are on, the kernel's packs; the words name every folder looked in (Admin → Health) |
| DRS-1042 | — | pack name held twice | a site folder has a shipped pack's name without `replaces:`, two site folders or two modules that are on hold one name: the shipped pack is read (or neither, for two of a kind) and the folders are listed (Admin → Health) |
| DRS-1044 | — | module resource name held twice | a lens, home, feed, lake, BI, table or report file of one name is in two layers (the site, the modules that are on, the release): the shipped file is read and the other is not; a site changes a module's file through the override folder (`drishti.overrides.dir`). The start log and Admin → Health (`moduleResources`) give both paths and the upgrade report: each site copy is *identical: safe to delete* or *different: move to the override folder*. Engine files are not affected: they merge, module default then site, key over key |
| DRS-1043 | — | pack's module off | the pack belongs to a module that is off: switch it on in Admin → Modules; the pack is not loaded and says so |
| DRS-1045 | — | connector template twice | two modules that are on declare a connector template of one name: neither is used; remove one declaration (Admin → Health) |
| DRS-1046 | — | connector file not used | a site connector file says `template: <owner>` and that template is not here (its module is off or removed): the file is listed, never run on its own |
| DRS-1048 | — | inbox rules unreadable | a module's `dataload.yaml` cannot be read: its files are not matched by the inbox until it is fixed (Admin → Health) |
| DRS-1035 | 409 | needs data | a function that is installed and on but whose required data no source serves (`EXP needs data: profile-path is not bound; ask your data administrator`): its API answers this with the need and `function`; its console page is the needs-data page (200, links to Admin → Data bindings and Help) and the command line says the same words. Binding the data turns it on; never 404 |
| DRS-1036 | 409 | lifecycle refused | a transition the component's state does not allow (resume of one that is not suspended, suspend of one that is not running); nothing was changed ([LIFECYCLE.md](../architecture/LIFECYCLE.md)) |
| DRS-1037 | 503 | component suspended | a suspended module, pack or connector answers no new request until it is resumed; its state and caches are kept |
| DRS-1038 | 409 | release folder read only | a site file or an Admin change would be written inside the release folder; it goes to the site folder (`drishti.site.dir`). Nothing was written |
| DRS-1039 | 500 | module fault | a call into a module's code ended with an error of the Java runtime (a class that does not link, a stack overflow): this call failed and the module call guard counted it ([MICROKERNEL.md](../architecture/MICROKERNEL.md)) |
| DRS-1050 | 503 | module failed | a surface of a loaded module (its routes, kinds, functions, extensions) was taken out by the module call guard after repeated faults or an error of the virtual machine: its calls are refused until the cool-down has passed, then one call is tried |
| DRS-1033 | 409 | module set on a cluster | a module is added or removed while the server runs, asked of a cluster (more than one member): refused, nothing changed; every node keeps the set it started with: stop the cluster, change the module folder on every node and start it again |
| DRS-1032 | 503 | module part unavailable | a module part runs on no node that is up (or is not placed at all, or a forwarded request reached a node it is not placed on); it is never run on an unplaced node |
| DRS-1017 | 403 | edition pack refused | the server's edition lists its packs with allow-only ([ADMIN_GUIDE.md section 12](ADMIN_GUIDE.md#12-what-a-lens-is)): Admin → Packs load, Deploy archive (a failed check) and the registry install refuse any other pack. Add the pack to the edition's packs, or set `drishti.edition-spec.packs.allow-only=false` |
| DRS-1015 | 503 | connector restarting | the connector the kind is routed to is being restarted (its file changed, a retry) and was not back within 30 s; a read waits that long for it (and for any connector of the kind being restarted) before answering; try again |
| DRS-2001 | 422 | sutra parse | the Sutra text cannot be parsed |
| DRS-2002 | 422 | sutra invalid | the Sutra parsed but has problems (listed in `problems`) |
| DRS-2003 | 404 | sutra not found | no Sutra with that name and version |
| DRS-2004, DRS-2009–DRS-2012, DRS-2020–DRS-2039 | — | — | a Sutra file failed a check: each code is explained in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#problem-codes) |
| DRS-2005 | 404 | proposal not found | no Sutra proposal with that id |
| DRS-2006 | 409 | proposal conflict | the proposal was already decided, or the live Sutra changed after it was proposed |
| DRS-2007 | 403 | four eyes | the author may not approve their own proposal |
| DRS-2032 | — | — | a Sutra file could not be read at all (the log has the stack trace); the rest load |
| DRS-2033 | — | — | a Sutra's YAML has a key written twice, a second document or a tag |
| DRS-2040–DRS-2044 | — | — | a pack's `config/about.yaml` has a problem (unknown key or bad version, kind not in the pack's lineage, a template that does not compile, `use` with no vocabulary entry, a text over the cap); listed by `GET /api/v1/sutras/problems` as `<pack>/about.yaml`; the entry is left out and the page is unaffected; see [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#problem-codes) |
| DRS-2045–DRS-2047 | — | — | `sutra lint` help warnings (not load errors): a Sutra binds `F1`, an about `panels.<id>` matches no panel, a shown field has no glossary entry; `--strict` fails the run on them |
| DRS-2048 | — | — | a shared panel block cannot be used: `use:` names no block or version, `with:` names a parameter the block does not declare, a block uses another block (only a fragment may, at pinned versions, at most 3 deep, without a cycle), or a block file is misnamed ([Shared panel blocks](RACHANA_REFERENCE.md#shared-panel-blocks-use)) |
| DRS-2055 | — | — | a fragment's `doc:` docstring is missing or incomplete (summary, description, every parameter with type, default and meaning, emits, expects, examples, since; a composite's `uses`): the fragment is not loaded and its uses fail with `DRS-2048`. For a Sutra or an older block it is a warning only (`sutra lint --docs` prints it, never fails on it) ([Fragments and docstrings](BUILD_GUIDE.md)) |
| DRS-2056 | — | — | a child panel nested more than 3 deep (screen, child, grandchild at most); flatten the screen: move the deepest children up a level |
| DRS-2057 | — | — | an event or source reference is wrong: a panel named in `@panel.event` or a `source:` that does not exist, a cycle, a panel called `parent`, or a trigger not yet supported; fix the panel name or the event; `sutra lint` names the panel and line |
| DRS-2058 | — | — | a panel's `form:` does not read: an unknown key, a field type, a `step` or `key` naming nothing, a rule reading a field the form does not have, a pattern that does not compile; the message names the key; see [ADMIN_GUIDE.md › 28 Write-back and approvals](ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run) |
| DRS-2059 | — | — | a Sutra's `layout:` does not read: an unknown key, columns that are not the 12-unit grid, a panel placed in an area or section the picture does not have; fix the name in `layout.areas` or `layout.sections`; [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#layout-the-grid-areas-split-tabs-sections) |
| DRS-2060 | 422 | form invalid | A search form (the `form:` section of a pack, or a design's Form tab) is not valid YAML or names a field path, type or operator wrongly; the message says which field and what is allowed |
| DRS-2061 | 422 | history invalid | a pack's `history:` block names a shape, chart field, headline or limit wrongly; `sutra lint` and the deploy check list each problem |
| DRS-2101 | 422 | el syntax | a Rachana-EL expression does not parse (alert rules, Sutra expressions, search conditions) |
| DRS-2102 | 422 | el eval | a Rachana-EL expression failed while evaluating |
| DRS-3001 | 500 | inference failed | reserved: the code exists, but nothing raises it (a document with no Sutra is laid out by inference, which does not fail) |
| DRS-4001 | 400 | command unknown | the command line text cannot be read |
| DRS-4002 | 500 | view failed | building a view failed unexpectedly (the server log has the stack trace) |
| DRS-4003 | 400 | bad business date | unreadable, in the future, or before the history window |
| DRS-4004 | 400 | bad search | a structured search cannot be read (`detail` says where), names a field the kind does not have, or has a `limit` outside 1 to 1000 |
| DRS-4006 | 404 | no such panel | `?panel=` of `/views/{kind}/{id}/explain` names no panel of the view |
| DRS-4007 | 404 | ask off | *Ask about this page* is switched off, globally or for the page's pack (`drishti.explain.ask.enabled`, `packs`); the box is then not drawn |
| DRS-4008 | 502 / 504 | ask failed | *Ask*: the model endpoint failed, is not configured, answered something unreadable (`502`) or took longer than `drishti.explain.ask.timeout` (`504`); the server log (`drishti.ask`) says which, never the key or the prompt |
| DRS-4009 | 429 | ask rate limited | *Ask*: more questions than `per-user-per-minute` or `per-user-per-day`; wait and ask again |
| DRS-4010 | 400 | regex refused | A regular expression the search refuses (`matches`, the form's *matches regex*): longer than 200 characters, too large once expanded, or using back-references, look-around, atomic groups, possessive quantifiers or `\b`. The message says which; rewrite the pattern with classes, groups, alternation and `* + ? {n,m}` |
| DRS-4011 | 408 | regex timeout | A regular expression ran longer than `drishti.search.regex.timeout-ms` (50) on a single value; simplify it or anchor it with `^` |
| DRS-4015 | 404 | AI off | the AI layer or the MCP client is switched off (`drishti.ai.enabled`, `drishti.mcp.enabled`); [ADMIN_GUIDE.md section 27](ADMIN_GUIDE.md#27-ai-model-providers-and-mcp-servers) |
| DRS-4016 | 502 / 504 | AI call failed | the provider or MCP server failed (502) or did not answer in time (504); the message never carries a key or a prompt |
| DRS-4017 | 429 | AI rate limited | over a per-user rate or cost limit of the AI policy |
| DRS-4018 | 403 | AI policy | the AI policy refuses the call for this user, role or feature |
| DRS-4019 | 404 | AI not found | no such model, provider, MCP server or tool |
| DRS-4020 | 422 | AI answer unusable | BI with AI: the model's draft did not pass the report check (after one repair), or its answer is not a query; nothing was changed ([README.md](rupaka/README.md)) |
| DRS-4021 | 400 | history range too large | more business days than `max-days` (the kind's `history.<kind>.max-days`, else `drishti.history.max-days`, 366) |
| DRS-4022 | 400 | history bad range | history queries: the range cannot be read: `TO` before `FROM`, a `FROM` in the future, an unreadable date or range. Use `30`, `30D`, `2W`, `3M`, `1Y`, `YTD`, `MTD`, `QTD` or `FROM yyyy-mm-dd [TO yyyy-mm-dd]` |
| DRS-4023 | 404 | edition command hidden | the server's edition (or the person's lens, header `X-Drishti-Lens`) hides the command: typed (`POST /api/v1/command`), its entity page (`/api/v1/views/{kind}/{id}`) or search; it is also left out of FUNC (`/api/v1/functions`) and the type-ahead. Its kind stays readable by the engines. `FUNC` lists what you can use. The console's `/api/view` and the embed API v2 add `fix`, naming the lens or edition plainly ("You are inside the Drishti World lens, which does not include funds: leave the lens (Views → Leave) or choose an entity it shows"), and `/api/view` the person's `lens` |
| DRS-4040 | — | — | the console: Admin → Connectors → template updates was asked an action it does not have (HTTP 404); only the actions on the page exist |
| DRS-4091 | 409 | data hold publish refused | an official result of a date is not published while one of its input kinds is under a data hold, or is still being checked; the words name the hold and who can release it (DATA_QUALITY.md) |
| DRS-4092 | 409 | data hold refused | a data hold cannot be placed or released as asked: no reason, already released, or with four-eyes on, the person who placed it asked to release it |
| DRS-4093 | 409 | issue state refused | an issue cannot move to the state asked from the state it is in (open, acknowledged, resolved, waived) |
| DRS-4094 | 409 | quality run refused | a check cannot run as asked: the kind has no rules, the kind or date is unknown, or the same kind and date is already being checked |
| DRS-5001 | 400 | bad request | an invalid argument or body; a path not written plainly (`;`, a needless `%`-escape, a dot or empty segment); also "too many live streams on this server" |
| DRS-5002 | 403 | forbidden | the caller lacks the role, the pack is not active for them, or the feature is off |
| DRS-5003 | — | — | raised by the console only: it cannot reach the server, a live stream was refused, or a browser is over its live-subscription limit |
| DRS-5005 | 413 | too large | builder samples over `drishti.builder.max-samples`, `max-file-mb`, `max-total-mb` or `max-depth`; any `/api/v1/builder/**` request body over `max-total-mb` (answered before the body is read: `detail` gives the size and the limit, the connection is not reset; `drishti.http.request-limits`, `server.tomcat.max-swallow-size`); designs over `drishti.builder.designs.*` (`detail` names the limit and the file) |
| DRS-5004 | 404 | cache not found | no cache by that name (cache purge) |
| DRS-5006 | 404 | design not found | no such Build design, or it is not yours (a design is only ever reachable by its owner) |
| DRS-5007 | 409 | stale revision | an edit built on an older revision of a design (reload it, then edit again), or an undo/redo with nothing to move to (HTTP 409) |
| DRS-5008 | 409 | push refused | Admin → Data loads → Upload or `drishti.py dataload ready`: a check refused the file, a replace of rows already in the table was not ticked, or a file of that name is already waiting in the inbox |
| DRS-5010 | 401 | unauthenticated | missing, bad or expired bearer token |
| DRS-5011 | 404 | load pack not found | a data-load call named a pack that is not loaded (or one the caller may open nothing of): see [DATA_GUIDE.md](DATA_GUIDE.md#12-troubleshooting) |
| DRS-5012 | 422 | load kind unknown | a data-load call named a kind the pack does not own (the message lists its kinds) |
| DRS-5020–DRS-5024 | — | — | one operation of a Build edit was refused (listed in `problems` with its index): malformed, no such panel, option not accepted, bad value, text not editable in place |
| DRS-5025 | — | — | a step could not be replayed when a design was rebased onto a newer version of its base (listed in `problems` with the step and why) |
| DRS-5601 | 401 | Flight: no token | Arrow Flight ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)): no token, a token unknown, expired or revoked, an account disabled, or a browser session (never accepted); send `authorization: Bearer <API token>` (or Basic with the token as the password) |
| DRS-5602 | 403 | Flight: scope | the token lacks `data:read` (or `data:read:<domain>` for the domain asked), the person may not read the kind, model or measure, or a token that is not an application's names an on-behalf-of person |
| DRS-5603 | 400 | Flight: bad request | the ticket or descriptor is not a request Drishti reads: not JSON, an unknown form, a kind, model, measure or lake table that is not there, a bad date or filter line ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)) |
| DRS-5604 | 429 | Flight: rows limit | the read passed the rows limit of the person's role; whole batches before it were sent; narrow the request or read it in parts |
| DRS-5605 | 429 | Flight: bytes limit | the read passed the bytes limit of the person's role |
| DRS-5606 | 504 | Flight: time limit | the read ran past the time limit of the person's role, or the client did not take the next batch in time |
| DRS-5607 | 503 | Flight: memory | the read passed its Arrow memory cap (per read, or the node's total); fewer columns or a narrower scope |
| DRS-5608 | 421 | Flight: not here | no node of a part answered, or this node does not hold the part; ask GetFlightInfo again |
| DRS-5609 | 410 | Flight: resume gone | a stream's resume point is older than the node can send from; read a snapshot, then subscribe again |
| DRS-5610 | 409 | Flight: stopped | an administrator stopped the stream (Admin → Data out) |
| DRS-5611 | 400 | Flight: ticket released | a mapped-file hand-over ticket was redeemed through Flight and its hold released: the normal end of a mapped hand-over, not a refusal |
| DRS-5031 | 422 | connector invalid | a connector file or body is not valid: bad name, unknown plugin or top-level key, missing required setting, wrong type, a `name:` that is not the file name, or a credential that is not an `${ENV_VAR}` or `file:` reference; `detail` names the setting |
| DRS-5032 | 409 | connector conflict | a connector change conflicts (HTTP 409): the version you read is stale (reload and apply again), a file of that name exists and no `If-Match` was sent, or the change switches off or deletes a connector packs use (repeat with `confirm=true`/`--confirm` once you have read who uses it), or you tried to delete a connector a pack's template names (reset or disable it) |
| DRS-5033 | 404 | no such connector | no connector of that name (a file, a pack template or the server's configuration) |
| DRS-5034 | 422 | connector shape not usable | a read connector's `where`, `set` or `map` cannot be used (not a predicate; a map file missing, unreadable or wrong): the connector is refused at load, the reason on Admin → Connectors |
| DRS-5040 | 404 | artifact not found | Admin → Artifacts: no such installed pack, connector or BI file, or no such archive |
| DRS-5041 | 409 | artifact in use | an uninstall (or switching a pack off) was refused because other things depend on it (HTTP 409): the answer lists them. Disable it instead, or tick *Also disable or uninstall what depends on it* and type the name ([OPERATIONS_GUIDE.md section 10.2](OPERATIONS_GUIDE.md#102-disable-uninstall-restore)) |
| DRS-5042 | 409 | artifact conflict | a restore or a BI upload found an artifact of that name already there (HTTP 409): open it to compare, then choose *replace* (the one in the way is archived first) |
| DRS-5043 | 422 | name not typed | a destructive step needs the artifact's name typed (HTTP 422): uninstall with dependants, replace, delete an archive for good |
| DRS-5044 | 422 | artifact invalid | the action does not apply (HTTP 422): a connector a pack's template names (disable or reset it), a pack named in `drishti.packs.enabled` (take it out of the setting, or disable it), a connector with no file (it comes from `application.yaml`), or an uploaded BI file that is not valid (the problems are listed) |
| DRS-5050 | 404 | net off | Drishti*net is off on this node (HTTP 404): its `config/net/node.yaml` does not say `enabled: true`, or the node left (Admin → Cluster → Rejoin). See [Drishti*net](OPERATIONS_GUIDE.md#2112-drishtinet) |
| DRS-5051 | 401 | net refused | a call between nodes was refused (HTTP 401): no cluster credential, a bad signature (another key), signed more than 60 s away from this node's clock, or an on-behalf-of token that is expired, for another node or not signed with the key. Admin → Cluster lists each refusal with the address and the reason |
| DRS-5052 | 502 | net peer failed | the node a request was forwarded to failed or answered something that is not an answer (HTTP 502); the next node was tried once. For a screen's clicks: the node holding the reader's selections went away (*your selections were reset ... pick again*) |
| DRS-5053 | 504 | net peer timeout | the node a request was forwarded to did not answer within `routing.yaml`'s `forward-timeout` (HTTP 504) |
| DRS-5054 | 403 | net not reachable | the caller's roles may not reach that node (`access.yaml`), or the node is drained and takes no forwarded work (HTTP 403 or 503) |
| DRS-5055 | 409 | net file refused | a file of `config/net/` was not written (HTTP 409): it changed since you read it (read it again), or it has an error (the problems are listed, with their lines) |
| DRS-5056 | 400 | net bad request | a Drishti*net management request that cannot be done (HTTP 400): an unknown member, removing a member that is alive or suspect, a seed that is not `host:port` or an address, a file that is not one of `config/net/` |
| DRS-5057 | 409 | content conflict | content conflict (HTTP 409): the item (a Design) was changed by another node or tab since you read it, or it already exists. Reload and make the change again (docs/architecture/DATA_ARCHITECTURE.md) |
| DRS-5058 | 400 | content bad key | a content-store key that is not valid (HTTP 400): empty, too long, a `..` segment or control characters |
| DRS-5059 | 503 | content unavailable | the content store could not be reached (HTTP 503): its database, bucket or shared folder failed; see the server log and `config/store/store.yaml` |
| DRS-5060 | 409 | lake maintenance conflict | a maintenance run is already going on that lake, or the schedule's name is taken on it (HTTP 409): wait for the run or cancel it; pick another name |
| DRS-5061 | 404 | lake maintenance not found | no such maintenance run or no such schedule on that lake (HTTP 404; a run is kept in memory, the newest 20, until the server restarts) |
| DRS-5062 | 503 | lake maintenance off | lake maintenance is off on this node (HTTP 503): the installation's tools folder (`drishti.home`) or a usable Python (`drishti.python`) is missing; the message says which. Nothing else is affected |
| DRS-5219 | 403 | memory only | the data is held in memory only by contract (a connector whose lake is at `mem://`, [IN_MEMORY_LAKE_GUIDE.md](stores/memory.md)) and this place would keep it: a scheduled report, a share's picture or e-mail, a note copying its values, an Ask about the page; nothing was written; the message names the data and its contract; a download is allowed (audited) |
| DRS-5701 | 400 | pivot: bad view | the pivot engine cannot answer the view: an unknown source field or function, a field twice, a grouping a field's type does not take, a sort or show-as it does not know ([README.md](rupaka/README.md)) |
| DRS-5702 | 422 | pivot: too many cells | the view has more visible cells (totals included) than `drishti.pivot.max-cells` (or `max-holistic-cells`), with the count; or a table has more rows than `stage-max-rows`; or an xlsx export more rows than `export.xlsx-max-rows`; never cut short |
| DRS-5703 | 404 | pivot off | the pivot engine is switched off on this server (`drishti.engines.pivot.enabled`) or the edition has no `PIVOT` |
| DRS-5704 | 404 | pivot: not found | a saved pivot view, a provenance id, a cell reference's view or a source that is not there, or not shared with the caller |
| DRS-5705 | 403 | pivot: masked | a field masked for the caller asked as a dimension, a measure's input or a filter (masks apply before aggregation) |
| DRS-5710 | 400 | pivot: function invalid | a custom function refused as written: its definition, code, inputs, kind or name ([PIVOT.md section 19](rupaka/PIVOT.md#19-custom-functions)) |
| DRS-5711 | 422 | pivot: harness failed | a custom function whose harness did not pass (split-and-merge differs from one pass, not deterministic, too slow, too large): not saved, with the first failure |
| DRS-5712 | 403 | pivot: approval | the author approving their own function, someone who is not an approver, a function not approved for the caller, a plug-in jar changed since its approval |
| DRS-5713 | 404 | pivot: function language off | the function's language is switched off on this server (Python and Java plug-ins as shipped), or Python asked to read memory-only data |
| DRS-5714 | 422 | pivot: function limit | a custom function past a limit: a state over its bound, a call over its time (its worker stopped), every worker busy |
| DRS-5715 | 403 | pivot: official | a custom function in an official run, report or sign-off, or named as an official measure |
| DRS-5716 | 400 | pivot: explain | an explanation or a what-if the engine cannot make as asked (no `by`, a cell that already fixes it, an empty overlay) |
| DRS-5720 | 504 | pivot: a node's share missing | a view computed across the cluster where a node's share had no answer by `drishti.pivot.cluster.deadline-seconds` and no other node could answer it: no figure is shown, never one from the other nodes alone |
| DRS-5721 | 422 | pivot: live | a live pivot refused or ended: live pivots off (`drishti.pivot.live.enabled`), the caller's or the server's live views at their most (`drishti.pivot.live.max-per-person`, `drishti.pivot.live.max-total`), over `drishti.pivot.live.max-cells`, an exact live view estimated over `drishti.pivot.live.max-rows`, a view pinned to a past version (`asOf`) |
| DRS-5722 | 400 | pivot: comment | a cell comment refused: empty or over 2,000 characters, a dimension or measure not of the view, an Others cell, a change by someone who is neither its author nor the view's owner, a view at 1,000 comments |
| DRS-9201 | 503 | Compute off | compute is off on this server (HTTP 503): `compute.enabled` in `config/compute/compute.yaml` ([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#151-switch-it-on)) |
| DRS-9202 | 409 | Compute refused | a compute request or decision refused before any work (HTTP 409): an unknown pool, requirements waiting for approval or rejected, an environment approved but not built, or four eyes (the person who asked cannot approve); the message says which ([OPERATIONS_GUIDE.md › Compute workers, section 15.5](OPERATIONS_GUIDE.md#155-admin--python-workers-reactive-connectors-and-when-something-is-wrong)) |
| DRS-9203 | 429 | Compute busy | The pool's queue for the request's class is full |
| DRS-9204 | 504 | Compute timeout | a computation passed its time budget and was stopped (HTTP 504): the pool's `timeout` (or `timeout-batch`), waiting for a worker included |
| DRS-9205 | 502 | Compute failed | a computation failed (HTTP 502): it crashed, passed its CPU or memory limit, the sandbox refused something (a socket, a process, a write outside its scratch folder), or the engine refused in words; for any other failure the traceback is in the server's log under the request id |
| DRS-9206 | 404 | Compute not found | no such compute approval request, or no such computation waiting or running on this node (HTTP 404) |
| DRS-9301 | 403 | Editing is off | write-back is off on this server: an administrator sets `edit.enabled: true` in `config/edit/edit.yaml` (or `DRISHTI_EDIT_ENABLED=true`) and restarts (HTTP 403) |
| DRS-9302 | 403 | Edit refused | a change was refused; the message says why: no Sutra's form with `save:` names the field, it is masked or read-only for you, a role is missing (the edit power, the field's roles, `restate` for a past date, `override` for Apply mine anyway), a reason is required, you tried to approve your own change, or a source command is not usable (its connector's writes are off or refused at load: Admin → Edits) (HTTP 403) |
| DRS-9303 | 409 | Edit conflict | the change is no longer awaiting approval (someone decided first), or the fields moved since you opened the record: reopen it and edit again (HTTP 409) |
| DRS-9304 | 503 | Edit lane busy | The record's lane is full (`lanes.max-lane-depth`): try again in a moment; your draft is kept |
| DRS-9305 | 404 | Change not found | no such change id (HTTP 404) |
| DRS-9306 | 503 | Edits paused | edits are paused: the edit primary named by `edit.primary` is not reachable, or the cluster has no shared edit log (use PostgreSQL for the server's database, or name an edit primary); reading is not affected (HTTP 503) |
| DRS-9307 | 422 | Live table declaration invalid | a live table's declaration (`blotters/*.live.yaml`) was set aside at load: its shape, a format not in `formats.yaml`, a field not in the kind's data contract, or an editable form that names no save. Admin lists why for administrators; asking for the set answers this code (HTTP 422) |
| DRS-9308 | 409 | No write path | a change to a record cannot be sent: no connector that serves its kind (for its source system) offers writes; switch on the source module's live connector or bind one in Admin → Data bindings (write) |
| DRS-9309 | 409 | Several write paths | the kind has more than one write path and the record names no source system: name one in Admin → Data bindings (write) |
| DRS-9501 | 503 | Busy: sign-in waits | busy protection: the server is very short of memory (after clean-up, over `drishti.admission.memory-refuse-sign-in`, 92%), so a new sign-in waits; people signed in keep working. `Retry-After` says when to try again; the body carries `busy`, `title`, `because`, `retryAfterSeconds` ([OPERATIONS_GUIDE.md section 14.7](OPERATIONS_GUIDE.md#147-busy-protection-refuse-politely-never-fall-over)) |
| DRS-9502 | 503 | Busy: a date waits | busy protection: an engine's date not yet open cannot be opened just yet (memory, that engine's loads full, the open dates over their safety net, request handlers, disk); dates already open keep answering; `Retry-After` |
| DRS-9503 | 503 | Busy: a download waits | busy protection: an Export data download did not start (memory, request handlers, disk); nothing was sent; `Retry-After` |
| DRS-9504 | 503 | Busy: a BI run waits | busy protection: a BI run (or asking a run again) did not start (memory, request handlers); `Retry-After` |
| DRS-9505 | 503 | Busy: a bulk load waits | busy protection: a bulk load of a pack's data did not start (memory, request handlers, disk); nothing was read or written; `Retry-After` |
| DRS-9506 | 503 | Busy: a Flight read waits | busy protection: an Arrow Flight read did not start (memory, request handlers); nothing was sent; retry after the seconds the refusal names |
| DRS-9507 | 503 | Busy: a pivot waits | busy protection: a pivot view of more cells than `drishti.pivot.busy-cells` did not open its deeper levels; `Retry-After` |
| DRS-6001 | 404 | user not found | no such user |
| DRS-6002 | 409 | user exists | a user with that name already exists |
| DRS-6003 | 422 | weak password | the password does not meet the password rules |
| DRS-6004 | 401 | bad credentials | wrong user name or password, or single sign-on refused |
| DRS-6005 | 423 | account locked | too many failed sign-ins; locked for a while |
| DRS-6006 | 409 | last admin | the change would leave no enabled administrator |
| DRS-6007 | 422 | invalid user | a user record is invalid (for example an unknown pack) |
| DRS-6008 | 404 | role not found | no such role |
| DRS-6009 | 409 | role in use | the role is held by a user; take it away from them first |
| DRS-6010 | 403 | password change due | (console) the user must choose a new password on My account before anything else |
| DRS-6011 | 500 | mask matches nothing | a start-up warning in the server log, not an answer: a `drishti.security.redact` entry names no field of the loaded packs' samples, so it masks nothing. Write the field as the data spells it (masks match in any case and convention) or remove the entry; Admin → Health lists such entries under `masksMatchingNothing` |
| DRS-7001 | 404 | share not found | no share with that id, or you are not its sender, a recipient it reached, or `compliance` (never a 403: the share's existence is not revealed) |
| DRS-7002 | 422 | bad recipients | a share had no recipient, or named someone you cannot address: an unknown user, one who uses none of your packs, a role that is not mentionable (HTTP 422). Search the picker for the name |
| DRS-7003 | 429 | collab rate limited | over `limits.shares-per-minute`, `shares-per-day` or `directory-per-minute`; `Retry-After` says when to try again |
| DRS-7004 | 403 | sharing off | sharing is off: `drishti.collab.enabled`, or `drishti.collab.packs.<pack>.share-enabled: false` for that kind's pack (HTTP 403) |
| DRS-7005 | 404 | thread not found | no thread, or not visible to you (the thread follows the right to open its entity, and a panel's gate kind) |
| DRS-7006 | 404 | comment not found | no comment, or not visible to you |
| DRS-7007 | 409 | thread locked | the thread is locked by an administrator; ask for it to be unlocked, or start a new thread (HTTP 409) |
| DRS-7008 | 403 | not editable | a comment can be edited only by its author and only within `drishti.collab.threads.edit-window` (default 15 minutes); after that, retract it and write another (HTTP 403) |
| DRS-7009 | 409 | stale comment | someone changed the comment since you opened it; reload it and edit again (HTTP 409) |
| DRS-7010 | 423 | on hold | `DELETE /admin/collab/threads/{id}` of a thread a legal hold covers (HTTP 423); release the hold (`DELETE /admin/collab/holds/{id}`, compliance role) first |
| DRS-7011 | 422 | text refused | the note or comment was refused: empty, over `share.max-text`, matches `text.deny-patterns`, holds the value of a masked field under `on-masked-copy: reject`, or the page's generation is newer than the server's (HTTP 422). Reload the page and send again |
| DRS-7012 | 503 | mail unavailable | email was asked for but is off or unreachable (HTTP 503); the share can still be sent in Drishti only |
| DRS-7013 | 503 | bridge unavailable | a bridge test failed, or the bridge cannot post (HTTP 503): bridges off, its `url-env` variable unset, the URL not under `bridges.allow`, or the endpoint answered an error; the message says which |
| DRS-7014 | 404 | no such bridge | no bridge with that name in `drishti.collab.bridges.webhooks` (HTTP 404) |
| DRS-7015 | 403 | picture refused | a share asked for a picture where snapshots are off: `drishti.collab.snapshots.enabled` is `false`, or `drishti.collab.packs.<pack>.snapshots.enabled: false` for that kind's pack, or no recipient may open the view (HTTP 403) |
| DRS-7016 | 503 | picture failed | the picture took longer than `snapshots.timeout`, is larger than `snapshots.max-bytes`, or could not be drawn |
| DRS-8001 | 401 | embed token refused | an embedded-view call with a missing, malformed, expired or wrong-audience embed token, or embedding is off (`drishti.embed.enabled`) |
| DRS-8002 | 403 | origin not allowed | the request's `Origin` is not one of the host application's registered origins (HTTP 403), or the token endpoint was called from a browser. Register the exact origin (scheme, host, port) under the application, or call the token endpoint from the host's backend |
| DRS-8003 | 403 | host application refused | the host application is unknown or disabled on an embed call (`403`), or at the token endpoint (`401 invalid_client`) it is unknown or disabled or its secret or key is wrong; embedding off is `403` |
| DRS-8004 | 429 | embed rate limit | over the host application's or the user's call rate, or the application's token requests per minute; `Retry-After` says when |
| DRS-8005 | 400 / 403 | kind or report not allowed | the host application may not show this kind or report (HTTP 400): its `kinds` list leaves it out. Add the kind (`economy`) or the report (`report:<id>`, or `report:*` for every report) to the application in Admin → Embedding, or leave the list empty. A **403** with this code from the console says the report is not published: only a published report is embedded |
| DRS-8006 | 410 | embed contract gone | the element's contract version is no longer served (raised by the console, not the server) |
| DRS-9001 | 404 | BI not found | business intelligence: no such workspace, item or version, **or you may not know it exists** (HTTP 404). A workspace you do not belong to, an item outside its audience and another person's draft all answer this. Ask the owner to add you to the workspace or its audience |
| DRS-9002 | 403 | BI not allowed | Business intelligence: the caller lacks the BI power (`bi`, `bi-author`, `bi-steward`, `bi-admin`) or the workspace role the action needs; the detail says which |
| DRS-9003 | 422 | BI invalid | business intelligence: something you sent is not valid (HTTP 422): the body is not YAML or not a mapping, it is larger than `drishti.items.max-body-bytes`, a tag has a bad character, an audience role, user or pack does not exist, or a name or kind is wrong |
| DRS-9004 | 409 | BI conflict | business intelligence: the state forbids it (HTTP 409): the workspace id is taken, there is nothing new to publish, the item is proposed (withdraw it first), a personal workspace cannot publish or be shared (move the item to a shared workspace), the last admin cannot be removed, the workspace still holds items, or the item is shipped content (change the file in the BI folder) |
| DRS-9005 | 403 | BI four-eyes | business intelligence: four-eyes: you proposed it, so someone else must approve or reject it (HTTP 403); withdraw it instead of rejecting your own proposal. Switch off with `drishti.governance.four-eyes` |
| DRS-9006 | 403 | BI off | a part of business intelligence is switched off on this server (HTTP 403; Drishti SQL by `drishti.analytics.sql.enabled`, BI runs by `config/runs/runs.yaml`) |
| DRS-9007 | 409 | BI stale save | business intelligence: a stale save (HTTP 409): someone saved the item after you opened it. The designer offers **Reload theirs**, **Save mine as a copy** or **Overwrite with mine**; through the API, read the item again (its `etag`) or send the update without `baseEtag` to overwrite |
| DRS-9010 | 422 | Dataset invalid | The dataset YAML or one of its structures is not valid (the problem names the path of the key) |
| DRS-9011 | 422 | Dataset expression | a measure, calculated column or row rule does not parse, names a table or column the dataset does not have, aggregates where it must not (or does not where it must), uses an unknown function, or refers to measures in a circle (HTTP 422) |
| DRS-9012 | 422 | Dataset reference | a relationship, hierarchy, masked column, row rule or rollup points at a table or column that does not exist, or a rollup lists a measure it cannot hold (a distinct count, a percentile, a condition inside an aggregate) |
| DRS-9013 | 501 | Dataset not built | a Python measure named in a query: **not built** for SQL (HTTP 501 as a query; a warning for a stored Python measure). Time intelligence (`ytd`, `mtd`, `qtd`, `prior_period`, `same_period_last_year`, `running`) and the window functions (`lag`, `lead`, `rank`, `dense_rank`, `percent_rank`, `moving_*`, `cumulative`) are built; one with the wrong arguments is `DRS-9011` (it names what it needs: an `n` from 1 to 1000, an aggregate, a column), a window along a date that is not a field of the visual is `DRS-9020` (*needs that column as a field of the visual*), a window cannot be filtered on (`DRS-9020`) or asked with the measures of another fact table |
| DRS-9014 | 422 | Dataset composition | a composed dataset (`from:` / `join:`) names a source dataset, column, measure or join key that does not exist, joins keys of different types, or leaves a source unjoined (HTTP 422); the problem names the path ([README.md](rupaka/README.md)) |
| DRS-9015 | 422 | Dataset fan-out | an error on a composed dataset (a warning when the join says `allow-repeat: true`): a join repeats rows (many-to-many, or the source with one row per key is on the wrong end), so the measures of the repeated side add up too high; declare the `key:` of each source, group a source by the key alone, or put the unique source on the right |
| DRS-9016 | 422 | Dataset cycle | a dataset reads itself, directly or through the datasets it is composed of or derived from (HTTP 422): break the loop by taking the column from the underlying dataset |
| DRS-9017 | 422 | Derived dataset | a derived dataset has no `transform:` or no `inputs:`, or declares a column that is not a usable name or type (HTTP 422); as a warning: its columns are not known yet (declare `columns:`, or press Run the Transform now on its page) |
| DRS-9020 | 422 | Query invalid | a query names a field, measure, filter operator, value or date the dataset cannot take, or the model has no many-to-one path joining what it asks for (HTTP 422; a row rule's tables are joined into every query a reader runs, so a rule can make a question unanswerable: the message names it) |
| DRS-9021 | 403 | Query masked | a query filters on or sorts by a column masked for you, reads a `direct` table of a kind you may not open, or (a composed dataset) joins on a column that one of its sources masks for you (HTTP 403): a masked column holds one constant, so the join would match everything to everything |
| DRS-9022 | 413 | Query rows | the answer is over `drishti.analytics.query.max-rows` (or, as JSON, `json-max-rows`) (HTTP 413): group by less, filter, set a `limit`, or ask for Arrow |
| DRS-9023 | 413 | Query bytes | the Arrow answer is over `drishti.analytics.query.max-bytes` (HTTP 413) |
| DRS-9024 | 504 | Query timeout | the query ran longer than `drishti.analytics.query.timeout` and was cancelled (HTTP 504) |
| DRS-9025 | 429 | Query busy | Too many queries at once for the server (`max-concurrent`) or the user (`max-concurrent-per-user`) |
| DRS-9026 | 502 | Query source | a table's connector is not running (Admin, Connectors says why), or is not a SQL store for a `direct` table (HTTP 502) |
| DRS-9027 | 500 | Query engine | the analytic engine failed on the compiled query (HTTP 500); the message is DuckDB's. A BI author can add `?explain=true` to see the SQL |
| DRS-9028 | 413 | Query memory | the query needs more memory than the engine may use, even spilling to disk (`drishti.analytics.query.memory-limit`, HTTP 413): group by fewer fields, add a filter, or ask the model owner for a rollup |
| DRS-9029 | 413 | Query cost | The planner's estimate of rows read is over the query's budget (`options.budget.rows`, else its work class's); the message has the estimate and the fix (a date filter, a rollup) |
| DRS-9030 | 422 | Report invalid | The report YAML is malformed, or a key, id, grid position, filter or setting is not valid (the problem names the path of the key); publishing such a report is refused with it |
| DRS-9031 | 422 | Report reference | A field, measure, hierarchy, page, bookmark or slicer the report names does not exist in its dataset or in the report |
| DRS-9032 | 422 | Report visual | a visual is built wrongly (HTTP 422): a measure in a field well or a field in a measure well, a well the visual does not have, a required well left empty, more items than the well takes |
| DRS-9033 | 501 | Report not built | the report uses a visual type the grammar reserves and this server does not build (only `shape`; the message lists the types that are built) (HTTP 501) |
| DRS-9034 | 422 | Report dataset | a report's dataset cannot be found (a catalogue id, a file name such as `growth-basic`, or the dataset's name) or has errors, so the report cannot be drawn (HTTP 422). Open the dataset's page to see its problems |
| DRS-9035 | 422 | Report state | a visual query names a page, visual or slicer the report lacks, or its state is not valid: a drill path past the last level of the hierarchy, a selection from a visual that is not on the page, dates that are not `yyyy-mm-dd` (HTTP 422) |
| DRS-9036 | 422 | Theme | a theme item is not valid: its palette is not 3 to 12 `#rrggbb` colours, a colour is not `#rrggbb`, its font family is not one of `sans`, `serif`, `mono`, `system` (nothing is fetched), its size is not 10 to 18, or one of its `visuals:` defaults is a format key the visual family does not take or a value out of range (the format schemas, rupaka/REPORTS.md › Reports: the YAML, the visuals and how they behave, section 5); on a report, a warning that the theme it names cannot be found: it draws with the default colours (HTTP 422) |
| DRS-9037 | 422 | Report field parameter | a well names `param.<name>` that is not a field parameter of the report's model, or a field parameter whose choices do not fit the well (a field in a measure well, a measure in a field well), or the report is on a dataset, not a model (HTTP 422); asked with a value the parameter does not list, the visual answers it too. The message names the parameter, the well and what fits: put the parameter in a field or measure well, or choose one of its values ([README.md](rupaka/README.md)) |
| DRS-9038 | 422 | Statement | a statement is not valid (HTTP 422): a paper, orientation, margin, header or footer part, token, period or text size the report's `statement:` cannot have, a visual a statement page does not draw (a chart), a table sharing its row, a `groupBy` the band does not show; or it cannot be made: the margins leave too little paper, or it runs past `drishti.distribution.statements.max-pages` ([README.md](rupaka/README.md)) |
| DRS-9040 | 409 | Breaks reports | Publishing a dataset would break published reports (a field, measure or hierarchy they use is removed or renamed); a `bi-admin` may force it |
| DRS-9041 | 422 | Bundle invalid | a BI bundle cannot be used (HTTP 422): not a bundle of this format, a file fails its checksum, it is larger than `drishti.items.governance.bundle-max-bytes`, or an item in it is not valid. The message says which |
| DRS-9043 | 409 | Failing tests | A report or dataset declares expected values (`tests:`) and one fails or cannot run, so publishing is refused; a `bi-admin` may publish with `force` |
| DRS-9042 | 409 | Import conflict | a bundle import is refused (HTTP 409): items that changed here since the bundle was made would be overwritten (conflicts), or a workspace or owner it names cannot be mapped. Run it as a dry run to see the list, then choose `overwrite` or map the names |
| DRS-9050 | 422 | Live table | a live table cannot be kept (HTTP 422): it is over an array (`each`: a live table follows whole entities; use `mode: cached`) or its `live:` block is wrong (`rows` a positive number, `age` such as `90s`, `15m`, `2h`). When no running connector serves its kind the query answers `DRS-9026` instead |
| DRS-9051 | 429 | Live streams | too many live streams are open (HTTP 429), for the server (`drishti.analytics.live.max-streams`, 100) or for you (`max-streams-per-user`, 10); a view, monitor or live-table change stream past `drishti.live.max-streams-per-user` (64) is refused with the same code. Each open live report holds one, a board one per distinct report on it: close a tab or a board. The page says **Disconnected** with the reason |
| DRS-9052 | 422 | Board invalid | a board is not valid (HTTP 422): not YAML, a bad name or id, a tile off the 12-column grid, an alert threshold that is not `{ op: lt, value: 0 }`, or a tile that names a report you cannot open, a page or visual it does not have, or a slicer. The problem names the path ([README.md](rupaka/README.md)) |
| DRS-9053 | 501 | Board not built | a board uses a reserved setting (HTTP 501): `notify`, `notifications`, `subscriptions`. A tile's alert only changes its colour; notifications go through [alert rules](#14-alerts-apiv1) |
| DRS-9060 | 422 | Export failed | an export could not be made (HTTP 422): exports are off (`drishti.distribution.export.enabled`), the format is not `pdf`, `png`, `xlsx` or `csv`, the report or view cannot be read, the file is over `max-bytes` (export one page or visual, or narrow the filters), or it took longer than `timeout`. The message names the setting |
| DRS-9061 | 422 | Subscription not valid | a subscription is not valid (HTTP 422): a schedule that is not one of `daily`, `weekdays`, `business-days`, `weekly mon HH:MM`, `monthly 1\|last HH:MM` (add `business`), `hourly`, `cron`, `after-load`; a format other than `html`, `pdf`, `xlsx`, `jsonl`; an email address (outside addresses are refused, whatever the settings); a role or another person when you are not a BI author; a target you cannot open yourself; or more than `per-user` subscriptions |
| DRS-9062 | 422 | Alert not valid | an alert on a number is not valid (HTTP 422): a source that is not `visual`, `dataset` or `field` or lacks its keys; a condition with an `op` that is not `above`, `below`, `between` or `outside` (or `rises`, `falls`, `moves` for a change), a limit that is not a number, a `high` that is not above `value`, a change of zero or less, a `by` that is not `HH:MM`; a trigger with a schedule that is not one of the subscription words, or a `debounce` under `min-debounce`; a severity other than `info`, `warn`, `critical`; a negative hysteresis; **a source you cannot open yourself**; `live` on a source with no live table; email asked and no address on your account (or `drishti.alerts.email` off); more than `per-user` alerts; or alerts off |
| DRS-9070 | 422 | Python item not valid | a Python item or its use is not valid (HTTP 422): an unknown manifest key, an `interface` that is not `measure` or `visual`, a package off the allow-list, no entry function in the source, a `target: browser` item that needs a package Pyodide lacks, a `timeout` or `memory` over the settings; a python visual with neither `format.python` nor a Python measure; an item for the browser only asked to run on the server. Publishing a Python item with such a manifest is refused with it |
| DRS-9071 | 422 | Python code failed | the Python code failed (HTTP 422): an exception, a measure that did not return one number per group, a visual that returned neither an ECharts option, SVG nor PNG. The traceback is shown to `bi-author` only |
| DRS-9072 | 413 or 504 | Python limit | The call ran over its `timeout` (504), memory, or the size of its input or output (413) |
| DRS-9073 | 403 | Python sandbox refusal | the Python sandbox refused something (HTTP 403): an import that is not on the item's list, the network, a file outside the scratch folder, a process |
| DRS-9074 | 503 | Python does not run here now | Compute off, the pool `python` missing or not `isolation: strict`, the strict sandbox not available on this platform (Windows), the pool's interpreter not carrying the pinned versions of `config/compute/locks/python.lock`, the pool's queue full, or `drishti.analytics.transform.enabled: false`; the detail says which (`GET /api/v1/bi/python/runtime`) |
| DRS-9075 | 422 | Transform result | A Python Transform returned what a derived dataset cannot use: a column the dataset declares is missing from its frame, or the Transform's inputs do not match the dataset's (a different count, or a different dataset in the same place) |
| DRS-9076 | 422 | Python tests failed | A Python item that ships `tests:` is published (or approved) through the console while one of them fails or cannot run; a bi-admin may send `force: true` ([README.md](rupaka/README.md)). Raised by the console only |
| DRS-9077 | 422 | Vega-Lite not drawn | Shown in the visual's frame by the page, not an HTTP answer: a Vega-Lite specification that names a `url` or a `loader`, or a feature drishti-chart does not translate, named with what to use instead ([README.md](rupaka/README.md)) |
| DRS-9080 | 404 | Run not found | No such BI run, or not one you may see (a run shared with you needs its share) ([ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)). |
| DRS-9081 | 429 | Run queue full | You already have `queue.per-user` runs queued or running, or the node's queue is at `queue.max`; wait for one to finish or cancel one (`Retry-After`) |
| DRS-9082 | 409 | Run needs confirming | the question is an ad-hoc heavy run above the confirm threshold (HTTP 409): the answer carries the estimate (a range and its basis) and a `confirmToken`; confirm it, narrow the dates, or add a rollup at the question's grain |
| DRS-9083 | 409 | Run not done | the run's result is not there yet (HTTP 409): it is queued, running, failed or cancelled; wait for it, or read its reason in the Runs tab |
| DRS-9084 | 410 | Run result expired | the run's result expired (HTTP 410): retention (`retention.days`, 30 after the last open) or the storage budget removed it; re-run it on the same data or the newest data |
| DRS-9085 | 503 | Run interrupted | the run was interrupted (HTTP 503): the server stopped while it waited or ran, and it could not start again (attempts used up, your access changed, or its model changed); re-run it, and narrow it if it happens again |
| DRS-9086 | 413 | Run too large | the run is too large (HTTP 413): its estimate exceeds every engine's limit (`engine.max-read-rows`), or its result passed `store.max-result-rows` / `max-result-bytes`; aggregate, narrow the dates, add a rollup or configure an engine |
| DRS-9087 | 503 | Run node unreachable | The node that owns the run did not answer; try later, or re-run elsewhere |
| DRS-9088 | 507 | Run store full | The result store is at its budget and nothing can be removed; an administrator frees space or raises `store.max-bytes` |
| DRS-9089 | 409 | Run needed | A dashboard interaction (slicer, cross-filter, drill) would need a background run; nothing ran; the body carries the estimate: *Run in background*, or add a rollup at this grain |
| DRS-9100 | 422 | Layer dataset invalid | Publishing a `rachana: 2` dataset whose Check has an error (the problem list uses `DRS-9100` to `DRS-9108`, [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)) |
| DRS-9101 | — | — | a dataset column (Check): an unknown type, role, aggregate or additivity, `of:` naming no column, a `sum`/`avg` default on text, a query or Python dataset that declares no columns |
| DRS-9102 | 422 | Dataset source | A dataset's source cannot run when it is read: its connector is not running or has no SQL target (connector queries run in DuckDB or PostgreSQL connectors), or the query failed |
| DRS-9103 | — | — | a time mode the source cannot give (Check): `live` over an array (`each`) or for a query or Python dataset, `history` with no `history:` block, a bad `every`, `age`, `storage` or `as-of` |
| DRS-9104 | — | — | the grain (Check): a key that is not a column, a query or Python dataset with no `grain:`, a `unique` test naming no column |
| DRS-9105 | — | — | `extends` (Check): the base is not published, a narrowing dataset with its own `source:` or a different column type, `where:` without `extends`, a chain that extends itself |
| DRS-9106 | — | — | a dataset's own security (Check): a rule naming another table's column (write it in a model), a mask naming no column |
| DRS-9107 | 409 | Generated dataset | a pack-generated dataset was saved (HTTP 409): `pack.<pack>.<kind>` datasets are read-only; save a dataset that `extends: pack.<pack>.<kind>@1` to narrow it or add columns |
| DRS-9108 | 422 | Source query | The query of a dataset whose source is a model does not validate (Check: its own code follows), or its answer lacks a column the dataset declares |
| DRS-9109 | 422 | Source cycle | A model that reaches itself through a dataset whose source is a model (Check, the bind of a query, or at run time): `model:a -> dataset:x -> model:a` |
| DRS-9110 | — | — | a dataset whose root cannot be traced (Check): down its `extends` chain there is no source, or the root is a pack kind no enabled pack generates. Enable the pack, or extend a dataset that is published ([README.md](rupaka/README.md)) |
| DRS-9120 | 422 | Model invalid | Publishing a data model whose Check has an error (`DRS-9120` to `DRS-9129` in the problem list, [ARCHITECTURE.md section 28](../architecture/ARCHITECTURE.md#28-business-intelligence-on-the-table-layer)) |
| DRS-9121 | — | — | a dataset of a model with no relationship to the others (a warning): it can be asked alone, never with their fields |
| DRS-9122 | — | — | a relationship naming no column, columns of two types, an unknown cardinality or direction |
| DRS-9123 | — | — | a relationship whose one side is not unique (not the grain key, nor a pack kind's `id`): one row would meet several; join to the key |
| DRS-9124 | — | — | two active paths between the same two datasets: make one inactive |
| DRS-9125 | — | — | model security that reaches across or loosens: a model rule naming another alias's column, `unmask`, a mask naming no column, rules given as a list instead of per alias |
| DRS-9126 | 409 | Breaking change | a breaking change published without a new major version (HTTP 409): a measure, column or relationship removed (by stable id or name), a relationship made inactive, a grain key or a column type changed; or the version goes down. Publish it as the next major (consumers bound to the old major do not move) |
| DRS-9127 | 422 | Expression | An expression that is not DEL v2 (a construct Python has and DEL refuses, the old syntax once refused), or that does not fit its scope, its types or the function catalogue; a model measure that does not compile ([RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions)) |
| DRS-9128 | — | — | a contract naming a field or measure the model lacks |
| DRS-9129 | 422 | Not available | a key or function the model language reserves and this server does not take: non-empty `calc-groups` or `parameters`, `via:`, a `bridge` role, `many-to-many` or `direction: both`; in an expression `calc`, `share_of`, `parent_of`, `as_of`, balances (`last`, `closing` ...), `fx`, `convert`, `param.x`, `ALL` ([RACHANA_REFERENCE.md › Rachana-EL expressions](RACHANA_REFERENCE.md#rachana-el-expressions) marks each) |
| DRS-9132 | (warning) | Hidden measure still reachable | Check: a measure hidden for some roles reads columns they still see (a default measure or a `define` reaches the number); the message lists the columns to hide too |
| DRS-9163 | 422 | Not available to your role | A field or measure hidden for the caller's roles (`hidden-for`), on every endpoint (a report keeps this code); its definition, columns and who may see it are never said |
| DRS-9131 | (warning) | Roles without a rule | Check names the readers of a dataset that no row rule of the model names: they see no rows (`meta.noAccess` in their answers) |
| DRS-9130 | 409 | Security safeguard | A model where a role restricted by a row rule elsewhere would see every row of a dataset with no rule: give that dataset a rule, or write `may-see-all: { <alias>: [<role>] }` (audited `bi-model-may-see-all`) |
| DRS-9140 | — | — | a report and the model it reads do not fit (HTTP 422 in Check, refused on save): a `rachana: 2` report names a dataset instead of `model: <name>@<major>`, names both `model:` and `dataset:`, or carries its own measures or perspective without a model; the console's model pages answer it when the request names no model (`?ref=<model>@<major>` or `table:<name>`). Fix: point the report at one model |
| DRS-9141 | — | — | a visual of a report on a model reads another dataset; add that dataset to the model, or point the visual at the model |
| DRS-9150 | 422 | Model query shape | An unknown key, a wrong type, `mq` missing or not 1 or 2, two time forms, `params`, `calc` or `perspective` with `mq: 1`, an `options.budget` that is not whole numbers from 1 |
| DRS-9151 | 404 | Model not found | No model (or dataset, for `table:<name>`) of that name and version the caller may read, a retired major, or a model whose Check has errors |
| DRS-9152 | 422 | Unknown name | A field, measure, hierarchy or stable id the model lacks (with `fix` when a near name exists) |
| DRS-9153 | 422 | Outside the contract | a field or measure outside the model's `contract: { exposes: listed }` (HTTP 422); a deprecated measure says what to use |
| DRS-9154 | 422 | Local measure | a local measure (`define`) that shadows a model measure or does not compile (HTTP 422) |
| DRS-9155 | 422 | Filter | An operator the field's type does not allow, a value of the wrong type, an unknown relative window, a `top` without `n`/`by`, a `having` that is not one number, a drill past the last level |
| DRS-9156 | 422 | Not reachable | A field, filter or row rule not reachable many-to-one from a measure's fact (with `fix`: fields every fact reaches) |
| DRS-9157 | 422 | Time | the time (HTTP 422): a window longer than `drishti.model.mq.max-days`, `live: true` on a model with no live dataset, a sliding window without a history field, an as-of after the current business date |
| DRS-9158 | 422 | Several currencies | a sum that adds amounts of several currencies in one group (HTTP 422): the message names the groups; add the currency to the fields (each group splits by currency) or filter one currency. `drishti.analytics.plan.guards: warn` answers with a warning instead |
| DRS-9159 | 422 | Semi-additive | a balance (semi-additive) measure added across several dates, asked with other measures and without the business date as a field (HTTP 422): ask the balance alone (its last date's value, answered with a warning) or group by the business date |
| DRS-9160 | 422 | Repeats rows | a row extract (`shape: rows`) with fields of two facts (HTTP 422): each row of one would repeat for every row of the other; ask each fact's rows apart |
| DRS-9161 | 403 | Masked field | A filter, sort or `top` on a field masked for the caller (the body also names `DRS-9021`; `fix` offers the dataset's key) |
| DRS-9162 | 422 | Python measure | A Python measure in a grouped query when the server has no Python runner, or one the query sorts on, filters on (`having`) or ranks by (`top`): it is worked out on the console after the query |
| DRS-9164 | 422 | Parameter | (`mq: 2`) A `params` value the model does not take: an unknown parameter, the wrong kind, outside `min`..`max`, not one of its `values`, a field parameter's value not one of its `fields` (*metric is one of its choices [GDP, Economies], not 'PV'*), `param.x` in `select.fields` that is not a field parameter, or a field parameter in the wrong list (*'param.metric' chooses among GDP, Economies: measures, so it goes in select.measures*) |
| DRS-9165 | 422 | Calculation group | (`mq: 2`) A `calc` group or item the model does not have (with `fix`: its groups or items), or a Python measure under a calculation group |
| DRS-9166 | 422 | Filter context | A filter-context or time function that cannot be planned: `via=` names no relationship, `parent_of` no hierarchy, `as_of` a date that is not fixed before the query (`date('…')`, `asof()`, `shift_date(asof(), n)`), contexts nested more than three deep through the measures they name, a context where none can be (a rollup, a live aggregate) |
| DRS-9196 | — | Old form | a dataset or model file is in BI's old form, which is not read: write it as a table or a model of the table layer ([TABLES_AND_MODELS.md](rupaka/TABLES_AND_MODELS.md)) |
| DRS-9600 | — | Table definition unreadable | a `.table.yaml` or `.model.yaml` that is not YAML, has an unknown key, misses a required key, or a value of the wrong shape; also an expression that does not read ([TABLES_AND_MODELS.md section 10](rupaka/TABLES_AND_MODELS.md#10-problem-codes)) |
| DRS-9601 | — | Table name | a table's name is not `<domain>.<name>` (lower case, letters, digits, underscores), or its file is not in its domain's folder |
| DRS-9602 | — | Built-in column | `id`, `business_date`, `index`, `update_seq` or `updated_at` declared: every table has them |
| DRS-9603 | — | Table path | a grain or a column path that is not one: a grain not from `$` ending in a list, `@` or `^` with no element to name, a list (`[*]`) in a column |
| DRS-9604 | — | Column form | a column with none, or more than one, of `path`, `expr`, `python` |
| DRS-9605 | — | Column type | a type the layer does not know, or a numeric default aggregate on a column that is not a number |
| DRS-9606 | — | Table keys | a key that is not a column, or `keep: { latest }` without keys |
| DRS-9607 | — | Materialisation | an unknown `materialize`, or a live table without keys, over a list, or over a source that does not push |
| DRS-9608 | — | Row rule | a table's or model's rule without a role or a condition |
| DRS-9609 | 404 | Table reference | a table, model, column, measure or alias the catalogue does not hold |
| DRS-9610 | — | Duplicate table | two definitions with one name, or one `was:` name given by two tables |
| DRS-9611 | — | Table cycle | tables over tables that come back to themselves |
| DRS-9613 | — | Sample check | `tables check --sample`: keys that are not unique in the sample, a path empty in every sample row, a value not computed |
| DRS-9614 | — | Old form | a BI dataset or model (`rachana: 2`, `dataset:`, `datasets:`) where the table layer reads: migrate it |
| DRS-9615 | 422 | Table read | a read of a virtual table refused: a business date its source does not hold, known-at time on a source without history, more rows than `drishti.tables.read-max-rows`, a source its runner computes, a condition on a masked column, a reader no rule names |
| DRS-9616 | 409 | Table name clash | a virtual table named like a stored table (a lake table or a kind): names are unique across both |
| DRS-9170 | 422 | SQL syntax | a Drishti SQL statement that is not one (HTTP 422): a syntax error at the position given, two statements, or a write (`INSERT`, `DELETE`, `CREATE`, `ATTACH`, `COPY`, `PRAGMA`, `SET` ...): the dialect is one read-only `SELECT` ([8. Drishti SQL: `/api/v1/bi/sql`](#8-drishti-sql-apiv1bisql)) |
| DRS-9171 | 422 | SQL name | a table that is not one of the model's aliases, or a column it lacks for you (a hidden column is not found, on purpose); a bare column in two tables (say which); a column of a table the statement does not read (`JOIN` it) |
| DRS-9172 | 422 | SQL join | A join whose `ON` is not a relationship of the model (or a comma, `RIGHT`, `FULL`, `CROSS` or `NATURAL` join): write `JOIN t` without `ON`, or ask the model owner for a relationship |
| DRS-9173 | 422 | SQL function | a function Drishti SQL does not take (`random()`, a table function, a user function); the message lists the ones it does |
| DRS-9174 | 422 | SQL measure | An aggregate over a measure (`SUM(MEASURE('x'))`), or a measure or aggregate in `WHERE` (use `HAVING`) |
| DRS-9175 | 422 | SQL window | A window over a dataset's rows (inside an aggregate, or naming a column the `SELECT` does not select): windows run over the answer |
| DRS-9176 | 422 | SQL scope | Another model, a connector, a kind, a file or a URL named (`read_parquet`, `pack.x.y`): one model per statement |
| DRS-9177 | 422 | SQL time | Two different times in one statement, a time clause outside a `SELECT` over the model's tables, or a date that is not `YYYY-MM-DD` |
| DRS-9178 | 422 | SQL distinct | `SELECT DISTINCT` without `GROUP BY`: write the `GROUP BY` (the grain changes on purpose, not silently) |
| DRS-9179 | 422 | SQL shape | A statement the dialect does not take: `SELECT *`, a computed row column, an `OR` across fields in `WHERE`, aggregating answers again, `IN (SELECT ...)`; the message says what to write |
| DRS-9180 | 404 | No such subscription | no standing query of that id is yours (HTTP 404): it was ended, or dropped after `drishti.model.mq.idle-close` without a stream reading it |
| DRS-9181 | 429 | Server subscriptions | the server holds `drishti.model.mq.max-subscriptions` standing queries (HTTP 429) |
| DRS-9182 | 429 | Your subscriptions | you hold `drishti.model.mq.max-subscriptions-per-user` standing queries (HTTP 429): end one (`DELETE /api/v1/bi/mq/subscribe/{id}`) |
| DRS-9183 | 422 | Past as-of | a subscription to an as-of date in the past (HTTP 422): it never changes, so ask it once |
| DRS-9184 | 503 | Shard owner unreachable | (several Java nodes) The node that owns the model's shard could not be reached to forward a subscription; retry after `Retry-After` |
| DRS-9404 | — | — | raised by the console only (HTTP 404): an embedding page asked for a renderer file, script, sheet or vendor file the console does not ship (`/embed/v2/render/<version>/<file>`, `/embed/v2/js/<name>.js` for a script that is not one of the allow-listed ones); check the file name and the library version in the `<script>` tag |
| DRS-5201 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5202 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5203 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5204 | 503 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5206 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5207 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5208 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5209 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5210 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5211 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5212 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5213 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5214 | 404 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5440 | 400 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5441 | 409 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5442 | 400 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5443 | 503 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5444 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5445 | 503 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5215 | 503 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5216 | 409 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5217 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5218 | 503 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5220 | 422 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |
| DRS-5221 | 404 | Application engine code | a code of an engine an application brings; the code, its cause and its fix are in that application's own guide |

`DRS-5003` (503, "backend unreachable") and `DRS-9404` (404, an unknown Drishti Elements module or script) are raised by the console, never by the server, so they are not in this table. `DRS-8006` is in the table for completeness: the console raises it, the server never does. Sutra load problems listed by `/sutras/problems` and in `problems` use their own finer `DRS-2xxx` codes
(for example `DRS-2004` for a `.sutra.md` or plain `.yaml` file in a Sutra folder, `DRS-2009` for a missing or
unknown `rachana:` version); see [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#problem-codes).

## Developer: API references

Every programming surface of Drishti in one place: the server's REST API, the renderer's TypeScript API, and the Java and Python API
references, generated from the code itself. The table below names each one and says what each covers; the sections after it say how the references are
made.

### What each reference covers

| Reference | Covers | Read it with |
|---|---|---|
| **REST (OpenAPI)** | every endpoint of the server, with its parameters and answers; try a call in the browser with a token | the [API reference](/help/api) and the [developer guide](/help/developer-guide#11-the-api-calling-the-server-from-scripts-notebooks-and-excel) |
| **Renderer (TypeScript)** | `drishti-render.d.ts`: the client renderer's public API; Drishti Elements' own types ship in its npm package | [Embed guide](/help/integration-guide) |
| **Java: plugin and connector SPI** (`drishti-api`) | `SourcePlugin` and its context, manifest and capabilities; entity documents, references and provenance; dated reads, scans and history; the compute engine SPI; the shared TLS, proxy and pool modules; write-back commands | the [connector developer guide](/help/developer-guide#10-connectors-choosing-combining-and-writing-one) |
| **Java: shard machinery** (`drishti-compute`) | the shard map and its cut, rendezvous ownership, handover, the coordinator's scatter-gather and the peers' fan-out | [Cluster deployment](/help/cluster) |
| **Java: sharded measures** (`drishti-server`) | `ShardedMeasure`, what a measure brings to the sharding machinery, and the members' view of it | [Cluster deployment](/help/cluster) |
| **Python: compute worker package** (`drishti_engine_python`) | `Engine`, `Request`, `Inputs`, `Progress`, `Result` and the pyarrow tables an engine reads and writes | the [Notebook and Python guide](/help/bi-python-notebook#the-notebook-and-python-1) |
| **Python: BI Python items** (`core.python_items`) | the function each interface calls: a Transform's `run`, a measure's `compute` and `compute_groups`, a column's `derive`, a visual's `render` | the [Notebook and Python guide](/help/bi-python-notebook#the-notebook-and-python-1) |
| **Python: `drishti.py` and its client library** | the command line's reusable parts (the server API client, the Java launcher, the parser) and `drishti_client` for scripts and notebooks | the [command line guide](/help/cli-guide) |
| **Python: pack generator helpers** | README and data-contract sections, samples, Sutra cases, UPPER_SNAKE names, the live-demo walks | the [build guide](/help/build-guide) |
| **Python: test-data generator helpers** (`samplegen`) | business calendars and tenors, deterministic ids, curves and the lake layout | [Tools](/help/cli-guide) |

### How the references are made

The Java and Python references are **generated at build time and never kept in the repository**. One command builds both:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```
python3 tools/api_docs.py build --maven        # Javadoc through Maven's api-docs profile, then pdoc
python3 tools/api_docs.py zip                  # drishti-api-reference-<version>.zip, attached to the GitHub release
```

They are written to the console's `help.api_docs_dir` (default `drishti-console/web/apidocs`), one folder per version, and this page
links the newest; `/help/reference/latest/...` always opens the newest built version, so the developer guides link straight to a class
or function. The pages are self-contained: their scripts, styles and search index are files beside them, nothing is loaded from the
internet. A reader without a running console opens the release's zip instead.

What is documented is listed in `tools/api_docs.yaml`: the Java modules (each names its packages in its `pom.xml`) and the Python
surfaces (their modules). A module's `__all__`, when it has one, says what of it is public.

### The checks every build makes

* **Java**: Javadoc runs with doclint (`-Xdoclint:all,-missing`, warnings fail), so a broken `{@link}`, bad HTML or a malformed tag
  fails the build; `tools/api_docs.py check-java` then fails on any public or protected type, member or package without a comment.
* **Python**: `tools/api_docs.py check-python` reads each surface without importing it and fails on a public function, class or method
  without a docstring or a type hint on each parameter and the return.

The drill runs both: its Java 25 build uses the `api-docs` profile, and its tool tests run `tools/api_docs.py check`.

### Documenting what you add

* **Java**: a sentence or two of prose on every public type and member (what it is, what it returns, when it throws), linking the
  types it names with `{@link}`. A method that overrides a documented one inherits its comment. `@param` and `@return` are used where
  they add something.
* **Python**: a docstring on every public function, class and method, and type hints on every parameter and return. A helper that is
  not part of the surface starts with `_`, or the module lists its public names in `__all__`.
* A new surface (a module, a package) is added to `tools/api_docs.yaml` and, for Java, to the module's `drishti.apidocs.packages`.

### Static asset names and the one namespace

The naming rules for the console's static files, scripts, styles, events and classes are written once, in
[DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md#static-asset-names-and-the-one-namespace).

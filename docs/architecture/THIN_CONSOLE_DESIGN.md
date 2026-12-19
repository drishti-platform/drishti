<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# The thin console: the console asks the server

**Status: built.** The Python console is thin: the server decides and the console draws. This page is the design: what the console asks, what it keeps, how it is kept honest, the shared screens and how Drishti Elements is held. The console stays in this repository and talks to the server only through its API.

**In plain words:**

1. The server decides; the console draws. Whatever the server also decides (which packs load, which modules are on, what a
   distribution leaves out, what a person may open, what a setting's value is), the console **asks the server** and never works out
   again from files.
2. The console reads no folder but its own: its templates, its static files, its own start-up settings. It runs on a machine that
   holds nothing of the server's `config/`, `modules/`, lakes or data folder.
3. Asking is cheap: two documents (one for the installation, one for the person), kept in memory, replaced when the server's
   version signal changes. A page costs no extra server call while nothing changed.
4. Never stale silently: an answer older than the server's signal is replaced before it is used; while the server is away the last
   answer is shown **with the notice**, and nothing is made up from local files.
5. Each step deletes the Python twin it replaces, with the fixtures that kept the twin in step. No dual machinery.

## Contents

1. [Why the console is thin](#1-why-the-console-is-thin)
2. [What the console decides and what it asks](#2-what-the-console-decides-and-what-it-asks)
3. [The target: what the console asks](#3-the-target-what-the-console-asks)
4. [What stays in the console, and the Python tools](#4-what-stays-in-the-console-and-the-python-tools)
5. [How it is kept honest](#5-how-it-is-kept-honest)
8. [Shared screens: one Build home, one Approvals queue, one Explain, number honesty and the editors](#8-shared-screens-one-build-home-one-approvals-queue-one-explain-number-honesty-and-the-editors)
9. [Drishti Elements in Drishti](#9-drishti-elements-in-drishti)

Sections 6 and 7 do not exist; the numbers of the others are addresses other pages link to.

## 1. Why the console is thin

The console (`drishti-console`, FastAPI) draws; the server decides. A console that also worked out which packs load, which modules are on, what a distribution leaves out, what a person may open or what a setting's
value is would be a second implementation of the server, from the same files, and the two would drift: each drift is a wrong screen. So whatever the server decides, the console asks.

## 2. What the console decides and what it asks

| The console decides | The console asks the server |
|---|---|
| how a page is drawn: templates, macros, the Sutra and view-model rendering, the top bar's layout and wording | which packs, modules, engines and screens exist and are on, and what a distribution leaves out |
| its own start-up settings, its sessions and sign-in, CSRF, security headers | what this person may open (their grants, lens and menu facts), the limits the server enforces |
| which server to talk to, and how often to look | the effective value of a setting and where it is set |
| presentation of an export | every number: the server computes, the console displays |

The sections that follow give each answer; section 4 lists what stays and why.

## 3. The target: what the console asks

```
  browser ──► console (draws)                                   server (decides)
               │  every 5 s (backend.check_seconds), or pushed
               ├─ GET /public/about ─────────────────────────►  stamps: {installation, resolution, modules, engines, settings}
               │  only when a stamp changed (If-None-Match)
               ├─ GET /api/v1/console/bootstrap ─────────────►  the installation's answer: one immutable document, built once per change
               │  per person, on first use and when their stamp changed
               ├─ GET /api/v1/me/console ────────────────────►  the person's answer: packs, grants, lens, menus' facts
               │  on demand, cached by ETag
               ├─ GET /api/v1/packs/{pack}/console[/files/…] ►  a pack's console contributions and its Help files
               └─ GET /api/v1/admin/resolution ──────────────►  administrators and tools: origins, folders, problems, why
```

Five rules hold for every answer below:

1. **One builder on the server.** Each answer is made from the server's own objects (`ConfigResolution`, the access registry, the
   compiled distribution, the engine catalogue, the pack registry) by one class, and swapped whole when one of them changes. The
   console never sees a file path it must open.
2. **Lookups, not rules.** The server sends **decisions** (sets and maps: this word is off with these words to say, this person
   opens this engine). The console's code is `x in set`. A rule with an `if` about roles, packs, switches or licences is the
   server's.
3. **A stamp for every answer.** `GET /public/about` carries the stamps. An answer is used only while its stamp equals the last
   one seen; a changed stamp fetches the answer again before the next page is drawn with it.
4. **Per person means per person.** A person's answer is keyed by server, person and session, held in `core/user_cache.py`, never
   in a module global or a shared map without that key, and sent `Cache-Control: private, no-store`.
5. **Away is said, never guessed.** While the server does not answer, the console keeps the last answers and shows the existing
   server-away notice; it reads no local file in their place. A console that has never had an answer shows the waiting page:
   nobody can sign in without the server anyway.

### 3.1 The stamps: `GET /public/about`

| | |
|---|---|
| **Carries** | `stamps`: `{installation, resolution, modules, engines, settings}`, each a short digest. `installation` is the digest of the bootstrap document (3.2), so one comparison decides whether to fetch. `resolution` is `ConfigResolution`'s `version` and `digest`; `modules` is today's `manifests` fingerprint (kept under its old name too for one release of servers). |
| **Auth** | none. It carries no person's data, no path and no secret. |
| **Caching** | not cached by the console: it **is** the signal. Polled every `backend.check_seconds` (5 s) per server by `core/backend_watch.py`. |
| **Push** | the server's event stream to the console's service session sends `stamps` the moment one changes, so a switch flipped in Admin shows on the next page, not up to 5 s later. The poll stays as the floor: a lost event costs at most one interval. |
| **Cluster** | any node answers. `installation` and `resolution` are cluster-wide values (they follow the cluster's configuration version); a node that is behind answers an older version. The console keeps the highest version it has seen per cluster and, on a lower one, asks another node of `backend.urls` before it believes it (never backwards). |
| **Busy** | outside admission control: it is a few hundred bytes from memory. |
| **Budget** | server p95 under 5 ms; the console spends nothing on the request path (a background task). |

### 3.2 The installation's answer: `GET /api/v1/console/bootstrap`

What every person of this installation shares. One document, so that nothing in it can disagree with another part of it.

```yaml
version: 412                      # the cluster's configuration version it was built from
digest: "b7c1…"                   # = stamps.installation; also the ETag
distribution:
  id: drishti.finance
  brand: {product, tagline, notice, theme}
  console-settings: {features: {...}, ui: {...}}     # the feature presets already mapped to console keys (kernel.yaml features:)
  filter:                                            # the compiled visibility filter: sets, no rules
    words-off: [GENE, ...]   kinds-off: [...]   menus: {top: [...]}   admin-pages-off: [...]   help-off: [...]   cards-off: [...]
  lenses: {default: market, offered: [market, world]}
lenses:                                              # each lens file as the server read it: arrangement only
  market: {title, description, home, menus: {...}, chips: [...], cards: [...], needs: [market_data]}
modules:                                             # every module the registry knows, in requirement order
  - {id: market_data, title, version, domain, state: loaded | off | removed, reason, requires: [...],
     words: [...], paths: [...], statics: [...], menus: [...],
     console-part: {version: "2.9.11", digest: "…"}}  # the bundle to host (GET /public/modules/console/{id}/{version})
engines:                                             # the catalogue and what runs, together
  - {id: query, title, module: kernel, here: true, cluster: true, words: [...], paths: [...], api: [...], menus: [...], help: [...], tiles: [...],
     refusal: "the query engine runs on no server of this cluster (DRS-1020)"}
commands:                                            # every command word of the installation and what it needs
  USEQ: {pack: us-equities, module: market_data, loaded: false}
  GDELT: {pack: gdelt-events, module: news_and_events, loaded: true}
under-construction: {hidden: [...], chip: [...]}
limits: {builder: {max-samples, max-file-mb, ...}, controls: {...}, form: {...}}   # the numbers the console pre-checks with
```

| | |
|---|---|
| **Auth** | the console's **service token** (the one it already holds to verify sign-ins), role `console`. Not public: it lists what the installation has. It holds no folder, no connector setting, no secret and nothing of any person. |
| **Caching** | `ETag` = `digest`. The console sends `If-None-Match`; unchanged is `304` with no body. One copy per console app and server, swapped whole (the `Snapshot` pattern of `core/module_parts.py`); workers of one console each hold their copy and each follow the stamps. |
| **Isolation** | nothing per person may be in it; the builder takes no principal. A test fails the build of the answer if a person's name, role or token is reachable from it. |
| **Cluster** | any node; `X-Drishti-Config-Version` names the version. Per-node facts appear only as cluster totals (`here` is the answering node's, `cluster` is any node's, as `engines` of about today). |
| **Busy and failure** | outside admission control. A timeout, a `5xx` or a body that does not parse keeps the last copy and raises the notice; the next stamp poll tries again. A `401` (service token refused) is a Health problem in words, not a silent empty answer. |
| **Budget** | the server builds it once per change (off the request path) and serves bytes: `200` p95 under 10 ms, `304` under 3 ms. Size: about 100 KB of JSON, under 20 KB compressed, for the full product. The console's cost per page: zero requests; a dictionary lookup. |

### 3.3 The person's answer: `GET /api/v1/me/console`

What this person may see and use. It gathers `GET /api/v1/packs`, `GET /api/v1/modules` and `GET /api/v1/functions`, which the
console asks one by one today, and adds the decisions the console still works out.

```yaml
stamp: "p-91c…"                      # changes when the person's roles, packs, lens, switches or the installation change
person: {user, display, roles: [...], admin: false}
lens: {current: market, open: [market, world]}
packs:                               # assigned to the person; active says which are on now
  - {name: reference_data, title, version, active: true, kinds: [...], mnemonics: {...}, forms: {...},
     examples: [...], monitors: {...}, alerts: [...], python: {enabled, snippets}, console: {digest: "…"}}
modules-off: {sample: "not licensed for you"}
functions:                           # by word: absent = may use
  PIVOT: {state: refused, say: "Pivot opens to the roles analyst and administrator."}
  USEQ:  {state: needs-data, say: "USEQ needs data: the pack's table is not bound.", title: "US equities"}
engines-opened: [query, capacity]       # the catalogue's opens: rules, evaluated for this person by the server
admin-pages: [users, packs, connectors, ...]   # the Admin pages this person's roles open
grants: [layout, design, export, ...]          # what the pages ask as "may this person …"
```

| | |
|---|---|
| **Auth** | the person's token, as every call the console makes for a person. The server derives everything from the principal; no parameter names a person. |
| **Lens** | `X-Drishti-Lens`; the answer names the lens it was made for. |
| **Caching** | per server, person and session in `core/user_cache.py` (the key of `scoped(user)` today), for `ui.user_cache_seconds` (10 s), revalidated with `If-None-Match` (the `stamp`); dropped at once on every worker through `core/user_stamps.py` when the person changes a pack, a lens or a setting through this console, and when `stamps.installation` changes. `Cache-Control: private, no-store`; `Vary: Authorization, X-Drishti-Lens`. |
| **Isolation** | the rule of the session-isolation review holds unchanged: nothing of this answer is put in app state, a module global or a cache without the person's key. The two-people-at-once test (section 5.2) covers it. |
| **Cluster** | any node; roles and switches are cluster state. A person's sticky node (the `sticky` of `core/backend.py`) is preferred, so a change they just made is read where it was written. |
| **Busy and failure** | admitted in the light class (it reads memory and the identity store, never a lake). On a `503` with a busy code the console keeps the person's last answer for at most `ui.user_cache_seconds` × 6 and shows the notice; with no earlier answer the page is the busy page of `core/busy.py`. It **never** falls back to "everything the installation has". |
| **Budget** | server p95 under 15 ms, `304` under 5 ms. The console: one request per person per 10 s at most while they are active (today: up to three), none inside the window. First page after sign-in: this call runs beside the page's own call, not before it. |

### 3.4 A pack's console contributions: `GET /api/v1/packs/{pack}/console` and `/console/files/{path}`

The larger things a pack gives the console, which do not belong in every person's answer: workspace starters
(`console.workspaces`), the Help guide list and contextual help (`console.help`), the README's front matter for
the data map. `/console/files/{path}` serves a Help guide's Markdown or picture, and only a file the pack's `console.help` lists
(an allow-list on the server; no path arithmetic in the console).

| | |
|---|---|
| **Auth** | the person's token; a pack not assigned to the person is `404`, as the pack's other answers. |
| **Caching** | `ETag` = the pack's digest (the `console.digest` of 3.3 says when to ask again); kept per pack, shared by people (it is the pack's, not the person's), fetched on first use. Help files are cached on the console's disk under its own temp folder by digest, as module bundles are. |
| **Cluster** | any node that loads the pack; the cluster's routing sends the call on when the answering node does not (packs are placed per node). |
| **Budget** | `200` p95 under 20 ms; a Help page costs no call once its file is cached. |

### 3.5 The resolution for administrators and tools: `resolve` on the command line

`ConfigResolution` as JSON from the kernel jar, with no server: packs (name, version, origin, module, folder, state, reason), modules, effective connectors (each key's layer; secrets as their `${...}` references, never values),
bindings, inbox rules and problems, for a checkout or a site folder (`--root`, `--site`, `--connectors`; every module on and the *all* distribution for generators, or `--distribution`). The offline tools read it through `tools/resolved.py`
(section 4.2); `GET /api/v1/admin/distributions` lists the distributions on a running server.

### 3.6 Settings

- **The console's own start-up settings stay a file** (4.1): the listen address, `backend.urls`, the session and service secrets,
  the temp folder, `base_path`. They are needed before any server can be asked.
- **Everything the distribution presets** (`features.*`, the brand, the theme) arrives composed in the bootstrap's
  `console-settings`; `core/config.py` keeps its `layer` and `pin` (pure merging) and loses the knowledge of what goes in them.
- **Limits the server enforces** arrive in `limits`; the console's copies of the numbers and their keys in
  `drishti-console/config/application.yaml` are deleted, so a limit has one home in [CONFIGURATION.md](../admin/CONFIGURATION.md).
- **Help → Configuration and Admin → Configuration** ask the server's effective-settings answer for the server's half (value,
  where it is set) and add the console's own keys from its own file. The "where is it set" rule is no longer written twice.
- **Placeholders**: the start-up file keeps `${NAME}` and `${NAME:default}` only, one level, documented as exactly that. Nothing
  the server reads is read by the console, so the two grammars no longer need to agree.

### 3.7 Work that still runs in the console's process

Three jobs run in the console's own process and are not server job APIs: building a lake from an uploaded file (`core/lakes.py`), lake maintenance and its schedules (`core/lake_maint.py`) and pack generation (`core/packdesigner.py`). Moving them to server jobs is under construction. The AI layer and the landing
figures are on the server: the console calls `POST /api/v1/ai/chat`, and a module's server part computes its landing figures (`/api/v1/market_data/landing/*`) as the person.

### 3.8 Performance: the console stays fast

A page costs no extra server call while nothing changed: the stamps are polled (5 s, or pushed), a person's cold page is one `me/console` call, usually a `304`, and nothing is parsed or `stat`ed on the request path. A switch flipped in Admin shows on the next page.
The console starts with one bootstrap fetch and serves pages when it has arrived. Page timings are in [BENCHMARK.md](../admin/BENCHMARK.md).

## 4. What stays in the console, and the Python tools

### 4.1 The console keeps

| Stays | Why it is the console's |
|---|---|
| templates, macros, the composed pages of module parts, the Sutra and view-model rendering (`web/templates`, `core/screen_grid.py`, `core/phone.py`, `core/compare_side.py`, `core/history_rows.py`) | pure presentation of the server's answers |
| static files and Drishti Elements (`web/static`, `core/element_sheet.py`, `core/render_dist.py`, `core/staticzip.py`), the vendored libraries | the controlled UI statics are served by the console |
| `base_path`, CSRF, security headers, the CSP, the 404 page (`core/base_path.py`, `core/csrf.py`, `core/notfound.py`) | the browser-facing surface |
| its own sessions and sign-in until single sign-on (`core/auth.py`, `core/oidc.py`, `routes/auth_routes.py`); embed-token checks against the server's published key (`core/embed_auth.py`, `core/embed_limits.py`) | the console's own job; sessions are already opened and ended on the server. Enterprise SSO is i7's or j's (section 6) |
| the server list, discovery and the watch (`core/servers.py`, `core/cluster.py`, `core/backend_watch.py`), the client (`core/backend.py`), the live channel and its relay | how it reaches servers |
| the top bar's layout: `config/sitemap.yaml` (the kernel's own menus, their order, icons, labels), `config/help.yaml`, `config/workspaces.yaml`, `config/pivot-presets.yaml`, `config/prep-snippets.yaml` | arrangement and wording. Each item's `requires:` becomes a lookup in the two answers; the file holds no rule |
| the designers' document edits (`core/designer*.py`, `core/describe.py`, `core/model_layer.py`, `core/yaml_roundtrip.py`, `core/sutra_diff.py`, `core/transform_editor.py`, `core/notebook.py`) | editing a document a person owns; the server validates, compiles and stores. They lean on the server's formats (risk **L**): the server's check answer is the judge, and no designer accepts what the server refuses |
| exports' formatting of what is on screen (`core/export.py`), `core/half_up.py` for drawing | presentation |
| Help's own content: `web/guides`, the repository's `docs/` shipped with the console, the glossary file | documents, not decisions (a module's Help comes in its console part) |
| the console's start-up settings file (3.6) | needed before a server answers |

### 4.2 The Python tools

The tools are not the console and most are not clients of a running server: the generators, the lake builder and the drill work
on a checkout with no server up. Three kinds:

| Tool kind | Examples | Target |
|---|---|---|
| **Clients of a server** | `tools/drishti.py`'s server commands, `modulecli.py`, `serverpacks.py`, `serverconnectors.py`, `servernet.py`, `enginescli.py` | unchanged: they call the API. Where one also reads folders to answer the same question, the folder half is deleted and it asks `GET /api/v1/admin/resolution` |
| **Offline, need "where is everything"** | `tools/contracts.py`, `tools/packgen/**`, `tools/lake/build.py`, `demo.py`, `feedroute.py`, `drishti.py lake demo-all`, `tools/packlake.py`, `tools/loaders/common/**`, `command_catalog.py`, `settings_catalogue.py`, `tools/drill.sh`'s pack list | ask the **Java resolver through the jar** (`resolve --json`, 3.5) and read the JSON through one small module, `tools/resolved.py`: data classes over the document, **no rule** (no layering, no `replaces`, no on/off). The document is cached in the scratch folder under a key of the inputs' modification times, so a generator pays the JVM's start once per change, not per run |
| **Engines the server should run** | `tools/lake/maintain.py`, the pack maker behind Build → New pack | stay tools for the command line; the console reaches them only through the server's job APIs (3.7) |

Why not a shared Python library instead: a library both the console and the tools import **is** the twin, in a new folder. The
choice that removes the second implementation is to let Python read the first implementation's answer. Its cost is that an
offline tool needs the built kernel jar; the drill and the demo-lake build have it already, and `tools/javacmd.py` finds it.
A generator run on a checkout with no build says so in one line with the command that builds it.



## 5. How it is kept honest

- **No second reader.** There is no flag that chooses between a file reader and the server's answer. A guard test fails a console file that opens a path outside `drishti-console/` and the console's own data and temp folders.
- **Detached console.** The console, started with only its own folder, passes the core browser tests: it holds nothing of the server's `config/`, `modules/`, lakes or data folder.
- **Contract tests (Java).** One per answer: the JSON's shape (the schema is in [API_REFERENCE.md](../guides/API_REFERENCE.md)), the `ETag` and `304`, no person in the bootstrap, the digest changing exactly when an input changes, and a size cap that fails on a path or a secret-like key.
- **Recorded answers.** The console's unit tests read `bootstrap` and `me/console` samples that a Java test writes from the demo installation.
- **Never stale.** Flip a module, a pack, an engine or a function switch on the server: the next page after the stamp shows it on every worker; with the server stopped the notice is shown and nothing is made up from local files.
- **Two people at once.** Two sessions with different roles and lenses ask in parallel on one worker; neither sees the other's packs, grants or menus (the session-isolation rule; a leak blocks the build).
- **Menus against enforcement.** For the demo roles, every item the console draws opens, and no page the server would open is hidden.
- **Version.** The console requires a server that sends `stamps`; an older server gets the plain message on Health and on the waiting page, in the words of the version check. Servers are upgraded before consoles.
- **A bootstrap that grows** into a second configuration dump is the risk the contract test's size cap holds; a console that cannot draw before its first answer shows the waiting page, and nobody can sign in without the server anyway.

## 8. Shared screens: one Build home, one Approvals queue, one Explain, number honesty and the editors

Screens that replace several today, chosen by the product owner from mock-ups, followed by number honesty and
the editors. Each folds duplicates into one and deletes the old in the same release (*lean & streamlined*). The mock-ups are in
[mockups/shared-screens/](mockups/shared-screens) and open in a browser; the editors they lead to are in [EDITORS.md](#86-the-editors-one-pattern-for-every-object-people-author).

### 8.1 One Build home

Mock-up: [e1-build-home.html](mockups/shared-screens/e1-build-home.html), option **A** as the home, **B** as the first-visit view, **C**'s
lineage columns in A's lists.

- **One rail** grouped **Data** (connectors, lakes, tables and models, Python tables) · **Screens** (Sutras, packs, the UI kit) ·
  **Analysis** (reports and boards, pivot views, functions) · **Work** (my drafts, waiting for review, recently changed), each with a count.
- The middle lists the chosen kind: name, kind, status with versions, **feeds / fed by** (lineage), last change and by whom; opening an
  item goes to its editor (EDITORS.md's three-pane shell).
- **First visit** (or by choice): four task tiles, *Bring data in · Shape it · Show it · Package it*, with "continue where you left off"
  and "waiting for you".
- One search across everything a person may build; + New opens the guided steps; what a person may build follows their role.
- Studio, BI Studio, the workbench and the pack tools redirect here and their separate homes are deleted.

### 8.2 One Approvals queue

Mock-up: [e2-approvals.html](mockups/shared-screens/e2-approvals.html), option **A**, with **B**'s *due soon* items pinned at the top.

- **One inbox** of everything waiting for me, of any kind: Sutras, tables and models, reports, pivot functions, users and roles, API keys, captures. Filters: Data · Screens · Access; *Mine sent* and *Done*.
- **Due soon** (a sign-off with a deadline) pinned on top.
- The chosen item shows **what changes** (a diff, with the maker's reason), **its effect if approved** (e.g. the reports that refresh) and **the rules** that allow me to decide.
- Approve; reject with a reason; or **ask a question** (a thread on the item). The maker can never approve their own. Everything audited;
  a count on the top bar; the per-kind queues redirect here and are deleted.
- A team board by stage (proposed, questions, approved, rejected) only if asked for later.

### 8.3 One Explain for every number

Mock-up: [e3-explain.html](mockups/shared-screens/e3-explain.html), option **A**, with **B** as its preview and **C** through a link.

- Every computed number on every screen (Pivot cells, BI
  measures, a pack's computed columns) has one Explain.
- **Preview** (hover, or `?`): a one-line card with the answer and links.
- **Drawer** (click, or `E`) on the right, the page still visible, four tabs, the same everywhere: **Formula** (with the actual values),
  **Inputs & lineage** (down to rows), **Why it moved** (since the previous date, steps that add up), **Workbook** (the live-formula
  Excel); plus checks (inputs complete, equal to the official capture).
- **Full page** from the drawer, for auditors and printing.
- Computed and explained on the server; a stored figure says it is stored. Today's explain panels (How calculated, the ? pop-ups, Why it
  moved and the others) fold into it and are deleted.

### 8.4 Build checklist

Each item ships with a click test for every button, its guide section, its tutorial steps (UI, command line and YAML) and its help entry,
and deletes what it replaces.

| # | Screen | Replaces | Done |
|---|---|---|---|
| 1 | One Build home (rail, lists with lineage, first-visit tiles, one search) | Studio, BI Studio, the workbench, the pack tools' homes | ☑ (`/build`; BI Studio's own home `/bi` redirects to it, its four lists the home's For you strip) |
| 2 | One Approvals queue (inbox, due soon, diff, effect, rules, questions) | the per-kind approval queues | ☑ (built: `/approvals`, `/api/v1/approvals`; the access kinds are under construction) |
| 3 | One Explain (preview, drawer with four tabs, full page) | the five explain panels | ◐ built for the Pivot's Why did it move? card (`GET /api/v1/explain`, `drishti_explain.js`); BI measures and Sutra metrics in the under-construction registry (`explain-*`) |

### 8.5 Number honesty: computed, stored, official

Mock-up: [f3-honesty.html](mockups/controls/f3-honesty.html), mixed by context. The mock-ups of this part are in [mockups/controls/](mockups/controls); people, roles and API keys are in [the editors](#86-the-editors-one-pattern-for-every-object-people-author) (8.6.5 and 8.6.6).

| Status | Means | Headline tiles and cards | Tables, trees, the pivot |
|---|---|---|---|
| **Computed** | by Drishti, from its inputs, now | badge `COMPUTED` | green dot |
| **Stored** | a source's figure as delivered, not recomputed | badge `STORED · as delivered` | amber dot |
| **Official** | signed off | badge `OFFICIAL · signed <time>` | blue dot |

- One legend per screen with dots; colour is never the only cue (each dot's tooltip says the word).
- The Explain drawer's first line states the status, with the source and the time.
- The server sends each figure's status; the console only displays it; a guard test fails if a figure is drawn without one.
- Exports carry a status column. A stored figure whose computation is under construction keeps the registry's chip
  ([UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md)).

#### 8.5.1 Build checklist

Each item ships with a click test for every button, its guide section, its tutorial steps and its help entry, and deletes what it replaces.

| # | Screen | Replaces | Done |
|---|---|---|---|
| 1 | Number honesty (badges, dots, legend, the drawer's first line, export column, guard test) | unlabelled stored figures | ☐ |

### 8.6 The editors: one pattern for every object people author

How Drishti's authoring screens look and behave: tables and virtual tables, semantic models, Python-driven tables and models, people
and roles, and API keys. One shell and one set of rules, so a person who has learned one editor knows them all. The product owner chose
each design from mock-ups (2026-11-05); the mock-ups are in [mockups/editors/](mockups/editors) and are opened in a browser.

Which release builds what: tables, virtual tables, semantic models and Python-driven tables and models come with the BI foundation;
people, roles and API keys come with trust, RBAC and security, whose rules are settled in that release's design discussion (this
document fixes only their screens).

#### 8.6.1 The shell every editor shares

Mock-up: [g1-editor-shell.html](mockups/editors/g1-editor-shell.html), option **C** as the home, option **B** for every *+ New*.

- **Three panes.** Left: the objects (tables, models, Python tables) with search. Middle: the editor, with the **live YAML below it**,
  the line being edited highlighted. Right: a **live preview with checks** (rows, totals computed by the pivot engine, warnings,
  impact).
- **A Visual / YAML / Both toggle**, remembered per person. YAML edits validate as typed and show back in the visual side; a layman can
  keep the YAML collapsed.
- **The header**: where you are, the name, the status with versions (*draft v4*, *approved v3*), and Validate, Preview, History,
  Impact and **Propose for review**.
- **+ New** opens guided steps in plain language (option B); when the object exists it opens in the three-pane editor.
- **As built**: the shell is drishti-designer's `DesignerShell` and the YAML its `YamlPane` over drishti-inputs' `CodeEditor`
  ([ELEMENTS.md section 8.9](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/DESIGN.md)), the same for every designer: the table,
  model and Python editors, the Build workbench's canvas and YAML, the BI report designer's canvas, undo and YAML. Its look is mock-up
  g7's: **studio** (option A, the default: the left rail's tabs, the canvas with the YAML docked under it, the inspector, the preview),
  **side by side** (B: the canvas and the YAML side by side, the inspector a card by the selection) and **terminal** (C: a command line
  on Ctrl+K and the function keys F3 Validate, F4 YAML, F5 Preview, F7 History, F8 Impact, F9 Propose); each person's layout, mode and
  whether the YAML is open are kept by the server. A YAML edit is read on the server after a pause and each problem is marked at its
  line (a sign in the gutter, the list under the editor); the visual side keeps the last valid version.

#### 8.6.2 Tables and virtual tables

Mock-up: [g2-tables.html](mockups/editors/g2-tables.html), option **A** as the editor, option **C** as its Text toggle.

- **The source and its look-ups as rows**; **columns as a checklist** with the name here, where it comes from, its type, and computed
  columns as Rachana formulas. A look-up brings one row of another table by a key (many to one: `related(table.COLUMN, on = key)`).
  A plain table is the same editor with one source and no look-up.
- **Tables use look-ups; models join** (product owner, 2026-11-06): a table enriches its rows with look-ups and never multiplies them;
  combining tables row by row (one to many, several facts) is a semantic model's relationships (section 3).
- **Text toggle**: the same table as one Rachana statement (`table … from … select … where …`, look-ups as `related(…)` columns) with
  type-ahead.
- **A look-up across connectors shows its cost** (rows each side, memory, time) and is refused above a limit until the reader filters.
- The diagram (option B) is not an editing mode; it may appear later as a read-only picture of the look-ups and a model's relationships.

#### 8.6.3 Semantic models

Mock-up: [g3-models.html](mockups/editors/g3-models.html), option **A** as the editor, **B** as the Overview and the *+ New* steps,
**C** for a measure's details and the Access tab.

- **Tabs**: Overview, Tables, Fields, Measures, Hierarchies, Row rules, Masks, Access, each with a count.
- **Overview** answers four questions: what it is about, what people look at it by, what numbers it gives, who may see what. The same
  four questions are the *+ New model* steps.
- **A measure's ?** opens its card: the formula, a plain explanation, a worked test value, and where it is used.
- **Access** is a matrix of roles against rows, columns (masked or not) and editing.
- Whether a total adds up is the engine's answer, never the author's: ratios are computed per total.

#### 8.6.4 Python-driven tables and models

Mock-up: [g4-python.html](mockups/editors/g4-python.html), option **A** as the editor, **B** (the Notebook) to explore, **C**
(templates) for common cases; all three end in A.

- **Code beside its output contract**: the columns, types, keys and rules the code must return. The inputs, when it runs (on demand
  and cached per business date, or on each load of an input), and its compute pool and limits are on the same page; a sample run and its
  checks on the right.
- **Notebook → Turn into table**: cells explored on the server become a build function, and the contract is filled in.
- **Templates** (join and derive, resample, statistics per group, a file or feed from an approved source) write the Python and show it.
- A Python **model** is the same, with its measures declared in the contract.
- **Where it runs.** The sample run, the Notebook's cells and the table's rows when read all run on the server's compute pool `python`, in
  its strict sandbox: the inputs read as the person running it (row rules and masks), pinned libraries, the code's time and memory limits, no
  network (an approved source is read by the server and handed in as an input), files only in its own folder, every run audited; the rows are
  checked against the contract and a mismatch is refused in words ([rupaka/NOTEBOOK_AND_PYTHON.md section 19](ARCHITECTURE.md#291-one-python-runtime)).
  Where the server cannot run Python safely (compute off, Windows) the buttons are off and say why.

#### 8.6.5 People and access

Mock-up: [g5-people.html](mockups/editors/g5-people.html); all three options, as the three tabs of **Admin → People & access**.

- **People**: a searchable list; a person's page with sign-in (directory, MFA, last seen), roles, scope (packs, lens), powers,
  API keys, recent activity, and **what this person sees**.
- **Roles**: every role against every power on one page; built-in roles (from configuration) are locked.
- **Check access**: *can this person do this?* answered yes or no **with the reason** (the role, the rule and the attribute that
  decided it) and how to change it.

#### 8.6.6 API keys

Mock-up: [g6-apikeys.html](mockups/editors/g6-apikeys.html); all three options.

- **My keys** (everyone): what each key acts as (its owner, never more than the owner's rights), its scopes in words, its limits (only
  these models, only from this network), expiry and **last use** (when, from where, what), Rotate and Revoke.
- **+ New key** in steps: purpose, what it may do, limits and expiry, then the secret **shown once** (Drishti keeps only a fingerprint).
- **Admin → API keys**: every key with owner, scopes, expiry, last use and flags (expiring, unused, used from outside the network),
  bulk revoke, and the key policy (maximum lifetime, unused keys revoked, a rotation warning).

#### 8.6.7 Rules every editor follows

- **Nothing goes live without review**: a change is proposed and approved by another person (four eyes), versioned and audited.
- **Impact before change**: every editor shows what uses the object (models, Sutras, reports, boards, keys) before it is changed.
- **One grammar**: every formula, filter, row rule and computed column is Rachana, typed in drishti-inputs' code editor (one line for a
  field, the whole text for the statement) with the function catalogue and the editor's names as its completion.
- **Built from Drishti Elements, never by hand** ([ELEMENTS.md section 3.1](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/DESIGN.md)): every pane of
  fields is drishti-inputs' `Form` (live, with the formula widget for a Rachana field: the table's name, rows and look-ups, the model's
  Overview and masks, the Build workbench's inspector through drishti-designer's `Inspector`); the rows of a table of settings (a model's
  tables, relationships, measures, hierarchies, row rules, fields and access matrix; a table's source and look-ups and its columns
  checklist) are drishti-grid with cell editing (`E.rowGrid`): Enter, F2, a double click or typing edits a cell, Enter saves, Escape
  cancels, Ctrl+Z undoes; a select of the offered values, a checkbox that turns at once, and a formula cell that is drishti-inputs'
  one-line Rachana code editor completing from the editor's names and the functions (the grid's `code` editor). Each edit, paste or undo
  is one change of the document; a row's ?, Remove and the engine's "adds up?" are cells the editor draws.
- **One entitlement service**: row rules and masks are enforced on the server for every reader (BI, Pivot, Flight, the API).
- **Computed on the server**: previews, totals and Python runs happen on the server; the console only displays.
- **Under construction**: an editor or a part of one that depends on unbuilt work is hidden or marked from the registry
  ([UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md)).

#### 8.6.8 Build checklist

Each item ships with its tests (a click test for every button), its guide section, its tutorial steps (UI, command line and YAML) and
its help entry.

| # | Editor | Built in | Done |
|---|---|---|---|
| 1 | The three-pane shell, the Visual / YAML / Both toggle, the header, + New steps | BI foundation | ☑ |
| 1a | The shell on the designer kit (DesignerShell, YamlPane) in g7's three layouts; every designer on the kit (ELEMENTS.md 12.3) | Drishti Elements | ☑ shell, YAML; ☐ the editors' own panes |
| 2 | Tables and virtual tables (grid, Text toggle, cross-connector cost) | BI foundation | ☑ |
| 3 | Semantic models (tabs, Overview, measure cards, Access matrix) | BI foundation | ☑ |
| 4 | Python-driven tables and models (code and contract, Notebook → table, templates, the sample run on the compute pool) | BI foundation | ☑ |
| 5 | People & access (People, Roles, Check access) | Trust, RBAC and security | ☐ |
| 6 | API keys (My keys, + New key, Admin overview) | Trust, RBAC and security | ☐ |

## 9. Drishti Elements in Drishti

Drishti Elements is a separate project by the same owner: eight plain-JavaScript libraries (drishti-core, drishti-inputs, drishti-grid
with its pivot, drishti-chart with its maps, drishti-data, drishti-tree, drishti-graph, drishti-designer), their gallery and their docs,
in its own repository, [github.com/drishti-platform/drishti-elements](https://github.com/drishti-platform/drishti-elements), with its docs site at
[drishti-platform.github.io/drishti-elements](https://drishti-platform.github.io/drishti-elements/). Drishti uses it as an external, vendored component at a
pinned version. Everything about the libraries themselves (the design, the API, the contracts, theming, using them in an app, moving from
AG Grid) is in its docs, one home for each fact:
[DESIGN.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/DESIGN.md),
[API.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/API.md),
[CONTRACTS.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/CONTRACTS.md),
[THEMING.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/THEMING.md),
[USING.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/USING.md) and
[MOVING_FROM_AG_GRID.md](https://github.com/drishti-platform/drishti-elements/blob/v4.1.0/docs/MOVING_FROM_AG_GRID.md).
This page says how Drishti holds and uses it.

### 9.1 The pin

The release tree of a tag of Drishti Elements (built by its `python3 tools/elements/cli.py dist` in a fresh clone of the tag, never from a
working folder) is copied, unchanged, to `vendor/drishti-elements/<version>/` **at the repository root, outside the console's folder** (the Java build, the SDK typings and the
console read the same pin; the console's `/static/vendor/drishti-elements/` address is served from it by `elements_pin.mount`). **The pin has one home: the name of
that single folder.** `drishti-console/core/elements_pin.py` reads it (`VERSION`, the tree's `ROOT` on disk and its `URL` under the
console) and maps a static path as pages name it (`elements/drishti-grid-view/drishti_grid-view.css`, `css/drishti_tokens.css`,
`vendor/echarts/echarts.min.js`) to the vendored file (`static_path`, `static_url`). The tree holds the eight libraries (their modules,
bundles, type declarations and sheets), drishti-core's sheets (`css/`), the themes, the engines with their licences (`vendor/`: Apache ECharts
and ECharts GL, CodeMirror, Apache Arrow JS, the Natural Earth map shapes), the gallery, the two shared tables (`data/`), the build tool
(`tools/elements/build.py`), `LICENSE`, `README.md`, `CHANGELOG.md` and `drishti-elements.json` (the version, the libraries and the
SHA-384 of every file). Its licence is the owner's proprietary licence, the same as Drishti's (`static/vendor/VENDOR.md`).

### 9.2 How pages load it

A template names the copy through one global, `ELEMENTS_DIR` (`/static/vendor/drishti-elements/<version>`, set in `core/app.py` from the
pin): `{{ BASE }}{{ ELEMENTS_DIR }}/elements/drishti-grid-view/drishti_grid_view.js`. No template spells the version. `base.html` loads drishti-core's
bundle first, and drishti-core knows the folder it came from: a console script that needs another library's file or an engine asks it
(`Drishti.elements.core.staticUrl('vendor/echarts/echarts.min.js')`); inside an embed (`/embed/v2/`) the scripts keep the
embed routes beside them, which serve the same vendored files (`routes/embed_routes.py`, `routes/embed_v2_routes.py`). The live hub's
shared worker learns the folder from the page (`drishti_channel.js` adds it to the worker's address).

A page loads each library after the libraries it requires, as `drishti-elements.json` lists them: `base.html` loads drishti-core,
drishti-data, drishti-inputs, then drishti-chart before drishti-grid (the grid's bullet cells are drishti-chart's), each once; a page that
draws charts adds only ECharts (`vendor/echarts/echarts.min.js`), which drishti-chart looks up when it draws. The client-side renderer imports
the libraries' modules from the same folder and loads their bundles and the map shapes from it too.

### 9.3 The host script

`static/js/drishti_elements-host.js`, loaded by `base.html` straight after drishti-core's bundle, is the one place Drishti's routes are
told to Elements: `configure({ endpoints: { live: '/api/rdp', changes: '/api/changes', pivotPage: '/pivot', capabilities:
'/api/v1/data/capabilities' } })` (the live-set client, the grid's pivot link and the data client read them; with none they say the
feature is off), and `register` for Drishti's own libraries (section 4), so a page may load them by name with the loader.

### 9.4 Drishti's own libraries

One library stays in Drishti because it is a client of Drishti's server: **drishti-insight** (About and
Explain, search, approvals, workbook export). The client renderer is not a
library any more: every panel is Elements' painter (`drishti-views`) and Drishti's host part lives in the render folder (section 6).
They live under `static/elements/drishti-insight/`, listed in
`static/elements/drishti_elements.json` (no version of their own: the pin), and import the eight through the vendored copy's entry files
(`../../../vendor/drishti-elements/<version>/elements/drishti-core/src/drishti_index.js`). Their bundles are written by the vendored build
tool:

```bash
python3 vendor/drishti-elements/<version>/tools/elements/build.py \
  --root drishti-console/web/static --manifest drishti-console/web/static/elements/drishti_elements.json --header config/license-header.txt
```

Their Node tests are `drishti-console/tests/elements/*.test.mjs` (`test_elements_node.py`).

### 9.5 The two tables the server reads

`world-regions.yaml` (the grouping of countries into sub-regions and continents) and `formats.yaml` (the named formats) have their home
in Drishti Elements (`data/`), because both projects read them. `compute/drishti-rachana/pom.xml` adds the vendored `data/` folder as a
resource folder (the root `pom.xml`'s property `drishti.elements.version` names it; a guard holds it to the pin), so `WorldRegions.java`
and `Formats.java` read the same names from the classpath and git holds no second copy.

### 9.6 The render folder and the embed

`static/render/<version>/` (the public entry of the client-side renderer, its sheet and its integrity record) is Drishti's and is named after the pin; `tools/render_sheet.py` writes it. When the pin moves, a new folder is written and the previous one is removed: one renderer, one Elements version.

### 9.7 The gallery

Build -> Learn -> Elements gallery (`/elements`) opens the gallery of the vendored release tree, offline, with
`?visuals=/api/elements/visuals`: the hosted modules' visual types (a module's own kinds registered in drishti-chart) get their pages too.

### 9.8 The guards

- `tests/test_elements_vendored.py`: exactly one folder under `vendor/drishti-elements/`, its `drishti-elements.json` and the Maven property
  say the same version, `LICENSE` is there; nobody edits the copy (every file matches the SHA-384 of its manifest, nothing added); Drishti
  keeps no second copy of what moved; the host script registers Drishti's libraries as their manifest says.
- `tests/test_elements_version.py`: Drishti's bundles carry the pin, the render folder is named after it, every module's `elements:` range
  admits it, and no path into the copy names another version.
- `tests/test_vendor_licences.py`: the console's vendored folders and the engines inside the copy are on the licence allow list; Drishti
  Elements itself is the one proprietary row (the same owner and `LICENSE`).
- `tests/test_elements_guards.py`: no console script keeps a second implementation of what the libraries do (charts, grids, number
  formats, live connections). The libraries' own guards are Drishti Elements'.

### 9.9 Moving the pin

`static/vendor/VENDOR.md`, "Drishti Elements: updating the pin", lists the steps: the release tree of the new tag into
`vendor/drishti-elements/<new>/` (the old folder deleted), `drishti.elements.version`, the pinned paths of Drishti's libraries and pages,
their bundles, the render folder, the element sheets, and the guards.

### 9.10 Drishti's screens on the libraries

Each step is one branch with its gate; the screen moves, its old code is deleted in the same branch, the allow list of 11 shrinks, and
the screen's tests and screenshots are unchanged or deliberately updated.

1. **drishti-core**: formats, theme, API client, keymap, dialogs, resize; every script switches its formatter and its fetch.
2. **drishti-data**: one live connection, Arrow, the pivot source.
3. **drishti-grid, plain tables**: every server-rendered table (`drishti_tables.js` and `drishti_colfilter.js`), then tree rows and
   drills, then the renderer's tables.
4. **drishti-grid, the pivot**: the Pivot screen, the nested pivot panel, BI's matrix and tables, the basket's sheet, the
   playground's grid, the designer's grid.
5. **drishti-chart**: the renderer's charts, `drishti_view.js` and `drishti_charts.js`, BI's visuals, Chart any table, history charts,
   then the maps (the geo part, `drishti_chart-geohelper.js`); Vega-Lite visuals translated to the spec and Vega deleted (O1).
6. **drishti-inputs**: controls, forms, pickers, the code and formula editors (Build, Studio, the editors, BI).
7. **drishti-insight**: About and Explain, search, approvals, workbook export.
8. **The client renderer**: every panel drawn by Elements' painter (`drishti-views`) behind the same entry.
9. **The allow list empty**; the guard strict; the inventory regenerated into section 2.

#### 9.10.1 The migration checklist

One line per screen or part: what it is drawn with now, what was deleted, and how its numbers were checked. A screen is moved when its
old code is gone and its tests run against the new DOM with the same assertions.

| Screen or part | Moved onto | Status | Deleted | Numbers checked by |
|---|---|---|---|---|
| Pivot screen (`drishti_pivot.js`, `terminal/pivot.html`) | drishti-grid, `layout: 'wells'`, `clientAggregation: false`, `serverPivot` (/api/pivot/query, progressive, compare), Explain = provenance | **moved** | drishti-grid, the field list and zones, their CSS | `test_pivot_screen_browser.py`, `test_pivot_switches_browser.py`, `test_pivot_functions_browser.py`, `test_pivot_expand_browser.py` (grand totals per column against the sample), `test_pivot_grid_fmt.py` (`measureText`), a one-off old-against-new parity on a demo lake |
| Pivot functions' cards (why, what-if, functions) | drishti-inputs `DatePicker` for the two dates; the results stay plain tables (no sort, filter or paging) | **moved** | the two text date fields | `test_pivot_functions_browser.py` |
| Tree rows, the nested pivot (`drishti_tree-rows.js`) | drishti-grid pivot mode, `chrome: false`, the panel's own answer | **moved** | the call into the old grid | `test_tree_rows.py` (in Chromium), `test_render_behaviours_browser.py` |
| Tree rows, the table with children (`table.tbl-tree`) | drishti-tree's table tree (`treeTables`: the tree grid on drishti-grid's tree data, the org chart for one chain) | **moved** | the console's toggles, filter and funnels on trees, drishti-grid's `tree` and `treeVisibility` | `test_tree_rows.py`, `tests/elements/tree-panel.test.mjs`, `test_colfilter_browser.py`, `test_render_library_browser.py`, `test_render_parity_browser.py` |
| BI table, perspective grid, a report's rows and as-table views (`drishti_rupaka-grids.js`) | drishti-grid, `chrome: false`, conditional formats and terminal links as `decorateCell`, data bars, the engine's totals under the grid | **moved** | the table's own `<table>` and sort code, `.bi-sorthead` | `test_rupaka_reports_browser.py`, `test_rupaka_new_visuals_browser.py` (the engine's totals), `test_rupaka_wave_b_browser.py`, `test_rupaka_live_browser.py` (masks), `test_embed_report_browser.py` |
| Notebook result tables (`drishti_rupaka-notebook.js`) | drishti-grid | **moved** | the `<table>` | `test_rupaka_notebook_browser.py`, `test_rupaka_wave_c_browser.py` |
| Chart any table, View as table (`drishti_table-chart.js`) | drishti-grid | **moved** | the `<table>` | `test_table_chart_browser.py` (every row in the CSV) |
| BI matrix (`drishti_rupaka-matrix.js`) | drishti-grid pivot mode | **waits**: values on rows and the tabular layout (one column per row level) in drishti-grid first | | |
| The Pivot's chart of a selection | drishti-chart (`kind: 'bar'`, the diversification and the total beside the parts) | **moved** | its ECharts calls | `test_pivot_screen_browser.py` (the engine's gap, never one added up) |
| BI's visuals, Chart any table's chart | drishti-chart | **waits** for the chart migration (step 5) | | |
| BI date and time controls (`rupaka/report.html`, `notebook.html`) | drishti-inputs `DatePicker`, `DateRangePicker` | **waits** (step 6) | | |
| The pivot engine's key texts and formats (`drishti_pivot-engine.js`) | drishti-core formats | **waits** for the renderer 2.0.0 (it loads the file into host pages) | | |

The embed (the first Elements embed) loads drishti-core and drishti-grid with the console's scripts, and its view sheet carries the grid's style, so
an embedded view or report draws the same grid.

#### 9.10.2 Every designer, editor and authoring tool on the kit (the standing rule: no bespoke UI)

The survey of 2026-11-07 (grep for drags, inspectors, palettes, outlines, code and YAML editors, then each authoring screen read). The
old dataset wizard and model designer were deleted; nothing of them survives (the Datasets page's "New table" opens the
table editor, `/build/tables?new=table`; "the model designer" in two notes means the model editor).

| Screen (files) | On the kit | Still its own (moving next) |
|---|---|---|
| Build workbench (`build/drishti_*.js`) | canvas (flow `LayoutCanvas`), drags (`DragHub`), YAML tab (`YamlPane`, schema assistant), about box (`CodeEditor`), the form and controls tabs' re-ordering (`sortableList`), the inspector (`Inspector`: one live `Form` from the Rachana schema), its expressions (the `Form`'s formula widget, completing from `WB.expr.candidates`), the palette (`Palette`); undo stays the server's operation log | the data-shape tree (`drishti_build-shape-tree.js` → `Outline`) |
| BI report designer (`drishti_rupaka-design*.js`) | canvas (grid `LayoutCanvas`), undo (`SnapshotHistory`), settle, YAML tab (`CodeEditor` with completion), the Phone and Tablet orders (their drag `sortableList`, their model a `LayoutModel` breakpoint); the Format pane and every settings pane beside it (conditional formatting, interactions, tooltip page, page, report, theme, tile: live `Form`s, 8.2); the expression editor (`drishti_rupaka-expr-editor.js`: a one-line Rachana `CodeEditor`, its completion hook from the fields, measures, functions and keywords); the Visualizations (`Palette`), the wells' Add a field (`Form`); the Fields pane (drishti-tree's `TreeOutline`: folders, a date's parts, the badges, Move to the model, one branch per added dataset with its remove) | |
| Dataset designer: the table editor, virtual tables (`drishti_editor-table.js`) | the shell (`DesignerShell`), the YAML (`YamlPane`), the name, rows and look-up dialog (`Form`), every formula field (the `Form`'s formula widget) and the statement (`CodeEditor`, through `drishti_editor-formula.js`), the source and look-up rows and the columns checklist (drishti-grid editing) | |
| Model designer: the semantic model editor (`drishti_editor-model.js`) | the shell, the YAML, the Overview's name, title and words and the masks (live `Form`s), the rows of the tables, relationships, measures (the ? card, "adds up?"), hierarchies, row rules, fields and the access matrix (drishti-grid editing; formulas in the grid's `code` cell editor) | |
| Python table and model editor (`drishti_editor-python.js`) | the shell, the YAML | the code beside its contract (→ `CodeEditor` Python), the templates |
| + New steps (`drishti_editor-new.js`) | the shell | the guided steps (→ `Form`) |
| Sutra screen designer: Customize, Grid, Outline, Describe (`drishti_designer*.js`, `templates/designer/`) | the drags (`trackPointer`, `DragHub`), the Grid's formula bar (`CodeEditor` with completion), the Outline mode's tree (`Outline`), the columns checklist (`Form`'s checkboxes) | the panel handles (→ `LayoutCanvas` flow), the Grid's cells (→ `LayoutCanvas` grid), the settings and forms panels (→ `Inspector`) |
| Form designer (the workbench's Form and Controls tabs) | the cards' order by drag (`sortableList`) | their fields (→ `Inspector`) |
| BI Studio shell and theme designer (`drishti_rupaka-studio.js`, `drishti_rupaka-theme-designer.js`) | the shell (`DesignerShell`: the header and the designer's actions, the Explorer as its objects, the open items as `docs`, Problems and Query as its `dock`, the three layouts, four eyes through `propose`), the theme's settings and series colours (`Form`), the theme YAML (`YamlPane` in the shell's YAML panel, Visual / YAML / Both) | |
| BI items, workspaces, transforms (`templates/rupaka/item.html`, `workspace.html`, `transform.html`) | | the YAML and Python text areas (→ `CodeEditor`) |
| The Notebook's cells (`drishti_rupaka-notebook*.js`) | | its cells' code (→ `CodeEditor` Python) |
| Calculator, Pivot computed fields (`terminal/_calc.html`, `terminal/pivot.html`) | | their code areas (→ `CodeEditor`) |
| Admin › Connectors, Drishti*net (`templates/admin/_connector_dialogs.html`, `net.html`) | | the YAML areas (→ `YamlPane`) |
| Reader layout mode, arranging a screen, workspaces (`drishti_layout.js`, `drishti_screen-grid.js`, `drishti_workspace.js`) | | the pointer moves (→ `LayoutCanvas`, `trackPointer`) |
| Forms, record forms, subscriptions (`drishti_form.js`, `drishti_record-forms.js`, `drishti_subscribe-when.js`), the table editor's fields, BI's Format pane, the Build inspector's structured options (`build/drishti_forms.js`) | `Form` (live, embedded, steps, named fields, hooks, custom widgets, time, date-and-time, money: 8.2, "The forms on Form"); the alert form (`drishti_alert-form.js`: the server's schema from `core/alert_form.py`, embedded in its POST form) | the record forms' cells (→ drishti-grid editing) |
| Packs, lake files, lenses, editions, engines, settings (`drishti_pack-new.js`, `drishti_admin-*.js`) | a lake file's fields (drishti-grid editing); every Admin form (sixth pass below): Users, Roles, Access, Audit, Configuration, Connectors and the connector editor, Artifacts, Packs, a pack's page, Lakes and Lakes › Maintain (its row picks are drishti-grid's row selection), Drishti*net, Capacity, Health, Engines, Edits, Compute, Inbox, Caches, Collaboration, Data loads, Embedding, the uninstall dialogs, the domain module's Scopes (`Form`s from `core/admin_forms.py`, one machinery) | `drishti_pack-new.js`; `test_admin_forms_guard.py` holds `templates/admin/` at no raw `<input>`, `<select>` or `<textarea>` (allow-list empty) |
| Approvals' change views (`drishti_approvals.js`, `build/_diff.html`) | | the diffs (→ drishti-inputs' `CodeDiff`) |

**Second pass (the allow-list from 19 to 3).** On drishti-core's `trackPointer` (now with pointer capture) or the kit's `DragHub`: the
Sutra designer's Customize drags (parts and the kit's cards) and Grid drags (a cell onto another), the Outline's drags, the BI
designer's field and visual-type drags and its wells, a reader's layout mode, screen arranging, a workspace's panes (captured across
its frames) and a slider's thumbs; every HTML5 drag of these is deleted. On drishti-inputs' code areas (`<textarea data-di-code>`,
`upgradeCodeArea`: the text area keeps the value for its form and its page's script): the connector and Drishti*net YAML, the theme
designer's YAML, a BI item's and a workspace's YAML, the transform's Python and YAML, the Pivot's function code; the calculator draws its
`CodeEditor` in place. **Still on the allow-list**: the Sutra designer's Grid formula bar (its own suggestion list → `CodeEditor`
completion) and the Outline mode's tree (→ the kit's `Outline`), the workbench's data-shape tree (→ drishti-tree's `TreeOutline`). The editors' own panes in the table
above (inspectors and forms) are not drags or code areas, so the guard does not see them; they move with the forms builder's `Form`.

**Third pass (the allow-list from 3 to 1).** The Grid's formula bar is a `CodeEditor` (Rachana, `height: 'auto'`; Enter keeps, Shift+Enter
a new line, Esc goes back; its suggestions are the editor's completion hook); the Outline mode draws its tree with the kit's `Outline`
(sections and the "Drop a panel here" rows as fixed nodes, the host's `data-ol-*` attributes on the rows; a move becomes the server's
step: move, un-nest, or nest after asking where it opens). The editors' formula fields are `CodeEditor`s through `<input data-di-code>`.
The workbench's data-shape tree is on drishti-tree's `TreeOutline` (8.8): **the allow-list is empty**. The kit's `Outline` and
drishti-tree's `TreeOutline` are now one component (wip/e-admin-1: `drishti_outline.js`, 286 lines, deleted; `drishti_tree-outline.js`
292 → 526 lines with the nested nodes, the selection, the moves and the drag; the kit re-exports it; never two side by side).

**Fourth pass (the panes, wip/e-panes).** The Build workbench's inspector is the kit's `Inspector`: one live `Form` whose schema is made
from the Rachana schema (sections Required, the kind's options, Placement and heading; lists as repeatable groups; a tabs panel's body
by its kind; the structured options through `build/drishti_forms.js`'s converter); its header (the kind, About, Remove panel, Bind
field) is the host's `head`. Its expression fields are the `Form`'s new **formula** widget (`<input data-di-code="rachana">`, a
one-line `CodeEditor` with the host's completion), the hand-made completion list deleted; the palette is the kit's `Palette` over the
page's `DragHub`. The table editor's own formula widget folded into the `Form`'s. A new rule in `test_designer_kit_guard.py`: no
console script draws a label and an input in a loop over a schema's properties or fields (an inspector or form pane made by hand); its
allow-list (2: a lake's classifier and promote checkboxes, a BI transform's parameters) only shrinks and ends at 0.

**The BI designer's own panes.** The panes the guard does not see moved too: every settings pane of the report designer and
the theme designer (and, in the second BI pass, the Filters pane's editor, bookmarks, links, drill-through, the Phone and Tablet rows) is a `Form` through one helper (`Drishti.bi.formatPane.form`: fields, values, a handler per top-level field; each
control keeps its `data-*` hook, so tests and tutorials find it), and the ExpressionEditor is a one-line `CodeEditor` (the editor's
completion in place of its own list). Saved reports are unchanged: a field writes only when a person changes it, and what it writes is
what the old control wrote. The second BI pass moved the drill-through target (its fields a row of checkboxes, a field to add), the links between
datasets (repeatable rows), the bookmarks (each name a field; the new one's name and slicer choices a form), the Filters pane's editor (a
submitted `Form` whose fields follow the kind of filter through `when` and a dependent condition list, every control named as before;
Pick from the data a row of checkboxes), the Phone and Tablet rows' hide, wide and height, a report measure's name and formula, the
Copilot's question and a transform step's parameters (`drishti_rupaka-transform.js` off the form guard's allow-list). The Visualizations are drishti-designer's `Palette` (an entry's own `attrs`, data-* only, so `data-type` stays) and the wells' Add a
field a `Form` select. **The last pass**: the Fields pane is drishti-tree's `TreeOutline` (the one tree component; its field-list
hooks in 8.8: a field a button that adds it and drags through the page's `DragHub`, the badges as marks with their `data-*`
attributes, Move to the model a link mark, a date's parts and Hierarchies closed at the start, an added dataset a branch with its remove
action); its hand-made tree, search and CSS are deleted. The BI Studio shell is the kit's `DesignerShell` (the report and the theme
designer): the header with the designer's actions (each keeps its `data-*` hook: `data-save`, `data-publish`, `data-check`,
`data-undo`, `data-redo`, `data-preview`, `data-view-as`, `data-view-link`, `data-item-link`, `data-save-copy`, the AI's
`data-ai-draft` and `data-ai-suggest`), the status beside the name, the Explorer as the shell's objects, the open items above the
designer and Problems and Query in the dock under it; studio, side by side and terminal, remembered per person in this browser; the
terminal's `check`, `save`, `publish`; a workspace that requires review proposes through the shell's Propose for review (a note
for the reviewer). Deleted: `templates/bi/_studio.html`, the designers' own headers and the Studio's Explorer, tabs and dock CSS.
**Still their own: none** of the BI designer's panes.

**Fifth pass (the rows, wip/e-panes-2).** A document's rows are drishti-grid with cell editing through the editors' one helper
(`E.rowGrid`): the model editor's tables, relationships, measures, hierarchies, row rules, fields and access matrix, the table editor's
source and look-ups and its columns checklist, and Admin › Lakes' fields with their Classifier and Promote checkboxes. drishti-grid gained
the **`code` cell editor** (drishti-inputs' one-line `CodeEditor` in the column's `codeMode`, completing through its `complete` hook; the
completion keeps its own Enter, Tab and Escape) so a formula in a row is the same editor as everywhere else. With the BI pass's transform parameters on `Form`, the hand-made
form allow-list is empty (0) and capped at 0.

The alert form is a `Form` from the server's schema (`core/alert_form.py`), embedded in the page's POST form with every control named as
before (`routes/alert_routes.body_from` unchanged): the source, condition and trigger groups show through `when` (their `data-group` and
`data-when` hooks kept), the model's measures and the filters' fields arrive through `setOptions`, and the filters are an array of objects
the page writes into the hidden `model_query` (`drishti_alert-form.js` 218 → 191 lines, `alert_form.html` 163 → 69, `core/alert_form.py` new, 168: the hand-made groups,
the filter rows and the swapped column select deleted).

**Sixth pass (the Admin forms, part 2, wip/e-admin-2).** Every Admin template but the four of part 1 draws no control of its own. A
page puts `admin_form('<name>', ...)` where its fields go (a Jinja global, `core/admin_forms.py`, new, 271 lines): the builder makes the schema
on the server from the helpers of `core/form_kit.py` (new, 128: `text`, `area`, `select`, `radios`, `check`, `checks`, `date`, `file`,
`slider`, `group`, `host`) and answers the host, `<div data-di-form data-schema="{schema, value, options}">`, which drishti-inputs makes a
`Form` (`formOf`, `upgradeForms`; 8.2). Every field keeps the old control's name, so a page's GET or POST form submits what it always
did (Access, Audit, Users' and Scopes' searches, Configuration's search, each Edits switch with its reason), and its data attributes
(`hook`), so the scripts, tests and tutorials find it; what a page posts as JSON its script reads from the `Form` (`getField`), never
from the controls. **Checkboxes**: a ticked box submits `name=on`, an unticked one nothing, as before; a JSON body says `true` or
`false` for every box (a role's seven powers, a user's *Enabled* and *Must change*, Lakes' *Bind* and *Tell*, the connector's *on*, a
deploy's breaking-change box), never leaves one out. **Security pages**: Users and Roles keep every server check (the routes are
unchanged); the dialogs' `Form`s are per page, nothing per person is shared. The lists the server answers later (a plugin's names, a
pack's kinds, the lake targets, the file's fields) arrive through `setOptions`; a field that follows a choice uses `when` over a value
of the page's state (a user being edited hides the password; a lake that exists fixes its root, domain and kind as read-only). Two forms
are built in the page from a server's description, through the same `Form`: Capacity's inputs (from the planner's list: a fieldset per
group, a list of choices a select, a number read loosely) and the connector editor's settings (from the plugin's description: a group
per section, a secret masked, a boolean or a list of values a select with the default first, the settings without a field as rows;
the server's problems on their fields through `showErrors`). Templates, lines before → after: roles 78 → 66, users 76 → 64, net 335 →
320, lakes 92 → 76, capacity 130 → 125, artifacts 117 → 106, access 52 → 46, `_connector_dialogs` 71 → 65, health 55 → 46,
configuration 89 → 84, packs 167 → 164, pack_detail 192 → 190, connectors 86 → 79, `_uninstall_dialog` 53 → 53, caches, edits,
inbox, engines, audit and scopes one line shorter or the same; scripts: `drishti_admin-connectors.js` 633 → 630 (its hand-made fields,
extra rows and datalist deleted), `drishti_capacity-page.js` 464 → 470 (its hand-made inputs and their CSS deleted),
`drishti_roles.js` 172 → 166, `drishti_admin.js` 235 → 229; the rest within a few lines.

**Sixth pass, part 1, and the fold (wip/e-admin-1 into the train).** Collaboration, Data loads, Embedding and Lakes › Maintain were
converted in parallel on a machinery of their own (a second helper module, `formFromData`, the JSON in `data-di-form`); the fold leaves
one: `core/form_kit.py`'s helpers (`number` and `time` added, `text` and `check` as part 2 had them), one registry (`admin_form` in
`core/admin_forms.py`, the four pages' builders beside part 2's), one host (`data-di-form` + `data-schema`) and one entry (`formOf`,
`upgradeForms`). A page script that needs what JSON cannot carry calls `formOf(host, {onSubmit, check})`: on a Form `upgradeForms`
already drew, those options are added to it, so the order the scripts run in does not matter. The alert form's schema
(`core/alert_form.py`) uses the same helpers and host (`alert_form_host`, found by `formOf`); `core/form_schema.py` and `formFromData`
are deleted. Admin › Collaboration: the thread
search, Only hidden comments, Active holds only, the legal hold (the scope's own fields through `when`, the reason required), the
compliance export, the chain check and a comment's hide reason. Data loads: the history's filter embedded in its GET form, Announce a
load, and the expectations with each expected kind a repeatable row. Embedding: the filter, a new application (the JWK set shown for a
key through `when`, the scopes a row of checkboxes), the secret shown once, rotate's grace period. Lakes › Maintain: Select all and the
domain, the settings, a new schedule (the days a row of checkboxes, the time picker, the cron text); the tables are a drishti-grid with
row selection (a checkbox column, *Select all* in its head), never a checkbox per row of the page's own. The guard,
`test_admin_forms_guard.py`: no Admin template writes a raw `<input>`, `<select>` or `<textarea>` (a hidden input is not a field); its
allow-list is empty and its cap 0. The Build workbench's menus (Add panel, Bind
field, File, Ship, the command palette, a dropped field's kinds) are drishti-inputs' `Listbox` under a search ranked by `searchOptions`
(`build/drishti_menus.js` 132 → 119 lines; the hand-made listbox and its CSS deleted); `Listbox` gained `followActive` (the active option
is the selected one), and `searchOptions` ranks a label that is the word first.

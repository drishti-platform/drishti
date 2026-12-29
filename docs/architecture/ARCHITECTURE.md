<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Drishti — Architecture

*Revision 1.1 · 2026-09-30 · Author: Ashutosh Sinha*

> **Any data. Any domain. One grammar.**
> Drishti (दृष्टि, "sight") turns any record from any system into a dense,
> keyboard-driven, live terminal view — without a hand-built screen per product.

**New to Drishti?** [Section 5](#5-walk-through-one-request) follows one command from the keyboard to a live screen, and ends with [where to change what](#where-to-change-what). [Section 7a](#7a-how-a-screen-is-made-generic-not-bespoke) shows, with real outputs, how every screen is drawn by the same generic code.

---

## 1. Problem and intent

People look at hundreds of entity kinds: companies, economies, indicators, news topics, quotes, funds,
reference records. Each one traditionally gets a bespoke screen, written once and rotting forever.
The data changes shape faster than screens can be rebuilt.

Drishti inverts this. A screen is **not code** — it is the result of applying a
layout written in the declarative screen grammar **Rachana** (a **Sutra**) to a data document, with an **inference
engine** filling whatever the grammar does not say. A brand-new kind with
no Sutra at all still renders a usable view on day one; a Sutra makes it beautiful.

Entities and Sutras ship in the stock packs under `modules/*/packs/*/` (for example `QUOTE QUOTE-MSFT <GO>` opens the quote Sutra of the
`news-and-markets` pack, `ECON ECON-AUS <GO>` an economy of the `world-economy` pack).

### 1.1 Goals
1. **G1 One grammar** — every view in the product is a Sutra (explicit or inferred).
2. **G2 Any source** — data arrives through a plugin SPI (Delta Lake, JDBC, Aerospike, REST, files, S3, Kafka,
   ActiveMQ, RabbitMQ, public data feeds).
3. **G3 Linked** — every identifier that names another entity is navigable (`Linked entities`, breadcrumbs, `Alt+←`).
4. **G4 Live** — views tick; p99 end-to-end view latency is measured and shown in the top bar.
5. **G5 Provenance** — every view shows *how it was built*: Sutra + version, data fingerprint, source + generation.
6. **G6 Keyboard first** — command line (`<MNEMONIC> <ID> <GO>`), function keys per view, `F9 Raw JSON` always.

### 1.2 Non-goals (v1)
- Capture or booking of records (Drishti is read-only).
- Pricing or valuation on the server — values come from sources. A user may compute on a view in the browser with Calc ([USER_GUIDE.md](../guides/rupaka/CALC.md)); a server-side QuantLib service is proposed, not built ([QUANT_SERVICE.md (a plan)](../plans/QUANT_SERVICE.md)).
- A free-form page designer. Screens stay Sutras; the Build workbench and the Sutra Studio edit them with a preview, and the BI report designer lays out report pages ([ARCHITECTURE.md §28](#28-business-intelligence-on-the-table-layer)).

---

## 2. System context

```
                ┌────────────────────────── Users (browser) ──────────────────────────┐
                │  Landing · Terminal · Views · Workspaces · Monitors · Studio · Help │
                └───────────────────────────────┬─────────────────────────────────────┘
                                                │ HTTP(S): HTML pages + ONE SSE channel per browser
                                   ┌────────────▼────────────┐
                                   │  drishti console        │  Python · FastAPI · Jinja2
                                   │  (port 17480)           │  vendored Bootstrap/ECharts
                                   └────────────┬────────────┘
                                                │ REST + SSE under /api/v1 (JSON ViewModel, frames of patches; Arrow on request, 16.1)
                                                │ Authorization: Bearer <HS256 token minted per call>
                                   ┌────────────▼────────────┐
                                   │  drishti-server         │  Java 25 · Spring Boot 3.5
                                   │  (port 18480)           │  virtual threads
                                   │  ┌───────────────────┐  │
                                   │  │ drishti-engine    │  │  fetch → match → fingerprint
                                   │  │  rachana · infer ·│  │  → layout → links → bind → ViewModel
                                   │  │  graph · TopicHub │  │
                                   │  └─────────┬─────────┘  │
                                   └────────────┼────────────┘
                     SourcePlugin SPI (ServiceLoader; site jars in the lib folder)
     ┌──────────┬──────────┬──────────┬─────────┴┬──────────┬──────────┬──────────┬──────────┐
     ▼          ▼          ▼          ▼          ▼          ▼          ▼          ▼          ▼
   demo      file / s3    delta      jdbc     aerospike   rest     kafka     activemq /   feeds
 (pack      (JSON/CSV   (Delta     (Postgres  (records   (HTTP     (topics,  rabbitmq     (NY Fed,
 samples,   folders,    Lake, by   or any     per date)   JSON)    live)     (queues,     ECB, UST,
 ticking)   dated)      bus. date) driver)                                   live)        FRED)
```

Two things sit beside this picture. With **Drishti\*net** switched on (section 13a), several such servers gossip with each
other, each with its own sources, and any of them answers any request; the console is given one server and learns the
others. And every Python run (Transforms, python visuals, Python-driven tables, Notebook cells) is the server's, on its compute pool `python`
in a strict sandbox ([rupaka/NOTEBOOK_AND_PYTHON.md section 19](#291-one-python-runtime)); the console runs none.

**Deployment model — a departure from Pravaha.** The Drishti backend is always a
**Spring Boot application**; it is never shipped as an embeddable library. The Maven
modules are internal building blocks of that one application, each contributing its
beans through a module `@Configuration` class and `@ConfigurationProperties` records.
Domain classes (grammar, inference, pipeline) remain plain, constructor-injected Java
objects so they unit-test without a Spring context, but Spring is a first-class,
permitted dependency everywhere. The UI is a separate **Python console** laid out the
way MAYA's web layer is.

---

## 3. Core concepts

| Concept | Meaning |
|---|---|
| **Entity** | Any addressable record: `(kind, id)` → e.g. `(quote, QUOTE-MSFT)`, `(economy, ECON-AUS)`. |
| **Mnemonic** | Command-line alias for a kind: `QUOTE`, `ECON`, `MACRO`. Declared by packs (`mnemonics:` in `pack.yaml`); sites add more under `drishti.commands.mnemonics`. |
| **DataNode** | Immutable, source-neutral tree (object / array / scalar) holding the entity document. |
| **Source** | A plugin (`SourcePlugin`) that can `fetch`, and optionally `subscribe`, `search` and `reverse`; every document carries its *generation* (monotonic version). A **connector** is a named instance of a plugin with its own settings (`market-store` is a `delta` connector); it is a site resource kept as one file, `config/connectors/market-store.yaml`, that the registry watches and applies live, one connector at a time (see [../guides/DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors)). |
| **Fingerprint** | Stable hash of a document's **shape** (keys + types, not values or array lengths), shown as e.g. `b7df…1372`. Keys the layout cache. |
| **Rachana** | The declarative screen grammar (रचना, *composition*): so no product ever gets its own coded screen. |
| **Sutra** | One layout written in Rachana, versioned (`quote v1`): header strip, panels, bindings, formats, keys, links. |
| **Inference** | Rule engine that derives panels from shape when a Sutra is absent or partial ("Sutra X + inference"). |
| **Layout** | Resolved, data-free plan = Sutra ⊕ inferred panels. Cached per `(Sutra version, kind, fingerprint)`. |
| **ViewModel** | Layout bound to values: what the console renders. Serialisable JSON. |
| **Patch** | Minimal change to a ViewModel: one strip cell (`op: strip`), one whole panel (`op: panel`) or the provenance. Patches travel in **frames** over SSE when the source ticks. |
| **Link** | A reference from a field to another entity, resolved through the entity graph. |

---

## 4. The view pipeline

Every view, live or not, is built by `ViewPipeline` (`drishti-engine`) in the same stages. The stages work on
immutable inputs, so they are safe to run concurrently and their results cache well.

```
 "QUOTE QUOTE-MSFT <GO>"
        │
 ① Command    CommandParser + Mnemonics → EntityRef(kind=quote, id=QUOTE-MSFT)               ~µs
 ② Fetch      SourceRouter → EntityDocument (DataNode + Provenance)                       I/O, virtual thread,
                                                                                          drishti.sources.fetch-timeout (10s)
 ③ Match      SutraMatcher → highest-priority Sutra of the kind whose `where` holds (or none)   ~µs
 ④ Shape      ShapeFingerprinter → Fingerprint, cached per (entity, generation, date)     ~µs–ms
 ⑤ Layout     LayoutMerger: cache[(Sutra version, kind, fingerprint)] else Sutra ⊕ inference   cold ms, warm µs
 ⑥ Links      ReferenceCatalog.discover + chart sources → SourceRouter.fetchAll            I/O in parallel,
                                                                                          drishti.graph.link-budget (40ms)
 ⑦ Bind       Rachana Core's ViewBuilder: controls, panels (in parallel on the bind pool),    ~ms
              strip, title, keys, grid, phone; then the host stamps ref, provenance, timings
        │
   ViewModel {ref, mnemonic, title, strip, panels, keys, provenance, timings}
        └─► REST response  /  the first `view` event of a live stream
```

The ViewModel's every field, panel kind and live patch: [VIEWMODEL.md](VIEWMODEL.md).

Notes on each stage, checked against the code:

- **Fetch order.** `SourceRouter` tries the plugin routed for the kind (`drishti.sources.routes`), then
  `default-route`, then every other plugin that serves the kind. For **Live**, plugins that stream come first (and a
  real stream before the `demo` samples); for a **picked business date**, dated plugins come first. The first one
  that holds the entity answers. A dated plugin that holds the date (`SourcePlugin.coverage` is `HELD`) is
  authoritative for it: an entity it does not list is not held and the plugins behind it are not asked (searches list
  the kind only up to it). Nobody serving the kind is `DRS-1002`; nobody holding it is `DRS-1001`; a source error is
  `DRS-1003`; running out of time is `DRS-1004`; a *known at* read of a dated plugin without time travel
  (`SourcePlugin.timeTravel`) that may hold the date is `DRS-1007`.
- **Links before binding.** Linked entities (the entities a field names, the series behind a chart) are fetched in
  parallel within `link-budget`. Those that miss it are marked `pending` in the `Linked entities` panel; a later
  rebuild (the next tick, or a reload) fills them in.
- **Compile and bind are Core's.** Stages ① to ⑥ and what follows ⑦ are the host's (the lakes, augmenters, row rules,
  caches, profile links, provenance, live). Stage ⑦ is one call of Rachana Core's `ViewBuilder.build` with the host's
  `ScreenWire` (its augmenters and table rows), the linked entities as stored (`Request.withLinked`: Core masks them for the
  reader), the business date in the request's `AsOf` and `BindRunner.on(bindPool)`. So a Drishti view carries whatever the
  language and the ViewModel contract add (state, datasets, lazy panels, mask reasons, notices) with no copy to keep in step.
- **Failures stay local.** An expression that fails in the strip shows a dash; a failing panel binding shows an
  inline error for that panel only. The view still renders.
- **Timings.** Each ViewModel reports how long it took, per stage, in milliseconds
  (`"timings": {"fetch": 0.11, "layout": 0.14, "links": 0.15, "bind": 0.26, "total": 0.66}`).

---

## 5. Walk through one request

This follows a single command from the keyboard to the screen and then through one live tick, using `QUOTE QUOTE-MSFT` of the `news-and-markets` pack.

**1. The user types `QUOTE QUOTE-MSFT` and presses Enter.** While typing, `drishti_command.js` asks the console for
suggestions (debounced 60 ms, stale requests cancelled); the console forwards to the server
(`GET /api/v1/command/suggest?q=QUOTE%20QUOTE-M&limit=2`), which answers entries of `type` `entity` with `mnemonic`, `kind`, `id`, `title`,
`subtitle` and the `complete` text.

**2. The console resolves the command.** The form goes to the console's `GET /go?q=QUOTE QUOTE-MSFT`. The console
calls the server's `POST /api/v1/command` with `{"text": "QUOTE QUOTE-MSFT"}`, receives `{"ref": {"kind": "quote",
"id": "QUOTE-MSFT"}, "mnemonic": "QUOTE"}`, and redirects the browser to `/v/quote/QUOTE-MSFT`.

**3. The console renders the first paint.** For `/v/quote/QUOTE-MSFT` the console calls
`GET /api/v1/views/quote/QUOTE-MSFT`. Each call carries `X-Drishti-User`, `Authorization: Bearer <token>` (when sign-in
is on; the console mints a fresh HS256 token for every call) and `X-Drishti-As-Of` when a business date is picked.
On the server, `TokenFilter` turns the token into a `Principal`, `Entitlements` checks the role and pack may open
`quote`, `AsOfResolver` resolves the business date, and `ViewPipeline.view` runs the stages of section 4. The answer is the ViewModel
(`ref`, `mnemonic`, `title`, `strip`, `panels`, `keys`, `provenance`, `timings`; every field is in [VIEWMODEL.md](VIEWMODEL.md)): the router found the quote in the connector
routed for the kind; `SutraMatcher` chose `quote v1`; inference added what the Sutra did not say ("+ inference"); linked entities were fetched
and given badges from the pack's `badges:` expressions. The console renders the panels with the Jinja macros in
`web/templates/_macros/panels.html`, main-area panels on the left and `area: right` panels on the right.

**4. The page goes live.** The page does not open its own stream. `drishti_live.js` subscribes `view:quote/QUOTE-MSFT` on the
browser's single channel (`drishti_channel.js` → the hub in `drishti_live-hub.js`, a SharedWorker shared by every tab → console
`GET /api/channel?s=view:quote/QUOTE-MSFT&s=alerts`). The console opens
the server stream for that subscription (`GET /api/v1/views/quote/QUOTE-MSFT/stream`) and relays its events, each wrapped with its subscription
(`{"ch": "view:quote/QUOTE-MSFT", "d": …}`). Every stream starts with the full view (`event: view`), then sends `event: frame` events, each with
a `seq`, a `generation` and `patches` (`{"op": "strip", "index": …, "cell": …}` or `{"op": "panel", "panel": …}`).

**5. A tick arrives.** A source with a live feed bumps the entity's generation. `TopicHub` (one topic per
entity, one source subscription however many people watch) puts the new document in a latest-wins slot and
delivers it at most once per 50 ms frame. The `ViewStream` for this client rebuilds the view (layout from cache,
so only binding runs), `PatchDiffer` compares it with what the client holds, and the result goes into the client's
one-slot `FrameMailbox`. The client's writer thread sends it as a `frame`: only the strip cells and panels that changed travel.

**6. The browser applies it.** The console turns non-chart panel patches into ready HTML (same macro as first
paint) before relaying them; `drishti_live.js` replaces the strip cell's text and tone, swaps the panel, moves chart data in
place, and flashes what changed. The top bar's `Live, p99 N ms` comes from `GET /api/v1/health/live` (`streams`, `topics`, `frames`, `p50Ms`, `p99Ms`).

### Where to change what

Each row names what to change for a common need and the document that explains it.

| I want to... | Change | Read |
|---|---|---|
| Read a new store (a database, a topic, a folder, a service) | A connector: a file `config/connectors/<name>.yaml` with `plugin:` and `settings:` (or Admin → Connectors); the pack names it in `routes:` for the kinds it serves, and may carry a `connectors:` template for it | [../guides/DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors), [DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md#10-connectors-choosing-combining-and-writing-one), [CONFIGURATION.md](../admin/CONFIGURATION.md) |
| Add a domain (new kinds, commands, links) | A pack folder `modules/<module>/packs/<name>/` with `pack.yaml`, `sutras/`, `samples/`; enable it with `DRISHTI_PACKS` | [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which) |
| Change how one screen looks | Its Sutra (`*.sutra.yaml`), or a Design in the Build workbench, proposed and approved | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md), [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) |
| Change how a figure is formatted | `fmt:` in the Sutra; named formats in the pack's `config/formats.yaml` | RACHANA_REFERENCE.md |
| Change how inference reads field names | The pack's `config/semantics.yaml` | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#inference-the-screens-drishti-draws-with-no-sutra) |
| Add a panel kind | The engine (`Binder` and the panel model) and a console renderer (`_macros/panels.html`) | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one), [BUILD_GUIDE.md](../guides/DEVELOPER_GUIDE.md) |
| Decide who may see what | `roles:` in `pack.yaml` (kinds, `raw`), `drishti.security.redact` (fields shown as `•••`), the Admin pages | [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md) |
| Add a command word | `mnemonics:` in `pack.yaml` (or under `drishti.commands` for a site) | BUILD_GUIDE.md |
| Add a link between kinds | `graph.fields` in `pack.yaml` and `link(...)` in the Sutra | BUILD_GUIDE.md |
| Change the sentence the About drawer says about a kind | `kinds.<kind>.about` in the pack's `config/about.yaml` (a `${...}` template over the document); for a generated pack, the about source in `tools/packgen/` | [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#72-about-text-and-glossary) |
| Explain a field (term, meaning, unit, sign) | `glossary.<field path>` in `about.yaml`, or a shared `vocabulary.<name>` entry in the lowest pack that owns the concept (the glossary layer and field hints are step 4 of [RACHANA_REFERENCE.md › About this page: the design of context help](../guides/RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help); section 3.9 says what is in today) | BUILD_GUIDE.md |
| Change how the drawer looks or behaves | `drishti-console/web/templates/_macros/about.html` and `terminal/_about.html`, `static/js/drishti_about.js`, `static/css/drishti_about.css` | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help) |
| Change what the explanation says about the layout and the data | `ExplainService`, `PageContext`, `EmptinessReason` (`drishti-engine`, package `explain`), `MatchTrace` (`SutraMatcher.explain`); the endpoint is `ExplainController`; limits under `drishti.explain.*` | [API_REFERENCE.md](../guides/API_REFERENCE.md), [CONFIGURATION.md](../admin/CONFIGURATION.md) |
| Decide who may share, comment or be mentioned | the role power `roles.<role>.collaborate` (on unless removed); `drishti.collab.packs.<pack>.share-enabled`; `mentionable-roles`, `directory.scope`, `share.max-recipients`, `limits.*` under `drishti.collab` | [CONFIGURATION.md](../admin/CONFIGURATION.md), [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md) |
| Change what a note or comment may contain, or what is masked in it | `drishti.security.redact` (the fields), `drishti.collab.text.on-masked-copy` and `deny-patterns`; the logic is `NoteText`, `Entitlements.maskedValues`, `CommentRenderer` | CONFIGURATION.md, §3.10 |
| Switch on email, or change what it says | `spring.mail.*`, `drishti.collab.console-url`, `email.enabled`; per pack `packs.<pack>.email.content` (`comment`, `title`, `link-only`); templates in `drishti.collab.email.templates-dir`; the code is `EmailNotifier`, `OutboxDispatcher`, `MailRenderer` | [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#122-collaboration-email-and-the-outbox) |
| Add another channel (a chat bridge) | one more `Notifier` bean: `ShareService` and `ThreadService` hand every bean the audience, so neither service changes | [ARCHITECTURE.md §31](#31-collaboration-write-back-and-approvals) (phase 2) |
| Keep, hold or export what people wrote | `drishti.collab.retention.*` and `packs.<pack>.retention-days`; legal holds and the export through `/api/v1/admin/collab` (`CollabPurge`, `HoldService`, `ExportService`, `ChainVerifier`) | [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#123-retention-legal-holds-and-the-compliance-export) |
| Change how the Share dialog, the inbox or the Discussion tab look or behave | `drishti-console/web/templates/terminal/_share.html`, `inbox.html`, `_discussion.html`; `static/js/drishti_share.js`, `drishti_inbox.js`, `drishti_alerts.js`, `discussion*.js`; `static/css/drishti_collab.css` | [ARCHITECTURE.md §31](#31-collaboration-write-back-and-approvals) (console design) |
| Let people search a kind by filling in a form | the `form:` section of `pack.yaml` (fields, types, operators), or a Design's Form tab; people open it with `FORM <pack>` | [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#46-form-the-search-form-of-a-kind), [USER_GUIDE.md](../guides/USER_GUIDE.md) |
| Let people choose what a panel shows | `controls:` in the Sutra (dropdowns, sliders, date ranges), read by panels as `ctl.<id>` | [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#controls) |
| Tell Drishti a batch of data landed (refresh, verify, tell people, flag late data) | `POST /api/v1/packs/{pack}/loads` from your ETL; what a pack expects is its `loads:` section | [DATA_GUIDE.md](../guides/DATA_GUIDE.md#1-telling-drishti-new-data-has-landed) |
| Reach a source over TLS or through a proxy | `tls.*` and `proxy:` in the connector file | [DATA_GUIDE.md section 10](../guides/DATA_GUIDE.md#10-tls-and-the-outbound-proxy), [DATA_GUIDE.md section 10 (proxy)](../guides/DATA_GUIDE.md#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers) |
| Make a dataset, report or board (business intelligence) | YAML files in `config/rupaka/` (watched) or the BI pages (workspaces, designer, Model view); the query runs on the server over DuckDB with the reader's masks and row rules | [README.md](../guides/rupaka/README.md), [MODELS_AND_DATASETS_FOR_REPORTS.md](../guides/rupaka/TABLES_AND_MODELS.md#1-models-and-datasets-what-a-report-reads), [REPORT_FILE_FORMAT_STATEMENTS.md](../guides/rupaka/REPORT_FILE_FORMAT_STATEMENTS.md#1-the-report-file-pages-visuals-filters-and-slicers), [ARCHITECTURE.md §28](#28-business-intelligence-on-the-table-layer) |
| Show a view inside another web application | register the application in Admin → Embedding; the page uses `<drishti-view>` | [INTEGRATION_GUIDE.md](#30-the-client-renderer-and-drishti-elements) |
| Use a language model, or an MCP tool server | a provider file in `config/ai/` or `config/mcp/` and `drishti.ai.enabled` / `drishti.mcp.enabled` (both off by default) | [ADMIN_GUIDE.md › 27.1 Model providers](../guides/ADMIN_GUIDE.md#271-model-providers), [ADMIN_GUIDE.md › 27.2 The MCP client: other servers' tools, behind Drishti's policy](../guides/ADMIN_GUIDE.md#272-the-mcp-client-other-servers-tools-behind-drishtis-policy) |
| Run several servers as one (Drishti\*net) | the files of `config/net/` (`node.yaml` with `enabled: true` and the cluster key, a seed in `peers/`), or Admin → Cluster → Files; members advertise a real address, never a loopback one | [OPERATIONS_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet), [tutorial 22](../tutorials/22-a-cluster-of-three.md) |
| Lay a report out on paper (a statement, one per recipient) | `layout: statement` on a report page and the report's `statement:`; BI Studio's Paper tab | [STATEMENTS.md](../guides/rupaka/REPORT_FILE_FORMAT_STATEMENTS.md#4-statements-paginated-reports-page-exact-one-per-reader) |
| Make something that failed (a pack, a connector, a provider) try again | nothing: it is retried with backoff; Retry now in Admin | [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#138-retries-what-failed-is-tried-again-by-itself) |

---

## 6. Rachana — the screen grammar — and Sutras written in it

Rachana is the grammar; each Sutra is one YAML document written in it (ADR-017, which supersedes ADR-011's
Markdown Sutras). The first key, `rachana: 1.2`, is the language version, so the grammar can evolve without
misreading old files; `description`, `notes` and a per-panel `description` carry the prose. Files are named
`<name>.v<N>.sutra.yaml` and are found by scanning, recursively, the site directories (`drishti.rachana.dirs`, default `./sutras`) and every enabled
pack's `sutras/` folder (`modules/<module>/packs/<pack>/sutras/<area>/…`). `SutraBuilder` validates each one at load against the panel
kinds' required and allowed options and reports problems with line and column (codes `DRS-2001`, `DRS-2002`; the
detailed checks are 2009–2012 and 2020–2039; the About files add 2040–2047, search forms 2060). Any other file in a Sutra folder (a `.sutra.md`, a plain `.yaml`)
is reported as `DRS-2004` with the fix. Because the grammar is plain YAML, `RachanaSchema` generates a JSON Schema of
it from `PanelKind`, the formats and the served kinds, served at `GET /api/v1/rachana/schema`; Studio's editor and
any schema-aware editor complete and check Sutras with it. With `hot-reload` on, file events reload changed files (debounced 250 ms); every watcher in the JVM (Sutras, packs, connectors, BI, AI, MCP) shares one `WatchService` and one dispatcher thread through `SharedWatchService` in `drishti-common`, so a process holds one inotify instance however many contexts or folders it watches; an
invalid edit keeps the last good version and is listed at `GET /api/v1/sutras/problems`. Bindings use a small,
compiled, side-effect-free expression language (**Rachana-EL**) — not scripting.

A real Sutra, abbreviated (`modules/news_and_events/packs/news-and-markets/sutras/quote.v1.sutra.yaml`, after its copyright comment):

```yaml
rachana: 1.7
sutra: quote
version: 1
description: "A quote and recent price history for a ticker, as the yfinance connector computed them."
match: { kind: quote, priority: 10 }
title: { pill: "Market watch · Quote", id: $.QUOTE_ID, with: $.NAME }
strip:                                   # header key figures (at most 8)
  - { label: Price, bind: $.PRICE, fmt: price2, emphasis: true }
  - { label: Change, bind: $.CHANGE, fmt: signed2, tone: sign }
  - { label: Change %, bind: $.CHANGE_PCT, fmt: pc2, tone: sign }
panels:
  - { use: series-line@1, with: { id: history, title: "Closing price", rows: $.HISTORY, x: DATE, y: CLOSE, fmt: price2, key: F2 } }
  - { use: news-and-markets/price-bars@1, with: { key: F4 } }
  - { use: data-provenance@1 }
keys: { F9: raw }
```

**Panel kinds** (the `PanelKind` enum, twenty-two): `kv`, `table`, `tabs`, `line`, `area`, `hbar`, `ladder`, `links`,
`status`, `provenance`, `markdown`, `gauge`, `surface`, `waterfall`, `histogram`, `scatter`, `candlestick`, `graph`, `timeline`, `pivot`,
`metric`, `map`. The chart and aggregate kinds are bound
by `ChartBinder` under the `drishti.panels` limits and drawn by `static/js/drishti_charts.js`; [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one)
describes every kind in depth. The full grammar is in
[RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md). A new kind is added to the enum (with its required and allowed
options) and to the binder on the Java side, plus a Jinja macro in `_macros/panels.html` and its client-side
handling on the console ([section 7a](#7a-how-a-screen-is-made-generic-not-bespoke) maps each kind to its macro).

**Formats** (`fmt`) are named and config driven: the core set is `formats.yaml` of Drishti Elements (`data/formats.yaml` of its vendored copy, a resource of drishti-rachana: [ELEMENTS_IN_DRISHTI.md](THIN_CONSOLE_DESIGN.md#95-the-two-tables-the-server-reads))
(`text`, `amount0`, `amount2`, `signed0`, `signed2`, `pct0`, `pct2`, `price2`, `compact` (4.1m), `date`, `dmy`), a
site file can be named in `drishti.rachana.formats-file`, and packs add their own (the `world-economy` pack's
`config/formats.yaml` adds `pc1`, `pc2`). **Tones** (`sign`, `threshold`, `status`) colour
values through theme tokens only, and always pair colour with a glyph or sign (WCAG, as MAYA requires).

Versioning: a view records `Sutra name vN` in its provenance; every version stays loadable. With review on
(`drishti.governance.enabled`, ADR-013), a Studio save becomes a proposal that an approver makes live.

---

## 7. Inference engine

Inference (`drishti-inference`) is a **scored rule system** over the document's shape — deterministic, explainable,
and run on the cold path only (results are cached by fingerprint). Each rule proposes panel candidates with a
score; `InferenceEngine` packs the winners into areas (`main`, `right`) under density limits, and builds the header
strip itself from the top-scoring scalars (at most 8). A `Linked entities` panel (`refs`) is always added.

| Rule (`Rules.java`) | Detects | Proposes |
|---|---|---|
| `LegsRule` | 2–4 structurally similar objects with many fields (legs, tranches); or 1–8 records that hold lists of their own (legs with cashflows with fixings) | `tabs` of `kv`; or `tabs` with `panels:` (a `kv` and a table or tree table per list) |
| `HomogeneousArrayRule` | array of objects sharing most keys | `table`; numeric columns right-aligned; totals for amount-like columns |
| `TermStructureRule` | array keyed by tenor-like values (`1M`, `5Y`, dates) with one numeric | `line` chart |
| `DistributionRule` | small map/array label → number | `hbar` |
| `TimeSeriesRule` | array of `{date, value…}` sorted by date | `ladder` |
| `NestedObjectRule` | object of scalars | `kv` panel, column count by field count |

The strip comes from top-level scalars ranked by semantic weight (money, rate, date); references (an id pattern such as `^ECON-[A-Z]+$`)
are found by the entity graph, not by a rule (section 8). Semantic hints come from field names and value shape
(`*price*`, `*rate*`, ISO dates, currency codes, tenor strings) and from config: the core
`compute/drishti-inference/src/main/resources/inference/semantics.yaml` plus each pack's `semantics:` file. Every inferred
panel carries `"inferred": true`, and the provenance label says `+ inference`; Sutra Studio can show the inferred
layout as a Sutra to start from (`GET /api/v1/studio/inferred/{kind}/{id}`).

---

## 7a. How a screen is made: generic, not bespoke

A Sutra is **not** compiled to JavaScript or HTML, and no code is generated from it. It is YAML that the server reads
and interprets: `SutraBuilder` turns it into a model, `LayoutMerger` combines it with what inference proposes into a
**data-free layout**, and `Binder` (with `ChartBinder` for the chart kinds) binds that layout to one document into a
**JSON ViewModel**. The console draws every ViewModel with the same page template and **one Jinja macro per panel
kind**, and the browser runs the same generic scripts on every page: charts, tables, tabs, keys and live patches.
Every entity of every mnemonic, in every pack, goes through this one path. There is no screen per product, per kind
or per mnemonic.

```
 modules/<module>/packs/<pack>/sutras/**/*.sutra.yaml        the entity's document (any connector)
          │  SutraBuilder (load, validate)                    │
          ▼                                                   ▼
   Sutra model ── SutraMatcher ─► LayoutMerger ◄── InferenceEngine (shape rules)
                                       │
                         Layout: data-free, cached per (Sutra version, kind, fingerprint)
                                       │  Binder, ChartBinder (drishti-engine)
                                       ▼
                         ViewModel JSON   GET /api/v1/views/{kind}/{id}
                                       │
   console   terminal/view.html ─ _macros/view.html (title, strip) ─ _macros/panels.html (one macro per panel kind)
                                       │
   browser   drishti_view.js (tabs, keys, line, area, surface) · drishti_charts.js (waterfall … graph, donut, map) · drishti_tables.js,
             drishti_tree-rows.js, drishti_pivot.js · drishti_live.js (frames from the live channel, same macros server-side)
```

What is code and what is configuration:

| Layer | Written once, used by every kind | Written per pack or kind |
|---|---|---|
| Server | `SutraBuilder`, `SutraMatcher`, `InferenceEngine`, `LayoutMerger`, `Binder`, `ChartBinder`, `PatchDiffer` | nothing |
| Console | `terminal/view.html`, `_macros/view.html`, `_macros/panels.html`, `api_routes._panel_html` (live patches) | nothing |
| Browser | `drishti_view.js`, `drishti_charts.js`, `drishti_tables.js`, `drishti_tree-rows.js`, `drishti_pivot.js`, `drishti_live.js` | nothing |
| Pack | — | YAML only: Sutras (or none), fragments, `form:`, `columns:`, `pivot:`, `semantics:`, formats |

The stock packs hold 76 Sutras (`modules/*/packs/*/sutras/`) and the UI kit and packs 28 fragments (`config/ui-kit/fragments/` and the packs' `sutras/common/`); all of them are
drawn by the one page template and the one macro file. Search, query by form and the pivot are generic in the same
way (the examples below).

### Example 1: Sutra → ViewModel → HTML

**The Sutra.** `QUOTE QUOTE-MSFT` matches `modules/news_and_events/packs/news-and-markets/sutras/quote.v1.sutra.yaml`. Its strip and its panels, which it takes from fragments:

```yaml
match: { kind: quote, priority: 10 }
strip:
  - { label: Price, bind: $.PRICE, fmt: price2, emphasis: true }
  - { label: Change, bind: $.CHANGE, fmt: signed2, tone: sign }
panels:
  - { use: series-line@1, with: { id: history, title: "Closing price", rows: $.HISTORY, x: DATE, y: CLOSE, fmt: price2, key: F2 } }
  - { use: news-and-markets/price-bars@1, with: { key: F4 } }
  - { use: data-provenance@1 }
```

A fragment (`config/ui-kit/fragments/`, or a pack's `sutras/common/`) is a list of panels, still only YAML.

**The ViewModel.** The server binds the layout to the document (`GET /api/v1/views/quote/QUOTE-MSFT`): a `strip` of cells (label, formatted
`text`, `emphasis`, the JSON `path` of the value) and the `panels`, each with its `id`, `kind`, `title`, `code`, `key`, `area`, `inferred` and `data`, and a
`provenance` block naming the Sutra, its version and the source. The ViewModel is the whole contract between server and console: labels, formatted text,
tones, links and the JSON path of every value. Nothing in it says "quote" to the console.

**The macro.** For each panel the page calls `panel(p)` in `drishti-console/web/templates/_macros/panels.html`; it
draws the frame (`<section>`, header, code, key, download and help) and dispatches on `p.kind` in `pbody`: a `kv` panel calls the macro `fields`, a
`table` the macro `table`, and so on one to one. A field with a `link` becomes an anchor to `/v/{kind}/{id}`; `data-path` is what the About drawer,
the live flash and the export read. When a tick changes the panel, the console renders it again with the same `panel` macro
(`routes/api_routes.py`, `_panel_html`) and `drishti_live.js` swaps it in (section 10).
**Panel kind → macro → browser script.** One to one, for all twenty-two kinds of the `PanelKind` enum:

| `kind` | Macro in `_macros/panels.html` | Drawn or enhanced in the browser by |
|---|---|---|
| `kv`, `status` | `fields` | none (plain HTML) |
| `provenance`, `markdown`, `metric`, `gauge` | inline in `pbody` | none |
| `table`, `ladder` | `table` (through `pivotable`; `drill` when the Sutra has `levels:`) | `drishti_tables.js`, `drishti_colfilter.js`, `drishti_tree-rows.js`, `drishti_pivot.js` (the Pivot tab) |
| `tabs` | `tabs` (each tab's body is again `pbody`) | `drishti_view.js` |
| `line`, `area` | `chart` (`data-chart` JSON) | `drishti_view.js` (ECharts) |
| `hbar` | `bars`, or `donut` with `shape: donut` | none; `drishti_charts.js` for the donut |
| `surface` | `surface` (`data-surface` JSON) | `drishti_view.js` (heatmap or 3D) |
| `links` | `links` | none |
| `waterfall`, `histogram`, `scatter`, `candlestick`, `graph` | the macro of the same name (`xchart`, `data-xchart` JSON) | `drishti_charts.js` |
| `timeline` | `timeline` | none |
| `map` | `geomap` | drishti-chart's geo part, `drishti_charts.js` |
| `pivot` | `pivot`, `pivot_table` | `drishti_tree-rows.js`, `drishti-grid` |

### Examples: a kind with no Sutra, query by form, search and the pivot

**A kind with no Sutra** renders from inference alone: `provenance.layout` is `inference only`, `sutra` is `null`, every panel says `"inferred": true` and why
(`explanation`), and the strip is the top-ranked scalars. The ViewModel has the same shape as with a Sutra, so the same template and macros draw it.
`GET /api/v1/studio/inferred/{kind}/{id}?name=<sutra>` returns what inference made as a Sutra to start from; the step from there to a finished
Sutra is in [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#from-an-inferred-layout-to-a-sutra).

**Query by form.** `FORM funds <GO>` goes to `/form/funds` (`drishti-console/routes/form_routes.py`, `form_page`); the form is the pack's `form:` block
(`modules/external_data/packs/funds/pack.yaml`). The route asks the server for the form (`GET /api/v1/forms/funds?kind=fund`: the fields with their operators and
the values the data holds), and `core/forms.py` groups the fields for `web/templates/terminal/form.html`, which has one branch per field **type** (`text`,
`number`/`amount`, `date`, `enum`, `id`, `bool`), never per pack or field. The address holds the criteria; `forms.criteria_from` reads them and the server compiles
them to the search grammar (`POST /api/v1/forms/{form}/{kind}/compile`, answering `{"command": "..."}`). The route runs that command as any search
(`GET /api/v1/search?q=...`) and the page shows it with Copy and Edit as text, then the results table. Masks, kinds per role and packs per user apply because
it is an ordinary search. A pack adds a form by adding YAML; no form has code of its own. The reference is [USER_GUIDE.md](../guides/USER_GUIDE.md#query-by-form).

**Search and the pivot.** Plain words that are not a command go to `/s?words=...`; the console asks `GET /api/v1/phrase?text=...` what the words mean and
the page says *Your words make this search:* and links the structured query. The structured search (`<MNEMONIC> where ... <GO>`) is one call,
`GET /api/v1/search?q=...`, answering the query, the kind, the compiled condition, the columns and labels, the rows (each a `ref`, a title and values),
`scanned`, `matched`, `elapsedMs` and, where the pack declares `pivot:` for the kind, a `pivot` block. `/s` (`routes/terminal_routes.py`, `search`) renders
`web/templates/terminal/search.html` for every kind: a table whose columns come from the pack's `columns:` for the kind (each row links to `/v/{kind}/{id}`),
a chart of the rows and, with `pivot:`, a **Table | Pivot** switch drawn by `drishti_pivot.js`. A kind without `columns:` gets columns from the condition and the
documents; a kind without `pivot:` gets the table alone. The grammar is in [USER_GUIDE.md, Search by value](../guides/USER_GUIDE.md#search-by-value) and
[Asking in plain words](../guides/USER_GUIDE.md#asking-in-plain-words).
### When code is needed

YAML covers new kinds, packs, screens, forms, searches and pivots. Code is needed only to give the grammar or the
platform a new capability, and then it serves every pack:

| Need | Code to write | Where |
|---|---|---|
| A new panel kind | the enum entry with its required and allowed options; its binding; its macro; its client script if it draws anything; its help entry | `PanelKind` (`drishti-rachana`), `Binder` or `ChartBinder` (`drishti-engine`, package `bind`), `drishti-console/web/templates/_macros/panels.html` (`pbody` and a macro), `drishti-console/web/static/js/drishti_view.js` or `drishti_charts.js`; [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#panels-the-twenty-two-kinds-and-developing-a-new-one), [BUILD_GUIDE.md](../guides/DEVELOPER_GUIDE.md) |
| A new kind of store (a source plugin) | a `SourcePlugin` (`fetch`, optionally `subscribe`, `search`, `reverse`) in a plugin module; after that each store is a connector file | `SourcePlugin` (`drishti-api`), a module under `plugins/` such as `drishti-plugin-file`; [DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md#105-the-sourceplugin-spi) |
| A new computed measure | the computation: a Java engine (as the platform engines, [ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md)) or a Python engine behind a `reactive` connector; its result is then an ordinary kind, drawn by the generic view | [REACTIVE_CONNECTOR.md](../connectors/types/reactive/README.md) |

### The hand-built pages and why

Some pages are hand-built. Each is a product feature that works across packs and kinds, built on the same server
APIs, entitlements and masks as the generic view; none is a screen for one product or one mnemonic.

| Page | Routes | Templates | Why it is its own page |
|---|---|---|---|
| BI Studio, report viewer and the BI pages | `/bi/…` | `templates/bi/` | Reports and models over datasets (DuckDB on the server), a different job from one entity's view. [README.md](../guides/rupaka/README.md) |
| Admin | `/admin/…` | `templates/admin/` | Running the system: users, packs, connectors, lakes, Drishti\*net |
| Sutra designer and Build | `/designer`, `/build/…`, `/studio` | `templates/designer/`, `templates/build/`, `templates/studio/` | Tools that write Sutras; their previews are the generic view's macros. [RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench) |
| Data map | `/datamap` (`DATAMAP <GO>`) | `terminal/datamap.html`, `static/js/drishti_datamap.js` | The packs' kinds and joins, checked against the data (`/api/v1/datamap`). [CLI_REFERENCE.md › 20.5 The data map](../guides/CLI_REFERENCE.md#205-the-data-map) |
| Landing and Home | `/`, `/t` | `landing.html`, `terminal/home.html` | Entry pages: the command line, recent entities, the watch list |
| Workspaces and Monitors | `/w/…`, `/m/…`, `/alerts` | `templates/workspace/`, `templates/monitor/` | Arrangements of generic views and searches, saved per user; a workspace pane is a `/v/…` view. [USER_GUIDE.md](../guides/USER_GUIDE.md#workspaces) |
| Help centre | `/help/…`, `/what` | `templates/help/` | Renders the repository's guides and the packs' Knowledge pages |

---

## 8. Entity graph and navigation

- **Reference catalog** (`drishti-engine`, `graph.ReferenceCatalog`) maps identifier patterns and field names to kinds.
  Packs declare them in `pack.yaml` (`graph: {id-patterns, fields, badges}`), sites add more under
  `drishti.graph.id-patterns` and `drishti.graph.fields`, e.g. `^ECON-[A-Z]+$ → economy`.
- The `Linked entities` panel shows label, target, a **badge** computed from the target by a Rachana-EL expression
  (`drishti.graph.badges`), and a status (`resolved`, `pending`, or denied with the reason).
- Navigation keeps a **breadcrumb trail per browser tab** (`drishti_view.js`); `Alt+←` goes back. Reverse links (an entity → the entities that name it) and **F8 Impact** (`/api/v1/impact/{kind}/{id}`) are answered by plugins that implement
  `SourcePlugin.reverse`, rolled up along `drishti.graph.impact.follow`.

---

## 9. Command suggestions (type-ahead)

As in a market-data terminal, the command line suggests while the user types, in a dropdown under the input:

```
┌ QUOTE QUOTE-M█ ─────────────────────────────────────────────────────────────────────┐
│ QUOTE  <id>   <kind> · <title> · <subtitle>                                          │  ← highlighted
│ QUOTE  <id>   <kind> · <title> · <subtitle>                                          │
└────────────────────────────────────────────────────────────────────────────────────┘
```

- **What it matches**, by the state of the input:
  - an empty or partial first token matches **mnemonics** (`Q` → `QUOTE Quote and price history`, …);
  - after a mnemonic, it matches **entities of that kind** by identifier or name;
  - a bare identifier matches any kind, with the mnemonic filled in;
  - recently viewed entities (`drishti.commands.recent-size`, 20 per user) rank first.
- **Engine:** `SuggestionService` merges the mnemonic table, the per-user recent list and `SourcePlugin.search`.
  Plugins are queried in parallel on virtual threads within `drishti.commands.suggest-budget` (30 ms); late answers
  are dropped, except that an answer is never empty while a source is still warming: with no hit at the budget, the first source
  that has one is waited for, up to `drishti.commands.suggest-grace` (400 ms) more. Each plugin answers from an in-memory `HitIndex` (`drishti-api`), so most queries take microseconds.
- **API:** `GET /api/v1/command/suggest?q=QUOTE%20QUOTE-M&limit=10` →
  `[{type, mnemonic, kind, id, title, subtitle, complete}]` (see section 5 for a real answer).
- **Console:** `drishti_command.js` debounces by 60 ms and cancels stale requests with `AbortController`. ↑/↓ move, `Tab`
  completes, `Enter` (`<GO>`) opens, `Esc` closes; matched characters are highlighted; ARIA `combobox`/`listbox`.

### 9.1 Several business days

A connector keeps the newest business day's ids by default. With `index.days` above 1 it keeps that many days, and a
type-ahead for a past business date answers from that day's own ids, never from another day's.

- **Date keys everywhere.** The index is a map of business date to day segment, for every query, today included. "Live"
  or "current" is resolved to a concrete business date (the kind's newest date) before the lookup and the day is found by
  that date; there is no "empty" or "current" key. A kind that has no dates uses the explicit key `UNDATED`.
- **Structure** (`DatedHitIndex`, `drishti-api`). Per kind: one dictionary of ids, each stored once, sorted for prefix
  binary search, with title and subtitle; and one compact bitmap per business day marking which ids existed that day. A
  prefix search is a binary search in the dictionary and a membership test in the day's bitmap.
- **Tiers.** The newest day and, by default, the closed days are on the heap. When the connector's `index.max-memory` is
  reached (or `index.storage: mmap` is set) a closed day is written once to a **segment file** (`DaySegment`): ids sorted
  and compressed in blocks of 128, read with **positional reads** of an open file channel (no memory map: a mapped
  file's blocks are freed only when the garbage collector unmaps it, so `df` would keep counting a deleted day). The
  block index (first id and offset per block) is on the heap; a prefix search binary-searches it, reads and decodes one
  or two blocks, and keeps a small bounded LRU of decoded blocks per segment (`index.block-cache`, 16). **Release is
  deterministic**: every lookup holds the segment (a reader count); a roll, a disk-cap eviction, a reload swap or a
  stale or corrupt file *retires* it, which removes the file and closes the channel as soon as the last running lookup
  lets go, so the disk is free at once and a lookup racing a retirement never fails (it looks again at the current
  segment). A day neither tier holds is built on demand: the connector answers as it
  always did (the newest day's ids) while the day is built in the background.
- **Files.** Under `drishti.index.dir` (`DRISHTI_INDEX_DIR`; default `<data dir>/index`, which is `./data/index`; never the temporary folder), one folder per
  connector, capped by `index.max-disk`. A file is written under a temporary name in its folder and moved into place
  atomically, ends in a CRC, and records the **watermark** of its source (a load time, a table version, a snapshot, a
  folder's modification time). After a restart a file is reused only if the source's watermark is unchanged; otherwise
  the day is rebuilt. A truncated or corrupt file is deleted and treated as absent, and temporary files left by a crash
  are removed at the next start.
- **Freshness.** The newest day updates (streams on arrival; tables on `refresh-seconds`). A data-load signal
  (the loader's load time, a Delta commit, an Iceberg snapshot, a replaced DuckDB file, a changed folder or file) rebuilds
  the kept past days in the background. On a business-date roll the new date's segment is added, the "today" pointer
  moves (one immutable snapshot swap, so readers are lock-free and never see a half-rolled index), the oldest day's
  bitmap or file is dropped, and dictionary ids no kept day holds are purged: memory and disk stay flat. `max-memory` moves
  the oldest closed days to disk (or drops them without a disk) early; `index.max-disk` drops the oldest segments.
- **Reload (admin and automatic).** `DatedHitIndex.reload(kind, day)` rebuilds chosen days from the source on a
  background thread: the new day is read in full, written (a heap day's bitmap; a disk day's temporary file, then an
  atomic move), and swapped in in one step, so the old day keeps answering until the new one replaces it and a reader
  never sees a mix. A day that cannot be read keeps its old content and shows the error. **One job per connector**: a
  manual reload and the automatic check share the same slot (a second request is refused with `409 DRS-5032`; an
  automatic cycle that finds a job running is skipped), so they never overlap. The automatic check
  (`index.reload-every`, default `10m`, `0` = off; per kind with `index.kinds.<kind>.reload-every`) runs on one shared
  daemon scheduler: each connector's first check is jittered, and a cycle compares every *past* day (the newest day has
  its own faster refresh) with the watermark recorded when it was built (load time, Delta commit, Iceberg snapshot,
  file modification time) and rebuilds only the days whose watermark changed; a source with no reliable watermark (S3,
  a table without a load time) has each past day rebuilt once per cycle. Rebuilds of one cycle are spaced by a random
  pause so a lake is not hit all at once. This is what catches a **past day restated with no signal**. Admin: `GET` and
  `POST /api/v1/admin/connectors/{name}/index[/reload]` ([API_REFERENCE.md](../guides/API_REFERENCE.md)); the status gives, per
  kind and day, ids, tier, bytes, build time, whether it is rebuilding and the last error, and the automatic check's
  last check, next check and last change found.
- **Warm-up.** After start, past days are built in the background, newest first; start-up is not delayed.
  `index.warm: lazy` builds a day on the first search for it instead.
- **`index.any-recent-day: true`.** A bare id on the newest date may also suggest ids seen only on earlier kept days,
  marked `last seen <date>` in the subtitle.
- **Health.** Admin, Health and the connector page show per connector: `type-ahead index: 5 days (4 on disk, 0.1 MB),
  1,200 ids, 0.3 MB, warm`. The connector's cache statistics add `indexDays`, `indexDaysOnDisk`, `indexIds`,
  `indexMemoryMb`, `indexDiskMb` (the segment files' real size), `indexWarm`, `indexReloadEvery`, `indexLastCheck`,
  `indexNextCheck`, `indexLastChange`, `indexReloading`.

The settings are in [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiindex--the-multi-day-type-ahead-index). Streaming
connectors keep the newest day only. Measured: a prefix lookup over 100,000 ids a day for five days takes 0.002 ms on
the heap and 0.04 ms from a segment file read with positional reads (548 KB on disk for 100,000 ids)
([CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#161-the-servers-knobs)).

---

## 10. Live updates

```
 SourcePlugin.subscribe ──► TopicHub (one topic per EntityRef, one source subscription, single writer)
                                │  latest-wins slot; at most one delivery per 50 ms frame (leading edge)
                                ▼
                           ViewStream (one per client view): rebuild with cached layout, PatchDiffer
                                │  rebuilds never overlap; a change during one causes exactly one more
                                ▼
                           FrameMailbox (one slot per client, pending frames merge)
                                │
                                ▼
                           SSE writer (virtual thread): `view` once, then `frame` events, `: hb` every 15 s
                                │
                                ▼
                           console channel (ONE per browser tab) ──► drishti_live.js applies patches
```

- **Rebuild and diff.** Each rebuild uses the cached layout and is diffed against what the client holds; only
  changed strip cells, changed panels and the provenance travel. (Expressions also report their paths, so
  path-targeted re-binding is possible; measurement showed rebuild-and-diff is fast enough. See DATA_ARCHITECTURE.md.)
- **Chart sources tick too.** A view also listens to the topics of the entities its `line` charts read from (the
  series behind a chart).
- **Static views.** A picked business date, or a source that does not stream, gets one `view` event and the stream
  ends; no live slot is held.
- **Capacity.** `drishti.live.max-streams` (20,000) caps view, monitor and live-table change (`/rdp/changes`) streams
  together; the slot is taken atomically before any work. Over the cap the request is refused with `DRS-5001` ("too many live
  streams on this server"). `drishti.live.max-streams-per-user` (64, counted per user, and per `embedApp/user` for an embedded
  application's user) caps what one person may hold; past it the request is refused with `429 DRS-9051`, in words naming the
  setting. The console carries 32 subscriptions per browser, so two browsers fit. CLI > environment
  (`DRISHTI_LIVE_MAX_STREAMS_PER_USER`) > `application.yaml` > default.
- **One channel per browser.** Browsers allow six connections per site over HTTP/1.1, shared by all its tabs, so the
  number of live connections must not grow with tabs or panes (a channel per tab froze a seventh tab, UX-01). No page
  opens its own `EventSource`: views, the alerts bell, monitors and every workspace pane subscribe through
  `drishti_channel.js` to one hub per browser (`drishti_live-hub.js`, in a SharedWorker; without one, in a tab elected with a Web Lock
  that relays over a BroadcastChannel), which holds the browser's single channel
  (`/api/channel?s=view:quote/QUOTE-MSFT&s=alerts&s=monitor:<name>`, at most `live.max_subscriptions`, 32). A key
  held by several tabs is subscribed once; later subscriptions are added to the open channel with
  `POST /api/channel/{id}`. Frames are still built per signed-in user: the hub only serves tabs whose session
  fingerprint (`<meta name="drishti-live">`) matches the channel's (`who`). A tab hidden for 10 s gives its
  subscriptions back and repaints from fresh data when shown. Page loads never wait for the channel. The console
  closes each upstream server stream within seconds of the browser going away. Details in [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md#1-live-updates).
- **Latency.** The top bar's `Live, p99 N ms` is a rolling (30 s) HdrHistogram of source tick → frame built,
  published at `GET /api/v1/health/live` and as the Prometheus gauge `drishti_live_latency_p99_milliseconds`.
- **Live data: three rate layers.** Three different jobs limit the rate of live data, and each has exactly one mechanism (never two for one job).
  1. *Server push* (bytes on the wire): per subscription, the newest per identity. A view stream is one frame per `drishti.live.frame` (50 ms,
     latest wins in a per-client mailbox); a standing query has its throttle per group; a live table (`/api/v1/rdp/changes`) is conflated by
     `everyMs` (the newest row per key each interval; the console asks for `rupaka.live.min_interval_ms`). Each live-table reader is written from
     its own bounded queue (`drishti.live.changes-queue`, 10,000 frames): a reader that stops reading holds up only itself, and one that falls
     that far behind is sent one `gap` and the stream ends, so it reads the table again (row changes are never dropped one by one).
  2. *Client re-ask rounds* (server round trips): Rūpaka's `B.live.coalesce`, the re-ask round limiter: never two rounds in flight, at most one
     per `rupaka.live.min_interval_ms`. It draws nothing. (The live-grid adapter's `askEvery` for aggregates is the same job; folding the two is a
     follow-up for the next Elements minor release.)
  3. *Client draws* (paint cost): `Drishti.pace` of the Elements kernel only: at most one draw per `minMs`, always the newest value, a hidden
     page draws once when shown. Reached by `consume.follow` (reports, wall tiles), the live Sutra page (`drishti_live.js`), live grids
     (`drishti_live-feed.js`, the adapter's paint hook) and a painted view's patches (the paint option `liveMinMs`, which the client renderer
     takes too). Unset `liveMinMs`: a paint in the next animation frame, as before.

  The one interval is `rupaka.live.min_interval_ms` (console, 100 to 5000, default 250), read in one place (`core/live_rate.py`); renaming it to a
  platform-level key goes to the breaking release. Capacity: `drishti.live.max-streams` (server-wide) and `drishti.live.max-streams-per-user`
  (64, `429 DRS-9051`, in words) count view, monitor and live-table streams; each follows CLI > environment (`DRISHTI_LIVE_MAX_STREAMS_PER_USER`)
  > `application.yaml` > default (docs/admin/CONFIGURATION.md).

  *Wiring a blotter to Kafka: what is already guaranteed.* A blotter follows a Kafka topic through the same live-table path, so a feed at Kafka rate
  already costs a browser at most four grid writes and four pushed frames a second per table, newest row per key; a slow browser never delays
  another; a user cannot hold more than the per-user cap. With no broker the connector says live updates are paused (not down) and logs no error, and a blotter's snapshot read is handed on at once (the connector answers `false` while the broker is waiting or lost) so the lake's snapshot is served in well under two seconds, with live marked paused; the live deltas start when the supervisor reconnects. Nothing needs Kafka to start.
- **Alerts and monitors.** The alert engine (`drishti-server`, `AlertEngine`) subscribes to the topics of every
  entity an enabled rule watches, evaluates each rule's Rachana-EL condition on every frame and fires on the
  false → true edge. A monitor stream holds one `ViewStream` per row and multiplexes their strip patches as `row`
  events.

---

## 11. Business dates and history (ADR-012)

Every read is for a business date. The console keeps the user's choice (**Live**, or a picked date) and sends it
as `X-Drishti-As-Of` (and `X-Drishti-Known-At` for "as known at"); it never reads data itself. The server's
`AsOfResolver` and `BusinessDates` resolve it on the configured calendar (`drishti.business-date.calendar`: `USNY`,
`GBLO`, `EUTA`, `JPTO`, `CATO` (Toronto), or joint such as `USNY+GBLO`), rolling weekends and holidays back to the previous business
day, and the `AsOf` value travels through the pipeline, links, impact and suggestions to every plugin. Live streams;
a picked date is a static snapshot.

Dated sources stamp `Provenance.businessDate` and are tried first for a picked date:

| Plugin | How it is dated |
|---|---|
| `delta` | Delta Lake through Delta Kernel: `<root>/<domain>/<kind>/business_date=yyyy-MM-dd/`; `root` may be local or object storage (`s3a://…`, through `LakeStore`); time travel answers "as known at" |
| `file`, `s3` | dated folders `<root or prefix>/<yyyy-MM-dd>/<kind>/<id>.json`, newest on or before the date |
| `jdbc` | a query that uses `:asOf` |
| `aerospike` | an Aerospike lake: a record per row of a table's set, read through Drishti Lake like the Delta lake ([the Aerospike store](../guides/stores/aerospike.md)) |
| `feeds` | keeps dated observations of public feeds |

```
console ──X-Drishti-As-Of──▶ AsOfResolver ─▶ BusinessDates ─▶ ViewPipeline ─▶ SourceRouter ─▶ dated connectors first
                                                                                         └─▶ undated (demo, rest, …)
```

Named connectors (one file each in `config/connectors/`, written at the first start from a pack's `connectors:` template when absent; `drishti.sources.connectors` still works but is deprecated) give each domain its own lake
connector, e.g. `reference-store` and `news-store`. Lake retention, compaction and vacuum run outside the server
(`tools/lake/`, `deploy/lake-maintenance.yaml`; see OPERATIONS_GUIDE.md).

---

## 12. Domain packs

The core carries no industry. A **domain pack** (`modules/<module>/packs/<name>/pack.yaml`) holds everything specific to one:
kinds, Sutras, mnemonics, identifier patterns, reference fields and link badges, roles, semantic hints and formats,
connectors, starter workspaces, help guides and sample data.

- **Loading.** `drishti.packs.enabled` (`DRISHTI_PACKS`, default `default`: the distribution's packs, else the kernel's and every module's) lists the packs, found in the
  modules' `packs/` folders. Before any bean is built, `PackEnvironmentPostProcessor` loads them and adds
  their content as the **lowest-precedence** property source, so site configuration always wins. No core module
  depends on `drishti-packs`; they only read ordinary properties.
- **Inheritance (ADR-015).** A pack may say `extends: [parent, …]`. Enabling a pack loads its ancestors too: enabling `market_data` also loads
  `core`. The order
  is a C3 linearisation (`PackLineage`, as Python orders classes): where related packs define the same mnemonic,
  field, badge, role, route or connector, the child wins over its parents and the rightmost parent over the others;
  every override is reported (`drishti.packs.overrides`). Unrelated packs defining the same thing stop start-up and
  name both packs, and a kind always belongs to exactly one pack.
- **Per-user packs.** Installed packs are what the server runs; an admin **assigns** packs to users (default
  `drishti.packs.default-for-users`), and each user chooses which assigned ones are **active**. A kind owned by an
  inactive pack cannot be opened (`PackAccess`).
- **Shipped packs** (`modules/*/packs/`, 13): `core` and `gleif` (reference_data), `market_data`, `world-economy`, `world-development`, `national-statistics`,
  `oecd`, `central-banks`, `funds` and `us-equities` (external_data), and `news-and-markets`, `official-news` and `gdelt-events` (news_and_events).

`GET /api/v1/packs` lists the loaded packs; the console reads their console content from the same folders. See
[BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which) and ADR-010.

---

## 13. Module layout (Java)

Maven multi-module reactor on `spring-boot-starter-parent`, `groupId com.ash.drishtiplatform.framework`, Java 25 (Java 25 only), packages
`com.ash.drishtiplatform.framework.<module>…`, `package-info.java` everywhere.

The kernel's Maven modules and the four parts (kernel, module, engine, connector) are [MICROKERNEL.md](MICROKERNEL.md) section 1; the module layout a developer works in is [DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md) section 1.

**Inside `drishti-server`** (packages of `com.ash.drishtiplatform.framework.server`): `api` (the controllers), `security`, `governance`, `collab` (shares, threads, compliance, bridges), `connectors` (connector files and the manager), `deploy` and `registry` (pack archives, the signed registry), `design` (the Build workbench's Designs), `explain` (About this page and Ask), `embed` (Drishti Elements), `loads` (data loads), `reports` (scheduled reports), `pivot`, `calc`, `layout`, `ai` (the AI and MCP endpoints), `cli` (the Java `sutra` tool), `net` (Drishti*net: the node, its endpoints, the call filter that checks the cluster key) and `bi` (Rūpaka: workspaces and catalogue, datasets and the DuckDB query engine, reports, boards, governance, live tables).

**Naming** (Pravaha convention): `XxxController`, `XxxProperties` (records bound via `@ConfigurationProperties`),
DTO holders `ApiDtos`, `ApiExceptionHandler`, `XxxRegistry` / `XxxCatalog` instead of "Repository" (identity's
Spring Data repositories in `identity.db` are the exception).

---

## 13a. Several servers as one (Drishti*net)

How a production cluster is deployed (roles, counts, sharding, high availability, load balancing, zero
downtime) is [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md), the deployment reference.

Off by default ([CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet), [OPERATIONS_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)). With `config/net/node.yaml` switched on, a server is a **node**:
`NetService` keeps the member table and runs a gossip round every second on a virtual thread (push-pull with three random members over
`POST /api/v1/net/gossip`, probes, suspicion, death), saves `<data dir>/net/peers.json` and rejoins from it after a restart. `NetCallFilter`
(before the token filter) checks the cluster key on every call between nodes. What each node offers, and the routing of a request to the
node that can answer it, sit behind the source router (`SourceRouter`), so nothing above it learns about the cluster.
`IdentitySync` and `StateSync` copy users, roles and user state between nodes over signed batches; a peer's change that would leave a node
with no enabled administrator is repaired as it is applied (audited `last-admin-kept`). A member advertises only a real address
(`HostAddress`: `advertise-url`, else this machine's primary IPv4 with the port; loopback and wildcard addresses are refused in the files
and never kept from gossip).

```text
   console ──► any node (B)            A ◄──gossip──► B ◄──gossip──► C
                 │                      every node: the member table, saved to <data dir>/net/peers.json
                 └ NetCallFilter (cluster key) ─► TokenFilter ─► controllers ─► SourceRouter ─► local sources
```

## 14. Concurrency and performance

| Concern | Approach |
|---|---|
| Request I/O (fetch, links, search) | Spring MVC on virtual threads (`spring.threads.virtual.enabled`); the engine's `drishtiVirtualExecutor` runs one virtual thread per fetch, with a deadline (`orTimeout`) |
| CPU work (bind) | Bounded `ForkJoinPool` (`drishti.engine.bind-parallelism`, 0 = one per core); panels bound in parallel |
| Live state | One topic per `EntityRef`, one source subscription each (connected exactly once, even when subscribers arrive together); ticks land in a latest-wins slot and a single flush per frame delivers them; frames are timed by a small platform-thread scheduler (`drishti-frame-*`); one drainer per view stream, failed rebuilds retried with backoff |
| Caching | Caffeine in the engine: layouts (`layout-cache-size`, 10,000, keyed by Sutra version, kind and fingerprint), fingerprints (`fingerprint-cache-size`, 100,000, keyed by entity, generation and date), compiled expressions (`drishti.rachana.expression-cache-size`, 10,000). Connectors keep their own caches (Delta partitions by size, `cache-mb`; Kafka documents; RocksDB disk caches). The Delta plugin's loads that do I/O use async caches loading on virtual threads, so no lock is held during I/O. A Sutra change clears the layout cache. Admins see and purge the engine's, history's and the connectors' caches at **Admin → Caches** (`GET /api/v1/admin/caches`); a module engine has its own `reload`, BI its dataset refresh. Every cache and memory-mapped file, its bound and the proposals to bound them all are in [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#15-sizing-memory-cpu-and-disk) |
| Locks | `ReentrantLock` around anything that can block (file I/O, network, subscribes): on Java 25 `synchronized` no longer pins a virtual thread (JEP 491); the code base keeps `ReentrantLock` for blocking work as its one way (`NoBlockingUnderSynchronizedTest`). `synchronized` remains only around short in-memory sections. Read-modify-write of shared records happens under the record's lock on the *current* value |
| Publication | State that readers need together is published in one volatile write of an immutable snapshot (Sutra registry, search index); readers never lock |
| Native resources | RocksDB generations are reference counted: a call enters the current generation and leaves after, and a retired generation closes only when its last caller has left, so a nightly clear or a purge never frees memory under a running read |
| Schedulers | The plugins' shared scheduler runs on virtual-thread workers, so a slow refresh or scan never delays another plugin's ticks or the nightly cache clearing |
| Back-pressure | One coalescing `FrameMailbox` per live client (pending frames merge, newest value wins), bounded alert queues; a slow client costs one slot, never a growing queue |
| Proof | Race tests reproduce each hazard with many threads and fail on the unsafe version: lockout under parallel guessing, admin changes against late sign-ins, the last-admin rule, simultaneous topic subscribers, index rebuilds during search, the stream cap, and RocksDB clear/close under 32 threads |
| Targets | warm view p99 < 50 ms, cold (first fingerprint) p99 < 150 ms, tick → screen p99 < 40 ms, 10k concurrent SSE subscribers per node (see CLUSTER_GUIDE.md for measured numbers) |

---

## 15. Configuration (config driven everywhere)

Precedence (low → high): pack content → `application.yaml` → `application.local.yaml` (git-ignored, imported from
the working directory) → environment variables → `--key=value` arguments. `${VAR:default}` interpolation; no
secrets in tracked files. The full key reference is [CONFIGURATION.md](../admin/CONFIGURATION.md).

| File | Owns |
|---|---|
| `kernel/drishti-server/src/main/resources/application.yaml` | server port, actuator, every `drishti.*` default: `sources`, `business-date`, `security`, `identity`, `rachana`, `governance`, `engine`, `packs`, `commands`, `live`, `graph` |
| `modules/<module>/packs/<name>/pack.yaml` | a pack's kinds, mnemonics, references, badges, roles, the names of its connectors with their routes (and connector templates), Sutra and sample folders |
| `config/connectors/<name>.yaml` | one connector of the site: plugin, switch, kinds and settings; watched and applied without a restart |
| `modules/<module>/packs/<name>/config/*.yaml` | the pack's formats, semantic hints, help and starter workspaces |
| `formats.yaml` (Drishti Elements' `data/`, a resource of drishti-rachana) (+ `drishti.rachana.formats-file`) | core named number/date formats |
| `compute/drishti-inference/src/main/resources/inference/semantics.yaml` | core semantic hints and density limits |
| `./sutras/**` (`drishti.rachana.dirs`) | site Sutras, in addition to the packs' |
| `drishti-console/config/application.yaml` | console host and port, server URL, default theme, sign-in and OIDC, help docs folder |

---

## 16. REST and streaming API (`/api/v1`)

The main endpoints; [API_REFERENCE.md](../guides/API_REFERENCE.md) lists every one with examples. OpenAPI is served at `/api/docs`
(Swagger UI at `/api/docs/ui`).

| Method | Path | Returns |
|---|---|---|
| `POST` | `/command` `{text}` | `{ref, mnemonic}` for `<MNEMONIC> <ID>` |
| `GET` | `/command/suggest?q=&limit=` | type-ahead entries (mnemonics, recents, entity hits) |
| `GET` | `/views/{kind}/{id}` | `ViewModel` |
| `GET` | `/views/{kind}/{id}/stream` | SSE: one `view` event, then `frame` events |
| `GET` | `/entities/{kind}/{id}/raw` | source document + provenance (F9), field masks applied for roles without `raw` |
| `GET` | `/search?q=` | structured search across entities |
| `GET` | `/impact/{kind}/{id}` · `/history/{kind}/{id}/diff` | F8 impact · what changed between dates |
| `GET` | `/sutras` · `/sutras/{name}/{version}` · `/sutras/problems` | registry listing · one Sutra · load problems |
| `GET` | `/rachana/schema` | the JSON Schema of a Sutra (Rachana language 1), with this server's kinds and formats, for editors |
| `POST` | `/studio/preview` · `/sutras` | ViewModel from an unsaved Sutra · save (a proposal when review is on) |
| `GET` | `/sutras/proposals` (+ `approve`/`reject`/`withdraw`) | Sutra governance |
| `GET` | `/sources` · `/packs` · `/about` · `/business-date` | plugins and health · packs · build info · resolved date |
| `GET` | `/health/live` · `/admin/health` · `/admin/caches` | live latency · everything's health · caches |
| `GET`/`PUT` | `/me/workspaces`, `/me/monitors`, `/me/settings`, `/alerts/rules` | per-user state |
| `GET`/`POST` | `/alerts`, `/approvals` | the one alert engine (the alerts raised for you) and the one Approvals queue |
| `POST` | `/auth/login` · `/auth/oidc` · `/admin/users…` | identity (see ADMIN_GUIDE.md) |
| `GET`/`POST` | `/forms/{pack}` · `/forms/{pack}/{kind}/compile` | query by form |
| `POST` | `/packs/{pack}/loads` | the batch-landed signal ([DATA_GUIDE.md](../guides/DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)) |
| `GET`/`PUT`/`POST` | `/admin/connectors…` · `/admin/packs…` · `/admin/registry…` | connectors as files, packs, deploy, the signed registry |
| `GET`/`POST` | `/threads…` · `/shares…` · `/me/inbox…` | discussion and sharing ([ARCHITECTURE.md §31](#31-collaboration-write-back-and-approvals)) |
| `GET`/`POST`/`PUT` | `/bi/…` | Rūpaka: workspaces, datasets, models and the model query, Drishti SQL, reports (format schemas, themes; boards are report pages), Python, governance |
| `GET`/`POST`/`PUT` | `/net/…` | Drishti\*net between nodes (signed with the cluster key: gossip, digest, fetch, search, group, subscribe, state) and for administrators (members, files, capabilities, access, security, explain, traffic) ([OPERATIONS_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)) |
| `POST` | `/ai/chat` · `/ai/mcp/{server}/tools/{tool}` | the AI and MCP layers (off by default) |
| `POST` | `/embed/token` and the `embed:` scopes | embedded views for other web applications ([INTEGRATION_GUIDE.md](#30-the-client-renderer-and-drishti-elements)) |

Errors are RFC 7807 `application/problem+json` with a `code` (`DRS-nnnn`) member, for example:

```json
{"type":"about:blank","title":"entity not found","status":404,
 "detail":"DRS-1001 no source holds quote/NO-SUCH","instance":"/api/v1/views/quote/NO-SUCH","code":"DRS-1001"}
```

### 16.1 Data formats on the wire: JSON by default, Arrow where it pays

Every answer is **JSON** unless a client asks otherwise. A client that sends `Accept: application/vnd.apache.arrow.stream` gets
**Arrow IPC** where the server offers it, cell for cell the same table, with the rest of the answer in the schema metadata. Anything
Arrow cannot carry falls back to JSON, and nothing changes for a client that does not ask. Where each format is used, and why
(measured 2026-10-30; [DATA_GUIDE.md › Data formats: JSON Lines is the standard, section 2.6](../guides/DATA_GUIDE.md#26-arrow-to-the-browser-where-it-pays)):

| Boundary | Format | Why |
|---|---|---|
| Lake | Parquet (Delta or Iceberg) | Arrow's partner on disk: compressed columns, statistics to skip files |
| Server ↔ Python compute workers | Arrow IPC files, memory-mapped | no copy, no parse ([NOTEBOOK_AND_PYTHON.md](../guides/rupaka/NOTEBOOK_AND_PYTHON.md)) |
| Entity pages, ViewModels | JSON | small answers; Arrow is no smaller |
| BI queries | Arrow on request (API clients); JSON in the console's own pages | mostly text: Arrow 8–14% smaller after gzip, parsed slower, painted no sooner |
| Search results | HTML drawn on the server | no table reaches the browser; drawing it in the browser belongs with the client-side renderer |

Every front-end library, Arrow JS included, is vendored under `drishti-console/web/static/vendor/` and listed in its `VENDOR.md`;
no page loads anything from a CDN.

### 16.2 Choosing a data mechanism

Drishti has four ways to hold and serve data. Each new kind or measure uses the **lightest one that meets its need**.

| Shape of the need | Mechanism | Examples |
|---|---|---|
| Entity documents read one at a time or searched | **The lake** (Delta or Iceberg) through connectors, drawn by Sutras | reference data, market data, the public-data packs |
| A figure per entity derived from its inputs | **Computed (derived) kinds**, computed on demand, never stored ([DATA_ARCHITECTURE.md section 12](DATA_ARCHITECTURE.md#12-computed-and-derived-attributes)) | the Checks panels |
| Heavy or non-linear models per request | **Python compute workers**, Arrow in and out ([NOTEBOOK_AND_PYTHON.md](../guides/rupaka/NOTEBOOK_AND_PYTHON.md)) | models, simulations, what-ifs |
| Aggregates for dashboards and reports | **The BI engine**: rollups and caches ([ARCHITECTURE.md §28](#28-business-intelligence-on-the-table-layer)) | reports over any table |

A module whose measure needs more (long vectors per row, re-aggregated over any scope, beyond one server) brings its own engine and uses the
measure-agnostic shard machinery of section 32.7 to 32.9; that is described in the module's own documentation.

### 16.3 How memory-mapped data follows the lake

A hot file (a module engine's memory-mapped copy of lake data) is a **copy** of lake data made for speed, so it must never be used after the lake has changed. Three things keep it honest:

1. **The data-load signal (the designed path).** A loader's last step announces "kind K landed for business date D"
   ([DATA_GUIDE.md](../guides/DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)). Drishti drops the connectors' caches for that kind, and the engines that hold the kind react:
   a full load of D reloads that date (a new hot file), an intraday batch is applied on top of the morning's without a reload, and the
   official records follow. The same signal fires alerts and tells people.
2. **The inputs' digest (the safety net).** A hot file is named after a digest of its inputs: the **data versions** of the tables it was
   built from (for Delta, a stamp of the date's files in the table's current version, read from its `_delta_log`, so a commit to another
   date leaves it unchanged; for Iceberg, the date's data files in the current snapshot; for both with the deletion vectors
   or delete files that apply to them; where a table is read through another table's schema and carries
   deletes on the date, the table's version, so that date counts as changed at every commit) and the engine's own parameters. A table's hot file is compared at every read: when any
   version has moved, the digest no longer matches: the file is not used, the read goes to the lake, a new file is built, and the old one is deleted. A
   file is never patched in place to follow a restatement.
3. **Provenance on every answer.** Every figure names the data version and batch it came from, so anyone can see which state
   of the lake an answer reflects.

**Without a signal** (a table changed by hand, a loader that skipped its last step), the connectors see the new table version within
`refresh-seconds` (10 s) and BI on its next query; an **engine's open date** notices it too, through the **version watch**
(O9): on a request, at most every version-check interval (30 s; the engine's own setting under `drishti.<engine>.<setting>`) the date's lake
version is compared with the one it was loaded from; when it moved, the date is reloaded in the background and swapped in, and the
answers meanwhile carry the warning "the lake's data of D changed at T; a new version is loading". A date with an intraday layer is
left to its signal. Staleness without a signal is so bounded by the interval plus a load; the signal still makes the change visible at
once, which is why it stays part of every production loader. Detail in
[CLUSTER_GUIDE.md section 4](../guides/CLUSTER_GUIDE.md#84-data-loads-configuration-and-maintenance-without-downtime) and section 14.

---

## 17. Console (UX)

Python 3.12, FastAPI + Jinja2: `core/` (app, settings, auth, backend client, business date), `routes/<area>_routes.py`,
`web/templates/<area>/`, `web/templates/_macros/`, `web/static/{css,js,img,vendor}`. All libraries are **vendored**
(Bootstrap 5, Bootstrap Icons, ECharts, ECharts GL, CodeMirror, Vega and Vega-Lite, and Pyodide for Calc; vanilla JS, no build step); no CDN, no inline script
(strict CSP); static assets are fingerprinted.

**The server decides, the console draws.** What the console still works out from files that the server also reads (packs, modules,
distributions, lenses, engines, access) is planned to move behind server answers in i5:
[THIN_CONSOLE_DESIGN.md](THIN_CONSOLE_DESIGN.md) has the inventory, the answers and the steps.

**Themes** — tokens only in `web/static/css/drishti_tokens.css` (gradient chrome in `drishti_gradients.css`); twelve themes (the one list is Elements' `drishti-themes.json`, generated from its token sheet; the console, the server and the tests read it) selected by
`data-theme` on `<html>`: `terminal` (default, the navy/amber of the mockups), `light` (parchment), `wallstreet`
(trading-terminal colours: black ground, amber data, yellow commands, green/red ticks, blue highlight — colours
only, not fonts), `blue`, `green`, `crimson`, `crimson-dark`, and `terminal-green`, `terminal-crimson` and `terminal-blue` (the Terminal
look in one dominant hue: phosphor green with lime, crimson with blush, azure with periwinkle), and `simple` and `simple-dark` (flat, one blue accent, hairlines). The choice is saved to the user's account and
mirrored in `localStorage['drishti.theme']` for first paint. Contrast is checked by `drishti-console/tests/test_contrast.py`
(≥ 4.5:1 for every token used as text — ink, muted, faint, link, accent, accent-strong, pos, neg, ok, warn, bad — on
bg, bg-2, surface and surface-2, and for `--d-on-accent` on accent fills; ≥ 3:1 non-text). Layout is checked at 390,
1600 and 2560 px by `drishti-console/tests/test_page_widths_browser.py` (no page scrolls sideways; images fit their column).

**Pages**

| Route | Page |
|---|---|
| `/` | Landing: hero animation, stats strip, "one grammar" section, capabilities, mockup showcase |
| `/t` | Terminal home: command line, recent entities, watch list |
| `/go?q=` | Resolves a command and redirects to its view (or to search) |
| `/v/{kind}/{id}` | Entity view (server-rendered first paint, then live patches over the tab's channel) |
| `/s?q=`, `/s?words=` | Structured search results (one generic page for every kind, with the Pivot tab where the pack declares `pivot:`); plain words shown as the search they make |
| `/p/{name}` | A pack at a glance (its code typed alone, e.g. `MKT`): its kinds, mnemonics, counts and README |
| `/v/{kind}/{id}/history` | History query: the entity over time (`QUOTE <id> 30`) |
| `/compare/{kind}/{id}` | History: what changed in the entity between two business dates, or since a "known at" time |
| `/impact/{kind}/{id}` | F8 Impact: dependents by reverse lookup, rolled up along pack-configured fields, with summed measures |
| `/datamap` | Data map (`DATAMAP`): the packs' kinds and their joins, checked against the data |
| `/func` | Functions (`FUNC`): the command directory for everyone; administrators switch commands on and off there (`/admin/commands` redirects here) |
| `/what` | Knowledge (`WHAT <term>`): what the words mean |
| `/m`, `/m/{name}` | Monitors: live watchlists |
| `/alerts`, `/alerts/all` | Alert rules (Rachana-EL, evaluated server-side on every tick, edge-triggered), pack suggestions, history; a bell and toasts on every page |
| `/w`, `/w/{name}` | Workspaces: 2–4 embedded views with follow-the-selection between panes, saved per user on the server |
| `/studio`, `/studio/reviews` | Sutra Studio (editor + live preview) and the review queue |
| `/designer`, `/designer/new`, `/designer/grid`, `/designer/outline` | The Sutra designer and its modes (`ui.designer`, off by default) |
| `/build`, `/build/d/{id}`, `/build/new`, `/build/pack/designer` | The Build home (every kind a person builds, My drafts), the workbench: one design (Sutra, samples, panels, controls, form, About), New pack from schemas |
| `/approvals` | Designs waiting for review; write-back changes waiting for an approver |
| `/forms`, `/form/{pack}` | Query by form: the forms home and one pack's form |
| `/reports`, `/reports/all` | Saved and scheduled reports, and BI reports |
| `/bi`, `/bi/catalogue`, `/bi/workspaces`, `/bi/models`, `/bi/d/{id}`, `/bi/r/{id}`, `/bi/designer`, `/bi/design/theme/{id}`, `/bi/m/{dataset}` | Rūpaka: home, catalogue, workspaces, models, datasets, report viewer (boards are report pages; `/bi/b/{id}` opens the viewer), BI Studio's report and model designers and the theme designer, Model view |
| `/bi/datasets`, `/bi/w/{workspace}`, `/bi/environments`, `/bi/run/{id}` | BI datasets, one BI workspace, environments (export and import a workspace), where a BI run opens |
| `/bi/notebook`, `/bi/transform` | the Notebook (SQL cells run by the server, Python cells on its compute pool), the Transform editor (Python data prep step by step) |
| `/inbox`, `/share/{id}` | The inbox and the page a shared link opens |
| `/help`, `/help/{slug}`, `/help/search`, `/help/examples` | Help centre: guides and the repository's docs rendered in-app; F1 opens help for the current screen; the Rachana examples |
| `/about` | Version and build, Java, uptime, loaded Sutras, source health, licence and notices; for administrators, the link to the capability statement (Help, `capability-statement`; `/about/competitive` leads there) |
| `/login`, `/logout`, `/account` | Sign-in and sign-out; own profile, settings and password |
| `/asof` | Sets the business date (and "known at") for the session, then returns to the page |
| `/servers` | One console, many servers: the list of servers and the one this browser works with |
| `/admin/users`, `/admin/roles`, `/admin/tokens`, `/admin/audit`, `/admin/access`, `/admin/health`, `/admin/caches`, `/admin/edits` | User administration, roles, API tokens, audit log, who looked at what, health of everything, caches, write-back edits |
| `/admin/packs`, `/admin/packs/{name}`, `/admin/connectors`, `/admin/connectors/{name}`, `/admin/loads` | Packs (switch, load, deploy, registry), connectors, data loads |
| `/admin/embedding`, `/admin/collab`, `/admin/ai`, `/admin/bi`, `/admin/bi/runs`, `/admin/bi/usage`, `/admin/compute` | Host applications for embedding, collaboration compliance, AI and MCP, BI settings, BI runs and usage, compute pools and requests |
| `/admin/lakes`, `/admin/artifacts`, `/admin/net` | Delta lakes and their maintenance, installed artifacts (install and uninstall safely), Drishti\*net (members, files, capability map, security, access, routing) |
| `/api/channel` | The browser's single live channel, shared by its tabs (section 10); `/api/channel/who` the session it carries |

**Phones and tablets.** The console is responsive down to 360 px, with no separate app: views stack into one
column and the strip shows two figures per row; tables scroll inside their panel; F-keys become a swipeable row of
tap targets; inputs are 16 px so iOS does not zoom on focus; safe-area insets respect the notch; a web-app manifest
lets people add Drishti to the home screen.

**Hero animation** (`web/static/js/drishti_landing.js`, canvas 2D, no library): raw JSON fragments drift in, are drawn into
the `{ ◉ }` eye, and emerge as assembled terminal panels that then tick. Colours come from CSS tokens at runtime;
it plays once on view, has a Replay button, shows a static final frame under `prefers-reduced-motion`, and pauses
when hidden.

**Renderer contract** — each panel kind has a Jinja macro (`_macros/panels.html`) for first paint. Live patches
reuse it: the console renders a changed non-chart panel with the same macro and sends the HTML; `drishti_live.js` swaps that
one panel, updates strip cells in place, and hands chart panels new data — so a tick never re-renders the whole view. The kind-to-macro table and worked examples are in
[section 7a](#7a-how-a-screen-is-made-generic-not-bespoke).

---

## 18. Security and identity

- **Sign-in.** Users, roles, preferences and the audit trail live in the **server** (`drishti-identity`), in a JPA
  database: SQLite by default (one file) or PostgreSQL. The console verifies a sign-in by calling
  `POST /api/v1/auth/login` with its own service token and never sees password hashes (PBKDF2). It then keeps a
  signed, expiring session cookie. Details, storage and administration: [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md).
- **Token boundary.** For every server call the console mints a short-lived HS256 token (`auth.token_secret` =
  server `drishti.security.secret`, `DRISHTI_TOKEN_SECRET`; 300 s). With `drishti.security.enabled`, `TokenFilter`
  requires it on every `/api/**` request (algorithm pinned, constant-time check) and answers 401 problem+json
  otherwise. Filters decide on the decoded path the dispatcher serves (`RequestPaths.routed`), and `PathGuard` first
  refuses, with `400 DRS-5001`, any request line under `/api` or `/actuator` that does not spell that path plainly
  (path parameters, needless `%`-escapes, dot or empty segments), so `/api/v1;x/…` or `/api/%761/…` cannot skip the
  token check (QA SEC-02). With security off (local development), the caller is taken from `X-Drishti-User` with every role.
- **Single sign-on** (OIDC, ADR-014): the console runs the authorization code flow with PKCE; the server verifies the
  ID token itself against the provider's keys (`RS256`/`ES256`, no `none` or HMAC), maps groups to roles and
  provisions the user. The token boundary is unchanged.
- **Entitlements** per role and kind (`drishti.security.roles`) and per user pack (section 12). Links to entities the
  user cannot open stay visible but disabled, with the reason (MAYA rule: *visible, not hidden*).
- **Field masks.** For roles without `raw`, the fields in `drishti.security.redact` read `•••` on every path where
  their value could be seen or inferred: raw JSON (F9), search, CSV, compare, history, Calc, pivots, views (strip,
  title, tables and totals, panel records, values derived from them), the live stream, monitors, Studio previews,
  Impact, the type-ahead, phrase search and alert rules. One function (`Entitlements.redactor`) masks the documents
  before anything reads them; Rachana-EL carries the mask through (a value computed from it is masked, a condition on
  it is never true), so a masked field can be neither seen nor probed
  ([CONFIGURATION.md](../admin/CONFIGURATION.md#field-masks)).
- **View audit** (`audit: every-view` in a data contract). Every read of such a kind writes one line to the audit trail, action
  `data.view`, subject the kind: who (the actor), when, what (`id=` the record, or `query=` the search or filter of a list, never a value),
  `surface=` (`record`, `live`, `raw`, `history`, `search`, `export`, `grid`, `pivot`, `bi`, `genui`, `explain`, `ask`), `rows=` (the records or cells
  answered), `date=` (the business date asked for, `current` without one) and `through=` (`session`, `token <id>` for a personal API
  token, which is how scripts and AI tools reach data, `embed <app>`, `share <id>`, `net from <node>`, `module` for a module's own read).
  One line per request, never one per row. `ViewAudit` is the one reader of `audit:` and the one writer of these lines: it learns the
  audited kinds (and their mnemonics) from the loaded packs' contracts and reads them again only when the loaded packs change, so a plain
  kind costs one lookup. The read paths only tell it what they answered: the access recorder (record pages and their live stream, clicks
  and panels, explain, ask, raw documents, history, search, compare, CSV and JSONL), a module's typed reads, the grid's pages and searches,
  pivot node expansion and cells by reference, a BI question of a dataset or model (MQ, SQL, a report visual, a pivot over a model: one
  line per audited kind among the tables it read, the kinds under a model built on another model's answer included, also when the answer
  comes from a cache; a live subscription writes one when it starts; the dataset is in `query=`, and the `bi-query`/`bi-mq` line keeps
  naming it), and a GenUI board's render (one line per audited kind its tables are rooted in, `through=board <id> (<channel>)`, the number
  of fragments in place of `rows=`). Reads that already write their own audit line for every kind (`pivot.query`, `pivot.rows`,
  `pivot.export`, `frame-run`, `data.download`, `data.flight`, `data.detail`, `export`) are not
  written twice. Lines are written in the background, those that wait together
  in one go and each with the time of its read, so a read does not wait on the audit store; when 10,000 lines wait already, a read writes its
  own line and waits for it. A crash, or a shutdown whose last lines take longer than 10 seconds, can lose the lines still queued (a shutdown
  logs how many). The access log may drop events under load and is kept 90 days; the audit trail is sealed and kept.
  In a cluster the node that answered a forwarded read writes its line; the forwarding node writes none.
  `drishti.access-log.enabled=false` does not turn view audit off: only removing `audit: every-view` from the contract does.
- **Collaboration** (share with a note, comment threads, the inbox; package `com.ash.drishtiplatform.framework.server.collab`, records in `drishti-identity`).
  What travels is a person's words and a pinned link, never data: every share, comment, notice and email is rendered **for the reader, when
  they look**, from what they may see now (`Entitlements.mayReach`, `maskedValues`, `CommentRenderer`), and the records are tamper-evident
  (`HashChain`). The whole path is worked through in [ARCHITECTURE.md §31, Share and Discussion end to end](#3111-share-and-discussion-end-to-end), the design and
  its as-built notes are [ARCHITECTURE.md §31](#31-collaboration-write-back-and-approvals), the decision is ADR-020.
- **Console** CSP without `unsafe-inline`; all assets same-origin.

---

## 19. Observability

- **Health.** `GET /api/v1/admin/health` (Admin → Health) reports each connector's state, traffic, latency and last
  error, each pack's connectors and Sutras, live streaming and the server, with an overall `UP`, `DEGRADED` or
  `DOWN`. Spring actuator serves `/actuator/health` (with liveness/readiness probes), `/actuator/info`,
  `/actuator/metrics` and `/actuator/prometheus`.
- **Metrics** (Micrometer → Prometheus): `drishti_view_seconds` (time to build a view, p50/p99),
  `drishti_live_streams`, `drishti_live_topics`, `drishti_live_frames_total`, `drishti_live_latency_p99_milliseconds`, plus the
  standard JVM, HTTP and executor metrics. Cache sizes and hit rates are on Admin → Caches. A Grafana dashboard
  ships in `deploy/grafana/`.
- **Per-view timings** are in every ViewModel (`timings`), and Admin → Health shows per-connector latency.

---

## 20. Quality rules

- **Every source file ≤ 2000 lines** (UX templates, styles and scripts excepted) — enforced by `SourceFileSizeTest`
  (`drishti-it`) and `drishti-console/tests/test_assets_policy.py`.
- **Copyright header on every file** — enforced by `LicenseHeaderTest` (`drishti-it`); `tools/license_headers.py`
  adds missing ones.
- **ArchUnit** (`ArchitectureRulesTest`): `drishti-api` is free of Spring and of every internal module; `common`,
  `rachana`, `inference`, `graph` and `identity` never see `engine` or `server`; `engine` never sees `server`;
  `@RestController` only in `drishti-server`; no field injection; no `Serializable`.
- **Nothing unbuilt looks built:** every figure, panel, menu item, help page or decision that depends on unbuilt work is in the
  under-construction registry (`config/under-construction.yaml`, [UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md)) and shows
  *Under construction*, or is hidden; one mechanism (the matched Sutra is rewritten; the console reads the same file), enforced by
  `UnderConstructionTest` (drishti-rachana) and `test_under_construction.py` (`tools/under_construction.py --check`).
- Golden ViewModel tests for the reference entities (`ViewPipelineTest`, `ReferenceSutrasTest`); plugin contract tests
  from `drishti-testkit`; a JMH benchmark of the hot path in `drishti-benchmarks`.

## 21. Key decisions

| # | Decision | Why |
|---|---|---|
| D1 | Backend is one Spring Boot application (never an embedded library); Python console | Single deployable, Spring wiring/config/observability everywhere; domain objects still testable without a context |
| D2 | Layout = Sutra ⊕ inference, cached by shape fingerprint | Unknown data renders immediately; cost paid once per shape |
| D3 | Sutras are YAML files (`*.sutra.yaml`, `rachana: 1.2`) with a compiled, side-effect-free EL (ADR-003, ADR-017) | Reviewable, diffable, safe; ordinary YAML tooling and a served JSON Schema; no scripting in layouts |
| D4 | Server returns ViewModel, not HTML | Same model feeds console, API clients and golden tests |
| D5 | SSE (not WebSocket) for live, one channel per browser (shared by its tabs through a SharedWorker or an elected tab) | One-way and proxy-friendly; a reconnect simply receives a fresh `view` event, so nothing is replayed; one channel per browser leaves five of the browser's six connections to pages, however many tabs are open |
| D6 | Vendored front-end assets, no build pipeline | Air-gapped desks; MAYA/Pravaha practice |
| D7 | Industries are packs that inherit; users live in the server | Neutral core; any number of consoles share users (ADR-009, ADR-010, ADR-015) |

The full records are in [`docs/architecture/DECISIONS.md`](DECISIONS.md).

## 22. Testing architecture

Tests and the drill: [TEST_HARNESS.md](TEST_HARNESS.md); the drill's options: [DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md) section 2.6.

## 23. One grammar, one engine

Every expression in Drishti is **Rachana**, and every aggregation is the **pivot engine's**. A sum over a document's list has one
implementation, one treatment of nulls, decimals, currencies, units and masks, and one spelling, whether a Sutra, a BI measure, a virtual
table, an alert or the pivot screen asks for it. The server computes; the console displays.

| Layer | Module | Owns | Never does |
|---|---|---|---|
| **The grammar** | `drishti-rachana` | the one expression language: paths, operators, filters, templates, links and the scalar functions (`fmt`, `upper`, `days`, `coalesce` …); the parser and the type checker (checked mode) every caller uses | implement an aggregate |
| **The aggregation engine** | `engine-analytics` | every aggregate (built-in, once-per-parent, sketch, custom), grouping, pivots, totals, windows and the filter-context functions; the one function catalogue with each function's documentation | parse a language of its own |
| **Measures with their own engines** | the compute engines of the modules that bring them | their figures, exactly; reached through their pivot providers and through `measure(...)` | be summed by anyone |
| **Callers** | Sutras, BI, the table layer, the pivot screen, alerts, playgrounds, the API, the command line | write Rachana and ask the engine | carry their own parser or aggregate |

### 23.1 How Rachana reaches the engine

`drishti-rachana` keeps one function table (`rachana.el.Functions`) open to providers (`rachana.el.FunctionProvider`), found once by
`ServiceLoader` when the table is built. `engine-analytics` provides every aggregate (`engines.analytics.rachana.EngineFunctions`, listed in
`META-INF/services`): a list aggregate in an expression (`sum($.LEGS[*].NOTIONAL)`, `percentile(@.PNL, 0.99)`) turns the list's values into
a `Batch` and runs the very `AggFunction` a pivot cell runs (`ListAggregates`); `group(list, key, aggregate)` is a Rachana form (it binds
`@`) that hands the grouping to the engine (`ListGrouping`). The dependency is one way: the engine depends on Rachana for paths and
expressions, never the reverse. Without the engine on the class path an aggregate compiles and is refused with the reason when evaluated
(`DRS-2102`), never computed another way.

| Function | Means | Example |
|---|---|---|
| `sum`, `count`, `avg`, `min`, `max`, `median`, `percentile`, `distinct` … over a list | the engine's built-ins on the list's values | `sum($.LEGS[*].NOTIONAL)`, `count($.EVENTS[?@.EVENT_TYPE == 'BOOKED'])` |
| `group(list, key, aggregate)` | grouping inside one document | `group($.LEGS[*], @.CURRENCY, sum(@.NOTIONAL))` |
| `measure(name, scope?, options?)` | a computed measure from its own engine, exactly (never summed); inside a model, a model measure | `measure('<name>', '<scope>')` |
| `cell(view, field, member, ...)` | one cell of a saved pivot view, as the view computes it | `cell('<owner>/<view>', '<field>', '<member>', 'month', '2026-09')` |
| a Sutra **pivot panel** | groupings as Rachana paths, the value an engine aggregate | `by: "@.BOOK"`, `across: "@.CURRENCY"`, `value: sum(@.VALUE)` |

`measure` and `cell` go through the engine's SPI `api.analytics.preview.FigureSource`, which the server implements (`server.pivot.RachanaFigures`):
`measure` asks the compute engine whose pivot provider offers the name for one cell; `cell` opens a saved view the person may open. Both
answer for the person of the request (entitlements and masks) and are refused with the reason when the pivot engine is switched off.

### 23.2 One compiler: Java and SQL agree

BI's measures, a virtual table's columns and filters, row rules and the pivot's formulas are Rachana, checked by Rachana's **checked
mode** (the type checker run wherever types are known: a table's source contract, a model's tables, a typed pivot; it only refuses more,
never means something else) and compiled by one compiler in the engine (`engines.analytics.lang`: `Compiler`, `SqlLowering` for scans,
`RowsEvaluator` for rows in memory, `ScanEvaluator` for SQL over a scan). A row expression becomes the engine's row expression (DuckDB SQL
for a scan); an aggregate an `AggFunction` call (a formula of built-ins the engine's `FormulaFunction`, mergeable when its parts are); a
filter-context function (`calc`, `share_of`, `parent_of`, `as_of`) the engine's sub-plan (`engines.analytics.context.FilterContext`, with
`Periods` for balances); a window, a window over the answer. A differential test runs every operator, every scalar function, the
aggregates with and without a condition (`calc(agg, where = c)`) and every shipped expression through the Java and the SQL forms on a table of edge cases (nulls,
empty lists, masks, zero divisors, mixed currencies) and compares value for value. The pivot's custom formulas are read by the same parser
(`engines.analytics.formula.FormulaLowering`). How BI uses it, the scopes and the filter-context algebra: [ARCHITECTURE.md §28 section
18](#281-the-table-layer-and-models-in-rachana).

### 23.3 The function catalogue

Each function lands **once**: scalars in Rachana, aggregates, windows and context functions in the engine. The catalogue page (Help →
Functions, [FUNCTIONS.md](../guides/FUNCTIONS.md)) is generated from the two registries (`FunctionCataloguePage`) and checked against
[FUNCTION_CATALOGUE.md](FUNCTION_CATALOGUE.md), the list function by function with its Excel, SAS and MATLAB equivalents. Every function
has typed arguments and result, a null rule, a mergeable form or the word *holistic* (so totals and the cluster stay right), currency and
unit rules (a sum of two currencies is refused unless converted), masks respected, a worked example the docs test runs, and its Excel
equivalent where one exists, so the pivot's Excel export writes a live formula. Excel and SAS names are documentation, never aliases.

The host's function catalogue (a pack's Python functions and the engines' declared functions under one reference) counts every call per
reference (calls, failures, retries, p50 and p95 of the last 512, the last error) in the catalogue itself, whatever the source. The run rules (one retry of a
pure function after a crash; three crashes, limits or time-outs in a row switch the one function off until an administrator clears it) belong to the Python
source, which owns the worker processes ([python/README.md of drishti-engines](https://github.com/drishti-platform/drishti-platform-engines/blob/main/python/README.md)).

| Family | Examples | Runs in |
|---|---|---|
| Conditional aggregates | any aggregate restricted by `calc(agg, where = c)`; paths with filters `sum($.LEGS[?@.LEG_TYPE == 'FIXED'][*].NOTIONAL)` (`SUMIFS`, `COUNTIFS`) | engine |
| Descriptive and two-variable statistics | `nmiss`, `range`, `mode`, `stderr`, `cv`, `skewness`, `kurtosis`, `iqr`, `geomean`, `trimmean`, `corr`, `covar`, `slope`, `rsq` | engine (moments and sums of products are mergeable) |
| Shares, ranks, windows, time | `pct_of_total`, `pct_of_row`, `pct_of_parent` (of the visible totals, Excel's "Show values as"), `rank`, `ntile`, `top_n`, `lag`, `lead`, `moving_*`, `running`, `ytd`, `prior_period`, `diff`, `pct_change` | engine |
| Filter context and balances | `calc`, `share_of`, `parent_of` (they drop filters, the familiar `ALL`), `as_of`, `opening`, `closing`, `latest`, `earliest` | engine |
| Text aggregate | `string_agg(x, sep, distinct?)` (`TEXTJOIN`) | engine |
| Math, logic, text, lists, dates | `round`, `power`, `if`, `ifs`, `switch`, `let`, `left`, `split`, `regex_extract`, `sort`, `unique`, `map`, `reduce`, `edate`, `workday(d, n, calendar)`, `yearfrac(a, b, basis)`, `intck`, `intnx` | Rachana (no aggregation: `reduce` with `+` is refused in favour of `sum`) |
| Finance on given flows, distributions | `npv`, `xnpv`, `irr`, `xirr`, `pmt`, `accrued`, `modified_duration`, `norm_dist`, `t_dist` | Rachana; `discount_factor` and `forward_rate` wait for a curve reader agreed with the quant engine |
| MATLAB-style list analytics | `cumsum`, moving windows, `zscore`, `isoutlier`, `polyfit` | registered into Rachana, computed with the engine's `AggFunction`s |
| Matrix functions | `mmult`, `solve`, `inverse`, `cov_matrix`, `eigen`, `pca(k)`, `cholesky` | planned, in the engine on [drishti-native](#25-drishti-native-native-maths-behind-abstractions-with-java-fallbacks)'s linear algebra ([HIGH_PERFORMANCE_NATIVE.md section 6](../plans/HIGH_PERFORMANCE_NATIVE.md#6-blas)); small matrices stay in plain Java |

**The boundary.** Pricing from market data is the quant engine's job, and a figure of a module's own engine comes only from that
engine through `measure(...)`: the catalogue never re-implements it. Python custom functions (NumPy in the
sandboxed pool) serve a person's own code and are not a second implementation of a catalogue function. Candidates decided one by one:
frequency tables with chi-square, regression with several variables, `forecast` and `trend`, winsorising, histogram bins as a dimension.

### 23.4 Guards, so it stays one

- `OneGrammarRulesTest` (`drishti-it`, ArchUnit): no class outside `engine-analytics` implements `AggFunction` or `FunctionProvider`;
  Rachana never depends on the engine; only `drishti-rachana` parses expressions. The listed exception is the migration tool's reader of BI's old expression language (it reads the texts it rewrites, never evaluates them).
- **The browser computes nothing.** `test_console_does_not_aggregate.py` finds every aggregation idiom in console Python and JavaScript
  (strings and comments left out) and lets through plain counting, sizes and layout arithmetic only. A figure the console needs over rows
  it read (a landing page's total by group, a market median, a column filter's average) is asked of the pivot engine through
  `POST /api/v1/pivot/inline` (`drishti-console/core/engine_figures.py`) and shown as the engine answers; with the engine switched off the
  figure is left empty with the reason. `ConsoleFiguresTest` (`engine-analytics`) proves each on the console tests' fixtures.

## 24. Virtual tables: the central table layer

A **virtual table** is a named, typed table defined by configuration in Rachana over any kind any connector serves (a lake table, a
database table, an in-memory table), over a SQL query, a Python transform, a model's answer or other virtual tables. A **model** relates
virtual tables (keys, relationships, cardinality, direction) and defines **measures** over them once. Entity documents (a record with its
nested lists in one JSON `doc`) become rows and typed columns, joined where they relate, and every consumer reads them
the same way. BI keeps what is BI's (reports, visuals, the designer, boards); its datasets and models are the layer's tables and models.
Every key, check and command: [TABLES_AND_MODELS.md](../guides/rupaka/TABLES_AND_MODELS.md); the walk-through: the
[virtual tables tutorial](../guides/rupaka/TABLES_AND_MODELS.md).

```
  reports · visuals · designer · boards · publishing        ← BI (Rūpaka): presentation only
                         │ MQ
  ┌──────────────────────┴───────────────────────────────┐
  │ the table layer (drishti-tables)                     │  catalogue · virtual tables · models · checks · materialisation
  │   expressions: Rachana (drishti-rachana, checked)    │  one parser, one checker, one lowering
  │   aggregation: the pivot engine (engine-analytics)   │  one function catalogue
  └──────────────────────┬───────────────────────────────┘
        kinds through connectors · lake tables · the in-memory lake · other tables
  consumers beside BI: the pivot · Sutras · Arrow Flight · alerts
```

**The module.** `drishti-tables` is plain Java on `drishti-rachana` and `engine-analytics`; `drishti-server` and BI depend on it, never the
reverse (`ArchitectureRulesTest` holds both directions). Its packages: `def` and `yaml` (definitions read by key and written in one
canonical form, `rachana: 3`), `lang` and `check` (Rachana's tree and checked mode with the fields a table's source paths or a model's
`alias.COLUMN` give; `LateBound` turns `fx(...)` and `related(...)` into columns worked out before the expression runs), `catalog` (files
under `config/tables/<domain>/` and the stored items of BI's item store, `was:` names, tables over tables, lineage; `PackTables` generates a
pack's kinds and the lists it names as tables), `read` (a read for one viewer on one business
date), `answer` (`ModelAnswers`: a model query answered in memory, each table as the reader may see it, joined many-to-one from each
measure's fact, every measure compiled by the one compiler of section 23.2), `materialize` (`LiveStore`: live by key from pushed entities;
`ParquetOnLoad`: a date's rows as Parquet, each build its own file moved in and swept), `preview` and `migrate` (`tables migrate`).
The server's `server.tables.TablesService` reads the files and BI's item store as one catalogue, so the pivot, Sutras and BI see the tables
and models the editors publish.

**How it is read.** Each column goes to the fastest route that holds it (a promoted column of a lake table, the materialised Parquet, a
connector's column scan, else DuckDB's JSON over `doc`); a model's query compiles to the engine's grouping sets; the answer is Arrow
batches. MQ (`mq: 1`, `mq: 2`) stays the one way to ask a model; a table's implicit model is `table:<name>`. The viewer travels with every
call as one `ViewerContext` (user, roles, attributes, raw power, masks, kinds), never in a global, a shared cache or a thread-local.
Materialised files are a cache: rebuilt at will, never the truth, never written into a lake's own tables.

**Decided** (the numbers are cited in code comments):

| # | Decided |
|---|---|
| V1 | A central layer of its own (`drishti-tables`, definitions under `config/tables/<domain>/`), not inside BI and not in the lake file: its sources are any kind any connector serves |
| V2 | BI's datasets are flat virtual tables and BI's models the layer's models, written as tables and models |
| V3 | A flat table's columns are scalar Rachana paths or row expressions; aggregates exist only as a model's measures; a table that is not flat (SQL, Python, `keep: { latest }`) is allowed as a source, and the one way to aggregate into a table is a **summary table**, a model's answer (`from: { model, query }`) |
| V4 | Materialisation is one mechanism: `none`, `on-load` (Parquet per business date), `{ live: { rows, age } }` (in memory by key); a model's `rollups:` keep partial states; a model's `history:` samples measures of a live table |
| V5 | Every consumer reads the layer: BI, the pivot, Sutras, alerts and Arrow Flight; Flight's `table` form (a virtual table read as Arrow with its rules and masks, scope `data:read` or `data:read:<domain>`) and Flight SQL's `tables` and `models` catalogs are designed, as are Export data and the AI reading tables |
| V6 | One migration and one parity proof for the move of BI's datasets and models and of BI's expressions into Rachana |
| V7 | Many tables over one source (two tables both `from: { kind: economy }`); within one request the reads of one source for one business date are shared |
| V8 | A table a data load creates is **offered** a flat virtual table in one click (`drishti.py tables offer`), never made automatically |
| V9 | Administrators and BI authors define tables and models; reading is always as the source (the reader's row rules and masks on the source kind), then the table's own rules and masks, which apply to every reader (BI, the pivot, Flight), then a model's; nothing adds rights. Definitions are audited and versioned like BI items |
| V10 | A model may relate tables from different connectors; the engine joins them, and the scan estimate warns when a side is larger than the model's `scan-warn-rows`, else `drishti.tables.scan-warn-rows` (1,000,000), and unfiltered |
| V10a | Tables use look-ups (`related(…)`, many to one) and never multiply their rows; combining tables row by row is a model's relationships |
| V11 | Dates as the source has them: every read names a business date (none: the source's latest); known-at time travel where the source keeps history; an undated source gives its current rows, dated today |
| V12 | Names are `<domain>.<name>`, unique across virtual tables and stored tables |
| V13 | A Sutra panel may name a virtual table as its source (`source: { table, where, limit, as-of }`), read for the page's viewer; a page built for nobody in particular reads no table |
| V14 | DuckDB is the one SQL engine, required; the layer adds no new place that calls it |
| V15 | Rachana is the layer's only expression language; whatever moved into it was moved, never copied |

**Screens.** The editors (Build › Tables & models, [TABLES_AND_MODELS.md section 11](../guides/rupaka/TABLES_AND_MODELS.md#11-the-editors)) follow the
chosen mock-ups: tables as a visual view over a sample document with the columns and the rows a chosen role reads, switched with a YAML
view ([BC](../lenses/mockups/virtual-tables/BC.html)); models as a diagram with a live answer and a measures-first sheet behind one switch
([model-BC](../lenses/mockups/virtual-tables/model-BC.html)). Every view edits one draft; a live YAML panel below every visual view follows
each edit; invalid YAML is marked at its line and the visual side keeps the last valid version.

## 25. drishti-native: native maths behind abstractions, with Java fallbacks

*Product owner: "Key is we maintain abstractions and have fallbacks so we can run on any environment."* Every native integration of the
server sits behind a Drishti interface with a pure-Java implementation that always works, so Drishti runs anywhere. It realises the seam
of [HIGH_PERFORMANCE_NATIVE.md section 2.8](../plans/HIGH_PERFORMANCE_NATIVE.md#28-one-code-base-the-baseline-and-the-accelerated-path-side-by-side)
on Java 25 (JNI through JavaCPP today) and keeps room for the further paths of that design (FFM, the Vector API) as further implementations of
the same interfaces.

**What runs today.** Linear algebra: OpenBLAS (bundled through bytedeco for Linux and Windows x86-64) behind `LinearAlgebra` in
drishti-math's `ArrayBlas` seam (`math-core`, `math-native-openblas`: the Java kernels, `OpenBlasArrayBlas`, `GuardedArrayBlas`, the self-test and the breaker), with `drishti-compute`'s `compute.linalg.Blas` as the host side only (modes, status, Admin switch, cluster agreement) and the server's `server.nativelib`
(`NativeLibraries`, `OpenBlasEngine`), with the Java kernels as the fallback, `drishti.native.blas.mode` (`auto` or `java`), Health
DEGRADED and an alert when it falls back ([HIGH_PERFORMANCE_NATIVE.md section 6](../plans/HIGH_PERFORMANCE_NATIVE.md#6-blas)). The module
`drishti-native` below is the design that gathers every native capability into one home.

**The rule.**

1. Every native capability sits behind a Drishti interface; only `drishti-native` imports a native binding (an architecture rule).
2. Every interface has a pure-Java implementation that always works; native code is an optimisation chosen at run time.
3. A native library that is missing, built for another platform, fails its self-test or misbehaves later is replaced by the Java
   implementation: a loud warning in the log, **DEGRADED** in Health, a banner in Admin; the server always starts.
4. `drishti.native.mode` (planned: `auto`, `off`, `on`) for everything, and a mode per capability (`auto`, `java`, `native`; today
   `drishti.native.blas.mode`), in configuration and live in Admin → Engines.
5. Both paths are proven equal by tests and a canary; one drill lane runs with every native capability off.
6. One version of everything: Maven Enforcer `dependencyConvergence`, `requireUpperBoundDeps` and `banDuplicateClasses`; only the
   `linux-x86_64` and `windows-x86_64` classifiers, never the `-platform` artifacts.

| Capability | Interface | Native | Java | Parity |
|---|---|---|---|---|
| Linear algebra, level 1–3 | `ArrayBlas` of drishti-math (`dgemm`, `dgemv`, `ddot`, `daxpy`) | OpenBLAS (bytedeco, through `math-native-openblas`) | drishti-math's `JavaArrayBlas` (the reference loop orders), used by `MultiSums` | the Java kernels keep a fixed summation order; sums within 1e-12 relative |
| Decompositions and solvers | `Lapack` (Cholesky, LU, QR, symmetric eigen, SVD, least squares, solve) | LAPACK from the same OpenBLAS jar (no new dependency) | Hipparchus | within 1e-10 relative on reconstruction; eigenvalues sorted and compared |
| Statistics and optimisation | `Stats`, `Optimise`, `Interpolate`, `Distributions` | none needed | Hipparchus, the one maths library of the server; Rachana's statistical functions call it through `drishti-native` | |
| Compression | `Codecs` (zstd, Snappy, LZ4, gzip) | zstd-jni, snappy-java, lz4-java | aircompressor (the same formats) | byte-identical after a round trip |
| Key-value disk store | `DiskStore` (get, put, remove, scan in key order) | RocksDB | H2's MVStore (on disk, keys in order; each keeps its own folder, so a switch starts the other's cache empty) | the same answers for every key |
| Embedded SQL engine | `SqlEngine` (run a statement with memory, thread and time limits, answer in Arrow) | DuckDB | **none, by decision**: DuckDB is required like the JVM; if it cannot load the server says so in plain words and does not start | |

SQLite, the default database of a single server, is required the same way (its driver registered for status and version; no third
schema). LAPACK's first uses: Cholesky for correlated simulation and positive-definiteness checks, symmetric eigen for PCA and repairing a non-PSD correlation matrix, SVD for low-rank views, least squares for fitting.

**The module.** `com.ash.drishtiplatform.framework.nativ.core` (`Capability`, `Registry`, `Guard`, `Canary`, `NativeMode`, the status record), `.linalg`,
`.maths`, `.codec`, `.store`, `.sql`; plain Java on `drishti-common` only, wired by the server from its settings. Its users:
`drishti-compute` (the vector kernels), the lake modules and loaders (codecs), `drishti-common`'s disk cache (the store), the server (Health,
Admin, settings). The Java 25 sources (FFM, Vector API) compile only under a Maven profile active on JDK 25 and are found by
`ServiceLoader`: one home for every native and accelerated implementation, no second seam.

**The capability contract.** Every capability has the same parts: the interface in Drishti's types (Java arrays and buffers, never a
native type); the Java implementation, always present and the reference for parity; the native implementation, loaded lazily once,
declaring its OS, architecture, library file and Java version; a self-test at start (a mismatch keeps Java); a guard on each call's inputs
(sizes, NaN and Inf, bounds), so a bad input is a Java exception, never a crash; a breaker (a native call that throws or answers a
non-finite result where Java's is finite trips the capability to Java for the rest of the run); a canary every few hours; a switch; and
a status in Health (`native.<capability>`), Admin → Engines, the start log and metrics (planned: `drishti_native{capability, impl}`
and an admin endpoint). Native libraries unpack under `drishti.native.cache-dir` (`<data>/native-cache`).

**Beyond: the Python worker and other capabilities.** What exists only in Python (statsmodels, scikit-learn, the quant engine's models) is
reached through a Python worker beside the server over Arrow Flight (`DoExchange`), with its own switch, timeout, health and canary;
designed, not built. QuantLib is parked: when it is revisited, it runs in single-threaded worker processes (its Java binding,
`io.github.ralfkonrad.quantlib_for_maven:quantlib`, ships Linux, macOS and Windows natives and has no sessions, so its evaluation date is
process-wide), with a pure-Java core as its fallback. Further capabilities are chosen by capability, not by industry, each on the same
contract: adopted are ONNX Runtime for machine-learning inference (Tribuo as the Java side) and Google OR-Tools for optimisation
(Hipparchus simplex and Timefold); pure Java only are JTransforms (FFT) and simdjson-java; candidates when a client asks are GDAL and PROJ
(GeoTools, proj4j), H3, and libdeflate if a benchmark shows gzip as the bottleneck. Not taken: FAISS, CUDA, a second SQL engine.

## 26. The pivot engine

One generalised pivot for all of Drishti: "these measures, broken down by these dimensions on rows and columns, under these filters, as
of this date", for any amount of data and every measure Drishti has (a sum, a distinct count, a percentile, a
function a quant wrote this morning), with every total right. How people use it is the [Pivot guide](../guides/rupaka/PIVOT.md); this
section is how it is built. The mock-ups the screen was chosen from are in [mockups/pivot/](mockups/pivot/A.html) (A, the
Excel-familiar layout, was built; B and C are kept for reference).

### 26.1 The parts

```
 console grid · ViewModel · drishti.py pivot · REST · Arrow · xlsx            (people and programs ask; nothing computes in the browser)
                       │  a pivot view (dimensions, measures, filters, date, lens)
                       ▼
 ┌──────────────────────────── the pivot engine (the core) ────────────────────────────┐
 │ view → plan: cell keys (cells, row and column totals, grand total), per measure its kind │
 │ budget · busy gate · cache of partial states · estimate · progressive answer           │
 │ cluster: scatter the plan, gather partial states per cell key, merge in a fixed order    │
 │ finish → figures · show-as · provenance ids · explain · references · export              │
 └───────┬───────────────┬────────────────┬──────────────────┬───────────────┬───────────┘
         │ evaluate(cell keys, functions) → partial states per cell key (one interface)       │
   ┌─────▼─────┐  ┌──────▼──────────────┐  ┌───────▼───────┐
   │ tabular   │  │ providers a module  │  │ external SQL  │
   │ DuckDB    │  │ brings (its own     │  │ backend (not  │
   │ Delta,    │  │ engine's figures)   │  │ built)        │
   │ Iceberg,  │  └─────────────────────┘  └───────────────┘
   │ Parquet   │        custom functions: formula · SQL macro · Python (worker pool) · Java plug-in
   └───────────┘
```

**Terms.** A **view** is what the person asked. A **cell key** is a cell's coordinates (dimension → value, or "all" for a total) plus the
view's filters; it names a cell without listing its members. A **function** is an aggregation with four steps
([26.5](#265-custom-aggregation-functions)). A **partial state** is what `add` and `merge` produce for one cell key on one node. A
**provider** turns cell keys and functions into partial states over the data it owns. The **core** merges, finishes and shows; it never
computes a figure itself.

**Why one engine.** BI's matrix, the Pivot tab and a module's own cubes each draw a pivot; several pivots would mean several sets of totals,
several budgets, several exports and several ways of being wrong. One engine means one rule for a total, one provenance, one Excel export, one test
suite and one cluster merge. A module's cube is a **preset** of the pivot screen: a provider set and a landing, not an engine of its
own. Rachana's aggregates are the engine's functions too ([section 23](#23-one-grammar-one-engine)).

### 26.2 The pivot model

**The view** (what a saved view stores; the API takes the same as JSON): `source` (a table of a pack, a lake table, a panel's rows, or a
cube's source), `date` (or two for a comparison), `as-of` (latest, a Delta version, an Iceberg snapshot), `rows`, `columns`
(each a field, optionally grouped: `{ field: DATE, group: month }`), `values` (a measure, its label, `exact`, `show-as`), `filters`,
`slicers`, `totals`, `currency` (report currency and FX source), `sort` and `top` (`{ field, n, others: true }`: never silent, "top 10 of
41, the other 31 in Others"), and the `expanded` nodes.

**Dimensions are typed and ordered**, published by each provider's catalogue: string (manual groups, top N with Others; a configured order
or by value), date and time (day to year, the site's calendar and fiscal year, buckets from today), number (buckets by width, by edges,
quantile buckets), hierarchy level (ragged). A masked
dimension cannot be used as rows or columns, and says why.

**Cell keys, not member lists.** A view of R rows and C columns has R × C cells, R row totals, C column totals and one grand total, plus
every open subtotal level; the core turns them into cell keys (`{REGION: EMEA, month: 2026-10}`, `{REGION: EMEA, month: *}`,
`{REGION: *, month: *}`) and each provider decides how to evaluate them: the tabular provider compiles the whole set into **one**
`GROUP BY GROUPING SETS (...)` query; a module's provider maps each key to the members it owns and answers its own states. The **axis** (which values appear) is asked first, cheaply, so
the cell count is known before any measure runs and a view over the budget is refused with the count, never truncated.

**The answer** carries per cell its coordinates and values, per total its kind and level, the diversification of non-additive measures
(Σ children − node), the provenance id, the exactness per measure, the layer that answered (a rollup or the lake), progress and timing.
Every value is a number, a number with `approx: true` and its error, or `null` with the reason in `notes` (masked, refused, a shard down, a
currency that cannot be converted); nothing is blank without a reason.

### 26.3 Measure kinds and how each total is made

**A cell or a total is made from its members, never from other cells' figures.** What differs by kind is how cheaply:

| Kind | State | Merge | A total is | Marked |
|---|---|---|---|---|
| **Mergeable** | small and fixed (a sum; a sum and a count; Welford's count, mean and M2) | exact (associative and commutative) | the merge of its cells' states: no second scan | exact |
| **Sketch** | bounded (HyperLogLog registers, a KLL summary, a Space-Saving list) | approximate, within a stated error | the merge of its cells' sketches | ≈ with the error; exact on request |
| **Holistic** | unbounded (every value, or a vector per member) | none that is small | recomputed from its own members | exact (or refused over the budget) |

**Built-in states.** `sum` (Kahan-compensated float64, or decimal for declared decimal columns), `count`, `min`/`max`, `avg` as (Σx, n),
`wavg` as (Σwx, Σw), `var`/`stddev` as (n, mean, M2) merged by Chan's formula, a formula of mergeable parts as its parts' states,
`first`/`last` by a time column. `distinct`, `percentile` and `median` are holistic and exact by default, with a sketch **form** (not a
second name): HyperLogLog with 2^p registers (p = 12: about 1.6% relative standard error, 1.04 / √m), KLL with k = 200 (about 1.65%
normalised rank error), Space-Saving with 10 × n counters for a level's top N (counts over by at most the smallest counter). Which form
answers is the request's (`"exact"`) or, by default, the size's (`sketches.approximate-above-rows`).

**Exact on request without giving up scale.** A distinct count where the table is partitioned or clustered by the counted column adds
per-node exact counts; otherwise each node sends its distinct values per cell up to a budget (5 million values a view), above which exact
is refused with the size and ≈ kept. Exact percentiles use **iterative selection**: the KLL sketch bounds the answer to a narrow window,
one more mergeable pass counts the values below it and collects those inside it, and the rank is found among them (two passes on most
data, a third when the window holds too many values).

**Correctness the engine enforces.** Non-additive totals are right by the rule above; a sum across currencies is converted at a named FX
source and time (in the provenance) or refused as mixed currencies; percentages, rates and day counts are not summed (the catalogue marks
units, and the editor offers only the functions that make sense); row rules and masks apply in the compiled query before grouping, a masked
column is never a dimension, and an aggregate-only role may require a minimum number of members per cell; the cell budget refuses with the
count, top N always says "of how many"; every value carries its exactness; merges happen in a fixed order (shard order, then cell-key
order), so the same question gives the same digits on every run and every node count.

### 26.4 The providers

**The interface** (`PivotProvider`, one for all): `catalogue` (typed, ordered dimensions, the measures and the functions it evaluates
natively), `capabilities` (grouping sets, sketches, scope text, time travel, live, what-if, partials), `axis`, `estimate` (bytes, rows,
files, seconds per node), `evaluate` (an aggregation plan → partial states per cell key, for this node's part), `drill` (a cell's member
rows), an optional `scopeOf` (the cell as the provider's own scope text) and `version` (the lake versions read, part of every cache key). A
plan is the cell keys, the functions with their kinds and state types, the filters, the date, the as-of version and the lens. A partial is,
per cell key and function, a serialised state with its member count and notes; a provider may answer **final** figures for functions only
it can finish, and the core treats those as holistic.

**The tabular provider (DuckDB)** reads any table a pack declares by three routes chosen per table: the BI layers (the same DuckDB
connection and Parquet files BI reads), a direct lake scan of large Delta or Iceberg tables (DuckDB's `delta` and `iceberg` extensions over
the lake's files with the table's version pinned), and memory-only tables (`mem://`, registered as Arrow views with DuckDB's temporary
directory off). A view compiles to **one** parameterised statement (values bound, never spliced), row rules and masks first:

```sql
SELECT REGION, date_trunc('month', DATE) AS month,
       GROUPING(REGION, month)                  AS g,          -- which grouping set a row belongs to
       sum(AMOUNT)                              AS s0,         -- mergeable state of sum
       sum(CHANGE), count(CHANGE)               AS s1a, s1b,   -- avg as (sum, count)
       hll_registers(hash(SOURCE_ID), 12)       AS s2          -- a sketch state
FROM   lake_scan('<table>', version => ?) t
WHERE  <row rules> AND CATEGORY IN (?, ?) AND STATUS <> ?
GROUP BY GROUPING SETS ((REGION, month), (REGION), (month), ())
```

It returns **states**, not figures, so answers merge across nodes, cache and finish in the core. DuckDB's native aggregates are used on a
single node when the answer is final there; their mergeable state forms whenever partials must be merged or cached. A `direct` table (a
PostgreSQL or DuckDB connector) gets the same SQL pushed to its source when every function is native to it. An in-memory provider
(`RowsProvider`) computes the same states by the functions' own `add` over rows held in memory (a panel's rows, Export data's staged
tables).

**A module's provider** (the SPI above): a cell key maps to the members the provider owns, its state is whatever its engine merges exactly, and its finish is the engine's own, so a module's figures reach the same pivot screen, cache, cluster merge and export as any table's. Providers a module brings are described in that module's documentation; the framework ships the tabular provider and the in-memory one.

**Designed, not built.** An **external distributed SQL
backend** (Trino, StarRocks or ClickHouse) as a provider, for interactive views over tens of terabytes by many people at once: the tabular
compiler would emit its dialect and its answers come back as mergeable states; parked unless the benchmark shows common views over five
minutes on three nodes.

**Documents: paths, lists and grains.** An entity document (a record with nested lists) is stored whole in a JSON column `doc` beside a few
promoted typed columns (`layout.<kind>.columns`). Every pivot field is a **Rachana path** (`$.HISTORY[0].YEAR`,
`$.HISTORY[?@.YEAR > 2020][0].VALUE`, `size($.HISTORY)`, `$.HISTORY[*].VALUE`), parsed by Rachana's own parser and compiled: a
path a promoted or dataset column holds reads that column; anything else becomes DuckDB JSON over `doc` (`json_extract`, `unnest` for
`[*]`, `list_filter` for `[?...]`); a Rachana function with no SQL form is refused for a pivot, never evaluated a second way (`DocPath`,
`DocFields`, `DocView`). Three routes, fastest first, chosen by the engine: the promoted column, a BI dataset column extracted once per
business date into the `cached` layer, an ad-hoc path at query time (shown by the scan estimate first; a large one refused with the
cheaper route named; administrators see the most used ad-hoc paths with **Promote** and **Add to dataset**). **The grain comes from the
path**: no `[*]` is the entity's grain, each `[*]` steps into a list, and the deepest list a view uses is its grain; a coarser figure in a
finer view is counted **once per parent** (an aggregate over the distinct parents in each cell, `OncePerParent`; a parent whose children carry two different values is a data error: an empty cell with a note, a Sutra error); two lists not one inside
the other (`HISTORY` and `FACTS`) are never crossed (refused with the reason); a filter on a list field means "any element" at the
entity's grain and "this element" at the list's grain; masks and row rules apply per path.

### 26.5 Custom aggregation functions

**The contract**, the same for built-ins and custom functions in every language:

| Step | Called | Receives | Returns | Rule |
|---|---|---|---|---|
| `start(params)` | once per cell key per worker | the parameters | an empty state | pure; no data |
| `add(state, batch)` | once per columnar batch (Arrow, 64K rows by default) of the cell's rows | the declared input columns only, masked as the reader sees them | the state | vectorised over the batch |
| `merge(a, b)` | when two states of the same cell meet (batches, threads, nodes, the cache) | two states | one state | associative and commutative, within the declared tolerance |
| `finish(state)` | once per cell, on the coordinator | the merged state | a number or a small record | pure |

A state is serialisable with a declared size bound; it crosses processes and nodes and lives in the cache. A function declares its kind:
mergeable, sketch (with the error its author states) or holistic (no `merge`: it gets all of a cell's rows in one call, bounded by
`functions.holistic-max-rows` and `holistic-max-mb`, refused per cell over them; holistic cells are gathered to one node within the budget,
and a view that would gather more is refused before any data moves).

**Four languages, one contract.** A **formula of built-ins** (the first route offered: compiled into the provider's plan, SQL on DuckDB
and Java on a module's provider, of its parts' kind); a **DuckDB SQL macro** (mergeable when the engine can rewrite it into states of
mergeable aggregates, else holistic); **Python** in the node's sandboxed `pivot-fn` pool, vectorised over Arrow batches; a **Java
plug-in** loaded from an approved, sha256-pinned jar. A function is named `fn:<owner>/<name>@<version>`. User Python never runs inside
the server's DuckDB (DuckDB's Python API has scalar functions only, and the server's process is not user code's place): the provider
feeds the pool Arrow batches.

**The harness** (`FunctionHarness`): a function is not saved, shared or used until its split-and-merge answer equals its one-pass answer.
It runs one pass; batches of 1, 7, 1,000 and 65,536 rows; splits into 2, 3 and 16 parts merged in random orders and tree shapes over five
seeds; empty, null, single-row, all-equal, infinite and NaN inputs; and every state serialised and read back before merging. It fails a
mergeable function beyond the tolerance (1e-12 relative; exact for integers and decimals), a sketch beyond its declared bound, and any
function that is non-deterministic, too slow per million rows or whose state outgrows its bound. The **playground** (Pivot → Functions →
New) shows the code, sample rows (pasted or a seeded, masked draw), the states after each part and merge, the check on every edit, the
measured cost and its projection on a real table.

**Python's sandbox** (`drishti_engine_python.pivot_fn`, the host supervisor's audit-hook guard and the worker package's pyarrow table files): warm workers, `python -I`, an
empty environment, one call at a time, a worker serving one function version only; no network, no file reads outside the installation
and no writes at all, no processes; the pool's package allow-list; per-call time and per-worker memory limits; only the declared columns
of rows already ruled and masked; a state within its declared size, validated before it is merged or cached. Batches travel as Arrow IPC
stream frames over the worker's pipe, never through scratch files; Python functions never read memory-only stores (the view is refused
in words).

**Versions, approval and labels.** Every save is a new version and a view names the version it uses; a function is private until an
approver who is not its author approves it for a group or everyone (audited, revocable: views then say "function withdrawn"); every figure
from a custom function is labelled with its name, author and version; a module engine's own measures stay Java engines, and a custom function
can never take their names or appear in their runs.

### 26.6 Scale

**How a large pivot runs.** (1) Plan: the axes first, so the cell count is known; then the cell keys, functions and kinds. (2) Estimate:
bytes, files and seconds from the lake's metadata after pruning, before any data is read; over the confirm level the person chooses (run,
narrow, use a rollup, run in background). (3) Route: aggregate awareness picks the smallest layer that answers every function exactly (a
rollup, the BI columns layer, the lake); a plan partly answerable from a rollup is split. (4) Scatter: files or shards are assigned to
nodes; each node's executor compiles its part to one DuckDB query (or one vector batch) and returns partial states per cell key. (5)
Gather and merge in node order, then cell-key order. (6) Finish, show, and cache the **states** by (provider data version, cell key,
function).

**One executor per node**: a bounded pool of DuckDB connections (one per four cores by default), each with its threads and memory limit;
a slow node's files are re-assigned (hedged) to an idle node holding the same data after `cluster.hedge-after-seconds`, and the first
answer wins (both equal by construction). On shared storage files are assigned by hashing the file path over the nodes that run the
`pivot` engine, so caches stay warm; node-owned data (a module engine's shards, a pack bound to a node, memory-only tables) is computed by its owner and
only partial states move; a small table runs on one node. One request per node carries all of a view's cell keys. The ordered combine is
the one the shard machinery uses (section 32.7 to 32.9), lifted into the
core for every provider (`OrderedMerge`, `PartialCodec`, `PartialGather`).

**Read less.** Only the plan's columns are read (Parquet is columnar); partition pruning and statistics skipping use Delta's per-file
minimum and maximum (the first 32 columns by default), Iceberg's manifests and Parquet's row-group footers; tables are partitioned by
business date and clustered (Z-order on Delta, sort orders on Iceberg) by the two or three dimensions most used as filters; the lake
readers' disk cache keeps hot files local.

**Sketches.** HyperLogLog is computed in SQL in the same `GROUPING SETS` statement (`hash(x)`: the first p bits pick the register, the
rank of the first 1-bit in the rest is its value; the maximum per register taken in Java; merges are register-wise maxima, exact to the
byte; two hash families never merge). KLL is built in Java from each cell's quantile points (`quantile_disc` at 2k + 1 fractions) and its
count, each point weighted by the values it stands for; its merge's coin is a hash of the sketch's own count, so a fixed order repeats to
the byte. Space-Saving is built from a cell's value histogram; a level's top N by a count of rows may be chosen by one summary of the
parent's cell when ≈ is asked (`TopFirst`), with exact figures and membership within the floor.

**Rollups of partial states, refreshed on load.** A rollup stores the states of mergeable and sketch functions at its grain; an appending
load adds only the new files' states, a restatement recomputes only the partitions it touched; a plan is answered from the smallest rollup
whose grain covers its dimensions, filters and row-rule columns (`AggregateAwareness`, with date coarsening), and the answer names it; the
engine counts views that scanned the lake for want of a rollup and proposes one. Holistic functions are never rollup material.

**Estimates and progressive answers.** Seconds come from the bytes after pruning divided by each node's measured scan rate per storage
kind plus a per-file cost, always as a range (`ScanRates`). A view estimated over `progressive.after-ms` answers twice: first ≈ within
about a second from honest sources only (sketch states in a covering rollup, or a random sample of files within each partition with each
mergeable figure scaled up and its 95% interval; never a coarser figure split by guessed proportions), then exact cell by cell
(`Progressive`). Holistic measures are never sampled.

**Budgets, busy protection, the cache.** `max-cells` and `max-holistic-cells` refuse with the count and the dimension that makes a view
large; views over `busy-cells` pass the admission gate first; the partial-state cache is weighed in bytes in the one memory budget, and a
new data version invalidates only the cells of the tables it changed.

**DuckDB's limits, and what the design does.** One process on one machine: Drishti scatters and gathers states, DuckDB is the per-node
executor. High-cardinality grouping can run out of memory despite spilling: the cell budget bounds the groups, states are kept small,
holistic functions are size-bounded, the per-connection memory limit is set, and an out-of-memory is a refusal in words. Memory-only data
may never spill: such views must fit in memory or are refused. Object-store bandwidth bounds S3 scans: prune first, cache on disk, add
nodes. Many small concurrent queries: a bounded pool per node, queuing, the cache, rollups, coalescing of identical plans. The `delta` and
`iceberg` extensions ship with the distribution and load from it (no download at run time), their versions pinned with DuckDB's.

### 26.7 Beyond Excel: explain, time travel, what-if, provenance, live, references

- **Explain a difference** between two cells or one cell over two dates (`Explain`, `PriceVolume`): for mergeable measures the difference
  splits exactly into contributions by member along any dimension, and by cause where the provider knows causes (new members, members
  gone, value changes; for price × quantity measures, the price and quantity effects in a fixed order with the cross term shown). The steps always add up, and a residual is named.
- **Time travel and compare**: any view as of a business date and a data version; compare two dates or versions cell by cell, new and gone
  members marked, each side's provenance naming its versions.
- **What-if overlays** (`Overlay`, `WhatIf`, `WhatIfResolver`): exclude members, scale or override an input column, add hypothetical rows;
  the tabular provider joins the overlay into the plan; only affected cells recompute; the original stays beside the result; an overlay
  is private, saved with the view and never written to the lake.
- **Provenance** per answer and cell: data versions, files or shards and nodes, rows counted, filters and row rules in words, functions
  with their versions, the layer, exactness and error, time taken; one click to the rows.
- **Cell references** by coordinates (`pivot://owner/view@version/measure[DIM=value, ...]`): they survive re-sorts, new columns and new
  dates; a gone coordinate says "not in the view", never 0; Rachana's `cell(...)` reads them.
- **Live pivots** (`LivePivots`, `AnswerPatch`): on a signal (a data load of a kind for a date, `LoadService.onReady`, or a live panel's
  rows through the `TopicHub`) the touched views are computed again through `PivotCore.query`; the cache keyed by each date's data version
  means only what moved is read, and the source's rollups are refreshed first. `AnswerPatch` sends `status` (nothing moved), `patch` (the
  moved cells whole) or `reshape` (rows, columns or measures changed); the patch applied to the last answer equals a fresh query, cell by
  cell. Recomputes are coalesced and ordered per view and exact unless the view asked ≈. Not built: the batch-as-merge form that updates
  per-cell states straight from a stream's rows.
- **The screen's switches** (Exact / Auto / ≈, Progressive, Use rollups, Live) are `ScaleOptions` beside the view, never in it; every
  answer carries `computedAs` (what was asked, which measures sketches answered with their errors, which levels a summary chose, the
  routes, the sample, one line of words).
- **Cell comments** (`PivotCellComments`) are kept beside a saved view's numbered versions (one document changed atomically), each naming
  its cell by coordinates and the view version it was written on; audited without the text.

### 26.8 Expand and collapse

Rows and columns are nested levels with **+** and **−**, compact, outline or tabular layout and subtotals above or below. Only expanded
nodes are computed: opening a node is a new plan of that node's children only (one `GROUPING SETS` query, or one batch of a module's provider),
children already computed come from the cache, and the expansion state is part of the saved view and of a link. Any member may be expanded
by a **different** dimension (each node is its own cell key, so totals stay right); hierarchies may be ragged or parent-child (a cycle is
refused at load with the members named); a level's top N has one **Others** computed from its own members,
never total minus the top N; each level sorts independently and never moves a child out of its parent; the last level expands into the
member rows, virtualised and paged; the export keeps the outline as Excel's native grouping levels.

### 26.9 BI on the pivot engine

BI keeps its own design (datasets and models, one model per report, MQ as the one way to ask a model, time modes; [ARCHITECTURE.md §28
section 14](#281-the-table-layer-and-models-in-rachana)) and its compiler of a model's rows (row rules, masks, joins,
layers, dates). What moved is **who aggregates**: a matrix's totals and subtotals, a table's total row and a model query's `totals` are
every level in one `GROUPING SETS` statement of the engine's function states over the model's rows as the reader may see them; a
measure's additivity is the engine's answer for its function (`plainSum`); the console adds nothing up. BI's compiler writes the model's
**detail** query and does not run it: it becomes the FROM item of the engine's statement (`QueryService.Outer`), run in BI's engine where
the layers are, so no row leaves it; measures of several facts get one statement per fact, the levels joined (`BiMeasures`,
`BiAggregate`). A model's measure that is an expression of aggregates of one fact's rows is a pivot function; time intelligence, running
and analytic functions, filter contexts, balances and Python measures read beyond their group and have no total (a dash, with the reason
in the warnings). A dataset read directly from its source (`mode: direct`) gets no engine totals. The move had one path: parity tests
against figures recorded from the code it replaced (`BiParityTest`, `TrueTotalsTest`), then the old aggregation code deleted in the same
change. Not built: models as sources of the pivot screen, and BI's rollups as rollups of partial states.

### 26.10 The module: engine-analytics

A plain Java 25 library of drishti-platform-engines (`engine-analytics`, package `engines.analytics`), no Spring, holding everything that aggregates; the analytics host calls it in process, one copy on the class path. Its dependencies are `drishti-api`, the tools, Rachana's core and DuckDB (`duckdb_jdbc`, provided by the host). **No other module re-implements aggregation**: a build test (`AggregationOwnerTest`) fails any class
in the framework that implements the function SPI's steps or emits `GROUP BY` for a pivot.

| Package | Holds |
|---|---|
| `core` | the pivot model, plans, merge and finish: `PivotView`, `CellKey`, `CellSet`, `Axis`, `AggregationPlan`, `PivotCore`, `PivotAnswer`, `ShowAs`, `ScaleOptions`, `TopFirst` |
| `spi` | `PivotProvider`, `AggFunction` (start, add, merge, finish), `Kind` (mergeable, sketch, holistic), `Batch`, `Viewer` |
| `functions` | the built-ins and sketches: `Builtins`, `Functions`, `Hll`, `Kll`, `SpaceSaving`, `Sketches`, `OncePerParent`, `Windows`, `Final` |
| `sql` | `GroupingSetsCompiler`, `DuckDbExecutor`, `TabularProvider`, `TabularSource`, `SampledResolver`, `RowFed` |
| `rows` | `RowsProvider` (rows held in memory) |
| `formula`, `custom`, `python`, `harness` | formula functions and SQL macros, custom-function storage, versions, approval and official-run guards, the Python worker client, the harness and playground |
| `cluster`, `cache`, `rollup`, `scale`, `live`, `explain`, `whatif`, `export` | `PartialCodec`, `OrderedMerge`, `PartialGather`, `ClusterRoute`; `StateCache`; `Rollups`, `AggregateAwareness`; `ScalePolicy`, `ScanRates`, `Progressive`; `LivePivots`, `AnswerPatch`; `Explain`; `WhatIf`; `PivotExport` |

The server wires it (`server.pivot`: `PivotController`, `PivotViews`, `PivotViewVersions`, `PivotCellComments`, `KindSources`,
`PanelSources`, `DatasetLayers`, the document fields, the Python process client, the scale and live configuration): Export data's tables
as sources, the providers a module brings (which implement the SPI), REST, busy protection,
the memory budget for the cache, saved views and audit. The console's `drishti_pivot-engine.js` asks and lays the answer out;
`drishti-grid` (Drishti Elements) is the one grid; the presets are `drishti-console/config/pivot-presets.yaml`.

### 26.11 The screen, charts and export

The screen is Excel's PivotTable as people know it (field list and four zones, show-as, calculated fields over states so they are right at
every level, typed grouping, slicers, conditional formats, drill-through) with what Excel lacks where Excel's equivalents would be (the
switches, provenance, comments). On a phone the grid's top-left and the headline come first, charts at a glance, expand, drill, explain and
provenance under More, and the field list and the function playground on a wide screen only (not built beyond the narrow layout). **Charts of a
selection** are suggested from its shape, linked both ways to the grid, and **never stack a non-additive measure**: a distinct count by group is drawn
beside the overall distinct count with the difference as its own segment, from the engine's own gap; drawn with drishti-chart over the vendored
ECharts. **Export** asks what (the pivot as shown with its outline, a cell's underlying rows, a chart's data, the view definition) and
how: xlsx with Excel's native outline levels, a `SUM` formula only where a total is a plain sum of its parts and the server's value
otherwise, a Provenance sheet (data versions, functions with versions and authors, filters and rules in words, exactness, who and when);
CSV (one row per cell and measure, or the grid; zip and gzip for several or big files); JSON Lines; Arrow. Exports stream from the server,
memory-only data is never written to a temporary file, and every export is audited without its values. Not built: a native PivotTable
with its pivot cache (only measures Excel re-aggregates correctly would be data fields, the rest on a Values sheet), charts bound to it,
references as named ranges, Parquet and Power Query outputs, pinned charts with PNG and SVG export.

### 26.12 The switch, the API, the command line, rights and audit

`pivot` is a compute engine with its own file, `config/engines/pivot.yaml` (the engine catalogue: a module's cube needs it);
off, it does not exist on that server (`PIVOT`, the menu, Help pages, `drishti.py pivot` and the playground disappear, `/api/v1/pivot`
answers `404 DRS-1020`, a module's cubes cannot be on). Its settings are in [CONFIGURATION.md](../admin/CONFIGURATION.md). The API (`/api/v1/pivot`:
query, estimate, expand, cells and their rows, provenance, compare, views, catalogue, functions and their test, live, export; explain under
`/api/v1/explain` kind `pivot`; function approval in the one Approvals queue) and `drishti.py pivot` use the same words, and a refused view
prints the same sentence as the screen. **Rights**: the provider applies the person's row rules and masks in the plan before grouping (BI's
security rewriter for models, a module engine's own scope entitlements); a shared view opens with the reader's entitlements and never
carries the author's numbers; custom functions receive only declared columns of rows the reader may see. **Audit**: every view run (who,
source, data versions, rows read, functions with versions, time), every export, every function save, test, approval and revocation.

### 26.13 Tests that prove it

`GroupingSetsCompilerTest` (one query for cells and every total level, parameters bound, row rules before grouping), `MergeOrderTest` and
`ClusterMergeTest` (the same digits on 1, 2 and 3 nodes and any arrival order), `TrueTotalsTest` (every non-additive total equals the
measure over the union of its members), `SketchErrorTest` (HLL, KLL and Space-Saving within their stated errors on seeded data; exact on
request equals exact), `ExactQuantileTest`, `FunctionHarnessTest`, `CustomFunctionsTest`, `FormulaFunctionTest` and
`PivotFormulaParityTest` (formulas equal in Java and SQL), `test_pivot_fn.py` (Python's four steps and sandbox), `CurrencyAndUnitsTest`, `ShowAsTest`,
`ExplainAddsUpTest`, `WhatIfOverlayTest`, `RollupTest`, `ProgressiveTest`, `ScaleSwitchesTest`, `LivePivotTest`, `ParquetRouteTest`,
`DocumentPivotTest` (paths, grains, once per parent, lists never crossed), `PivotExportTest`, `BiParityTest`, `AggregationOwnerTest`, and
the browser tests of the screen. The benchmark harness is `tools/bench/pivot_bench.py`; its runs (synthetic rows of 5, 25 and 75 GB on
one and three nodes, cold and warm, with and without a rollup; larger sizes only extrapolated and labelled so) and results are in
[BENCHMARK.md](../admin/BENCHMARK.md#4-the-pivot-engine-at-scale).

### 26.14 Not built yet

Beyond the items named above: the per-person limit on running large views; the batch-as-merge form of live pivots on streams; layout
advice (a proposed clustering from the dimensions views filter by); asking for a view in words through the AI layer (it would propose a
definition the person sees before it runs, never computing a figure); automatic insights (outliers, sudden changes, concentration, flagged
with the reason); references in formulas and Excel; the native PivotTable export; tabular reads of the BI layers and of object stores
through the pivot (local Parquet files are read today).

## 27. Compute engines

This section is the built-in engines (`ComputeEngine`); hosted engines are [ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md) (the glossary is [MICROKERNEL.md](MICROKERNEL.md) section 5).

A compute engine (the pivot engine, the in-memory lake, the data loader, Arrow
Flight, OpenBLAS, and any a module brings) is switched on or off per node, each with its own configuration file, and off means the engine does not exist on that
node. How an administrator uses it (the files, what off means for people, dependencies, Admin → Engines, the cluster, the command line) is
[ADMIN_GUIDE.md section 21](../guides/ADMIN_GUIDE.md#21-compute-engines-on-or-off); this section is how it is built.

### 27.1 The catalogue

The engine catalogue is part of the product: `kernel/drishti-server/src/main/resources/engines/catalogue.yaml`, with the console's byte-identical
copy `drishti-console/config/engines.yaml` (`EngineCatalogueTest`). Each entry holds the engine's id, title, file, the settings prefixes it
owns, what it **needs** (on the same node: the needing engine calls the needed one in process) and **uses** (works without it, with the
parts that read it hidden), and everything it brings to the screen: `words`, `menus`, `help`, `landings`, `tiles`, `lenses`, `bi`, `cli`,
`playgrounds`, `connectors`, `kinds`, `ai-tools`, and the console's paths (`console:`; `=/play` is that path only). The console's menus,
Help, tiles and lens links, and Admin → Engines' "what turning it off hides", all read these entries; nothing is coded per engine. The
longest API prefix wins. A new engine adds one entry, its files and a `ComputeEngine` bean; `installed: false` marks an engine listed ahead of its build. The
catalogue's build test refuses a cycle in `needs`. A dependency read over Drishti\*net (`needs-anywhere`) is reserved; no engine declares
one.

### 27.2 The files and their order

Each engine's file exists twice, byte for byte: `kernel/drishti-server/src/main/resources/engines/<id>.yaml` in the jar and
`config/engines/<id>.yaml` for the site. `application.yaml` imports both, jar copy first, **before** the local file and the packs overlay:

```yaml
spring:
  config:
    import:
      - classpath:engines/pivot.yaml
      - optional:file:${DRISHTI_ENGINES_DIR:./config/engines}/pivot.yaml
      # ... one pair per engine, in the catalogue's order
      - optional:file:./application.local.yaml
      - optional:file:${DRISHTI_PACKS_OVERLAY:${drishti.data.dir}/packs/added.yaml}
```

Spring Boot's order gives, strongest first: the command line and environment, the packs overlay (no engine keys), `application.local.yaml`,
the site's engine file, the jar copy, `application.yaml` (no engine keys). `drishti.engines.{dir, drain, watch-seconds}` stay in
`application.yaml`, and so do `drishti.admission.*`, `drishti.memory.*` and `drishti.disk.*`, which guard the whole server. A lens's
presets (`EditionEnvironmentPostProcessor`) sit above the engine files.

**Switch and source** (`EngineSwitches`) reads Spring's own property sources in order and reports which one decided each switch. The keys
`drishti.<engine>.enabled`, `drishti.<engine>.<setting>` and `drishti.pivot.enabled`, set above
the shipped files, stop the start (the refusal names the key to use). Each lens's `config/distributions/kernel.yaml `features:`` entry names the engine switch
(`calc: { server: [drishti.calc.enabled], console: [labs.calc] }`).

### 27.3 The lifecycle and what off means on the server

Every engine implements one lifecycle, `ComputeEngine` (`start`, `changing`, `stop`, `memoryBytes`, `datesOpen`, `threadPrefixes`, `running`); each engine's configuration
makes one `BasicEngine` bean, and `EngineRegistry` finds every `ComputeEngine` bean, so an engine still to come registers by itself. The
services keep their Spring beans, but they are thin: their open dates, caches, pools, schedulers, watchers and answers are created on first
use and released by `stop` (the same release as Admin → Caches' purge of the engine). Each service asks the registry before any work and
refuses with `EngineOffException` (`404 DRS-1020`). An engine off at start creates no thread, opens no date, registers no connector of its
own and no computed kind (`measure-result`, `profile-result` ...), and reserves no memory in the safety nets (the automatic `open-heap-mb`
shares go to the engines that run); `/actuator/health` shows it `off`, never `down`. The in-memory lake off at start is built with no
store.

**Connectors and kinds.** An engine's catalogue entry splits what it touches: **its own** connectors and computed kinds (not registered
while off) and **what it reads**. An input kind marked `engine-input: true` (large, used only to feed engines: `result-vector`, `scenario-values`,
`profile-path`, `simulation-run`, `position-input`) is not read ahead, warmed or pinned on a node where no running engine reads it;
its connector stays registered for the pack's own pages (`XPATH` browses a path). Reference kinds are never affected.

**Live on and off.** Off: the gate refuses new requests, the requests in flight drain (the sequence is [ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md) section 7.3), then `stop` releases everything and unregisters connectors and kinds; the live channel tells open pages. On: `start` reads and
checks parameter files, registers connectors, creates threads. `memory-lake` and `flight` are recorded in the switch ledger and wait for a restart
(direct-memory caps and the Flight port are set at start; the launchers' `tools/lake/memory_caps.py` reads the lake's file).

**The switch ledger, not the file.** An engine's switch is a switch-ledger entry (scope `engine`) and Admin → Engines never writes an engine file; scopes, precedence and the start read are [SWITCHES.md](SWITCHES.md).

### 27.4 The gate, routing and the digest

`EngineGateFilter` (filter order 4, after the caller is known) maps a request's path to its engine by the catalogue and counts the requests
in flight per engine (the drain). Not running here: `EngineCluster` forwards it to the least loaded peer whose digest says it runs the
engine (`RunCluster.call`, signed with the cluster key, on behalf of the caller; the answer carries `X-Drishti-Engine-Node`), else `404
DRS-1020`. An engine `starting` or `stopping` on a node is not routed to. The capability digest carries the engines in its `services` map
(entry `engines`: `pivot:running,flight:off,...`), so the digest's shape is unchanged and an older peer reads it; a change announces a new
`digestHash` at once. A node with an engine off never owns that engine's shards (it leaves the shard map as a draining owner does). A peer's change from
another node's Admin → Engines arrives as `POST /api/v1/net/engines`, signed, and is applied as a local change; both nodes audit it.

### 27.5 The console

`/public/about` (what the console polls) and `/api/v1/about` carry `engines: [{id, title, here, cluster}]`; the console learns them with the
edition (`core/engines.py`, `Editions.learn`) and again at once after a change made on Admin → Engines. `core/engines.py` answers every
question: `engine_available` (running here or on any node), `word_hidden`, `typed_engine`, `path_engine`, `menu_hidden`, `help_hidden`,
`tile_hidden`, `lens_hidden`. What runs is each app's own (`engines.State` on its editions, read per request through `AppEngines` in
`core/app.py`), never shared between apps of one process. It is wired into `Edition.word_on`, `command_shown` and `typed_shown` (so FUNC,
type-ahead, Home cards and chips follow), the route gate (`core/edition_gate.py`), the menus (`requires: engine:<id>` and the catalogue's
`menus:`; an Engines-menu column names its engine with `engine: <id>` and its readers with `opens:`, checked by `core/menus.py`
`engine_refused` for the column and the typed word alike), Help (`help.yaml engine:` and the catalogue's `help:`), the lens links and `/go`.
BI: `EditionBi.engines(...)` drops a dataset or model whose name starts with an engine's `bi:` prefix, and every item on it, while the
engine runs nowhere. Admin → Engines is `routes/admin_engines_routes.py`, `templates/admin/engines.html`,
`static/js/drishti_admin-engines.js` and `static/css/drishti_admin-engines.css`; the command line is `tools/enginescli.py` (`server engines`
and `admin engines`; `problem_error` maps `DRS-1020` to exit 3 for every command).

### 27.6 Configuration document and checks

`tools/settings_catalogue.py` has the area **Compute engines: `config/engines/*.yaml`**, one table per file, read with the same comment
reader as `application.yaml`; CONFIGURATION.md and Help → Configuration list every engine key under its file. `--check` fails when a shipped
engine file and its jar copy differ, when a catalogue entry has no file or a file no entry, and when a key appears in both
`application.yaml` and an engine file.

### 27.7 Decisions

| # | Question | Decided |
|---|---|---|
| 1 | Where the command line lives | `drishti.py server engines` beside `server commands` and `server packs`, with `admin engines` accepted |
| 2 | Off answers `404` or `403` | **404** (`DRS-1020`): nothing is forbidden, the engine is not on this server; the words say so |
| 3 | `memory-lake` turned on from the page | written to the file with **restart needed** |
| 4 | Changing another node's engine from any node | yes, signed with the cluster key and audited on both nodes |

### 27.8 Mock-ups and build checklist

Three options of Admin → Engines, self-contained HTML (dark by default, light with `#light`); **A was chosen**, with C as its Cluster tab:

| Option | What it is | Screenshot |
|---|---|---|
| [A: the engine list with a review panel](mockups/engines/A.html) (**chosen**) | one table of engines on this node (switch, state, memory bar, needs, used by, where the switch comes from); a side panel opened by a change: the reason, the dependency check, what will be hidden, live or restart; History below; the cluster as a second tab | [A.png](mockups/engines/A.png) |
| [B: engine cards and a dependency map](mockups/engines/B.html) | a card per engine arranged by family, with a small dependency map; a change opens a confirm dialog | [B.png](mockups/engines/B.png) |
| [C: the cluster matrix](mockups/engines/C.html) | nodes × engines in one grid, each cell a switch with its state and memory; an "available to people" row | [C.png](mockups/engines/C.png) |

A is the shape administrators know from Functions (a list, staged changes, a review panel with the reason, History) and shows what depends
on an engine and what disappears at the moment of the change; C's matrix is the better view for a large cluster and is A's Cluster tab.

| # | Part | Status |
|---|---|---|
| 1 | The catalogue and its build test | built |
| 2 | The engine files, their jar copies, the imports, the other key names and the start warning, `features.yaml` naming the switches | built |
| 3 | `ComputeEngine`, `BasicEngine`, `EngineRegistry`; every built engine behind `start` and `stop`; `404 DRS-1020` | built |
| 4 | Connectors and kinds registered only while the engine runs; `engine-input` kinds not read ahead | built |
| 5 | Live on and off: drain, release, unregister, the live-channel notice | built; the admission check on an engine coming on (`503 DRS-9502`) waits for its first consumer |
| 6 | Admin → Engines (mock-up A, Cluster tab C), the admin API, writing the file, History, audit | built; the impact answer lists the engines that need or use it and the nodes that still run it, not yet the saved BI reports and monitors that read its kinds |
| 7 | The console everywhere: words, menus, Help, landings, tiles, lenses, FUNC, type-ahead, playgrounds, BI | built; AI tools per engine wait for their consumers |
| 8 | Drishti\*net: `engines` in the digest, routing by engine, the cluster matrix and a peer's change | built |
| 9 | `drishti.py server engines` (and `admin engines`) | built |
| 10 | CONFIGURATION.md's engines area and its checks | built |

### 27.9 Tests that prove it

| Test | Proves |
|---|---|
| `EngineCatalogueTest` | the catalogue and the console's copy are identical; no cycle; every word known |
| `EngineFilesTest` | the import order (environment > local file > engine file > shipped copy), each other key name with its warning, the jar copies identical to the site files |
| `EngineRegistryTest` | an engine off at start creates no thread, opens no date, registers no connector or computed kind, reserves no memory; on, it does |
| `EngineApiTest` | a whole server: an engine turned off answers `404 DRS-1020` in words and on again answers; a dependency refusal (`DRS-1021`); the file written with its switch and `changed`; History; an engine off with its dependents hides their BI datasets and API |
| `EngineClusterTest` (two members) | an engine on one member only: the other's answer is the first member's, routed; off there: `404` within the gossip time; the digest carries `engines` |
| `EditionWorldServerTest` | a distribution's `features:` preset of `off` switches the engine off |
| `tests/test_engine_off_everywhere.py` (console) | for every engine of the catalogue (generated from it): its words unknown on the command line, in FUNC, type-ahead and search; no menu item, Help entry, tile, chip, BI dataset or playground link on any route; the CLI exits 3 with the words |
| `tests/test_engines_browser.py` | the page: switch, reason, review, refusal words, restart pill, history (with the guide's screenshots) |
| `tools/test_enginescli.py` | the command line and its exit codes |

## 28. Business intelligence on the table layer

BI owns **presentation**: reports, visuals, the designers (BI Studio), boards, statements, publishing, subscriptions and the presentation of
alerts. What it computes or defines underneath belongs to the platform, once: expressions are Rachana ([section 23](#23-one-grammar-one-engine)),
aggregation and totals are the pivot engine's, and tables and models are the table layer's ([section 24](#24-virtual-tables-the-central-table-layer)).
The user's view is [TABLES_AND_MODELS.md](../guides/rupaka/TABLES_AND_MODELS.md); every key of tables and models is [TABLES_AND_MODELS.md](../guides/rupaka/TABLES_AND_MODELS.md).

Principles that shape every part below:

| # | Principle | What it forces |
|---|---|---|
| P1 | The servers compute every number; the browser draws | no WebAssembly, Pyodide or DuckDB-Wasm on a BI page; no client totals, sorts or pivots; every device shows the same answer |
| P2 | Security before arithmetic, on the server, at every tier | row rules and masks bind to tables and models, are injected into the plan before optimisation, and no language construct removes them |
| P3 | A model is a mini database rooted in packs | every table traces to pack kinds; the model is the unit of query, security, contract, cache and audit |
| P4 | Consumers reference one model; they never own it | reports, boards, alerts, notebooks and subscriptions hold layout and local measures only; *Used by* is an index the server keeps |
| P5 | Data is not copied | the only stored data is disposable (refresh layers, rollups, result caches, run results, standing-query state); deleting it changes latency, never an answer |
| P6 | Streaming by nature | time (live, as-of, window) is a parameter of every plan; every query can be subscribed |
| P7 | Every query is bounded and visible | admission, budgets, estimates and background runs instead of unbounded work in the request path |
| P8 | AI only through the query layer | AI writes model queries, SQL or YAML drafts that are checked and run as the asking user; it never reads rows |

### 28.1 The table layer and models in Rachana

| Concern | Owner |
|---|---|
| Aggregation, totals, rollups | the pivot engine (`engine-analytics`) |
| Expressions (measures, computed columns, filters, row rules, the pivot's formulas) | Rachana (`drishti-rachana`) in checked mode; one compiler in the engine (`engines.analytics.lang`) |
| Tables (BI's "datasets") | virtual tables of the table layer (`drishti-tables`; `config/tables/<domain>/` and stored items of kind `table`) |
| Models (relationships, measures, hierarchies, parameters, model security, contract) | the layer's models (`.model.yaml`, items of kind `model`) |
| Cached, rollup and live layers | the layer's materialisation: `on-load`, a model's `rollups:`, `{ live: { rows, age } }`, a model's `history:` |
| Who reads tables | BI, the pivot, Sutras, alerts, Arrow Flight |

How BI reads the layer:

| Part | How | Where |
|---|---|---|
| BI's folder | reads `drishti.tables.root`; a table is an item of kind `table`, a model of kind `model`; a file in BI's older dataset or model form is refused with the migration's command (`DRS-9196`); a pack carries `config/rupaka/tables/` and `models/` in the layer's form | `bi.ItemFolder`, `bi.mq.ModelCatalog`, `bi.PackBi` |
| A table in BI's compiler | the layer's reader (`TableYaml`) and checks, then the table in BI's terms: paths as columns, the grain as BI's `each`, `keep: { latest }` as one row per key, rules and masked columns as BI's security, a table over a table as a narrowing, `materialize: { live }` as live mode | `bi.layer.LayerTables` |
| A model | read with `tables:` (aliases to tables and roles); `history:` samples the model's live facts | `model.layer.ModelDefParser`, `Flattener.withHistory` |
| One parser | Rachana's parser; its tree lowered to BI's compiler tree (`NodeLowering`); what BI composes written back as Rachana (`NodeText`); calculation-group items read without a parser of their own | `bi.dataset`, `bi.mq.ExpressionCheck`, `CalculationGroups` |
| The pivot's measures and formulas | BI hands the engine its measures from Rachana's tree; the pivot's formulas are lowered from the same parser | `bi.pivot.BiMeasures`, `engines.analytics.formula.FormulaLowering` |
| Pack-generated tables | the layer generates a pack's kinds as tables with the same columns, roles, meanings, references, grain, time mode and entitlements, and the lists it names as grain tables; regenerated, never migrated | `tables.catalog.PackTables` |

**Three layers.** A **table** is one governed table over a root (a pack kind, a SQL source, a Python transform, a model's answer, another
table); it owns grain and keys, column types and meanings, additivity, time mode, refresh, masks and row rules. A **model** puts tables in a
star (facts and shared dimensions, never physically denormalised) with relationships, measures, calculation groups, hierarchies, parameters,
perspectives, field properties, tighter security, a semver contract and stable ids. **Consumers** bind to exactly one model at a major
version; a report may add local measures, never joins. A consumer naming one table gets an **implicit model** (the table as the fact, its pack
dimensions one hop away, default measures), which "Make it a model" writes out as one shared model per table. Correctness by construction:
each measure aggregates at its own grain; facts meet through shared dimensions; a join that repeats rows is refused; additivity is declared;
amounts in different currencies are never summed without a conversion.

### 28.2 MQ: the one query object

The model query (`mq: 1`, `mq: 2`) is the contract for the UI, the API, AI and MCP, and the **semantic leaf** of the logical plan: Drishti
SQL compiles to MQ (or to MQ leaves under relational nodes), Rachana is carried inside it (`define`, `having`, row filters), and Python nodes
take MQ answers in and give typed tables out. `mq: 2` adds only what later features need, all reserved in v1:

```yaml
mq: 2
model: world-economics@1
perspective: analyst                 # a field list restricted to a perspective
params: { shift: -0.1 }              # what-if and field parameters (param.<name> also in select and sort)
calc: { Time: YTD }                  # calculation-group items applied to the selected measures
select: { fields: [economies.REGION_NAME], measures: [GDP (USD bn), Average growth] }
time: { as-of: 2026-10-09 }          # or live: true | window: { last: 1h }
options: { explain: true, budget: { millis: 2000, rows: 1000000 } }
```

The answer is `columns`, `rows`, `totals` and `meta` (the generation or data-version vector, tiers, `layer`, `rollup`, cache hit, warnings,
`dataAsOf`, `noAccess`, the canonical query, the plan hash, the security signature id, never the predicates). **Canonicalisation** (sorted keys
and filter values, ids instead of names, defaults filled, relative dates resolved, visual-only properties dropped) makes the same question in
any language produce the same plan hash, so caches, runs and standing queries are shared across SQL, MQ and the designer. A report visual
becomes one MQ (`VisualMq`); a report's own measures travel as `define`. `model:` resolves in the layer's catalogue; `POST /datasets/{id}/query`
answers `410 DRS-9150` with the equivalent MQ.

### 28.3 Drishti SQL

Drishti SQL (DSQL) is read-only SQL whose **tables are the aliases of one model** and whose **measures are `MEASURE('name')`**. It is never sent
to a connector as text; a connector receives only the fragments the planner pushes down, with bound parameters. One SELECT (or WITH … SELECT,
UNION of compatible selects); `JOIN` without `ON` (or `ON` equal to a model relationship) follows the model; inline aggregates over alias
columns become local measures; window functions run over the **result**; a time clause (`AS OF DATE`, `FOR LIVE`, `FOR WINDOW`) sets one time
per query. Refused (`DRS-9170` to `9179`): DDL and DML, multiple statements, table functions and file or URL access, joins on arbitrary
predicates, a measure in `WHERE`, another model, `SELECT DISTINCT` on a fact without grouping.

The binder resolves every name against the model's `describe` **as the caller** (hidden columns do not exist, masked ones are typed masked). An
**MQ-shaped** statement becomes exactly one MQ (`meta.query` shows it); a **composite** statement (CTEs, UNION, subqueries, result windows)
becomes a plan whose leaves are secured semantic aggregates and whose inner nodes are relational operators over those answers, executed in the
Java tier, so it can never see more than its leaves; a join or filter on a masked value is refused (`DRS-9161`). Inline expressions are read as
Rachana (`analytics.host.sql.SqlToRachana`); SQL keeps SQL's rule for `!=`. DSQL is allowed in `POST /api/v1/bi/sql`, `drishti.py bi sql`, the designer's
Query panel, Notebook SQL cells, tables whose source is a DSQL statement, and tests; never in measures, row rules or computed columns.

### 28.4 The expression language (DEL) and its checks

BI's expression language is Rachana; DEL, the earlier Python-like spelling, is folded into it with one spelling and no aliases. The migration
writes Rachana; the editors complete it.

| DEL | Rachana |
|---|---|
| `a and b`, `a or b`, `not a` | `a && b`, `a \|\| b`, `!a` (booleans only in checked mode) |
| `a if c else b` | `c ? a : b` (or `if(c, a, b)`) |
| `0 < x <= 10` | `0 < x && x <= 10` (a chained comparison is refused) |
| `x is None`, `True`, `False`, `None` | `x == null`, `true`, `false`, `null` |
| `x ** y`, `x // y` | `power(x, y)`, `floor(x / y)` |
| bare `column` in a table's row scope | `$.PATH` (or `@.PATH`, `^.PATH`): a table's expressions read the source |
| `alias.column.month` in an expression | `month(alias.COLUMN)` (in MQ field lists and hierarchies `facts.DATE.month` stays a field name) |
| `last`, `first`, `cumulative`, `today()` | `latest`, `earliest`, `running`, `asof()` |

**The null rule** is Rachana's (`null != 'X'` is true); the migration rewrites each DEL comparison whose meaning would change
(`a != b` becomes `a != b && a != null`), so every figure stays the same.

**Scopes.** *Row* (a table's column `expr`, `filter`, `keep`: `$`, `@`, `^`, `param.x`; aggregates refused, `DRS-9127`); *rule* (a table's
`rules[].where`, a model's `security.rows.<alias>[].where`, with `user.x`; never removable by any function); *aggregate* (a model's measures, MQ
`define` and `having`, a report's local measures: `alias.COLUMN` inside an aggregate, `measure('name')`, `param.x`; a bare column outside an
aggregate is refused with the fix); *context* (the first argument of `calc`, `share_of`, `parent_of`, `as_of`). `ctl.x`, `link(...)` and `fmt(...)`
are a Sutra's display concerns and are refused in tables and models.

**Filter context.** A measure is evaluated per group in four layers: (1) **security**, row rules and masks for this reader, fixed; (2) the
**query** (filters, slicers, drill, cross-filter); (3) the **group** (the current group's values); (4) the **measure**'s own `where` and `calc`
edits. `calc` edits layers 2 and 3 only (`where`, `ignore = [fields] | ALL`, `keep`, `via` for an inactive relationship), so `ignore = ALL` means
"all *you* may see"; nesting depth at most three; no context transition (iteration is explicit). It lives in the engine
(`engines.analytics.context.FilterContext`, `context.Periods`); BI's `Contexts` and `ContextFunctions` bind it to BI's SQL compiler. `share_of` and
`parent_of` drop filters (of everything the reader may see); the pivot's `pct_of_*` are of the visible totals, so the two families keep
different names.

**Checks.** Checked mode is Rachana's type checker (`rachana.el.check.Checker`) with BI's codes kept: `DRS-9127` type or scope, `DRS-9129` not
yet, `DRS-9152` unknown name, `DRS-9161` a masked field filtered. The same text means the same thing checked or not; checked mode only refuses
more. One function catalogue feeds validation, completion, `describe` for AI and the documentation. The console never parses an expression for
meaning: it asks the server's validate endpoints as you type.

#### Filter-context control: the design beside the familiar formulas

The principle stays: **every edit of the context is written, and one function
does each job.** Rachana gets no second `CALCULATE`: `calc` grows just enough, and the things familiar BI formulas do implicitly become named arguments.

**Filter edits.**

| Familiar formula | Rachana | Status |
|---|---|---|
| `CALCULATE([Amount], KEEPFILTERS(facts[STATUS] = "LIVE"))` | `calc(measure('Amount'), where = facts.STATUS == 'LIVE')` | built |
| `CALCULATE([Amount], facts[STATUS] = "LIVE")` | `calc(measure('Amount'), ignore = [facts.STATUS], where = facts.STATUS == 'LIVE')` | built |
| `CALCULATE([Amount], REMOVEFILTERS(groups[NAME]))`, or `ALL(groups[NAME])` as a modifier | `calc(measure('Amount'), ignore = [groups.NAME])` | built |
| `CALCULATE([Amount], REMOVEFILTERS())`, or `ALL()` | `calc(measure('Amount'), ignore = ALL)`: everything *you* may see | built |
| `CALCULATE([Amount], ALL(groups))` | `calc(measure('Amount'), ignore = [groups])`: a table name means all its fields | built |
| `CALCULATE([Amount], ALLEXCEPT(groups, groups[REGION]))` | `calc(measure('Amount'), ignore = [groups], keep = [groups.REGION])` | built |
| `CALCULATE([Amount], ALLSELECTED())` | `calc(measure('Amount'), ignore = GROUP)`: the group layer only, slicers and page filters stay | built |

The second row is the one difference such an author must learn. A filter argument of `CALCULATE` **replaces** the filters on its column; Rachana's `where`
**adds** to them, which is `KEEPFILTERS`. To replace, say so with `ignore`; the converter writes both arguments. We keep `where` as it is:
it can only narrow an answer, so a reader sees what it does.

`keep` alone stays as it is today: every layer 2 and 3 filter goes except those named. With `ignore`, `keep` narrows what `ignore` drops, which
is what `ALLEXCEPT` means: filters on other tables are untouched. `ALL` as a table function, returning rows, has no equivalent in an
expression: rows are a calculated table (below).

**Context transition.** Familiar BI formulas turn a row into a filter silently, whenever `CALCULATE` or a measure runs inside an iterator. Rachana writes
the iteration as `*_by`: per value of the `by` fields the inner aggregate is evaluated with that value as a filter, and the outer function
combines the results. That *is* the transition, with its grain visible.

| Familiar formula | Rachana | Status |
|---|---|---|
| `AVERAGEX(VALUES(dates[DAY]), [Amount])` | `avg_by(measure('Amount'), by = [dates.DAY])` | built |
| `SUMX(VALUES(groups[NAME]), CALCULATE(MAX(facts[Amount])))` | `sum_by(max(facts.Amount), by = [groups.NAME])` | built, with `min_by`, `max_by` |
| `CALCULATE([Amount], FILTER(ALL(groups[NAME]), [Amount] > 1000000))` | `calc(measure('Amount'), ignore = [groups.NAME], by = [groups.NAME], having = measure('Amount') > 1000000)` | built: a semi-join on the groups that pass |

An engine measure can be iterated but not added: `max_by(measure('<engine measure>'), by = [groups.NAME])` is the largest group figure; `sum_by(measure('<engine measure>'), ...)` is
refused with `DRS-9127`, as any stacking of a non-additive measure is. An aggregate in a table column stays refused too: where a familiar formula writes a calculated column
with `CALCULATE`, Rachana writes a calculated table and relates it.

**Calculated tables** are not a new thing: a virtual table can already take a model's answer as its source (`from: { model: ..., query }`, see
[TABLES_AND_MODELS.md](../guides/rupaka/TABLES_AND_MODELS.md)), so `SUMMARIZECOLUMNS` and `ADDCOLUMNS` become that query, and `FILTER` its `where`.
`UNION` and `CROSSJOIN` are a SQL table. Such a table may be related in the same model that produces it, as long as its query does not read itself (that cycle is refused). The table
is computed per business date, like any answer, never held as a stale copy.

```yaml
# familiar formula: Group Usage = SUMMARIZECOLUMNS(groups[NAME], "Amount", SUM(facts[AMOUNT]))
name: bi.group_usage
from: { model: usage-model@1, query: "an ordinary MQ: sum(facts.AMOUNT) by groups.NAME" }
```

**Calculation groups** are built: a group's items are templates over `SELECTED` with a precedence (higher applies first) and a format per item
(`ModelDef.CalcGroup`). The familiar `CALCULATE(SELECTEDMEASURE(), DATESYTD(dates[DAY]))` is the item `ytd(SELECTED, dates.DAY)`, and
`SELECTEDMEASURE() / CALCULATE(SELECTEDMEASURE(), ALL(groups))` is `share_of(SELECTED, over = [groups])`. When a template cannot apply to a
measure (a year-to-date of a non-additive measure), the cell reads *not applicable, and why* rather than failing the whole visual.

**`via:` per measure.** Inactive relationships are followed with `calc(agg, via = 'name')`, by name or generated id.
Relationships have names, and a measure may say so once for all of its expression. It is the same mechanism: `via:` compiles to the `calc`.

```yaml
measures:
  Amount by settle date:              # familiar formula: CALCULATE(SUM(facts[AMOUNT]), USERELATIONSHIP(facts[SETTLE_DATE], dates[DAY]))
    expr: "sum(facts.AMOUNT)"
    via: settle_date
  Amount, groups one way:             # familiar formula: CALCULATE(SUM(facts[AMOUNT]), CROSSFILTER(bridge[GROUP_ID], groups[GROUP_ID], ONEWAY))
    expr: "calc(sum(facts.AMOUNT), via = 'bridge_group', filter = 'one_way')"
```

The `filter =` argument is the per-measure override of a relationship's direction. Two active paths between the same tables are refused when
the model is saved, naming both paths; `via:` is how a measure chooses the other one. Screens:
[bi-depth mock-ups](LENSES.md).

### 28.5 The query engine and the plan

Every request, whatever the language, becomes one logical plan:

```
 request (MQ | DSQL | visual | alert | AI | MCP)
   │
   ▼
 1 Parse ─► 2 Resolve ─► 3 Bind ─► 4 Secure ─► 5 Guard ─► 6 Optimise ─► 7 Place ─► 8 Run ─► Answer
 MQ/DSQL    model@v,     names,    rewriter    fan-out,    pushdown,     tiers,     admission,
 Rachana    contract,    types,    per table   currency,   rollups,      fragments  deadline,
            envelope     scopes                reach       cache                    budgets
```

| Node | Meaning |
|---|---|
| `SecureScan(table, reader, time)` | one table's rows for this reader at this time: row rules ANDed, masks projected, hidden columns removed; produced by the security rewriter for every table touched |
| `Derive`, `Dedup`, `Regroup` | row-scope columns; explicit grain; grouping |
| `SemiJoin(fact, dim, rel)` | a dimension's filter (security or query) propagated to a fact |
| `Aggregate(fact, by, measures)` | a measure's leaves at the query's fields, along many-to-one paths only |
| `Meet(parts, on)` | full outer join of per-fact aggregates on shared fields (several facts) |
| `Context(sub-plan, edits)` | a sub-plan in a modified filter context |
| `Window`, `Having`, `Sort`, `Limit`, `Totals(levels)` | post-aggregation |
| `Rel(op)` | relational operators over secured answers (composite DSQL) |
| `PyTransform`, `PyAggregate`, `PyRender`, `PyCell` | Python nodes, run on the compute pool `python` (section 29) |
| `Answer(columns, meta)` | typed, masked rows and meta |

**Guards** refuse fan-out, an unreachable field or rule (`DRS-9156`, `DRS-9020`), summing across currencies (`DRS-9158`) and semi-additive
misuse. **The optimiser** is rule-based and answer-preserving: predicate pushdown into `SecureScan` and the source fragment; projection pruning
(row-rule columns always kept); the grain split into per-fact aggregates; **rollup matching** (only when the rollup's `by` covers the fields,
filters and the reader's row-rule columns, and holds the measures' components; security first); cache lookup; common subplans across a page's
visuals and standing queries; context lowering; top-N as its own sub-plan; aggregation pushed into a SQL-capable source when every scan of the
fragment is in one store.

**Tiers.** The *source* (via the pack's connector: its SQL or fetch, with bound parameters only), the *Java server* (layer and rollup reads,
joins, aggregates, totals, masks, live tables, standing-query state; an embedded DuckDB with bounded memory and spill), the *compute pool*
(`python`), and the *browser* (none: it draws). **Layers** are a physical choice for `SecureScan`: the columns layer (Parquet per table and
business date, rebuilt on load signals or a schedule, disposable), a rollup, the live table in memory, or the source (`direct`). `meta.layer` and
explain say which. **Totals** of a matrix or a table are the pivot engine's: every level, in one grouping-sets statement over the reader's rows.

**Execution.** Fragments run concurrently on virtual threads under admission (section 28.7) with deadlines; cancelling a request cancels its
fragments; Arrow flows between tiers; JSON is served up to `drishti.analytics.query.json-max-rows`. **Explain** (`options.explain`, `EXPLAIN SELECT`)
returns the annotated plan, showing *that* a rule applied and its text only to stewards.

**Caches, all disposable.** L0 parse and plan (per model version); L1 results, keyed by canonical plan hash, model version, security signature,
resolved time and generation vector; L2 refresh layers; L3 rollups (live rollups maintained by group); L4 Python results; L5 standing-query
state; plus the durable run result store (section 28.7).

### 28.6 Time: live, as-of and windows in one plan

Time is a plan parameter bound **per `SecureScan`**, resolved before the cache key: `as-of D` reads each table at its latest business date on or
before D (`per-table`, the default; `aligned` reads the newest date every table of the visual holds; a pinned or relative date is resolved
first); a live table at `as-of` reads its sampled history at the end of D (`DRS-9157` without one); `live: true` reads live tables' current state
and snapshot tables' current business date; a window reads the partitions in range, or a history. So one plan answers *now*, *as of a date* and
*over a window*, and a model mixes a live fact with snapshot dimensions. An as-of answer is immutable until a back-dated load bumps that date's
generation. Knowledge time ("as known at 10:00 yesterday") is out of scope; the version vector makes an answer reproducible while its layers
hold.

### 28.7 BI runs: every BI query as a bounded, visible job

Every BI question (report visuals, board tiles, model queries, SQL, statements, subscription sends) enters one asynchronous pipeline,
`RunService` (`com.ash.drishtiplatform.framework.server.analytics.items.runs`):

```
 submit ──► plan ──► admit ──► run ──► store ──► notify
            │         │        │        │         └─ inbox row (type bi-run) and the bell, for a visible run only
            │         │        │        └─ Parquet under <data>/bi-runs/results, keyed; never for live
            │         │        └─ a RunEngine: local DuckDB (interactive or run instance); split and external are interfaces
            │         └─ RunQueue (per user, per server), then Admission (class caps, slots, person and model shares)
            └─ RunPlanner: fingerprint, data version, reuse, estimate, tier, engine, confirm?
```

* **The inline wait.** The console asks with `Prefer: respond-async, wait=2`: done within the wait is `200` with the ordinary body and the run
  stays invisible; otherwise `202 {run}` and the run becomes visible; a run that needs confirmation is `409 DRS-9082` with the estimate. A caller
  without the header waits as before.
* **The planner** reads metadata only, never data: a partition's `meta.json` (`Layers.peek`), `SourcePlugin.rowEstimate(kind, date)` (Delta
  add-action statistics, Iceberg manifest record counts, store statistics), a learned rows-per-day history, else *unknown*, which is never zero. It
  estimates read and build rows, bytes and seconds as a range with its basis (`layers`, `delta-stats`, `iceberg-manifests`, `store-stats`,
  `history`, `unknown`); the factors narrow to measured percentiles. Progress is measured (dates built, then DuckDB's query progress) or absent.
* **Tiers.** *Interactive* (bounded work: one date, a covered question); *known heavy* (a rollup or product covers every date asked); *ad-hoc
  heavy* (a background job on the run engine, `BACKGROUND` class, a separate DuckDB instance with its own memory and threads). A live table in the
  plan is always interactive and never stored. An **interaction** (slicer, cross-filter, drill) never becomes a job: ad-hoc heavy fails at once
  with `DRS-9089` and the estimate, and the console offers to run it; a newer interaction on the same visual cancels the older.
* **Confirmation** above `confirm.above-seconds` (60) or `confirm.above-rows` (500 M) or an unknown basis; refusal past the largest engine's limit
  (`DRS-9086`).
* **The result store** writes `result.parquet` and `answer.json` directly from DuckDB (`COPY ... TO`, never through the heap), under `tmp/` then
  renamed. The **key** is the plan hash, the resolved dates, the **data version vector** (per connector, kind and date), the security signature and
  an engine-semantics tag; a source without a data version makes the result non-reusable. **Reuse**: a matching `done` result answers at once;
  a submit matching a running twin joins it (single-flight); report visuals share by **access profile** unless the visual depends on the viewer.
  Retention is 30 days after the last open, a total and per-person budget, a per-result cap.
* **Masks and sharing.** A run is computed as its runner. Sharing re-decides per recipient on every read: *sees the same* (same signature),
  *re-masked* (the stored rows with the recipient's extra masks), or *recomputed as them* (a run of their own); someone who may not read the model
  gets nothing. Administrators see state, size and node, never values.
* **Promote to a snapshot.** A model query's or SQL run's result is copied to `snapshots/<name>/v<N>/` and a draft table `from: { run }` is created
  (optionally a report on it), pinned by a token so only that table reads it; masked columns stay masked, `provenance` records whose rights
  computed it, and review applies.
* **Schedules.** A run's question is asked again on the subscriptions' schedule grammar, as its owner at firing time, each firing a visible run.
* **Rollup suggestions.** The run log counts finished heavy model queries per model, grain and filter shape (fields and operators, no values);
  past `suggest.min-runs` (5 in 7 days) and `suggest.min-seconds` (60) the rollup is drafted, and **Accept** writes it into the model's draft
  under `rollups:` for review.
* **Fairness.** Admission has a cap per work class (`drishti.analytics.exec.background-share`, `standing-share`), so background work never holds the
  slots interactive questions need; a person's share and a model's share bound the rest; background fragments take at most a share of a
  connector's pool. Refresh enters admission as `BACKGROUND`.
* **Cancellation** frees everything at once: queue place, admission waiter, building threads (interruptible connector slots), the DuckDB
  statement, the `tmp/` folder. Work whose caller is gone is cancelled unless the run is visible.
* **Restart.** `RunRecovery` requeues queued and running runs (reads are safe to restart; attempts bounded) or fails them with `DRS-9085` and a
  reason, and tells the runner; nothing is lost without a word.
* **The cluster.** Run records live in the content store, so every member sees the same runs. An ad-hoc heavy run executes on the model's
  **owner** (rendezvous hashing over alive Drishti\*net members, `ShardDirectory`), which holds its warm layers; a submit elsewhere is forwarded
  with the caller's on-behalf-of token. A run's own calls go to the node holding it; the list is scattered and merged. Leases (`lease.renew`,
  `lease.ttl`) are compare-and-sets on the run's document, so exactly one node adopts the run of a dead member.
* Settings: `config/runs/runs.yaml` and `drishti.analytics.exec.*`; codes `DRS-9080` to `9089`; Admin → BI → Runs shows the gate, the queues, the
  store, estimate accuracy and the repeated heavy questions.

### 28.8 Live answers and standing queries

Every MQ or DSQL question can be **asked** or **subscribed** (`POST /api/v1/bi/mq/subscribe`, `GET /api/v1/bi/mq/stream`). When a model's data
moves (a live batch, a load, a refresh) the **generation bus** names the model with its change set, and only the subscriptions on it are
evaluated. The `StandingQueryRegistry` groups subscriptions by (plan hash, security signature): **one evaluation per group**, however many
subscribers share it; each subscriber has its own throttle (at least 100 ms, default 250 ms) and a latest-wins mailbox, so nothing queues.

| Mode | When | On a change |
|---|---|---|
| `incremental` | `sum`, `count`, `avg` of the live table's own columns grouped by its columns | each changed row's old contribution out, the new in; no query |
| `incremental` | `min`, `max`, `distinct`, `percentile` | the touched groups are asked again |
| `recompute` | filter contexts, fields of another table, `top` filters, loads and refreshes | the question is asked again |
| `tick` | windows, time intelligence, Python, a model over its maintenance budget | asked again every `drishti.model.mq.tick` |

An evaluation slower than its throttle three times doubles it (`throttled`); a model over its maintenance budget degrades to `tick`; caps per
node and per user refuse with `DRS-9181`/`9182`. A change of a reader's roles or `user.*` attributes changes their signature: their
subscriptions are re-planned, never patched. A subscribed answer equals the asked answer at the same cursor. In the console, report visuals and
board tiles subscribe over the browser's one live channel (`mq:<subscription>`); the console carries all of one person's standing queries on
one server stream per holding node (`GET /mq/stream`, changed while open by `POST /mq/stream/{stream}`), routes each event by its subscription,
keeps only the newest pending answer per visual for a slow browser, and closing a tab ends them. A live table is maintained by key from the connector's pushes in one transaction per batch, with retention by rows and age, rollups kept
by group, and a sampled `history`. The stream that tells a page a live report changed carries no data: the page asks again as the reader.

### 28.9 Reports, boards and controls

A **report** is pages of visuals on a 12-column grid, bound to one model, parsed, checked and written by the server (`DRS-9030` to `9038`);
nothing in it executes. Its `format` is typed per visual family by JSON Schemas in the server
(`kernel/drishti-server/src/main/resources/rupaka/report/format/`), from which the designer's Format pane is generated, so the pane offers nothing the
server refuses. A **board** is a page with `layout: board` whose tiles name another report's visual and are answered by that report as the reader;
tile colours are evaluated in the browser over the reader's answer, notifications on the server per reader. A **statement** is a page with
`layout: statement`, laid out by the server (`StatementLayout`) into page-exact PDF (written by the server, Helvetica, no library) and Excel with
print setup, burst per recipient by subscriptions. **Controls** (slicers, field parameters, what-if parameters, calculation groups, bookmarks,
drill and cross-filter) are view state: the console sends the state and the server builds each visual's MQ from it, in a fixed order of
authority; a field parameter is a name substituted into the wells and sort on the server. **BI Studio** is one shell over the report and theme
designers; designers edit a YAML concrete syntax tree (comments and key order kept), the server validates with the same parser as publish, and
saves are guarded by the item's etag (`DRS-9007`). Exports, subscriptions and alerts ask each visual through
the same server code as the viewer, as their reader. **Alerts** on numbers are evaluated per person, server-side, with hysteresis and cooldown;
one alert engine serves report visuals, model measures, Sutra fields and board tiles.

### 28.10 Governance: versions, review, certification, lineage, impact, environments

| Mechanism | Design |
|---|---|
| Items | table, model, report (boards and statements are report layouts), theme, notebook, python; stable ids; an owner, workspace, audience and lifecycle (`draft`, `proposed`, `published`) |
| Versions | a saved state for every body change and a published version per publish; restore makes a new saved state, so nothing is lost |
| Contract | models carry semver; consumers pin a major; a breaking change (removed or redefined measure, hidden field, removed relationship) needs a major (`DRS-9126`) |
| Review | propose freezes the item; stewards and members with the `approve` power decide in the one Approvals queue; four eyes |
| Tests | expected values (and data tests) gate publish (`DRS-9043`) |
| Certification | only stewards; revoked automatically when a model changes incompatibly; never travels in a bundle |
| Lineage | report → model → table → … → pack kind → connector, past the connector to the place its file names (masked for non-administrators) |
| Impact | by name, recorded per place a report names a field; a publish that breaks published reports is refused (`DRS-9040`) unless forced; renames recognised by path or expression and applied to stored reports on request; changed types and meanings listed |
| Environments | bundles with every published version and checksums; import is a dry run first, all or nothing, with workspace and owner mapping; every import kept for roll back; a pack's BI content is imported as a bundle into the `packs` workspace |
| Audit | every act, and every query (`bi-query`: model, version, consumer, reader, signature id, plan hash, tiers, rows, time, cache hit, refusals) |

### 28.11 Security: row rules and masks

| Layer | Declared in | Enforced as |
|---|---|---|
| Pack entitlement | the pack | `SecureScan` returns no rows for a kind the reader may not open |
| Table row rules | the table's `rules` | ANDed into `SecureScan`; a reader matches any of their roles' rules; no rule, no rows |
| Masks | the table's masked columns, `drishti.security.redact` | projection to `•••` before any aggregation; masked dimensions not grouped; measures over masked columns null; filter, sort or top on them refused |
| Hidden | `hidden-for` | the field or measure does not exist for the role (absent from `describe`, SQL and AI) |
| Model rules and masks | `security.rows.<alias>`, `masked` | only tighter; a rule on one fact limits another through `related_rows('alias')` |
| The safeguard | `may-see-all` | publish refused without a rule or an audited note (`DRS-9130`) |
| Item access | workspace roles, audience | the catalogue |
| Model read and the envelope | workspace membership or the model's audience | needed to author on a model or send free MQ/SQL to it; a report reader without it may run only the questions the published report can generate |

Security is applied at every tier and in every language: the rewriter runs before optimisation and the optimiser has no rule that removes a
`SecureScan` predicate; DSQL binds to the same semantic query; context functions cannot reach layer 1; rollups match only when their `by` holds
the reader's row-rule columns; Python receives secured answers only; standing queries group only identical signatures; exports, subscriptions
and statements render per recipient; embedded calls mask whatever the user's roles; caches key on the **security signature**, the hash of a
reader's effective rules (with `user.*` resolved), masks, hidden set and entitlements, an opaque id that lets readers with identical security
share answers and never reveals the predicates.

### 28.12 AI hooks

```
 question ─► policy (on? provider? who? mode) ─► grounding: describe(model, as the user) + ai: metadata + perspective + golden examples
           ─► provider ─► MQ, DSQL or a YAML draft ─► validate as the user ─► one repair on refusal ─► run as the user ─► answer (engine numbers)
           ─► optional wording call (only under `aggregates`, secured aggregates only)
```

The hooks (`bi-draft`, `bi-ask`, `bi-explain`, `bi-suggest`, `bi-explain-checks`, `bi-helper`, `subscription-narrative`) pass two gates, the BI
power and the AI layer's policy, and are audited without prompt or answer. The provider never receives rows, connector names or paths, masked or
hidden field names, or a measure's definition; in `labels-only` (the default) it never sees a figure, in `aggregates` only the asking user's
secured aggregates. A draft is shown only after the report checker passes it; nothing is saved or published by the model. Explain's lineage and
breakdown are computed by the engine; the model only words them.

### 28.13 Migrations of old BI files

BI reads only the table layer's form (`rachana: 3`) and Rachana. A file in the older form is refused at read with `DRS-9196` (the tables layer's `DRS-9614`) and the message names the fix: write it as a table or a model.

## 29. Python compute: one Python runtime

Drishti runs computation that is not Java, and code people write, **out of the server's process**, in worker processes the server
supervises: the module `drishti-compute` (supervisor, pools, transport, limits, scheduling, fan-out, environments, approvals) and the
pure-Python worker package `drishti_engine_python` (pyarrow required). Nothing in the module knows about BI: an engine is a Python class a pool loads. How to use
Python, and the administrator's part, is [NOTEBOOK_AND_PYTHON.md](../guides/rupaka/NOTEBOOK_AND_PYTHON.md); the operator's guide to the pools is
[OPERATIONS_GUIDE.md › Compute workers](../guides/OPERATIONS_GUIDE.md#15-compute-workers); every setting is in
[CONFIGURATION.md](../admin/CONFIGURATION.md#compute-workers-configcomputecomputeyaml).

The fixed decisions: Python runs in **out-of-process workers** with data passed as **Arrow**, **as the user**, from a **pinned
environment**; **no embedded CPython** in the server (no FFI binding to Python, no JEP or GraalPy); a native library is
never loaded by the server; libraries a connector needs are **approved by an administrator** before use.

### 29.1 One Python runtime

Every Python run in Drishti is the server's, on the compute pool **`python`**: python visuals and Python measures of reports, boards and
alerts, Transforms behind Python datasets, Python-driven tables and models (their sample run and their rows when read), the Notebook's
Python cells, the Transform editor's step-by-step run, the profile of a frame and an item's tests. The console runs none and imports no
compute library (a static test holds it: `drishti-console/tests/test_console_runs_no_compute.py`); the server never calls the console to
run Python, and no BI page loads Pyodide or WebAssembly (Calc, the user's own browser scratch pad, is the one exception and never
publishes). One way per job: one runtime, one sandbox, one set of pinned libraries.

```
 console page ──▶ console route (identity only) ──▶ server: PythonRuns (the one door)
                                                        │  PythonFrames: rows read AS THE PERSON (row rules, masks)
                                                        ▼
                                         drishti-compute: queue · fairness · limits · audit
                                                        │  JSON-lines control + Arrow IPC files in the scratch folder
                                                        ▼
                         pool python: worker (pandas, NumPy, pyarrow, SciPy imported once) ──fork──▶ child per request
                                                        │  strict sandbox: netns without interface, Landlock, audit hook
                                                        ▼
                                  answer: JSON (a number per group, a chart spec) or out/result.parquet (a Transform)
```

**The server's side.** `PythonRuns` (drishti-server, `bi/python`) is the one door: it refuses in words while code cannot run safely,
checks the item's packages against the pinned allow-list and the input size, caps the item's time and memory
(`drishti.rupaka.report.python-max-seconds`, `python-max-memory-mb`), submits to the pool **as the person** (their viewer, for fairness and
audit), maps the answer to `DRS-9070` to `9074` (the traceback for authors only) and writes one audit line per run (`python-run`: who,
what, the pool, the outcome, the time, the bytes). `PythonFrames` reads the rows a run needs **as the person running it** (a model query,
a dataset's fields, a Transform input, a visual's rows): row rules and masks apply before anything reaches Python. A Transform's result is
checked against its **output contract** (the columns and types the dataset or table declares; a Python-driven table's sample run also
checks its keys and never-empty columns). Dates reach Python as ISO text, so a text column the contract declares `date` or `timestamp` is
read as one on the pool before the check; a value that does not read leaves the column as text and the check refuses it.

**The engine.** The pool loads `drishti_engine_python.items:ItemsEngine` (`python/worker/src/drishti_engine_python/items.py` in drishti-platform-engines) with
kinds `run` (an item: manifest, source, parameters, input files, limits), `check` (the source parsed, its entry and imports checked;
nothing runs) and `about` (the interpreter's versions, for the pin check). A failure of the author's code is an **answer** (`ok: false`,
its kind and the author's own traceback), never a crash of the worker. The plan's Python nodes (`PyAggregate`, `PyColumn`) are placed on
the tier `python`.

### 29.2 Pools and workers

A **pool** is a set of worker processes of one type and environment, configured per site in `config/compute/compute.yaml`
(`compute.pools.<p>`: `type`, `engines`, `environment`, `isolation`, `workers.min/max`, `mode`, `memory`, `cpu-seconds`,
`recycle-after`, `batch-share`, `idle-stop`, `timeout`, `timeout-batch`). `compute.enabled` is off as shipped: no worker starts. The
worker count is configuration only, per pool and per node (`compute.nodes.<node>.pools.<p>.workers`); the code has no upper bound and
no part of it assumes one worker.

* **One request at a time per worker.** Concurrency comes from the number of workers; a worker never holds two users' data at once.
* **Linux: fork-server.** Each worker is a parent that imports the environment's heavy modules once and **forks one child per request**;
  the child runs it and exits, so isolation between requests is a fresh address space, and a child can be killed alone at a timeout or
  cancel while the worker stays. The pool `python` is always `mode: fork`.
* **Windows: warm workers.** No `fork`: workers start with `spawn`, are reset between requests (caches registered with `register_cache`
  cleared, temporary files removed) and recycled after `recycle-after` requests (50 by default in warm mode) or on any error.
* **Supervisor.** Starts, watches, limits, recycles and kills workers; a pool whose workers keep crashing is `DEGRADED` in Health.
* **Fair scheduling.** One queue per pool and class (`interactive`, then `event`, then `batch`); `batch` holds at most `batch-share` of
  the workers; within a class users take turns and none runs more than `compute.scheduling.max-inflight-per-user` at once; a full queue
  refuses at once (`DRS-9203`; `DRS-9074` for a Python run). Waiting counts against the request's budget.
* **Fan-out and scale-out.** A request may be split into chunks of `compute.fan-out.chunk-rows` rows of one named input (other inputs go
  whole with each chunk); each chunk is an ordinary request (`<parent>-c<i>`) with the parent's viewer, class and budget, sent to the target
  with the lowest *(outstanding + 1) / workers* among this node and every Drishti\*net member that serves the pool (signed, on behalf of
  the viewer, one hop). Answers are gathered in chunk order; an unreachable node's chunk runs here; any other failure fails the whole
  request. At most twice the total worker count of chunks is outstanding.
* **Java workers** (`type: java`, separate JVMs, one request at a time, recycled like Python workers) are designed for native
  libraries and are refused until built.

### 29.3 Data hand-off

| Channel | Carries | How |
|---|---|---|
| control | request, progress, result metadata, errors | JSON lines on the worker's standard input and output |
| data in | the inputs | Arrow IPC files in the request's scratch folder `<data dir>/compute/scratch/<request id>/in/` (memory-mapped by the worker); small inputs inline |
| data out | large results | Arrow IPC or Parquet files in `…/out/` (a Transform: `out/result.parquet`), read by the server, validated, then the folder is deleted |

Files rather than sockets: they work the same on Linux and Windows, need no port, and let the worker memory-map large inputs. The scratch
folder is created per request, readable only by the server's OS user, and deleted when the request ends (also after a crash, by the
supervisor's sweep at start). For the pool `python` the rows go over as Arrow IPC streams exactly as read (a BI frame holds dates and
decimals the SDK's own codec does not read); `ComputeRequest.files` and `ComputeResult.files` carry them, also between Drishti\*net
members. Results are untrusted: the server validates each against its schema and size limits (`compute.limits.max-result-bytes`) before
it is cached or shown.

**"As the user".** Workers never read data themselves. The server reads inputs as the requesting user and masks them; the request carries
the user's identity for audit (never credentials); results go only to that user's request id; limits count against the user's quota. A
worker does not switch operating-system user.

### 29.4 The strict sandbox

Approved engines run in the **standard sandbox**: an empty environment (only `PYTHONHASHSEED`, the engine's temporary folder variable and
thread limits; no tokens, no proxies), `RLIMIT_CPU`, `RLIMIT_AS` (Windows: the working set watched every 250 ms), `RLIMIT_FSIZE`, the wall
time enforced by killing the process group, writes only under the scratch folder, and an audit hook refusing sockets, `subprocess`,
`os.fork` and `os.exec*`. A request carries parameters, never code.

The pool `python` is the one exception: its engine runs **code people write**, so it runs only with `isolation: strict`:

| Part | How | Where it cannot be had |
|---|---|---|
| No network | the worker moves itself into a user and network namespace of its own at start, with no interface; Landlock also refuses TCP (ABI 4 and later) | the worker does not start and says why |
| Files | each request's fork child is held by **Landlock** to reading the Python installation, the module path, the system libraries and its scratch folder, and to writing that folder only, before the request's code runs (so C and C++ code is held too) | as above |
| Processes, loader | the engine's audit hook refuses `subprocess`, `os.system`, `exec*`, `spawn*`, `fork`, `ctypes`; `exec`, `eval`, `compile` are not given to the code | |
| Imports | an import guard allows only the manifest's packages (each on the pinned allow-list) and safe standard-library modules | |
| Time, memory, output | `RLIMIT_CPU` and `RLIMIT_AS` of the item's own (lowered from the pool's), the pool's wall-time budget; an answer at most 4 MB, the input at most 256 MB | |
| Pinned libraries | [29.5](#295-the-locked-environment-and-the-lock-file) | every run refused |
| Audit | one `python-run` line per run | |

**Where it cannot be safe, it does not run.** The strict sandbox needs Linux (fork mode, user namespaces, Landlock, kernel 5.13+). There
is no weaker fallback: elsewhere every run answers `DRS-9074` with the reason. Approved network sources are read by the server and handed
in as inputs; the code itself never reaches a network. Tests: the SDK's pytest suite (`compute/drishti-compute/src/test/python`, among them the
no-network, Landlock and refusal tests), `ComputePoolTest` (crash, loop, limits, isolation, cancel) and `PythonRunsTest` in the server.

### 29.5 The locked environment and the lock file

A pool's `environment` is either `system` (the site's interpreter, `drishti.python`, and the SDK) or a **locked environment**
`{ python, lock, index }`.

* **The lock file** pins every package of the environment, transitive ones included, to one version with the sha256 of each of its
  distribution files. It is written once by `tools/python_lock.py` from a `name==version` list (for the pool `python`:
  `config/compute/locks/python.in` → `python.lock`), reading the hashes from the package index's JSON API, reviewed and committed; it is
  never resolved again at install time.
* **The Python is the operator's.** The pool's workers run with `drishti.python` as it is: Drishti never installs a Python package, not
  at setup, not at start, not for the pool (no `pip --target`, no library folder it builds). The operator installs the libraries of
  `requirements.txt` and the lock into that Python with the two pip commands (`python3.13 -m pip install --no-index --find-links $DRISHTI_WHEELS -r requirements.txt`, then the same with
  `-r ../config/compute/locks/python.lock`, in `drishti-console`; `setup` checks and prints them). A library that is missing or at another version than the lock is a clear error that
  names it and the pip command, and the pool does not start its work.
* **The pin check for the pool `python`.** The allow-list `drishti.rupaka.report.python-packages` offers only what `python.lock` pins (a test
  holds the two together). With `environment: system`, the server asks the pool (`about`) for its interpreter's versions before any run and
  refuses every run, naming each package, while one differs from its pin.

### 29.6 Requirements and approval

A connector file may declare **`requires:`**: `python` (`version`, a `lock` beside the connector file, an `index`), `java` (Maven
coordinates with `sha256`, `classifier`, `source: shipped | bank-maven`, `native`) and `plugins` (connector plugins it depends on, checked,
not installed). Nothing in it is fetched, built or run until an **administrator approves** it in Admin → Compute, which shows the diff
against what is approved per package (name, version, hash, source, size, native code). A new package, version, hash, source or Java library
needs approval; removing one does not. The approver is any administrator or one holding `compute.approval.roles`, never the person who
changed the file (four eyes; `requested-by:` names them). Each decision is an audit entry, approvals are kept in the Drishti database so
every node sees them, and a revocation refuses new requests at once. A connector whose requirements are not all approved stays off (state
`NOT_APPROVED`, *waiting for approval of N requirements*). Java libraries are checked by sha256, scanned for native code (a jar with a
`.so`, `.dll` or `.dylib`, or `native: true`, may run only in a Java worker) and staged under `<data dir>/compute/jars/<sha256>/`.
A signed pack's wheels and jars still need approval; Python libraries are only checked against the lock, never installed by Drishti.

### 29.7 Windows

Python workers, locked environments (from `win_amd64` wheels, the lock listing both platforms) and the standard sandbox work on Windows
(warm workers, limits watched by the supervisor). There is no network namespace and no Landlock, so the pool `python` does not run there:
code people write is off with the reason. Native libraries are never placed on the Windows QA machine; their tests skip with the reason.
Every path is under the data folder (no `%TEMP%`).

## 30. The client renderer and Drishti Elements

How other web applications show Drishti screens without an iframe, and how the code that draws them is built. The how-to for host
developers (the elements, tokens, the sign-in window, the render API, theming, versions) is [INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md);
the screen contract both renderers draw is [VIEWMODEL.md](VIEWMODEL.md); the JavaScript component libraries are [ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.0.0/docs/DESIGN.md).
Decisions: [ADR-021](DECISIONS.md) (embedding, the token, served versions) and
[ADR-022](DECISIONS.md) (one renderer in the browser).

### 30.1 One page renderer, one embed renderer

- **The console's pages are drawn by the server**: Jinja and the view macros (30.3). That is the one page renderer.
- **Drishti Render** (`static/render/<version>/`, the version the Elements pin) draws a screen in the browser from the ViewModel JSON:
  every panel by Drishti Elements' painter (`drishti-views`, `paint()`), around it Drishti's host part (`m/`). It draws **embeds**
  (Elements 2.x, the embed API v2) and Explain's "Why it moved" only.
- **Elements 2.x** is `<drishti-view>`, `<drishti-panel>` and `<drishti-screen>` on Drishti Render; the embed API is v2 only (the 1.x elements, the HTML-over-the-wire embed API and the frozen renderer 1.2.0 are deleted).
- **Jinja stays** (owner, I7B_DUPLICATES DD-7): the console's own pages are server HTML, a documented exception to "one way to draw".

The rule that holds it together: **the server is the only judge of what a user may see** (roles, masks, row rules, per viewer, before
the JSON or HTML leaves); the browser code decides nothing about rights and cannot unmask. A parity suite (30.8) keeps the browser
renderer and the macros drawing the same thing.

```
 host backend ──POST /api/v1/embed/token (RFC 8693)──► drishti-server  (EmbedTokenService, TokenFilter, AccessRecorder embed:<app>)
      │ token to its own page                                ▲  bearer passed through
 host page ──module + sheet (immutable, SRI)──► drishti-console /embed/v{1,2}/**  (EmbedAuth, CORS per app, EmbedLimits)
   <drishti-view> ── GET /embed/v2/views/{kind}/{id} ─────────┤  ViewModel JSON
   one Connection per page ── GET /embed/v2/channel?s=vm:… ──┘  frames over ChannelSession, token renewed in place
```

### 30.2 The renderer on Drishti Elements' painter

The renderer draws no panel of its own: every panel, the title line, the strip, the freshness line and the keys are Drishti Elements'
painter (`drishti-views`: `paint(el, viewModel, options)` and its handle), which draws with drishti-chart, drishti-graph, drishti-data and
drishti-inputs and computes nothing (every figure is the producer's text). Drishti keeps only the host part, in the version's folder
(`static/render/<version>/m/`, about 1,000 lines): `drishti_render.js` (the entry: `render`, `patch`, `subscribe`, the `Handle`,
`<drishti-screen>`), `drishti_screen.js` (where the ViewModel comes from, the painter's options and events, the Back bar and in-place
navigation with its own stack, live frames handed to the painter, the stream), `drishti_net.js` (the view as the person, the stream over
drishti-events), `drishti_signin.js` and `drishti_embed.js` (the sign-in window, the token provider, one connection per page),
`drishti_elements.js` (`<drishti-view>`, `<drishti-panel>`), `drishti_about.js` (About this page from JSON), `drishti_assets.js` (the
sheet, the icon font, ECharts) and `drishti_dom.js`. `test_render_library.py` fails an engine call, an `EventSource`, `toFixed`,
`Intl.NumberFormat` or a table built by the host part.

The painter draws into the host's shadow root without its own (`shadow: false`); the sheet (`drishti-render.css`, generated by
`tools/render_sheet.py` from Elements' tokens with every theme and the painter's sheets) is adopted by that shadow root, so a host page
whose policy is `style-src 'self'` needs nothing more: the host hands the painter that sheet (`sheets`) and the painter links no stylesheet.
ECharts is loaded by the painter when a view first has a chart, through the host's `engine` (the `drishti-render` Trusted Types policy). The
public entry finds Elements, the console's static files and the sheet from its own address, so the same files work under
`/embed/v2/render/<version>/`. A GenUI stream's messages are not drawn.
`behaviours: 'console'` gives every table the painter's table tools (`tableTools`): a funnel on each column heading (values with counts,
search, Select all, a number condition) and Chart any table (the rows as shown, opened as a chart in a dialog inside the container).

### 30.3 The view macros shared with the console

The console's view parts are macros in `templates/_macros/view.html` (`vtitle`, `strip`, `vhead`, `panels(items, embed)`,
`provenance_banners(...)`) and `_macros/panels.html` (`panel(p, embed=false)`, one macro per kind). `terminal/view.html` calls the macros for
the console's own page; the embed carries the ViewModel, not HTML. Live frames on the console reuse the same macros (`_panel_html`), so live
and static views look identical.

The server formats every value a person reads; both renderers compute only bar widths, gauge levels, donut shares, heat buckets and
progress, with **half-up rounding on the decimal value** (the macros' `half_up` filter, `core/half_up.py`, and drishti-core's
`roundHalfUp`), so the two print the same characters.

### 30.4 Embedded views and sign-in

**The embed payload.** `GET /embed/v2/views/{kind}/{id}` answers the ViewModel itself (`"contract": "1.0"`,
`Drishti-Subscribe` naming its live key); `…/panels`, `…/about` (`{explain, index}`) and the live patches are JSON too. A control change
asks only for the panels that read it (`…/panels?panels=&ctl.…`).

**The embed token.** The host's backend exchanges its user for a token at the server (`EmbedTokenService`, RFC 8693): client
authentication by a hashed secret or `private_key_jwt` (RSA or ECDSA JWKS); the subject is an OIDC ID token or a host-signed assertion
(`exp` ≤ 60 s, `jti` remembered), never a bare username, so a stolen secret alone names nobody. The token is an ES256 JWT signed with
the server's own key (`EmbedKeys`, `GET /api/v1/embed/jwks`, rotated by `kid`), not the console's HS256 secret, so the console can verify
it but not mint it. Claims: `sub`, `azp` (the application), `aud`, `scope`, `origins`, `typ: drishti-embed+jwt`, five minutes by default.

**On every call.** The console's `EmbedAuth` (`core/embed_auth.py`) verifies signature, `typ`, `exp`, audience and the request's
`Origin` against the token's `origins` and the registered origins (one refetch of the key set for an unknown `kid`, throttled), then
passes the token on untouched. The server's `TokenFilter` verifies it again, checks the application and user are enabled and the kind or
`report:<id>` allowed, loads the user's current roles **minus `raw`** (embed calls always mask, because host scripts can read the open
shadow root), applies the scope's `METHOD path` allow-list (`drishti.embed.scopes`; nothing writes), and records the access as
`embed:<app>`. Rates are per application and per user in one-minute windows (`RateWindows`, `EmbedLimits`); the console's
`embed.max_streams` bounds upstream streams so embedding cannot starve the console's own users. Host applications live in the identity
database (`EmbedAppStore`, table `drishti_embed_app`), or in configuration (`drishti.embed.apps`, read-only); usage counters are
in-memory `LongAdder`s (`EmbedUsage`) and Micrometer meters.

**CORS.** Only the embed paths answer CORS, echoing a registered origin (`Vary: Origin`), never with credentials; the allow-list comes
from the server (`GET /api/v1/embed/apps/origins`, cached), so it has one source. Static library files are `Access-Control-Allow-Origin: *`.

**The sign-in window** (`auth: 'popup'`, for pages with no backend). The console's `GET /embed/v2/sign-in` runs single sign-on with its
OIDC client (PKCE; state, nonce and verifier sealed in a ten-minute cookie), the callback has the server verify the ID token twice (as a
sign-in, and for the window by the console's service identity, `POST /api/v1/embed/sign-in-window`), and the server mints the embed
token for the registered application whose origin opened the window. The token reaches the page by `postMessage` to the exact origin,
accepted only from the console's window with the page's random state; it lives in module memory only. Renewal uses a handle sealed by
the console (AES-GCM: refresh token, origin, user) at `POST /embed/v2/sign-in/refresh`; `/check` lets an unregistered page show a
disabled button with no window; `mode=redirect` returns a one-time code in the fragment, redeemed within two minutes.

### 30.5 The live channel

`core/channel.py` `ChannelSession` is the console's live channel as a class: subscriptions and their upstream responses, the queue, the
detached tasks, the watchdog and the SSE text, with no request or cookie in it. The identity, the `render(event, data)` that turns an
upstream event into what the caller wants, the subscription limit, the owner and the registry are constructor arguments. `/api/channel`
(the console's tabs) and `/embed/v{1,2}/channel` are thin routes over it; the owner of a channel is **the user plus the host
application**, so a token of another application for the same user cannot touch it. With several console workers the channel id names
the worker holding the stream and changes are relayed to it (`core/channel_relay.py`).

- **One connection per page.** `DrishtiElements` keeps one connection per `server`, the console's hub built with an injected transport
  (an `EventSource`-shaped class over `fetch` and `ReadableStream`, because `EventSource` cannot send `Authorization` and a token never
  goes in a URL); keys from all elements are deduplicated. v1 subscribes `view:` keys with HTML panel patches, v2 `vm:` keys with panels
  as JSON.
- **Tokens outlive nothing.** `StreamGuard` (`core/embed_stream.py`): at the token's `exp` the console sends `event: token`; the client,
  already renewing before expiry, posts a fresh token for the same `sub` and `azp` to `POST /embed/v{n}/channel/{cid}/token`; without
  one within `embed.token_grace_seconds` the stream ends `gone DRS-8001`. Every `embed.recheck_seconds` the console asks the server
  (`GET /api/v1/embed/check`) and ends streams of disabled users or applications.
- **Repaint only for a reason.** Ticks patch in place (strip cells, whole panels, chart data); a reconnect or a subscription's first
  `view` resyncs by fetching the view and applying only differences; only an attribute change, `refresh()`/`reload()`, a restore or a
  Retry repaints. Elements pause when hidden or off-screen for 10 s and give their keys back. The stream is never compressed.

### 30.6 The renderer's sheet and integrity record, and the element stylesheet

**The renderer's sheet and integrity record.** `tools/render_sheet.py` (library `core/render_dist.py`) generates
`static/render/<version>/drishti-render.css` from the console's own sheets in the order the view page loads them, with drishti-grid's
sheet, rewritten for a shadow root: `:root`, `html` and `body` become `:host`, width media queries become container queries on the host
(a screen answers to its container's width), plus the glyphs the macros and modules use and a short addendum (box sizing, `[hidden]`,
sort buttons, pager, back bar, 44 px targets). It is adopted as a constructable sheet, so a host with `style-src 'self'` needs nothing;
the icon font is registered with the `FontFace` API because `@font-face` inside a shadow root is not used. The same tool writes the
version's `integrity.json` (SHA-384 of every distributed file and of the renderer's modules).

**The renderer's stylesheet.** `tools/render_sheet.py` (library `core/element_sheet.py`, `core/render_dist.py`) writes `static/render/<version>/drishti-render.css` from Drishti Elements' tokens and the painter's sheets (`:root[data-theme=x]` becomes `:host([theme=x])`; of Bootstrap Icons only the glyphs the painter names). Its guard fails when the committed sheet or the integrity record differs from a fresh build.

### 30.7 The element package distribution

- **Immutable versions.** One folder per renderer version (`web/static/render/<version>/`) with its committed `integrity.json`. `test_render_library.py` and
  `test_render_phase2.py` fail when a byte of a released version changes without a new version: a version names the same bytes for
  ever.
- **Paths.** `/static/render/<v>/` on the console's origin; `/embed/v2/render/<v>/` for other origins (immutable, one year; a partial
  version `302`s to the exact one; an unserved one is `410 DRS-8006`); `/embed/v2/elements/<v>/drishti-elements.js` `302`s to the
  renderer that carries that Elements version; `/embed/v2/elements/<library>/…`, `/embed/v2/js/<name>.js` and `/embed/v2/vendor/…` are
  allow-listed files the library loads from beside itself, with `ETag` = the file's SRI value.
- **Lifecycle.** `embed.lifecycle` (one entry per API major) adds `Deprecation` (RFC 9745), `Sunset` (RFC 8594) and a `Link` to every
  answer from the announcement, and `410 DRS-8006` from the sunset day; a `Drishti-Embed-Api` header naming an unserved major is `410`.
- **Packages.** `@drishti/render` is the version folder laid out as an npm package (documented, not published); the Elements libraries are
  a separate project, Drishti Elements, vendored at a pinned version ([the Elements in Drishti part](THIN_CONSOLE_DESIGN.md#9-drishti-elements-in-drishti)).

### 30.8 The parity suite

`tests/test_render_parity_browser.py` (with `render_harness.py` and `render_cases.py`; Playwright and Chromium) draws each ViewModel two
ways: the console's macros on a page with its sheets and first-paint scripts, and the library into a blank page, both served from one
made-up origin with the console's CSP. It compares the accessible tree (`aria_snapshot`), the visible text, every cell, every link and
its target, every tone class, every chart's ECharts series and points (not pixels), and the page (no sideways scroll at 390 and 1280 px,
no CSP violation, no request off the console's origin, no script error). The cases: the captured views, the all-panels showcase in all
11 themes, seven edge-case ViewModels (every state, link, tone and odd shape), and every Sutra of every shipped pack bound on its sample
document by a real server: 476 pairs, no difference beyond the intentional ones (an unknown kind says so; outside URLs are events, not
new tabs; console-only affordances such as the download menu, Customize and the column resize handles are absent). The same method runs
against every renderer version before it ships, and a hostile ViewModel (markup and script in every text field) must draw as text only.

### 30.9 Security model

| Concern | Answer |
|---|---|
| Who the user is | the host's backend, by client authentication plus a verifiable subject token; or single sign-on in the sign-in window |
| Token theft | five-minute, audience- and origin-bound, read-only, always masked, never in a URL or storage; `jti` and `azp` in the access log |
| Markup from data | Drishti Render never parses markup: `createElement`, text nodes and an attribute allow-list (no `on*`, `style`, `src`, `srcdoc`, `formaction`); safe URLs only (`javascript:`, `data:`, `vbscript:`, `//host` dropped); no `eval`, `new Function`, `innerHTML` (a test reads the sources). Elements 1.x parses fragments inertly in a `<template>` and rebuilds them from the macros' allow-list |
| Trusted Types | one policy each, `drishti-render` (script URLs of the console only) and `drishti-elements` |
| Host page policy | constructable sheets, `FontFace`, no inline script or style, no frames; the console keeps `frame-ancestors 'self'` |
| Host scripts in the shadow root | accepted (open roots); the reason embed calls always mask and never write |
| A malicious host | sees only its own users' data within its registered kinds; every view logged as `embed:<app>`; disabling the application revokes at once |
| Supply chain | immutable versions with published SRI, vendored engines only, nothing from a CDN |
| User switch on one page | one connection per server and token subject; a token for another user closes it and every element reloads |

### 30.10 Drishti Elements

Drishti Elements is two things with one name: the **embedding elements** above, and the **component libraries** (drishti-core,
-inputs, -grid, -chart, -data, -insight, -renderer, -risk) that the console, the renderer and outside applications all draw with. The
libraries' design (their APIs, the grid and its pivot, the chart spec and maps, packaging and licensing, the
guards) is [ELEMENTS.md](https://github.com/drishti-platform/drishti-elements/blob/v5.0.0/docs/DESIGN.md); using them in another application is [INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md) chapters 13 and 14.
The renderer is library 7, so "no bespoke UI" holds for embeds too: a fix in a component reaches the console, the renderer and every host
at once.

## 31. Collaboration, write-back and approvals

Three features let people act on the data together without leaving Drishti's controls: **share with a note** and **discussion threads**
anchored to the data, **write-back** (change requests that correct, own or amend records) and the **one Approvals queue** for every
four-eyes item. The user's side is in [USER_GUIDE.md](../guides/USER_GUIDE.md) (share, inbox, discussion) and
[ADMIN_GUIDE.md › 28 Write-back and approvals](../guides/ADMIN_GUIDE.md#28-write-back-and-approvals-switch-on-and-run) (corrections and approvals); form design in [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md).

### 31.1 Why, and the rules that follow

People otherwise talk about a number elsewhere: a screenshot in chat shows what the *sender* may see, records no business date or version,
and leaves no trail. Collaboration keeps the conversation inside the controls: **what a person receives is computed for that person, when
they look, from what they may see now.** A share or comment stores the author's words and a *pin*, never a copy of the data. Non-goals: no
general chat (every message hangs off a share or a data anchor), no social graph (recipients are users and roles from the directory), no
rich text, no external identities; Drishti keeps a tamper-evident record and exports it, the firm's archive is where it is retained (no WORM
claim).

Write-back follows the product owner's model: a dedicated edit queue whose worker applies updates **sequentially within a queue and
concurrently across queues**, so at one moment only one edit applies to a given record. Its principles:

1. Nothing is editable unless a Sutra's form says so (`save:`), field by field; masks win.
2. Drishti never silently changes a source system: an edit is a change request whose destination is declared.
3. One change at a time per record, many records at once; no lost updates (a stale change is conflicted, never applied blindly).
4. Acknowledged means durable: a change is acknowledged only once its edit-log row is committed.
5. The UI, the CLI and the API make the same requests through the same handler; every change is audited and replayable.
6. Off by default at three levels (site switch, the form's `save:`, the connector's `writes:`); everything re-checked at apply time.
7. The connector is the one place that knows a source system, for reading and for writing.

### 31.2 Write-back: the parts and the flow

```
 Browser (form, cells, drawer)  POST /changes  Change API: validate (form rules), masks, roles, field-level version, approval policy
            ▲                                        │  awaiting approval → drishti_edit_request (four eyes, compare-and-set decisions)
            │ live tick (applied / refused)          ▼  approved / none needed: lane = murmur3(kind:id) mod P (P = 64)
            │                                 Lanes 0..P-1, one virtual-thread worker per owned lane, in seq order
            │                                        │ apply (one transaction, epoch-fenced)
            │                       ┌────────────────┼──────────────────────┐
            │                  drishti_overlay   owned rows          edit_log.command = pending (outbox)
            └──── edit.applied event, caches dropped, viewers re-read with their own masks ◀──┘
```

The change request carries `id` (a time-ordered ULID), `key` (`kind:id`), `kind`, `entity`, `businessDate`, `items` (`path`, `from`, `to`),
`basedOn`, `target`, `connector`, `reason`, `by`, `at` and `state`: `submitted → (awaiting approval) → queued → applying → applied |
refused | conflicted | rejected | withdrawn`. A form's Submit (`POST /changes {draft}`) turns its draft into one request per record and
keeps the draft id; the draft is closed with the change id when applied, and marked when refused or conflicted. `POST /changes/preview`
fills the review and confirm sheet (the difference, the destination, the approvers, the triggers' `affects:` scopes) without computing.
Code: `drishti-server` `com.ash.drishtiplatform.framework.server.edit` (`EditLog`, `Lanes`, `EditHandler`), the router's overlay layer in `drishti-engine`
(`DocumentLayer`), `form.save` in `drishti-rachana`, `tools/changecli.py`.

### 31.3 Lanes, the edit log and the transaction handler

The key is the **record**, not the Sutra: per Sutra, two people editing different records would wait, and two Sutras showing one record
would not serialise its edits. Records share a **fixed number of lanes** (a partitioned log) rather than a queue each, so cost is bounded
whatever the number of entities. The trade-off (unrelated keys in one lane wait) stays small: an apply is short (a source command is only
*recorded*, its send and confirmation happen off the lane), consecutive changes to one key apply as a batch, and lane depth is a metric
with a warning. Changing `P` moves keys, so it is done with the lanes drained.

`drishti_edit_lane` (one row per lane: `owner_node`, `epoch`, `lease_until` in epoch milliseconds on the database's clock, `next_seq`,
`applied_seq`) and `drishti_edit_log` (`lane`, `seq`, unique `change_id`, `epoch`, `state`, `change_key`, the record's fields, `body` as
JSON, `command` state and attempts, `signature`) live in the Drishti database (today the identity database's pool) in both schema files;
beside them `drishti_edit_request`, `drishti_overlay`, `drishti_owned`, `drishti_edit_version` and `drishti_edit_cursor`. A lane *is* its
rows, so it survives any restart; a new owner replays from `applied_seq`, and a row found `applying` is re-applied safely (overlay and
owned writes skip an applied change id; commands are idempotent).

The handler, per change in seq order: re-check the switch, edit power, kind, masks, the form's roles and read-only fields, restate and
override roles; compare each item's `from` with the field's current value (overlays included); run the form's rules against the record as
it is now (lookups re-read); then **in one transaction** check the lane's epoch, write the overlay or owned rows (or mark the command
`pending`), set the state and advance `applied_seq`; then bump the record's version and publish. A lane deeper than `max-lane-depth`
refuses with *busy*. No lock is held across I/O.

### 31.4 Concurrency: why a queue alone is not enough

A queue serialises writes, not decisions: two people at version 7 would each overwrite the other in turn. Every change therefore carries
what the person saw, and the check is **field-level by value**: unchanged fields apply, a moved field is *conflicted* with the three
values; *Apply mine anyway* needs the override role. Changes made at the source (a load, a ticket) move values too, so they are detected
the same way. A form over another kind's rows writes the overlay for the record and for the page row it was made on.

### 31.5 Ownership and fencing across a cluster

Gossip and the ring cannot guarantee one owner after a network split, so ownership is **taken in the store** and every write is **fenced**:

```sql
UPDATE drishti_edit_lane SET owner_node = :me, epoch = epoch + 1, lease_until = <now> + :lease
 WHERE lane = :lane AND (owner_node IS NULL OR lease_until < <now>);           -- take: 1 row mine, 0 someone else's
UPDATE drishti_edit_lane SET applied_seq = :seq
 WHERE lane = :lane AND owner_node = :me AND epoch = :myEpoch;                  -- every append/apply: 0 rows → roll back
```

The ring (rendezvous hashing over alive members) only suggests who tries; renewal runs every lease/3 and a failed renewal stops the lane at
once; a clean leave releases the lease. A zombie owner (split off, paused by GC) can never write: its epoch is stale. Any node accepts a
change and forwards it, signed and on behalf of the person, to the lane's owner (`POST /net/edits/append`); applied changes are broadcast so
caches drop (each node caches overlays per record, also dropped every 30 s). `edit.log: auto` picks: PostgreSQL Drishti database →
`postgres` (full failover); a node alone → `sqlite`; `edit.primary` set → the primary's SQLite, the others forward the whole write-back API
(`EditForwardFilter`) and follow its overlays, with no automatic failover because two sides of a split could both elect themselves;
otherwise edits are refused in the cluster. An S3 edit log (lease by ETag, fence entries) is designed, not built; `edit.log: s3` is refused.

### 31.6 Where a write lands: overlays, owned rows and the outbox

The lane owner's handler does every write. Overlays and owned rows share the transaction of the edit-log row and the epoch check, and
readers lay overlays over the source document at read time (one indexed lookup per entity, cached by generation, invalidated by the
applied tick); *How this view was built* names each. The lake is never written per edit (each edit would be a tiny file and commit, and the
daily rebuild rewrites the date anyway); a live plan folds approved overlays into the next lake build with `_drishti_overlay` columns.

Source targets use the **transactional outbox**: the apply transaction marks `command: pending`; a sender sends in seq order, one in flight
per record, carrying the change id; the confirmation (`reply` or `next-load`) marks it `applied` or `refused` (which withdraws the pending
overlay and fires triggers again); a new owner resends pending and unconfirmed commands with the same id. Three layers each say one thing:
the form says **what** (fields, rules, roles, target, command), the connector's `writes:` says **how** (templates with a required guard and
idempotency clause, validated at load, parameters always bound), the lane owner says **when** and in what order.
`SourcePlugin.writeKey/checkWrite/write` is implemented once per plugin; JDBC is built, guards for REST (`If-Match`, `Idempotency-Key`),
Kafka, Aerospike and MongoDB are designed. A connector's writes are switched on by an administrator (audited, the switch ledger).

### 31.7 The applied event, triggers and viewers

After the commit the owner publishes `edit.applied` (`changeId`, `lane`, `seq`, `kind`, `entity`, `businessDate`, `target`, `paths`, `by`,
`appliedAt`) to every reactive connector (`ReactiveHub.publish`, a `write-back` event; `edit.confirmed` / `edit.refused-at-source` for
source targets, chosen by the trigger's `when:`). It is durable because it *is* the edit log: a per-lane cursor (`drishti_edit_cursor`) is
replayed when a lane is gained. It carries paths, never values; a connector reads the record through the router, pinned to the change's
seq. Recomputes are stamped with lane watermarks (`L17:3412`), coalesced, never conflict (a late result older than a newer one is dropped),
and a failed recompute leaves the change applied and the result marked stale. Viewers of the record re-read it with their own masks; the
submitter sees the recompute status. A conflicted, refused or withdrawn change fires nothing. Live plans: the submitter's own incremental
impact and a second approver driven by a recompute threshold.

### 31.8 The one Approvals queue

Every four-eyes kind (Sutra proposals, corrections, BI items, pivot functions, report sign-offs, compute packages) keeps
its own records and rules; the queue (`/api/v1/approvals`, `tools/approvalscli.py`) reads each kind's items into one list with the same
shape (what changes, effect if approved, rules, questions, the actions the caller may take), names any source it could not read, pins items
due soon (`drishti.approvals`), and sends each decision back to its kind. Decisions are compare-and-set, the maker never decides their own,
and questions are a thread on the item whose notice to the maker carries no text. A correction awaiting approval is a row of
`drishti_edit_request` and enters a lane only when approved, so the version check runs against the data at apply time.

### 31.9 Collaboration: the pin

Every share and comment records a **pin**: `businessDate`, `live`, `knownAt` (the as-of instant, else the write time), `generation` (from
the page's provenance, accepted only if not above what the server holds, else `422 DRS-7011`), `source` and the Sutra. Opening a pin passes
`asOf` and `knownAt` as **request parameters**, never the recipient's sticky cookie, and the sign-in redirect keeps the full query. A
versioned store (Delta, Iceberg) returns the data as it was; a dated store without versions answers `DRS-1007` and the console retries
without `knownAt` (*the latest for the date*); an undated or live source returns today's data and links to *What changed*. Generation is
evidence, never an address.

### 31.10 Collaboration data model and API

Records live in the content store by default (`drishti.collab.store: content`, which every cluster node reaches), or in the identity
database (`jpa`, one node) or files (`file`, one server; refused with a PostgreSQL identity database); every store passes one contract. Ids are
prefixed ULIDs (`sh_`, `th_`, `cm_`): time-ordered, unguessable, no sequence needed. Tables: `drishti_share` (sender, kind, entity, panel,
advisory `gate_kind`, pin, body, masked spans, channels, view state, thread id), `drishti_share_recipient` (addressed vs expanded, state
`notified | no-access | no-pack | disabled | over-limit`, `opened_at`), `drishti_thread` (anchor `entity | panel | field | share`, state
`open | resolved | locked`), `drishti_comment` (current state) and the insert-only `drishti_comment_revision` (SHA-256 chain per thread),
`drishti_mention`, `drishti_follow`, `drishti_inbox` (pointers, not content), `drishti_outbox`, `drishti_collab_hold`,
`drishti_collab_seal`. The API (`/directory`, `/shares`, `/threads`,
`/comments`, `/me/inbox`, `/admin/collab/*`, problem codes `DRS-7001`-`7016`) is in [API_REFERENCE.md](../guides/API_REFERENCE.md); a
share id the caller may not read is `404 DRS-7001` whether it exists or not, so ids are no oracle. Personal API tokens only read.

### 31.11 Share and discussion, end to end

1. The people picker (`drishti_people.js`, `DirectoryService`) offers users who share a pack with the caller, from two letters, rate
   limited; a role shows its size, never its members.
2. `ShareService.share` requires the `collaborate` power, the pack's sharing switch and the sender's own right to open the kind; it
   resolves recipients (roles expand, `admin` and `service` never) and checks each **at delivery** with `Entitlements.mayReach` (the role
   opens the kind and its pack is assigned, so a pack switched off still delivers and the page offers *Switch on*), through `Principals`
   (any user's principal, cached a minute).
3. The note is scanned against the stored document at the pin: `Entitlements.maskedValues` lists masked values and `NoteText.spans`
   records where they occur; readers without `raw` see `•••` there. `{$.path}` quotes are stored as paths and rendered per reader.
4. One transaction (`CollabTx`) writes the share (with its own hash), recipients, inbox rows, outbox rows and the access-log `share` row
   (`AccessLog.recordNow`, never the droppable queue). After commit, `InboxHub` pushes a `notice` event on the existing
   `/alerts/stream` (no new connection).
5. `/share/{id}` resolves as the reader: no access gives a clean page with no entity facts; otherwise a `303` to the view with the pin as
   parameters and `X-Drishti-Share`, so the access log writes `view` with `share:sh_…` and `opened_at` is set.
6. Comments follow the same path (`ThreadService`, `Audience` for mentions with the same reach rule; skipped people get nothing).
   `CommentRenderer` returns structured parts set with `textContent`; quotes are evaluated at the comment's pin as the reader
   (`PinnedDocs`, cached a minute).

### 31.12 Security and privacy

| Threat | Defence |
|---|---|
| a recipient without rights, or rights removed later | delivery checks `mayReach`; every read (inbox, share, thread, email at send time) renders for current rights; no-access page shows nothing of the entity |
| a masked value typed into text | write-time spans, normalised (case, spacing, zero-width, NFKC, look-alikes); `•••` for readers without `raw`; an author without `raw` gets no warning (no oracle), one with `raw` is warned or refused (`on-masked-copy`); each detection is audited |
| values known from elsewhere | not detectable; `deny-patterns` refuse formats (an MRN) |
| a panel or field anchor on something denied | the thread records the gate kind; readers must open it too; markers never carry text |
| cross-pack leakage through `@mention` or the directory | mentions reach only people who `mayReach`; the directory is scoped to shared packs and rate limited; `reach` shown only under `undeliverable: tell` |
| email and chat | rendered per recipient (quotes filled, masks `•••`), `link-only` per pack; links to the console only; no tracking; addresses only from the directory; bridges render as the `render-as` role and never fill quotes; URLs and secrets from environment variables, an allow-list, no redirects |
| injection | plain text only, structured parts, `textContent`; email templates are fixed files with one-pass `${name}` substitution over a closed map; subjects stripped of CR/LF |
| abuse | per-user rate limits, recipient caps, per-recipient hourly mail cap; the console's CSRF guard |

Tamper evidence (the revision chain, seals over live rows, thread heads, holds and the audit trail) is evidence, not prevention; exports
whose manifests the firm archives make a rewrite detectable. Write-back's edit-log rows carry a SHA-256 digest over their place and body.

### 31.13 Notifications pipeline

The domain row and its deliveries commit together (a transactional outbox), so a crash never loses a notice or sends one for a rolled-back
share. `Notifier` beans (`InAppNotifier`, `EmailNotifier`, `BridgeNotifier`) receive the audience, so a new channel adds a bean and touches
no service. `OutboxDispatcher` (a virtual thread per server, `outbox.enabled`) claims due rows under a lease, renders **at send time** for
the recipient's current rights (or cancels), sends, and retries with doubling backoff to a dead letter (permanent failures at once). A
`Message-ID` of `<seq.ref@host>` collapses the one possible duplicate. Notices to one person within `email.coalesce-window` become one
digest. Across servers, `InboxHub` polls the inbox table above its high-water mark only while it has open streams. Preferences
(`notify.email.share|mention|reply`) live in user settings; addressed shares and mentions cannot be muted in the app.

### 31.14 Retention, legal hold, export and the snapshot picture

Retention per kind, per pack, then global (`retention.keep-days`, default keep forever); a daily `CollabPurge` removes whole threads (never
the middle of a chain) and old shares, audited with the final hash, and skips anything held. Retract and hide change what readers see, never
the record. A legal hold (`compliance` power) has a scope (`entity`, `kind`, `user`, `thread`, `all`), a date range and a reason; it blocks
purge and permanent removal (`423 DRS-7010`). An export is a job (ask, poll, download once, streamed through the console): `shares.jsonl`,
`threads.jsonl` (unscrubbed, every revision), `chains.jsonl`, `holds.jsonl`, `inbox.jsonl`, `outbox.jsonl`, `README.txt` and a
`manifest.json` with each file's SHA-256; `verify` recomputes chains. A share's optional picture is drawn on the server by Java2D
(`SnapshotLayout`, `SnapshotPainter`; no browser) for the **most restrictive recipient**, with a tiled watermark; it is not stored but
redrawn from the pin and cached by view, generation and rights profile, and every picture is an access-log `export` row.

### 31.15 Console design and performance budget

Routes `collab_routes.py`, `thread_routes.py`, `collab_admin_routes.py`; clients `core/collab.py`, `core/threads.py`; one side drawer with
About and Discussion tabs (`drishti_about.js` hosts, `drishti_discussion*.js` draw from JSON); `drishti_share.js`, `drishti_people.js` (one
ARIA combobox), `drishti_inbox.js`, `drishti_alerts.js`; `drishti_collab.css` with theme tokens only. Keys `Alt+S`, `Alt+N`, `Alt+I`; on a
phone the dialog and drawer are sheets. Times use one formatter (`local_when`). Budget: the view page does no new work; thread counts p95
≤ 10 ms (fetched after paint, cached 30 s); a 50-comment thread ≤ 40 ms; a 25-recipient share ≤ 80 ms in one transaction; a notice reaches
the bell within 1 s on one server and `inbox.poll` + 1 s across servers; the collaboration scripts ≤ 40 KB. Rendered comments cache well
because masks are binary (two mask classes per entity).

### 31.16 Key decisions and constraints

- Collaboration records are durable per-user state with a transactional outbox and links instead of data
  ([ADR-020](DECISIONS.md)); notes grew into threads; roles are the groups; error codes
  use the first digit 7.
- Comments: a 15-minute edit window keeping every revision, then retract only; administrators hide with a reason; nothing erased before
  retention.
- Write-back: one Drishti database for the edit log, overlays and owned data; a durable shared log with ownership by conditional update and
  epoch fencing; the handler does every write; the lake is never written per edit; source writes through the outbox, JDBC first, no
  shipped connector writes; what is editable is declared by a form's `save:`; a new record cannot be an overlay; a person not in the
  directory is re-checked at apply with the roles they submitted with.
- Live plans: folding overlays into the next lake build; archiving edit-log entries past the hot window to signed files; the S3 edit log;
  REST and Kafka writes.

## 32. Clusters inside: membership, placement and routing

How Drishti\*net and the shard machinery work inside: the member table and gossip, the capability digest, routing, the copying of
identity and user state, the shard map, rendezvous placement, handover and the scatter-gather of partials, and the resource bounds of
one server. Running a cluster (files, Admin → Cluster, roles, sizing, AWS, tuning) is the operators' [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md).
Section 13a is the short form.

### 32.1 Membership by gossip (SWIM over HTTP)

`drishti-net` (no Spring, no engine; an ArchUnit rule keeps it so) holds `MemberTable`, `Gossiper`, `PeersFile`, `NodeIdentity`,
`NetFolder` and `NetSchema` (the `config/net/` folder with line numbers, history and `If-Match`), `ClusterKey`, `OnBehalfOf` and `PeerHttp`.
In the server, `NetService` runs the node, `NetCallFilter` checks the cluster key before the token filter, `NetController` and
`NetAdminController` serve the membership and management endpoints.

**The member entry** (`Member`): `nodeId` (generated once, kept in `<data dir>/net/node-id`), `url` (a real address; loopback, wildcard,
link-local and container-bridge addresses in any spelling are refused at the intake by `MemberTable.merge` and `HostAddress.callableUrl`),
`gossipPort`, `incarnation` (raised only by the member itself), `heartbeat` (raised every round), `state` (`alive`, `suspect`, `dead`,
`left`), `digestHash`, `switchesHash`, `version`, `protocol` (`Member.PROTOCOL` = 1; another protocol is listed, never routed), `tags`,
`since` and `drained`. Beside each entry a member keeps local times only (`beatAt`, `heardAt`, a smoothed latency, `stateAt`,
`MemberTable.Known`), so clock skew never makes a member suspect.

**A round** (`Gossiper.round`, every `interval`, on the platform thread `drishti-net-gossip`):

1. raise its own heartbeat;
2. push-pull with `fanout` random members that are alive or suspect (a suspect one hears of its suspicion and can refute), in parallel
   on the eight platform threads `drishti-net-gossip-io-*`, each cut at `max(200 ms, 2 × interval)`: `POST /api/v1/net/gossip` with the
   whole table; the answer is the peer's whole table; both merge;
3. reaching no one: try the join list (seeds, then `peers.json`, alive first), three at a time; and every 30th round exchange with one seed
   or saved member outside the reachable table, which heals a split;
4. detect: an alive member whose heartbeat has not risen here for `suspect-after` is pinged directly on its gossip port, then through
   `indirect-probes` others (`GET /api/v1/net/ping?target=`); still silent, `suspect`, keeping its incarnation;
5. suspect for `dead-after`: `dead`; dead or left entries are forgotten after `forget-after`;
6. tell the listeners (save `peers.json` on a join or leave, pull new digests); save `peers.json` every `persist-every` anyway.

**The merge rule** (`Member.supersededBy`): the higher incarnation wins; at equal incarnation the worse state (`left` > `dead` > `suspect`
> `alive`); at equal incarnation and state the higher heartbeat (it carries the newest url, tags, digest hash and drain flag). A member's
own entry is changed only by itself: news of itself worse than `alive`, or at a higher incarnation, makes it raise its incarnation and stay
`alive`. **Leaving** (`Gossiper.leave(3)`): `left` with a raised heartbeat, pushed to every reachable member three times. **Rejoining**
raises the incarnation. **Joining** happens on Spring's `ApplicationReadyEvent`; the node is *joining* (`DigestService.joining()`) until it
has the digest of every alive peer, at most `join-grace`.

**Two lanes.** `PeerHttp` has a **control lane** (gossip, probes, digest pulls: HTTP/1.1, its own connections, two platform threads, a
connect timeout of half the gossip timeout, to the member's gossip port) and a **data lane** (views, documents, history, searches, state,
the live relay: HTTP/2 when routing.yaml's `peer-protocol` is `http2`). The receiver's **gossip port** (`GossipConnector`) is a second
Tomcat connector with its own acceptor, 4,096 connections and eight platform threads, serving only gossip, ping and digest; on both ports
those three are answered by the first filter (`GossipPath`), from memory, after the cluster key check. A per-path executor is not possible
in Tomcat (an executor belongs to a connector) and a priority filter alone still needs a request thread, which is what a busy server lacks
(`NetGossipBusyTest`: with `gossip-port: off` every node suspected both peers under load; with the port, none). HTTP/2 is primed per peer by
one signed ping made alone (the first call, and the first after 30 s of quiet), so the upgrade happens once; streams per connection are
raised to 1,000 (`NetConfiguration.peerHttp2Limits`); a peer without HTTP/2 answers in HTTP/1.1 on the same call.

**Signatures.** `METHOD\npath?query\ntime\nnode\nsha256(body)`, HMAC-SHA256 with the cluster key, the node in `X-Drishti-Net-Node`, a 60 s
window (`ClusterKey.WINDOW_MS`). The on-behalf-of token names the user, roles, embed app, the forwarding node, the request id and its
audience node (`aud`), valid 30 s. Mutual TLS is the transport on top, never in place of the HMAC (which binds the call to its body, path,
time and node).

### 32.2 Message sizes and convergence

A member entry is about 350 to 450 bytes of JSON. Each round a member sends and receives `fanout` whole tables (estimates):

| Members | Table | Bytes a member a second | Rounds for news to reach all |
|---|---|---|---|
| 8 | ~3.5 KB | ~21 KB | 2 |
| 20 | ~9 KB | ~54 KB | 2–3 |
| 50 | ~22 KB | ~130 KB | 3–4 |
| 100 | ~45 KB | ~270 KB | 4–5 |

With push-pull the informed share grows about fourfold a round: log₄ N rounds plus one or two. A heartbeat seen second-hand is up to that
many rounds old, so at 100 members a healthy member's heartbeat can look 4 to 5 s old, just under `suspect-after`: probes answer, but
their traffic rises, which is why larger clusters raise `suspect-after`.

### 32.3 Failure detection and its timing

With the defaults (1 s, 5 s, 30 s), a member that crashes at t = 0: at 5–6 s peers find its heartbeat stale, the direct ping fails
(refused at once, or cut at 2 s on a black hole), two indirect pings fail; at 5–8 s it is `suspect` everywhere within 1–3 rounds, and
`ShardPeers.peers` and `Member.routable` leave it out; at 35–38 s `dead`; at 24 h forgotten. A member that was only slow answers a probe
or refutes with a higher incarnation, and nothing moved unless it stayed out longer than `stable-seconds`.

### 32.4 The capability digest

`Digest` and `CapabilityTable` live in `drishti-net`; the server's `DigestService` rebuilds this node's digest every round from cheap reads,
announces a new hash at once (a round out of turn), compares peers' hashes every 250 ms, pulls a changed digest (`GET /api/v1/net/digest`)
and swaps the capability table whole. The digest holds `nodeId`, `url`, `version`, `protocol`; `packs` (name, code, version, content hash,
`peerOnly`); `kinds` with their sources (connector, type, table identity, `earliestDate`, `latestDate`, `dataVersion`, columnar, dated,
live); `load` (the average latency of the last full minute, from `RequestActivity`); `calendar`; masked fields, nodes per role and BI
report ids; and `services` (name to compact text: `engines`, and a module engine's own shard service). The hash leaves out the load and the build
time, so it moves only when what the node serves moves; a held digest is refreshed once a minute for the load.

**Table identity** is `SourcePlugin.tableIdentity(kind)`: the Delta connector gives `delta:<id>` from the first commit, else its location (a
local path qualified by the machine's name); the `file` connector its folder and a SHA-256 of the kind's files (`file:<folder>#<hex>`); any
other source nothing, and is a shard of its own node. `SourcePlugin.holdsNone(kind)` leaves out a source that surely holds nothing of the
kind. Two nodes naming the same identity are replicas for the kind; different identities are shards.

**Switches** (commands and packs on or off) carry a hybrid-logical-clock stamp; their hash rides the member entry (`switchesHash`), and a
node whose hash differs pulls the peer's switches and keeps the newer of each.

### 32.5 Routing a request

`NetRouting` answers three questions from the capability table cut to the caller's roles and to the member table's newest word: answer
here (the pack is on, the newest version among reachable nodes, not peer-only here, a local source holds the entity); **view forwarding**
(`ViewForwardFilter`, after the token filter: the whole request, with `X-Drishti-Net-Hop: 1` and an on-behalf-of token, the answer
streamed back unchanged); **data forwarding** (`PeerSources`, the source router's `Fallback`: after the local sources, `PeerSource` fetches
`GET /api/v1/net/fetch/{kind}/{id}` and this node renders and masks again). A `PeerSource` is not in the source registry, so nothing that
lists sources (BI, caches, Health) sees a peer. A forwarded read answered `404` goes to the next renderer (at most three), renderers whose
sources hold data first. Peers are chosen: alive → holds the date → freshest data version → lowest latency → a stable hash of the entity id.
A digest of a member that left or died is kept (never routed to) until it is forgotten, so an answer can name the holder that is down; a down
node counts only for the dates between its sources' `earliestDate` and `latestDate` (`Fallback.downHolders`).

- **History** goes to peers in one call for every date this node lacks (`GET /api/v1/net/history/{kind}/~`), merged by date, the higher
  generation winning an overlap; never cached when failed, partial or empty.
- **Scatter-gather** (`SearchScatter`): the targets are `CapabilityTable.scatterTargets` (shards, never a replica of a node already asked;
  the fewest nodes that cover every table, fastest first), asked in parallel through `GET /api/v1/net/search` within `scatter-budget`;
  rows merged by kind and id (this node's first), re-sorted, cut; `matched` and `scanned` deduplicated through each share's `matchedIds`
  (up to 20,000, removed from the client's answer); a down holder named in `failed`.
- **Grouped pages** (`GroupGather`, `GET /api/v1/net/group/{kind}/{id}`, `DerivedSourcePlugin.share`): exact (members united by id) when
  every node lists all its members up to `max-members`, otherwise combined from each node's totals; partial pages carry `partial` and
  `missing`.
- **Live relay** (`PeerSource.subscribe`, `GET /api/v1/net/subscribe/{kind}/{id}`): the topic hub is partitioned by the subscriber's roles
  while the cluster runs (an upstream is masked at the peer for the user it was opened for); a broken relay reopens with a fresh token.
- **BI reports** route by `NetRouting.report` to a node whose digest lists the report and holds its datasets' kinds; **BI runs** go to the
  model's owner by rendezvous (`RunCluster`), their actions to the run's node (`RunForwardFilter`), adoption after a lapsed lease by one
  conditional update in the shared database.
- **Selections** of a Sutra Next screen are tokens kept on the node that issued them (`tok_<node>~…`); `SelectionForwardFilter` forwards a
  request that reaches another node to the issuing one.
- **Masks across nodes**: a cache of what a peer sent masked is keyed by the caller's security signature (`Principal.securitySignature()`:
  sorted roles and embedding app), through `SourceRouter.partition()`.
- **The node that answered**: `NetServedBy` adds the *Node* line for administrators; `NetCaller.Served` records what a request asked of
  other nodes.

### 32.6 Identity and user state across nodes

`StateSync` (signed `POST /api/v1/net/state`, batches of 200 every quarter second, up to 10,000 waiting per peer) copies the namespaces
`settings`, `layouts`, `pivots` and `workspaces` (`ReplicatedPreferences`), console sessions (the SHA-256 of the id) and, through
`IdentitySync` (a `StateSync.Part`), `identity-users` (with the password hash), `identity-roles` (`RoleStore.adopt`) and `identity-tokens`
(the secret's SHA-256). A change is queued for every member not gone (alive or suspect, drained included) and sent once it is alive; a member
that joins gets a catch-up applied only where absent; a member that goes dead drops its queue and gets the catch-up when back. Applied
changes are written under a thread-local flag so listeners do not echo them. The newest write wins (each node's wall clock, within the key's
60 s); one user name made apart on two nodes is settled by the older creation (`UserStore.putIfEmpty` seeds only into an empty store);
deletions are tombstones (`<data dir>/net/identity-deleted.json`, 90 days). The last-enabled-administrator rule is checked where a change
is made and again where it is applied, under a lock, one change at a time: the disabled administrator with the newest `updatedAt` (then the
name) is enabled again, so every node picks the same; audited `last-admin-kept`, listed in `NetHealth.summary().warnings`. Alerts, monitors
and scheduled reports are not copied: they act.

### 32.7 The shard map

`ShardMap` (`compute/drishti-compute/.../shard/`) is the measure-agnostic cut of a business date for any measure a module shards across Drishti\*net: per business date,
the rows counted per value of the shard key (read as columns, without the heavy data), walked in key order; a shard closes when the next key would take it over
`target-shard-mb` (2048 by default; a row's size is the measure's own bytes per row). A key value is never split; the ranges cover the whole key
space, so every row has exactly one shard. The map is a pure function of the counts, so every member computes the same map; its digest names
the cut, not the data, so an intraday batch that moves no cut keeps the map. A measure plugs in through `ShardedMeasure` (`drishti-kernel-api`: its name, key
order, bytes per row, partial type and how two partials combine); the module that brings the measure documents it.

### 32.8 Rendezvous placement

`ShardOwners.owners`:

```
weight(node, key) = first 60 bits of SHA-256( node + "|" + key )      key = the shard's key range
ranked            = candidates sorted by weight descending, ties by node id
owners            = the pinned member first (if a candidate), then repeatedly the heaviest candidate not chosen whose zone is unused,
                    else the heaviest candidate not chosen, until `replicas` owners
```

**The candidates** (`ShardMembership`, `ShardPeers.Peer.eligible`): this server and every member that is alive, speaks the protocol, is not
drained, has sharding on, owns shards (not `coordinator-only`) and is not draining. The view moves only once it has been the same for
`stable-seconds`; a draining member leaves at once; it is looked at again at most every 250 ms.

**Why rendezvous and not a ring.** A consistent-hashing ring needs hundreds of virtual nodes per member to balance and a shared ring state;
rendezvous needs neither: each shard ranks the members independently (even in expectation, no tuning), gives the top-k replica set
directly, moves only what a joiner wins or a leaver held, makes the zone rule "the next heaviest in an unused zone", and is a pure function
with nothing to agree on. Its cost, O(members) hashes a shard, is microseconds. **Rebalancing:** with N members and R × S owner slots, a
joiner wins each slot with probability 1/(N + 1); a leaver's slots go each to the next heaviest member (`ShardOwnersTest`: a fourth member
takes 20 to 30% of first owners and replica slots over 2,000 shards). The same rendezvous choice places a BI model's runs (`RunCluster`).

### 32.9 Handover, readiness and the gather of partials

**Handover** (`ShardHandover.decide`, every `rebalance-seconds`): a new owner builds its shard from the lake (its key range only,
the files skipped by statistics), announces it ready in its digest service; the old owner keeps
serving and releases (unmaps, deletes) only `grace-seconds` after every owner announced it ready. So a shard in use always has a ready
holder. A date put together again is swapped in whole only when complete.

**Readiness in the digest** (`ShardPeers.State`): sharding on, owner, draining, per date the maps held and per shard the first 16 characters
of the data digest it serves, and the dates open. A change rebuilds the digest at once (`ShardPeers.announce`): readiness needs no protocol of its own.

**The gather** (`ShardGather`, `drishti-kernel-api`): each shard's part of a scope goes to one member, in this order: owners ready at the date's data version
(first owner first), any other member ready at it (an old owner mid-handover), owners not yet ready (they build). The partial is signed, one hop, on behalf of
the caller; the answer is labelled with shard, map digest, data digest and row
count and refused when any differs. Exactly one answer per shard, added in shard order; a shard nobody answers fails the scope (`503
DRS-5215`); a member at another data version answers `409 DRS-5216` and the next is asked. Never a partial answer. The machinery
(`com.ash.drishtiplatform.framework.compute.shard`, `com.ash.drishtiplatform.framework.server.shard`) is measure-agnostic.

### 32.10 Why no consensus protocol

Ownership is a pure function of shared inputs (the shard map from the same lake, the membership gossip converges on). Two members that
briefly disagree cannot produce a wrong number: a partial is served only by a member that holds the shard at the data version asked, so
disagreement costs a refused call. A Raft or ZooKeeper quorum would add a service and a leader for no gain in read correctness. It would help
singleton writers under a partition (one official capture, one PV-stream reader); Drishti uses its database for that, by lease, as BI runs
do. A second site is a separate cluster, never one cluster over a WAN.

### 32.11 Bounded resources inside one server

- **One cache budget** (`MemoryBudget`, `drishti.memory.cache-share` 0.5 of `-Xmx`): weighted pools (`connector.idmaps` 20,
  `connector.columns` 20, `connector.documents` 6, `connector.parts` 4, `engine.answers` 20, `engine.layouts` 10, `small` 20), each a set
  of Caffeine caches weighed in bytes. At `squeeze-at` (0.85 of the old generation after a collection) the connectors' and small pools are
  halved for a minute. `CachesWeighedInBytesTest` fails the build on a count-only cache not listed in `count-only-caches.txt`.
- **One disk budget** (`DiskBudget`): folders register name, path, cap, size and how to free their least recently used items; a writer
  calls `reserve(folder, bytes, what)` before a build, which trims, checks the
  guard and refuses with `503 DRS-5218` before anything is written; every folder is checked each `drishti.disk.check-interval`.
- **Mapped id maps** (`MappedIdFile`, `IdMapFolder` in `drishti-api`; `FileMaps` for unmapping): one mapping a file, reads inside a guard,
  `close` unmaps once no reader is inside; release by idleness, the folder's cap, an optional TTL, never a map being read or of a date open
  in an engine (`DatesInUse`).
- **Load pools** (`LoadPools`): a module engine's date loads and shard builds each on bounded `ForkJoinPool`s that compensate a nested join; never the common pool.
- **A fixed reduction order** (`ParallelSums.sum`): a set under 1,024 rows in row order, a larger one in blocks aligned to the absolute
  ordinal (about 64 blocks, a power of two), each from zero, partials added in block order: any scope's bits depend on the set only, never on
  the thread count.
- **Busy protection** (`AdmissionGate`, `com.ash.drishtiplatform.framework.server.admission`) gates new sign-ins, date loads, exports, BI runs and bulk
  loads on the heap after collection, loads in flight, open dates' heap, requests in flight and free disk; reads of open dates are never
  gated.

### 32.12 Super scale (design, not built)

The target: 500 GB of JSON a day (about 50 million documents) kept seven years (about 88 billion rows, 115 TB of Parquet) in one Delta lake
in S3, read by many servers and consoles as one Drishti, each server's heap 8 GB. What breaks today at that volume: per-day id maps and
column sets on the heap (3 GB and 11.5 GB a day), grouped pages computed by every server, one table per source holding every year (350,000
files in one log), one loader per source (about 3 hours for 500 GB), servers on one lake as replicas that each cache everything. The design:

- **Products computed when loading, not when asked:** link indexes, group totals, rollups and id lists written with the data by the slice
  that has the rows sorted in hand.
- **Find by ranges, not maps:** files of a day hold sorted, disjoint id ranges; the log's per-file min and max id (and Parquet Bloom
  filters on `id`) give a range map, nothing per entity on the heap.
- **Tables by year** (`root: …/{year}`), closed when the year ends.
- **A loader fleet:** a planner cuts the day into slices; loader tasks parse, promote, sort, write and compute products; safe concurrent
  commits (conditional PUT); a publisher and a day register, so a day appears whole or not at all.
- **Each server owns a share:** (table, day, group) slices placed on the Drishti\*net ring; a request is forwarded to the slice's owner
  (one hop), searches and aggregates split over owners, so the cluster's memory adds up instead of repeating; anyone can still read
  anything from S3.
- **Warm tier:** memory-mapped column files of owned days; type-ahead from the day's id-list product.
- **Questions over all of history** go to an external engine (Athena, Trino, Spark) on the same tables.

Steps S1 (range maps, Bloom filters), S2 (tables by year), S3 (the loader fleet), S4 (products), S5 and S6 (slice ownership, split
queries), S7 (the warm tier) and S8 (a benchmark at scale in AWS) are not scheduled.


---

*Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
Proprietary and confidential. Unauthorised copying, use or distribution is prohibited.*

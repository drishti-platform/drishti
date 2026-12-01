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

# Engines in Drishti

Drishti hosts engines. An engine is a JAR built without Drishti, against drishti-engine's `engine-api` (JDK only), and proven by its own
kit ([drishti-engine](https://github.com/drishti-platform/drishti-engine), `spec/1/SPEC.md`). Deploying one is copying its JAR into the
server's engine lib folder and writing its engine file. Nothing is compiled into Drishti for it. The design is
`docs/plans/ENGINE_INTEGRATION_DESIGN.md` (on the i7b products branch until it merges) (sections 0, 4, 5, 9 and 11; decisions EN-1 to EN-55).

## 1. The parts

| Part | Where | Does |
|---|---|---|
| Engine lib folder | `<home>/lib/engines` (`drishti.engine-lib.path`) | one self-contained JAR per product, read once at start, kept on an upgrade |
| `engine-host` (drishti-engine) | in the server jar, shared | a class loader per JAR (platform packages from the server, everything else from the JAR only), discovery by `ServiceLoader`, the version and licence checks with their sentences, the strict engine-file reader, the lifecycle (`EngineInstance`), sessions, admission, budgets, `HealthBoard` |
| `drishti-engine-host` (kernel module, `com.ash.drishti.enginehost`) | plain Java behind ports | binding by contract, inputs over the read API, the output gate, live and stored outputs, triggers, the licence file |
| `server.enginehost` | the server | the ports wired to the router, the access rules, the EL compiler, the packs and the audit log; the REST API; the `engineHost` health entry; the metrics; each engine attached to the engine switches |

The server provides `engine-api`, `engine-host`, drishti-tools, Drishti Lake and Rachana to every engine JAR. `GET /api/v1/engines/platform`
and Admin → Engines state the versions in one line: "provides engine API 0.1.1, tools 1.1, Lake 0.9, Rachana 1.1".
The server also provides its JavaCPP and OpenBLAS (`org.bytedeco.*`) to every engine, parent-first, one copy per JVM: the page's `native`
entry says which OpenBLAS the server bound. An engine JAR never carries them (a JNI library loads in one class loader only).

## 2. At start

1. The licence file is read (section 6).
2. Each `config/engines/<id>.yaml` that is not the switch file of a built-in engine is read strictly. An unknown key, or a value of the wrong
   type, blocks that engine with the key named.
3. The folder is read in name order. Each JAR gets its own loader. Its engines are found and checked against what this server provides and
   against the licence.
4. Every engine id is put in exactly one state, with its words:

| State | When |
|---|---|
| `running` | JAR, engine file, every start check passes, `enabled: true` |
| `off` | the same, `enabled: false` |
| `not configured` | a JAR registers it and there is no engine file (`ENG-5034`). `GET /api/v1/admin/engines/<id>/template` prints one from its descriptor |
| `not installed` | an engine file names it and no JAR registers it (`ENG-5030`) |
| `blocked` | a check fails: the API or a platform library too new (`ENG-1002`, `ENG-1005`), two JARs for one id (`ENG-1006`), a product the licence does not grant (`ENG-1014`), the pin or trust (`ENG-1011`, `ENG-1012`), the engine file (`ENG-1010`, `ENG-1013`), the binding (`ENG-2011`, `ENG-2012`) |

5. The engines that are on are started (`init`, then `start`). An engine whose file has an `on: start` trigger then runs its named ask on a
   host thread: a `prepare` ask opens the newest date (`snapshot: { date: latest }`: the newest date of the first input its data-version
   trigger names), builds or maps its kept images and fills the answer cache, so the first person who asks is answered from a ready date.
6. When the server is ready, each engine with an engine file is attached to the engine registry. It then shows on Admin → Engines with the
   built-in engines, and has one switch, History, the API gate and cluster routing.

No state of any engine stops the server, a module, a pack or another engine. An engine JAR found in `lib/ext` is not loaded from there.
Health names it and says where it belongs.

## 3. The engine file

```yaml
# config/engines/group-totals.yaml
drishti:
  engines:
    group-totals:
      enabled: true
      inputs:
        items: { kinds: [ item ], columns: { GROUP: TT_GROUP }, where: "@.STATUS != 'DEAD'" }
      options: { force-fixed-order: false }
      triggers:
        - { on: request }
        - { on: data-version }
        - { on: schedule, every: 15m, ask: nightly }
      asks:
        nightly: { outputs: [ totals ], as: system }
      outputs:
        totals: { live: true, store: { lake: "${lake.data.dir}/delta/results", table: group-totals, mode: by-snapshot } }
      access:
        opens: [ role:analyst, pack:shop ]
        visibility: row-rules
      limits: { memory-mb: 512, threads: 2, request-seconds: 30, concurrent: { interactive: 8, batch: 1 } }
```

The schema is the engine specification's section 9. The file never names a JAR or a class. Site-wide settings:
`drishti.engine-lib.path`, `drishti.engine-lib.trust` (`folder` or `pinned`), `drishti.engine-lib.licence`, `drishti.engine-lib.poll-seconds`, `drishti.engine-lib.answers-mb` (the host's answer cache, below).

**The host's answer cache** (engine specification 13 rule 6): one cache for every engine of the host. It keeps each final answer by its
stamp (the engine's version, descriptor and options, the input stamps of the session that answered, which are the inputs' lake data
versions, and the request with the caller's visibility signature), so a question asked again over the same data, by a caller who sees the
same rows, is answered from the cache without asking the engine. The look-up comes first and needs no session: the host composes the
stamp the question would have over the data as the sources hold it now (their data versions, no row read) and serves a kept answer under
it, so two viewers or two dates asked in turn never reopen a book for a question asked before. A new commit of an input is a new data
version, so a new stamp: the session goes stale and the next asks open a session whose stamps differ. A write this server makes to a kind
(a capture's publish, `Engines.inputsChanged(kind)`) is part of the stamp too (the kind's write count), so it is a new stamp even when the
source reports the same version. A source that names no version is never part of a kept stamp: such an answer is neither kept nor served
from the cache. An input read across every date (an official-records history) is stamped by its table's own version, so a corrected older
date is a new stamp. A start or an options change drops the engine's answers; a closed session's answers stay (each is valid for the
versions its stamp names) and leave least recently used first. Single flight: one caller computes a stamp, the others asking it meanwhile
wait within their own deadline for its answer or its failure. It is bounded in **bytes**
(`drishti.engine-lib.answers-mb`, 256; 0 off) and joins the memory budget's `engine.answers` pool like every other answer cache of the
server; Admin → Caches lists it as `engines.answers` (bytes, entries, hits and misses per engine) and purges it whole or per business date.
An engine keeps no answer cache of its own, and a module keeps none either: what a module derives from an answer (an index of the date,
rows by key, figures by node) it keeps **with the answer** through the kernel API's `EngineAnswer.shaped`, so it is counted, evicted and
purged with it and reachable only through the same stamp. A shape function reads the answer and reference data that is the same for every
viewer; anything per caller is applied after, on each ask. The output gate runs on every answer, kept or not. A published ask always runs.

**Reading an answer in a module.** `Engines.ask` returns an `EngineAnswer`: status, missing, notes, input stamps, key, and each output's
table read as columns in place (`EngineTable`: `text`, `number`, `integer`, `flag`, `list`, `value` by column and row, `find(keyColumn, key)`
by an index built once per answer). Nothing is boxed; reading one node of a table of every node is one `find`. The plain shape (maps and
lists) is made only at the HTTP edge (`POST /api/v1/engines/{id}/output`, the Data Protocol table).

**The host's fixed cost per ask.** A request is hashed once (the cache's look-up and the engine's own stamp share the hash the request
carries); the options are hashed once per instance; an input's stamp is composed from the lake's data versions without reading a row and is
fixed for the session; the audit line names a list of more than 32 items by its count beside the request's hash, never item by item; the
engine's log lines are forwarded from where the host last read; a session's inputs are released when it closes.

**Prepared dates** (engine specification 9.3 rules 4 and 5, 7.2 rules 4 and 5). The host keeps a date ready instead of opening it when
someone asks:

- `on: start` runs a `prepare` ask when the engine reaches running; `on: data-version` runs it when the newest date of its inputs is new
  or a new version of it lands (the lake's commit: a load, a publish), after the trigger's `quiet` period and at most its `max-wait`.
  A trigger's `ask` may be a list, run in order; consecutive prepare asks of one date are one preparation (the date shows "preparing"
  until the last is cached). An answer is kept under its request's stamp, so each prepare ask is a request a page makes: the same outputs,
  its parameters read from the same settings as the page's (`config/engines/market-risk.yaml`: the VaR pages' index, node figures and
  parametric node figures, `window` from `drishti.module.banking.var.window`, whose `all` is the engine's word for 0, the currency from
  `.reporting-currency`).
  The data-version look is the one way the host learns that inputs changed, run for every engine whether or not its file has a
  `data-version` trigger (the trigger only adds the asks it runs): it polls every `drishti.engine-lib.poll-seconds`, and a
  module that writes a kind an engine reads (a capture's publish) tells the host at once (`Engines.inputsChanged(kind)`), which looks
  then. A session whose inputs' versions moved since it opened is stale. An input's stamp is fixed when the session opens and every
  read is of the version it names: a read that finds a newer version (a commit the look has not seen yet) marks the session stale and
  is answered "preparing", never with the new rows under the old stamp.
- Memory by bytes: every hosted engine's budget is a slice of the node's one engines pool (heap x (`squeeze-at` - `cache-share` -
  `in-flight-share`), 0.25 of the heap as shipped). `limits.memory-share` x heap is the engine's floor, always its own; beyond it the
  engine borrows the pool's room up to `limits.memory-mb` (its ceiling). A reservation that does not fit first closes this engine's warm
  sessions no call holds, then asks its sessions to `trim` warm state, then takes back what other engines borrowed over their floors,
  then closes pinned dates (previous before newest); only then `ENG-5002`. When the heap stays over `squeeze-at` for two collections in a
  row, the engines give back every byte borrowed before the caches are halved. Admin shows each engine's floor, ceiling, use, loan and
  yields; Admin, Caches the pool. Shares that sum over the pool are scaled at the start and the log says so; explicit `memory-mb` that
  does not fit turns that engine off in words (`ENG-1016`).
- Sessions kept open (`snapshot.hot`, set by `DRISHTI_MARKET_RISK_HOT_DATES` for the market-risk engine, default 10: an upper bound; below it the engine's memory slice decides, the newest and previous dates pinned, the least recently used others closed first when room is needed) count business dates, not viewers: every viewer's session of a hot date stays open, at most
  `snapshot.viewers` (8) per date, the least recently used viewer's leaving first. A preparation (start, data version) prepares the
  date as its `as` identity and then as each viewer with a session open, so a viewer reading before a load finds the new version ready;
  a viewer's very first ask of a date opens its own book (per-viewer isolation; a shared book is i9).
- A stale session keeps answering, each answer noted ("a newer version of 2026-09-30 is being prepared; this answer is of the version
  before"), while its successor opens from the new data; the host swaps when the successor is ready. A snapshot the lake has moved past is
  never served without that note.
- An interactive ask for a date that is opening waits at most `limits.open-wait-seconds` (default 2), then is answered `503` with
  `DRS-1024` (from the engine's `ENG-5025`), `Retry-After` and words: "Preparing 2026-09-30", the stage the engine names while it opens.
  Every page shows it as the console's one busy message (the countdown, asked again by itself); no page has code of its own for it.
- Admin → Engines lists each session of an engine: `opening` with the stage, `ready`, or `stale` while its successor opens.

**Kept images** (engine specification 18 rule 8). What an engine builds from a date's inputs and reads many times (the market-risk engine's
book: the float32 position rows, the float64 node aggregates and the skeleton) is written once into a file the host owns,
`<data>/engines/<id>/kept/<snapshot>/<name>-<digest>.kept`, mapped read-only through the kernel's `FileMaps` and leased to the sessions that
read it. The host keys it by the engine, its version, descriptor and options, the snapshot, the stamps of the inputs and the visibility;
the engine names it only. A restart, an eviction or a second session of the same data maps the file instead of reading the lake again; a
new data version is a new key, and the older image is deleted once no session leases it. Admin → Caches lists them as `engines.kept`
(bytes, leases, current); purge deletes those no session leases; `limits.disk-gb` bounds the folder.

## 4. Inputs

**Binding.** For each input, the first rule that applies:

1. The file names `kinds` or a lake `table`.
2. Exactly one kind of the running packs conforms to the input's contract (`pack.yaml` `kinds.<kind>.conforms: [owner/name@major]`).
3. Several kinds conform. The engine is blocked (`ENG-2012`) and the kinds are listed. The host never guesses.
4. None conforms and the input is required. The engine is blocked (`ENG-2011`).
5. None conforms and the input is optional. The input reads as absent, and the outputs that need it answer not found.

**How a bound kind is read.** By default an input holds the snapshot date's rows. An input the engine declares `per: []` (not read
per date: an official-records history, the desk P&L of every day, a parameter file by version) holds the rows of every date its kind
holds, oldest first; the engine selects by date (the market-risk engine's `var-history` and `desk-pnl`). Two binding keys change that, each said in the
binding's words on Admin -> Engines: `as-of: on-or-before` reads each record's latest version on or before the date (a reference kind
loaded once and not every day, such as `csa`: the read the in-tree loaders make of documents as of a date), and `field: <list field>`
makes the items of each record's list-of-records field the input's rows, each with its record's fields beside its own (a credit limit's
`BUCKETS` under its `LIMIT_ID`): `buckets: { kinds: [ credit-limit ], as-of: on-or-before, field: BUCKETS }`.

Admin shows each input's tables and the rule that bound it.

**Reading.** Rows come only through the engine API's `Inputs` (EN-40). The host reads a kind through the router, which for a lake
connector is Drishti Lake's read API. The columns arrive as arrays by reference; the host keeps them only while a scan reads them (the
source's column cache is the one copy) and keeps of an input only its outline (present, columns, rows). An input's stamp is composed from
the sources' data versions without reading a row, and is fixed for the session when it opens. The host then applies, before the
engine sees a row:

- the column map (the engine sees the contract's names);
- the caller's row rule on each kind;
- the site's `where`;
- the caller's masks (a masked field reads as null).

A grouped scan (`SUM`, `COUNT`, `MIN`, `MAX` by declared columns) is answered at the source, after the same rules. It is offered only when
it is exact for what is asked.

## 5. Access

The host decides and enforces, on inputs and on outputs (EN-47).

- `access.opens` and each output's `access.opens` say who may ask.
- `access.visibility: row-rules` turns the caller into a visibility with the server's one access model: Entitlements' row rules and
  masks.
- **Isolation.** `per-viewer` is the default and always available: a session per visibility signature, every input read as the caller.
  `shared` (the snapshot loaded once) needs a kit certificate beside the JAR that lists the filter-equivalence and interleaving laws.
- **On outputs.** A column that `passes` a masked input column is masked. A row whose passed scope column lies outside the caller's rule
  fails the request (`ENG-4005`).

Every ask, transition and refusal is a line in the audit log.

## 6. Licence

`config/licence.yaml` (`drishti.engine-lib.licence`) lists the products the installation may run:

```yaml
licence:
  customer: Example Bank
  products: [ drishti-risk, drishti-engine-samples ]
  limits: { drishti-risk: { nodes: 3 } }       # shown, enforced with module licensing
```

An engine whose descriptor's `product` is not listed is blocked (`ENG-1014`). The words name the engine, its version, its JAR and the
missing product. Without the file every product is granted (the development licence), as for modules. The file is unsigned for now. Signing
comes with module licensing, and modules and engines then share one licence file.

## 7. Lifecycle, health, stats, metrics

| Route | Does |
|---|---|
| `GET /api/v1/engines`, `/platform`, `/{id}` | the engines, what the server provides, one engine's outputs as tables `engine.<id>.<output>` |
| `POST /api/v1/engines/{id}/output` · `GET /api/v1/engines/{id}/outputs/{output}?<param>=…&snapshot.<dim>=…` | an answer, as the caller |
| `GET /api/v1/engines/{id}/outputs/{output}/live?since=<version>` | a live output's rows, or its changes by key and version |
| `GET /api/v1/engines/{id}/health`, `/stats` | from the health board, never by calling the engine for a page |
| `GET /api/v1/admin/engines/host` | the folder, trust, licence, every JAR (file, SHA-384, engines, certificate), every engine's card |
| `GET`, `POST /api/v1/admin/engines/{id}/lifecycle[/{init,start,suspend,resume,shutdown}]?reason=` | the transitions (administrators) |
| `GET /api/v1/admin/engines/{id}/template` · `POST /api/v1/admin/engines/{id}/asks/{name}` | an engine file from the descriptor · run a named ask |

- **Suspend** refuses new requests at once (`503 ENG-5023`, with the reason) and lets those in flight drain. Sessions, loaded data and
  answers are kept. **Resume** answers the same, bit for bit.
- The switch on Admin → Engines starts a new instance or shuts it down.
- `/actuator/health` carries `engineHost`.
- Prometheus has the `drishti_lifecycle_*` series of `docs/architecture/LIFECYCLE.md` section 7 (the kernel lifecycle lane, `i8/pack-lifecycle`) with `type=engine`, `name=<id>`, plus
  `drishti_lifecycle_host_refusals` (requests the host refused before the engine).
- A pack whose `uses.engines` names an engine that is not serving is degraded, not refused.

## 8. What changes at a restart only

The folder is read at start only. Adding, replacing or removing a JAR takes effect at the next start of that node. On a cluster this is
done node by node, and the engine gate routes requests to a node that runs the engine. Live, without a restart: the switch, the lifecycle
transitions, and a restart of an engine (`shutdown` then `start`).

## 9. Drishti Risk on the host

[Drishti Risk](https://github.com/drishti-platform/drishti-risk) is part of the platform: its repository builds the engines `market-risk` and
`ccr` as two engine JARs, `drishti-risk-market-<version>.jar` and `drishti-risk-ccr-<version>.jar`, and the Drishti build (`packaging/dist`) puts both in
`<home>/lib/engines` of a release (no Maven dependency: the JARs are files, taken from the Risk checkout at `drishti.risk.home`, version `drishti.risk.version`, both pinned in the root `pom.xml` like the other products; the build stops when they are not built, and an older `drishti-risk-*.jar` in the folder is replaced).
Their engine files are `config/engines/market-risk.yaml` and `config/engines/ccr.yaml`. The banking module's VaR pages and the readers
inside Drishti (the role Homes, the reports) ask `market-risk` through the host.

| Setting | Environment variable | Default | Chooses |
|---|---|---|---|
| `drishti.module.banking.var.route` | `DRISHTI_VAR_ROUTE` | `engine` | `engine`: every `/api/v1/risk/var/*` route is answered by `market-risk`; `in-tree`: by the module's own code. A request may name `path=engine` or `path=in-tree` for one call |
| `drishti.module.banking.var.consumers.route` | `DRISHTI_VAR_CONSUMERS_ROUTE` | `engine` | the same choice for what reads VaR figures inside Drishti |
| `drishti.module.banking.exposure.route`, `...simm.route` | `DRISHTI_EXPOSURE_ROUTE`, `DRISHTI_SIMM_ROUTE` | `engine` | the same choice for exposure and SIMM, answered by `ccr` |

**Answered in-tree by design.** Four shapes of the engine path have no engine counterpart, because the host's own store holds what no engine
reads. They are answered by the module's code through the one router (`VarEnginePath.orInTree`; the engine path throws `InTreeShape`), with no
refusal sentence and no second mechanism: (1) **no official VaR record yet** (regulatory backtesting and statistics before the first record);
(2) **a synthetic demo history** in the official records (never published, so the engine cannot read it); (3) **official records published
before contract 1.6** (no `BACKTEST_VAR` at every backtest confidence); (4) **official records in a currency other than USD** (only USD is published, so `var-history` holds no other currency; publishing the others needs a contract version and a BI key design: later). The guard `NoInTreeRefusalLiteralTest` allows no sentence for them. A
disagreement between what the engine reads and what the host's store holds (a record count, a figure, a row the host shows and the engine
hides) is a fault, reported as `ENGINE_BLOCKED` in words, not a shape.

**Every route answers the same keys on either path.** Provenance the engine does not read (the intake of an exposure date) is `null`, or
the words "not read on the engine path", never invented.
**Rollback is a setting.** `DRISHTI_VAR_ROUTE=in-tree`, `DRISHTI_VAR_CONSUMERS_ROUTE=in-tree`, `DRISHTI_EXPOSURE_ROUTE=in-tree` or
`DRISHTI_SIMM_ROUTE=in-tree` at the next start puts that family back on the module's code, with no JAR change. Both paths give the same figure to the last bit; the side-by-side tests prove it
([DEVELOPER_GUIDE.md](../guides/DEVELOPER_GUIDE.md) section on tests).

**Without the JARs** the server starts and every VaR route answers one sentence naming the missing engine (and the Home tiles say so); the
rest of Drishti is unaffected. `RiskOffTest` holds this.

**Linear algebra.** The engine option `linear-algebra: auto|java` (in `market-risk.yaml`, set from `drishti.native.blas.mode`) is bound
once per engine instance at start. `auto` uses the OpenBLAS the host provides (the server's own copy) and falls back to Java when it does not load; the
reason is logged once and shown on the engine's card (Admin → Engines). `java` never loads it. The two give the same figures. Where the
native library does not load (a host without its platform library, Windows without the runtime) the fallback is normal, not a fault.

**Answers, prepared dates, kept images.**

- *Answers cache.* The host keeps one answer cache for every engine: Admin → Caches, `engines.answers`, sized by
  `drishti.engine-lib.answers-mb` (default 256). An answer is kept under the stamp of the data it read, so a load makes the next ask compute
  again and nothing stale is served. Its hits, misses and bytes are on that page.
- *Prepared dates.* `market-risk.yaml` has an `on: start` trigger and a data-version trigger: the newest date is opened and its
  headline answers cached at start and after every load, so the first person to ask is answered from a ready date. While a date is being
  prepared an ask is told "preparing" (HTTP 503, `DRS-1024`; `ENG-5025` from the engine) and the console shows one busy message; the
  previous version answers until the new one is ready. `ccr.yaml` has the same two triggers: the exposure tree, the counterparty summary,
  the bank scope and every netting set's SIMM total (collect and post) are asked at start and after a load, and a server load tells the
  engines at once (`Engines.inputsChanged`) instead of at their next poll.
- *Kept images.* The engine keeps each date's books as files under `<data>/engines/<engine>/kept`; `limits.disk-gb` (default 20 for
  `market-risk` and `ccr`; 0 is no limit) bounds them, least recently used first.

**Retired settings.** The VaR and exposure settings that moved to the module's own keys (`drishti.var.*`, `drishti.ccr.exposure.*`,
`drishti.module.banking.var.path` and the like) are not read: a site that sets one stops the start with the new key named
([CONFIGURATION.md](../admin/CONFIGURATION.md) lists each key's old name).

Build, install and test: [QUICKSTART_DEVELOPERS.md](../QUICKSTART_DEVELOPERS.md) section 2; verify on a release:
[DEPLOYMENT_AND_QA_GUIDE.md](../DEPLOYMENT_AND_QA_GUIDE.md) section on VaR on the engine; install and roll back:
[OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md) section 6.5.

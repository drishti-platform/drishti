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

Drishti hosts engines. An engine is a JAR built without Drishti, against drishti-api's `engine-api` (JDK only), and proven by its own
kit ([drishti-api](https://github.com/drishti-platform/drishti-api), `spec/1/SPEC.md`). Deploying one is copying its JAR into the
server's engine lib folder and writing its engine file. Nothing is compiled into Drishti for it. The overview of the four parts and what each may see is [MICROKERNEL.md](MICROKERNEL.md); how to write an engine is [ENGINE_DEVELOPER_GUIDE.md](../guides/ENGINE_DEVELOPER_GUIDE.md).

## 1. The parts

| Part | Where | Does |
|---|---|---|
| Engine lib folder | `<home>/lib/engines` (`drishti.engine-lib.path`) | one self-contained JAR per product, read once at start, kept on an upgrade |
| `engine-host` (drishti-api) | in the server jar, shared | a class loader per JAR (platform packages from the server, everything else from the JAR only), discovery by `ServiceLoader`, the version and licence checks with their sentences, the strict engine-file reader, the lifecycle (`EngineInstance`), sessions, admission, budgets, `HealthBoard` |
| `drishti-engine-host` (kernel module, `com.ash.drishtiplatform.framework.enginehost`) | plain Java behind ports | binding by contract, inputs over the read API, the output gate (`OutputGate`), answer shapes (`AnswerShapes`), live and stored outputs, triggers, the licence file; `HostedEngine` is one engine's instance and `CallsInFlight` counts the calls running in it |
| `server.enginehost` | the server | the ports wired to the router, the access rules, the EL compiler, the packs and the audit log; the REST API; the `engineHost` health entry; the metrics; each engine attached to the engine switches |

The server provides `engine-api`, `engine-host`, drishti-tools, Drishti Lake, Rachana and Drishti Math to every engine JAR. The start log and Admin → Engines state what the server provides in one line (engine API, tools, Lake, Rachana, Math), and `GET /api/v1/engines/platform` returns it.
The server also provides the natives of its Drishti Math, JavaCPP and OpenBLAS (`org.bytedeco.*`), to every engine, parent-first, one copy per JVM: the page's `native`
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

5. The engines that are on are started (`init`, then `start`), each on its own thread beside the others and outside the host's lock; the host waits for the first verdicts at most three times the longest bound plus 5 s and then goes on. An engine the switch ledger says is off does not start. An engine whose file has an `on: start` trigger then runs its named ask on a
   host thread: a `prepare` ask opens the newest date (`snapshot: { date: latest }`: the newest date of the first input its data-version
   trigger names), builds or maps its kept images and fills the answer cache, so the first person who asks is answered from a ready date.
6. When the server is ready, each engine with an engine file is attached to the engine registry. It then shows on Admin → Engines with the
   built-in engines, and has one switch, History, the API gate and cluster routing.

No state of any engine stops the server, a module, a pack or another engine. An engine JAR found in `lib/ext` is not loaded from there.
Health names it and says where it belongs.

## 3. The engine file

The file holds settings; whether the engine is on is a switch-ledger entry ([SWITCHES.md](SWITCHES.md)).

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

The schema is the engine specification's section 9. The file never names a JAR or a class. `limits.start-timeout` (seconds, default 60) bounds each lifecycle call of the engine (section 7.1). An explicit `limits.memory-mb` that does not fit the memory pool the engines share switches the engine off (`ENG-1016`). Site-wide settings:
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
(`drishti.engine-lib.answers-mb` on the heap, not set: the larger of 40 MB and 5 % of the heap; the mapped spill the second tier; 0 off) and joins the memory budget's `engine.answers` pool like every other answer cache of the
server; Admin → Caches lists it as `engines.answers` (bytes, entries, hits, misses, mapped bytes and entries per engine) and purges it whole or per business date.
A final answer of at least `drishti.engine-lib.answers-spill-kb` (8) is written once to a file under `<data>/engines/<id>/answers` and kept read in
place from its mapping (`drishti.engine-lib.answers-mapped-mb` bounds the mapped bytes; not set: 13 times `answers-mb`, see MEMORY_AND_STATE section 4); its tables answer the `Columns` view without copying a
column, the output gate and the kernel API read cell by cell, and a late answer (a caller that left) is spilled like any other. See MEMORY_AND_STATE section 4.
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
  its parameters read from the same settings as the page's (`config/engines/<engine>.yaml`, and the module's own setting `drishti.module.<module>.<setting>`).
  The data-version look is the one way the host learns that inputs changed, run for every engine whether or not its file has a
  `data-version` trigger (the trigger only adds the asks it runs): it polls every `drishti.engine-lib.poll-seconds`, and a
  module that writes a kind an engine reads (a capture's publish) tells the host at once (`Engines.inputsChanged(kind)`), which looks
  then. A session whose inputs' versions moved since it opened is stale. An input's stamp is fixed when the session opens and every
  read is of the version it names: a read that finds a newer version (a commit the look has not seen yet) marks the session stale and
  is answered "preparing", never with the new rows under the old stamp.
- Memory by bytes: every hosted engine's budget is a slice of the node's one engines pool. The engine file names it with
  `limits.memory-share` (the floor, a fraction of the heap) and `limits.memory-mb` (the ceiling, or floor and ceiling alone);
  `snapshot.hot` is an upper bound on open dates, `snapshot.grace-seconds` (default 120) keeps a date just used from being closed for `hot` alone (memory wins) and `snapshot.pinned` names the dates kept longest. An explicit `memory-mb` that does not fit
  the pool leaves the engine off with `ENG-1016`. The pool, the order in which room is made and what Admin shows are in
  [MEMORY_AND_STATE.md](MEMORY_AND_STATE.md) section 3.1.
- Sessions kept open (`snapshot.hot`, set by the engine's own setting, default 10: an upper bound; below it the engine's memory slice decides, the newest and previous dates pinned, the least recently used others closed first when room is needed) count business dates, not viewers: every viewer's session of a hot date stays open, at most
  `snapshot.viewers` (8) per date, the least recently used viewer's leaving first. A preparation (start, data version) prepares the
  date as its `as` identity and then as each viewer with a session open, so a viewer reading before a load finds the new version ready;
  a viewer's very first ask of a date opens its own book (per-viewer isolation).
- A stale session keeps answering while its successor opens from the new data; the host swaps when the successor is ready. A snapshot the
  lake has moved past is never served without a note in the answer's `notes` (and in a live output's), whose first word says which case it is:
  - `PREVIOUS_VERSION since <time>: a newer version of 2026-09-30 is being prepared; this answer is of the version of <time>`;
  - `NEWER_VERSION_FAILED since <time>: <code> …; this answer is of the version of <time>`: the newer version could not be opened. The last good
    version goes on answering. The reason's own words are in Admin → Engines only, for they may quote the data. The host
    tries again at the next ask and after the next load; once a version opens, the note is gone, without a restart.
  A module reads the first word and decides what it still gives out: a figure on a page with the warning, yes; an official record, no.
- An interactive ask for a date that is opening waits at most `limits.open-wait-seconds` (default 2), then is answered `503` with
  `DRS-1024` (from the engine's `ENG-5025`), `Retry-After` and words: "Preparing 2026-09-30", the stage the engine names while it opens.
  Every page shows it as the console's one busy message (the countdown, asked again by itself); no page has code of its own for it.
- Admin → Engines lists each session of an engine: `opening` with the stage, `ready`, or `stale` while its successor opens.

**Kept images** (engine specification 18 rule 8). What an engine builds from a date's inputs and reads many times (the markets-pack engine's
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
per date: an official-records history, a parameter file by version) holds the rows of every date its kind
holds, oldest first; the engine selects by date. Two binding keys change that, each said in the
binding's words on Admin -> Engines: `as-of: on-or-before` reads each record's latest version on or before the date (a reference kind
loaded once and not every day: the read the in-tree loaders make of documents as of a date), and `field: <list field>`
makes the items of each record's list-of-records field the input's rows, each with its record's fields beside its own: `buckets: { kinds: [ <kind> ], as-of: on-or-before, field: BUCKETS }`.

Admin shows each input's tables and the rule that bound it.

**Reading.** Rows come only through the engine API's `Inputs`. The host reads a kind through the router, which for a lake
connector is Drishti Lake's read API. The columns arrive as arrays by reference; the host keeps them only while a scan reads them (the
source's column cache is the one copy) and keeps of an input only its outline (present, columns, rows). A vector input (a risk date's
scenario P&L) is decoded several files at once (`drishti.engine-lib.read-decoders`: 0, the default, is the machine's cores at most 8;
1 one file after the other) and reaches the engine row by row in file order on its own thread, whatever the setting. An input's stamp is composed from
the sources' data versions without reading a row, and is fixed for the session when it opens. The host then applies, before the
engine sees a row:

- the column map (the engine sees the contract's names);
- the caller's row rule on each kind;
- the site's `where`;
- the caller's masks (a masked field reads as null).

A grouped scan (`SUM`, `COUNT`, `MIN`, `MAX` by declared columns) is answered at the source, after the same rules. It is offered only when
it is exact for what is asked.

## 5. Access

The host decides and enforces, on inputs and on outputs.

- `access.opens` and each output's `access.opens` say who may ask.
- `access.direct` says who may ask over the engine's own routes (`POST …/output`, `GET …/outputs/{output}`, `…/live`, and whatever calls
  them: a module page's `engines` proxy, a tool): `all` (the default: everyone who may open the engine) or `admin` (administrators only;
  everyone else gets `403` `ENG-4003`). A module that applies limits of its own, which the host does not know (levels of
  a hierarchy a role may open, say), sets `admin` on its engines: people read the figures on the module's pages and routes, which apply those limits. The module's own asks in
  process are not affected, so the module checks its limits before it asks. Any other value refuses the engine's file, and the engine is
  blocked with the words.
- `access.grants` hands an engine that reads them (capability `grants`) the caller's **node grants**: `{from: <settings key>, unlisted: none | all,
  levels: [aggregate, positions]}`. The host reads the entries `<from>.<role>[<node>]: <level>` of the caller's roles (bound by name, the node id
  kept whole by the brackets), takes their union (the wider level wins; any word other than the widest reads as the narrowest), gives a caller
  none of whose roles has an entry no node (`none`, the default) or every node (`all`), and every node with security off and to the server itself.
  The grants go into the request's visibility and its signature, so no session, kept rows or answer is shared between two grant sets. A
  module reads the same grants with `Engines.grants(engine, principal)` (one home for the rule) and asks as the server itself
  (`Engines.askAsServer`) only for what it shares between people and cuts for each before showing it, and for the official records.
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
  customer: Example Customer
  products: [ drishti-<app>, drishti-engine-samples ]
  limits: { drishti-<app>: { nodes: 3 } }       # shown, enforced with module licensing
```

An engine whose descriptor's `product` is not listed is blocked (`ENG-1014`). The words name the engine, its version, its JAR and the
missing product. Without the file every product is granted (the development licence), as for modules. The file is unsigned.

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

The states and transitions are [LIFECYCLE.md](LIFECYCLE.md) section 2; health is its section 7.

### 7.1 Start and its bound

Create, init, start, suspend, resume and shutdown of an engine run on that engine's own lifecycle thread, each bounded by
`limits.start-timeout`. A call that does not end in time leaves the engine `FAILED` with `ENG-1017`, with the step and the bound in the words;
its thread is left running and counted (`stuckStarts` on the engine card, and the health line "N lifecycle call(s) of <id> did not end
within its bound"). While an engine starts its state is `starting` and its words are "<id> is starting (N s)". The node's readiness does not
wait for a hung engine, and its neighbours answer. An administrator's start after a failure makes a fresh instance; switching off and on does
the same; the automatic path does not retry.

### 7.2 Suspend, and the two refusal codes

**Suspend** refuses new requests at once and lets those in flight drain. Sessions, loaded data and answers are kept. **Resume** answers the
same, bit for bit. A suspended hosted engine refuses with the engine's code `ENG-5023` and the words "suspended"; a suspended module, pack or
connector refuses with `503 DRS-1037`. On the engine routes an engine refusal maps to HTTP by its kind: `REFUSED` 400, `NOT_PERMITTED` 403,
`LIMIT` 429, `UNAVAILABLE` 503, `CANCELLED` and `TIMED_OUT` 504, `FAILED` 500, and `ENG-5020` (a call the state does not allow) 409.

### 7.3 Switch-off while asks run

The switch on Admin → Engines starts a new instance or shuts it down. Admin reads "off" at once. New asks are refused with "<id> is
switching off; ask again when it is started" (`ENG-5023`). Before the host's sequence the server's engine registry waits `drishti.engines.drain`
(30 s) for its own in-flight count. Then the host gives the calls in flight the engine's cancel latency (1 s when its descriptor names none),
cancels them, and gives them it again. The engine's own `shutdown()` runs only after the last call has ended. Memory a running call holds
stays mapped ("pinned") and is released when that call ends; the engine card and stats carry `pinnedCalls` and `pinnedBytes`. Elsewhere on
the API a switched-off engine is `404 DRS-1020`, and a blocked one `503 DRS-1022`.

### 7.4 Quarantine

An error of the virtual machine (out of memory) in one of an engine's calls quarantines that engine: `ENG-5027`, state `failed`. New asks
stop, running calls are cancelled, its sessions are abandoned and its answer cache is purged; sessions, kept images and budget are released when
its last call ends. Neighbours are untouched. Health adds "out of memory met in a call of <id>; the cause may be elsewhere". An administrator
starts the engine again.

### 7.4a Asks on their own threads and the watchdog

Each generation of an engine has two pools of platform threads that end with it: asks (`drishti-engine-<id>-ask-N`, at most the sum of `limits.concurrent` over the three classes, a class the file does not name counting 64) and session opens (`drishti-engine-<id>-open-N`, `snapshot.hot + 2`). A full ask pool is `ENG-5001` at once; nothing queues. The admission permit, the session lease and the place in the calls in flight belong to the call, not to the caller: they are released once, when the call ends (or by the caller when it never reached the engine), so a caller that left at its deadline never frees what a running call still reads. A late answer is kept only for the generation that asked it. The server's one watchdog (ticked every 250 ms on `drishti-engine-watch`) interrupts a request once its caller has left and the cancel latency has passed, reads the engine DEGRADED ("a request did not stop") after the longer of three cancel latencies and 5 s, and quarantines the engine (`ENG-5026`) when `limits.stuck-requests` (default 2) requests are stuck at once or one is stuck for 60 s. The engine card carries `stuckRequests` and `stuckWords` (the stacks). An administrator's start makes a new generation with new pools.

### 7.4b Workers

The node has one worker supervisor (`com.ash.drishtiplatform.api.engine.host.process.Supervisor`, bean `workerSupervisor`, files under `<data>/engines/workers`). It is built with the interpreter `PythonSetting` resolves (`DRISHTI_PYTHON`, then `drishti.python`; none is allowed) and given to the host, which sweeps the worker processes a dead run recorded before any engine starts. An engine reaches it as `ctx.workers()`: `offers()` names what this node can run (`python` only with an interpreter that is a Python of at least `PythonSetting.FLOOR`, not under `Scripts` or `WindowsApps`; the words of why not are the supervisor's `pythonVerdict()` and the server log at start). A node with no interpreter starts all the same; the engine that needs Python says why. The workers of an engine end with its generation (a switch-off, a quarantine, the host's close). The engine card's budget view says `workersRamBytes`, what its workers may hold outside the heap and the slice; `/actuator/health` `engineHost.workers` lists the offers, the interpreter, the total and the engines that have workers. The same supervisor runs the kernel's one-shot jobs (`Supervisor.job`): Run now of a data feed and the interpreter checks of a locked environment, one at a time per lock (a second is `ENG-5020`), each in an isolated interpreter with a clean environment and its temporary folder under the job's work folder.

### 7.5 Scheduling

One host thread only dispatches. Each engine's data-version looks and scheduled asks run on that engine's own threads, one look at a time, and a
fire is skipped while the last still runs.

### 7.6 Health, stats, metrics

Health is [LIFECYCLE.md](LIFECYCLE.md) section 7; an engine's row is the host's last poll. `/actuator/health` carries `engineHost`. Prometheus
has the `drishti_lifecycle_*` series of LIFECYCLE section 7 with `type=engine`, `name=<id>`, plus `drishti_lifecycle_host_refusals` (requests the
host refused before the engine). A pack whose `uses.engines` names an engine that is not serving is degraded, not refused.

### 7.7 Kept images and builds

An engine's expensive input (for example a table of precomputed vectors) is built once into a kept image, a file under `<kept-dir>/<engine id>/<snapshot>/<name>-<hash>.kept`, and mapped by every session and every start after it. `drishti.engine-lib.kept-dir` is the folder (default `<DRISHTI_CACHE_ROOT or <data>/cache>/engine-images`; a cache, safe to delete whole while the server is stopped). The old default `<data>/engines/<id>/kept` is cleaned once at start: only `.part` files and image files go, every other file stays.

**One build queue per host.** Every engine's builds wait for a slot in one queue, so the engines do not build together past what the machine holds. The limit is `max(1, cores / cores-per-build)`, at most `builds.max` when that is set, and `builds.force` when it is set (Health then shows a warning, `degraded`, because the memory fit is off). A build starts only when the engine's learned peak (the largest of its last 8 builds) fits in its memory room beside the builds already running. The queue is first in, first out; a head that cannot start is passed once, never twice. An interactive request that waits past its limit gets `ENG-5025` in words and keeps its place for `builds.hold-seconds`, so its retry does not start at the back; prepare, event and scheduled asks wait as long as they need. A build asked while the same image is being built waits for it.

**Disk.** The files are one inventory per engine: the byte cap (`limits.disk-gb`) counts every file on disk, mapped or not; the least recently used goes first, an image in use never. `limits.disk-dates` (default 60) keeps that many business dates. All engines together are capped by `kept-max-gb` (0: half the disk), the disk budget's folder "engines (kept images)". A new image replaces the older ones of its snapshot, name and visibility only; another viewer's image stays. The snapshot word `recent-<n>` in an engine file's ask prepares the n newest dates the inputs hold, oldest first.

**Streamed builds.** An engine that must hold a book's rows before it knows their final order asks the writer for scratch rows (`ImageWriter.scratch`, engine API 0.1.10): float64 rows in a file beside the image's part file (`<name>-<hash>.kept.<k>.rows.part`, on the kept disk), written through a 4 MB buffer and read in place through the host's mapper, so the engine's heap holds a build's per-row bookkeeping and never the rows times their values. The rows end, and their file is deleted, when the builder returns, sealed or failed; the image is the same bytes as one built from rows on the heap. A hard kill leaves `.part` files, which the start scan removes by their age, as it does for an image's. While the rows grow the host asks its disk guard every 64 MB: a build needs about half of what it has written again, plus 64 MB, and the disk must still hold Drishti's own guard (`drishti.disk.min-free-percent` and `drishti.disk.min-free-gb`; there is no key of its own); when it cannot the ask is refused with `ENG-5003` in words that name those keys, nothing of the build is left, and the next ask with room builds. `ENG-5003` is a limit, not a fault: it does not count toward quarantine. The queue admits builds by cores and memory only; the disk is not an admission term. The engine card's `kept` block and Health `engine-images` show `scratchBytes` (what the builds running now hold), and the meter is `drishti.engines.kept.scratch.bytes{engine}`.

Health `engine-images` and the engine card's `kept` block show the queue (running, waiting, the limit and why), the images, their bytes and the files deleted by reason. Metrics: `drishti.engines.builds.running|waiting|limit|completed|failed|skips|abandoned|wait.seconds|build.seconds` and, per engine, `drishti.engines.kept.disk.bytes|files|leased.bytes|pinned.bytes|deleted`.

## 8. The engines the build ships

`<home>/lib/engines` of a build holds the four platform engines of drishti-platform-engines (`packaging/dist`: the execution
`install-platform-engines`; the engines checkout is `drishti.engines.home`, default `<platform folder>/drishti-platform-engines`). A module that brings its own engines installs them beside these; see that application's guide. Each has its engine file in
`config/engines/<id>.yaml`, one switch in Admin → Engines, a floor in the engines pool (the four floors together are 0.018 of the heap, inside the
pool's quarter at 1024m and 1536m, so the host never scales them) and a kit that proves it against this host. They are hosted: shipped, switchable, healthy and
asked through the engine routes. Moving a consumer onto its engine is a lane of its own with a parity test first.

| Engine | Engine file | On as shipped | Floor / ceiling | Input bound | Consumer today |
|---|---|---|---|---|---|
| `capacity` | `capacity.yaml` | yes | 0.002 / 16 MB | none (a calculator over parameters) | Admin → Capacity evaluates in the browser; the engine is asked by its route |
| `indicators` | `indicators.yaml` | yes | 0.004 / 32 MB | `observation`: the `macro-indicator` kind's `HISTORY` list (one row a year beside `ECONOMY`, `INDICATOR`, `UNIT`) | none: its outputs are the new tables `engine.indicators.series` and `.ranks` |
| `analytics` | none yet (no engine file: not configured) | no | n/a | `tables`: open | the pivot engine; the BI and pivot routes call its classes in process, and the engine answers `cells`, `members`, `changes` and `rows` once its engine file switches it on |
| `python` | `python.yaml` | follows `compute.enabled` | 0.002 / 16 MB (workers are RAM outside the heap) | `code`: the approved items; `frames`: open | the python fold (the callers move lane by lane) |

`analytics` is the one engine hosted from the **class path**: its classes ship once, inside the server (the analytics host calls them in process), and the host
registers it through its `META-INF/services` file instead of a JAR of `lib/engines`. It goes through the same descriptor, code and version checks, lifecycle, budgets
and health as an engine of a JAR. An engine id found on the class path and in `lib/engines` is blocked (`ENG-1006`, both sources named): an engine's classes exist once.
Without an engine file it is listed as not configured (`ENG-5034`); add an `analytics.yaml` to the site's engines folder to switch it on (a commented example: `drishti-engines/java/engine-analytics/config/analytics.yaml`).

### 8.1 Table files

`EngineContext.tableFiles()` (engine API 0.1.3) is the host's own: `TableFileWiring` over `engine-host-arrow`, one `ArrowTableFiles` per instance, writing and reading
Arrow IPC files only under the instance's work folder. Engines never link Arrow; the host's Arrow (`arrow.version`) must equal the one the pinned engine release
was made with, which a guard test and the wiring's start check hold. The reservation of a call is direct memory on one budget, `drishti.engine-lib.table-files-mb`
(256; 0: none, the python engine then off in words `ENG-7006`), shared by every instance first come first served, never the instance's heap slice and so never
the floors above; buffers are children of the process's one Arrow root. The python engine's frames round trip is proven at -Xmx1024m by `PythonFrameRoundTripTest`.

## 9. The Python callers and the fold (W3)

Every Drishti caller of Python compute, what it sends, what it expects back, where it runs, and the python-engine kind it maps to (W3-0, written before
any code moved). All of them reach Python through one door, `ComputeService` (`ComputeRequest` in, `ComputeResult` out), except the pivot functions
(`SupervisedPythonClient`, already on the supervisor) and the two kernel jobs (`Supervisor.job`: feeds, library checks).

| Caller | Sends | Expects back | Pool and isolation | python-engine kind | Fold |
|---|---|---|---|---|---|
| BI Python items, notebook cells, Python-driven tables and models: `PythonRuns.run` (`server/bi/python`) | kind `run`; params `interface` (`measure`, `column`, `transform`, `visual`, `cell`, `steps`, `profile`), `manifest` (the item: source, entry, packages, inputs, limits), `params`, `limits`; the frames as files (Arrow IPC bytes the BI already ruled and masked as the viewer) | one JSON answer (`kind`, payload, `ms`), a Transform's table as a result file | pool `python`, engine `drishti_engine_python.items:ItemsEngine`, strict, fork | `measure`, `column`, `transform`, `visual`, `cell` (the same five interfaces); `profile`/`steps` have none | pool on the supervisor; the engine kind does not take its input (see below) |
| `about` / `check` of the same item: `PythonRuns.unavailable`, `.check` | kinds `about` (the pinned packages) and `check` (manifest, allowed packages) | the interpreter's versions and sandbox state; a list of problems | pool `python`, `ItemsEngine` | `check` (static check; the engine's takes an approved item, this one takes a manifest being edited) | pool on the supervisor |
| Module Python parts, OLD form (`python.engines`, read with one log line and not extended): `ModulePython`, `ModuleWiring` (`server/modules/host`); a module's engines are named in `engines.python` (or shipped as engine JARs, `engines.jars`) and installed by the engine host, and a `python:` section without `engines:` makes no pool | nothing itself: adds the pool `m-<id>` with the module's engines and its wheels' folder (`site`) and extra `python-path` | the module's engine classes answer whatever kinds they declare | pool `m-<id>`, `PoolSettings.forModule`, from the module's `python:` section | none: module engines are Python classes, not approved code items | pool on the supervisor; the site folder and path reach the worker as its arguments |
| Reactive packs: `PythonRunner` (`compute/reactive`), `ReactiveHostImpl` | kind from the entry, `engine` = the entry class, the entry's id and `businessDate` as params, inputs already read as the viewer (Arrow tables), class (interactive, event or batch), the request's timeout and seed | rows, result tables and meta, reduced by the entry's `reduce` | the pool named by the entry (`spec.pool()`) | none: the entry names a Python class, not an item | pool on the supervisor |
| Fan-out and peers: `FanOut`, `PeerTransport` (`compute/drishti-compute`, package `cluster`) | one parent request cut into `chunk` requests (`parent`, `index`, `of`), local ones to the same `submit`, the rest to peer nodes over HTTP | the chunks gathered in order | the same pool on each node | the chunk's own | stays the kernel's (routing); it asks `ComputeService.submit`, which now asks the supervisor |
| Admin, Compute: `ComputeController`, `ComputeApprovals`, `Environments` | Test = kind `sum` of the sample engine; Build, Approve = the environment's locked libraries; Load = pool statistics | the sample sum; the environment's state; `Pool.stats()` | pool `sample` (any pool for Test) | none | statistics read from the supervisor's `Worker.status()` for process counts; the build and the checks were already `Supervisor.job` |
| Pivot Python functions: `SupervisedPythonClient` (`server/pivot/functions`) | per cell: `start`, `add` (a batch as Arrow IPC bytes), `merge`, `finish` on one function version's worker set | a state as bytes, then one number | `pivot-fn`, warm, standard, one worker set a function version | `function` is per frame and group (start, add, merge, finish inside one call); the pivot core drives them per cell | stays on `SupervisedPythonClient`: the engine's `function` answers one number per group over a whole frame, the pivot core asks per cell and keeps the states in its cache across nodes; bending the engine to that would be a second contract in it |
| Feeds Run now, library checks: `DataFeeds`, `Environments` | a script or probe | exit code and log | `Supervisor.job` | none (not compute) | done in H0 |
| The worker package: `drishti_engine_python/*.py` (the engines repository, `python/worker/src`, listed in its `index.txt`) | the import name code people write against (`drishti_engine_python`, `drishti_pivot`) | n/a | n/a | n/a | one package, started by the framework and by the engine host alike (the `worker` classifier jar of `engines-python`); the worker loop is the package's, the wire and the sandbox are the supervisor's (`channel`, `guard`); pyarrow is required |
| `config/compute/compute.yaml` | read by `ComputeSettings` / `PoolSettings`: pools, workers, mode, isolation, limits | n/a | n/a | the engine's option `pools` is the same vocabulary (KSD O3) | read unchanged; the pool's workers become `WorkerSpec`s (below) |

**Why the engine's kinds do not take these callers' input.** The python engine's requests name an approved item read from the input kind
`platform/code-item@1` and frames resolved in the host's catalogue as the person who asks. Drishti's callers hand the frames as files the BI has
already read and ruled, hand module and reactive Python as engine classes (not items), and ask for kinds (`about`, `steps`, `profile`, a module's own)
the engine does not have. Mapping them would make the engine accept caller-made frames and arbitrary engine classes, which bends it; so the
engine is hosted and asked through its routes for approved items read from the catalogue, and Drishti's callers keep their request shape.

**What folds.** The pools' own process machinery goes: `WorkerProcess` (the `ProcessBuilder`, the JSON-lines reader threads, the control protocol) is
deleted; a pool's worker processes are `Worker`s of the node's one supervisor (`Supervisor.workersFor("compute", ...)`), spoken to over the
supervisor's frames (`drishti_engine_python.worker` on `channel`, the guard first on its path). The pool keeps what the supervisor does not do: the
fair queue (round robin among people, per-class depth and back-pressure answered as `DRS-9203` "busy"), request scratch folders, and result
reading, so every answer is unchanged. **One global cap**: `drishti.python-workers-max` (0: none) is the most Python worker processes on the
node over every pool and every engine (`WorkerCap`, around the supervisor's `Workers`); a start over it is refused in words and a set beyond the
rest is cut down to what is left. Code people write runs strict by default (the pool `python`, or the implicit strict pool the engine makes).

## 10. An engine written in Python: the worker shell

An author who writes Python writes no Java. The engine is still an ordinary engine of section 1: one descriptor, one engine file, one switch in Admin → Engines, a
floor in the engines pool, the API gate, cluster routing, the pins and the same kit. A module names it in `module.yaml` and the host runs it through the **worker shell**;
a standalone engine (outside a module) is a JAR in `lib/engines` that holds the shell and the author's package.

**The parts.**

| Part | Does |
|---|---|
| `WorkerEngine` (`engines-worker`, drishti-engines) | the Java side of every engine written in another language. It reads the descriptor's `worker: <kind>:<module>:<Class>`, asks the host's worker seam (`ctx.workers()`, section 7.4b) for one supervised set of worker processes per pool, and speaks to them only in the wire's frames: a JSON header plus table files (Arrow IPC) in and out. It starts no process itself. |
| `WorkerKinds` | the one table of worker kinds, and the only place that names a language. `python` is the one row; a descriptor naming another kind is refused in words with the kinds there are. A new kind is one row here, one `WorkerSpec.Kind` in the engine API and a frame loop that passes the same kit cases; the shell is not redesigned. A guard test fails on a language name anywhere else in the module. |
| `SuppliedWorkerEngine` | the one generic adapter for a module's Python engines: built by the host from a row of `engines.python` (`id`, `entry`), the descriptor `engines/descriptors/<id>.engine.yaml` and the package's files, which it hands the worker as a map of path to bytes the host has checked against the module's digest. No class is generated. |
| the author's package | a Python package under `python/` of the module (or `engine-code/` of a standalone JAR, with its `index.txt`) whose class subclasses `drishti_engine_python.contract.Engine` (`kinds`, `compute(req, inputs, progress)` returning a `Result`, an optional `health()` that defaults to UP). The worker package itself is the `worker` classifier jar of `engines-python`, the same one the python engine uses. |

**What it keeps from the host.** Inputs arrive as the engine's declared inputs, read by the host as the caller (masks and row rules applied, section 3) and handed to the worker as Arrow files;
the worker has no network (the `standard` sandbox) and never opens the lake. Outputs return as tables and are stored to a lake kind by the host's output store
(`outputs.<name>.store`), so the console and the Sutras read them like any kind. The engine's limits, the pool options (the `PoolSettings` vocabulary of section 9: workers, timeouts, memory)
and `drishti.python-workers-max` apply as for every Python worker. Health is the worker set's state plus the worker's own verdict, asked with the `health` call kind and read without I/O by `health()`.
The memory of the workers is the slice's workers RAM ([MEMORY_AND_STATE.md](MEMORY_AND_STATE.md) section 4).

**How a module ships one.** A module that is written in Python names each engine in `module.yaml` (`engines: { python: [ {id: <engine id>, entry: <package>.<module>:<Class>} ] }`)
and carries its descriptor (`engines/descriptors/<engine id>.engine.yaml`) and settings (`engines/<engine id>.yaml`: inputs, asks, outputs, triggers, access). While the module is on,
the host registers the engines through `SuppliedWorkerEngine`; the settings are read from the module's folder, and a site's `config/engines/<id>.yaml` sits above them. Switching the
module off or removing it removes the engines with it. The module's Python code is identified by one SHA-384 digest (the module id, the `engines` and `python` sections, every file of
the package), which is what a pin and a kit certificate (`engines/<id>.certificate.json`, written by `module kit`) name. A module packed earlier with an engine JAR (`engines.jars`) still loads;
both kinds can be on together, and an engine id shipped by two modules is blocked naming both. The older form, `python.engines` (a pool `m-<id>` run by the kernel), is read with one log line
and not extended. A new module uses `engines.python`.

**The template.** The sample Python module of drishti-modules is the working example and the model for new modules: a pure-Python capital calculation of supplied figures under
a published regulation (standard library only, parameters in a versioned file that cites the paragraph of each value), two engines on the shell that each write a kind of their own, contracts, a pack, Sutras with an Explain grid, a seeded sample data generator, tests and a command-line tool (`python -m <package> capital|explain`). It is labelled **SAMPLE**: its figures are a template's, and a product's capital figure is Drishti Quant's.
In the drishti-modules checkout, `python tools/modgen.py new --id <new_id>_py [--engine-id ...] [--package ...]` copies it, renames the module, the engine ids and the package, regenerates the content and runs the layout and
conformance checks on the copy. The author guide is the `GUIDE.md` in the module's own `docs` folder and the
[MODULE_DEVELOPER_GUIDE](https://github.com/drishti-platform/drishti-modules/blob/main/docs/MODULE_DEVELOPER_GUIDE.md); a Rust worker is a later kind of the same shell.

**Reading from outside the engine.** A script, a notebook or a module's command line (not an engine, which has no network) reads and writes the lake through the server with `drishti_lake.source`
(`connect(...)` then `Lake.table(name)`: `dates`, `latest_date`, `stamp`, `fetch`, `columns`, `scan`, `documents`, `vectors`; `Lake.write`, `Lake.health`). Every read is made as the caller, so masks and row rules apply: over Arrow Flight (switched on with `drishti.engines.flight.enabled`, off as shipped), or, for a worker the host launched on this machine, from the mapped file of a hot date; it holds no cache of its own. An engine does not need Flight, because its inputs are handed over.

**Leased hot files.** A worker engine's input is handed over as the host's own hot file of a date (read in place, not copied) only when the
caller sees all of it: one kind, no row rule, no site `where`, no masked field the file holds, and every node of the engine's node grants
(no grants named, or `all`). Any other caller gets a written copy of their own rows. An input read over several dates (`per: []`) is leased
as one file a date, all dates or none, only when `drishti.engine-lib.lease-several-dates` is `true` (off as shipped; [CONFIGURATION.md](../admin/CONFIGURATION.md)).

## Refusal and failure words

An engine's refusals and failures carry a code of the engine specification (section 11.2). The ones a person meets while operating the host:

| Code | Kind | Words |
|---|---|---|
| `ENG-1016` | REFUSED | an explicit `limits.memory-mb` does not fit the engines' memory pool: the engine is switched off, the words name the size asked and the size left |
| `ENG-1017` | UNAVAILABLE | a lifecycle call did not return within `limits.start-timeout`: the step and the bound are in the words and the instance is `FAILED` |
| `ENG-1018` | REFUSED | a class of the JAR references `System.exit`, `Runtime.exit` or `Runtime.halt`: found at discovery, the JAR is blocked and the classes are named |
| `ENG-5002` | LIMIT | the engine's slice of the engines pool cannot give what the session or request needs, even after the room that can be made was made ([MEMORY_AND_STATE.md](MEMORY_AND_STATE.md) section 3.1): how much was asked, what was given back and what running calls hold are in the words |
| `ENG-5010` | CANCELLED | the request was cancelled before the engine answered, through its call's control |
| `ENG-5011` | TIMED_OUT | the deadline of the request passed before the engine answered |
| `ENG-5020` | REFUSED | a call in a state that does not allow it, for example a second lifecycle transition while one runs |
| `ENG-5023` | REFUSED | the engine is suspended or switching off: the words say which and why |
| `ENG-5025` | UNAVAILABLE | the snapshot is being prepared: its session is opening, with the stage and a retry time (shown by the console as one busy message) |
| `ENG-5026` | UNAVAILABLE | the instance is quarantined because requests did not stop after cancel and interrupt (`limits.stuck-requests`, default 2, or one for 60 s): the stacks are on the card; start it again |
| `ENG-5027` | UNAVAILABLE | the instance is quarantined after an error of the virtual machine in one of its calls: start it again |
| `ENG-7004` | UNAVAILABLE | the sandbox or mode a worker asks for is not offered on this node, so that worker is off in words and others run on |
| `ENG-7005` | UNAVAILABLE | the host has no worker seam, so it starts no worker processes |
| `ENG-9000` | FAILED | the engine threw something other than a refusal and the host reports it as a failure of that call |

### Drop-in and removal

Copy the JAR into `lib/engines` and write its engine file, then restart the node. Remove both to remove the engine; nothing is left behind.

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

# Memory and state

How the server uses memory and where it keeps its temporary state: the heap is read in one place, caches are weighed against it, data that can
be mapped is mapped and shared, and everything temporary lives in one folder of the process's own. How an operator sets the heap and the cache
settings is [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md) section 14; every setting and its default is
[CONFIGURATION.md](../admin/CONFIGURATION.md).

## 1. Principles

Use as little heap as possible. Data that can be mapped is mapped, shared, and held in one copy: the caches, the Arrow data and the mapped files
are shared by the kernel, the modules and the engines. The newest business dates of the lake tables, and a module's own derived files, are
kept as one mapped file per date by the hot memory (section 7); the heap never holds a copy of them. The tiers of data are in [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md) and
VAR_GUIDE.md Part III; they are not restated here.

## 2. The heap is read in one place

`KernelMemory.heapBytes()` is the one read of the largest heap the JVM will use, and `KernelMemory.share(name, fraction)` is a named fraction of
it. `MemoryBudget` asks it; modules and plugins size their caches as a share and never read `Runtime` themselves (guard G7 in
[MICROKERNEL.md](MICROKERNEL.md)). An engine takes its memory from its context, not from here. The heap an operator gives a server depends on
how it is started; the table is OPERATIONS_GUIDE section 14.

## 3. The budget

`drishti.memory.cache-share` (0.35 as shipped) is the share of the heap that every cache in the budget may take together, divided in weighted
pools. Caches are weighed in bytes. When the heap after a collection passes `drishti.memory.squeeze-at` (0.85), the pools with the highest
squeeze order are halved for a minute. A squeeze needs two collections in a row over the line, so one collection that still holds garbage is not
one. Admin → Caches (`GET /api/v1/admin/caches`) lists each cache with its bytes and limit.

### 3.1 The engines pool

Three shares divide the heap: the caches (`cache-share`, 0.35), the requests in flight (`drishti.memory.in-flight-share`, 0.25, given to no
pool) and the engines pool, which is what `squeeze-at` leaves: heap × (0.85 − 0.35 − 0.25), a quarter of the heap as shipped (384 MB at a heap of
1536 MB). The server computes it once (`MemoryBudget.enginesPoolBytes()`) and hands it to the engine host before the engines start.

**A slice for each engine.** Each hosted engine's budget is a slice of the pool, `Budget(floor, ceiling, pool)`:

| The engine file names | Floor (always the engine's own) | Ceiling |
|---|---|---|
| `limits.memory-share` | that fraction of the heap | none, or `limits.memory-mb` when it is also named |
| `limits.memory-mb` alone | that many MB | the same |
| neither | 0.02 of the heap | none |

Within its floor an engine is always given what it reserves. Above it the engine borrows while the pool has room, up to its ceiling. Bytes over
the floor are warm by definition and are the first to be asked back. The shipped files: the risk module's engine has a share of 0.10 and no ceiling of its own
(a floor of 153 MB at a heap of 1536 MB; the engines pool is its limit), counterparty exposure a share of 0.12 and a ceiling of 768 MB.

**The engines' answers.** The answer cache's total (the `engine.answers` pool's share) is split among the engines on by their floors, and the split
always adds up to the total: an engine that holds little takes twice what it holds, and the rest goes to the others by floor, or to every engine on
when none needs it. An answer the cache refused as too heavy counts as demand: the share grows to take it at once, not by doubling each 15 seconds.

**When the shares do not fit.** The floors of the engines that are switched on are added up. Shares that sum over the pool are scaled down in
proportion, and the start log writes the figures. An explicit `memory-mb` that does not fit beside the explicit ones before it (in id order)
leaves its engine off with `ENG-1016`, in words that name the size asked and the room left; lower it or name `limits.memory-share` instead
([ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md) section 3).

**A request that does not fit.** The engine asks for room before it refuses, outside every lock, in this order: (1) its own warm sessions that
no call holds, least recently used first; (2) `Session.trim` on the sessions left; (3) what other engines borrowed over their floors, by the
same two steps; (4) its own pinned sessions that no call holds, the previous date before the newest. Only then is the answer `ENG-5002`, whose
words say what was given back and what running calls hold. A session a call holds is never closed. Pinned dates are kept longest, not always.

**Sessions.** The sessions of an engine weigh at most its ceiling, or the pool when it has none; the least recently used warm session leaves
first. `snapshot.hot` is an upper bound on open business dates; below it the bytes decide. `snapshot.grace-seconds` (default 120, `0` for
none) keeps a date used within it from being closed for `hot` alone; memory wins over the grace, the floor and the ceiling.

**Under pressure.** When the heap stays over `squeeze-at`, the engines give back every byte they borrowed over their floors, the most borrowed
first, before the caches are halved (the squeeze waits for them up to two seconds). A floor, a pinned session and a session a call holds are
never taken. A quarantined engine (`ENG-5027`) is released when its last call ends: its sessions close and its budget leaves the pool.

**The governor.** A ladder above the squeeze: each further reading over the line (at least five seconds apart) climbs one level, each full
minute without one falls one. Level 1 is the squeeze above. Level 2 closes the sessions no call leases, the least recently used first (their
warm state, then the pinned ones, after). Level 3 refuses new session opens for a minute (`ENG-5002`, "memory is short"); open sessions are
served. Level 4 cancels the request that allocated most, and is never reached without a minute at level 3. An engine quarantined by an
out-of-memory error runs level 2 once. The level, when it was entered and the last act are on Admin → Caches (`governor`).

**The request ceiling.** The bytes each engine ask thread has allocated since its call began are read from the JVM's per-thread counter by the host's
watch tick (every 250 ms, on the scheduler that ticks the watchdog; no thread of its own). A request past `drishti.engine-lib.request-alloc-mb`
(0: no ceiling) is cancelled and, when the call leaves without an answer, its caller gets `ENG-5002` with the megabytes (a call that finished with its answer keeps it); level 4 cancels the request with the largest counter in the engine
furthest over its floor by the same counter. A request is entered when its call starts and removed when it ends, so an idle thread is referred to by nothing.

**Answers.** The answers of the engines are kept by `engine.answers` in the cache budget, one answer cache for each engine, together within that
pool's share and split by the engines' floors; an engine that is switched off keeps a share of zero. Its entries, bytes, hits and misses are
on Admin → Caches. Answers over the spill threshold are read in place from a mapped file (section 4).

**Where an operator sees it.** Admin → Caches draws a table of the slices below the pools: each engine's floor, ceiling (`pool` when it has
none), use, loan and workers RAM, and the engines pool among the pools. Admin → Engines draws the engine's budget pill
([ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md) section 21). The JSON of `GET /api/v1/admin/caches` carries `enginesPoolBytes`, `inFlightShare`
and the pool's `slices`. An engine sees only its own budget ([ENGINE_DEVELOPER_GUIDE.md](../guides/ENGINE_DEVELOPER_GUIDE.md) section 7).

## 4. Mapped memory and pinned bytes

A file is mapped only in `FileMaps` (guard G7). The kept images of an engine are mapped outside the heap. After an engine is switched off, what
a running call holds stays mapped and shows as `pinnedBytes` until that call ends ([ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md) section 7.3).
An engine's own bounds are its slice (section 3.1) and `limits.disk-gb` (the engine file, ENGINES_IN_DRISHTI section 3).

**The workers' RAM.** An engine's worker processes (`ctx.workers()`, the node's one supervisor) live outside the heap and outside the slice; the slice's
`workersRamBytes` is what they may hold (the largest number of processes times each one's memory limit, summed over the engine's worker sets), shown
as the Workers RAM column of Admin -> Caches and in the engine's budget view. The workers end with the engine's generation.

**The spilled answers.** A final answer whose heap weight is at least `drishti.engine-lib.answers-spill-kb` (default 8 KB; 0: never) is
written once to `<data>/engines/<id>/answers/<2 hex>/<40 hex>.ans` and its tables are read in place from the mapping of that file; only their
handles (`512 + 96 x columns` bytes) stay on the heap, so a date's answer is counted a few KB instead of megabytes of `double[]` and `String`. The
mapping is the JDK's (`KeptImages.Mapper.JDK`) and is never released by a call: it goes when the last table reading it is collected, and the file is
deleted when its entry leaves the cache (a purge, an eviction, a refusal). The folder is emptied at the host's start and close. The mapped bytes have
their own bound, `drishti.engine-lib.answers-mapped-mb` (not set: 13 times `answers-mb`, at most a quarter of the free space of the data folder's disk at the start, never under 1024; disk and page cache, never heap), shared among the engines like the heap
share, and at most 16,384 spilled answers an engine; the pool `engines.answers.mapped` shows them in the budget's off-heap list and Admin -> Caches
lists `mappedBytes`, `mappedEntries` and `spillFailures` per engine (a file that could not be written leaves the answer on the heap, counted).

**The engines' table files.** An engine that hands frames to a worker (the python engine) writes and reads Arrow IPC files in its work folder through
`EngineContext.tableFiles()`. The bytes are Arrow buffers, direct memory outside the heap, children of the process's one Arrow root, and each call
reserves `max(16 MB, 65,536 x columns x 64 bytes)` (a 20-column frame: 80 MB) on ONE budget the host names, `drishti.engine-lib.table-files-mb` (default
256; a part of the Arrow exchange budget `DRISHTI_ARROW_EXCHANGE_MB`), never on an instance's heap slice. A call the budget cannot hold is `ENG-5002` in words;
the pool `engines.tablefiles` shows the held bytes in the budget's off-heap list; the files and the buffers are gone when the call ends.

## 5. The search index

Which kinds of a Delta, Iceberg or file connector are searched is one rule (`SearchScope`):

1. `layout.<kind>.search: true|false` decides the kind when present;
2. else a non-empty `layout.<kind>.type-ahead` indexes it, and the columns' words join its entries;
3. else a kind with neither key is indexed, unless the connector names such a key for some kind (its layout then lists what is searched) or the
   kind is a bulk kind by name (`result-vector`, `scenario-values`, `profile-path`, `trade-valuation`, `regulatory-capital-sensitivity`,
   `position-input`), which is read by its keys and never searched by name.

An entry keeps the kind, the id, a title that differs from the id and its own subtitle words. The index's bytes are on Admin → Caches as
`searchIndexBytes`. The how-to is DATA_GUIDE "Which kinds are searched".

A server holds no data it has not been asked for: the search index is built from ids (a demo connector's as its kinds load), and the columns of a promoted
kind and a demo kind's documents are read on the first search, scan or fetch of that kind, into the budgeted column cache.

## 6. Temp folders

Nothing uses the machine's temp folder. The base is `drishti.tmp-dir`, else `DRISHTI_TMP_DIR`, else `<data dir>/tmp/server`. The server keeps a
per-process folder `drishti-<pid>` under it and removes it at a clean stop. The folders of dead processes are listed in Health and never
removed. Child processes inherit the folder through `TMPDIR`, `TEMP` and `TMP`; JavaCPP's cache is `<base>/javacpp`; the command-line tools use
`<data>/tmp/cli`. Stale native-library copies in the base are removed at start. The settings are in
[CONFIGURATION.md](../admin/CONFIGURATION.md); the guards are in [MICROKERNEL.md](MICROKERNEL.md) section 6.

## 7. The hot memory

The hot memory is the one service, on every node, that keeps the newest business dates ready: one file per (target, date), mapped into memory, read
by screens, risk measures and Python workers without a trip to the lake. It is the design home of the subject. An operator's view, the tier table,
the commands, the walk-through and the troubleshooting are [OPERATIONS_GUIDE.md section 7.7](../guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates);
every `drishti.hot.*` setting with its default is [CONFIGURATION.md](../admin/CONFIGURATION.md#hot-memory-drishtihot); the source plugin that fills it
is in [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md) section 13.

```
 load ready / clock (warmup.at) / every freshness.interval / admin
            |
            v      warm(target, newest N held dates)          single-flight per (target, date, variant)
 +--------------------------- HotMemory (one per node) ---------------------------+
 |  targets   window roll (newest first, pins)   budgets (RAM, disk)   leases   audit |
 |   RESIDENT  newest K held dates + pins   mapped, pre-touched, locked if allowed  |  the SAME file
 |   MAPPED    next N-K dates + pins        mapped read-only                        |  under <hot.dir>
 |   COLD      the rest                     no file: read through the lake          |
 +-----------|------------------------------------------|--------------------------+
             | source entries (arrow-day-1)             | derived entries (module builders)
             v                                          v
      the one source plugin > Lake read API > Delta | Iceberg | files | PostgreSQL | Aerospike  (read only)
```

### 7.1 One interface, three tiers

A module declares a **target** (a `HotSpec` with a `HotBuilder`) and asks the service for a **lease** on (target, date); it receives views over the
mapping and a stamp (as-of, refreshed-at, checked-at, inputs digest) and cannot see or choose the tier. The administrator's calls (pin, unpin,
schedule, delete, status, health) are the same interface. Every engine's own results and every lake table use it alike.

- **A tier is a state of one file.** Resident is the mapping pre-touched and, where the system allows, locked in RAM; mapped is the same mapping, whose
  pages the operating system keeps or drops; cold is no file. A move between them copies nothing. A copy into the Java heap, or into a second off-heap
  buffer, is never made: it would double the memory during the copy, could not be shared with a Python worker and would lose the page-cache file across a restart.
- **The window is counted in dates the table holds.** Over those dates, newest first, the newest `resident-dates` (K, 5) are resident, the next up to
  `window-dates` (N, 15) are mapped and the rest are cold, so a weekend or a holiday never takes a slot. A pin names a tier for a date and puts it outside the roll
  and the clean-up.
- **Two kinds of entry, one life cycle.** *Source entries* are a table's date as an Arrow IPC file (`arrow-day-1`: uncompressed, each column buffer
  mapped on its own, so a date is never refused for its total size; only a column whose buffer is over 1.9 GB reads cold; vectors are fixed-size lists of the
  type the table holds). *Derived entries* are a module's file built from the same inputs by its builder; the module keeps its format and its numbers, and the
  framework owns the folder, the window, the tiers, the clean-up and the delete. The key is (target, date, variant): a reporting currency's or a shard's book is a variant of its date.
- **Cold is always correct.** A table with deletes, an effective table, a time-travel read and a memory lake answer cold by design; a failed or
  refused build serves the date cold and degrades health. A request never fails for the lack of a hot file.

### 7.2 Warm-up, freshness, swap

- **Warm-up** runs at `warmup.at` (06:00 in the business calendar's zone, with up to 60 s of random delay per node so the stores are not hit at once),
  when a table's load is ready (`warmup.after-load`), once after a start and at once when the day's run was missed. Every trigger ends in the same
  single-flight build per (target, date, variant), so a second trigger does nothing and a request that arrives while a date builds waits for it.
- **Freshness.** The one version watcher of the lake source plugin is the only code that asks a store for versions. Every `freshness.interval` (15 minutes) and on every
  load-ready event the entries' day stamps are compared with it; only a changed (target, date) is rebuilt. An engine's answer is accurate within that interval and is not real time.
- **A swap is atomic.** A build writes `building/<uuid>.part`, forces it to disk, renames it and publishes it with one reference swap; a request in flight finishes on the old
  entry. A crash leaves only `.part` files and start-up deletes exactly those. The name of a file carries the SHA-256 of its inputs digest, so a file is reused only for exactly
  that digest: a restart reuses what is still true (each node finds its own files again) and rebuilds what changed.
- **Live screens.** A rebuilt date publishes one `hot.refreshed` event; the live layer turns it into one notice per board, report or alert that reads the table, which re-answers
  for that date only, under the live-redraw limits.

### 7.3 Leases, clean-up, isolation

- **A read is a lease** held by the request's reader scope (a streamed answer's scope ends with the stream). A leased file is never unmapped or deleted; a retired or deleted
  entry is released by its last reader, never by a timer. `strict-scopes` refuses a read made outside any scope.
- **Clean-up never reaches the lake.** Every delete is the one guarded function of `HotPaths`, which resolves the real path and refuses anything not strictly under
  `drishti.hot.dir`; the folder may not be, hold or lie inside a lake root, the data tmp folder or the id-map folder (the server refuses to start). The service holds no table writer.
  The sweep removes stale parts, superseded files, files of dates outside the window older than the grace (1 day) and, over the disk budget, the least recently used file that is neither pinned nor leased.
- **Session isolation.** A hot file holds unfiltered data keyed by (module, target, date, digest); no user, role or mask is part of a key. Visibility is applied per request above the lease.
- **Bulk reads and hand-over.** `SourcePlugin.bulk` answers `columns` and `vectors` of a date from mapped views when the date is hot, and from the default read otherwise (the same values; a parity test per store compares
  them). A worker process is handed the mapped file only when the host launched it on this machine and the date is hot; otherwise it gets a Flight ticket served as the caller
  ([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)).
- **Cluster.** Hot files are node-local: each node warms, checks and cleans its own shard's entries; nothing hot is shared or copied between nodes.

### 7.4 Budgets and health

The hot memory is a part of the budget, not beside it: the resident bytes are capped by `resident.max-mb` (above it the oldest unpinned resident date goes back to mapped) and the
disk by `disk.max-gb` and `disk.min-free-pct`; all are off the Java heap and are shown with the other pools on Admin → Caches → Hot memory (`GET /api/v1/admin/hot/budgets`).
Health is UP when every enabled target has its window warm and checked within two intervals, DEGRADED with the reasons in words, and DOWN only when the hot folder is unusable; it never stops the start
and reads still go cold. The older per-module hot-file settings are read through a mapping table, listed in CONFIGURATION.md.

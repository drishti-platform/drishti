<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b memory and speed review: the whole platform (Fable, 2026-11-30 14:42 EST)

Analysis only. Read-only (greps, `git show`, logs on disk): no build, no server, no test, no checkout; nothing written but this file.
Code read: Drishti `i9a/c20` `24c2b32520` (worktree `i9a-c20`, the drill commit), drishti-risk `4d7002b` (`risk-rel-020`), drishti-engine
`fa6184b` (`i9b-a`), drishti-engines `fd31790` (`i9b-k`), drishti-lake `452324f` (`i9b-d`), drishti-elements `338dace` (`er-elements`),
drishti-rachana `i9/rachana-1.2` `47b406b5` (by `git show`). Evidence: `~/drishti-bench-scratch/logs/i9a/build6..8` (speed JSONs,
`kept/*server.log`, `3-it.log`, `live-failures.log`). Read with `I9A_HEAP_REVIEW.md` (R), `I9B_HEAP_PLAN.md` (P, decisions D1 to D7) and
`I9B_MICROKERNEL_REVIEW.md` (K). This review adds to P; it does not reopen its decisions.

Paths: `DH` = Drishti `kernel/drishti-engine-host/src/main/java/com/ash/drishti/enginehost`, `EH` = drishti-engine
`java/engine-host/src/main/java/com/ash/engine/host`, `RM` = drishti-risk `java/risk-engine-market/src/main/java/com/ash/risk/market/engine`,
`RC` = `java/risk-engine-ccr/src/main/java/com/ash/risk/ccr/engine`, `BK` = Drishti `modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking`,
`DP` = `plugins/drishti-plugin-delta/src/main/java/com/ash/drishti/plugin/delta`, `EL` = drishti-elements `elements`.

**Confidence words.** *Measured*: a number in a log or a speed JSON. *Code*: read in the source, sizes derived from it. *Estimate*: my
arithmetic with no run behind it; every estimate has a row in section 2 saying what proves it. All speed figures of build8 were taken
while other heavy jobs ran (inner p50 44 ms against 15 ms in build7 on the same code path): ratios are usable, absolute bars are not.

## 0. What the evidence says, in five lines

1. **The engine budgets count permission, not heap.** build8: market-risk refused a 140.2 MB book with "733.8 MB of 768.0 MB are held"
   while its card showed 52.8 to 66.0 MB of session heap (*measured*). The 734 MB is build reservations never given back (finding 1).
2. **The caches are not what fills the heap.** At the squeeze of the exposure speed server the heap used was 1,455 MB and every cache
   in the budget together held 78 MB (*measured*, `heap_first_85.caches`). The rest is unpooled: path vectors, document trees, the
   type-ahead index, strings.
3. **RSS is far above the heap.** VaR-only server, `-Xmx1536m`: heap after a collection 228 MB, RSS 1,843 MB at start and 2,290 MB at
   the end; the same server restarted on its kept images: 1,272 MB (*measured*, build7 and build8). Nobody has split the difference.
4. **A warm engine answer costs four times the in-tree one and none of it is the engine.** Inner headline: 8 host asks, 0 misses,
   15 ms against 4 ms (*measured*, build7). The time is in the host's per-ask steps and the module's row maps (finding 6).
5. **State is kept by count, not by cost.** `hot: 1` closes the newest date when the date before is asked; in-tree kept 10 mapped dates.
   A mapped date costs about 53 MB of heap at 10,000 positions (*measured*): the count is the wrong unit (section 3).

## 1. Ranked opportunities

Gain: heap = live heap after a collection unless it says peak, transient or RSS. "P" = already in the heap plan (kept here for rank).
Release: where it fits; i9b rows are small or already designed. Model: who builds it.

| # | Opportunity | Evidence | Expected gain (how estimated) | Risk | Proof | Release | Model |
|---|---|---|---|---|---|---|---|
| 1 | **market-risk: give the build reservation back.** A book reserves 16 MB + 16 B x scenarios x rows and keeps it for the session, although the heap book is closed once the image is written; a found image reserves the same | `RM/MarketSession.java:431-445` (reserve, `holds.add`), `:460-468` (heap book closed after the write), `:650` (released only at close); `MemoryBudget.Reservation.resize` exists and is not called. 16 MB + 16 x 509 x 15,986 = 140.2 MB: the refused figure exactly. `build8/3-it.log:984-1031`, four RiskSideBySideTest errors, DRS-1022 | Budget held 734 MB -> about 70 MB (the card's own `memoryBytes`, *measured*); two dates x five currencies fit a 128 MB slice; the 503s go. At 1M positions the kept permission per book falls from 8 GB to the skeleton. ccr already does this (`RC/CcrSession.java:433-447`) | Low: accounting only; no figure can move | RiskSideBySideTest green at 768 MB and with `memory-mb: 192`; `Budget.peak` on the card; a unit case: reserve, build, resize, a second session of a found image reserves nothing | **i9b, first** | Opus, 0.5 d |
| 2 | **Engine state by bytes, with warm state that yields** (section 3): pinned newest and previous date, more dates while the slice has room; under pressure the host closes the least recently used unpinned session or book (its kept image stays) before any refusal | `EH/Sessions.java:36-40, 478` (count only); `EH/Budget.java:45-49` (refuses, asks nobody to yield); `config/engines/market-risk.yaml` `hot: 1` against in-tree `var.yaml:32` `hot-dates: 10`; build8 `market_risk_two_dates_warm`: one date ready after 120 s | First ask of the date before: a book build (2 to 3 s: `open_in_tree_ms` 1,808 to 3,122) becomes a map (71 to 333 ms: PreparedDateTest `first_ask_after_ready_ms`, `first_ask_after_restart_ms`). "Why it moved", explain.xlsx and the report run stop building on a click. Heap cost: about 53 MB a warm date, 13 MB a further viewer (*measured*) | Medium: closing a session beside running asks is K's D1 (unmap under a reader); D1 lands first | PreparedDateTest gains `first_ask_previous_date_ms` at most 500; a fault case: budget full, an ask of a third date answers and the card shows one session yielded, no ENG-5002 | i9b (with MH step 6 and A6) | Fable design, Opus build, 3 d |
| 3 | **P: Z1, path vectors as one host-owned mapped file** (lanes ZA, ZH, ZC) | P finding 1: `[D` 194 MB in 113,155 arrays; build7 exposure JSON: ccr `memoryBytes` 207 MB, `[D` 188 MB | Heap -190 MB a ccr session here; ccr slice 768 -> about 64 MB; viewers 2 -> 8 | As P | H-T1, H-T2, H-T6 | i9b | Opus |
| 4 | **Document trees read whole at start and on the engine path.** No pool sees them | build7 histogram at the squeeze: `LinkedHashMap$Entry` 119 MB (3.1 M), `DataNode$Val` 38 MB (2.5 M), `HashMap$Node[]` 38 MB, `LinkedHashMap` 23 MB, and their share of `[B` 384 MB and `String` 88 MB. Readers: `BK/exposure/ExposureLoader.java:463-473` (valuations as documents), `S/enginehost/RouterKindData.java:92-141`, derived pages (`DerivedSourcePlugin.java:96, 786`; "trade-pages built in 87.6 s" under pressure, 4.0 s without: R section 0, build8 log) | Peak at start -200 to -400 MB at 15,000 trades (*estimate*: the four tree classes are 218 MB before their strings); grows with trades, so it decides 100,000 positions | Medium: member order and blank-against-null must hold (P 2.4) | M3 names the owner first; then H-T7 and the histogram at ready: `DataNode$Val` under 200,000 | i9b: A4 (lane ZV) and B5; derived pages by columns: i9c | Opus |
| 5 | **The type-ahead index holds every id of every kind on the heap, twice** (the per-kind lists and the sorted index), vector and row kinds included | `DP/DeltaSourcePlugin.java:1180-1209` (`listed` and `index.replaceAll`), `kernel/drishti-api/.../api/HitIndex.java:36-42` (hit, lower-cased id, lower-cased text); histogram: 321,230 each of `EntityHit`, `EntityRef`, `HitIndex$Entry` = 23 MB before their strings; a count that size on this lake points at the 112,381 exposure-path rows (the kinds were not traced: M3) | -60 to -100 MB here (*estimate*: three objects and about four strings an entry, 250 to 300 B); at 1M positions with 24 grid dates it would be gigabytes | Low: a kind stops suggesting ids; say which per kind | Histogram: `EntityHit` under 60,000; type-ahead browser tests unchanged for trades, counterparties, books | i9b: `type-ahead: off` for kinds with a vector column or no title; later: search the mapped id map instead of a heap copy | Sonnet, 1 d |
| 6 | **The host's cost per warm ask, and eight asks a headline** | build7: `inner_asks_per` 8.0, `inner_misses_per` 0.0, p50 15 ms against 4. Each cached ask runs: parameters, visibility, a UUID, the request hash, the stamps of every input (`DH/LakeInputs.java:198-211`), the output gate over every table (`DH/OutputGate.java:43-86`), an audit record (`DH/HostedEngine.java:722`); then the module turns tables into one `LinkedHashMap` a row (`BK/exposure/ExposureEnginePath.java:1985-1999`; `BK/var/VarEngineHeadline.java:51-52` does it to all 1,106 node rows to pick one hierarchy) | p50 15 -> 5 to 7 ms (*estimate*: 8 x about 1.4 ms; a stamp kept per session key until `onMoved`, the headline kept as one shaped value under the stamp (`HostedEngine.java:596` has the place), one audit line a request); garbage a request about -70% | Medium: a stamp memo that misses a moved input serves an old answer: it must be cleared by the same signal that marks a session stale | A stage timer on a warm ask first (section 2, M6); then the speed bars `inner_p50` at most 2 x in-tree, asks per headline at most 2 | i9b: stamp memo, shaped headline, audit; columns read in place (R's B6): i9c | Opus, 3 d |
| 7 | **P: one ledger, engine memory as a share** (A6 in MH step 6), widened: the ledger also lists what is outside the heap (mapped images, input files, python workers) as node RAM | R: permissions of about 2.8 GB on a 1.5 GB heap; `DH/HostedEngine.java:434` (a quarter of the heap each); python `memory-mb: 6144` x `workers-max: 4` (`python.engine.yaml:49-50`) in no ledger | No bytes by itself; it is what makes 1, 2 and the 1024m bar checkable at start | Low | H-T8; Admin, Caches shows heap slices and a mapped/RAM column | i9b | Opus |
| 8 | **RSS: find the 1.0 to 1.6 GB between heap and RSS, then let the JVM give memory back** | 0 line 3; `tools/javacmd.py:84-112`: direct memory capped at 256 MB, native trim every 60 s, NMT summary already on; no `-Xms`, no periodic collection, no free-ratio flags anywhere (grep) | RSS -400 to -700 MB an idle node (*estimate*: committed heap following 228 MB live with 30% room instead of staying where the start burst left it); three nodes on one machine: 1.2 to 2 GB | Low to medium: a periodic collection costs CPU; re-growing the heap costs milliseconds on a burst | M7 first; then RSS at ready and after 10 idle minutes in both speed JSONs, bar: at most heap after collection + 600 MB | measure i9b; flags in the launcher i9b if M7 agrees | Sonnet |
| 9 | **Repeated strings outside the Lake's columns** | histogram: `String` 3.87 M (88 MB), `[B` 3.99 M (384 MB); the Lake's `ColumnBlock` shares repeats (P finding 3), documents and hits do not | -50 to -150 MB if values repeat as desk, currency and status do (*estimate*); G1's string deduplication is a launcher flag, no code | Low (a little collector CPU) | M8: one run with the flag and its statistics line; keep it only if it frees more than 50 MB | i9b (measure, then flag) | Sonnet |
| 10 | **Start-up: one thing at a time** (R's A7): the two engines' prepares, derived pages and the home snapshot all read the same tables at once | start 27.8 s (build7) against 44.5 s (build8, loaded); R section 0: first squeeze 9 s after start, before any ask; three kept logs of build8 still show a squeeze line at start | Peak transient at start about halved, -200 to -300 MB (*estimate*); readiness time steadier | Low to medium: ready a few seconds later on a quiet machine | `heap_first_85` "none" in every kept server log; `server_start_ms` recorded beside it | i9b | Sonnet |
| 11 | **P: host columns shared by sessions** (Z2a) | P 2.2; `connector.columns` 43.6 MB of 76 | -10 to -30 MB at 10K; the API step is the point | Low | H-T4 | i9b | Opus |
| 12 | **Cluster: one kept image and one input file for all members** (section 4) | `S/enginehost/EngineKeptImages.java:30`: `<data>/engines/<id>/kept`, a folder per node; PreparedDateTest `kept_bytes` 86 MB; Z1 adds 180 MB a date; three nodes prepare the same date at the same `quiet: 5s` | Two of three builds a date and engine saved (2 to 3 s VaR book, about 10 s path read); on the owner's one-machine stack the page cache holds one copy, not three: about -530 MB RSS in all (*estimate*: 2 x 266 MB) | Medium: a build lock on shared storage; Windows cannot delete a mapped file (P 2.1 already never replaces) | Three-node log: one "built", two "mapped" a date; RSS sum of the three | design in i9b beside Z1 (its key has no node in it), build i9c | Fable design, Opus |
| 13 | **Prepared index answers are heap and grow with positions** | PreparedDateTest: `engines.answers` 18.8 MB for 8 entries at 10,000 positions; `BK/var/EngineScopeBook.java:36-64` builds maps over them; pool share 51 MB (`cache_end.max_mb`) | Nothing at 10K; at 100,000 the eight would be about 180 MB against 51: evicted and rebuilt on every headline (*estimate*, linear). Fix: the index tables in the kept image, the host book over views | Medium | M9 (100,000-position run): `engines.answers` bytes and evictions | i9c | Opus |
| 14 | **P: market-risk builds from the mapped view** (ZK) | `RM/MarketSession.java:431`; 97 MB at 10K, 8 GB at 1M (*code*) | Transient -97 MB at 10K | Medium (reduction order: goldens) | D7: only if M9 shows it | i9c | Opus |
| 15 | **SIMM on the engine route: 19 ms against 6 ms** (accepted for i9a) | build7 exposure JSON: `simm_p50` 19 against 6, `simm_engine_asks_per` 4.03, misses 1.02 a set | 19 -> about 8 ms (*estimate*): the same per-ask steps as 6, four times a set; shape each set from the one bank answer i9a now asks | Low | `simm_p50_ms_engine` at most 2 x in-tree; asks per set at most 1 | i9b, inside 6 | Opus |
| 16 | **Lake read path allocates a fresh array a page and a `double[]` a vector row** | drishti-lake `java/lake-io/.../io/PageCodec.java:32, 52`, `Lz4Pages.java:58, 73`, `NativeCodecs.java:154-181`; candidates for P's unexplained 560 MB transient | Transient -100 to -300 MB during a date read, read time -20 to -30% (*estimate*: less collector work) by reusing buffers a reader thread and writing fixed-width vectors straight to the Z1 file | Medium: Delta compliance tests must not move | M1 names the classes first | Lake 0.9.4 (i9c) | Opus |
| 17 | **Elements: an Arrow page is turned back into arrays of cells** | `EL/drishti-data/src/drishti_rdp-wire.js:69-89` (`page.values.push(fields.map(...))`), `:116` (Arrow as base64 inside JSON on the bridge); `drishti_sources.js:173-197` already serves an Arrow table as row views | Browser heap for a 100,000 x 20 page: about 50 to 80 MB of boxed cells -> about 16 MB of buffers (*estimate*); decode time about halved; one way instead of two | Medium: PROTOCOL 5.1's page shape has readers (grid, Rachana runtime) | M10: a heap snapshot and a decode timer on one large page, before and after | i9c (Elements 3.5 with Rachana 1.2) | Opus |
| 18 | **Console pages load about 2.6 MB of script on every navigation, in order, unminified** | `drishti-console/web/templates/base.html:38-90`: echarts.min.js, `drishti_chart.js` 306 KB, `drishti_grid.js` 574 KB, `drishti_core.js` 237 KB, inputs, insight and 12 more on every page; compression and immutable caching are already right (`core/app.py:327, 703`) | 100 to 250 ms of script evaluation a cold navigation and 15 to 30 MB of JS heap a tab (*estimate*); fix: minified builds, the chart and ECharts loaded when the first chart element appears | Medium: the template states "no deferred or module scripts"; load order is relied on | M10: a performance trace of Home and one grid page | i9c | Sonnet |
| 19 | **Rachana bundles** | `python/src/drishti_rachana/bundle/rachana.runtime.js` 2.13 MB, `rachana.tools.js` 2.26 MB, vendored `drishti-elements.js` 3.18 MB as one file | 1 to 2 MB less to parse on a rendered page, 150 to 300 ms (*estimate*): tools only in Studio, minified output, Elements by part | Low to medium | M10; `BenchMain` (rachana-js) for compile and render milliseconds | i9c (Rachana 1.2) | Sonnet |
| 20 | **Console proxy decodes and re-encodes JSON it does not change** | `drishti-console/core/backend.py:141, 170, 176` (`r.json()`), `core/arrow_answer.py:75` (`json.loads` then `JSONResponse`); the raw path exists (`backend.py:141`, `:222`) | 2 to 10 ms a megabyte of JSON and a transient of several times the body in each worker (*estimate*) | Low where the route adds nothing; routes that mask or merge keep the decode | M11: time Home and one tree page by stage | i9c | Sonnet |
| 21 | **Python engine: a frame file written a request** | drishti-engines `python/pool/.../PythonSession.java:203-240` (`FrameFiles.write` to the request's scratch); the worker maps it (`python/worker/src/engine_python/contract.py:114`) | A write of rows x columns saved a request (1M x 10 numbers: 80 MB, 0.3 to 0.5 s, *estimate*); one page-cache copy for all workers: the Z1 file mechanism, keyed by table version | Medium: visibility (a file per row-rule signature or an index) | Request time with a 1M-row frame, before and after | i9c | Opus |
| 22 | **Class-data sharing for the product launch, not only the tests** | `tools/drillkit/server_cds.py`: 9.4 s -> 6.9 s idle start (*measured* there); 34,378 classes loaded (histogram) | Start about -25%; on one machine the three nodes share the archive's pages, about -50 to -80 MB each (*estimate*) | Low: `java` only, works on Windows; the archive is rebuilt a release | `server_start_ms`; NMT class row | i9c | Sonnet |
| 23 | **Parquet footers kept as objects** | histogram: `IntColumnChunkMetaData` 39,769, `IndexReference` 78,470, `BinaryStatistics` 35,045 | -10 to -20 MB here, more with files x columns (*estimate*): keep the statistics pruning reads, drop the rest | Low | Histogram | later (Lake) | Sonnet |
| 24 | **Loader heap default 4 GB** | `tools/storeload.py:175`; the loader is memory bounded and reports its own peak (`lake-load/.../Loader.java:50, 621`) | -2 to -3 GB of permission a load on a node that also serves (*estimate*, until the reported peaks are read) | Low | The load report's peak after collection at 10K and 100K | i9c | Sonnet |
| 25 | **Platform engines on views** (query, indicators, genomics-workbench read `Batch` copies and hold rows on the heap) | drishti-engines `engine-query/.../exec/Executor.java:262, 324`, `engine-indicators/.../IndicatorsEngine.java:57-60`, `engine-genomics-workbench/.../GenomicsEngine.java:69-71` | Small today (their tables are small); needed for the 0.2 removal of `Batch` | Low | The kit's `views` law | with API 0.2 | Sonnet |
| 26 | **In-tree tiers still open beside the engine in side-by-side servers** | P finding 8: `exposure.trade-paths` 256.7 MB of `[D` in `side-by-side-ccr` | -257 MB in those servers; none in a product install on the engine route | Release decision (R's B9) | Histogram of that server | when the rollback window closes | - |

Already fixed in i9a and not ranked: the catalogue's sample stops at 1,000 documents (`KindSources.java:90, 716-725`); Home asks held
dates only; SIMM's netting sets in one ask; the report run reads stored records; the var-history churn at the seed.

## 2. Measure first

Nothing below needs new product code except M6's timer. One heavy run can carry M1, M2, M7, M8 together.

| # | What | How | Decides |
|---|---|---|---|
| M1 | The classes of the 560 MB transient (P's M1) | `GC.class_histogram -all` and a 20 s allocation sample at the first squeeze | order of 4 and 16; whether 1024m is reachable |
| M2 | Peak live heap, on green runs too (P's M2) | `heapAfterCollectionPeakBytes` into both speed JSONs | the H-T1 bar; the shares of section 3 |
| M3 | Who owns `[B` and the document trees (P's M3) | one heap dump of the engine-only server at ready, dominators | 4, 5, 9: which is largest |
| M6 | Where a warm ask's milliseconds go | a per-stage timer around `HostedEngine.doAsk` and the module's shaping, 200 warm headlines, quiet machine | 6 and 15: which of stamp, gate, audit, row maps to fix first |
| M7 | The RSS split | `jcmd VM.native_memory summary` (NMT is on) at ready and after 10 idle minutes, beside `rss_mb_*` | 8 and 22; whether mapped images or committed heap is the gap |
| M8 | String repeats | one run with G1 string deduplication and its statistics | 9 |
| M9 | 100,000 positions, one date | the existing speed check with `-Dspeed.positions=100000`, histogram and cache report kept | 13, 14 (D7), the shares at size |
| M10 | Browser cost | a performance trace and a heap snapshot: Home, one grid page, one large Arrow page | 17, 18, 19 |
| M11 | Console stage times | timing by stage on Home and a tree page | 20 |
| M12 | Three nodes | from three server logs: builds a date and engine, RSS a node | 12 |

**Must be measured before any code:** 4 (owner unknown), 6, 8, 9, 13, 16 to 20. **Can be built now from the evidence in hand:** 1, 2
(design), 3, 5, 7, 10, 11.

## 3. Engine state policy

The rule for every engine: **state is welcome when it is mapped; the unit is bytes, not dates; warm state is a loan.** Four parts.

1. **Pinned set.** What a user must never wait for. It is prepared at start and after a data version, and it is the last to yield.
2. **Warm set.** Anything else recently used, kept while the engine's slice has room, least recently used first out.
3. **Kept images.** What a build produced, on disk under the host's kept folder, least recently used beyond `disk-gb`. Closing a
   session never deletes its image: reopening is a map. A build reserves heap only while it builds (finding 1).
4. **Yield before refuse.** When a reservation does not fit, the host first closes warm sessions and books of that engine (oldest
   first), then asks other engines' warm sets, and only then refuses. A pinned item yields last and is prepared again when room returns.

| Engine | Pinned | Warm (yields) | Kept image | Viewers | Slice of the heap (floor) | Basis |
|---|---|---|---|---|---|---|
| market-risk | newest date and the date before: reporting-currency book at the configured window, the four prepares | further dates; other currencies' books (built at first ask, image kept); matured and override books | every book, `disk-gb` 20; the index tables too after 13 | 8 a date (13 MB each, *measured*) | 0.10 (128 MB) | 52.8 MB a date, 66.0 MB with a second viewer at 10K (*measured*); needs finding 1 first |
| ccr | newest date: tree, bank, SIMM collect and post | the date before (opened on first ask, kept while there is room); candidate what-if books | the exposure book (4.1 MB); paths in the host's Z1 file, not the engine's | 2 until Z1, then 8 | today 0.50 (768 MB) because of the paths; after Z1 0.06 (64 MB) | 207 MB a session today (*measured*), skeleton after Z1 (P) |
| query | nothing | nothing (`memoryBytes` 0); its answers live in the host's answer cache | none | - | 0.05 as a ceiling on one request's transient | `QuerySession.java:88` |
| capacity | nothing | nothing | none | - | 0.01 | `CapacitySession.java:66` |
| indicators | nothing | the latest table's rows (262 KB + rows); yields whole, cheap to read again | none | shared | 0.02 | `IndicatorsSession.java:73` |
| genomics-workbench | nothing | a cohort's rows, closed after 15 idle minutes | none now; a matrix image if M9-style runs show a build over a second | per viewer | 0.05 | `GenomicsEngine.java:69` |
| python | `workers-min` processes (default 0) | idle workers stop after 300 s | frame files by table version (21) | - | no heap slice: workers x `memory-mb` goes in the ledger's RAM column | `python.engine.yaml:48-54` |
| in-tree VaR and exposure (rollback route) | on the engine route: nothing opens (i9a's A1, A2) | on the in-tree route: their own `hot-dates` 10, mapped | their hot files | - | not sized beside the engines | `var.yaml:32`, `exposure.yaml:36` |
| pivot, mr-cube, sensitivities, simm, frtb-sa, flight, dataload, memory-lake | not examined here | - | - | - | each gets a slice in the same ledger | `config/engines/*.yaml` exist; state not read |

**Sizing the slices on `-Xmx1024m` after Z1 (proposal, to be checked by M2 and M9):** caches 0.35 (358 MB; they used 78 MB at the squeeze),
market-risk 0.10, ccr 0.06, the other engines 0.08 together, requests and loads in flight 0.25, free room under the 85% line 0.16.
The start check (P 2.5) refuses the engine that does not fit and says so; it never sums past 0.85. `memory-mb` stays as an optional
ceiling (D4). `hot` and `viewers` stay in the files as upper limits; the bytes decide below them.

**What changes in code:** `EH/Sessions.evict` takes a byte target as well as the counts; `EH/Budget.reserve` calls a yield hook before
it throws; the engine API needs nothing new (a session close is already the engine's release). The date before the newest is a named
prepare (`snapshot: { date: previous }`, already read at `DH/HostedEngine.java:138-143`): set it in both shipped engine files with
`hot: 2`, after finding 1 lands.

## 4. The cluster angle (three nodes)

| Topic | Today | Proposal | Gain |
|---|---|---|---|
| Kept images and Z1 input files | a folder a node; each member builds its own | one shared folder setting for `engines/kept` and `engines/inputs`; the first member builds under a lock file (create-new, removed on success, stale after the request limit), the others wait and map. The Z1 key already names no node | 2 of 3 builds saved; on one machine one page-cache copy (12) |
| Prepares | every member starts the same prepares at start and 5 s after a data version | the member with the lowest ordinal prepares first; the others start when its image exists, or after `max-wait` | no three-fold transient at once on a shared machine |
| Viewer sessions | a viewer's asks can land on any member: up to three sessions (13 MB each) a viewer and date, and the 8-viewer limit churns three times as fast | the console (or the member that receives the ask) sends a viewer's engine asks to one member chosen by the visibility signature | viewer heap a cluster about a third; `viewer2_first_engine_ms` (712 to 2,020 ms) paid once, not three times |
| Answer cache | a node each; a stamp misses once a node | leave: answers are small and the miss is a map once images are shared | - |
| Budgets | a JVM each; RAM is one machine's when three nodes share it | the ledger shows node RAM: heap + mapped + workers; Health warns when the three sums pass the machine | no surprise swap on the demo machine |
| RSS flags (8), class-data sharing (22) | - | the same launcher flags on every member | x 3 |

Not proposed: sending book pages between members. A member that lacks an image builds or maps it; nothing new goes on the wire.

## 5. Lanes

| Lane | What | Repo | Model, size | When |
|---|---|---|---|---|
| S1 | finding 1 | drishti-risk | Opus, 0.5 d | first, any time: no file of another lane |
| ZM | M1, M2, M7, M8 in one heavy run; M3 by the lead; M6's timer | Drishti (tests, launcher flags behind a test switch) | Sonnet, 1 d + one run | after the i9a merge |
| ZA, ZH, ZC | as P | drishti-engine, Drishti, drishti-risk | Opus | as P |
| S2 | state policy: byte target, yield hook, `previous` prepare, shares (with MH 6 and A6) | drishti-engine `EH`, Drishti `DH`, two engine files | Fable design note, then Opus 3 d | after K's D1 fix and S1 |
| S3 | 5 (type-ahead), 10 (start order), 8 and 9 flags if ZM agrees | Drishti kernel, delta plugin, `tools/javacmd.py` | Sonnet, 2 d | after ZM |
| S4 | 6 and 15: stamp memo, shaped headline, one audit line | Drishti `DH`, `BK` | Opus, 3 d | after M6; not beside ZH in `HostedEngine` (order: ZH, then S4) |
| S5 | 4: ZV (A4), B5, then derived pages by columns | Drishti banking, kernel | Opus, 2 d + 3 d | after M3 |
| i9c | L1 Lake read buffers (16, 23); E1 Elements pages as frames, minified and lazy parts (17, 18); R1 Rachana bundles (19); C1 console pass-through (20); K1 shared images (12); P1 python frames (21); 13, 14, 22, 24 | each product | as the table | after M9 to M12 |

## 6. Not checked

- No heap dump was read: finding 4's owners and the `[B` split are from class counts, not dominators (M3).
- The 1.4 ms a cached ask in finding 6 is 11 ms over 8 asks; no stage was timed (M6).
- Rachana: whether the Drishti server keeps a compiled Sutra by content digest was not traced; only bundle sizes and the expression
  cache (`Rachana.java:50`) were seen. `BenchMain` exists and was not run.
- Elements: no browser was run; the heap and parse figures are arithmetic.
- The in-kernel engines of `config/engines` (pivot, mr-cube, sensitivities, simm, frtb-sa, flight, dataload, memory-lake) and the
  console's own worker memory were not read.
- drishti-tools beyond the loader heap default; the Lake's write path.
- Whether G1 is the collector on every launch path (the images use ZGC: `tools/test_launcher_memory.py:125`); 8 and 9 name G1 flags.
- Windows: nothing here needs an `.exe`; the shared-folder lock and delete-after-unmap of 12 need the owner's Windows run (P's H-T9).

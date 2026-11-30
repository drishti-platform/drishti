<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b heap plan: Z1, Z2, Z3, A4, A6 (the memory work deferred from i9a)

2026-11-30 06:22 EST. Read-only pass (greps, git, files already on disk): no build, no test, no server. Sources: Drishti `i9a/c20`
`73ef6a003b` (worktree `i9a-c20`), drishti-risk `i9a/c20-engine` `e06cd46`, drishti-engine `i9b/health-api` `858438d` (worktree `i9b-a`;
`main` of the host folder's clone holds only the licence), drishti-lake `v0.9.2` (worktree `lake-092`), `I9A_HEAP_REVIEW.md` (R),
`I9B_ANALYSIS.md`, `I9B_PREBUILD_REVIEW.md`, `I9_MICROKERNEL_HARDENING.md` (MH). Owner rule: as little heap as possible; one host-owned
mapped copy shared by kernel, modules and engines; never raise `-Xmx` to fix a memory failure.

Paths: `EA` = drishti-engine `java/engine-api/src/main/java/com/ash/engine`, `EH` = `java/engine-host/src/main/java/com/ash/engine/host`,
`DH` = Drishti `kernel/drishti-engine-host/src/main/java/com/ash/drishti/enginehost`, `S` = `kernel/drishti-server/src/main/java/com/ash/drishti/server`,
`RC` = drishti-risk `java/risk-engine-ccr/src/main/java/com/ash/risk/ccr/engine`, `RM` = `java/risk-engine-market/src/main/java/com/ash/risk/market/engine`,
`BX` = `modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking/exposure`, `IT` = `testing/drishti-modules-it/src/test/java/com/ash/drishti/it`.

**How the facts were taken.** *Measured* = A0's evidence already on disk: five `heap-evidence.json` under
`i9a-c20/testing/drishti-modules-it/target/g14/*/server*/` (05:49 to 06:13 today, `-Xmx1536m`, after A1 to A9; `jcmd GC.class_histogram`
counts live objects after a full collection). *Code* = read in the Java here. *Estimate* = no measurement behind it. A line number is the
starting point of the lane's own impact scan.

## 0. Findings that change the plan (R is corrected here)

1. **The paths are confirmed as the largest live holder on the engine route, at the size R derived.** Engine-only server
   (`route-shapes-simm/server`): live top-30 498 MB; `[D` 194 MB in 113,155 arrays (1.7 KB each: 112,381 path rows, P about 200); `[B` 130 MB
   and `String` 47 MB (2.0 M); `String[]` 20.7 MB. R's "up to nine copies" was not seen (A9 holds viewers to 2). *Measured.*
2. **Transients are as large as the live set, and R did not rank them.** The same server showed 1,059 MB used against 498 MB live when the
   85% line fired; `f2-readers` squeezed with 316 MB live. All five servers squeezed at 1536m. Nothing on disk says which classes the
   560 MB of garbage was: this is measurement M1, and it decides whether 1024m is reachable by Z1 alone.
3. **Z3 as R wrote it is wrong.** The Lake's reader already shares repeated texts (`lake-api/.../read/ColumnBlock.java:21`: "repeated texts
   share one `String`"), and with compressed references a `String[]` cell is 4 bytes, the size of a dictionary code. Dictionary columns
   would save at most the 20.7 MB of `String[]` here. It is not a heap item at 10K.
4. **Z2's vector half already exists in API 0.1.** `EA/InputTable.java:48` `vectorView`, `DoubleVectors`, `FloatVectors`, `Lease`, `Kept`,
   `Image` are there (SPEC 18.3, 18.8). What is missing: `DH/LakeInputs.java:205-650` has no `vectorView` (the default copies every row to
   the heap), no engine calls it, SPEC 18.3's `Columns` is unbuilt, and the kit has no view law (no match in `engine-tck`). R's "API 0.2, two
   weeks" was too large for vectors and too small for mapped scalar columns (finding 5).
5. **Scalar columns are small at 10K and a wide change.** The kernel's one copy is the `connector.columns` pool: 43.6 MB used of 76
   (*measured*). Moving it off the heap changes `ColumnSet` (`kernel/drishti-api/.../api/ColumnSet.java:42`, built by about ten connector
   plugins) and the Lake's `ColumnBlock`: a Lake API step, not an i9b lane.
6. **A6 is MH step 6.** MH 4.3 rule 1 (budgets as slices of the kernel budget, `ENG-1016`) and I9B_ANALYSIS M-T5 are the same change as A6.
   One build, in the MH lane.
7. **R's B8 (the market build transient) falls out of Z1's mechanism:** a host-mapped vector view lets the book be built from the rows in place.
8. **Holders R did not list** (*measured*, all four full servers): the hit index, 321,230 each of `EntityHit`, `EntityRef`, `HitIndex$Entry`
   (23 MB, plus their strings); the `connector.documents` pool full (24.2 of 23 MB); with both routes asked, `[B` 755 MB in 3.3 M arrays
   beside 1.3 M `DataNode$Val` and 1.8 M `LinkedHashMap$Entry` (document trees: A4's subject, owner not proven); in-tree
   `exposure.trade-paths` 256.7 MB of the 559 MB `[D` in `side-by-side-ccr`.
9. **An API hole in lanes A and K, found on the way.** Lane A added `EngineBase` and `Health` methods and left `EngineApi.VERSION` "0.1"
   (`EA/EngineApi.java:22`). A lane-K engine that says `api: "0.1"` passes the check on an i8 host and then fails on a missing class instead
   of `ENG-1002` in words. Section 3.2 fixes both.

## 1. Measure first (before any Z lane codes)

| # | What | How | Decides |
|---|---|---|---|
| M1 | Which classes are the transient 560 MB | A0 also writes `GC.class_histogram -all` (unreachable included) and a 20 s `jdk.ObjectAllocationSample` recording at the first squeeze line (`IT/PackagedServer.java:125-160`) | order of Z1, A4, and the ccr read transients (`RC/CcrDay.java:457-492`) |
| M2 | Peak live heap, not one sample | `S/caches/MemoryBudget.java:201-216` keeps the largest old-generation use after a collection; Admin caches reports it as `heapAfterCollectionPeakBytes`; both speed JSONs record it also on a green run (today A0 writes only at a squeeze or a failure) | the bar of H-T1; whether 768m is honest |
| M3 | Who owns `[B` | one heap dump of the engine-only server at ready, dominators of `byte[]` (a manual run by the lead, not a test) | whether a sixth item (hit index, documents) outranks Z2 |
| M4 | P and width in the lake | read `PATHS` of the simulation run and the path file's vector lengths in the side-by-side lake | Z1's file size (180 MB here; 1.9 GB at 10,000 x 24 x 1,000) and the 2 GB piece rule |
| M5 | Member order | a unit run of A4's column read beside the document read on the side-by-side lake | A4's design (3.4) |

M1 and M2 touch `PackagedServer` and the speed tests (i9a's files): they go into i9a's heap lane if it is still open, else first after the merge.

## 2. Designs

### 2.1 Z1: vector inputs as one host-owned mapped matrix

**Chosen:** the host maps the input's vector column once per table version and every session reads it through `vectorView`. **Not chosen:**
R's B1 (the paths inside the ccr engine's kept image): it would be keyed per engine and visibility (SPEC 18.8), so one file per viewer
signature, and no use to market-risk or a module. The host-owned file is the principle as written; it costs more than R's four days (section 5).

| Aspect | Design |
|---|---|
| Owner | new `DH/InputVectors.java`, one per server (not per engine): `<data>/engines/inputs/<kind>/<date>/<column>-<digest32>.vec`. Digest: kind, date, column, the binding's read (`as-of`, `field`) and the source's data version (`KindData.stamp`). No engine, session or viewer in the key |
| Format | the kept image's framing (`EH/KeptImages.java:90-91`: 64-byte aligned parts, header after them), moved into a shared `EH/ImageFile.java` so there is one format. Parts: `rows` (float64 or float32 **as the lake stores it**, nothing widened or narrowed), `length` (int32 a row; -1: the row has no vector). Rows are in the table's scan order (ids matched once at the build). `rows` is cut in pieces of at most 1 GB, a row never across two (`KeptImages.java:346` maps a part in one call today: over 2 GB fails) |
| Build | one builder per key on a server, others wait (the pattern of `KeptImages.building`). `KindData.vectors` is streamed straight to a part file through a 4 MB buffer (risk-kernel `RowSpill.java:34` is the model); heap during the build: one row and the buffer. The source's version is read before and after (`DH/LakeInputs.java:284-299`); a change repeats the build, three changes refuse `ENG-5025`. Written whole, then `ATOMIC_MOVE` |
| Lifecycle | leased per session (the session lease); found after a restart or by another node on the same storage: mapped, never rebuilt (the header names the key). Released when no session leases it and a newer version of the same kind, date and column exists, or the folder is over a byte limit. Shown in Admin, Caches as `engines.inputs` (mapped) and joined to the budget as an `OffHeap` pool (`MemoryBudget.java:236`) |
| New data version | a new stamp is a new digest and a new file; never rewritten in place. Sessions of the old stamp are already marked stale (`LakeInputs.onMoved`); they keep their lease until closed, then the old file is unmapped and deleted |
| A source without versions | `LakeInputs.UNKNOWN` (`:117`): the file is the session's own, deleted at close, never shared (two contents could share the key) |
| Viewers | `Loaded.visible` (`LakeInputs.java:229`) becomes an index over the one file: new `VectorViews.indexed(base, int[] rows)`. No file and no copy per visibility (SPEC 18.6) |
| Concurrency | the file is immutable; reads are absolute gets on read-only slices (`EA/VectorViews.java` `doubles`, `floats`). Unmapping goes through the kept images' lease and release path unchanged; no second unmap guard is written |
| Windows | a mapped file cannot be deleted or replaced: the design never replaces (a name per version) and deletes only after an explicit unmap (`kernel/drishti-api/.../api/FileMaps.java`, the cleaner on Java 21). A delete that fails (a scanner, a late handle) is left, retried at the next sweep and at start (files no current key names). No sparse files, no links; the path stays under 200 characters (digest cut to 32) |
| Failure modes | no room on disk: the part file is removed and the ask refused in words with the bytes needed and the folder (no silent heap fallback); a file whose header or length is wrong: deleted and built once more, then refused; a read after the lease: `ENG-5024` (exists); rows of unequal length: width is the longest, `length` says each |
| ccr engine | `RC/CcrDay.java:324-380` `PathRows`: `double[][] mtm` (`:329`) becomes the view and an `int[]` (row to view row, -1 none). The key maps (`:457-458`) stay but hold row numbers only and resolve duplicates as today (the last vector under a key wins): a kit case pins that first. `book()` (`:560-575`) reads each row into one reused buffer (the builder adds and keeps nothing: risk-ccr `ExposureBook.java:402-424`); `tradePaths` (`:635-655`) bulk-copies from the view. `bytes()` (`:378`) and the reservation `16 MB + 2 x day.bytes()` (`RC/CcrSession.java:433`) fall to the skeleton. Then `viewers` returns from 2 to 8 (`config/engines/ccr.yaml:69`) |
| market-risk (R's B8) | second user, own lane: `RM/MarketBooks.java:95-121` builds from the view; the reservation at `RM/MarketSession.java:431` (16 x scenarios x rows) goes. Reduction order is the golden's risk: section 4 |

### 2.2 Z2: scalar columns as views, in two steps

- **Z2a (i9b): the API shape, backed by the host's existing arrays.** New `EA/Columns.java` (SPEC 18.3: `DoubleBuffer`, `LongBuffer`, text by
  `text(column, row)` with optional codes and dictionary, null bitmaps, a `Lease`) and `default Columns InputTable.columns(List<String>)`
  built over `scan` for hosts without it. `LakeInputs` answers it by wrapping the `ColumnSet` arrays read-only (no copy), holding one entry
  per (kind, date, version) with a lease count, so sessions share the kernel's copy instead of each copying it (`CcrDay.java:400-415`,
  `RM/MarketRows.java:117-125`). Pinned bytes are reported beside the pool. i9b adopts it in one place: the ccr path table, in the same
  edit as Z1. Yield at 10K: 10 to 30 MB (*estimate*); the reason to do it now is that the API step is taken once.
- **Z2b (not i9b): the backing off the heap.** Needs the Lake to hand Arrow buffers and `ColumnSet` to change (finding 5). It belongs with
  the Arrow Flight roadmap and Lake 0.9.4, behind M3 and a 100,000-position histogram. No API change then: the view types stay.
- **Document kinds** (`S/enginehost/RouterKindData.java:92-109,117-141`, lists of up to 200,000 `EntityDocument`): streamed into columns
  without the list (R's B5). Small, same lane as the host work, only if M1 shows documents in the transient.

### 2.3 Z3: no dictionary column type in i9b

Text access in `Columns` is defined so a dictionary can back it later (codes and a dictionary, optional). No heap claim is made for it.
One proof instead of a build: a unit test that the path table's text columns hold no more distinct `String` identities than distinct values.

### 2.4 A4: valuations read as columns

`BX/ExposureLoader.java:455-462` reads every trade valuation as a document to keep five fields (`NETTING_SET`, `TRADE_ID`, `TRADE_STATUS`,
`MTM`, `MATURITY_DATE`). All five are promoted (`modules/banking/packs/market-risk/pack.yaml:689-710`). Design: `members(asOf, sets)` asks
`router.columns` for the five and feeds the same static `members` logic through a small row view; a source that keeps any of the five
out of its columns (`router.columnar`) reads documents exactly as today. R's second half ("release the csa, collateral and netting-set
maps") is void: they are locals of `reference()` (`:494-501`) and die on return. What must hold bit for bit: the order of members inside a
set (it orders `liveMembers` and every later sum), a missing `MTM` (NaN, never 0), blank against null texts, an `MTM` held as text. M5
settles the order before code: if the two reads differ, the column read is ordered as the document read is, never the other way.
A4 removes a transient, not a holder (the kept reference is about 2 MB): its place in the order follows M1.

### 2.5 A6: engine memory as a share, one start check

Inside MH step 6, not a lane: `DH/HostedEngine.java:427` (a quarter of the heap for each engine) becomes a slice of the kernel's one budget;
`config/engines/ccr.yaml:71` and `market-risk.yaml:84` say `memory-share` (or keep `memory-mb` as a ceiling: decision D4); the start check
at `S/caches/MemoryBudget.java:251-256` sums caches, engine slices and the in-tree open-date nets and refuses the engine that does not fit
(`ENG-1016`). After Z1 the ccr slice is the skeleton's: the shipped 768 MB falls to about 64 MB, which is what makes the sum fit 1024m.
The three over-heap settings in `IT/RiskSpeedCheckTest.java:119-121` are deleted in the same change.

## 3. API surface and compatibility

### 3.1 What changes

| Type | Change | Kind |
|---|---|---|
| `DoubleVectors`, `FloatVectors` | `default int length(int row)` (width; -1: no vector) | additive |
| `VectorViews` | `indexed(base, int[] rows)`; pieces behind one view | additive |
| `Columns` (new), `InputTable.columns(List<String>)` (default over `scan`) | SPEC 18.3 | additive |
| `Batch`, `BatchSink`, `VectorSink`, `InputTable.scan`, `.vectors` | stay in i9b; SPEC 18.3 says the views replace them | **removal = 0.2, not i9b** |
| engine-tck | law `views`: backing identity, bytes allocated per ask, `ENG-5024` after the lease, heap ceiling at size (SPEC 18.7) | new law |

### 3.2 The version story

`EH/Versions.java:28-35`: below 1.0 the minor is compared as the major and the patch as the minor, so a host on "0.2" blocks all nine
descriptors that say `api: "0.1"` (two samples, market-risk, ccr, five platform engines) and the released Drishti Risk 0.1.0 JAR.
**Recommended: i9b provides 0.1.1, not 0.2.**

1. `EngineApi.VERSION` = "0.1.1" (one bump for the release, covering lane A's `EngineBase` and this plan's additions). `Versions.parse`
   already reads three parts; `EA/Descriptors.java:44` (`\d+\.\d+`) admits an optional patch; SPEC 17.5 rule 1 says so.
2. A descriptor says the API it needs: an engine that calls nothing new keeps "0.1" and runs on both hosts; one that extends `EngineBase`
   or reads a view says "0.1.1" and is refused by an i8 host with `ENG-1002` in words. Lane K's five and ccr move; the samples move with lane A.
3. **0.2 is the removal step**, in the release where every engine has left `Batch` and `VectorSink` (i9c at the earliest). Until then both
   handovers exist: a dated exception to "one way per job", held by a ratchet test (uses of `Batch` in engine sources may only fall) and
   closed by the 0.2 change. The alternative (0.2 now, nine descriptors and every certificate re-issued in one release, i8's Risk JAR
   blocked) is decision D1.
4. A host provides one version (SPEC 17.5 rule 2): no dual-version host is built.

## 4. Tests to write first, and the goldens rule

| # | Test (module) | Red today / green after |
|---|---|---|
| H-T1 | `HeapBoundTest` (IT, tagged timing, one heavy job): one packaged server at `-Xmx1024m`, engine route, the side-by-side SIMM lake (15,000 valuations, 112,381 path rows, the VaR book of the same date). Asserts: start and prepares finish; the asks of both speed families answer; `squeezes` = 0; `heapAfterCollectionPeakBytes` at most 600 MB; `[D` in the histogram at most 32 MB; no `ENG-5002` | **red**: the 85% line of 1024m is 870 MB and the same lake measured 1,059 MB used with 194 MB of `[D` at 1536m |
| H-T2 | `InputVectorsTest` (DH tests, a `KindData` over arrays, `@TempDir`): 50,000 x 200 rows; the thread's allocated bytes for `vectorView` and a sum of every row at most 8 MB; a second session allocates at most 1 MB and reads the same file; a new stamp is a new file and the old one is gone when its last lease closes; a viewer's view is an index; unequal lengths; no room; a damaged header; 3 small pieces | red (the default copies 80 MB) |
| H-T3 | `VersionsTest`, `DescriptorsTest`, `EngineJarTest` (EH, EA): host 0.1.1 runs "0.1" and "0.1.1"; host 0.1 blocks "0.1.1" with the sentence; "0.1.1" parses | red on the pattern |
| H-T4 | `ColumnsDefaultTest` (EA): the default `columns` over `scan` equals the batches, nulls included; `VectorViewsTest`: `length`, `indexed` | red (types absent) |
| H-T5 | kit law `views` (engine-tck) and a ccr kit case with two rows under one key | red; after i9a's merge |
| H-T6 | `PathRowsHeapTest` (risk-engine-ccr): `PathRows.bytes()` at most 64 B a row; an ArchUnit rule: no `double[][]` field in the engine package | red |
| H-T7 | `ExposureMembersColumnsTest` (banking-service): column read and document read give the same map in the same order on a recorded date; a date with no valuations; a source without the columns; `MTM` absent and as text | red (no column read) |
| H-T8 | `BudgetSlicesTest` (MH's M-T5) with one case added: the shipped engine files on 1024m fit and the start check is silent | red |
| H-T9 | Windows, under `skipif` on other systems: delete after unmap, a delete that fails is retried at start | red; the owner's Windows run |

**Goldens rule, every lane that can reach them (ZH, ZC, ZK, A4, A6):** `PackagedVarGoldenTest` BANK VaR 167,372,692 and ES 210,131,972 by
raw bits; `RiskSideBySideTest`, `ExposureSideBySideTest` and the SIMM side-by-side with every figure unchanged; the two engines' RecordedITs
and the `image` law. No lane changes the storage width of a vector, the order rows are added, or the row a key reads. A lane whose golden
moves stops and reports; it does not re-record. ZA and M-lanes cannot reach the goldens and do not run them.

## 5. Lanes, order, and what waits

| Lane | What | Repo, base | Files | Model, size | Start |
|---|---|---|---|---|---|
| **ZM** | M1, M2, M4 (M3 by the lead) | Drishti | `IT/PackagedServer.java`, the two speed tests, `S/caches/MemoryBudget.java:201-216` | Sonnet, 0.5 day + one heavy run | in i9a's heap lane, else first after the merge |
| **ZA** | API 0.1.1: `length`, `indexed`, `Columns`, the descriptor pattern, `ImageFile` out of `KeptImages` with pieces, SPEC 17.5 and 18.3 | drishti-engine, on lane A `858438d` | `EA/{EngineApi,InputTable,DoubleVectors,FloatVectors,VectorViews,Columns,Descriptors}.java`, `EH/{KeptImages,ImageFile}.java`, `api-surface.txt` (regenerated) | Opus, 2 to 3 days | **now** (no file of lane A's list; the version line agreed with lane A first) |
| **ZH** | Z1 host and Z2a host: `InputVectors`, `LakeInputs.vectorView` and `.columns`, Admin caches, the `OffHeap` pool | Drishti, on merged i9a + ZA installed | `DH/{InputVectors,LakeInputs,HostedEngine}.java` (`:436-441`), `S/enginehost/{RouterKindData,EngineKeptImages}.java` | Opus, 3 to 4 days | after i9a's merge and ZA |
| **ZC** | Z1 in ccr, Z2a for the path table, viewers back to 8 | drishti-risk, after `EngineBase` lands there | `RC/{CcrDay,CcrSession}.java`, `ccr.engine.yaml` (`api`), Drishti `config/engines/ccr.yaml:69-71` | Opus, 3 days | after ZH |
| **ZV** | A4 | Drishti | `BX/ExposureLoader.java:455-492` | Opus, 1 day (Sonnet for H-T7's fixtures) | after the merge and M5; any slot |
| **A6** | in MH step 6 | Drishti | `DH/HostedEngine.java:427`, `MemoryBudget.java:251`, two engine files, `RiskSpeedCheckTest.java:119-121` | Opus, +0.5 day on MH 6 | after ZH (both edit `HostedEngine` init) and ZC (the ccr slice) |
| **ZK** | market-risk builds from the view (R's B8) | drishti-risk | `RM/{MarketBooks,MarketSession,MarketRows}.java` | Opus, 3 days | after ZC, **only if** a 100,000-position M1 shows the transient; else i9c |

R's sizes, challenged: B1 "M, 4 days" is ZA (part) + ZH + ZC, about 8 days, because the file is the host's and not the engine's; B2 "L, 2
weeks" is 2 days in i9b (Z2a) and an unsized Lake step later; B3 "M, 3 days" is one test. Heap target: R's "1024m after Z1 to Z3" stands
only if M1 finds the transient in the ccr read and the documents (both removed here); 768m is not promised.

**With lanes A, B, K.** A: ZA branches from A's tip and shares `api-surface.txt` and SPEC.md (other sections); A makes the 0.1.1 bump, ZA
rebases. B: no shared file (B is `drishti-api` lifecycle and `S/lifecycle`; ZH is `DH` and `S/enginehost`). K: its five descriptors go
to "0.1.1" (they extend `EngineBase`); no memory work in K, its engines keep `Batch` until 0.2.

**Must wait for i9a's merge:** ZM's test edits (unless i9a's heap lane takes them), ZH (`HostedEngine`, `LakeInputs`), all of drishti-risk
(ZC, ZK), `modules/banking/java/**` (ZV), `PackagedServer` and H-T1, `engine-tck` (H-T5), any new setting key, CONFIGURATION, docs
(ENGINES_IN_DRISHTI, SPEC text is ZA's and may go now), `platform.yaml` pins. **Order:** ZM → ZA (now) → merge → ZH → ZC → MH 6 with
A6 → H-T1 green → ZK or i9c. ZV runs beside ZH. One heavy run proves H-T1; it is not repeated per lane.

## 6. Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| D1 | API 0.2 now, or 0.1.1 additive with 0.2 as the removal step | **0.1.1.** Nothing released breaks; `Batch` beside `Columns` for one release, under a ratchet |
| D2 | Z1 as a host-owned file per table version, or R's engine kept image | **Host-owned** (the principle; serves market-risk and modules). About 8 days against 4 |
| D3 | Path vectors on disk as the lake stores them (float64 here: 180 MB; 1.9 GB at 1,000 paths), or float32 | **As stored.** float32 halves the file and moves every figure that reads a trade's own paths |
| D4 | `memory-mb` replaced by a share, or kept as a ceiling under the share | share by default, `memory-mb` kept as an optional ceiling (existing sites' files stay valid) |
| D5 | Z2b (columns off the heap) and Z3 in i9b | **No.** Lake step, after M3 and a 100,000-position histogram |
| D6 | The bar of H-T1 | 1024m, zero squeezes, peak live at most 600 MB at the 15,000-trade lake; 768m only after M2 |
| D7 | ZK in i9b | only if measured at 100,000 positions; otherwise i9c |

## 7. Not checked

- What the 560 MB transient is (M1), who owns `[B` (M3), the lake's real P (M4), member order (M5).
- Whether `KeptImages` release can race a read still inside `addInto` on Java 21 (ZA reads it before reusing the path).
- The hit index's kinds (whether path and vector rows are indexed for type-ahead): 321,230 entries are measured, their need is not.
- Whether the path file's ids are unique per (trade, grid index, run): the duplicate rule in 2.1 assumes they may not be.
- Lane A's and K's current descriptors beyond the grep (`api: "0.1"` in all nine).

## Owner decisions (2026-11-30)
All as recommended: D1 API 0.1.1 additive (0.2 later removes Batch/VectorSink); D2 host-owned mapped file per table version; D3 vectors as stored (float64); D4 engine memory as a heap share by default, memory-mb kept as an optional ceiling; D5 no Z2b/Z3 in i9b; D6 H-T1 bar 1024m, zero squeezes, peak live <= 600 MB at the 15,000-trade lake; D7 market-risk (ZK) only if measured at 100,000 positions, else i9c.

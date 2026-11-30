# i9a heap review: what holds the heap on the engine default at 10K positions

Written 2026-11-30 05:05 EST. Read-only review (code, logs, lake file sizes); nothing was run, no heap dump exists.
Code: `drishti-lanes/i9a-c20` (Drishti, 384aa4eee7) and `drishti-lanes/i9a-c20-engine` (drishti-risk, e06cd46).
Owner rule (11-30): as little heap as possible; mapped files and Arrow views; never raise `-Xmx` to fix a memory failure.

**Confidence.** Byte counts marked *measured* come from the logs or the files. Counts marked *code* are derived from the
classes (rows x bytes). Counts marked *estimate* are my reading with no measurement behind them. The ranking of holders in
section 1 is from code, not from a heap histogram: step A0 below gets the histogram and should be done first.

## 0. What happened in the failed run

`speed-exposure/server-mapped/server.log`, `-Xmx1536m` (PackagedServer.java:250), lake `side-by-side-simm/lake`:
15,000 trade valuations a date, 112,381 exposure-path rows (two parquet files, 90 MB), 15,986 scenario-PV ids, 76 netting sets.

| Time | Event |
|---|---|
| 04:48:42 | Started in 17.5 s. Caches' own limits 832 MB against a 768 MB budget (line 249) |
| 04:48:45 | banking module loaded; derived pages start reading "every trade document in one pass" |
| 04:48:51 | First "heap after a collection passed 85%" (line 364), 9 s after start, **before the test asked anything** |
| 04:49:06 to 04:50:10 | 117 more, one per collection, about every 350 ms (118 in all); four `GCLocker` allocation warnings |
| 04:49:26, 04:50:10 | NodeReadiness 12.4 s, then 41.0 s |
| 04:50:08 to 04:50:12 | SQLite "no transaction is active" on commit and rollback; the test's `path=in-tree` BANK ask answers 500 |
| 04:50:11 | "VaR: 2026-09-29, the date before the newest, opened at start in 86249 ms"; then 8 currency books built ahead |
| 04:50:13 | trade-pages derived pages "built in 87.6 s" (8 MB on disk) |

The heap was full from start-up work alone. The data is small: the market-risk kept book is 20.9 MB and the ccr kept book
4.1 MB (*measured*, `data/engines/*/kept`). The squeeze could not help: it halves only the connector and small pools
(MemoryBudget.java:56-63, 161-167), and none of the holders below is in a pool.

What ran at once in the first 10 s, each reading the same lake tables onto the heap:

1. ccr engine `on: start` prepares: tree, bank, SIMM collect, SIMM post (config/engines/ccr.yaml:51, 57-68).
2. market-risk engine prepares: words, index, nodes, parametric nodes (config/engines/market-risk.yaml).
3. **In-tree exposure** newest date, opened by the readiness gate (ExposureConfiguration.java:74-78; NewestDate.java:129-134).
4. **In-tree VaR** newest date, opened by the readiness gate (VarNodeParts.java:37).
5. **In-tree VaR** date before the newest (VarConfiguration.java:379-391, 404-411), then EUR/CAD/JPY/GBP built ahead for both dates.
6. Derived pages (trade-pages over 15,970 trades, ccr-derived over 15,000 valuations) and the home snapshot job.

Items 3 to 5 have no route check: they run on the engine default, where nothing reads them.
The exposure test does not set `DRISHTI_VAR_PRELOAD_PREVIOUS_DATE=false`; RiskSpeedCheckTest does (line 115).

## 1. Who holds heap on the engine default

### Inside the engines

| Holder | On heap or mapped | Size | Evidence |
|---|---|---|---|
| ccr `CcrDay.PathRows`: every exposure-path row's vector as `double[P]`, plus a `String[]` per text column | **heap, per session** | 128 B + 8 x P a row (*code*). P = 200 in the pack sample, the lake's P not read: about 1.7 KB a row, 190 MB here. The engine file declares 2 KB a row: 225 MB here, 480 MB at 10,000 trades x 24 grid dates | CcrDay.java:325-334, 378-383, 476; ccr.yaml:71 |
| ccr read transients: two `HashMap<String, List<Integer>>` keyed by trade, grid and run for every row; `asInt`, `asNumber`; the sort copy | heap, during the read | about 50 MB of keys here (*estimate*) | CcrDay.java:457-468, 486-511 |
| ccr book build reservation | heap, during the build | 16 MB + 2 x `day.bytes()`: about 400 to 470 MB here (*code*) | CcrSession.java:433 |
| ccr exposure book (netting-set matrices) | **mapped** (host kept image), skeleton on heap | 4.1 MB file (*measured*) | CcrSession.java:444-447, CcrImage.java:100 |
| market-risk book | **mapped** (kept image); vector rows never held | 20.9 MB file; session heap 52.8 MB, 65.9 MB with a second viewer (*measured*, speed JSON `memoryBytes`) | MarketSession.java:431-441, MarketDay.java:339 |
| market-risk build transient | heap | 16 MB + 16 x scenarios x rows: 97 MB at 10K, **8 GB at 1M** (*code*) | MarketSession.java:431 |

Sessions are per viewer (HostedEngine.java:112, 634) and each session reads its own `CcrDay` (CcrEngine.java:110-114).
With `snapshot: { hot: 1, viewers: 8 }` the ccr paths can be held up to eight times, plus the system session of the prepares:
about 1.7 GB of the same vectors at this small lake. This is the largest single holder and the clearest breach of the principle.

### In the host

| Holder | Size | Evidence |
|---|---|---|
| Each session's inputs "read once per session as arrays": `double[n]` or `String[n]` a column, then copied again by the engine (`Arrays.copyOf`) | two copies of every column, per viewer session | LakeInputs.java:49-51, 73; CcrDay.java:399-411; MarketRows.java:117-125 |
| Document kinds for the engine (`field:` and `as-of:` inputs: netting-set TRADES, credit-limit BUCKETS, sensitivity elements, csa; any kind without columns): every `EntityDocument` in a list, sorted, then columns | whole documents of the kind, up to 200,000 | RouterKindData.java:84-109, 117-141, 148-167 |
| `ExposureLoader.reference(date)`, used by every engine-path answer: reads csa, collateral, netting-set and **all 15,000 trade valuations as documents** to keep four fields | transient: every document of four kinds; kept: about 2 MB by its weigher | ExposureLoader.java:189-196, 412-413, 453-458, 617-631; ExposureEnginePath.java:219, 241, 311, 401, 773, 994 |
| `exposure.reference` cache | 128 MB limit, **outside the memory budget** (not joined), never squeezed | ExposureLoader.java:203-208; ExposureCaches.java:49-53 |
| Host answer cache `engines.answers` | 26.8 MB wanted, **held to 25 MB**: 27 evictions (*measured*, speed JSON) | application.yaml:218; MemoryBudget.java:128-131 |
| Shaped answers (`exposure.tree`, `var.scope-book`, parametric by node) | sized, inside the answer cache | HostedAnswer.java:79-93; ExposureEnginePath.java:754, 886-893 |
| Per request: every engine table turned into `List<LinkedHashMap>` | garbage, not held; part of engine 10 ms against in-tree 3 ms | ExposureEnginePath.java:1979-1993 |
| In-tree dates of section 0 items 3 to 5 | exposure about 600 B a trade + 400 B a set (ExposureBook.java:269-272), VaR skeleton a date and currency; their loads read the same documents again | ExposureLoader.java:149-182 |

There is no JSON or Arrow serialisation between host and engine: engines run in the server's JVM and tables pass as arrays.
The copies are array copies and document trees, not wire formats.

### Budgets that promise more than the heap

On `-Xmx1536m` the shipped settings add up to about 2.8 GB of permission: cache budget 768 MB (0.5 of the heap), ccr
`memory-mb: 768` (ccr.yaml:71), market-risk 768 (market-risk.yaml:84), in-tree exposure a quarter of the heap while a date
loads (exposure.yaml:51), in-tree VaR open-heap net a tenth (OpenDates.java:172-175). The start check sums only the caches
(MemoryBudget.java:233-241). No single ledger sees the engines, the open dates and the loads together.

RiskSpeedCheckTest passes at the same 1536m by setting `DRISHTI_VAR_MEMORY_MB=3000`, `DRISHTI_VAR_OPEN_HEAP_MB=2500` and
`DRISHTI_MARKET_RISK_MEMORY_MB=3000` (lines 111-113). These are budgets larger than the heap: they switch the safety nets
off rather than give room. Its RSS was 1.9 GB at start (*measured*).

## 2. Copies the zero-copy principle says should not exist

| # | Copy | Should be |
|---|---|---|
| Z1 | ccr paths: lake parquet, then a heap `double[]` a row a session (up to 9 sessions) | one host-owned mapped matrix (rows x P), sessions hold a row index; visibility is a row set over it |
| Z2 | Host column arrays a session, copied again in the engine | one read a table version, shared by every session and both engines; engines read views |
| Z3 | Text columns as one `String` a cell (about 18 columns x 112,381 rows) | dictionary codes (4 B a cell) + one dictionary |
| Z4 | Host `ExposureReference` beside the engine's own read of the same netting sets, CSAs, valuations, limits | one reference: the engine's outputs, or one shared reference table |
| Z5 | The same valuation documents read by four readers at start (in-tree load, host reference, engine input, ccr-derived pages) | one columnar read, shared |
| Z6 | exposure-path listed and id-mapped by two connectors (`risk-store` and `exposure-store`: two 4.3 MB id-maps, same table) | one table, one map |
| Z7 | In-tree dates and their currency books open beside the engine's books of the same date | not opened on the engine route |
| Z8 | In-tree `exposure.trade-paths` (256 MB limit, `double[G x P]` a trade) and the engine's PathRows | gone with Z1 |

## 3. The right heap

- **10K node, engine default: 1536m stays, not raised.** After tier (a) the expected peak at start is the server's own base
  (about 450 MB, *estimate*, unmeasured) + ccr 225 MB held and up to 470 MB while it builds + market-risk 66 MB + caches
  under 100 MB: about 1.1 to 1.2 GB against the 85% line at 1.3 GB. It fits, with little room, until Z1 lands.
- **After i9b (Z1 to Z3): target 1024m** for a 10K node, the paths and columns outside the heap. 768m is plausible; measure before promising it.
- **In-tree rollback:** alone, it fits the same 1536m at 10K (both tiers mapped; its own nets hold). Both routes open in one
  server needs about 2 GB. That case is not a design target and should not be sized for.

## 4. Recommendations

### (a) Before the i9a drill: small and safe

| # | Change | Where | Risk | Proof |
|---|---|---|---|---|
| A0 | Evidence first: the speed tests write `jcmd <pid> GC.class_histogram` (top 30) and the Admin caches report into the speed JSON at the first 85% line or at failure | PackagedServer, both speed tests | none (test only) | the histogram confirms or corrects section 1's ranking |
| A1 | Readiness on the engine route waits for the hosted engine's prepared date ("ready" on its card), and no longer opens the in-tree date | ExposureConfiguration.java:74-78, VarNodeParts.java:37 | low: after a switch to in-tree the first ask is cold | PreparedDateTest; new assert: open in-tree dates = 0 after start, NodeReadiness under 2 s |
| A2 | On the engine route: no `preload-previous-date`, no currencies built ahead, no in-tree capture at start | VarConfiguration.java:379-391, VarService.java:577 | low: "Why it moved" in-tree is cold after a rollback | server.log has no "opened at start" and no "built ahead"; RiskSpeedCheckTest green without lines 111-115 |
| A3 | In-tree caches do not join the pools on the engine route, so `engines.answers` gets the pool's share (25 MB to about 50 MB) | ExposureCaches.java:50-51, VarCaches.java:52-55 | low | speed JSON `cache_end.evictions` = 0 |
| A4 | `ExposureLoader.members` reads four columns of the valuations, not the documents; the csa, collateral and netting-set maps are released as soon as the reference is built | ExposureLoader.java:412-413, 453-458, 617-631 | medium: figures must stay equal | exposure side-by-side figures unchanged; a unit test on a date with no valuations (the stored-members path) |
| A5 | `exposure.reference` joins the `small` pool with a 16 MB limit; the weigher counts the run record by depth, not 128 B an entry | ExposureLoader.java:203-231, ExposureCaches.java:49-53 | low | ExposureLoader weigher test; Admin caches lists it in a pool |
| A6 | Engine `memory-mb` defaults as a share of the heap (0 = a quarter, HostedEngine.java:427) and the start check sums caches + engines + open-date nets, warning when over the heap | ccr.yaml:71, market-risk.yaml:84, MemoryBudget.java:233 | low: an engine may refuse in words where it thrashed before | MemoryBudget unit test; the warning in server.log |
| A7 | `on: start` prepares run one engine at a time; derived pages and the home snapshot start after them | HostedEngine triggers, DerivedSourcePlugin start | low to medium: start takes a few seconds longer | first 85% line absent in the speed log |
| A8 | The squeeze line is logged once a minute with a count, not once a collection (118 lines in 80 s) | MemoryBudget.java:161-167 | none | log line count |
| A9 | ccr viewers 8 to 2 until Z1; a closed viewer's answers stay in the host cache | ccr.yaml:69 | low: a third rule set reopens a session | viewer-alternation phase of the speed test |

A1, A2 and A9 remove the most heap for the least code. A4 is the one that needs care.

### (b) i9b: design changes

| # | Design | Size |
|---|---|---|
| B1 | ccr paths as a host-owned mapped matrix through the kept image (`MappedMatrix`, `RowSpill` already in risk-kernel); `PathRows` keeps an index only; shared by every session of a stamp. Removes 190 MB a session here | M: about 4 days, engine + TCK |
| B2 | Engine API 0.2: vectors and number columns delivered as views over host-owned mapped Arrow buffers (`MemorySegment`), read once a table version and shared by kernel, modules and engines (Z2, Z5, Z6) | L: about 2 weeks, host + both engines; design first |
| B3 | Dictionary-encoded text columns in `ColumnBatch` and in the engines' day classes (Z3) | M: about 3 days |
| B4 | The host's exposure reference from engine outputs or one shared reference table; delete the in-tree document reads on the engine path (Z4) | M: about 3 days |
| B5 | Document kinds streamed straight into columns in `RouterKindData`, never a list of documents | S: 1 to 2 days |
| B6 | Shape answers from the columnar tables; drop `rows()` to `List<Map>` (also the 10 ms against 3 ms gap) | M: about 4 days over ExposureEnginePath and the VaR asks |
| B7 | One heap ledger: caches, engine reservations, open dates and loads in one budget, with back-pressure on loads and prepares rather than a squeeze of pools that hold nothing | M: about 4 days; design first |
| B8 | market-risk build transient (16 x scenarios x rows) spilled through `RowSpill`: needed before 1M positions | S to M |
| B9 | Retire the in-tree tiers when the rollback window closes: removes Z7, Z8 and four caches | by release decision |

## 5. The speed tests

- **Heap:** 1536m, the PackagedServer default. No `sbs.xmx` raise, and no budgets above the heap: remove
  RiskSpeedCheckTest lines 111-113 once A2 is in. A test that needs them is reporting a defect.
- **Today's fix for the exposure test:** add `DRISHTI_VAR_PRELOAD_PREVIOUS_DATE=false` beside its `on-start: false`
  settings (ExposureSpeedCheckTest.java:83-87). It is a stopgap; A1 and A2 are the fix.
- **In-tree in the speed test:** not in the same server. Opening both routes in one JVM measures a configuration no
  install runs and is what filled this heap. Default run: engine only, against bars taken from a recorded in-tree
  baseline. The in-tree pass becomes its own optional run (its own server, for example `-Dspeed.in-tree=true`) to refresh
  that baseline and to prove the rollback still answers. Equality of figures stays with the side-by-side tests.
- **Record memory:** heap after a collection, the engine cards' `memoryBytes` and the squeeze count in the speed JSON,
  with a bar: zero squeezes at 10K.

## 6. Not checked

- The lake's real path count P (taken as 200 from the pack sample) and the heap size of a valuation document as a `DataNode`.
- The server's base heap with eight modules and no risk data.
- Whether `trade-valuation` reaches the ccr engine as columns or as documents on this lake (RouterKindData.java:78-82 decides by promoted columns).
- Why SQLite lost its transaction: read here as a consequence of the 41 s stalls, not examined.
- Seen in passing: `~/drishti-bench-scratch/i9a-m2` holds unparseable `drishti-parent` and `drishti-modules` 2.9.11.i9a POMs
  ("only whitespace content allowed before start tag and not P"); Maven warns and carries on. Worth a look before the drill.

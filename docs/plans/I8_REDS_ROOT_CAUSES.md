<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti platform. Proprietary: see LICENSE. -->
# Root causes of the open reds: r2/speed-host and merge round 3b

**Diagnosis only, 2026-11-28. No code is changed by this document.** One entry per red: the cause with its evidence, the exact fix, and
the branch the fix belongs to, so each branch needs one more build.

Read from: the worktree `drishti-lanes/r2-speed-host` (HEAD `eef1d6659` plus the uncommitted S1c batch), its run of 15:44 to 15:50
(`~/drishti-bench-scratch/speedA/`: `run5b.out`, `host-tests.log`, `t-ConsumersSideBySideTest_-3fa291b7.log`,
`g14/consumers-side-by-side/server-engine/`), the worktree `drishti-lanes/i8-merge3b` (HEAD `03d0b3a4b` plus uncommitted changes) and its
run of 15:03 to 15:54 (`~/drishti-bench-scratch/m3c-final/`).

Each entry says what was **verified** (read in the code and in a log) and what is **inferred** (the reading that fits, not seen directly).

## 0. Summary

| # | Red | Where | Cause in one line | Fix belongs to |
|---|---|---|---|---|
| 1 | `ConsumersSideBySideTest` (annual-report-var null, backtest 0 days) | r2/speed-host and i8/merge3b | The publisher commits the official table itself and never tells the `var-results` connector; the connector keeps answering from its cached table layout (version and rows) for up to 10 s | r2/speed-host (kernel + banking); reaches i8 with the R2 merge |
| 2 | "host tests rc=1" | r2/speed-host | Not an engine-host unit test: the guard `CachesWeighedInBytesTest` finds `ExposureLoader#references` bounded by a count alone | r2/speed-ccr change, fixed on r2/speed-host |
| 3 | `DomainPacksTest` ×2 (ECON-GBR missing) | i8/merge3b | i8/data cut the world-economy pack samples to their first two rows; the test reads the samples | i8/data (fix on the merge branch) |
| 4 | `H2SamplePanelEquivalenceTest` (404), `H2LakePanelEquivalenceTest` (7 screens) | i8/merge3b | 404: the six public-sector packs are routed to a lake connector, which sets their samples aside even when it is off. Screens: the converter puts `area:` on `core/record-card@1`, Rachana refuses the Sutra (DRS-2048). Two screens (lei-mapping, lei-relationship) not yet explained | i8/h2 |
| 5 | tools-a (5), tools-b (10), docs-tests (3) | i8/merge3b | Twelve causes; most are readers and tests that still look for a source system's connector, table or file in the `trading` pack or under `modules/banking` | i8/trading-systems and i8/modules, fixed on i8/merge3b; one each on i8/one-way and i8/pregate-fixes |
| 6 | `pdf` step | i8/merge3b run | The Python of the run has no `playwright` module: the machine, not the branch | none (environment) |

## 1. The official VaR records the engine does not see (third recurrence)

### 1.1 What fails

`ConsumersSideBySideTest.theVarConsumersAreTheSameOnBothPaths`: on the engine path `report annual-report-var` is null and
`report var-backtesting-chart` has 0 backtest days (in-tree: 2, from 2026-09-29).

### 1.2 The cause

The official capture writes the Delta table `risk-results/var-official` itself (`OfficialSink`), in the same server whose `var-results`
connector serves the kind `var-official` to the engine (`config/engines/market-risk.yaml`: `var-history: { kinds: [ var-official ] }`;
the binding is right, and it is the same table). **Nothing tells that connector that its table has a new commit.**

- `DeltaSourcePlugin` keeps each table's latest layout (its version, its dates, its files) in a cache that lives `refresh-seconds`,
  10 by default (`DeltaSourcePlugin.java:303-304`, read at `:441`). The data version, the held dates and the rows all come from that one
  cached layout (`:250-255`, `:1063-1071`, `:1129-1135`).
- The only caller that drops it is the data-load signal: `LoadService.java:285-296` (`purgeCaches` or `refreshVersions`).
- The publisher's hook does not go that way. `VarConfiguration.java:263-267` calls `SourceRegistry.retryFailingFor("var-official")`, which
  acts only on a connector that is failing (`SourceRegistry.java:502-510`), then `Engines.inputsChanged("var-official")`.

So for up to 10 s after a publish the source reports the version before it and serves the rows before it. Every staleness mechanism in
the engine host reads that same source, so none of them can see the write.

### 1.3 The evidence

**i8/merge3b** (no speed code, the plainest case), `target/g14/consumers-side-by-side/server-engine`:

| Time | Event |
|---|---|
| 15:28:11.72 | commit 0 of `var-official` (2026-09-30) |
| 15:28:14.90 | `connector var-results started (delta)` |
| 15:28:20.04, 15:28:23.26 | commits 1 and 2 (2026-09-28, 2026-09-29) |
| 15:28:25.18 | the first engine ask of the run: the session opens **after all three commits** |
| 15:28:26.19 | `DRS-1022 the engine market-risk reads 1 official records of MGMT~DESK-RATES in FY2026 (2026-09-30 to 2026-09-30), the official store 3 (2026-09-28 to 2026-09-30 ...)` |

The engine read exactly the table as it was at commit 0: the layout the connector cached when it started. This is not a session opened
before the capture; the session was new.

**r2/speed-host**, `~/drishti-bench-scratch/speedA/g14/consumers-side-by-side/server-engine` (server.log and the audit log):

| Time | Event |
|---|---|
| 15:49:28.88, 15:49:32.72 | commits 0 and 1 |
| 15:49:35.83 | `connector var-results started (delta)` (the retry of a failing connector) |
| 15:49:36.38 | a preparation opens a session: its inputs' stamps are taken, the layout is cached at commit 1 |
| 15:49:38.66 | commit 2; `inputsChanged`; 15:49:39.25 to 15:49:40.24 the next preparation (its session stamps the cached commit 1) |
| 15:49:46.42 | `[official-statistics] ... -> NOT_FOUND`, 15:49:46.45 `[backtest, backtest-days] -> NOT_FOUND` |
| 15:49:46.46 | a `system` preparation starts with no publish near it: a read found its input moved |
| 15:49:46.95 | `DRS-1022 the engine market-risk reads 0 official records of BANK to 2026-09-30, the official store holds 3 ... (not found: risk/var-official@1 for date 2026-09-30)` |

About ten seconds after the layout was cached it expired; the first read of `var-history` then found commit 2 where the session's stamp
named commit 1. `LakeInputs.verify` (`LakeInputs.java:292-299`) marks the session stale and throws `ENG-5025` ("preparing"), which
`Table.present()` and `Table.columns()` swallow (`LakeInputs.java:410-415`, `:433`): the engine is told the input is absent, keeps that for
the session (`MarketDay.extras`, read once: drishti-risk `MarketDay.java:200-213`) and answers NOT_FOUND with 0 records.

**Verified:** every code path named; the three commits' times; both DRS-1022 lines; the audit lines; that merge3b's session opened after
the last commit. **Inferred:** the instant the layout was cached in the speed-host run (the logs carry no line for it); the 10 s between
15:49:36.4 and 15:49:46.4 and the unprompted preparation at 15:49:46.46 are what point to it.

### 1.4 Why the three fixes did not hold

1. **Lane V, `inputsChanged` drops the sessions.** It worked while the next session happened to open after the connector's cache had
   expired. It never made the source report the write.
2. **S2b, `inputsChanged` is the data-version look.** The look compares the sessions' stamps with the versions the source reports
   (`HostedEngine.lookAtDataVersions`). The source still reports the version before the publish, so nothing is stale. S2b also made the
   stamp name the version read (`verify`), which turned a late read into a refused one, and `present()` turned the refusal into "absent".
3. **S1b, S1c: every session stale on the call, then a write count in the stamp** (`kind#writes=n`, `LakeInputs.versions`). A successor
   does open, but it stamps and reads the same cached layout. The unit test that proves it
   (`EngineHostTest.aWriteByThisServerIsANewStampAndTheNextAnswersAreOfTheWrittenData`) uses a fixture whose rows are new at once while
   only its version word lags; the Delta connector lags both together, so the test passes and the server fails. The write count is also
   a second staleness mechanism beside the data version.

### 1.5 The fix (one staleness mechanism, nothing engine-specific in the kernel)

1. **Tell the source, the way a load does.** One method on `SourceRegistry`, for example `written(String kind)`: for each connector that
   serves the kind, a failing one is tried at once (today's `retryFailingFor`), a working one gets `refreshVersions()` (the same call
   `LoadService` makes; it only drops the cached latest layouts). `VarConfiguration` (`:263-267`) and `ExposureConfiguration` (`:116`)
   call it in place of `retryFailingFor`, **before** `Engines.inputsChanged`. After it the connector reports commit n at once.
2. **`HostedEngine.inputsChanged` is the data-version look and nothing else.** Remove the `writes` map, `LakeInputs.writes` and the
   `kind#writes=n` part of the stamp (S1c), and the forced stale of S1b. With step 1 the look sees the new version and makes the session
   stale by the one path. Correct the Javadoc of `Engines.inputsChanged` (`Engines.java:38-42` still says "drops its open sessions").
3. **A refused read is a refusal, never "absent".** `Table.present()` and `Table.columns()` must not turn `ENG-5025` into `false` or an
   empty set. The interface does not declare the exception, so: `LakeInputs` records the refusal for the ask in hand, and
   `HostedEngine.doAsk` throws it after the engine returns instead of returning or keeping the answer. The session that was refused a
   read has kept "absent" (`MarketDay.extras`), so it must not answer as the stale version either: it is closed, and callers wait for
   its successor as "preparing". This closes what remains when another writer commits between a session's open and its first read.
4. Keep from S1c what is independent of this: an answer over a source with no version is never kept (`LakeInputs.UNKNOWN`), the table's
   own version for an input read across dates, single flight, the answer looked up before a session.

Other nodes of a cluster learn of the commit at their own `refresh-seconds`, as they do for any load made elsewhere; that is unchanged.

### 1.6 The tests that reproduce it

1. **Kernel, `drishti-plugin-delta` (or the `SourceRegistry` test):** start a Delta connector on a table, read its data version (the
   layout is cached), commit to the table with another writer, assert `dataVersion` and `heldDates` still show the old commit (today's
   behaviour, documented), call `registry.written(kind)`, assert both show the new commit at once. Fails today: no such call exists.
2. **Engine host, `EngineHostTest`:** give `Fixtures.Kinds` a lagging mode in which a `put` changes neither the rows served nor the
   stamp until `refresh()` is called (as the connector's cache does). Then: ask (the session opens), `put` a new record, `refresh()`
   then `inputsChanged(kind)` as the fixed publisher does, ask until the answer carries no stale note: its rows hold the new record
   and its stamp names the new version. The same test without `refresh()` shows the gap and stays as the statement of what
   `inputsChanged` alone cannot do.
3. **Engine host, the refused read:** an optional input the engine reads lazily (`present()` first); the session opens at v1, the source
   moves to v2, the ask that reads it must end in `ENG-5025` and never in NOT_FOUND, nothing kept; the next ask after the successor
   opens answers from v2. Fails today: the answer is NOT_FOUND.
4. `ConsumersSideBySideTest` is the end-to-end proof; it needs no change.

### 1.7 The same red on i8/merge3b

Same cause (section 1.3, first table). i8/merge3b carries neither lane V's call nor the speed work
(`VarConfiguration.java:263` there has only `retryFailingFor`). Step 1 of the fix alone turns it green there, because without the speed
work a new session reads whatever the connector serves. It belongs to the R2 line: fix on r2/speed-host, and i8 takes it with the R2
merge. If i8 must be green before that merge, step 1 (the `SourceRegistry` method and the two callers) can be picked onto it alone.

## 2. "host tests rc=1" on r2/speed-host

Not an engine-host unit test. `host-tests.log`: `EngineHostTest` 17 of 17, `HostPartsTest` 9, `InputBinderTest` 5, all green. The red
is the guard in `testing/drishti-it`:

```
CachesWeighedInBytesTest.noNewCacheIsBoundedByACountAlone:115
Expecting empty but was: ["modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking/exposure/ExposureLoader.java#references"]
```

`ExposureLoader.java:202-203` builds `references` with `maximumSize(16)` and no weigher. It came with S3 (`600c75835`, r2/speed-ccr:
"ExposureLoader.reference(date) kept once per date and data version").

**Fix:** weigh it in bytes, as the rule asks: an `ExposureReference` holds every netting set, CSA, balance, valuation, counterparty,
group and limit document of a date, which is not "of a fixed small size", so listing it in
`testing/drishti-it/src/test/resources/count-only-caches.txt` would be the allowance, not the fix. Give `ExposureReference` a byte
estimate, build the cache with `weigher` and `maximumWeight` from the cache budget, and keep it listed with `exposure.views` in Admin,
Caches. **Belongs to:** r2/speed-host (it is merged there).

## 3. `DomainPacksTest` ×2 on i8/merge3b: ECON-GBR "missing"

`java-unit.log:1680-1750`: `aCounterpartyLinksToItsEconomyAndItsAgreementInOtherPacks:99` and `everyAdvertisedExampleOpensAFullView:88`,
both on `LinkItem[label=Economy, text=ECON-GBR, ... status=missing]` of `counterparty/CP-NORTHBRIDGE`.

**Cause.** The test runs on the packs' samples (the demo source, no lake). Commit `f83ec347e` (i8/data, "the public packs' data is
data/testdata, not the pack") cut every sample of the world-economy pack to its first two rows:
`modules/external-data/packs/world-economy/samples/economy.jsonl` went from 215 lines to 2 (ECON-ABW, ECON-AFG). The core pack's
counterparties still name ten countries of risk (GB three times, BM, BR, CA, CH, DE, GR, JP, KY, NO:
`modules/reference-data/packs/core/samples/counterparty.jsonl`), and the pack's own examples are `ECON ECON-IND` and `ECON ECON-USA`
(`pack.yaml:283-285`), none of which the two rows hold.

**Regenerating data/testdata is not the fix.** `data/testdata/world-economy/economy/economy.2026-11-27.jsonl.gz` holds 213 economies and
ECON-GBR is among them. The data is right; the sample is too small for what links to it.

**Fix.** i8/data states the design in `data/testdata/README.md`: a public pack's `samples/` "keeps only a few reference documents for its
README and guides; nothing is served from there"; its pages read the pack's lake, built from data/testdata. `DomainPacksTest` still
runs on the demo source, where the samples are what is served, so its premise no longer holds for these packs. Two ways, one choice:

- **A, the one consistent with the data pattern (recommended):** the two assertions that cross into a pack whose data is in
  data/testdata (the economy link of a counterparty, and the examples of the world-economy and public-sector packs) run with the demo
  off over the lake built from data/testdata, beside the lake fixture `H2LakePanelEquivalenceTest` already builds in
  `testing/drishti-modules-it`. `DomainPacksTest` keeps the packs whose samples are their data and skips, by a rule read from
  `data/testdata/testdata.yaml` and not by a list of names, the links and examples of packs served from the lake.
- **B, the small one:** each cut sample keeps the rows something shipped points at: the pack's own `console.examples` (ECON-IND,
  ECON-USA: `pack.yaml:283-285`, absent from the two rows today) and every id the other shipped packs' samples link to (the ECON of each
  `COUNTRY_OF_RISK` above), taken from data/testdata. The test needs no change, but the samples are then served data again in the demo
  profile, which the README says they are not.

A is the fix; B is acceptable only if the owner wants the demo profile to open these examples from samples.
**Belongs to:** i8/data (`f83ec347e` is in every later i8 branch); fix once on the merge branch.

**Verified:** the sample's two rows, the commit that cut it, the testdata's 213 rows with ECON-GBR, the counterparties' countries, the
README's sentence. **Not found:** a script that wrote the two-row samples (the commit changes no generator under `tools/packgen`); they
read as cut by hand.

## 4. `H2SamplePanelEquivalenceTest` and `H2LakePanelEquivalenceTest` on i8/merge3b

Both tests and the converter they prove were written on i8/h2. Neither red comes from the module moves: the moved packs, Sutras,
samples and router code are the same as on `origin/i8/h2`. They fail for two different reasons, and the first test will meet the
second reason once its own is fixed.

### 4.1 `H2SamplePanelEquivalenceTest`: 404

**What fails.** `modules-it.log:2058-2072`: `GET /api/v1/views/central-bank/CBANK-BOC` as the full role, the first screen of the first
pack in the test's list:

```
DRS-1001 no source holds central-bank/CBANK-BOC (asked file; centralbank-store, which kind 'central-bank' is routed to, is disabled)
```

**Cause.** `modules/external-data/packs/central-banks/pack.yaml` routes `central-bank` to the Delta connector `centralbank-store`
(`enabled: ${DRISHTI_LAKE_ENABLED:true}`, `lake: worldlake`). `SourceRouter.offered()` (`SourceRouter.java:196-198`) sets the samples
aside whenever the kind has a lake of its own, and `ownLake()` (`:303-306`) asks `SourceRegistry.lakeOf` (`SourceRegistry.java:1043`,
`:1071-1077`), which names the connector's lake whether the connector is on or off. Gate commit `03d0b3a4b` set
`DRISHTI_LAKE_ENABLED=false` in the test so that the samples would answer; it only changed "failed" into "disabled". The kind is
served, the module is on (`:1996`) and `CBANK-BOC` is in the committed samples: none of those is the cause.

**Fix.** The same decision as section 3, and the same answer: these six packs (central-banks, national-statistics, oecd,
world-development, official-news, gdelt-events) are served from their lakes, so their screens are proved in
`H2LakePanelEquivalenceTest` over `PublicPackLakes.lake(...)`, and the sample test keeps the packs whose samples are their data. The
`DRISHTI_LAKE_ENABLED=false` line of `03d0b3a4b` goes. The other five packs have the same routes and would fail the same way after the
first.

A separate kernel question, for the owner and not needed for green: `SourceRegistry.lakesRead()` (`:1089`) already leaves a switched-off
connector out, `ownLake()` does not. If a switched-off lake connector should let the samples answer, `ownLake()` skips it and
`DemoAndRealNeverMixTest` gets the case.

**Belongs to:** i8/h2 (`93eac818c` wrote the test).

### 4.2 `H2LakePanelEquivalenceTest`: seven screens differ

**What fails.** `lei-entity`, `lei-mapping`, `lei-relationship`, `filing-feed`, `financial-fact`, `us-company`, `fund`, each for the full
and the masked role. `modules-it.log:2851`: `H2 compared 11 screens`. The four that pass hold no `core/record-card@1`; the seven that
fail all do.

**Cause A (five of the seven: lei-entity, filing-feed, financial-fact, us-company, fund).** The converted Sutra is refused at start:

```
sutra problem lei-entity.v1.sutra.yaml:93:11 DRS-2048 'area' on a use that brings 2 panels: it wires one panel...
```

(also `lei-entity.v1:120,134`, `fund.v1:92,128`, `us-company.v1:97`, `filing-feed.v1:64`, `financial-fact.v1:74`).
`core/record-card@1` brings two panels (`card`, `state`), and Rachana refuses `area:` on a use that brings more than one
(`SutraBlocks.wired`; the same in 1.1.0, 1.1.1 and 1.1.2). The converter writes it: `tools/packgen/common/corefrag.py:19` has
`USE_LEVEL = {"area", "source", "waits"}` and `:102-104` copy `area:` onto the `core/record-card@1` use made from a `kind: kv` panel.
A refused file with no last good copy is skipped (`SutraRegistry.java:371-388`), so the converted screen does not exist and the "after"
view is a fallback.

The sample test logs the same refusal for nine converted Sutras (`central-bank.v1:73`, `rate-series.v1:59`, `development-series.v1:56`,
`oecd-series.v1:55`, `statistics-series.v1:57`, `release-source.v1:73`, `book-desk.v1:118,132`, `equity-beta.v1:73`), so 4.1 turns red on
this cause as soon as its 404 is gone.

**Fix A.** In `corefrag.py`, a `kv` panel that carries `area` (or any other key a multi-panel use may not carry) is not converted: it
stays inline and the report says so. Run the converter again over the packs, which puts the 21 refused uses back to their inline panels
(their text is in `testing/drishti-modules-it/src/test/resources/sutra-next-h2/<pack>/`). The other way, an `area` parameter on
`core/record-card` applied to both panels, is a Rachana release and not for this build.

**Cause B (lei-mapping, lei-relationship): not established.** Their record-card uses carry no `area:` and logged no problem. The dump
folder of the run is gone (`target/test-run` holds only `fork3`), so the two views could not be compared. The likely place is how the
record card draws against the inline panel (its description built from the subtitle, `rows: arg.record`, the `state` panel).
**The lane must look before it builds:** run this one test and compare
`target/test-run/fork*/h2-lake/lei-mapping.sutra.yaml-full-{before,after}.json`. Until then "one more build" is not promised for this
test.

**The earlier 403** (`u-masked may not open lei-entity entities`) is fixed by `03d0b3a4b` (the masked role in `PublicPacksOnLakes`).
`origin/i8/h2` lacks it, so this test cannot have been green on i8/h2 either.

**Belongs to:** i8/h2 (the converter and both tests).

**Verified:** the failing request and its body; the router and registry lines; every DRS-2048 line; the converter lines.
**Inferred:** that the other five public-sector packs fail as the first; that neither test was ever green on i8/h2 (no run log of
that branch was found). **Unknown:** cause B.

Seen in the same log, not these reds: `jurisdiction.v1:87` DRS-2116 (`as: partiesListed` is not a kebab-case name; the converter
again), and `module refused: banking 1.0.0: built for kernel ...20:12:54Z, this is ...20:06:11Z` (the banking `.dmod` in
`target/modules-home` older than the kernel build of the run).

## 5. The Python reds on i8/merge3b

### 5.1 tools-a (5 failed, 417 passed) and docs-tests (3 failed, 119 passed)

Eight failures, six causes. Causes 2 to 6 come from the module moves (i8/modules, i8/trading-systems) and the merge fix `d2af4eada`:
one fix commit on i8/merge3b covers them. Cause 1 sits on i8/pregate-fixes.

| # | Tests | Cause | Fix | Belongs to |
|---|---|---|---|---|
| 1 | `tools/loaders/common/tests/test_genomics.py::test_the_screens_read_the_lake_through_the_packs_connector_and_no_module_folder` | The test is behind the pack. `test_genomics.py:285` expects every kind on `genomics-store`; `modules/genomics/packs/genomics/pack.yaml:27` now has `clinvar-variant` and `ensembl-gene`, routed to `genomics-feeds` (`:97-98`; `e1139d055`, `ccb462a64`). Log: `Left contains 2 more items: {'clinvar-variant': 'genomics-feeds', 'ensembl-gene': 'genomics-feeds'}` | The test expects the two feed kinds on `genomics-feeds` and the kinds list with them | i8/pregate-fixes |
| 2 | `tools/lake/test_data_dir.py::DataDir::test_lake_demo_with_a_scratch_data_dir_writes_only_under_it`, `tools/lake/test_demo.py::LakeDemo::test_seven_days_per_table_real_extras_only_in_the_lake_and_connector_files_moved` | Product code. `make_testdata.py:54` still lists `compute-demo` among `PACKS`; `2cf3acc93` moved that pack to `examples/packs/compute-demo`, so `:145` → `:70` ends in `FileNotFoundError: .../config/packs/compute-demo/pack.yaml`. `b3cdfe868` taught `tools/lake/demo.py:137-151` (`EXAMPLE_PACKS`) and not this file | `make_testdata.py` resolves an example pack as `demo.py` does, through one shared helper, at `:61`, `:70` and `:83` | i8/modules |
| 3 | the same two tests, behind cause 2 | Product code. `make_testdata.py:137` asks the `trading` pack for the table of `trade-<system>`; the connectors and their `lake:` entries are in the source packs since S3 and `d2af4eada`, and the fallback at `:85-90` globs `modules/*/connectors/*.yaml`, a layout that is gone. The file is written as `trade.<date>` where the test expects `trading/trade_endur` | `:137` passes the source pack (`system.lower()`); the dead glob at `:85-90` is deleted | i8/trading-systems, on i8/merge3b |
| 4 | `tools/lake/test_stores.py::test_switching_a_system_writes_a_partial_override_and_back_to_delta_removes_it`, `::test_a_lake_elsewhere_is_named_in_full` | Product code. `tools/lake/stores.py:329` reads the `trading` pack's manifest and `:278` does `pack["connectors"][name]`: `KeyError: 'trade-calypso'` / `'trade-murex'`. `packlake.with_modules` (`tools/packlake.py:165-169`) merges only templates owned by "module X"; since S3 these are owned by "pack calypso" (`ConnectorLayers.java:84`) | `stores.py:329` reads the source pack's manifest (`pack_dir(system)`), which holds both the connector and the `lake:` entry | i8/trading-systems (`21d754892`) |
| 5 | `tools/test_docs_consolidation.py::test_merge_audit_over_the_tree_finds_nothing_missing_with_both_merge_logs` | Data. Log: `[OK] 125 merged sources audited` where 127 are expected. `21d754892` rewrote two history-only rows of `config/docs-corpus.yaml` to `modules/trading-systems/packs/trading/guides/...`; those files never existed at tag `v2.9.11.i_7j`, which the audit reads, so two sources drop out. The uncommitted regeneration of `tools/docs/moved.yaml` exposed it | The two rows go back to `modules/banking/packs/trading/guides/trading.md` and `trading-products.md`; `corpus.py --write` again | i8/trading-systems |
| 6 | `tools/test_readmes.py::test_the_validator_catches_what_the_standard_forbids`, `::test_a_pack_readme_data_structure_table_names_fields_types_and_nested_lists` | Tests. `test_readmes.py:83-90` takes the first pack by name, now `calypso`, whose `kinds: []` gives `IndexError` at `:90`; `:102` names `modules/banking/packs/trading/README.md`, which moved | The first test takes the first pack that has kinds; the second resolves the README through the pack resolver (`pack_dir("trading")`) | i8/trading-systems |

**Verified:** cause 2 by running `make_testdata.py` into a scratch folder; cause 3's table names by calling `table_of`; the others from
the log, the files and git. **Inferred:** that cause 3 is the next failure once cause 2 is fixed; that the fix of cause 4 turns both
tests green; that the trading README still carries the rows the second README test reads.

### 5.2 tools-b (10 failed, 215 passed)

Ten failures, six causes. None comes from the test data's content: `data/testdata` is right, and regenerating it is not a fix for any
of them (regenerating it today would in fact write the trade tables under the wrong name: 5.1 cause 3).

| # | Tests | Cause | Fix | Belongs to |
|---|---|---|---|---|
| 1 | `tools/test_schemapack.py::WithJar::test_pack_make_from_schemas_alone`, `::test_pack_make_with_a_jsonl_folder_real_samples_win` | Product code. `tools/schemapack.py:296` (`readme_text`) calls `PM.start_lines(...)`; `PM` is imported only inside `make()` at `:323`. Log: `[FAIL] NameError: name 'PM' is not defined` | `import packmake as PM` at module level | i8/one-way (`fece51a48`; the same on that branch) |
| 2 | `tools/test_module_rationalisation.py::test_no_kind_word_connector_or_lake_table_changes`, `::test_the_only_new_packs_are_the_six_source_systems` | Fixture. `tools/testdata/module_catalogue.before.yaml` was recorded on i8/trading-systems (`21d754892`) before the genomics pack arrived (`23d365581`, i8/genomics-lake). Log: `kinds: before and after differ: ['clinvar-variant', 'cohort', 'ensembl-gene', 'gene', 'sample', 'variant']`, `'genomics' != 'ici'` | Add to the "before" file exactly: pack `genomics`, those six kinds, connectors `genomics-feeds` and `genomics-store` (words and lake tables are unchanged) | the i8/merge3b merge layer |
| 3a | `tools/test_pack_new_source.py::ThePack::test_the_pack_has_the_shape_of_the_shipped_source_packs` | Test. `:168` asserts the pack has no `sutras/` folder; `24a15b16b` made `tools/packgen/source_module.py:183-184` write `sutras/<sys>-native-fields.v1.section.yaml` and asserted it at `:153-158` of the same test. Log: `True is not false : a pack has no page section of its own` | Delete `:168` (or assert `sutras/` holds only the section file); correct the docstring at `source_module.py:30` | i8/trading-systems |
| 3b | `tools/test_pack_new_source.py::ThePack::test_the_pack_passes_pack_check_and_is_bundled` | Product gap. A source pack has a section and no `*.sutra.yaml`; `SutraCli.java:616-617` throws "no *.sutra.yaml under ..." (exit 2) and `tools/drishti.py:432-447` (`cmd_pack_check`) counts it a failure. Log: `== swapone: sutra lint: exit 2`. The shipped `wss`, `swapone` and `ici` packs fail `pack check` the same way | In `SutraCli.units()` a folder with a `pack.yaml` and no Sutra is "nothing to check" (exit 0), one place for the three callers in `drishti.py` (`:432`, `:482`, `:582`) | i8/trading-systems |
| 4 | `tools/test_generators_write_jsonl.py::RunTheGenerators::test_the_store_loaders_rows_are_tars_of_kind_and_date_folders`, `::test_the_trade_books` | Product code. `tools/samplegen/bulk_trades.py:73` and `:304` still name `modules/banking/packs/trading`; the pack is at `modules/trading-systems/packs/trading`. Log: `no template trades in .../modules/banking/packs/trading/samples` | Both lines through the pack resolver. The same old path is in `tools/packgen/trades/make_trades.py:133`, `tools/build_demo_lakes.py:409`, `tools/packgen/trades/tests.py:27,45`, `tools/packgen/trades/test_trades.py:92,107,134`, `tools/test_store_load.py:329`, `tools/test_sutragen_quality.py:54`, `tools/docs/shots/deep.py:31`, `drishti-console/tests/test_deep_trade_browser.py:35`, `tools/docs/intended.yaml:138-141`: change them in the same commit (a `grep` for `banking/packs/trading` must come back empty outside history rows) | i8/trading-systems |
| 5 | `tools/testdata/test_testdata.py::TestData::test_the_manifest_matches_the_files_and_the_packs` | Test and resolver, not data. `data/testdata/testdata.yaml` says `pack: trading, connector: trade-<system>`; the connectors are in the source packs, and `test_testdata.py:127` looks them up through `packlake.with_modules`, which merges module templates only (`tools/packlake.py:165-169`). Log: `KeyError: 'trade-endur'` | One way: `packlake.with_modules` also merges the connectors of the packs that extend this pack; then the fallback `d2af4eada` put in `tools/lake/demo.py` goes, and this fix also serves 5.1 cause 4. The files on disk already match (`trading.trade_endur`) | i8/trading-systems, on i8/merge3b |
| 6 | `tools/test_pack_form.py::WriteTest::test_every_pack_in_the_repository_declares_forms_that_pass` | Test. The six source packs have `kinds: []` and `extends: [trading]`, so they can carry no `form:`; `:101` asks one of every manifest. Log: `calypso has no form: section` | Skip a pack with no kinds of its own at `:97`; the count of 19 stays (19 manifests with a form on disk) | i8/trading-systems |

Beside the log (not a red of this run): `sutra lint` of the shipped `endur` pack alone exits 1 with `RCH-2048 no block trading/events@1`
(and legs, payments, deal-ticket, flow-schedule): the blocks of the pack it extends are not found when it is linted by itself.

**Verified:** causes 1, 4, 6 in the code; cause 2 by computing the catalogue's difference; cause 3b by running `sutra lint` on the
shipped `swapone` pack. **Inferred:** that `packlake.with_modules` extended as in cause 5 also satisfies `test_stores.py`.

### 5.3 The order for one build of i8/merge3b

The trading-systems move left one pattern behind in many places: a reader that still looks for a source system's connector, table or
file in the `trading` pack or under `modules/banking`. Fix the readers once, then the tests:

1. `packlake.with_modules` merges the connectors of extending packs (5.2 cause 5, 5.1 cause 4); `make_testdata.py` and `stores.py`
   read through it (5.1 causes 2, 3, 4).
2. Every `modules/banking/packs/trading` path through the resolver (5.2 cause 4, 5.1 cause 6).
3. `SutraCli.units()` for a pack with no Sutra (5.2 cause 3b); `schemapack.py` import (5.2 cause 1).
4. The stale tests and fixtures (5.1 causes 1, 5, 6; 5.2 causes 2, 3a, 6).
5. Sections 3 and 4 of this document.

## 6. The `pdf` step

`pdf.log`: `tools/docs/md_to_pdf.py:158 ... ModuleNotFoundError: No module named 'playwright'`. The Python that ran the step has no
Playwright. Nothing in the branch is wrong. The rule stands that nothing is installed automatically: the owner installs it in the
interpreter the run uses, or the run names the interpreter that has it. The `console` step had not ended when this was written
(`results.txt` ends at `15:54:19 start console`).

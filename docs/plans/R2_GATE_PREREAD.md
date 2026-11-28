<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# R2 gate pre-read: `r2/speed-host` before the formal Fable R2 gate

Fable pre-read, 2026-11-28, 15:24 to 15:50. Read only: nothing was built or run; code and documents were read on the refs below with
`git show` and `git grep`. Its purpose is to make the formal R2 gate short: what is already in order, what must be fixed first, what
is removed after the flip, and what the final gate run has to show.

| Read | Ref | Commit |
|---|---|---|
| `drishti` | `origin/r2/speed-host` | `eef1d6659` (15:25, "wip, unproven, one build pending"); most of the reading at `885098f49` |
| `drishti-risk` | `origin/r2/speed-host` | `ed7b6c6` |
| `drishti-engine` | `origin/r2/speed-host` | `d4945b6` |
| Design | `R2_ENGINE_SPEED_DESIGN.md` (this branch); `R2_CUT_PLAN.md` on `r2/speed-host` (gate brief, removal list, Status S1 to S3, S1b) | |

Paths below are short: `HostedEngine`, `LakeInputs` are in `kernel/drishti-engine-host/.../enginehost/`; `VarEnginePath`,
`VarEngineParts` in `modules/banking/java/banking-service/.../banking/var/`; `Sessions`, `AnswerCache` in drishti-engine
`java/engine-host/.../host/`. Line numbers are those of the commits above.

**Overall: not yet GO.** The architecture is right and nearly everything the owner listed is built the proper way. Seven fixes and
four owner decisions stand between this branch and a short gate (sections 1 and 5). None of the fixes is a redesign.

## 1. Design compliance by area

| Area (owner's flip gate) | Verdict | Evidence, and what to fix |
|---|---|---|
| **Layered: the kernel names no engine** | **GO** in code; **FIX** the guard | No `market-risk`, `ccr`, `com.ash.risk`, output or kind name of Risk in any `kernel/*/src/main` (java or resources). `com.ash.risk` appears nowhere in the Drishti repository. But no test enforces it: `KernelNamesNoModuleTest` checks poms and test folders only, `ArchitectureRulesTest` has no engine rule. The step 6 guard of the cut plan (no source imports `com.ash.risk`, no reactor class implements `com.ash.engine.Engine`, no pom names an engine artifact, no kernel source names an engine id) is to be written before the flip, not at deletion |
| **One cache, one copy** | **GO** | `AnswerCache` bounded by bytes, never keeps an answer heavier than itself, shaped values inside the entry; joined to `engine.answers` (`EngineAnswerCaches`); `VarEnginePath.indexes` gone; `VarEnginePath`, `ExposureEnginePath`, `SimmEnginePath` hold only `SingletonSupplier`s (no map, no static); no static mutable state in `risk-engine-market` or `risk-engine-ccr` main. Kept images replaced `zero-copy`, `HostRows`, `VarVectorViews`, `VectorViews`. Two notes: `market-risk.yaml:75` `disk-gb` defaults to 0 = no limit on kept images (set a default); `sessionClosed` (`HostedEngine:768`) drops a live successor's `inputsByKey` entry (already a watch item of review 3) |
| **Delta-synced (data versions)** | **FIX** (3 points) | (a) `LakeInputs:446,448`: a source with no data version is stamped `?`, and an answer under such a stamp is kept: two different contents can share one key. A `?` must never reach the cache (do not keep the answer, or refuse the binding at start). (b) `HostedEngine:351-361` (wip): `inputsChanged` stales the sessions and drops their answers, but the stale session goes on answering and `HostedEngine:674` keeps those answers under the same stamp the successor will have when the versions did not move: the successor then serves figures computed from the old records. Do not keep an answer computed under a stale lease whose cause is a write (or put the host's write count for the kind in the stamp). (c) `LakeInputs:446`: a whole-history input (`var-history`, `pnl-history`, `desk-pnl`) is stamped by the count of dates and the newest date's version only; a corrected older date leaves the stamp unchanged. Compose the stamp over every held date, or record it as an owner-accepted limit |
| **Single flight, joinFlight timeout** | **GO**, 2 small notes | Keyed by the stamp (visibility included), gate and audit run for every caller, a waiter past its deadline is `ENG-5011` (`HostedEngine:723`). Notes: a caller that misses the cache just before the owner's `put` and reads `inFlight` just after its removal computes again (`:656` to `:667`; re-read the cache when `joinFlight` returns null); after a failed flight every waiter computes at once (no second flight). Waiters hold an admission permit while they wait. None blocks the gate |
| **Prepared dates; no ask waits on an open** | **GO for an unrestricted viewer on `market-risk`; FIX for the rest** | `Sessions.lease` bounds the wait (2 s, `ENG-5025`, 503 `DRS-1024`), stale answers until the successor is ready, successor held for the preparation. Gaps: (a) the prepare asks run `as: system`; with `isolation: per-viewer` a viewer with a row rule builds a book inside its first ask (no "preparing", the full build time). (b) `snapshot: { hot: 1 }` counts session keys (`Sessions.evict`): two viewers with different rules, or one user comparing two dates, evict each other; when a date's last session closes its answers are dropped (`sessionClosed`), so a return to the newest date recomputes the index (about 2 s measured after a restart). (c) `ccr.yaml` has no trigger and no prepare ask at all: 5 s open and 5 s first SIMM read land on a user. (d) RUN 4: an ask during a reload took 2.8 s because the cache at `-Xmx6g` (140 MB) holds one 100K index (118 MB), so the prepared index can be evicted by users of the stale one. (e) An external loader's commit is seen at the 10 s poll plus quiet time: 76 s to stale and 90 s to ready measured; the design's bar was 15 s |
| **EngineAnswer; host fixed cost** | **GO** | `Engines.ask` returns `EngineAnswer`; request hashed once; options hash once; audit by count over 32 items; collaborators resolved once. Row sets (step 10) moved to i9 by the owner: row lists still cross as boxed lists (`VarEnginePath.HostPositions`) |
| **OpenBLAS auto with Java fallback** | **GO**, 2 notes | Bound once per instance at `start` (`MarketRiskEngine:97`, `Blas.choose`), under the engine's work folder, behind `GuardedBlas` with a self-test, never throws, reason logged and on the card; one setting for both paths (`market-risk.yaml:50`). Notes: `NativeBlas:180,183,203` sets JVM-wide `org.bytedeco.javacpp.*` properties (set when absent; the commit says "never a system property": say what is true in the spec text); the old static binding in `Blas` (`bind`, `get`, canary, the `java.io.tmpdir` default) has no caller in the engine and goes in i9. Admin's switch to Java at run time acts on the in-tree binding only; the engine binds at start |
| **Rejected hacks (design section 4)** | 1, 3, 4, 5, 6, 8, 9 **GO**; 2 and 7 see below; 10 **owner decision** | 2: the in-tree `VarConfiguration.captureNewest` still runs and the engine path needs it (next row). 7: `hot` and the cache share must not be raised to pass (b) and (d) above; fix the cause or state the limit. 10: `ConsumersSideBySideTest` leaves out run keys only (fine); the wip harness now compares the desk-limited viewer's engine answer with in-tree's desk node because in-tree limits by node level and the engine by row rule: the two paths give a restricted viewer different figures for the bank. That is a behaviour change at the flip and needs the owner's word |
| **The engine path stands alone** | **FIX or owner decision** | `VarEnginePath:691`, `:1143` and `VarEngineParts:56` call the in-tree `VarService.scoped` and read the in-tree `VarBook` (order, labels, sizes of positions; the largest parts). So with `var.route: engine` the in-tree date is still loaded, the book-positions and position pages depend on it, and nothing of `VarService`/`VarBook` can be removed. No figure comes from it, but it is the second mechanism the owner asked not to keep silently. Step 10 removes it (i9). For i8: state it, keep `captureNewest`, and count the memory of both |
| **Engine-path refusals** | **owner decision** | 18 sentences in `VarEnginePath` and 11 in `ExposureEnginePath` end "ask it in-tree (path=in-tree)". After the flip a page gets the sentence. Those a demo or a user will meet: statistics and backtesting over the synthetic demo history (`VarEnginePath:848`, `:961`), records published before contract 1.6, a what-if in a currency other than USD (`:1310`), the matrix of a leaf's positions (`:1637`), more positions than max-parts (`:1153`), a horizon or the P&L path of a scope that is not a node |

## 2. The removal list, checked

**Nothing of in-tree VaR can be deleted at the i8 flip.** The flip changes defaults; deletion needs step 10 and the readers below.

| Item (gate brief's list) | After the flip | Reason |
|---|---|---|
| 1. `banking-compute` (`compute/var`, `ccr`, `frtb`, `simm`, `analytics`) | **stays** | `VarBook` is read by the engine path itself (section 1) and by every in-tree-only reader |
| 2. `VarService`, `VarLoader`, `VarIntake`, `VarViews` figure half, `VarWhatIf`, `VarPartTotals`... | **stays** | same; `VarVectorViews` is already gone (strike it from the list) |
| 3. `exposure/` compute half (`ExposureService` figures, `ExposureIntake`, `ExposureDate`, `ExposureTier`, what-if) | **can go once exposure flips and soaks** | `ExposureEnginePath` reads only settings, access and the reference (`loader().reference`, `latest`, `groups`): clean. Blocked only by the CCR bar (section 3) and its 11 refusals |
| 4. The switches, `path=`, the in-tree branches in the controllers | **stay through i8** | the refusals name `path=in-tree`; the switch is the rollback |
| 5. Side-by-side tests, the in-tree benchmarks | **stay while in-tree code exists** | they are the proof |
| 6. `var.yaml` / `exposure.yaml` keys | the list says "kept as aliases": **change to refused at start through `RetiredNames`** | owner's rule: no aliases. Also note `market-risk.yaml` and `ccr.yaml` read `drishti.var.tier.mode`, `drishti.ccr.exposure.tier`, `drishti.module.banking.var.window`: each needs its own home before `var.yaml` goes |

Audit F2: readers with no engine path (0 references to the engine today), each needing the owner's decision before the VaR flip:

| Reader | State | Proposed decision |
|---|---|---|
| `VarPivotProvider`, `VarPivotLens`, `VarPivotCodes`, `MrCubeExtras` (BI pivot, MR cube) | in-tree | stays in-tree in i8, named in the release notes as such; engine path with the batched row-set output in i9 (with the Analytics engine item) |
| `VarFlightForm` | in-tree | same, i9 |
| `VarExplain`, `VarNumberExplainer`, `VarWhyPanels` | in-tree | same, i9 (needs `scope-path`, `scope-contributions`: built) |
| `VarOfficial`, `VarSyntheticHistory`, `VarPvStream` (producers) | in-tree | **the official record is computed in-tree and read back by the engine**: the published number and the page's number come from two mechanisms (bit-equal by the side by sides). Owner to accept for i8; capture from the engine in i9 |
| VaR leftovers (matured items, `within` trees, lens captures, term parts) | refused or in-tree | list them in the brief with the 18 refusals |

Already removed on this branch, to confirm at the gate: `var.zero-copy` / `DRISHTI_VAR_ZERO_COPY`, engine option `zero-copy`, `HostRows`,
`VarVectorViews`, kernel SPI `VectorViews`, `drishti.engine-lib.answers` (count; never released, so no retired-name entry needed),
`VarEnginePath.indexes`. **Leftovers to delete now**: `RiskSpeedCheckTest:63-64,115,283-284` and `ConsumersSideBySideTest:115,119,179`
still set and branch on `DRISHTI_VAR_ZERO_COPY`; BENCHMARK.md 2147 names `-Dspeed.zero-copy`; the gate brief still lists the
`var.zero-copy` switch (line 816) and a "Zero copy" proof row (828) and says 59 answers (117 now).

Guards and checks owed before the flip: (a) the kernel-names-no-engine guard (section 1); (b) **risk off** (cut plan 5a):
`drishti-console/tests/test_engine_off_everywhere.py` has four generic tests and none for `lib/engines` empty with a route on
`engine`; `VarEnginePath:1815` answers one sentence, but menus, tiles, pivot measures, Flight forms and Home panels are unproven with
the default flipped. With the default on `engine`, a site without the Risk JAR loses VaR pages while in-tree code that could answer
is still installed: the owner decides whether that is the intended product behaviour in i8.

## 3. The flip

| Switch | Flip in i8? | Condition |
|---|---|---|
| `var.route` | **yes, after section 5** | every VaR side by side 0 differences on both tiers; fixes 1 to 5 |
| `var.consumers.route` | **yes, with `var.route`** | `ConsumersSideBySideTest` (117) and `HomesSideBySideTest` green on both tiers; the official-record staleness fix proven (it is the consumers' red today) |
| `exposure.route` | **not yet** | figures are ready (0 differences, `CcrRecordedIT` green). Speed is unproven: the check ran on 523 trades and 76 netting sets, not a page-family run at size; cold open 5.0 s against in-tree 0.09 s; no prepared date |
| `simm.route` | **not yet** | same engine; first SIMM read 5.0 s inside an ask; 3 asks a page; side by side on the mapped tier only |

**CCR does not meet the bar today.** It can within i8 with three things, all on capabilities that exist: `on: start` and
`data-version` prepare asks in `ccr.yaml` (the tree's ask and the SIMM inputs' first read) with `open-wait-seconds`; one
`ExposureSpeedCheckTest` run at the largest local size (10,000 trades) with page families (tree, netting set, counterparty, SIMM page)
and the 2 s bar asserted; `SimmSideBySideTest` on the heap tier. If that does not fit, VaR flips alone and CCR flips in i9: two
switches staying in-tree is a clean state.

## 4. Decisions for the owner (short)

1. In-tree-only readers (pivot, MR cube, Flight, explain) and in-tree official capture stay in-tree through i8, said openly.
2. The 29 engine-path refusals: accept for i8 (list in the release notes), or name the ones that must be answered first (the synthetic
   demo history is the one a demo meets).
3. A restricted viewer: figures limited by row rule on the engine path against node level in-tree; and first ask not prepared until
   shared isolation (i9).
4. CCR: flip in i8 on the three conditions above, or in i9.

## 5. What the final gate run must show for GO

Fixes first (each with its test): **1** no `?` version in a kept stamp; **2** no stale-lease answer kept after a write (the
`var-backtesting-chart` and statistics reds green for that reason, plus a host test: publish, ask during the stale window, successor
ready, the answer is the new data); **3** whole-history stamp or the accepted limit written down; **4** the reload ask within the
bar (room for two index versions by slimming the index answer, not by raising the share); **5** the 6.5 s book headline explained;
**6** the kernel guard and the risk-off test; **7** zero-copy leftovers and the brief corrected (aliases to refusals, F2 table).

Then one run, both tiers, recorded in BENCHMARK.md section 23 and the brief:

| Proof | Must show |
|---|---|
| `RiskSideBySideTest` (16), `RiskSideBySideCadTest`, `RiskMaxPartsSideBySideTest`, `ConsumersSideBySideTest` (117), `HomesSideBySideTest` | 0 differences, mapped and heap, with `-Dsbs.blas=auto`, and again with `-Dsbs.blas=java`; parametric within relative 1e-12 only |
| `PackagedVarGoldenTest`; drishti-risk `MarketRecordedIT`, `CcrRecordedIT`, `VarHotFileTest`, `BlasResilienceTest` | green; BANK 167,372,692 / 210,131,972 by name; which linear algebra each ran on is in the result |
| `ExposureSideBySideTest`, `ExposureHomesSideBySideTest`, `SimmSideBySideTest` | 0 differences, both tiers (SIMM on heap is new) |
| `RiskSpeedCheckTest -Dspeed.gate=true -Dspeed.pages=true`, 100,000 positions, each tier | `figures_differ` 0; `page_bar` "2s" for all seven families (bank, desk, book headline, tree, book positions, position, Home), or "3s" with every page over 2 s named with its cause; warm repeat 0 misses; cache bytes and evictions; resident memory of both paths; the engine card saying OpenBLAS or Java with the reason |
| Second viewer and second date | a desk-limited viewer alternating with the administrator, and one user alternating two dates: p99 and max per alternation within the bar with `hot: 1` as shipped (not raised for the run) |
| `PreparedDateTest` | green: the ask at start told "preparing" within 2.5 s; first ask after ready; every ask during a reload 200 and within the bar; commit to ready time stated; restart on the kept image |
| CCR, if it is to flip | section 3's three conditions |
| Guards | the new kernel guard, `ShapedAnswersGuardTest`, `CachesWeighedInBytesTest`, `ArchitectureRulesTest`, `ApiSurfaceTest`, `EngineHostTest`, `SessionsTest`, `AnswerCacheTest`, risk off |
| Known red, accepted | `MarketKitIT` (certificate work, i9): named, with the unchanged four checks |

With those green and the four decisions taken: GO for `var.route` and `var.consumers.route`; `exposure.route` and `simm.route` on
their own line.

## Formal gate

Fable, 2026-11-28, 17:47. Read only: `git show` / `git diff` on drishti `origin/r2/speed-host` `f09ce7cf7`, drishti-engine `a7fc6db`,
drishti-risk `1623ffd`; the logs of RUN 6, 7 and 8 in `~/drishti-bench-scratch/speedA`. Nothing was built or run. The lane worktrees
are clean at those commits; the tested Risk JAR (16:28:19) has the content the `1623ffd` poms describe (javacpp tools kept, no
`Slf4jLogger`, no Mojo classes).

**VERDICT: GO: flip `var.route` and `var.consumers.route` to `engine` in i8.** `exposure.route` and `simm.route` stay `in-tree` (i9).
The seven fixes are resolved in code with tests, the logs show what the lane claims, the brief carries the owner's decisions. The GO has
five conditions on the flip commit (below); none needs the gate run again, the i8 drill is their run.

### The seven fixes

| Fix | Verdict | Where (at `f09ce7cf7`) |
|---|---|---|
| 1. No unknown version in a kept stamp | resolved | `LakeInputs.UNKNOWN`, `unversioned` (115 to 133); `HostedEngine:643` (no stamp, so no single flight and no put) and `:815` (no look-up); `EngineHostTest.anAnswerOverASourceWithNoVersionIsNeverKept` |
| 2. No stale answer kept after a write | resolved, by a cleaner design than asked | the forced stale and the write count are gone: stale means "a version moved" and nothing else. `SourceRegistry.written` (521 to 538) then `Engines.inputsChanged` = the data-version look (`HostedEngine:341`); callers `VarConfiguration:267`, `ExposureConfiguration:118`. A read that finds its input moved is `ENG-5025` and the session is discarded (`LakeInputs.refused`, `HostedEngine.askSession`). Three tests (EngineHostTest two, DeltaSourcePluginTest one); statistics and backtesting green on both tiers |
| 3. Whole-history stamp | resolved | `LakeInputs.versions` (484 to 486): the table's own version; count and newest date only when the source names no table version (a stated fallback) |
| 4. The reload ask | resolved | answers looked up by the stamp over the data as it is now, before a session (`HostedEngine.doAsk`, `currentStamp` 803 to 824). RUN 6: 403 asks, all 200, slowest 734 ms. No share raised. The look-up keeps the visibility in the stamp and the output gate on every answer |
| 5. The 6.5 s book headline | resolved | `hot` counts business dates, `viewers: 8` per date (drishti-engine `Sessions`, `SessionsTest.hotCountsSnapshotsSoTwoViewersOfOneDateNeverEvictEachOther`; `market-risk.yaml:71`). RUN 6: two viewers in turn max 31 ms, book max 20 ms |
| 6. Guards | resolved, one gap | `KernelNamesNoEngineTest` green (`testing/drishti-it`), one KNOWN entry (kernel `application.yaml` imports three banking engine files; i9). Gap: its pattern does not hold the bare ids `market-risk` and `ccr` (the kernel is clean of both today: 0 matches). `RiskOffTest` green in RUN 8 (red in RUN 6 and 7 for the test's own two faults). Retired keys: `module.yaml` `retired:` on the three routes and `settings.gone` (5 names), refused through `RetiredNames`; `ModuleSettingsSiteSetsTest.theRetiredR2RouteAndZeroCopyNamesStopTheStart` |
| 7. Zero-copy leftovers, the brief | resolved | removed from both tests and BENCHMARK; the brief rewritten |

Also confirmed: single flight re-reads the cache as the owner and hands a failure to its waiters (`HostedEngine.singleFlight`);
`disk-gb` 20 by default on both engines.

### The run logs

| Claim | Log | Seen |
|---|---|---|
| VaR side by sides, mapped | RUN 6 | `RiskSideBySideTest` 17 of 17, every line "differences 0" (history 462,723 numbers within 1e-12); CAD, max-parts, Consumers (117 answers, 58 records), Homes (12 tables, 1,054 rows), goldens green |
| VaR side by sides, heap | RUN 7 | Consumers, Homes, goldens, `RiskSideBySideTest` 17 of 17, 0 differences. CAD and max-parts not run on heap |
| Speed gate | RUN 6 | `gate_failed: []`, `page_bar: 2s`, `figures_differ: 0`, every family `aspirational: true`, warm repeat 0 misses, cache 121 of 140 MB, 0 evictions; linear algebra: Java, with the reason |
| Guards | `host-tests.log` | EngineHostTest 18, DeltaSourcePluginTest 24, ArchitectureRulesTest 37, the kernel guard 2, ShapedAnswers, CachesWeighed, ApiSurface, ModuleSettingsSiteSets 5: green |
| drishti-risk | `risk-tests.log` | `MarketRecordedIT`, `VarHotFileTest`, `BlasResilienceTest` green; `MarketKitIT` red (known); the reactor stopped there, so `CcrRecordedIT` did not run (green in RUN 5) |
| CCR | RUN 6 | Exposure (12) and ExposureHomes green on mapped; SIMM not rerun |

### Conditions of the GO (with the flip commit)

1. **The flip is not on the branch.** `config/engines/var.yaml:27,29` and `modules/banking/java/banking-service/src/main/resources/engines/var.yaml:27,29`
   still say `in-tree`. The flip commit changes exactly these four lines (exposure.yaml and simm.yaml untouched), regenerates
   CONFIGURATION.md, corrects the "in-tree (default)" words in the code comments and `module.yaml`, and adds one test that reads the shipped
   defaults (VaR two on `engine`, exposure and SIMM on `in-tree`).
2. **The Risk JARs must be where a default start looks.** The index repository (`platform.yaml`, `make_bundle.py`) does not name
   Drishti Risk. After the flip, a server with an empty `lib/engines` refuses every VaR figure in one sentence (`RiskOffTest`) although
   the in-tree code is installed. So before the drill: the build and the bundle place the two JARs (built from `1623ffd`), every lane
   that reads VaR on the default configuration (browser, console, the owner's stack) has them, and the release notes say it with the
   rollback (`DRISHTI_VAR_ROUTE=in-tree`, `DRISHTI_VAR_CONSUMERS_ROUTE=in-tree`). This was an owner question of the pre-read (section 2,
   end) and is not among the brief's five decisions: add the owner's word.
3. **Correct three sentences** in the brief and BENCHMARK section 23. (a) "A load through the server's load signal is seen at once" is
   true for the connectors only: `LoadService` does not tell the engine host (the only callers of `inputsChanged` are the two
   publishers), so the host sees a server load at its next poll (up to 10 s). Say that, or call the look from the load signal with a
   test. (b) `PreparedDateTest` was green without `-Dspeed.gate=true`; its gated assertion (ready within 20 s of the commit) would
   have failed at 20,951 ms. Say "green without its gate assertions". (c) `CcrRecordedIT` not run in this round; CAD and max-parts
   mapped only.
4. **The guard's pattern** gains `market-risk` and `ccr` as bare ids (it passes today).
5. **i9 carry-in, written down**: SIMM on the engine route names its missing input (DRS-1002) before the missing engine; the kernel
   guard's one KNOWN entry; two dates in turn at 100,000 positions never measured (one date in that lake; mechanism proven by
   `EngineHostTest` and the two-viewer run).

### The external writer's commit: 21 s to ready

**Acceptable for i8; not a blocker. Owner decision (2026-11-28 17:47): accepted for i8; an i9 item** (the 15 s bar for an external
writer's commit: stale 10.6 s and ready 21 s today). What happens in those 21 s, from the code and RUN 6: every ask is answered (403 of 403 with 200,
slowest 734 ms); every answer is of one version and its stamp names that version; a read that would mix versions is refused as
"preparing" and its session discarded; from 10.6 s the answers carry the stale note; at 21 s the prepared new version answers (first ask
26 ms). The first 10.6 s are the Delta connector's `refresh-seconds` (10), which bounds in-tree in the same way: no path sees an
outside commit sooner. The engine adds about 10 s of preparation during which users keep reading, where in-tree makes the first user
wait for the reload. A capture's publish is seen at once. The 15 s bar moves to i9 with its cause named: the host waits for its own poll
after the connector's refresh, and the preparation rebuilds the whole book (4.8 s open plus the prepare asks).

### Stated, accepted for i8

Java linear algebra in the engine (`auto` falls back because the JAR leaves out `Slf4jLogger`: deterministic, logged, on the engine
card); the F2 readers and the official capture in-tree; the 29 refusals; a restricted viewer gets row-rule figures and a 3.8 s first ask;
the engine path still reads `VarService.scoped` and `VarBook` (nothing of in-tree VaR is deleted); `MarketKitIT` red; the i9 speed
targets of BENCHMARK section 23.

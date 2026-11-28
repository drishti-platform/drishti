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

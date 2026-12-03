# i9 split: i9a · i9b · i9c (owner 2026-11-29)

Rule: each release has one drill and a Fable gate (i9a and i9b also a Fable design gate at the start). Risk is finished in i9a;
the three are sized about even (i9a large, i9b large, i9c medium-large).

## i9a — risk complete
1. i8 carry-in (docs/plans/I8_CARRY_IN.md): genomics contracts/tables/Home-as-person, `drishti.py stop --data-dir`, maps/BI/pivot
   timeouts, console image verified, snapshots re-recorded after review, skipped setup/start rows back on.
2. VaR on the engine: per-route shape tests, then `var.route` back to `engine`; F2 readers (BI pivot, MR cube, Flight, explain) +
   official capture to the engine; close the 29 in-tree refusals; step 10 (remove the in-tree VarBook dependency); speed beyond
   the i8 bar; OpenBLAS in the packaged server (bit-identical proof).
3. CCR on the engine: flip exposure + SIMM with prepare triggers, 10K speed check, SIMM heap; same shape-test machinery.
4. Kernel application.yaml engine imports → module host; KernelNamesNoEngineTest exceptions removed.
5. Packs: PackAccess.reconcile fires listeners on peers; unknown DRISHTI_PACKS name refused under the production profile.
6. (moved, owner 2026-11-30) Elements 3.4 / Rachana 1.2: Fable check + tags in the product repos in i9b's timeframe; Drishti pins and adopts them in i9c. Tools 1.1.1 stays.
7. Speed: README generator (710 s → ~60 s), external-loader readiness ≤ 15 s, /help/elements-api page.
8. Drill tooling: reuse a passed gate at the same commit, workers by CPU, tests own their env, staged mode in drill.sh,
   test_run_configs ignores data/.

## i9b — platform depth
1. Microkernel hardening (I9_MICROKERNEL_HARDENING.md) + common engine behaviour in the engine API interfaces.
2. Platform engines wired: python, genomics-workbench, indicators; capacity + query.
3. One-way audit rows: four switch stores, Jinja entity pages, browser risk maths, facts_expr → Rachana-EL, F7 javacmd error base. [3-rest: carried to i9c (owner 2026-12-02)]
   (Lake 0.9.3 rows moved to i9c, owner 2026-11-29.)
4. Console lake maintenance API + Delta commits/protocol/properties on the table page. [carried to i9c (owner 2026-12-02)]
8. (owner 2026-11-30) Drill speed: drishti-modules-it's engine classes share ONE built lake and ONE packaged server per lane
   (today each builds its own lake and starts its own server(s): ~100 min of class time, java21 lane ~2 h); modules-it as its own
   stage-2 lane; forks by RAM. Target: that lane 20-30 min. Guard test (ratchet, list may only shrink): a test class that starts
   its own PackagedServer or builds its own lake fails unless allow-listed with a reason (server-wide state changers only).
   The SAME guard for Python/browser tests (owner 2026-12-01): the i9a drill's browser lane ran 1 shared server + 5 per-file servers
   (pybi, bilive, bimulti, bireports, analyse fixtures, ~7.8 GB); convert them to the lane server or allow-list with the state they change.
26. Side-by-side + heap (Fable diagnosis ~/drishti-bench-scratch/plans/i9b-sidebyside-diagnosis.md, 2026-12-01): 2.1 hot dates on the
   lane engine server + evidence copied on exit, and the shared lake on --exposure demo (running); P1 engine kit eviction grace
   (DONE in engine 535f37f; the Drishti host must call sessions.grace(Duration.ofSeconds(policy.graceSeconds())) — in the B3 lane,
   which owns HostedEngine after B1); P2 Risk MarketExtras read per need and counted honestly (after the follow-ups lane leaves drishti-risk); P3 kernel
   holder hunt: ~1.2 GB live at start outside the budget (JFR old-object run when load allows) -> Fable review of the fix.
27. B3/S2r carry-ins (2026-12-01): Risk VarBook's position cache now defaults to 0 (no maxMemory read; risk 236e9a3), so the
   heap tier sums on each ask — S2r must reserve the cache from the engine's budget (MarketBookReservationTest broke when the
   follow-ups lane tried; do it with the budget wiring) and measure VaR answer time before/after; the host passes the engine
   kit's snapshot grace (item 26); run the new kit rules on the five platform engines (only a source grep so far).
28. Docs rewrite carry-ins (2026-12-01): test_docs_gates `holds_only_what_is_built` fails on TEST_SERVERS_REPLAN.md on
   i9b/develop (pre-existing; a plan note in shipped docs) — fix before the drill; 14 help pages are over the new 350 KB page
   budget (changelog 1.8 MB, configuration 1.3 MB, VaR guide 0.9 MB, ...) on a no-growth list — split them in the docs rewrite.
29. DONE 2026-12-01 bd1861aedc (hash from lake inputs only; build 1,288 s -> ~300 s under load, 116 JVMs -> 3-6). Lake hash drift (2026-12-01): lake_cache.py's hash includes the lake-jar CRCs inside lib/*-exec.jar, so a rebuild of the
   same commit (or any commit that does not touch lake inputs) can change the hash and force a fresh lake build (~minutes, heavy).
   The hash must cover only what shapes the lake: testdata, loader/lake library VERSION + source digest, build options
   (exposure set, dates) — reproducible across rebuilds. Fix before the drill (drill rule: lakes built once, alone).
30. Operator files (2026-12-01, 5a22a1ec61): uninstall/archive/bindings/placement no longer write operator files; guards
   OperatorFilesGuardTest + test_no_operator_writes.py (shrink-only). OPEN for the owner: SettingProposals and the console's
   config_editor.py still write application.local.yaml (recommendation: settings edits become drishti_override rows, scope
   'setting', like connectors) -> OWNER 2026-12-01: KEEP application.local.yaml writes in i9b (the two baseline entries stay, with
   reasons); settings edits as database rows go to i9c (item 10 there). To run: test_admin_artifacts_browser.py; regenerate CONFIGURATION.md (rows were added by hand).
31. Heap review (Fable, ~/drishti-bench-scratch/plans/i9b-heap-review.md, 2026-12-01): B3 lane takes its nine items (S1 JARs,
   host-granted position cache, trim order, refuse only after trimming other dates, no raise-heap texts, squeeze detector, lower
   memory-mb, per-engine answers share, evidence acceptance). Lanes: D1 DONE ea056a65d5 (index ~153 MB -> 18.3 MB measured, one SearchScope for Delta/Iceberg/files; step c not needed; was: c needs a Fable
   spec), D3 lake build speed + item 29 hash (running), D2 derived pages on disk, D4 reference-chain run, D5 exposure floors from a
   wider matrix (drill keeps the committed 8 sets); R1 Risk zero-copy (Opus) after the drill unless `[D` stays > 60 MB after B3.
32. PackAccessTest.adminsLoadAndUnloadPacksThroughTheOverlay (drishti-modules-it): POST /admin/packs/genomics/load answers 400
   (found 2026-12-01 by the develop-green lane; body not read). Likely the operator-files change (5a22a1ec61) or B5 — investigate
   before the drill.
33. Open checks for the pre-drill review (2026-12-01 evening): (a) items 22/24 landed 64fd00c939 without a browser run (load 33,
   no jar) — the mini-drill runs E-pristine + the 7 own-server files once; (b) the 7 own-server files all kept their own server with
   written reasons (api_sweep, command_sweep, var_parts_shown, var_regulatory, pack_designer, alerts, editors) — Fable checks each
   reason (owner rule: own server only for server-wide state changers); pack_designer re-measure pending; (c)
   tools/test_affected.py::test_the_key_changes_with_the_loader fails on develop (pre-existing) — fix; (d) item 20's hand-written
   "Generated by" notes in four pack scripts must equal make_packs.py output (test_pack_layout + make_packs --check with a jar);
   (e) item 32's pushed commit 8cb9ee716f was not re-run (PackAccessTest, PackReloaderTest).
   (f) module call guard 55223bcc48 (DRS-1039 + DRS-1050; spec's DRS-1040 was taken): tests not re-run after the code renumber;
   (g) MicrokernelBoundaryGuardsTest G6 red on develop: PlatformHome/HomeTables use DEGRADED/DOWN literals (Homes) — use Health words;
   (h) settings_catalogue --check: 3 old problems (help.yaml, DRISHTI_JVM_DEFAULT_HEAP, lens home.titles) + CONFIGURATION lens drift;
   (i) drishti-api-surface.txt / kernel-api-surface.txt drift (HitIndex/SearchScope) — regenerate and review.
   (j) snapshot golden `home-markets` (retired Markets landing) still tracked — remove with its snapshot_pages entry; (k) phase-2 Home
   images (tests/snapshots/homes/) are review pictures, not pixel-compared goldens — decide in i9c whether to compare them.
   (l) after the B3 docs fill-in 29a14f079a: `docs generate --check`, tools/test_docs_generated.py, test_docs_consolidation.py and
   settings_catalogue --check not re-run (need a server jar) — run in the mini-drill gate.
   (m) mini-drill: open the Trade Sutra for one WSS, one SwapOne and one ICI trade and confirm MATURITY_DATE shows (document path).
35. Heap fixes 2 (Fable ~/drishti-bench-scratch/plans/i9b-heap-fixes-2.md, 2026-12-02 02:02, from the D4 measurement): BEFORE THE DRILL
   M3 VarMatured single-trade fetches (73 full GCs before ready), M2 squeeze detector counts young pauses, M1 engine answer caches not
   joined to the budget (start order), D2 derived pages on disk if proof + parity pass. i9c: off-heap answer tables (Engine 0.1.2),
   X1 audit log rewrites its 512 KB segment per event, the rest of the plan. Expected at rest ~535 MB with D2 (624 today).
   M1b NOT merged (wip/i9b-m1b): no speed gain (828 s); i9b keeps M1 as is (RiskSideBySide ~13 min, 0 squeezes) -> i9c item 3.
   M3 DONE 295578700d (full GCs before ready 73 -> 0; ready 54 s -> 26.3 s). Open: the maturity column is absent on the shared lake
   (VarMatured logs it at INFO) — FOUND: union column needs all six sources; moved to i9c item 11 (document pass stays in i9b).
   D2 DONE 38142560e0 (heap at rest 642.8 -> 551.2 MB; HeapPages proven 99.9999% of DataNodes; parity test green). Open: browser
   check of group pages + type-ahead on disk pages (mini-drill); macro-groupings stays on heap (no one-pass read).
34. Item 24 is NOT fixed (2026-12-01 23:00): lane servers started by pytest runs stay up after the run (15 found, ~38 GB, folders
   present, parent systemd) — the session-end stop does not fire and the reaper only looks for deleted folders. Fix: stop on session end for
   real (test it with a real pytest run), and reap a lane server whose owning pytest process is gone and that no live run attached to.
25. DONE 2026-12-01 (kit ccf2039 names by key + optional inputs; risk 7c4cfb6 no law skips). Kit absence law vs optional inputs (Risk step 6, 2026-12-01): a TCK case cannot carry an optional input that changes the answer
   (binding CSA, DRC/RRAO rows, FX conversion, limit rows) because the absence law fails when an undeclared optional input moves
   the answer; those inputs are therefore only covered where they have no effect. Fable to decide in the kit spec (declare optional
   inputs per output, or scope the law) before Risk 0.2.1 is tagged.
24. Orphaned lane servers (found 2026-12-01 14:05): two shared lane servers (pytest lane registry) outlived their pytest runs by
   8 h (parent systemd, registry folder deleted). lane_servers must stop its servers at session end and the drill monitor must
   reap a server whose registry folder is gone.
23. Host-side JavaCPP: the Drishti server (engine host) sets org.bytedeco.javacpp.cachedir = <DRISHTI_TMP_DIR or data/tmp>/javacpp and
   maxPhysicalBytes=0 ONCE at start (engines read no system properties; Risk NativeBlas no longer sets them, item 19 step 4).
21. Product findings from the shared-server phone tests (2026-12-01): touch targets < 44 px (Build "for you" list, BI grid cells); /asof
   404 for trade 1000001 ("no source holds"); /help/search timeout under load. Fix (Sonnet, short specs) before the drill.
22. Snapshot goldens on S1 differ (S1's test connectors/modules/inbox/help count): RECOMMENDED (B) a shipped-config window on S1 for the
   pristine phase (snapshots show what a customer sees); (A) re-record on S1 after owner review. Owner decides. Also: drill.sh must run
   `-m pristine` first; 7 browser files still own (editors, api_sweep, command_sweep, var_parts_shown, var_regulatory, pack_designer,
   alerts); pack_designer 298-361 s at load 50 (re-measure quiet).
20. Duplicate-code ratchet red: Python copy-paste grew 284 → 589 duplicated lines during i9b lanes (tools/duplicates.py --report names the
   groups). Fold into shared helpers (Sonnet, after the browser/Java sharing lanes finish) BEFORE the Fable microkernel review; ratchet green.
19. Drishti Risk kit compliance: MarketKitIT/CcrKitIT red on the engine kit's scan `closed` check (29 findings market, 164 ccr) and the
   coverage gate — red since i8/i9a ("known kit findings"), unchanged by the i9b pins. Fix (or a reasoned kit exemption) before Risk's next
   release; for the Fable review: is the kit's `closed` scan right, or are the engines leaking non-API types?
18. BEFORE the i9b drill: restore route-shape coverage of provenance.matured (lost in d8b053a49d when 32 recordings moved to the shared
   lake, which holds no matured trades): add a small set of matured trades (e.g. Calypso) to the ONE shared test lake's data so the
   engine route's matured-trades provenance is again compared with in-tree; re-record those shapes; no private lake.
17. Connectors read-only rule (owner 11-14) vs Admin connector editor: Admin save/delete still WRITE connector files and connectors/history
   (found 2026-12-01). For the Fable microkernel review: propose how edits live (ledger/database overrides, template ⊕ override ⊕ secrets in
   memory) so the server never writes connector files; owner decides. Also: BrokenPartsStartTest 'zz-nowhere' missing from packsNotLoaded
   (item 12).
16. Heap review (minimal-heap rule): tools/test_sample_docs.py peaks at 18.4 GB and tools-b at ~25 GB; the lake builder ~20 GB at 8 threads;
   find the holders (Fable review), never raise heap; demo.py's staging pool still sized by cpu_count.
15. For the Fable microkernel review (from the docs audit 2026-12-01): guards G4/G11 name classes that do not exist (supervisor, module
   call guard) and the G-series cite plan files outside the repo (give the guards a home in the repo: MICROKERNEL.md); engine version
   reporting (host says API 0.1, code 0.1.1, build pins 0.2.0-SNAPSHOT, Risk 0.2.0) — one clear versioning story. Docs rewrite target: the
   audit's 10-document set (~/drishti-bench-scratch/plans/i9b-docs-audit.md section 3).
14. Version alignment (found by the index rewrite 2026-12-01): Engine 0.1.0's kit builds against Rachana 1.0.0 and Risk 0.1.0/0.2.0 against
   Lake 0.9.1, while Drishti pins Rachana 1.1.2 and Lake 0.9.2; align Engine and Risk to the platform's current versions in i9b so a fresh
   build from tags needs one version of each product.
13. (owner 2026-12-01) Microkernel documents: audit now (read-only, ~/drishti-bench-scratch/plans/i9b-docs-audit.md), REWRITE when i9b
   functionality is complete and before the i9b drill; the Fable microkernel review covers code AND docs together.
12. i9b finding (lane C, 2026-12-01): BrokenPartsStartTest once failed early on 'zz-nowhere' — a pack-retry timing race unrelated to switches; diagnose before the i9b drill (the test is otherwise red by design until lane H, H-T5).
11. i9a carry-ins from the Fable gate re-read (2026-12-01 06:50): (a) SourceRegistry.written may restart connectors that legitimately hold [carried to i9c (owner 2026-12-02)]
   nothing of the kind (switched-off systems) on every write — verify, bound it; (b) a wholly unknown scope name on the exposure engine path
   may still answer 503 if the engine refuses the resolution ask — test it; (c) the fix14 lane's bi_reports_cross red (no lake ccr-official)
   was a lane-build artefact (8/8 on the RC after clean install) — confirm and document; (d) test_phone_pages_browser over its 300 s budget;
   (e) the webkit, embed and Flight skips; (f) Layers.range files an empty dated partition as valid (Fable review of fix14).
10. i9a carry-in (owner 2026-12-01): relook at the SIMM page snapshots (4.1-6.5% pixel difference at 1366/1920, light+dark); i9a accepted [carried to i9c (owner 2026-12-02)]
   and re-recorded them on the owner's OK; the owner reviews the pages again in i9b.
9. i9a carry-in: a module switched back ON at runtime reloads its source-system packs (PackReloader.desired() + ModuleWiring); un-@Disable ModuleSwitchFollowsTest.
7. (owner 2026-11-30) Portable column types: no BOOLEAN or BIT in any schema (flags as numbers; BLOB stays allowed).
   Convert both complete schema files together (today ~12 BOOLEAN in schema-postgres.sql), the identity mappings, and a guard
   test that fails on BOOLEAN/BIT; with lane C's switch table (O4: 1 on, 0 off, -1 reset).
   NO migrations: both schema files (schema-postgres.sql, schema-sqlite.sql) are fresh and complete (a new database is
   created from them alone; an upgrade notes what an operator recreates). Fable verifies both files: complete, equivalent to
   each other and to the entity mappings, no BOOLEAN/BIT, every table and index the code uses.
6. (owner 2026-11-30) One Fable review of memory footprint (heap, copies, caches, mapped/Arrow use) and execution speed across
   the WHOLE platform: Drishti (kernel, modules, engines, console), Drishti Risk, the platform engines, Lake, Tools, and also
   Drishti Elements and Drishti Rachana (browser memory, render and data paths, compile/serve speed): a ranked list of opportunities, each with evidence (file:line, measurements), expected
   gain, risk and the measurement that proves it. Analysis only, no code; the owner picks what is built. Runs on the released i9a
   (after the merge), building on I9B_HEAP_PLAN.md, the i9a speed JSONs and the SIMM speed accepted for i9a.
5. Alongside, in the product repositories only (owner 2026-11-30): Vyuha requests wave 2 (P1) as Elements 3.5 / Rachana 1.3.
   Starts after i9a's Wave 1 tags (Elements 3.4, Rachana 1.2); one Fable analysis first (backlog vs current Elements/Rachana and
   Drishti's needs, tests to write), then lanes on Sonnet (Opus only where the plan says). No Drishti file; Drishti keeps its pins
   until i9c adopts (pages, data_client.js → rdpSource, Home panels, beside P11 and one snapshot re-record).

## i9c — GenAI, UI, Lake and outward (list as of 2026-12-02 03:00; done-in-i9b items removed)
Microkernel part 2
1. Deferred microkernel pieces (owner O1-A): ask pool + watchdog (MK-2), governor (MK-3), probe child (MK-7), module executors (MK-6).
2. Python engine fold (W2/W3) and wiring the five platform engines into Drishti (owner O2).
3a. i9b drill NON-CORE carry-in (lead 2026-12-02 13:25): RiskSpeedCheckTest#theEnginePathAgainstInTreeAtSpeedPositions — the host's answer cache
   misses on a warm repeat (max_mb 26, 4.5 misses / 8 asks per headline): the known M1 cost (answers counted in the budget); cured by
   E-A (M1b) + E-D (Engine 0.1.2) + the thin book; the i9c measured run must turn it green.
3. Engine 0.1.2: answer tables off the heap (mapped/Arrow) — heap-fixes-2 plan; B3 counts them in i9b. With it: the per-date VaR
   index (VarEngineAsk.index) held by the session/kept image instead of the answer cache, and M1b (origin wip/i9b-m1b: shares sum to
   the total, refused bytes as demand, lending — measured 828 s vs 650 s target, misses ~33K; not merged in i9b).
4. The microkernel review's 9 "later" items (~/drishti-bench-scratch/plans/i9b-microkernel-review.md).
5. Small heap leftovers: audit log rewrites its 512 KB segment per event (X1); macro-groupings derived pages stay on heap.
Data and lake
6. Lake 0.9.4 (stacked on 0.9.3, branch i9c/lake-094).
7. Maturity as a union column: WSS/SwapOne promote MATURITY_DATE/TERMINATION_DT; ShapedColumns reads ICI's nested DATES.END with
   `as: yyyymmdd`; one lake rebuild (i9b keeps the batched document pass; VaR identical either way).
8. Settings edits as drishti_override rows (owner 2026-12-01); operator-files guards' baselines to zero.
9. The demo exposure set back as its own single-server lane once its heap cost is < 100 MB.
UI and products
10. Drishti adopts Rachana level 1.3 (sequence, threads, board, spans in Drishti pages) and the rest of Vyuha wave 2 adoption.
11. Rachana 1.3.1: RCH-011 budgets (Opus) + LibraryExports version compare, PanelView.load/select typing, nested-panel level gate.
12. Elements 3.6: views split under 300,000 bytes; test_live_flash + inputs live-reconnect load races; layout worker transferables.
13. Tables the Homes wait for: indicators, calendar, news (economist Home), stress, margin calls, model runs.
14. Pixel-compare the nine phase-2 Home images (today review pictures only).
14b. Live pages in snapshots: a deterministic replay feed for the shipped live samples (BI Desk wall shows its empty "Listening" state in i9b goldens).
Platform and outward
15. GenAI: one sajha plugin, two backends; GenUI kit follow-ups.
16. Windows CI remaining steps.
17. The 12 risky production items (PRODUCTION_RISKY_TRIAGE.md).
18. (carried from i9b, owner 2026-12-02) Item 3 rest: facts_expr -> Rachana-EL (drishti-console/core/facts.py), F7 javacmd error base, Jinja entity pages (I9B_ANALYSIS P1).
19. (carried from i9b, owner 2026-12-02) Item 4: server lake maintenance API (server/lakes/maintain) replacing drishti-console/core/lake_maint.py; Delta commits/protocol/properties on the table page.
20. (carried from i9b, owner 2026-12-02) Item 10: the owner relooks at the SIMM page snapshots (4.1-6.5% pixel difference at 1366/1920, light+dark).
21. (carried from i9b, owner 2026-12-02) Item 11 (a-f): the i9a carry-ins from the Fable gate re-read, all six.
22. (carried from i9b, owner 2026-12-02) Single-fork heap pressure: 10 DRS-9502 in a one-JVM banking-service run (every server test in one fork, stricter than the drill).
23. (carried from i9b, owner 2026-12-02) Demo documents loaded lazily.
After i9c (owner 2026-12-02): adversarial soak; i10 = RBAC & controls + Drishti Analytics + query engine with BI live tables; i11 = market-risk expansion; i12 = CCR expansion.
Not in i9c: console on Spring Boot (eventually; docs/plans/CONSOLE_ON_SPRING_BOOT.md), Drishti Analytics engine (i10).


## How i9 is built: no fix–build–fix loops (owner 2026-11-29)
i8 lost most of its tokens in loops: drill red → fix lane → rerun red at the gate → fix again. Causes: a default flipped with
Java-only proof; new operator rules not checked against harnesses; fix lanes not running the gate's docs/guard tests; analysis
done after the drill instead of before. For every i9 release:

1. **Analyse once, up front (Fable, one pass).** Before any code: every route/shape/refusal, every consumer (pages, sweeps, Homes,
   sutras, tests) of what changes, the answer keys each consumer reads, and the expected numbers. Output = a checklist + the list
   of tests to write. No Fable re-reads except the final gate.
2. **Tests first (Sonnet).** Shape tests per route, page-key contracts, harness cases; they are red on the old code where
   behaviour must change and green where it must not. Code lanes only make these pass.
3. **Impact scan in every lane before editing:** grep consumers (pages, harnesses that start servers, pack lists, fixtures, docs,
   guards). A new rule lands with its harness updates in the same commit.
4. **Lane exit checklist (no hand-off without it):** `tools/drill.sh --gate` green (docs, PDFs, guards, contracts), the lane's
   targeted tests green, goldens unchanged, docs + PDFs regenerated. One build + one test run; hard cap two; else stop and report.
5. **Behaviour diff before the drill:** answers of every endpoint vs the previous release (key sets + golden numbers); additions only.
5a. **Test-script and drill-script review before the drill (owner 11-29: most i8 reds were test-script problems).** A read-only
   review of drill.sh, drillkit, conftests, stack fixtures and harnesses against the release's product rules: env leakage (owner
   env ini, TMPDIR, caller's Python), servers started without setup, hard-coded pack/sample paths, pack lists after module moves,
   writes under the checkout or tracked files, fixed sleeps/timeouts under load, fixtures behind the API surface. Fixed before the drill.
6. **Mid-release mini-drill:** gate + the affected browser files on the integration branch before the one full drill.
7. **One drill**, staged (browser alone, then the rest), only after 1–6; reds sorted CORE/NON-CORE, one fix lane, one rerun.

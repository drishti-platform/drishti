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

# i9b drill design (Fable, 2026-12-01 08:46)

Owner order: fewest servers and lakes; lanes split further by what server each part needs; less error-prone; ≤ 90 min (55 ideal).

**Plan the first i9b drill for 65-70 min** (55 is at the machine's edge: ~900 thread-minutes vs 22 threads × 40 min).

## Servers and lakes
- **S1 auth** (engine routes, sign-in on, 8g): every reading/saving test of every kind (browser, console, tools, Java engine classes) as token clients; warm at the gate, never restarted; its state changers run last.
- **S2 variant** (4g), one JVM in sequence: in-tree (W1-W2), one restart as var-all (W3). The only reason for a second concurrent server: side-by-side tests ask engine and in-tree in one test.
- **3 own slots** (1.5g): start-time settings or the start is the test (the 3-node net cluster takes all three).
- `open` dropped (clients send a token to S1). **One lake**, verified at the gate, never built in the drill.
- Starts per drill ~160 → ~45; at most 5 test JVMs at once. Owner's stack budgeted 8 GB / 2 threads (measured 6.0 GB, ~0.9 thread).

## Parts (data in tools/drillkit/drill_parts.py, derived from the tests' own marks/ratchets; a guard fails a test in 0 or 2 parts)
N no server · E-pristine (page walk in 4 shards + snapshots) · E S1 clients · P S1+S2 pairs · V S2 var-all · O own slots · L lake writers · X serial changers on S1 · T timing.
Measured note (tools audit, TEST_HARNESS 3.35): the tools lanes start almost no servers (1 own); they are N/L parts whose cost is test time itself.

## Windows
| Window | Min | Runs |
|---|---|---|
| G | 0-8 | build + checks, test-compile once, lake verify, CDS archive, S1+S2 warm, cast seeded, collect-only of every part |
| W1 | 8-18 | E-pristine 4 workers; P 2 forks; O 3 slots; Java unit 3 forks |
| W2 | 18-40 | E 5-7 workers; P 3 forks; O 3 slots; N and L fillers as threads free |
| W3 | 40-48 | X on S1; S2 → var-all + V; net cluster; java25, containers finishing |
| W4 | 48-55 | T alone; reports; servers stopped |

## Error-proofing
Admission by threads+GB (fillers never displace E/P/O); gate refusals (lake hash not built, S1/S2 unhealthy in 180 s, a part fails to collect); HEAD/jar/lake hash re-checked at every part start; stop rules (load > 26 for 3 min or < 12 GB free → stop admission; > 32 for 5 min or < 8 GB → stop the lowest part by process group; > 2+3 test JVMs fails the part); 3 set-up errors in a row abort the part; journal and resume per part.

## To prove before the drill (targeted runs, idle machine)
1 S1 CPU/heap with 6-8 browser workers · 2 start cost saved per converted file · 3 pair classes on warm S1+S2 · 4 Java unit as surefire only after the gate compile · 5 S1/S2 warm-up · 6 thread weights from one W2-shaped run (monitor needs load/CPU columns).

## Conversion still to deliver (order)
1 token clients on S1 (retire open) · 2 browser groups 3-4 (37 files) + pristine 4 shards · 3 Java pairs onto S1+S2 (needs homes roles/exposure tier in the profile) · 4 no class/file > 300 s · 5 Java parts from the gate's build · 6 tools (done: B4) · 7 own-server sharing (LiveStack, SMTP, embed) · 8 a port block per part.
Droppable: decide group 5 stays own; var-all restart → an own slot; console-other one filler.

## drill.sh / drill_plan
Parts as data; budget refusal over 22 threads / 40 GB incl. S1, S2, slots, owner stack; admission loop; servers at the gate via lane_servers ensure; monitor with load1, per-class CPU, JVM-count rule; journal by part; slot("own", 3).
Risks: S1 single point of failure (fail-fast + re-attach); first wave of cross-test leaks (intended); thread weights assumed; owner demo spikes; new machinery proven by targeted runs, frozen before the release.

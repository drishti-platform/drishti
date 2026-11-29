# i9 split: i9a · i9b · i9c (owner 2026-11-29)

Rule: each release has one drill and a Fable gate. The three are kept about even in size (owner: CCR in i9b).

## i9a — VaR on the engine + i8 hardening
1. i8 carry-in (docs/plans/I8_CARRY_IN.md): genomics contracts/tables/Home-as-person, `drishti.py stop --data-dir`, maps/BI/pivot
   timeouts, console image verified, snapshots re-recorded after review, skipped setup/start rows back on.
2. R2 VaR complete:
   - VaR: per-route shape tests against the engine, then `var.route` back to `engine`.
   - F2 readers (BI pivot, MR cube, Flight, explain) + official capture to the engine; close the 29 in-tree refusals; step 10
     (remove the in-tree VarBook dependency); speed beyond the i8 bar; OpenBLAS in the packaged server (bit-identical proof).
   - Kernel application.yaml engine imports → module host; KernelNamesNoEngineTest exceptions removed.
3. Packs: PackAccess.reconcile fires listeners on peers; unknown DRISHTI_PACKS name refused under the production profile.
4. Built products: Fable check + tags Elements 3.4 / Rachana 1.2, Drishti adoption, Rachana 1.1.3 (5 Home panels),
   data_client.js retired, Tools 1.1.1.
5. Speed: README generator (710 s → ~60 s), external-loader readiness ≤ 15 s, /help/elements-api page.
6. Drill tooling: reuse a passed gate at the same commit, workers by CPU, tests own their env, staged mode in drill.sh,
   test_run_configs ignores data/.
7. Windows CI remaining steps.

## i9b — platform depth + CCR
0. CCR on the engine: flip exposure + SIMM with prepare triggers, 10K speed check, SIMM heap.
1. Microkernel hardening (I9_MICROKERNEL_HARDENING.md) + common engine behaviour in the engine API interfaces.
2. Platform engines wired: python, genomics-workbench, indicators; capacity + query.
3. One-way audit rows: Lake 0.9.3 (two Python loaders, three delta-rs writers, VectorBatches), four switch stores, Jinja entity
   pages, browser risk maths, facts_expr → Rachana-EL, F7 javacmd error base.
4. Console lake maintenance API + Delta commits/protocol/properties on the table page.

## i9c — GenAI and outward
1. GenAI: one sajha plugin, two backends; GenUI kit follow-ups.
2. Vyuha requests wave 2.
3. The 12 risky production items (PRODUCTION_RISKY_TRIAGE.md).

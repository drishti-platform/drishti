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
6. Elements 3.4 / Rachana 1.2: Fable check + tags, Drishti pins them; Tools 1.1.1.
7. Speed: README generator (710 s → ~60 s), external-loader readiness ≤ 15 s, /help/elements-api page.
8. Drill tooling: reuse a passed gate at the same commit, workers by CPU, tests own their env, staged mode in drill.sh,
   test_run_configs ignores data/.

## i9b — platform depth
1. Microkernel hardening (I9_MICROKERNEL_HARDENING.md) + common engine behaviour in the engine API interfaces.
2. Platform engines wired: python, genomics-workbench, indicators; capacity + query.
3. One-way audit rows: Lake 0.9.3 (two Python loaders, three delta-rs writers, VectorBatches), four switch stores, Jinja entity
   pages, browser risk maths, facts_expr → Rachana-EL, F7 javacmd error base.
4. Console lake maintenance API + Delta commits/protocol/properties on the table page.

## i9c — GenAI, UI and outward
1. GenAI: one sajha plugin, two backends; GenUI kit follow-ups.
2. Drishti UI on the new products: Rachana 1.1.3 (5 Home panels back to the design), data_client.js retired for rdpSource,
   Elements 3.4 features adopted in pages.
3. Vyuha requests wave 2.
4. Windows CI remaining steps.
5. The 12 risky production items (PRODUCTION_RISKY_TRIAGE.md).

<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i8 final combine: the remaining reds at their causes

Read-only root cause, 2026-11-28 21:50 EST. Tree: `i8/final` at `b2485fb6a`. Evidence: `~/drishti-bench-scratch/i8-final-run-main/`
(`browser-home.log`, `merge-audit.log`, `tools-*.log`) and `~/drishti-bench-scratch/i8-final-rerun/` (`java2.log`, `tools2.log`).
Nothing was built or started; every statement below is from the logs and the sources. What a fix will show when run is marked
"not run".

## Summary

| Red | Product or test | Cause | Fix |
|---|---|---|---|
| Home never draws (3 tests of `test_role_home_browser.py`) | **Product** | No Home Sutra compiles on a real server: none has `match:`, each puts `area:` on a fragment that brings several panels (Rachana 1.1.2 refuses it), and two use a fragment that does not exist. `/home` answers 500. | Section 1 |
| House tests, `[risk]` (5 tests of `test_home_house_browser.py`) | **Stale test** | The test opens `/?landing=today`; One Home removed that switch, so a lens with a Home is sent to `/home`. | One line, section 2 |
| `DomainPacksTest` `statistics-series` | **Test** | Every pack is on by default, so the test now opens a kind routed to a lake store the unit test has no lake for; the samples never answer beside a named source. | Section 3 |
| `merge_audit` 116 items | **Run script** (not a red) | The step ran the tool without its six `--log` files. The same audit with the logs passed in the same run. | Section 4 |
| Generators write the pre-i8 layout | **Tooling; blocks the drill gate** | Four generators still write the old domain and pack placement; the drill runs every generator's `--check`. No user-visible effect. | Section 5 |
| `test_module_rationalisation` lake tables (found here, still red in the rerun) | **Test list** | The "before" catalogue lacks `collateral.simm-parameters` (an R2 addition). | Section 6 |

## 1. The Home view never draws: a product bug

**What the log says.** All three failures are the same server refusal, on `GET /homes/view`, raised through
`drishti-console/routes/role_home_routes.py:55` as an unhandled `BackendError` (so the page is a 500 and `[data-role-home] .dv-view`
never exists):

```
DRS-2002 2 problem(s): [studio.sutra.yaml:17:1 DRS-2010 missing 'match' mapping with at least 'kind',
 studio.sutra.yaml:35:11 DRS-2048 'area' on a use that brings 16 panels: it wires one panel; write the panel, or use a fragment that brings one]
```

`studio.sutra.yaml` is the name `SutraRegistry.check` gives any text it is handed (`compute/drishti-rachana/.../SutraRegistry.java:217`);
the text is the Home's Sutra without its `data:` block (`HomeComposer.java:76`, `stripData`). Line 17 column 1 and line 35 column 11
of the stripped text are `config/homes/external-data/economist.sutra.yaml` line 17 (`rachana: 1.2`, the root) and line 47
(`area: ind` on `use: core/kpi-strip@1`). The stack's person is an administrator; the economist Home is the one opened.

**Three faults. The first two are in every Home, not only the economist's.**

1. **No `match:`.** None of the nine files under `config/homes/` has one (`grep -c '^match:'` is 0 for each). Drishti's grammar
   requires it (`Entities.match`, `required()` is true; Rachana `profile/Entities.java:113`).
2. **`area:` on a use that brings more than one panel.** Rachana lets `area` ride on a use only when the fragment brings one panel
   (`parse/SutraBlocks.java:627`, `USE_ON_ONE`; refused at line 642). The screen fragments of library core 1.2.0 are several panels
   each: `core/kpi-strip` 16 (`k0..k7`, `s0..s7`), `core/tile-grid` 10, `finance/backtest-traffic-light` 5, `finance/pnl-history` 3,
   `finance/margin-call-ladder` 2. The Homes place them with `area:` in 13 places (list below).

3. **A fragment that does not exist.** `finance/stress-tiles@1` (`risk-manager.sutra.yaml:88`, `risk-officer.sutra.yaml:95`) is in
   neither tree: library finance of Rachana 1.1.2 has `stress-table` and `var-tiles`, no `stress-tiles`. It is not in this log
   (the economist's Home does not use it) and will be refused as soon as either risk Home is opened. Every other fragment the
   Homes use exists in 1.1.2.

**Which change caused it.** None of the suspects (the record-panel conversion being undone, packs on by default, Home sections,
a Rachana 1.1.2 regression). The Home has never compiled:

- The Home Sutras were written against fragments that did not exist yet; their own headers say "Not yet run". At `d163fd7055`
  (11-27, "i8 green 3") the pom pinned Rachana 1.0.1, which has no `core/kpi-strip`.
- `core/kpi-strip` arrived in Rachana at `fb3c28ec` (11-28 13:59), two hours after One Home (`4fdb1df265`, 11-28 11:43), as a
  16-panel fragment. The pin moved to 1.1.2 at `2ea4419589` (11-28 14:16). The two were never compiled together.
- No other test compiles a Home: `RoleHomesTest` reads the files with regular expressions (50 tests, green), the console unit tests
  use a stand-in server. `test_role_home_browser.py` is the first real compile, and the only run of it on record is this one.

"Every pack on by default" (`e73f08e253`) only decides which Home the administrator is shown first; any other Home fails the same way.

**The fix (smallest clean one; three parts, not run).**

A. **Rachana 1.1.3, one line: a use's `area` goes on every panel it brings.** `java/rachana-core/src/main/java/com/ash/rachana/parse/SutraBlocks.java`:
   move `"area"` from `USE_ON_ONE` (line 627) to `USE_ON_ALL` (line 625), and the Javadoc at 630 to 631. An area holds any number of
   panels already (`layout.tabs` needs two or more), so "all the fragment's panels in this area" is well defined, unlike `span`,
   `height`, `emits` and `children`, which stay one-panel keys. With it: one case in the fragment tests, the sentence in
   `docs/WRITING_SUTRAS.md` (a use's keys), a conformance case, CHANGELOG, the bundles rebuilt, then the pin in Drishti's `pom.xml:106`.
   This is a language change, small and additive (nothing that compiles today changes), so it needs the owner's OK and a Rachana tag.
   - Without a Rachana release there is no clean way: a Home may not write a panel (`RoleHomesTest:112`), a use cannot be placed
     without `area`, and only the first row could be reached by leaving `area` out (unplaced panels fall in the first area).
     The alternative inside the library (make each screen fragment one panel) is a rewrite of seven fragments and their goldens.
B. **`match: { kind: home }` in each of the nine Home Sutras**, after the `title:` line (the composer binds the document as
   `EntityRef.of("home", name)`, `HomeComposer.java:77`). Written on one line it does not trip `RoleHomesTest:112`. Add one test to
   `RoleHomesTest` that runs `SutraRegistry.check(HomeComposer.stripData(text))` for every Home file, so a Home that does not compile
   fails in the unit lane in seconds and not in a browser lane. Expect a second round from that test: the parse stops the check
   before the expression checks run, so bindings (`$.ind`, column names, fragment parameters) have never been checked either.
   The same edit settles fault 3: the two risk Homes use a fragment that exists (`finance/stress-table@1`, with its parameters), or
   `finance/stress-tiles` is added to library finance in the same Rachana release; the owner's choice, the first needs no release.
C. **The console does not answer 500 for a Home the server refuses.** `drishti-console/routes/role_home_routes.py:56 to 59`: for a
   `BackendError` other than 403 and 404, render the Home shell with the server's code and reason (the pattern of `_failed`, line 46)
   instead of `raise`. Optional for the tests, but a person now sees a blank error page for one faulty Home file.

The 13 `area:` lines on multi-panel uses (they need no edit once A is in): `credit-officer` 51, 79; `quant` 51, 71; `risk-manager`
54; `risk-officer` 54, 90; `trader` 52, 93, 99; `economist` 47; `genomicist` 53; `market-data` 46 (`risk-manager` 90 and
`risk-officer` 97 are the two `finance/stress-tiles` uses of fault 3).

**Open after the fix (not run):** `kpi-strip` puts 16 panels in the Home, each with its own hide, pin and move buttons
(`HomeComposer.applyState` works per panel id). Whether the strip should count as one thing a person arranges is a design point for
the owner once the page draws.

## 2. The house tests: stale, one line

Only the `risk` distribution fails (5 of 5); `all` passes (5 of 5). `tests/test_home_house_browser.py:77` opens
`/?landing=today`. One Home (`57c34ae602`, 11-28 11:59) deleted the lens landings and that switch: in a lens that names a Home, `/`
now redirects a signed-in person to `/home` (`routes/home_routes.py:60 to 61`), so the page under test has no `#lpHero` and no
`[data-house]`. The public landing with the hero and the house is still served at `/?home=none`. This is the approved One Home
behaviour, not a regression.

Fix: line 77, `"/?landing=today"` becomes `"/?home=none"`, and the comment says why. Nothing else in the file changes.

Note for the owner, no action taken: in a lens with a Home the house is now reachable only through `/?home=none`; no link was
checked.

## 3. `DomainPacksTest`: `statistics-series`

`DRS-1001 no source holds statistics-series/NSTAT-V41690973 (asked file; statistics-store, which kind 'statistics-series' is routed to, is failed)`.
The national-statistics pack routes the kind to its lake connector (`pack.yaml:61 to 62`, `statistics-store`, a Delta store on
`worldlake`); the unit test has no such lake, so the connector is failed. The pack's samples do hold the entity, but the samples
"never answer beside real data" (`SourceRouter.candidates`, the comment at lines 175 to 181): a kind with a named connector is not
served by the demo source. So this is the product working as designed; the test's rule is wrong. The skip added in `b2485fb6a`
(`DomainPacksTest.java:72`) lets an entity through when the samples catalogue lists it, and this one is listed. The pack came into
the test with "every pack on by default" (`e73f08e253`). Other routed public-data kinds whose examples are in their samples
(for example `CBSER-BOC-V39079`, central-banks) should fail the same way once this one is past.

Fix (test only): at line 72 skip a lake kind whenever its routed connector is not up, whatever the samples hold; the simplest form
is `if (lakeKinds().contains(ref.kind())) continue;` with `demoHolds` deleted (lines 124 to 132). These pages are proved over the
lake by `H2LakePanelEquivalenceTest` and `UsEquitiesPackTest`. Not verified: whether any lake kind was opened here from samples before.

## 4. `merge_audit`: 116 items

Not a red of the tree. `tools/docs/merge_audit.py` proves the i7k documentation merge against the tag `v2.9.11.i_7j`; items dropped
as duplicates are listed in the six merge logs (`tools/docs/merge_log_*.txt`) and must be passed with `--log`. The run script called
it bare (`~/drishti-bench-scratch/i8-final-run.sh:54`), so every logged item was reported as lost. The real audit is
`tools/test_docs_consolidation.py::test_merge_audit_over_the_tree_finds_nothing_missing_with_both_merge_logs`, which passes the
logs and asserts "127 merged sources audited, 0 items not found"; it ran in the same tree (`tools-docs`, 122 passed, rc 0).

Fix: remove the `merge-audit` step from the run script (the test covers it), or give it the same six `--log` arguments. No file of
the repository changes.

## 5. Generators that still write the pre-i8 layout

Named in `docs/plans/R2_CUT_PLAN.md:1163 to 1164` as an i9 carry-in: `tools/packgen/banking/make_packs.py`, `make_sutras.py`,
`make_data.py` and `tools/packgen/world/make.py` (domain `economy`, deal screens under the trading pack). The plan does not name a
genomics generator.

- **User-visible behaviour: none.** The server and the console read the committed packs; a generator writes only when a developer
  runs it. The committed test data comes from `tools/testdata/make_testdata.py`, whose check is separate (`drill.sh:467`) and whose
  one failure in the first run (`test_the_manifest_matches_the_files_and_the_packs`) is gone in the rerun.
- **The drill: yes, it blocks.** `tools/drill.sh:323 to 325` runs `--check` of every `tools/packgen/*/make*.py` that has one, in the
  static gate. All four have one, so the gate is red in its first minutes. It cannot be carried to i9 as written.
- **Risk until fixed:** running one of them with writing puts files back at the old places. `.github/workflows/windows.yml:78` and
  `drishti-console/tests/bi_report_stack.py:67` run `make_data.py --lake` (lake rows only); whether that path also writes pack files
  was not checked.

Fix (tooling): bring the four generators to the i8 layout (the module and pack placement in `tools/packgen/banking/layout.py` and
`make_packs.py`, the domain in `world/make.py`) until each `--check` is green against the committed packs, with no change to the
committed files. The lines were not enumerated in this pass. Taking the four out of the drill's list is not a fix.

## 6. Also red in the rerun: `test_module_rationalisation`

`tools/test_module_rationalisation.py::test_no_kind_word_connector_or_lake_table_changes`: "lake-tables: before and after differ:
['collateral.simm-parameters']". The table is new with R2; the frozen list `tools/testdata/module_catalogue.before.yaml` does not
have it. Test list: add the table to the "before" catalogue if the addition is approved (the test exists to stop unapproved
changes, so this one line is the owner's call), nothing else.

## Order

1. Section 2 and section 4 (one line each, no risk).
2. Section 3 and section 6 (test only).
3. Section 1 B, with the compile test in `RoleHomesTest`; it shows the rest of what the Homes need before any browser run.
4. Section 1 A (Rachana 1.1.3) on the owner's OK, then the pin; section 1 C.
5. Section 5 before the drill.

<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
-->

# Drishti framework: carried into i9f

Status: proposed (not built): nothing here is built; each row is work the i9f release takes.

Everything the i9e release leaves for i9f, each row with its reason. The release notes list the rows a user can meet under known issues. The Banking
application keeps its own list (`docs/plans/I9F_CARRY_IN.md` in `drishti-banking`).

| Row | Item | Where | Reason it is carried |
|---|---|---|---|
| M2 | Lake per-module tables | `config/lakes/demo.yaml` (the banking tables, about 38 lines, allow-listed in the domain guard) and the table catalogue | The demo lake file is one file in the Lake folder; a module cannot yet bring its own tables into it. The mechanism is Lake's `lake.lakes.files` (0.9.4): a module's own lake file listed there. Moving the banking tables out needs the module to ship that file and the demo lake to be built from the list: a change to how the demo lake is built, proven by the demo drills, not a mechanical move |
| F2 | The sizing planner and workbook | `tools/sizing_planner.py`, `tools/sizing_planner_look` | They size the market-risk and exposure runs. A neutral planner takes the sizing inputs a module declares, and no module declares them yet; the module declaration comes first, then the planner is rewritten against it (a design change, not a text change) |
| M7 | The generators exist twice | `tools/packgen/{banking, var, ccr, sensitivity, trades}` (123 files), `tools/bench/{var_bench,vargen,trades}.py`, `tools/samplegen/src_*.py` | 111 of the 116 Python files compared are byte-equal to the copies in `drishti-banking`. The stock generators (`tools/packgen/common`, the pack and module builders) import them, so deleting the copies breaks the stock demo data build. The split is done in i9f: the stock generators take a generator folder from the module that brings it, and the copies go. Until then a change to a generator is made in both places |
| S1 | SDK test-kit gaps | `drishti-sdk`, `testing/` | The test-kit helper that hosts the stock modules works only with source module folders; `drishti.home` leaked into test JVMs (renamed `drishti.framework`); the ui-kit fragments and `under-construction.yaml` are not in the SDK; `testing/connectors` and `bi/samples` are outside the SDK. An application works around each; fixing them changes the SDK's promised surface, which is versioned with the framework |
| T1 | Operator `--help` text that names banking | `tools/drishti_parser.py` (the `sutra lint modules/banking/packs/market-risk` example and others), the command-line help of the tools | The shipped guard scope (`tools/domain_foreign_words.yaml`) does not hold `tools/`; the text is an example, not behaviour. Replace each with a stock-module example when the command groups of an application are loaded by the framework without naming it |
| P1 | `requirements-polars.txt:15` | `drishti-console/requirements-polars.txt` | A comment names the banking guide and the `mrloader` PVF extract as the reason for the optional install. The loader and the guide move with the application; the comment follows in the same change |
| D1 | `dropin.py:195` | `tools/drillkit/dropin.py` | The drop-in drill's environment sets `DRISHTI_MODULE_BANKING_VAR_*`, `DRISHTI_VAR_*` and `DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT` for the in-tree VaR it used to start. The drop-in lane belongs with the application's own drill; moving it is a change of the lane, proven by one drop-in run |
| L5 | Lake 0.9.5 items | Drishti Lake | (1) Tests that assert what their names promise: the "fixed today (lake.business.today)" route reason through `Routes.route` with the pin set; a loader with the pin and `guard.zone` set takes the zone's date and does not warn; one Python test of the stderr warning. (2) `Lakes.definingFile` swallows a missing listed source (returns null): let it throw, so a broken list cannot let the inbox create a folder file for a lake the missing file defines. (3) One end-to-end inbox load into a table of a listed lake, through the child process, in the shared-server lane. (4) The Python path reads the business pin only from the environment, and the public `RowFeed.open` takes the wall clock. None changes what a user meets today |
| C5 | The Banking command-line groups on a packaged install | `tools/drishti_parser.py` (`varcli`, `expcli`, `frtbcli`, `simmcli` registered when `<home>/modules/banking/tools/<name>.py` is a file) | State at the freeze in the release notes: fixed, or carried and run from the application's checkout. If carried, the fix is one named command folder in the install that the framework's parser loads without naming a module |

A row is closed when its change is merged and this table drops it; nothing is parked by leaving it red.

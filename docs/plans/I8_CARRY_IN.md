<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i8 carry-in

What the i8 drill (stages 2 and 3) found that does not touch a core user function and was not fixed in the i8/browser-fix lane. The
release goes ahead; each row is picked up in the next release's first wave.

| Item | Where | Why it is carried in |
|---|---|---|
| Console image build | `deploy/docker/console.Dockerfile` | The `pip install -r requirements.txt` step needs the Lake wheel from `../lib/wheels`; the Dockerfile now copies `lib/wheels/`, but the image build was not re-run in the fix lane (the wheel is a gate build product, absent from the lane's checkout). Verify at the next container smoke. |
| Genomics contracts are named `<kind>.yaml`, the contract tooling reads `<kind>.contract.yaml` | `modules/genomics/packs/genomics/contracts/`, `tools/testdata/sample_docs.py` | `test_sample_docs` (two tests) cannot find a contract for genomics/gene, sample and variant. Renaming touches the genomics loader kit, two feed pages and the module guide; the genomics module is not a core function. |
| Test data without a manifest entry or contract example | `data/testdata/counterparty-risk/simm-parameters`, `data/testdata/genomics/*` | `test_every_test_data_folder_has_its_example` wants a contract-page example for each committed test-data folder; simm-parameters is committed but not in `data/testdata/testdata.yaml`. Add both to the generator's manifest. |
| Console-library dependent tools tests | `tools/test_matrix_start.py` rows 04 (console, all) and 49, `tools/test_matrix_console.py` | They need a Python with the console's libraries and the Lake 0.9.2 pin; the drill's uv environment has neither, and the owner's console environment is at Lake 0.9.1. They now skip with the reason; run them once with a Python prepared by `drishti.py setup` (the drill should pass `DRISHTI_PYTHON` such a Python and the tests should use it). |
| Visual snapshots (4 files, 136 changed pixels sets) | `drishti-console/tests` snapshot tests | The top bar, the Homes and the admin lists changed in i8: review the 136 changed images and re-record them in i9a. |
| Maps (4 tests) | `drishti-console/tests` maps browser files | Not a core function; looked at with the snapshots in i9a. |
| BI and BI datasets: the reader redirect | `test_bi_browser.py`, `test_bi_datasets_browser.py` | The reader redirect is not a core function; fix with the BI wave. |
| about_hints, phone_pages, sign_links | `test_about_hints_browser.py`, `test_phone_pages_browser.py`, `test_sign_links_browser.py` | Not core: the pages open and work; the checks follow the i8 pages in i9a. |
| api_sweep and command_sweep | `test_api_sweep_browser.py`, `test_command_sweep_browser.py` | Sweeps over every route and command: their lists follow the i8 routes in i9a. |
| test_sample_docs (two tests): genomics contract names | `tools/testdata/sample_docs.py` | Same cause as the genomics contract-name row above. |
| test_net_soak | `tools/test_net_soak.py` | A long network soak, not a core function; re-run with the soak after the combined i8. |

## Added by the i8 final lane (2026-11-29)

- drishti-risk 0.1.0 ships with two known kit findings, fixed in the next release (owner 2026-11-29: release build skipped `MarketKitIT`, ran `MarketRecordedIT` + `CcrRecordedIT`): `delivery / links closed` (javacpp `Slf4jLogger` referenced from `Logger`, resolves nowhere) and `scan / closed` (72 hostcompat findings).
- `deploy/docker/ecs/console.Dockerfile` has no `COPY lib/wheels/` (same cause as the symlink; as in i7n).
- Nine tests that fail under load and pass alone (`flakes.log`): bi_live, bi_reports_cross x2, bi_studio x2, modules_beside_jar G5 and G7 (two runs), page_walk `risk /var MACRO`, render_sign_in.
- The live-port guard's reach: loopback names only, the pytest process only (not the browser it drives), no guard in the tools tests.
- Snapshots row: re-recorded in i8 on the owner's approval. Rows green in `fix9out`: about_hints, bi, bi_datasets, sign_links, both sweeps, maps (except what the resume run shows).

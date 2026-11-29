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

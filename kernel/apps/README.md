<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. -->
# The core's own applications

Each sub-folder is one application of the core, served as a promoted application from the folder the setting
`drishti.genui.kernel-apps.dir` names (default `<home>/kernel/apps`; a relative value is taken under `drishti.home`).

| Path | What it is |
|---|---|
| `jobs/` | **Jobs** (*Admin → Jobs*, `/admin/jobs`): the scheduled jobs of the server by module, a job's runs and its actions. Its document, one page and its scenarios |
| `jobs.brief.yaml`, `jobs.plan.yaml` | the build loop's documents of `jobs`: the approved brief and the frozen plan the page was written from. They sit beside the folder, so they are never part of what the server reads |

**How a page here is made.** A model wrote the page through the GenUI kit's build loop, from the plan's work order only; the compiler and
the kit's checks judged each round, and the run is recorded in drishti-rachana (`eval/results/kalpana-runs.tsv`). No page here is written
by hand.

**What the server needs to serve one.** Its `app.lock` and `review.json`, written by exporting the approved version
(`POST /api/v1/genui/apps/<name>/versions/<version>/export`) and installed with `drishti.py module app-add` into this folder. Without
them, or when an action the application names changed since its review, the server refuses the application and says why
(*Applications*). It also needs GenUI on (`drishti.genui.enabled`).

**Checks.** `GenUiRepositoryAppsTest` (kernel/drishti-server) compiles every application here with the kernel's contracts and holds its
pages to its plan; the scenarios in each `tests/` run on the kit's `test_app` runner (synthetic rows, dry-run writes).

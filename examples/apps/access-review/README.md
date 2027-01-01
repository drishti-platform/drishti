<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. -->
# Access review: an example application

Administrators review who holds which role, keep or remove stale access one person at a time, and manage accounts. A removal of roles or
packs waits for a second administrator. It binds only to the kernel's published user contracts (`kernel-contracts.yaml`).

## What is in the folder

| Path | What it is |
|---|---|
| `access-review.app.yaml`, `pages/`, `tests/` | **the application**: its document, three pages and their scenarios |
| `brief.yaml`, `plan.yaml` | the documents of the GenUI kit's build loop (draft forms, `brief: 3` and `app-plan: 1`): the ask, and the plan the pages were written from. A server carries them with the application (within the file limits) and never compiles or serves them. `yardstick/` is not part of the folder: leave it out of an upload |
| `yardstick/` | the same application written by hand, at language level 1.10, kept to compare. It is not installed, and it is **never shown to a page writer** that is asked to build this application again |

## Checking it

- A test in `kernel/drishti-server` (`GenUiRepositoryAppsTest`) compiles the application and the yardstick with the kernel's action
  contracts, holds the two to the same tables and actions on every page, and holds the pages to `plan.yaml`.
- The scenarios in `tests/` are in the GenUI kit's format and run with its `test_app` tool (described in the
  kit's tool guide, in drishti-rachana) on a version made of the application's three parts, not of the build documents or `yardstick/`. The runner
  reads the pages' structure over synthetic rows and every write is a dry run; it paints nothing.

**One removal is not proven by the scenarios.** `remove-role` sends a list computed from the row (`difference(...)`), which the kit's
runner does not evaluate, so its write is reported as not judged: the acceptance sentence it covers (A3) is not yet machine-proven. The
compiler does check that the expression fits the contract's `roles` input. The yardstick's pages pick a person through page state, which
the runner does not read either, so most of the yardstick's writes are not judged.

## The run record

The build loop's first run on this application is recorded in drishti-rachana (`eval/results/kalpana-runs.tsv`). It shows that the loop's
mechanics work end to end (brief, approval, frozen plan, work orders, three pages that compile). It is one run and is **not** a measure of
the quality of generated pages.

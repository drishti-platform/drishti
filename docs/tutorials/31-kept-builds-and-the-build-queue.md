<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
<!-- help
kind: tutorial
track: build-apps
minutes: 20
level: intermediate
-->
# Tutorial 31 · Kept builds and the build queue

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

An engine that works on a large input (a book of scenario P&L rows, for example) builds it **once** into a **kept image**: a file under the kept folder that every session and every start after it maps instead of building again. This tutorial is the
operator's: where the images live and how big they may grow, the **one build queue** every engine's builds wait in, how a build **streams** its rows to the disk instead of holding them on the heap, what the
**disk guard** refuses and says, and how to have the newest dates ready before anyone asks. Each step shows the UI, the command line and the YAML. The reference is
[ENGINES_IN_DRISHTI.md section 7.7](../architecture/ENGINES_IN_DRISHTI.md#77-kept-images-and-builds); the settings are in [CONFIGURATION.md](../admin/CONFIGURATION.md) under `drishti.engine-lib`, and the measurements in [BENCHMARK.md section 8.8](../admin/BENCHMARK.md#88-engine-streamed-build).

## Time to complete

About 25 minutes.

## Before you start

- The server running ([tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)), signed in as an administrator; a token with administrator rights for the command line (`DRISHTI_TOKEN`).
- An installed engine that keeps images (its first open of a large book is the build this tutorial watches). Without such an engine, Steps 1 to 3 still show the
  queue and the folder, empty, and Steps 4 to 6 say what you would see.
- Nothing else to install. The kept folder is a cache: safe to delete whole while the server is stopped (it is built again).

## What you will learn

- where the kept images live, how much disk all engines may take together, and what the settings are called;
- how builds are admitted: by cores, by each engine's memory fit and by a cap, first in first out;
- what `ENG-5025` (*waiting for a build slot*) means and why the engine is never marked faulted;
- that a build's rows stream to a scratch file beside the image, so a book far larger than the heap builds, and what `scratchBytes` shows;
- what `ENG-5003` says when the disk cannot hold a build, and what to do;
- how to prepare the newest dates in advance with `recent-<n>`.

## Step 1 · See the kept folder and the queue

**In the UI.** Admin → Health: the figure **engine-images** shows the kept folder with its cap and its bytes, the one build queue (running, waiting, the limit and what sets it) and one block per engine that keeps images.

*(screenshot filled in the heavy run: `python3 tools/docs/screenshots.py --guide keptbuilds`)*

**On the command line.**

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/health \
  | python3 -c "import json,sys; print(json.dumps(json.load(sys.stdin).get('engine-images'), indent=2))"
```

**You should see** a document with `keptDir`, `keptLimitBytes`, `keptBytes`, `builds` (with `limit`, `running`, `waiting` and `counts`), `engines` (one card per engine that keeps images, with its `disk` block), `notes` (what is not a fault: images in use that alone pass
an engine's limit) and `degraded`. On a host with no such engine, `engines` is empty and `builds.running` is 0.

**YAML.** None for this step: it only reads the figure; the keys are the next step's.

## Step 2 · The settings

**The YAML.** Site settings (a settings file, or the environment variable beside each key):

```yaml
drishti:
  engine-lib:
    kept-dir: /srv/drishti/cache/engine-images   # DRISHTI_ENGINE_KEPT_DIR; default <data>/cache/engine-images (or <DRISHTI_CACHE_ROOT>/engine-images)
    kept-max-gb: 0                               # DRISHTI_ENGINE_KEPT_MAX_GB: all engines together; 0: half the disk holding kept-dir
    builds:
      cores-per-build: 4                         # DRISHTI_ENGINE_BUILDS_CORES_PER_BUILD: one build per this many cores
      max: 0                                     # DRISHTI_ENGINE_BUILDS_MAX: the most at once whatever the cores say; 0: no ceiling of its own
      force: 0                                   # DRISHTI_ENGINE_BUILDS_FORCE: exactly this many, ignoring the memory fit (Health shows DEGRADED); 0: computed
      hold-seconds: 30                           # how long a timed-out interactive request keeps its place in the queue
```

Each engine's own file sets its disk: `limits.disk-gb` (the byte cap of its images on disk, mapped or not; the least recently used goes first, an image in use never) and `limits.disk-dates` (default 60 business dates kept).

| What decides how many builds run at once | Rule |
|---|---|
| cores | `max(1, cores / cores-per-build)` |
| a ceiling | at most `builds.max` when set |
| memory | a build starts only when the engine's learned peak (the largest of its last 8 builds) fits in its memory room beside the builds already running |
| a force | `builds.force` runs exactly that many; the memory fit is off and Health shows DEGRADED |

The queue is first in, first out; a head that cannot start is passed once, never twice. A build asked while the same image is being built waits for it. The settings are read at start.

**You should see**, after a restart with `DRISHTI_ENGINE_BUILDS_MAX=1`, `builds.limit` in Step 1's figure at 1 with the reason that sets it.

## Step 3 · The first open of a large book waits for a slot

Open the largest book of the engine for a date that has no image yet (a page of the engine on a business date nobody has opened). While another build holds the only slot, a second open waits.

**YAML.** None: the queue is set by the keys of Step 2. **From the command line**, ask for the page as a person would (open it in the browser, or call the engine's route of [API_REFERENCE.md](../guides/API_REFERENCE.md)) and read the answer's words.

**In the UI.** The page says, in words, that the date is being prepared and where you are in the queue:

*(screenshot filled in the heavy run)*

**You should see** `ENG-5025`: *preparing ... since ...: waiting for a build slot: 2nd of 3 (1 building; the limit 1 ...); ask again in a few seconds*. The engine stays up and is never marked faulted; your place is held for `hold-seconds`, so asking again
takes it again. The figure of Step 1 shows `running` 1 and `waiting` 2. To allow more builds at once, raise `builds.max` (and check the memory fit) instead of asking faster. Prepare, event and scheduled asks wait as long as they need; only an interactive request gives up.

The same numbers are the meters of `GET /actuator/prometheus`: `drishti.engines.builds.running`, `.waiting`, `.limit`, `.completed`, `.failed`, `.skips`, `.abandoned`, `.wait.seconds` and `.build.seconds`.

## Step 4 · A build streams its rows to the disk

An engine that must hold a book's rows before it knows their final order asks the host for **scratch rows**: float64 rows written to a file beside the image's part file (`<name>-<hash>.kept.<k>.rows.part`, on the kept disk) through a 4 MB buffer and read in
place through the host's mapper. The engine's heap holds a build's per-row bookkeeping and never the rows times their values; the image is the **same bytes** as one built from rows on the heap. The scratch file ends, and is deleted, when the builder
returns, sealed or failed; after a hard kill the start scan removes the `.part` files by their age.

For an engine that keeps images this is what makes a book of 10,000 trades and 17,000 scenarios (1.36 GB of rows) build in a JVM of `-Xmx128m`: it reserves 16 MB plus 1,536 bytes a position instead of the rows times their values.

**In the UI.** While a large build runs, open Admin → Health again: the engine's card shows `scratchBytes`, what the builds running now hold on the disk.

*(screenshot filled in the heavy run)*

**On the command line.**

```bash
ls -la <data folder>/cache/engine-images/<engine id>/*/        # the .kept image, and while a build runs its .rows.part scratch beside it
```

**YAML.** None: the 4 MB buffer and the scratch file are the host's; there is no key for them.

**You should see** the `.rows.part` file grow while the build runs and be gone when it ends, `scratchBytes` back at 0, and the image's bytes in `keptBytes`. The meter is `drishti.engines.kept.scratch.bytes{engine}`.

## Step 5 · The disk guard refuses a build that would not fit

While the rows grow the host asks Drishti's own disk guard every 64 MB: a build needs about half of what it has written again, plus 64 MB, and the disk must still hold the guard (`drishti.disk.min-free-percent`, default 10, and `drishti.disk.min-free-gb`,
default 20; there is no key of its own). When it cannot, the ask is refused with `ENG-5003`, nothing of the build is left, and the next ask with room builds. The queue admits builds by cores and memory only; the disk is not an admission term.

**In the UI.** The page of the engine says it in words (below); Admin → Caches lists the engines (kept images) folder. **From the command line.** `df -h <data folder>/cache/engine-images` shows the room. **YAML.** The guard is `drishti.disk.min-free-percent` (default 10) and `drishti.disk.min-free-gb` (default 20).

**You should see**, on a disk too full for the book, the page say in words: *the kept images' disk cannot hold this build*, naming the keys above. `ENG-5003` is a limit, not a fault: it does not count toward an engine's quarantine.

**What to do**, in this order: free space on the disk that holds the kept folder; lower another folder's cap or purge dates in **Admin → Caches** (the engines (kept images) folder is listed there); or lower `drishti.disk.min-free-gb` and
`drishti.disk.min-free-percent` if the guard is stricter than the disk needs. Then ask again.

## Step 6 · Have the newest dates ready before anyone asks

An ask of an engine's file can prepare the n newest dates its inputs hold, oldest first, so the first person to open one finds the image mapped and the answer cached. The snapshot word is `recent-<n>` (a malformed word is refused in words, `ENG-3003`):

```yaml
drishti:
  engines:
    <engine id>:                # the engine's file in config/engines/ (the file of your engine)
      asks:
        prewarm: { prepare: true, as: system, snapshot: { date: recent-3 }, outputs: [ var-by-node ] }   # name your engine's outputs
      triggers:
        - { on: start, ask: prewarm }
        - { on: data-version, ask: prewarm }
```

**In the UI.** Admin → Health, the figure `engine-images`: `running` 1 while the dates build. **From the command line**, the figure of Step 1. The dates of the lake's own tables are kept ready by the hot memory instead: `python3 tools/drishti.py hot load --target <table> --date YYYY-MM-DD` and [OPERATIONS_GUIDE.md section 7.7](../guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates); a kept image is the engine's, the hot memory is the table's.

**You should see**, after a restart, the three newest dates built one after another through the queue of Step 3 (`running` 1 in Health) and then opened at once by people: no `ENG-5025` for those dates. The images of dates older than `limits.disk-dates` leave first, and the engines folder never passes `kept-max-gb`.

## Next steps

- [ENGINES_IN_DRISHTI.md section 7.7](../architecture/ENGINES_IN_DRISHTI.md#77-kept-images-and-builds): the design, in full.
- [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md): `ENG-5003` and `ENG-5025` in the troubleshooting table.
- [BENCHMARK.md section 8.8](../admin/BENCHMARK.md#88-engine-streamed-build): the streamed build against the build from rows on the heap.
- [Tutorial 27 · Switches and connector edits](27-switches-and-connector-edits.md): the engine switches of Admin → Engines.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| `ENG-5025` *waiting for a build slot* | the image is queued behind other builds | ask again in a few seconds; raise `builds.max` only after checking the memory fit |
| `ENG-5003` *the kept images' disk cannot hold this build* | the disk is too full for the rows of the book being built | free space, purge dates in Admin → Caches, or lower the disk guard's keys |
| Health DEGRADED with `builds.force` named | the forced count is above an engine's memory fit | set `builds.force` back to 0, or lower it |
| `.part` files left in the kept folder | the server was killed during a build | nothing: the start scan removes them by their age |
| `ENG-3003` naming `recent-<n>` | the snapshot word is malformed | write `recent-` and a whole number |
| the kept folder is large | images are kept up to the caps | lower `kept-max-gb`, the engine's `limits.disk-gb` or `disk-dates`; or delete the folder while the server is stopped |

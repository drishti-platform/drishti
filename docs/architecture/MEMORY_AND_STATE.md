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

# Memory and state

How the server uses memory and where it keeps its temporary state: the heap is read in one place, caches are weighed against it, data that can
be mapped is mapped and shared, and everything temporary lives in one folder of the process's own. How an operator sets the heap and the cache
settings is [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md) section 14; every setting and its default is
[CONFIGURATION.md](../admin/CONFIGURATION.md).

## 1. Principles

Use as little heap as possible. Data that can be mapped is mapped, shared, and held in one copy: the caches, the Arrow data and the mapped files
are shared by the kernel, the modules and the engines. The tiers of data are in [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md) and
[VAR_GUIDE.md](../guides/VAR_GUIDE.md) Part III; they are not restated here.

## 2. The heap is read in one place

`KernelMemory.heapBytes()` is the one read of the largest heap the JVM will use, and `KernelMemory.share(name, fraction)` is a named fraction of
it. `MemoryBudget` asks it; modules and plugins size their caches as a share and never read `Runtime` themselves (guard G7 in
[MICROKERNEL.md](MICROKERNEL.md)). An engine takes its memory from its context, not from here. The heap an operator gives a server depends on
how it is started; the table is OPERATIONS_GUIDE section 14.

## 3. The budget

`drishti.memory.cache-share` (0.5 as shipped) is the share of the heap that every cache in the budget may take together, divided in weighted
pools. Caches are weighed in bytes. When the heap after a collection passes `drishti.memory.squeeze-at` (0.85), the pools with the highest
squeeze order are halved for a minute. Admin → Caches (`GET /api/v1/admin/caches`) lists each cache with its bytes and limit.

## 4. Mapped memory and pinned bytes

A file is mapped only in `FileMaps` (guard G7). The kept images of an engine are mapped outside the heap. After an engine is switched off, what
a running call holds stays mapped and shows as `pinnedBytes` until that call ends ([ENGINES_IN_DRISHTI.md](ENGINES_IN_DRISHTI.md) section 7.3).
An engine's own bound is its `limits.memory-mb` and `limits.disk-gb` (the engine file, ENGINES_IN_DRISHTI section 3).

## 5. The search index

Which kinds of a Delta, Iceberg or file connector are searched is one rule (`SearchScope`):

1. `layout.<kind>.search: true|false` decides the kind when present;
2. else a non-empty `layout.<kind>.type-ahead` indexes it, and the columns' words join its entries;
3. else a kind with neither key is indexed, unless the connector names such a key for some kind (its layout then lists what is searched) or the
   kind is a bulk kind by name (`pnl-vector`, `scenario-pv`, `exposure-path`, `trade-valuation`, `frtb-sensitivity`,
   `position-sensitivity`), which is read by its keys and never searched by name.

An entry keeps the kind, the id, a title that differs from the id and its own subtitle words. The index's bytes are on Admin → Caches as
`searchIndexBytes`. The how-to is DATA_GUIDE "Which kinds are searched".

## 6. Temp folders

Nothing uses the machine's temp folder. The base is `drishti.tmp-dir`, else `DRISHTI_TMP_DIR`, else `<data dir>/tmp/server`. The server keeps a
per-process folder `drishti-<pid>` under it and removes it at a clean stop. The folders of dead processes are listed in Health and never
removed. Child processes inherit the folder through `TMPDIR`, `TEMP` and `TMP`; JavaCPP's cache is `<base>/javacpp`; the command-line tools use
`<data>/tmp/cli`. Stale native-library copies in the base are removed at start. The settings are in
[CONFIGURATION.md](../admin/CONFIGURATION.md); the guards are in [MICROKERNEL.md](MICROKERNEL.md) section 6.

<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-data

Data: one data-source contract (in memory, REST pages, server-side rows, Arrow, live: any feed, a drishti-events subscription among them), backpressure into a grid, and the Arrow client

Bundle `elements/drishti-data/drishti_data.js`, global `Drishti.elements.data`, declarations `elements/drishti-data/drishti-data.d.ts`; layer 4, stability stable, since before 3.7.0, bundle 112,454 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-core`](drishti-core.md), [`drishti-data-core`](drishti-data-core.md), [`drishti-data-rdp`](drishti-data-rdp.md), [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |

The old name of [drishti-data-core](drishti-data-core.md), [drishti-data-rdp](drishti-data-rdp.md): one file holding them all, with the names they export together (documented there, once). It is removed in 3.9.0.

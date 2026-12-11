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

# drishti-events

Events in the page, across tabs and with a server: topics with wildcards, publish and subscribe, request and reply, streams as async iterators, typed topics and checked kinds, routes between the page, the tabs and a server, the library's own events as $events topics, and one clock for every timer (a test clock in tests)

Bundle `elements/drishti-events/drishti_events.js`, global `Drishti.elements.events`, declarations `elements/drishti-events/drishti-events.d.ts`; layer 4, stability stable, since before 3.7.0, bundle 200,944 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-core`](drishti-core.md), [`drishti-events-core`](drishti-events-core.md), [`drishti-events-link`](drishti-events-link.md), [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |

The old name of [drishti-events-core](drishti-events-core.md), [drishti-events-link](drishti-events-link.md): one file holding them all, with the names they export together (documented there, once). It is removed in 3.9.0.

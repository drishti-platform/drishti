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

# drishti-views

Views: whole screens from a ViewModel. The open specification (contract 1.x: a pinned copy of drishti-rachana's spec/1/viewmodel.schema.json) and its validator (normal and strict, the bounds, the refused keys); the painter (paint and its handle): the title line, the strip, the freshness line and the function keys, the panels' frames and their states, the layout (two columns, named areas, tabs, folds, sections, a sticky area, the divider, the container's narrow and medium forms in the phone order); every kind of contract 1 (words, tables, pivots, tabs, charts and maps, the chart engine loaded only when a view has a chart); the frames of the live stream applied by identity in one animation frame, conflated, and a live stream over drishti-events; the &lt;elements-view&gt; element; the fluent builders of views and frames; the registry of panel kinds

Bundle `elements/drishti-views/drishti_views.js`, global `Drishti.elements.views`, declarations `elements/drishti-views/drishti-views.d.ts`; layer 5, stability stable, since before 3.7.0, bundle 316,594 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-core`](drishti-core.md), [`drishti-views-spec`](drishti-views-spec.md), [`drishti-views-core`](drishti-views-core.md), [`drishti-views-kinds`](drishti-views-kinds.md), [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md) |

The old name of [drishti-views-spec](drishti-views-spec.md), [drishti-views-core](drishti-views-core.md), [drishti-views-kinds](drishti-views-kinds.md): one file holding them all, with the names they export together (documented there, once). It is removed in 3.9.0.

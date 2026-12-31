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
# Recipes: Elements in a host

Three hosts use Drishti Elements today: the Drishti console, Rūpaka and a GenUI page. Each recipe says how the host gets the libraries, which libraries it asks for, and
what it must not do. The libraries are named by their fine names; what each holds is in [the guides](guides/README.md), every public name in the
[searchable reference](../gallery/drishti_reference.html), and the sizes a page pays in [LIBRARIES.md](LIBRARIES.md).

Rules that hold in every host: the server computes every figure and the page draws it (a grid sums nothing it was not given, a chart adds nothing up); a
host loads only the libraries a page names; nothing is loaded from a network address.

## The Drishti console

**How the console gets Elements.** The console serves one pinned release tree (`vendor/drishti-elements/<version>/` in the Drishti repository) at
`/static/vendor/drishti-elements/<version>/`. A template names a library's style sheet and bundle with the `BASE` and `ELEMENTS_DIR` globals, and the page loads
more libraries on use. The console never reads a path of its own into the tree: it asks `core/elements_pin.py`.

```html
<link rel="stylesheet" href="{{ BASE }}{{ ELEMENTS_DIR }}/elements/drishti-grid-view/drishti_grid-view.css">
<script src="{{ BASE }}{{ ELEMENTS_DIR }}/elements/drishti-kernel/drishti_kernel.js"></script>
<script>Drishti.elements.load('drishti-grid-live').then((live) => { /* live.LiveSetGrid */ });</script>
```

**A live table.** The console's live pages read `live:<table>` from the server's channel and hand the row changes to the one adapter of Elements
(`LiveDeltaAdapter` of `drishti-linked-live`), which applies them (a newer version wins) and carries the server's `staleSince`. The grid is `LiveSetGrid`
(`drishti-grid-live`); its status chip says `LIVE`, `PAUSED`, `RECONNECTING` and, when the server's mark says so, `STALE since <time>` in the warn tone. A page
never decides a source is stale by its own clock. Steps: [grid tutorial](tutorials/grid.md), [linked tutorial](tutorials/linked.md).

**The ViewModel pages.** A server writes a ViewModel, the page validates it with `drishti-views-spec` and paints it with `drishti-views-core` and
`drishti-views-kinds`; chart panels need `drishti-chart-panels` (ECharts loads only then). See [VIEWS.md](VIEWS.md) and [the views tutorial](tutorials/views.md).

**Do not** copy a library into the console's static folder (one home: the pin), and do not draw a button by hand (use `button` of `drishti-inputs-core`).

## Rūpaka

**What Rūpaka asks of Elements.** Rūpaka draws nothing of its own: a report is a Sutra, the Sutra becomes a ViewModel, and Elements paints it. The console
plugin of Rūpaka (`console-plugin/rupaka`) carries pages and scripts that ask the loaded `Drishti.elements` for the parts they use (for example the chart's
report part), and its designer is the Elements designer kit under Rachana Studio.

| A Rūpaka screen needs | Ask for |
|---|---|
| A painted report of words, tables and charts | `drishti-views-core`, `drishti-views-kinds`, `drishti-chart-panels` |
| Panels that answer each other (brush, filtered-by chips, a time strip) | `drishti-linked`, then the parts `drishti-linked-brush` and `drishti-linked-chips` on use |
| A board that ticks | `drishti-linked-live` (its `LiveChart` draws a rolling line without a rebuild) |
| The designer | `drishti-designer` ([the designer guide](guides/designer.md)) |

**Linked panels.** One page has one frame of columns; each panel is a view of it. A brush on a panel is a filter on the others: the coordinator asks each panel's
server again, and the answer's marks (`partial`, `thinned`, `asOf`, `staleSince`) are shown as pills, never hidden. See [the linked guide](guides/linked.md).

**Do not** add a second painter or a figure computed in the page: when Elements lacks a kind, the kind is added to Elements and the Sutra names it.

## A GenUI page

**What it is.** A page that paints a Sutra an agent published: `<rachana-view>` compiles it and Elements draws it. The standalone sample app vendors a release tree and its
one-file pack (two files: `drishti-elements.js` and `drishti-elements.css`, with a SHA-384 for each in `drishti-elements-pack.json`), and every figure is read from the
server by the Data Protocol (`rdpSource` of `drishti-data-rdp`).

```bash
python3 tools/elements/cli.py pack --libs all --maps --data --out web/vendor/drishti     # the one-file pack; hashes in drishti-elements-pack.json
```

```html
<link rel="stylesheet" href="/vendor/drishti-elements/<version>/drishti-elements.css">
<script src="/vendor/drishti-elements/<version>/drishti-elements.js"></script>
<rachana-view id="view" complete live></rachana-view>
```

**Update in step.** The sample is re-vendored and its tests run with every Elements release (`vendor/refresh.py --elements <checkout>` builds the release tree and the pack and
replaces the older folder). Check the hash of the two files against `drishti-elements-pack.json` ([Installing and using](topics/installing.md#versions-and-integrity)).

**Do not** let rows pass through the agent: the agent publishes table sources; the page reads the rows, and the server computes the figures per filter.

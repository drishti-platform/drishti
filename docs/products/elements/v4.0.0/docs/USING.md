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
# Using Drishti Elements in your own application

Drishti Elements are plain JavaScript and CSS: a grid with a pivot, charts and maps, inputs and forms, a data client, trees, graphs, events, whole
screens from a ViewModel and a designer kit, in small independent libraries (the whole list, with sizes, is [LIBRARIES.md](LIBRARIES.md)). No
framework and no build step are needed. Every file is one you keep inside your own organisation: a copy of the release tree that your own web server
serves. Nothing is loaded from a CDN.

## Install: the release tree

`python3 tools/elements/cli.py dist --out dist` writes `dist/drishti-elements-<version>/` and the same as a zip. Copy the folder to where
your web server serves static files, for example `/vendor/drishti/`. The loader in drishti-kernel finds the other libraries, the style sheets and
the engines from the folder its own bundle was loaded from, so nothing has to be configured.

```
drishti-elements-<version>/
  drishti-elements.json        every library (layer, requirements, size, digest) and every file's bytes and SHA-384 integrity hash
  drishti-elements.importmap.json   the standard import map of the libraries' entry modules, for a host that writes its own ES modules
  LICENSE  README.md  CHANGELOG.md     (the guides under docs/ stay in the repository; the gallery is the tree's live documentation)
  elements/<library>/src/*.js  ES modules (tree-shakable)
  elements/<library>/drishti_<name>.js   the bundle: a classic script, registers Drishti.elements.<name>
  elements/<library>/drishti_<name>.css  the component's sheet
  elements/<library>/drishti-<name>.d.ts TypeScript declarations, generated from the typed JSDoc
  css/        the design tokens (every theme) and the components' shared sheets
  themes/     one complete sheet per theme
  vendor/     the engines (ECharts, CodeMirror, Arrow JS), the map shapes (the world and every country's first-level regions), each with its licence
  gallery/    the live documentation: open gallery/drishti_gallery.html
  data/  config/  brand/
  tools/elements/  build.py and manifest.py (the build tool), with elements/drishti_train.json
```

## A page with a grid

```html
<link rel="stylesheet" href="/vendor/drishti/css/drishti_tokens.css">
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.js"></script>
<div id="grid" style="height: 260px"></div>
<script>
  Drishti.elements.load('drishti-grid-view').then((grid) => {
    new grid.Grid(document.getElementById('grid'), {
      columns: [{ field: 'desk', header: 'Desk' }, { field: 'pnl', header: 'P&L', type: 'number', format: 'amount0' }],
      rows: [{ desk: 'Rates', pnl: 1250000 }, { desk: 'Credit', pnl: -340000 }, { desk: 'FX', pnl: 560000 }],
      getRowId: (r) => r.desk,
    });
  });
</script>
```

`Drishti.elements.load` loads a library with what it requires, its style sheets and its engine, once each, fetching them together and running them in
dependency order; it resolves with the library's API (`Drishti.elements.grid_view` holds the same). The kernel bundle is the one script a page names. As ES
modules, import only what you use: `import { Grid } from '/vendor/drishti/elements/drishti-grid-view/src/drishti_index.js'`; a page that imports modules and
has no kernel script tag calls `configure({ base: '/vendor/drishti/elements/' })` first. As web components: `<drishti-grid>` with its options as a property.
The options of every component are in the [reference](API.md) (a page per library) and live in the gallery.

**Module mode.** A host that is ES modules throughout (and one that adopts the style sheets into shadow roots itself) asks the loader for modules:
`Drishti.elements.kernel.configure({ mode: 'module', styles: 'none' })`. `load('drishti-grid-view')` is then `import()` of the library's entry module (its
address from the loader's table, stamped with the version), the module graph orders the run, and with `styles: 'none'` no `<link>` is added. The default is
the classic mode above (`mode: 'classic'`, `styles: 'link'`). The vendored engines (ECharts, CodeMirror) are classic scripts and load once in either mode.
`drishti-elements.importmap.json` (with its SHA-256 for a `script-src` policy, printed by `dist`) is the same table in the standard import-map form, for a host
that writes `import { Grid } from '@drishti/elements/grid-view'` itself; a browser takes an import map only inline, so the loader does not read the file.

## Pick libraries: two files

A page asks for the libraries of the screen it draws; each brings what it requires (the sizes of the common screens are in
[LIBRARIES.md](LIBRARIES.md#what-a-page-pays)).

| You want | Libraries to ask for |
|---|---|
| a table of a page's own data, sorted and filtered, with no grid | `tables` |
| a grid, a pivot, export, editing | `grid-view` (its engine is `grid-model`; the adapter is `grid-ag`, live rows `grid-live`) |
| a million rows: columns held as typed arrays (the default store for rows in the page once loaded), a window the server keeps current, a pager | `grid-columnar`, `grid-window` (`rowModel`: `'columnar'`, `'client'`, `'auto'`, `'window'`; option `pagination`; measured in [BENCHMARK.md](BENCHMARK.md)) |
| charts | `chart-core` (the other kinds: `chart-kinds`; Vega-Lite: `chart-vega`; a report's charts: `chart-report`) |
| maps | `chart-maps` (and the shapes, see `--maps` below) |
| date pickers, forms, the filter bar, the code editor, the approval panel | `inputs-dates`, `inputs-forms`, `inputs-filters`, `inputs-code`, `inputs-approval`; the everyday controls are `inputs-core` |
| paged, server-side or live rows, Arrow | `data-core`, and `data-rdp` for the Data Protocol client |
| hierarchies: an org chart, a sunburst; the indented tree with measures; spans, sequence diagrams | `tree-core`; `tree-grid`; `tree-spans`, `tree-sequence` |
| networks | `graph-core` (an adjacency table: `graph-table`) |
| the layout canvas, inspector and YAML pane of an editor | `designer` |
| events in the page, across tabs and with a server | `events-core`, `events-link` ([EVENTS.md](EVENTS.md)) |
| whole screens from a ViewModel | `views-core` and `views-kinds`, with `views-shell`, `views-pages`, `views-board` ... as the screens need ([VIEWS.md](VIEWS.md)) |
| the application shell, command line, dock | `app` |

A grid loads its lazy parts by name when an option or an action first needs them (a calculated column, a chart dock, a detail panel, a PDF, a word table); to ship them in the pack, add them to `--libs` or use `--with-uses`. The grid guide's table "[Which lazy part a feature loads](guides/grid.md#which-lazy-part-a-feature-loads)" says which part each feature brings. A grid reads right to left when its `dir` option says so, or when the page or an ancestor carries `dir="rtl"`; its labels follow `setLanguage` once a locale is defined.

```
python3 tools/elements/cli.py pack --libs grid-view,chart-maps --maps world,USA,CAN --theme dark --out web/vendor/drishti
```

writes `drishti-elements.js` and `drishti-elements.css` with exactly those libraries and what they require (deepest first), and
`drishti-elements-pack.json` with the SHA-384 of each file and what is inside. Names are short or full (`grid-view` or `drishti-grid-view`).

| Option | Does |
|---|---|
| `--libs a,b` | the libraries and what they require; `all` is every library |
| `--with-uses` | also packs what the libraries may load at run time by name (their `uses`) and the providers of every registry point they `need`: the painter's parts, a tree's grid layout, the inspector's grid |
| `--maps GROUPS` | copies the map shapes beside the files: the groups `world` (countries and points) and one per country by its three-letter code (`--maps world,USA,CAN`; `--maps list` prints every group); no value or `all` is every shape (7.7 MB) |
| `--theme NAME` | one theme on `:root` (`dark`, `light` or a theme's name); default every theme |
| `--no-engines` | leaves ECharts out when the page loads its own first |
| `--data` | the two shared tables a server formats with, under `data/` |

The code editor reads CodeMirror from `vendor/codemirror/` beside the packed files, which the pack writes when `inputs-code` is packed. A page that mixes a pack and a fine bundle of the same
library keeps the first one registered.

## Where a grid's rows live: `rowModel`

One grid, one API; the rows' store is one option, `rowModel`. Sorting, filtering, grouping, pivot, editing, transactions and export behave the same on every store (one conformance kit and one parity test run them over each).

| `rowModel` | The rows are | Choose it when |
|---|---|---|
| (not set) | columnar when `drishti-grid-columnar` is loaded and the rows are in the page and are not a tree; a datasource makes them the server's; otherwise plain rows | the default |
| `'columnar'` | held by column: typed arrays, words dictionary-encoded, no object per row | many rows, repeated words, grouping, pivot, cross-filtering |
| `'client'` | plain row objects | few rows, rows mostly unique, tree data, a host that reads `rows` as objects |
| `'auto'` | decided from the data: plain rows under `autoRows` rows (default 5,000), when more than half the text columns are mostly unique (over half distinct in the first 1,000 rows), or for a tree; columnar otherwise | you do not know the data in advance |
| `'server'`, `'window'` | the server's blocks; the window of a set the server keeps current | a datasource; a live set |

Pivot (also its live update by transaction), master-detail, the AG adapter's nodes and ids, and filters, sorts and groups answer the same on columnar and plain rows (one parity test runs them on both). Tree data is held by plain rows only: the default picks `'client'` for a tree and `rowModel: 'columnar'` with tree data is refused in words.

The choice is visible: `gridModel.rowModelChoice` is `{requested, name, reason}` and the grid's about shows it. A transaction on columnar rows makes the columns again from the rows after it (a cost of the row count): a feed of many small changes belongs to `'window'` or to `'client'`.

## Moving to the fine libraries

3.7.0 cut each of the nine big libraries (core, inputs, chart, grid, data, events, tree, graph, views) into smaller ones (a page loads only what it uses), and kept the old names as
generated packs for three releases. **4.0.0 removes the nine old names**: no old file, `Drishti.elements.<name>` global, `load()` name, entry module or sheet answers to
them. To find what a folder (a page, a host, its tests) must change:

```
python3 tools/elements/migrate.py --scan <your folder>          # reports; it never edits a file
python3 tools/elements/migrate.py --scan <your folder> --strict # exit 1 while anything is left (an old name does not load in 4.0.0)
```

It reports three things, each with its file, line and what to write instead: a **reach-in** (a path into a library's `src/` that is not its entry: a
module was never public, and the report names the library that holds it now), a **part entry** (a path to a lazy part's entry module, which is a
library now) and an **old name** (`load('drishti-grid')`, `loadPart('drishti-views', 'makers')`, `Drishti.elements.grid`, a pack's script or sheet).
A path inside a comment (a JSDoc type) is listed as a type reference and costs nothing. Folders of Elements' own (a source or a release tree) and
generated bundles are not read.

The names, from the table the kit carries (`OLD_MEMBERS` and `OLD_PART_LIBS` in `tools/elements/migrate.py`):

<!-- name-table: generated by tools/docs/elements_api.py from the manifests (tools/elements/migrate.py --table); do not edit -->

| Old name (removed in 4.0.0) | Stood for |
|---|---|
| `drishti-core` | `drishti-kernel`, `drishti-values`, `drishti-visual`, `drishti-keys`, `drishti-resize`, `drishti-app` |
| `drishti-inputs` | `drishti-inputs-core`, `drishti-inputs-dates`, `drishti-inputs-code`, `drishti-inputs-forms`, `drishti-inputs-filters` |
| `drishti-grid` | `drishti-tables`, `drishti-grid-model`, `drishti-grid-window`, `drishti-grid-view`, `drishti-grid-ag`, `drishti-grid-live` |
| `drishti-tree` | `drishti-tree-core`, `drishti-tree-grid`, `drishti-tree-spans`, `drishti-tree-decomposition` |
| `drishti-data` | `drishti-data-core`, `drishti-data-rdp` |
| `drishti-chart` | `drishti-chart-core`, `drishti-chart-kinds`, `drishti-chart-panels`, `drishti-chart-vega`, `drishti-maps`, `drishti-chart-maps` |
| `drishti-graph` | `drishti-graph-core`, `drishti-graph-table` |
| `drishti-events` | `drishti-events-core`, `drishti-events-link` |
| `drishti-views` | `drishti-views-spec`, `drishti-views-core`, `drishti-views-kinds` |

| Old part (`loadPart`, `'<library>:<part>'`) | Is the library |
|---|---|
| `drishti-inputs:approval` | `drishti-inputs-approval` |
| `drishti-tree:sequence` | `drishti-tree-sequence` |
| `drishti-chart:geo` | `drishti-maps` |
| `drishti-chart:report` | `drishti-chart-report` |
| `drishti-events:worker` | `drishti-events-link` |
| `drishti-events:mock` | `drishti-events-mock` |
| `drishti-events:inspector` | `drishti-events-inspector` |
| `drishti-views:threads` | `drishti-views-threads` |
| `drishti-views:board` | `drishti-views-board` |
| `drishti-views:makers` | `drishti-views-makers` |
| `drishti-views:dense` | `drishti-views-dense` |
| `drishti-views:tabletools` | `drishti-views-tabletools` |
| `drishti-views:pages` | `drishti-views-pages` |
| `drishti-views:icons` | `drishti-icons` |
| `drishti-views:overlays` | `drishti-views-overlays` |
| `drishti-views:shell` | `drishti-views-shell` |

<!-- /name-table -->

Two more things change for a host in 4.0.0:

- **The painter's lazy parts are libraries.** A host that supplies its own libraries to the painter (`options.libraries`) names them by the key of the point they add to (`views.part/pages`, `tree.part/sequence`, and so on). The map part is `drishti-maps` (it replaces `drishti-chart:geo`), the report charts are `drishti-chart-report` (they replace `drishti-chart:report`), and the events worker is a part of `drishti-events-link`.
- **A control's corner is a token.** No component sheet writes a radius in pixels: they draw the `--d-radius-*` tokens (`--d-radius-7` is new), so a theme that sets one token reaches every control. A host sheet that overrode a pill's pixels should set the token instead.

## The module switcher and My modules

`drishti-modules` draws the parts of the module model for a host that has modules (a Drishti console): the switcher in the top bar, the My modules page, the tabs, drawer and node strip of an administrator's Modules page, and the first run of an empty installation. The library asks no server: the host reads its own API and hands the parts what they draw, and answers what the person does.

```js
const M = Drishti.Modules;
const sw = new M.ModuleSwitcher(document, {
  current: { title: 'Risk' },
  lenses: [{ id: 'risk', title: 'Risk', href: '/lens/risk', current: true }],
  modules: [{ id: 'geography', title: 'Geography', family: 'cross-domain', landing: '/home/geography', active: true }],
  onPick: (p) => { location.href = p.href; },     // a lens or a module landing
  onMine: () => { location.href = '/modules'; }
});
topbar.appendChild(sw.element);
M.bindSwitcherKey(document, sw);                    // Ctrl+K (Cmd+K) opens it with the filter focused

const cards = new M.ModuleCards(document, {
  modules, selfService: true,
  onToggle: async (m, on) => (await post('/api/modules/word', { text: M.moduleWord(m.id, on) })).text   // resolves to the sentence, or throws its words
});
page.appendChild(cards.element);
```

Where the server's side of a part is not built, show `M.unavailableState(document, { title, work, needs, endpoint })`: it says "Not available on this server yet", what is missing and the endpoint it will read; nothing is invented. The switch of a pinned module is disabled with its reason as the tooltip, and so is every switch where the installation turned self-service off. Everything is keyboard-reachable (the switcher is an ARIA combobox over a listbox, the tabs an ARIA tablist, the switches `role="switch"`), and the sheet works at phone width and in forced-colours.

## Theming

Every colour, size, radius, layer and density of every component is a CSS custom property of drishti-kernel's token set. The one file is
`css/drishti_tokens.css`; `python3 tools/elements/build.py` writes the themes' table of drishti-kernel (`drishti_theme-table.js`) from it, and
`tools/elements/dist.py` writes one complete sheet per theme to `themes/`.

### The tokens

| Family | Tokens | What they hold |
|---|---|---|
| Theme colours | `--d-bg` ... `--d-bad`, `--d-fill`, `--d-grad-*`, `--d-nav-*` | one block per theme (`data-theme` on `<html>`), the light fallback, and the print palette last; text colours read at 4.5:1 on every ground |
| Fixed colours | `--d-on-color`, `--d-paper`, `--d-on-band`, `--d-band-*`, `--d-scrim*`, `--d-swatch-*` | the same in every theme: white labels on coloured fills, scrims under dialogs, a theme menu's swatches |
| Elevation | `--d-shadow` (per theme), `--d-elev-*` | shadows by role: paper, raised, bar, pop, toast, panel, list, menu, sheet, dialog, drawer |
| Type | `--d-fs-<px>`, `--d-fs-em-<percent>`, `--d-fs-display-<n>` | absolute steps written in px (a component draws the same size whatever the host page's root text size), relative steps, fluid display sizes |
| Spacing | `--d-sp-<px>`, `--d-space-xs` ... `--d-space-xl` | padding, margin and gap steps |
| Radius | `--d-radius`, `--d-radius-<px>`, `--d-radius-pill`, `--d-radius-control` | corner radii (`--d-radius-control`: buttons and text inputs; a pill, 6px in Simple and Simple dark) |
| Layers | `--d-z-bar` ... `--d-z-confirm` | the stacking order of what floats over the page |
| Breakpoints | `--d-bp-*` | the only widths an `@media` may use (a media query cannot read a custom property, so it repeats the number) |
| Densities | `--d-density-data-*`, `--d-density-control-*` | the base text of the three densities (comfortable, compact, terminal) for data (grid, chart) and controls (inputs) |
| Motion | `--d-dur-fast`, `--d-dur-base`, `--d-dur-slow`, `--d-dur-shimmer`, `--d-ease` | `prefers-reduced-motion` sets every duration to 0 |

Components that draw something carry a `@media print` block and a `@media (forced-colors: active)` block.

### Choosing a theme

- **Every theme, switched at run time**: load `css/drishti_tokens.css` and set `data-theme` on `<html>`: `terminal` (the default, dark), `light`,
  `blue`, `green`, `wallstreet`, `crimson`, `crimson-dark`, `terminal-green`, `terminal-crimson`, `terminal-blue`, `simple` (light) or `simple-dark` (flat, one blue accent, hairlines; chart colours `--d-series-1..8`). The list of themes is generated from the sheet: `themes/drishti-themes.json` in the release tree (`elements/drishti-kernel/drishti_themes.json` in the repository) (id, label, light or dark, menu order); a host reads it instead of keeping a list. Without the attribute the default
  theme is used, and the light one when the reader's system prefers light. `Drishti.elements.kernel.setTheme('light')` does the same from code.
- **One theme, fixed**: `themes/drishti-theme-<name>.css`, or `python3 tools/elements/cli.py pack --theme <name>` (`dark` and `light` name the
  default dark and the first light theme): every token on `:root`, no attribute needed.

### Switching themes: Elements owns it

A host page only includes Elements; it never writes `data-theme` itself.

- **First paint, no flash**: `<script src=".../themes/drishti-theme-boot.js">` in the `<head>` (generated from the theme list; no inline script, so a strict
  CSP allows it) puts the theme in force. The page may carry the person's saved preference as `data-user-theme="<name>"` and its default as
  `data-default-theme="<name>"` on `<html>`; `data-bs-theme` on `<html>` (Bootstrap's colour modes) is kept true when the host has it.
- **One rule** (`Drishti.theme.choose()`, `chooseTheme()`): an explicit pick now, else the host's preference (`data-user-theme`), else the pick this
  browser kept (`localStorage` `drishti.theme`), else the host's default (`data-default-theme`), else the sheet's default.
- **The menu**: any element with `data-theme-choice="<name>"` switches the theme when pressed (the entry of the theme in force is marked `active` and
  `aria-pressed`); from code, `Drishti.theme.set('simple')` (or `setTheme`).
- **One event**: `drishti:theme` on `document`, detail `{theme, scheme}`, whoever switched.
- **One optional hook**: `Drishti.theme.onThemeSaved(function (name) { ... })` (or `onThemeSaved`): called after a person picked a theme (never at page load),
  so the host can keep the preference for the person (the console calls its settings API; a returned promise that rejects is ignored, the browser still
  remembers the pick).

### Your own theme

An override after the sheet: set the tokens you change, on `:root` for the whole page or on any element for one part of it. The components follow
at once, charts included.

```css
:root {
  --d-accent: #0a7d5a;          /* buttons, emphasis, the selected cell */
  --d-on-accent: #ffffff;       /* text on it */
  --d-font-sans: "Inter", system-ui, sans-serif;
}
.my-sidebar { --d-surface: #f4f6f8; }   /* one region only */
```

Keep text tokens readable on their grounds (4.5:1, WCAG AA). The density (`comfortable`, `compact`, `terminal`) is each component's `density`
option or `data-density` on an ancestor.

## Connecting to a server

The libraries compute and draw in the browser. A host with a server tells them where it is and answers in the shapes of
[CONTRACTS.md](CONTRACTS.md): live sets and their change history, a pivot page, Arrow and Flight capabilities, Explain, and server pivots whose
totals the browser never recomputes. A host that keeps its own libraries beside these registers them with `Drishti.elements.register(name, ...)`, builds
them with `python3 tools/elements/build.py --root <dir> --manifest <file> --header <file> --elements <this tree's elements/>`, and the loader refuses or
loads them by the same rules.

## Events and whole screens

Two libraries have a guide of their own:

- **[EVENTS.md](EVENTS.md)**: the events libraries (`events-core`, `events-link`, `events-inspector`, `events-mock`): topics, publish and subscribe, a server over SSE or WebSocket, one connection for all tabs, the inspector, a queue that survives a reload.
- **[VIEWS.md](VIEWS.md)**: the painter (`views-spec`, `views-core`, `views-kinds` and the page libraries): paint a ViewModel, the `<elements-view>` element, live frames, datasets, the builders, and maps.

## Versions and integrity

One semantic version for every library (`elements` in `elements/drishti_train.json`, carried by the generated `elements/drishti_elements.json`); what changed
is in [../CHANGELOG.md](../CHANGELOG.md). The same sources make the same bytes, so a hash changes only with the code. `drishti-elements.json` holds each
file's integrity hash for subresource integrity:

```html
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.js" integrity="sha384-..." crossorigin="anonymous"></script>
```

The same file describes every library, so a host can pick and cache them: its `layer`, `requires`, `uses`, `needs` and `provides`, the release it first
shipped in (`since`) and its `stability`, its bundle's `bundleBytes` and `bundleIntegrity`, and the `files`, `bytes` and one `digest` of its whole folder: a
host that caches a library by its digest fetches it again only when one of its files moved. `python3 tools/elements/cli.py dist --since <an earlier
release: its drishti-elements.json, its folder or its zip>` adds `changedSince`: the libraries `added`, `changed`, `unchanged` and `removed` since that
release, worked out from the file hashes, so a host sees exactly which libraries moved.

## Content-Security-Policy

The components draw through the DOM and the CSSOM: no inline script and no inline style are needed, and no `unsafe-eval`. The harness pages and the
tests run under `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:`.

**Trusted Types.** A page may add `require-trusted-types-for 'script'; trusted-types drishti-elements`. Every place the libraries turn text into markup (a toast's `html`, the "more" toast, a chart tooltip's string) goes through one policy, `drishti-elements` (`trustedHtml` in `drishti-kernel`); a host that wants its own sanitizer sets it with `useHtmlSanitizer(fn)`. A guard test reads the sources: no sink without the policy, and no `eval` or `new Function`.

## Moving an AG Grid application

An application written for AG Grid Enterprise's pivoting, row grouping, server-side row model or tree data moves to the grid by
changing the call that makes its grid. The **AG Grid-style adapter** (`drishti-grid-ag`) takes the application's grid options in AG Grid's option
shapes, gives it a grid, and answers the grid API calls and events the application already makes. The grid the person sees is
the Drishti grid (`drishti-grid-view`): its own look, layouts, densities, keyboard, Explain and non-additive totals.

**Drishti Elements never uses AG Grid.** The adapter is a translation layer beside the grid, written from AG Grid's public documentation of
its option and API shapes only: no AG Grid code, package, type files, CSS, class names or look. Your application stops loading AG Grid.
The adapter's API (`createGridFromAgOptions`, `AgGridApi`, the filter translation, the server helpers) is in
[its reference page](api/drishti-grid-ag.md); the grid's design is in [DESIGN.md](DESIGN.md#6-the-grid).

### Step by step

1. **Load the Drishti grid instead of AG Grid.** Remove the AG Grid package, its script and its style sheets. Add Drishti's theme tokens, the
   kernel and ask the loader for the adapter, which brings the grid and what it requires, with their style sheets (no npm, no CDN: the files are
   served from a copy of the release tree, or copied with your application):

   ```html
   <link rel="stylesheet" href="/css/drishti_tokens.css">
   <script src="/elements/drishti-kernel/drishti_kernel.js"></script>
   <script>Drishti.elements.load('drishti-grid-ag').then((ag) => { /* ag.createGridFromAgOptions(...) */ });</script>
   ```

   or, as ES modules: `import { createGridFromAgOptions } from '/elements/drishti-grid-ag/src/drishti_index.js';`, or two packed files
   (`pack --libs grid-ag`).

2. **Change the one call that makes the grid.** Keep `gridOptions` as it is:

   ```js
   // before: const api = agGrid.createGrid(document.getElementById('grid'), gridOptions);
   const api = Drishti.elements.grid_ag.createGridFromAgOptions(document.getElementById('grid'), gridOptions);
   ```

   `api` answers the calls your code makes (`api.setGridOption`, `api.applyTransaction`, `api.exportDataAsExcel` ...). the grid's own
   objects are `api.grid` (the drawn grid) and `api.model` (its engine), for anything beyond AG Grid's shapes.

3. **Read the report.** Every option the adapter does not take in full is named once in the browser's console with the grid's way,
   and `api.reportUnsupported()` lists them (`{option, state, words}`; state `partial`, `unsupported`, `no-op` or `unknown`). Work
   through the list; nothing is ignored silently.

4. **Give the element a height.** the grid scrolls its rows virtually inside its element (a million rows cost nothing), so the
   element needs a height, as AG Grid's did. `domLayout: 'autoHeight'` sizes it from the row count when the grid is drawn.

5. **Mark non-additive measures.** A measure whose total is not the sum of its rows (VaR, expected shortfall, a ratio, a distinct
   count) takes `aggFunc: 'drishti:server'` (or `'drishti:server:var(99, 1d)'` to name the server's measure). Its totals are never
   added up in the browser: with client-side rows give `drishti: { serverPivot }`, with the server-side row model your datasource
   answers them.

6. **Choose the look** with the `drishti` option, the one key the adapter adds: `drishti: { layout: 'panel' | 'wells' | 'terminal',
   density: 'comfortable' | 'compact' | 'terminal', title, explain, serverPivot, download, conditionalFormats }`. Any grid option
   may go there ([API.md](API.md), `GridOptions` and `GridViewOptions`). A `sideBar` gives the `panel` layout, the nearest to AG Grid's
   tool panel.

### Before and after

**A client-side pivot.** The options do not change; only the call does.

```js
const gridOptions = {
  columnDefs: [
    { field: 'desk', rowGroup: true, enableRowGroup: true },
    { field: 'book', rowGroup: true, rowGroupIndex: 1, enableRowGroup: true },
    { field: 'region', pivot: true, enablePivot: true },
    { field: 'mtm', headerName: 'MTM', aggFunc: 'sum', enableValue: true, valueFormatter: (p) => fmt(p.value) },
    { field: 'var', headerName: 'VaR 99% 1d', aggFunc: 'drishti:server', enableValue: true },
  ],
  rowData: trades,
  getRowId: (p) => p.data.id,
  pivotMode: true,
  groupDefaultExpanded: 1,
  grandTotalRow: 'bottom',
  pivotRowTotals: 'after',
  sideBar: true,
  onCellClicked: (e) => show(e.data, e.column.colId),
  drishti: { serverPivot: (body, signal, rows) => fetch('/api/pivot/query', { method: 'POST', body: JSON.stringify(body), signal }).then((r) => r.json()) },
};
// before: agGrid.createGrid(el, gridOptions)
const api = Drishti.elements.grid_ag.createGridFromAgOptions(el, gridOptions);
```

**The server-side row model.** The datasource is the one your server already answers.

```js
const gridOptions = {
  rowModelType: 'serverSide',
  serverSideDatasource: {
    getRows: (params) => fetch('/trades/rows', { method: 'POST', body: JSON.stringify(params.request) })
      .then((r) => r.json())
      .then((a) => params.success({ rowData: a.rows, rowCount: a.lastRow, pivotResultFields: a.pivotFields }))
      .catch(() => params.fail()),
  },
  cacheBlockSize: 200,
  columnDefs: [{ field: 'desk', rowGroup: true }, { field: 'region', pivot: true }, { field: 'mtm', aggFunc: 'sum' }],
  pivotMode: true,
};
const api = Drishti.elements.grid_ag.createGridFromAgOptions(el, gridOptions);   // was agGrid.createGrid(el, gridOptions)
api.refreshServerSide({ purge: true });                                          // as before
```

**Tree data.**

```js
const api = Drishti.elements.grid_ag.createGridFromAgOptions(el, {
  treeData: true,
  getDataPath: (data) => data.orgPath,
  autoGroupColumnDef: { headerName: 'Organisation' },
  groupDefaultExpanded: -1,
  columnDefs: [{ field: 'headcount', aggFunc: 'sum' }],
  rowData: people,
});
```

### What maps

The table is generated from the adapter's own mapping (`AG_MAPPING` in `drishti_grid-ag-map.js`), so it is what the code does. States:
**mapped** (same meaning), **partial** (mapped, with a difference the browser's console names), **unsupported** (named in the console, with
the grid's way), **no-op** (nothing to set: the grid does it always).

<!-- ag-mapping: generated by tools/docs/elements_api.py from drishti_grid-ag-map.js; do not edit -->

| AG Grid Enterprise option (public API shape) | State | The Drishti grid |
|---|---|---|
| `columnDefs`: `field`, `colId`, `headerName`, `headerTooltip`, `children` (column groups) | mapped | the column definition: `field`, `id`, `header`, `description`; a group's heading is `group` (nested groups joined with ›) |
| `defaultColDef`, `columnTypes`, colDef `type` (`numericColumn`, your own types), `cellDataType` | mapped | merged under each column; `numericColumn` or a number in the first row makes `type: 'number'` |
| `width`, `minWidth`, `maxWidth`, `resizable`, `hide`, `pinned`, `sortable`, `sort`, `sortIndex` | mapped | `width`, `minWidth`, `maxWidth`, `resizable`, `hidden`, `pinned`, `sortable`, the sort model |
| `flex` | partial | a width shared from the element's width when the grid is drawn (and by `sizeColumnsToFit`); it does not follow later resizes |
| `filter` (`true`, the text, number, date, set and multi filters), `filterModel` shapes | mapped | `filterable` and the shared filter model (text, number, date, set, blank); a filter with two conditions keeps the first and says so |
| `valueGetter`, `valueFormatter`, `comparator` (functions) | mapped | `valueGetter(row)`, `format(value, row)`, `comparator(a, b)`; string expressions are refused with a warning |
| `cellClass`, `cellClassRules`, `cellStyle` (functions or values) | partial | `cellClass` and `cellStyle` of the column: class names of letters and digits, colour, background, font, alignment only |
| `editable` | mapped | `editable` (a function becomes `true`, with a warning); drishti-grid's editors by type |
| `pivotMode: true` | mapped | the grid starts as a pivot (`pivot` wells) |
| colDef `rowGroup`, `rowGroupIndex`, `enableRowGroup` | mapped | `pivot.rows` (order) or grouped rows when not a pivot; the field allowed in Rows |
| colDef `pivot`, `pivotIndex`, `enablePivot` | mapped | `pivot.columns` (order); the field allowed in Columns |
| colDef `aggFunc` (`sum`, `min`, `max`, `count`, `avg`, `first`, `last`, a function, a name of `aggFuncs`), `enableValue`, `defaultAggFunc` | mapped | `pivot.values[].aggFunc`; a function or an `aggFuncs` name is registered (`registerAggFunc`); `'drishti:server'` (or `'drishti:server:var(99, 1d)'`) marks a non-additive measure asked of the server |
| `allowedAggFuncs` | partial | drishti-grid's aggregation picker offers its own functions (`VALUE_FUNCS`) |
| `aggFuncs` (custom functions) | mapped | `registerAggFunc(name, fn)`: the function is given the members' values of each cell and total |
| `groupDisplayType: 'singleColumn'`, `autoGroupColumnDef` (`headerName`, `width`, `minWidth`, `pinned`) | mapped | a group column the adapter adds (`system`), headed by `headerName` |
| `groupDisplayType: 'multipleColumns'` or `'groupRows'` | partial | drawn as one group column |
| `groupDefaultExpanded`, `pivotDefaultExpanded` | mapped | `groupDefaultExpanded`; the pivot's open levels (`expandToLevel`) |
| `grandTotalRow` (`top`, `bottom`; `pinnedTop`, `pinnedBottom` drawn unpinned), `groupIncludeTotalFooter` | mapped | the pivot's `grandTotalRow` (`top`, `bottom`, `none`) |
| `groupTotalRow`, `groupIncludeFooter` | mapped | the pivot's subtotals: `bottom` below the members, else on the group row (`subtotals: 'above'`) |
| `pivotRowTotals`, `pivotColumnGroupTotals` | mapped | `grandColumn`, `columnGroupTotals` (drawn after the members; `before` is drawn after, with a warning) |
| `suppressAggFuncInHeader` | mapped | the value's label is its column's heading alone |
| `sideBar` (columns and filters tool panels), `rowGroupPanelShow`, `pivotPanelShow` | mapped | `layout: 'panel'` ; the panels without a `sideBar` are the `wells` layout's ribbon |
| `rowModelType: 'serverSide'`, `serverSideDatasource.getRows(params)`, `cacheBlockSize` | mapped | drishti-grid's server-side row model (`ServerRowModel`) over the host's function; `blockSize` |
| `params.request`: `startRow`, `endRow`, `rowGroupCols`, `valueCols`, `pivotCols`, `pivotMode`, `groupKeys`, `filterModel`, `sortModel` | mapped | translated from the block request (columns as `{id, displayName, field, aggFunc}`, the filter model in AG's shape) |
| `params.success({ rowData, rowCount, pivotResultFields })`, `params.fail()`, `successCallback`, `failCallback` | mapped | the block answer; in pivot mode the rows and `pivotResultFields` become the pivot's answer (rows, result columns, cells) |
| `serverSidePivotResultFieldSeparator` | mapped | the separator of a pivot result field's keys (default `_`) |
| `refreshServerSide({ route, purge })`, `purge` | mapped | `ServerRowModel.refresh({keys, purge})`; a server pivot is asked again |
| `rowModelType: 'infinite'` with `datasource.getRows` | partial | the server-side row model without groups |
| `treeData`, `getDataPath` | mapped | `treeData`, `getDataPath` (client-side rows) |
| `treeData` with `rowModelType: 'serverSide'`, `isServerSideGroup`, `getServerSideGroupKey` (server-side tree data) | mapped | tree data on the server-side row model: each node's level asked when it opens, `groupKeys` its path |
| `rowData`, `getRowId`, `rowSelection` (`singleRow`, `multiRow`, `single`, `multiple`, `checkboxes`), `quickFilterText` | mapped | `rows`, `getRowId`, `rowSelection` and `checkboxes`, the quick filter |
| `rowHeight` | partial | the nearest density: up to 24 px terminal, up to 31 px compact, else comfortable |
| `domLayout: 'autoHeight'` | partial | the element's height follows the row count when drawn; give large data a fixed height |
| `animateRows`, `enableCellChangeFlash`, `cellSelection`, `enableRangeSelection`, `statusBar`, `suppressMenuHide` | no-op | nothing to set: drishti-grid flashes live changes, has cell ranges and its status bar always |
| Grid API: `setGridOption`, `updateGridOptions`, `getGridOption`, `applyTransaction(Async)`, `getSelectedRows`, `forEachNode`, `getDisplayedRowAtIndex` | mapped | the same calls on the adapter's handle, forwarded to the grid's API |
| Grid API: `exportDataAsCsv`, `exportDataAsExcel`, `getDataAsCsv`, `setFilterModel`, `getFilterModel`, `applyColumnState`, `getColumnState` | mapped | CSV and the standalone Excel writer, the filter model, the column state |
| Grid API: `sizeColumnsToFit`, `autoSizeAllColumns`, `expandAll`, `collapseAll`, `refreshCells`, `setRowGroupColumns`, `setPivotColumns`, `setValueColumns`, `getPivotResultColumns` | mapped | the grid's widths, autosize, open levels, redraw and wells |
| Events: `onGridReady`, `onFirstDataRendered`, `onCellClicked`, `onSelectionChanged`, `onSortChanged`, `onFilterChanged`, `onColumnPivotChanged` and the rest of AG_EVENTS | mapped | drishti-grid's typed events (GRID_EVENTS), with AG-shaped parameters |
| `processPivotResultColDef`, `processPivotResultColGroupDef` | unsupported | the pivot's columns are drawn by drishti-grid; format a measure with its column's `valueFormatter` |
| `getContextMenuItems`, `getMainMenuItems`, `cellRenderer`, `cellEditor`, `headerComponent`, overlays | unsupported | drishti-grid's own menus, cells and editors (by type) |
| `getRowStyle`, `getRowClass`, `rowClassRules`, `headerHeight`, `localeText`, `suppressRowClickSelection` | unsupported | the column's `cellStyle` and `cellClass`, the density, drishti-grid's words, `rowSelection.enableClickSelection` |
| `suppressMovable`, `lockPosition`, `lockPinned`, `tooltipField` | mapped | `movable: false`, `lockPosition`, `lockPinned` (the headings part) and the column's `tooltipField` (the chrome part) |
| `rowSpan` (a function of `{data, node}`), `rowDrag: true` on a column, `rowDragManaged` | mapped | the column's `rowSpan` (the grid-tools part), and the grid's `rowDrag` grips (the chrome part); rows are reordered in the grid's own rows |
| `pagination`, `paginationPageSize` | unsupported | virtual scrolling: every row is reachable without pages |
| `enableCharts` (integrated charts), `masterDetail`, `theme`, `rowModelType: 'viewport'` | unsupported | drishti-chart on a range; Drishti's theme tokens; the rest is not covered in version 1 |

Not covered in version 1: integrated charts (use drishti-chart on a range), AG Grid's master-detail options (use the grid's detail option), AG Grid's sparkline option (use sparklineCell, barCell and bulletCell as a column's cellRenderer), row dragging between grids, AG Grid's theming API and CSS classes (Drishti's theme applies), the viewport row model, pagination, custom cell renderers, editors and header components.

<!-- /ag-mapping -->

### What differs

The adapter keeps AG Grid's meaning where it can. These are the differences a person or a test will notice:

| Area | AG Grid | The Drishti grid through the adapter |
|---|---|---|
| Look | AG Grid's themes | Drishti's theme tokens, three layouts (`wells` by default, `panel` with a `sideBar`, `terminal`) and three densities; light and dark |
| The wells | the row group and pivot panels appear when asked (`rowGroupPanelShow`) | the `wells` layout always shows the four wells above the grid; `drishti: { layout: 'panel' }` puts them in a side panel |
| Non-additive totals | a custom aggregation sums or recomputes in the browser | `aggFunc: 'drishti:server'`: every total is asked of the server and marked ◆; a sum of a range of such cells is refused in the status bar |
| Custom aggregations | `aggFuncs` and `aggFunc` functions get `params.values` | the same, registered for the grid (`registerAggFunc`); every cell and total is made from its own members' values, never from other totals |
| Group order | the data's order unless sorted | the same for grouped rows; a pivot's members are in natural order (T2 before T10) until sorted |
| Pivot totals | no row or column group totals unless asked | the same: `pivotRowTotals` shows the grand total column, `pivotColumnGroupTotals` each open column group's total, both after the members |
| Group footers | `groupTotalRow` adds a footer row | in pivot mode `groupTotalRow: 'bottom'` gives a total row below the members; otherwise the group row carries the figures |
| Headings of values | `sum(MTM)` | `MTM` for a sum, `MTM (average)` for the others; `suppressAggFuncInHeader` keeps the column's heading alone |
| Column flex | follows the grid's width | shares the width once when drawn and on `sizeColumnsToFit()` |
| Row height | any pixel height | the nearest density (22, 28 or 36 px) |
| Filters | a filter component per column | the grid's filter by the column's type (text, number, date, set, blank), one condition a column (or between); the model is translated both ways |
| Row nodes | the full RowNode | `{id, data, rowIndex, group, key, level, expanded, isSelected(), setSelected()}` |
| Events | AG Grid's event objects | the AG names with `type`, `api`, `context` and the fields applications read (`data`, `node`, `value`, `column`, `colDef`, `rowIndex`, `oldValue`, `newValue`, `expanded`) |
| Export | CSV and Excel with styles | CSV, and an Excel workbook with values, number formats and outline levels (`exportDataAsExcel`); a server's own export can add formulas and provenance |

### The server-side datasource

Your `serverSideDatasource.getRows(params)` is called as before. `params.request` carries `startRow`, `endRow`, `rowGroupCols`,
`valueCols` (each `{id, displayName, field, aggFunc}`, the `aggFunc` as your column definition named it, `'drishti:server'`
included), `pivotCols`, `pivotMode`, `groupKeys`, `filterModel` (AG Grid's shape: `{filterType: 'set', values}`, `{filterType:
'number', type: 'greaterThan', filter}` ...) and `sortModel`; `params.success({rowData, rowCount, pivotResultFields})` and
`params.fail()` answer it (the older `successCallback(rows, lastRow)` and `failCallback()` too). `params.api` is the adapter's handle and
`params.context` your `context`. A group level's rows carry the group column's value and their figures; `childCount` is shown beside
the member.

Rows come in blocks of `cacheBlockSize` (default 100) as they scroll into view; a sort or filter change aborts what is in flight. Open
groups ask their own level (`groupKeys`). `api.refreshServerSide({route, purge})` asks again (one level and those under it, or all).

**Pivot mode.** the grid draws a pivot from one answer per open level, so in pivot mode the adapter asks your datasource for each
level whole (`startRow` 0, `endRow` 100,000): the top level, then each open member's level (`groupKeys`), as the grid's pivot
opens them. Each answer's rows carry the pivot result fields; `pivotResultFields` names them, keys joined by
`serverSidePivotResultFieldSeparator` (default `_`) and the value column's id last (`EMEA_EUR_mtm`). The grand total row
(`grandTotalRow`) is one more request with no `rowGroupCols`; the row totals (`pivotRowTotals`) one more per level with no `pivotCols`.
Every figure, every total included, is your server's: nothing is added up in the browser, so a non-additive measure is right at every
level.

### Options not covered

Every option below is named in the console when an application gives it, with the grid's way, and listed by
`api.reportUnsupported()`. The table of [What maps](#what-maps) lists them by state; the ways in short:

- **Integrated charts** (`enableCharts`): select a range and use the context menu's Chart the range (the chart).
- **Master-detail** (`masterDetail`): a second grid beside the first, or `drishti: { drillThrough }` for the rows behind a cell.
- **Cell renderers, editors, header components, overlays**: the grid draws its cells (format with `valueFormatter`, colour with
  `cellClass`, `cellStyle` or conditional formats) and edits by type.
- **Pagination**: virtual scrolling reaches every row without pages.
- **Theming** (`theme`, AG Grid's CSS classes): Drishti's theme tokens and densities.
- **The viewport row model**: the server-side row model.
- **`processPivotResultColDef`**: format a measure with its column's `valueFormatter`.
- **Context and column menus of your own** (`getContextMenuItems`, `getMainMenuItems`): the grid's menus.

An option the adapter does not know at all is reported as `unknown`. A string expression in `valueGetter`, `valueFormatter` or
`cellClassRules` is refused (give a function).

### Checking a migration

- Open the page with the browser console showing; read every adapter line, then `api.reportUnsupported()`.
- Compare a pivot's figures with the old grid's on the same data: sums, counts, averages, mins, maxes and custom aggregations are
  computed the same way from the same members; a non-additive measure now comes from the server at every total.
- Your event handlers run with the same names; check the fields they read against [What differs](#what-differs).
- The gallery (`gallery/drishti_gallery.html` in the release tree) shows any grid's options in AG Grid's shapes on its AG Grid adapter tab, and the
  adapter's demo draws a pivot made from them.

## More

- [API.md](API.md): the reference of every library, generated from the typed JSDoc (and the `.d.ts` files).
- [DESIGN.md](DESIGN.md): how the libraries are built and the rules they keep.
- [CONTRACTS.md](CONTRACTS.md): the shapes a host's server answers in.
- [TUTORIALS.md](TUTORIALS.md): four hands-on tutorials with commands.
- [../README.md](../README.md): the documentation map.
- [Moving an AG Grid application](#moving-an-ag-grid-application): the adapter, step by step, and the table of every option it maps.

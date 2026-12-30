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
# Installing and using Drishti Elements in your own application

Drishti Elements are plain JavaScript and CSS: a grid with a pivot, charts and maps, inputs and forms, a data client, trees, graphs, events, whole
screens from a ViewModel and a designer kit, in small independent libraries (the whole list, with sizes, is [LIBRARIES.md](../LIBRARIES.md)). No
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
  drishti-elements-<version>.tgz    the same libraries as a package a front-end project installs from the file (below)
  LICENSE  README.md  CHANGELOG.md  SECURITY.md  docs/POLICY.md   (the guides stay in the repository; the gallery is the tree's live documentation)
  THIRD-PARTY-NOTICES.txt      every vendored library with its version, licence and notice texts, and what was changed in it: ship it with your application
  drishti-elements.cdx.json    the software bill of materials (CycloneDX 1.5): every library's bundle with its hashes and every vendored library
  elements/<library>/src/*.js  ES modules (tree-shakable)
  elements/<library>/drishti_<name>.js   the bundle: a classic script, registers Drishti.elements.<name>
  elements/<library>/drishti_<name>.min.js (+ .map)   the same, minified, with its source map
  elements/<library>/drishti_<name>.css  the component's sheet
  elements/<library>/drishti-<name>.d.ts TypeScript declarations, generated from the typed JSDoc
  css/        the design tokens (every theme) and the components' shared sheets
  themes/     one complete sheet per theme
  vendor/     the engines (ECharts, CodeMirror, Arrow JS), the map shapes (the world and every country's first-level regions), each with its licence
  gallery/    the live documentation: open gallery/drishti_gallery.html
  data/  config/  brand/
  tools/elements/  build.py and manifest.py (the build tool), with elements/drishti_train.json
```

A two-file pack (below) carries the same `THIRD-PARTY-NOTICES.txt` beside its files, and a `drishti-elements.cdx.json` of what it holds.

## Install from the package file

A project built with Vite, webpack or another bundler installs the tarball of the release zip from its path; nothing comes from a registry:

```bash
npm install ./drishti-elements-<version>.tgz
```

```js
import { Grid } from '@drishti/elements/grid-view';          // the ES modules, with TypeScript declarations; also the library's /bundle and /min
```

The package is `@drishti/elements` with one export per library (`<name>`, `<name>/bundle`, `<name>/min`), and `css/`, `themes/`, `vendor/` and
`data/` by path (`@drishti/elements/css/drishti_tokens.css`). The style sheets and the vendored engines are not imported by the modules: link the
sheets, and serve `vendor/` where the loader is told the static root is (`configure({ staticBase })`). The gallery and the build tool are in the
zip only. The package is marked private: it is not published anywhere.

## Minified files

Every bundle and part has a minified form beside it, `drishti_<name>.min.js`, with a source map naming the readable file next to it. Load it by
its own script tag, or tell the loader once and everything it fetches afterwards is minified too (a host's own registered libraries load as
registered):

```html
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.min.js"></script>
<script src="/app/start.js"></script>   <!-- Drishti.elements.kernel.configure({ minified: true }); then load(...) -->
```

`pack --min` puts the minified libraries in `drishti-elements.js` and writes `drishti-elements.js.map`. The vendored engines are shipped as their
projects built them. The hashes in `drishti-elements.json` cover the minified files and the maps like every other file. The minifier is
terser, vendored under `tools/vendor/terser` and run by Node, so the same sources make the same bytes on any machine; its version is recorded in
`drishti-elements.json` (`minifier`, `reproducible`). `DRISHTI_TERSER` (another terser command) is for experiments: such a build records
`reproducible: false`.

## TypeScript

Each library has `drishti-<name>.d.ts`, generated from its typed comments. They compile under `strict`. `any` appears where a value is open by
design (a row, a host's own data); the release stops when a type cannot be written. Row types are not generic yet: an option such as
`getRowId` receives a `Record<string, any>`.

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
The options of every component are in the [reference](../API.md) (a page per library) and live in the gallery.

**Module mode.** A host that is ES modules throughout (and one that adopts the style sheets into shadow roots itself) asks the loader for modules:
`Drishti.elements.kernel.configure({ mode: 'module', styles: 'none' })`. `load('drishti-grid-view')` is then `import()` of the library's entry module (its
address from the loader's table, stamped with the version), the module graph orders the run, and with `styles: 'none'` no `<link>` is added. The default is
the classic mode above (`mode: 'classic'`, `styles: 'link'`). The vendored engines (ECharts, CodeMirror) are classic scripts and load once in either mode.
`drishti-elements.importmap.json` (with its SHA-256 for a `script-src` policy, printed by `dist`) is the same table in the standard import-map form, for a host
that writes `import { Grid } from '@drishti/elements/grid-view'` itself; a browser takes an import map only inline, so the loader does not read the file.

## Pick libraries: two files

A page asks for the libraries of the screen it draws; each brings what it requires (the sizes of the common screens are in
[LIBRARIES.md](../LIBRARIES.md#what-a-page-pays)).

| You want | Libraries to ask for |
|---|---|
| a table of a page's own data, sorted and filtered, with no grid | `tables` |
| a grid, a pivot, export, editing | `grid-view` (its engine is `grid-model`; live rows `grid-live`) |
| a million rows: columns held as typed arrays (the default store for rows in the page once loaded), a window the server keeps current, a pager | `grid-columnar`, `grid-window` (`rowModel`: `'columnar'`, `'client'`, `'auto'`, `'window'`; option `pagination`; measured in [BENCHMARK.md](../BENCHMARK.md)) |
| charts | `chart-core` (the other kinds: `chart-kinds`; Vega-Lite: `chart-vega`; a report's charts: `chart-report`) |
| maps | `chart-maps` (and the shapes, see `--maps` below) |
| date pickers, forms, the filter bar, the code editor, the approval panel | `inputs-dates`, `inputs-forms`, `inputs-filters`, `inputs-code`, `inputs-approval`; the everyday controls are `inputs-core` |
| paged, server-side or live rows, Arrow | `data-core`, and `data-rdp` for the Data Protocol client |
| hierarchies: an org chart, a sunburst; the indented tree with measures; spans, sequence diagrams | `tree-core`; `tree-grid`; `tree-spans`, `tree-sequence` |
| networks | `graph-core` (an adjacency table: `graph-table`) |
| the layout canvas, inspector and YAML pane of an editor | `designer` |
| events in the page, across tabs and with a server | `events-core`, `events-link` ([EVENTS.md](../EVENTS.md)) |
| whole screens from a ViewModel | `views-core` and `views-kinds`, with `views-shell`, `views-pages`, `views-board` ... as the screens need ([VIEWS.md](../VIEWS.md)) |
| the application shell, command line, dock | `app` |

A grid loads its lazy parts by name when an option or an action first needs them (a calculated column, a chart dock, a detail panel, a PDF, a word table); to ship them in the pack, add them to `--libs` or use `--with-uses`. The grid guide's table "[Which lazy part a feature loads](../guides/grid.md#which-lazy-part-a-feature-loads)" says which part each feature brings. A grid reads right to left when its `dir` option says so, or when the page or an ancestor carries `dir="rtl"`; its labels follow `setLanguage` once a locale is defined.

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
| `--min` | the minified libraries in the script, with a source map |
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

Pivot (also its live update by transaction), master-detail, rows by id, transactions, and filters, sorts and groups answer the same on columnar and plain rows (one parity test runs them on both). Tree data is held by plain rows only: the default picks `'client'` for a tree and `rowModel: 'columnar'` with tree data is refused in words.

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
| `drishti-grid` | `drishti-tables`, `drishti-grid-model`, `drishti-grid-window`, `drishti-grid-view`, `drishti-grid-live` |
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

Themes, design tokens and the first paint are in [Theming](theming.md).

## Connecting to a server

The libraries compute and draw in the browser. A host with a server tells them where it is and answers in the shapes of
[CONTRACTS.md](../CONTRACTS.md): live sets and their change history, a pivot page, Arrow and Flight capabilities, Explain, and server pivots whose
totals the browser never recomputes. A host that keeps its own libraries beside these registers them with `Drishti.elements.register(name, ...)`, builds
them with `python3 tools/elements/build.py --root <dir> --manifest <file> --header <file> --elements <this tree's elements/>`, and the loader refuses or
loads them by the same rules.

## Events and whole screens

Two libraries have a guide of their own:

- **[EVENTS.md](../EVENTS.md)**: the events libraries (`events-core`, `events-link`, `events-inspector`, `events-mock`): topics, publish and subscribe, a server over SSE or WebSocket, one connection for all tabs, the inspector, a queue that survives a reload.
- **[VIEWS.md](../VIEWS.md)**: the painter (`views-spec`, `views-core`, `views-kinds` and the page libraries): paint a ViewModel, the `<elements-view>` element, live frames, datasets, the builders, and maps.

## Versions and integrity

What may change in which release, how long a deprecated name keeps working, the stability tier of each library and the browsers are in
[POLICY.md](../POLICY.md); how to report a security problem is in [SECURITY.md](../../SECURITY.md). One semantic version for every library (`elements` in `elements/drishti_train.json`, carried by the generated `elements/drishti_elements.json`); what changed
is in [../CHANGELOG.md](../../CHANGELOG.md). The same sources make the same bytes, so a hash changes only with the code. `drishti-elements.json` holds each
file's integrity hash for subresource integrity:

```html
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.js" integrity="sha384-..." crossorigin="anonymous"></script>
```

The same file describes every library, so a host can pick and cache them: its `layer`, `requires`, `uses`, `needs` and `provides`, the release it first
shipped in (`since`) and its `stability`, its bundle's `bundleBytes` and `bundleIntegrity`, and the `files`, `bytes` and one `digest` of its whole folder: a
host that caches a library by its digest fetches it again only when one of its files moved. `python3 tools/elements/cli.py dist --since <an earlier
release: its drishti-elements.json, its folder or its zip>` adds `changedSince`: the libraries `added`, `changed`, `unchanged` and `removed` since that
release, worked out from the file hashes, so a host sees exactly which libraries moved.

### Checking a download and signing your own builds

Verify a release zip you downloaded with `SHA256SUMS.txt`, published beside it on the release page: `sha256sum -c SHA256SUMS.txt`
(Linux), `shasum -a 256 -c SHA256SUMS.txt` (macOS) or `Get-FileHash drishti-elements-<version>.zip -Algorithm SHA256` (Windows, compared by eye).
A line other than `OK` means the zip is not the published one: do not use it.

You can sign your own builds with `cli.py sign`, for example a zip you build for your own users: `python3 tools/elements/cli.py sign --zip
dist/drishti-elements-<version>.zip` writes a detached SSH signature (`<zip>.sig`) and the public key beside the zip. The private key's path comes
from `--key`, else the `DRISHTI_ELEMENTS_SIGNING_KEY` environment variable, else `signing_key` in `config/release.json`, which stays empty in the
repository; a key inside the repository is refused. Make a key (Ed25519) with `ssh-keygen -t ed25519 -C <your name for it> -f <a path outside the
repository>`. Whoever receives the zip checks it with nothing but OpenSSH 8.1 or later:

```bash
python3 tools/elements/cli.py verify --zip drishti-elements-<version>.zip --pub <the public key>
```

or by hand, which is what the command runs:

```bash
printf 'drishti-elements namespaces="drishti-elements-release" %s\n' "$(cut -d' ' -f1,2 <the public key>)" > allowed_signers
ssh-keygen -Y verify -f allowed_signers -I drishti-elements -n drishti-elements-release -s drishti-elements-<version>.zip.sig < drishti-elements-<version>.zip
```

`Good "drishti-elements-release" signature for drishti-elements` means the zip is the one that was signed; any other answer, or a non-zero exit, means
it is not. The signature is made for the namespace `drishti-elements-release` only, so a signature the same key made for anything else does not pass.

## Maths in the browser

`load('drishti-math')` (or `import` its entry) gives statistics, distributions and time series with the names and definitions of the server's
Drishti Math, checked against shared test vectors generated from it. A figure computed in the browser is a **preview**: anything stored, exported,
reported or used for a limit comes from the server, and a page labels a browser figure with `markPreview(el)` (the word Preview). Every argument
is named (`quantile(x, 0.99, 'R7')`, `variance(x, 1)`); NaN and empty input follow the server function by function. Large arrays run off the
page's thread with `new MathRunner().run(name, args)`, which needs `worker-src 'self'` and falls back to the page's thread with the same
function. The rules, the tolerances and the examples are in the [maths guide](../guides/math.md).

## Content-Security-Policy

The components draw through the DOM and the CSSOM: no inline script and no inline style are needed, and no `unsafe-eval`. The harness pages and the
tests run under `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:`.

**Trusted Types.** A page may add `require-trusted-types-for 'script'; trusted-types drishti-elements`. Every place the libraries turn text into markup (a toast's `html`, the "more" toast, a chart tooltip's string) goes through one policy, `drishti-elements` (`trustedHtml` in `drishti-kernel`); a host that wants its own sanitizer sets it with `useHtmlSanitizer(fn)`. A guard test reads the sources: no sink without the policy, and no `eval` or `new Function`.

## Without a browser: server-side rendering and build tools

Every library's entry module, and every part's, imports under Node with no `window` and no `document` and leaves neither behind
(`tests/elements/import-without-browser.test.mjs`), so a server-side render, a bundler or a test runner may import them. Drawing needs a
browser: a component is made in the page (after hydration in a server-rendered application), not on the server.

## Browser notes

- **Strict Content-Security-Policy:** reading Arrow needs no `'unsafe-eval'`. The vendored Arrow library compiles code only when an
  application *builds* Arrow data with null sentinels (`vectorFromArray` and the builders); no Drishti library does. A page under a strict
  policy that builds Arrow data itself passes `nullValues: []` to `makeBuilder`.
- **Firefox and "more contrast":** the setting is read when the page loads.
- **Firefox and pasting in your own tests:** a `ClipboardEvent` made by a script carries no clipboard data in Firefox.

## Languages and right to left

Every fixed label is said through the kernel's words hook: `tx(text)` looks up `"ui:" + text` (the grid: `"grid:" + text`) in the language set
with `setLanguage`, and falls back to the English text itself. A sentence built from values is one entry with places, filled from its second
argument: `tx('Move {name} up', { name })`, `tg('Saved {n} changes', { n })`, so a language orders the words its own way. A locale is a table given to `defineWords(language, table)`;
`drishti-locale-hi` is the complete sample (`Drishti.elements.locale_hi.use('hi')`). Set the language before a component is made: one already
on the page draws its new words the next time it draws. Text a host passes in (a `label`, a title, row data) is shown as given.

Set `dir="rtl"` on the page or an ancestor. The stylesheets use logical sides; the grid also takes a `dir` option. Resize handles, drag
surfaces, charts and the designer's graph canvas are not mirrored.

## Earlier spellings

Twenty-two grid options, methods and events have clearer names in 5.0.0. The earlier ones work, and warn once per page, until
6.0.0; [POLICY.md](../POLICY.md) says how earlier spellings are kept, and `tools/elements/migrate.py --scan` finds them in an application.

<!-- earlier-spellings: generated by tools/elements/renamed.py --write -->
| Earlier spelling | Write instead | Kind | Works until |
|---|---|---|---|
| `aggFunc` | `agg` | column definition | 6.0.0 |
| `enableRowGroup` | `canGroup` | column definition | 6.0.0 |
| `enablePivot` | `canPivot` | column definition | 6.0.0 |
| `enableValue` | `canAggregate` | column definition | 6.0.0 |
| `columnGroupShow` | `showWhen` | column definition | 6.0.0 |
| `lockPosition` | `fixedPlace` | column definition | 6.0.0 |
| `lockPinned` | `fixedPin` | column definition | 6.0.0 |
| `cellClassRules` | `cellRules` (a list of `{when, class}`; the map is converted) | column definition | 6.0.0 |
| `rowClassRules` | `rowRules` (a list of `{when, class}`; the map is converted) | grid option (model) | 6.0.0 |
| `getDataPath` | `getTreePath` | grid option (model) | 6.0.0 |
| `isServerSideGroup` | `hasChildren` | grid option (model) | 6.0.0 |
| `getServerSideGroupKey` | `getTreeKey` | grid option (model) | 6.0.0 |
| `groupDefaultExpanded` | `openLevels` | grid option (model) | 6.0.0 |
| `alignedGrids` | `alignWith` | grid option (view) | 6.0.0 |
| `sideBar` | `sidePanel` | grid option (view) | 6.0.0 |
| `statusPanels` | `statusItems` | grid option (view) | 6.0.0 |
| `floatingFilters` | `filterRow` | grid option (view) | 6.0.0 |
| `grandTotalRow` | `grandTotalAt` | grid option (view) | 6.0.0 |
| `applyTransaction` | `applyChanges` | GridModel and Grid method | 6.0.0 |
| `applyTransactionAsync` | `queueChanges` | GridModel and Grid method | 6.0.0 |
| `rowDataUpdated` | `rowsChanged` (DOM `drishti:rows-changed`) | grid event | 6.0.0 |
| `columnVisible` | `columnVisibilityChanged` (DOM `drishti:column-visibility-changed`) | grid event | 6.0.0 |
| `aggFunc` | `agg` | key of the datasource request (both are sent until the removal) | 6.0.0 |
<!-- /earlier-spellings -->

## The web components

[WEB_COMPONENTS.md](../WEB_COMPONENTS.md) is the contract of every custom element (generated from the code): the attributes it watches and
reads, its properties and events, whether it has a shadow root, slots, `::part` names or form association. The release tree carries the same
list as `custom-elements.json` (a Custom Elements Manifest, schema 2.1.0) for editors and documentation tools.

In React, Vue 3, Angular and Svelte the kits of `drishti-kits` bind the same contract ([KITS.md](../KITS.md)): a typed component per element in
React and Vue (`reactKit(React)`, `vueKit(Vue)`, the application's own copy), a typed standalone directive per element in Angular, a typed
component per element in Svelte 5 (an action in Svelte 4), and one binding for plain pages.

## The docs site

`tools/docs/render_site.py --tree dist --out _site --strict` builds the docs site from the release tree and every document; the pages workflow runs
it at each release tag. Every asset is the site's own and the pages carry a strict Content-Security-Policy.

### Versions

The site keeps one folder per version, named by major.minor: `/5.0/`, `/4.2/`, and `/latest/`, a copy of the newest. The site's root sends a
reader to `/latest/` and holds `versions.json`:

```json
{"latest": "5.0", "versions": [{"version": "5.0", "release": "5.0.0", "path": "5.0/"}, {"version": "4.2", "release": "4.2.1", "path": "4.2/"}]}
```

Every page has a version picker in its header (a plain disclosure with a link to each version, no script). Which earlier releases stay on the site is
`earlier_versions` in `config/site.json`, a list of release tags (`v4.2.1`); one folder per major.minor, so list the last patch of each. The build reads
each tag's documents with `git archive` (the checkout needs the tags) and draws them with the current renderer, so every version looks the same and
loads nothing from elsewhere. Every page of an earlier version opens with a note that names its version and links to the latest. The newest
version alone carries the release tree (the gallery, the libraries); an earlier version's links to files go to the repository at its tag.

### The site's address

The site is served at the repository's GitHub Pages address, `url` in `config/site.json` (an `https://` address ending in `/`; anything else stops
the build). Every page names its canonical address under it, `<url>latest/...` for the newest version (both its folder and `/latest/`) and
`<url><version>/...` for an earlier one, so a search engine lists one copy of each page; `sitemap.xml` lists every page under `/latest/`.

## More

- [API.md](../API.md): the reference of every library, generated from the typed JSDoc (and the `.d.ts` files).
- [DESIGN.md](../DESIGN.md): how the libraries are built and the rules they keep.
- [WEB_COMPONENTS.md](../WEB_COMPONENTS.md): the contract of every custom element.
- [KITS.md](../KITS.md): the framework kits: a typed component or directive for every custom element in React, Vue 3, Angular and Svelte, starters.
- [POLICY.md](../POLICY.md): earlier spellings and how the documents are written.
- [CONTRACTS.md](../CONTRACTS.md): the shapes a host's server answers in.
- [TUTORIALS.md](../TUTORIALS.md): four hands-on tutorials with commands.
- [../README.md](../../README.md): the documentation map.

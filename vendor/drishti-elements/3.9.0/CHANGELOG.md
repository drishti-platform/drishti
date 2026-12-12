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
# Changelog

Each release lists what changed, by library. One version for every library: the `elements` key of `elements/drishti_elements.json`.

## 3.9.0 (unreleased)

**Budget of the `makers` part: 61,000 bytes (was 59,000).** The merged 3D surface and rows-view work ships it at 59,252 bytes; policy: shipped size + 2%, rounded up to 1,000.

**The surface's 3D button draws, and no failure is swallowed.** A view painted without a `gl` option (the console's way) never loaded the 3D engine, so 3D fell back to the heatmap without a word. drishti-views now loads the vendored ECharts GL itself; where it cannot (no WebGL), the panel says why under the chart and shows the heatmap. Every `.catch(() => undefined)` in the sources now shows a message on its panel or carries a one-line `silent:` reason; a guard test keeps it so.

**Grid: "Is in a list" / "Is not in a list".** The column menu of a grid (not a pivot, not a list column) gains two items: type values separated by commas, or paste a column (new lines, tabs and semicolons separate values; a value in double quotes keeps its commas; a value is kept once). The filter is the set filter that already travels everywhere (`{type: 'set', values}` / `{type: 'set', excluded}`): the grid's own rows, `toRdpFilter` (`in`, or `!in`), the server's blocks. New: `parseValueList` (drishti-grid-view). The menu's one-line field turns a pasted column's line breaks into commas (`input.lines`).

**Linked and live, the headless part: `drishti-linked`** (new library, 3.9.0). One `PageFrame` per page (columns shared by every panel; views are row-index vectors; caps of 1,000,000 rows and 64 MB per entry and 256 MB per page, then windowed and marked partial), typed selection contexts (`keys`, `filter`, `range`), the `LinkCoordinator` (the other panels' brushes ANDed; held rows hidden at once; every figure asked of the server again, debounced 150 ms, superseded requests aborted, one `{epoch, seq}` for the figures of a brush; the browser never adds a figure up), the `PageClock` (as-of `follow`, `fixed` or a date; "live only" for a table that cannot answer as-of) and the partial, thinned and stale marks. It reads the ViewModel's `interact` mapping and `asOf` as given. No drawing; nothing in the core imports it. The library budget is 41,000 bytes; `tests/elements/linked.test.mjs`.

**Linked and live, S1 prep (headless).** A filter leaf that cannot apply to a panel (a masked column, a field the panel's entry lacks) is dropped alone, for that panel, in its held rows and in its request, and listed in `filterFor(id).skipped`; it is never sent and never becomes zero rows (`pruneTree`). A brush by a masked field is refused at `publish`. A `keys` brush is resolved with the publisher's key columns. An entry whose Sutra says nothing follows the page clock (`follows(null)` is true, `resolve(entry, null)` is `follow`), and a past clock marks a table that cannot answer as-of "live only". The entry of a panel is the ViewModel's `PanelView.entry` (`NAMES.entry`); the host's `register(panel, {entry})` is used only when the field is absent. `FrameView.heldCount` is a number only when the frame holds every row of the entry. `fallback` is for the old options only: the Rachana painter never passes it. The old options call `selectIds`, `setFilterModel` and `onFilterModel` on the coordinator (channel = group) and it emits the old `ui.selection.<channel>` and `ui.filter.<channel>` topics outward from one place. The marks are the server's names (`MARK_NAMES`: partial, thinned, thinnedIn, thinnedOut, method, rule, cap, rowsSeen, cut, reason, why, order, read from the answer's `marks`), and the server's `cut` and `rule` are shown as given. `drishti-data-rdp`'s `toRdpFilter` is also the one converter of a neutral filter tree to the wire (budget 53,000 bytes).

**Linked and live, S1: panel views with the marks.** A view takes `options.linked`, a painter made by `linkedPainter({coordinator, ask, views})` from `drishti-linked` (the core never imports the library): each panel the view draws is registered with the page's coordinator with its `interact` as the ViewModel gives it (a panel that says nothing stays out), and its marks are drawn. The coordinator now reads `to` (the publisher's mode for one named target: filter, highlight or none) and `combine` (`single`: one brush in the group). Marks are corner pills in the title line in the fixed order stale, partial, thinned, as of, live only, each a real button whose popover takes focus, shows the server's own words (`cut`, `why`, `reason`, `rule`, as given) and closes on Esc with focus returned; the warn pills say their number ("Stale 4 min", "Partial 200,000 of 1,412,330"); at most two pills, then "+N"; at phone width they sit on their own line; a partial answer on a row-listing panel also gets the inline note "List shows the first 200,000 rows. Totals cover every row."; a panel becoming stale or partial is announced once, politely; the glyph is hidden from a screen reader and the word is the name, so colour is never alone. The four old options take the coordinator as an option: `linkGrid(grid, {channel, coordinator})`, a chart's `link: {channel, coordinator}`, `followFilters(bus, {channel, coordinator})` and the filter bar's `coordinator`; the old topics are emitted from the coordinator, once.

**Linked and live: gallery pages.** `drishti-linked`, `drishti-linked-brush` and `drishti-linked-chips` have their gallery pages (`linked-page`, `linked-brush`, `linked-chips`): one small page of a line, bars and a table over one coordinator, with brushing, the chip strip, the time strip and the marks, drawn from the answers of a stand-in server function (the playground test and the census cover them).

**Linked and live, S3: the time strip, and `drishti-linked` split.** *Split:* the brush and the chip strip (with the badges and the re-asking state) leave `drishti-linked` for two libraries, `drishti-linked-brush` and `drishti-linked-chips`, that a page loads only when a panel says `interact` (`linkedPainter` loads them, or takes them as `options.parts`); `drishti-linked` goes from 110,495 to about 66,500 bytes (budget 113,000 to 68,000; the S1 size was 52,351 before the coordinator took the selections, their undo and the per-panel effects of S2), the parts have their own budgets (32,000 and 23,000) and style sheets. The old exports `specOf`, `BrushModel`, `CANVAS_KINDS`, `PanelBrush`, `ChipStrip`, `describeContext` and `PanelState` are now those libraries'; `fieldLabel` stays in the core. *Time strip:* `asOfControl(doc, { strip: true })` is the same control with the words Live | Paused | Date, a scrubber read on release, Back to live, the past in amber with an icon and "figures are as of then; writes are off", step buttons instead of the scrubber on a phone, and keys (arrows step, Home earliest, End live); `announce: false` leaves the announcing to the page. `asof.changed` carries `paused` and `mode`; `PageClock.paused`, `pause()` and `onPause()`; `asOfWords(value)` ("6 Nov 2026") in drishti-values. The painter shows "Live only" (and Back to live) for a table that keeps no history in the past, dims a panel that is read again (`aria-busy`), and announces a clock change once with its counts. The sheet is the new `css/drishti_asof-strip.css`; budgets: drishti-app 70,000 to 74,000.

**Linked and live, S2: brushing, badges and the chip strip.** `linkedPainter` now also gives each panel its brush, its badge and the page its chip strip (options `strip`, `labels`, `brush`). *Brushing:* a range is dragged on a line or area (`brush: x`), a rectangle on a scatter (`brush: xy`), and marks are picked on bars, rows, slices and points; Shift, Ctrl or Meta adds; on a touch screen a tap picks and a second tap adds, a range is a long press then a drag with two handles, and a swipe is never a brush. Keys on every kind the brush reads (line, area, candlestick, waterfall, histogram, scatter, bars, donut, treemap, map, tables): arrows move, Space or Enter picks, Shift+arrows extend, Ctrl+Space adds, Esc clears this panel, Shift+Esc clears all; a status line says where the cursor is. Nothing is asked while a drag goes on; the brush is published on release (a key press at once) and every other panel's figures are asked of the server again (150 ms debounce, nothing added up in the browser). The default is "only the selected" (the Sutra's `interact.as` and `to` still say filter or highlight per target); picked marks carry a left bar and bold, the rest dim to 0.62 only when the brush highlights. Each panel says "Filtered by Week W10–W17, Team Data" (field labels; a button that moves focus to its chip), "Picked: ..." on the panel that holds the brush, and "Not filtered by Country (no such field)" or "Refused: Team (restricted field)" where it could not take a field; "re-asking…" shows while its figures come back (the old figure stays, dimmed, `aria-busy`, the panel keeps its height), and zero rows shows "No rows match" with Clear beside it (one undo step). *Chip strip:* one fixed row that exists only on a page whose panels say `interact`, never wrapping; each chip reads "Team is Data · from Cost by team" with its mode as a glyph and a word (filter, highlight, mixed), authored in the Sutra (there is no reader filter/highlight switch); its menu lists what the brush does to each panel (filtered, highlighted, left out, "not filtered (no such field)", "refused (restricted field)"); more chips than fit give "+N more"; Undo, Redo and Clear all are buttons (icons alone at phone width, named for a screen reader); the strip is one tab stop (`role="toolbar"`: arrows, Delete or Backspace removes and focus goes to the next chip, Enter opens the menu); Ctrl+Z and Ctrl+Y act outside an editor; one polite announcement per change with the server's count ("Team is Data: 2 panels filtered, 1,204 rows"; the count is the first row-listing panel's own `count`, never a sum). The coordinator gains `undo`, `redo`, `canUndo`, `canRedo`, `clearMany`, `effectsOf`, `effectOn`, `modeOf`, `panelsOf`, `panelInfo`, `onChange`, `onAsk`, `onAnswered` and `onSettled`; an answer may carry `count` and `highlighted` (labels of the panel's own marks). New modules: `drishti_brush.js` (the model, no DOM), `drishti_brush-ui.js`, `drishti_panel-state.js`, `drishti_chips.js`. The library budget is 113,000 bytes. Node tests `tests/elements/linked-s2.test.mjs`; browser checks `tests/test_elements_linked_brush_browser.py` (keyboard and mouse and touch brushing, the strip at phone width in one row, announcements, contrast in Simple and Simple dark).

**Two new themes, `simple` and `simple-dark`** (the look of the Rupaka studio mock-up: cool grey page, white panels, one blue accent, 1px hairlines, flat chrome, 8px panels). Each is one block of `css/drishti_tokens.css` and nothing else; the per-theme sheets (`themes/drishti-theme-simple.css`, `-simple-dark.css`) and the theme table are generated. Every text colour reads at 4.5:1 on its grounds (a small darkening of muted, ok and warn against the mock-up, and a dark label on the dark accent). Neither is the default (`terminal` stays).

**Elements owns theme switching.** `drishti-kernel` is the one place that puts a theme in force: `themes/drishti-theme-boot.js` (generated; a classic script a host includes in its `<head>`, no inline code) applies it before first paint, `setTheme` / `Drishti.theme.set` switches, keeps the pick in the browser, fires the one `drishti:theme` event (detail `{theme, scheme}`) and calls the ONE optional host hook `onThemeSaved(name)`; any element with `data-theme-choice` is a theme menu entry. One rule (`chooseTheme`): an explicit pick, else the host's preference (`data-user-theme`), else the browser's, else the host's default (`data-default-theme`), else the sheet's. Hosts delete their own apply/switch code and never write `data-theme`. The Shell takes its start theme from the same rule.

**One list of themes.** The build writes `elements/drishti-kernel/drishti_themes.json` (shipped as `themes/drishti-themes.json`, beside the per-theme sheets) (id, label, light or dark, menu order, the default) from the `@theme <id> "<label>" <position>` line before each theme block of the token sheet. Hosts read that file (the console's menu and allow-list, the server, the GenUI sample, the tests) instead of keeping a list of their own.

**New tokens.** `--d-series-1..8` (chart colours; `visualTheme` draws its palette with them when a theme defines all eight, otherwise it keeps the palette computed from the theme's colours, so no other theme's charts change); `--d-ok-tint`, `--d-warn-tint`, `--d-bad-tint` (a status chip's ground, by default 14% of the status colour in every theme); `--d-cmd-bg`, `--d-cmd-ink` (the command strip); `--d-swatch-simple-*`, `--d-swatch-simple-dark-*`. Swatch classes `dsh-sw-simple`, `dsh-sw-simple-dark` in `drishti-views-shell`.

The kernel bundle budget is 104,000 bytes and the core's 279,000 (policy: shipped size + 2%, rounded up to 1,000): the generated theme table carries two more themes (each theme repeats the whole token set) and the three tints, and the kernel carries the theme switch.

The contrast guard covers the two themes and checks the series (each at 3:1 on the surface and the page ground, no two alike) and the tints (status and accent text on its tint at 4.5:1). The nine old names still stay for one more release (their removal is not part of this release).

## 3.8.1 (2026-12-11)

**Entity ids open the full page at once.** `drishti-grid-live`: with the host's `hrefOf` hook the id column of a record grid is a real link (a click, a Ctrl/Cmd-click
and a middle click all go to the full page); the record panel stays as the quick card of the same link: on hover after a short delay, on keyboard focus, on a
touch screen by a long press (a tap follows the link). The card floats over the grid (the grid does not move) and goes when the pointer or focus leaves; using
it, or clicking any other cell, docks it as before. `gridColumns(spec, hrefOf)`, `LiveSetGrid.peek(row)`, `tests/elements/live-set.test.mjs`.

The grid-live bundle budget is 82,000 bytes (80.0 KB shipped, policy: shipped size + 2%, rounded up to 1,000); the 3.6.0 identity baseline records the one changed sheet (`drishti_grid.css`) and allows the two additive declarations (`gridColumns`' optional `hrefOf`, `open(row, peeked?)`).

**Part of Drishti i10a, the structure release (2026-12-11).** The extension API, Drishti AI, the platform engines and Rūpaka are products of their own, the server is carved into capability jars, and every Maven coordinate is `com.ash.drishtiplatform.<product>`. The versions that go together (the index repository's `COMPATIBILITY.md`, row `i10a`, which also lists the applications):

| Product | Version | Tag |
|---|---|---|
| Drishti (framework) | i10a | `v2.9.11.i_10a` |
| Drishti API | 0.9.0 | `v0.9.0` |
| Drishti AI | 0.9.0 | `v0.9.0` |
| Drishti Platform Engines | 0.2.0 | `v0.2.0` |
| Rachana | 1.7.0 | `v1.7.0` |
| Drishti Elements | 3.8.1 | `v3.8.1` |
| Drishti Lake | 0.9.5 | `v0.9.5` |
| Drishti Tools | 1.2.0 | `v1.2.0` |
| GenUI sample | 1.2.2 | `v1.2.2` |

Known items of i10a (all products): some Python tools tests that start a JVM are load-sensitive (they pass alone); the Rūpaka standalone host is not in i10a (Rūpaka 0.9.0 is the `rupaka` module);
twelve framework mechanisms are covered only through an application's tests; the Analytics engine is off by default until measured; the cluster Net tests are parked for Drill B (the final i10).

Upgrade: take the i10a tags with `python clone_all.py --release i10a` and `build_all.py` of the index repository; the steps are in the framework's [Deployment and QA guide](https://github.com/drishti-platform/drishti/blob/v2.9.11.i_10a/docs/DEPLOYMENT_AND_QA_GUIDE.md) (section 4.1) and, on Windows, [WINDOWS_DEPLOYMENT_i10a.md](https://github.com/drishti-platform/drishti/blob/v2.9.11.i_10a/docs/WINDOWS_DEPLOYMENT_i10a.md).

## 3.8.0 (2026-12-08)

The nine old names stay for one more release; 3.9.0 removes them.

**Grid parity E07, server row model II.** New library `drishti-grid-server` (lazy, row model `server-blocks`): blocks held as frame slices, each level
a partial store (blocks) or a full one (a small level is read whole, then sorted, and for a leaf level read unfiltered filtered, here), select-all carried
as "all except these ids" (`selectionState()`: `all except 2`), transactions on the loaded blocks, `members()` asked of the source. `rdpSource` asks Arrow
pages where the table's `can` has `arrow` (form `auto`, the default) and gains `members()` (the Data Protocol's `distinct`); `serverSideSource` sends
`source`, `date` and `asOf` and reads Drishti's `/api/v1/pivot/blocks` answer as Arrow (rows as views, the rest of the answer from the schema metadata,
keys a record leaves out stay left out) or as JSON. `tests/elements/grid-e7.test.mjs`.

## 3.7.1 (2026-12-07)

The release tree ships the build tool's `manifest.py` and the ECharts patch notes; `dist` refuses an incomplete tool set.

### Fixes

* **dist**: the release tree now ships `tools/elements/manifest.py` (which `build.py` imports; the vendored build tool died with `ModuleNotFoundError: manifest`) and `vendor/echarts/PATCHED.md`; `dist` fails if a shipped tool imports a sibling module it does not ship.

## 3.7.0 (2026-12-07)

### Fixes found by the gate run

* **drishti-grid-columnar**: `setRows` with row objects (a page, a feed, the graph's tables, the AG adapter) replaced the rows' numbers by objects and drew empty cells; it now copies them by column.
* **drishti-data-core**: a row copied from a dataset (it carries `$i`, its place) made `$i` a column of the table in a transaction and broke the next draw; `ColumnTable.fromRows` never takes `$i` as a column.
* **drishti-grid-view**: a pivot with figures asked of the server keeps `data-dg-drawing` until they have come in, so a capture or `Drishti.settled()` never reads "..." cells.
* **drishti-views**: a grid on a server source no longer says "First N of M rows" (it pages the whole table; only the panels that read the limit say so).
* **vendor/echarts**: the six `innerHTML=""`/`=null` clears are `replaceChildren()`, the tooltip's arrow is an element and the data view's words are text (`vendor/echarts/PATCHED.md` lists the three assignments that remain and when a page reaches them): charts paint, open their tooltips and redraw under an enforcing Trusted Types policy with no violation.
* **drishti-chart-report**: the table chart's and the measure bars' tooltips are elements built with the DOM, not ECharts' markup string.
* **drishti-kernel**: a library or part loaded on demand takes its address from the same policy (`trustedScriptUrl`), so a page that enforces `require-trusted-types-for 'script'` loads them.
* **drishti-graph-core**, **drishti-inputs-code**: a graph marks its host `data-gx-laying` from the start of a layout until the frame that draws it, and a code editor marks its host `data-ce-busy` while its engine loads or a lint is waited for or runs; `Drishti.settled()` waits for both.
* **drishti-views-spec**: pinned to Rachana 1.6.0 (contract 1.6: `Grid.rowModel`, `FeedState`, `feed`, `everyMs`, `tail`, `flash`); a test fails when a source names a member of a newer contract than the pin.

### New library: drishti-modules (the module model's parts)

* `drishti-modules` (layer 1, requires only the kernel): `ModuleSwitcher` (one control for the lenses and the active modules by family, a filter that takes the typing, `bindSwitcherKey` for Ctrl+K), `ModuleCards` (My modules: a card per module with a switch the host answers, the refusal said in words, Activate and open), `ModuleTabs`, `ModuleDrawer` (with the required reason for a switch) and `nodeStrip` (Admin → Modules), `guidedSetup`, `firstRunChecklist` and `emptyShell` (the Shell's first run), and `unavailableState` (the honest "Not available on this server yet" a part shows where the server's side is not built). The parts draw what they are given and report what the person did; they ask no server. Sheet `css/drishti_modules.css`, tokens only. Reference: [docs/api/drishti-modules.md](docs/api/drishti-modules.md); tests `tests/elements/modules.test.mjs`.

### Fixed: the one-file pack of every library runs

* A page that vendored the standard pack (`pack --libs all`) threw "drishti-grid-columnar needs drishti-data-core" before it painted, and the libraries after the columnar grid stayed unregistered: the pack held `drishti-grid-columnar` before `drishti-data`, the pack that holds `drishti-data-core`. `Train.carried` now places a pack where its first member is first needed (a required member stands for the pack that holds it). Tests: the whole pack run as a classic script in Node (every library registered), the order rule, and a browser page that loads the whole pack without an error.

### Modular: the libraries

Elements is cut from ten bundles into a small kernel and independent libraries (53 in all, in nine layers) (the nine old names stay for this release as generated packs, and 3.8.0 removes them): a page loads only what it uses, a library requires only libraries of a lower layer, and nothing reaches into another library's `src/`. Behaviour is unchanged; each package below was proven by the move proof (the API surface, the declarations, the side effects, the sheets' bytes and the closure sizes of 3.6.0, recorded as fixtures) and by the whole suite. What a page pays, library by library, is in [docs/LIBRARIES.md](docs/LIBRARIES.md); how to move off the old names is in [docs/USING.md](docs/USING.md#moving-to-the-fine-libraries).

* Modularization M00a: the baseline of 3.6.0 (`tests/baseline_v3_6_0/`: API surfaces, declarations, sheets, closure sizes, side effects, module body hashes), `tools/elements/baseline.py record`, the move proof `tools/elements/moved.py`, and `tests/test_elements_identity.py`. No behaviour change.
* Modularization M00b: the render census (`tools/elements/census.py`, `tests/baseline_v3_6_0/census.json`, `tests/test_elements_census.py`): a DOM, computed-style and box signature of every gallery demo (playground and each documentation tab) and every harness mode, recorded on 3.6.0. No behaviour change.
* Each library has a manifest, `elements/<library>/drishti_library.json` (entry, requirements, sheets, parts, budgets); `elements/drishti_train.json` holds the one version.
  `elements/drishti_elements.json` is now generated by `tools/elements/build.py` (a hand edit is a stale file); one reader, `tools/elements/manifest.py`, serves the
  build, distribution, pack, docs and the budget test. Budgets moved from `tests/test_elements_budget.py` into the manifests with the same numbers.
* Modularization M02a: the bundler writes legacy packs (a library whose manifest says `legacy: [fine libraries]` becomes one file: each fine bundle, then the old name's stub, with its entry module generated), alias files for parts that became libraries (`parts.<p>.alias`), and `export *` across libraries without `library`/`version`/`install`; a library bundle whose name is registered already keeps the first registration (a part's file is untouched). drishti-core gains the registry (`provide`, `provided`, `need`, `providers`) and the words hook (`words`, `defineWords`, `setLanguage`, `language`); the loader follows `provides` (`need`), skips what a pack holds, and `loadPart` is an alias of the library that replaced the part; `register()` accepts `uses`, `provides` and `legacy`. The ten bundles differ only by one wrapper line, and the core by its new modules; core budget 243,000 to 245,000. No behaviour change.
* Modularization M02b: the module guards (`tests/test_elements_modules.py`, checks in `tools/elements/guard.py`): `requires` is a DAG and respects the layers; a library imports another only through its entry and only one it requires; no file under `elements/`, `gallery/` or `tests/` names another module's internal path; every library a library names at run time (`load`, `loaded`, `library`, `loadPart`, `styles`) is in its `requires` or `uses`, and its `need()` and `provide()` points are in its manifest; no API from a global (`Drishti.elements.<x>`, the `libs` table, `loaded('<other>')`); the kernel imports nothing and a `*-core`, `*-model` or `*-spec` library names none of its own family; nothing fine requires a legacy name; the duplicate guard (identical bodies of 60 characters or more, one-line constants of 24 or more). Today's findings are shrinking baselines in the test; each guard is shown on a planted violation. The minimal page per library (`gallery/drishti_minimal.html?lib=<name>`, `tests/test_elements_minimal_browser.py`) loads one library under the strict content security policy and asserts that the requests are exactly its closure. No behaviour change.
* Modularization M03: drishti-grid is split into drishti-tables (document tables and the plain renderer), drishti-grid-model (the engine, no look), drishti-grid-view (Grid, `<drishti-grid>`, the layouts), drishti-grid-ag (the AG-style adapter) and drishti-grid-live (the live set). `drishti-grid` is now a generated pack of the five: the same file, the same API, the same one request, and `drishti_grid.css` is the concatenation of the cut sheets (byte for byte). The runtime manifest table is one line per library. No behaviour change.
* Modularization M04: the core family. `drishti-core` is cut into `drishti-kernel` (base path, DOM maker, events, theme tokens, dialogs and toasts, the loader and the registry; imports no library), `drishti-values` (formats, dates, parsing, the filter model, chips, aggregation, restricted values, states, and the as-of value), `drishti-visual` (tone and ramp colours, sparkline, Explain's drawing, the figure tile and the bullet bar, with its rules), `drishti-keys`, `drishti-resize` and `drishti-app` (the shell, command line and palette, dock, the as-of control, the API client, route state, selection chip, tour). `drishti-core` is now a generated pack of the six: the same file path, the same global and API, one request. `drishti-grid-view` requires `drishti-visual` for the bullet bar, so the grid no longer requires the chart. The as-of module is cut in two (the value, and the control). The month table, the SVG namespace, the line styles and ends, a list, a text, an option and the ULID each have one home. The bundles of the old names differ in size by the wrappers of the members (the pack of the core by 25 KB, within `PACK_GROWTH` of the identity test). No behaviour change.
* Modularization M05: drishti-inputs is split into drishti-inputs-core (the everyday controls), -dates, -code, -forms, -filters and drishti-inputs-approval (the approval panel, a library now). `drishti-inputs` is a generated pack of the first five (same file, same API, one request; its approval part is an alias of the new library) and its style sheets are the concatenation of the cut sheets, byte for byte. The elements table is a registry each library adds its web components to (`INPUT_ELEMENTS`, `registerInputElements`), and each library defines its own in its `install`. The runtime table of the core carries only what differs from the defaults of a library's name, and no titles. No behaviour change.
* Modularization M06: the chart family. `drishti-chart` is cut into `drishti-chart-core` (the spec and its checks, the axis kinds, layers and the map kind, the card and studio modes, Explain, the data table, export, linked selection, live updates, `<drishti-chart>`), `drishti-chart-kinds` (pie, donut, gauge, treemap, sankey, radar, violin, ridgeline, curve, density, lollipop, the 3D trace, segmented, matrix and the calendar), `drishti-chart-panels` (the painter's charts), `drishti-chart-vega` and `drishti-chart-report` (the report part is a library now; `loadPart('drishti-chart', 'report')` still answers, through an alias file). `drishti-chart` is a generated pack of the first four: the same file path, global and API, one request; its sheet is the concatenation of the chart's fine sheets. `kindList()` keeps the order of 3.6.0 whichever library registered a kind. The pack weighs 9 KB more than the old bundle (the wrappers of its members). No behaviour change.
* Modularization M07: the maps. `drishti-maps` holds the geography that has no chart (the projections, the world's regions, the shape loader and the map helper `geoHelper`, which was the chart's lazy geo part), and `drishti-chart-maps` the chart's map kind and `MapView`. `drishti-chart-core` no longer imports the map view: the kind carries its view (`view` in the kind's definition, set when `drishti-chart-maps` registers `map`), and the chart asks the kind for it. `drishti-chart` stays a generated pack, now of six libraries (same file, same API plus the map helper's three names, one request); its geo part is an alias of `drishti-maps`. The chart's sheet is unchanged (the map's rules stay in the chart sheet). No behaviour change.
* Modularization M08: the tree family. `drishti-tree` is cut into `drishti-tree-core` (the model, layouts, org chart, sunburst, icicle, export, keys, the outline and `<drishti-tree>`), `drishti-tree-grid` (the indented tree with measures and the table tree; it adds the grid layout to the registry under `tree.layout`, and the core asks for it there, loading the library if the page has not), `drishti-tree-spans`, `drishti-tree-decomposition` and `drishti-tree-sequence` (the sequence part is a library now). `drishti-tree` is a generated pack of the first four (same file, same API, one request; its sequence part is an alias of the new library) and its style sheets are the concatenation of the cut sheets, byte for byte. A part's alias keeps the part's `install`. No behaviour change.
* Modularization M09: the graph, the data and the events. `drishti-graph` is cut into `drishti-graph-core` (the model, layouts, canvas, chrome, export, lineage, the layout worker, `<drishti-graph>`) and `drishti-graph-table` (the tables on drishti-grid; it adds them to the registry under `graph.panel` and the core asks for them there, loading the library if the page has not). `drishti-data` is cut into `drishti-data-core` (the source contract, the Arrow client, the compute kernels, the data worker) and `drishti-data-rdp` (the Data Protocol client). `drishti-events` is cut into `drishti-events-core` (the hub, topics, subscriptions, flow, the protocol, tabs, metrics, trace, timing) and `drishti-events-link` (the connection, outbox, sequence, transports, status, the shared hub, `connect`), with `drishti-events-mock` and `drishti-events-inspector` as libraries (the old parts are aliases). The three old names are generated packs of their cut libraries (same file, same API plus the few helpers the cut libraries share, one request); the events worker part stays a part of the old name. The two workers moved with their libraries: `GRAPH_LAYOUT_WORKER` and `DATA_WORKER` name the new folders. The grid track's `drishti-data-columnar` is not on this branch; it folds into `drishti-data-core` at the next sync. No behaviour change.
* Modularization M10: the views family. `drishti-views` is cut into `drishti-views-spec` (the contract: the pinned schema, the validator and the builders, no DOM), `drishti-views-core` (the painter, `<elements-view>` and the registry of kinds; it owns the kinds of words and the form), `drishti-views-kinds` (tables, tabs, pages, charts, data kinds) and the eight parts, each now a library: `drishti-views-shell`, `-pages`, `-overlays`, `-makers`, `-tabletools`, `-threads`, `-board`, `-dense`; the icon part is `drishti-icons`, a library with no requirement. `drishti-views` is a generated pack of spec, core and kinds (same file, same API, one request; `kinds()` lists the same kinds in the same order), and each old part name (`loadPart('drishti-views', 'makers')`, `libs['drishti-views:icons']`, `Drishti.elements.views_shell`) is an alias file that holds the library which replaced it. The painter's sheet moves to `drishti-views-core`, each part's sheet to its library; the old sheets are generated from them, byte for byte. A library may say `autoInstall: false` (threads and board): loading it does not define its element, as when it was a part; the page calls `install`. Two one-liners that were written twice across the new libraries have one home (`handed` in the core, `tbtn` in the kinds). The core's entry also exports `defineKind`, `kindOf` and `PanelFrame` (the kinds register through them).
* Modularization M11: the designer and the host's kit. `drishti-designer` names the seven libraries it uses (`kernel`, `values`, `keys`, `inputs-core`, `-forms`, `-code`, `tree-core`) instead of the old `core`, `inputs` and `tree` packs, so a page that loads the designer no longer pays for the grid, the chart engine or the other libraries those packs held (its eager closure is 804 KB, not 1,766 KB, and no engine); its API and what it draws are unchanged. `build.py --root DIR` reads one `drishti_library.json` per library of a host (no train file of its own: the one Elements version is the tree they are built against) and writes the host's index, bundles and checks. `register()` takes `provides`, and `need()` loads the host's library on the first ask. The example is `gallery/host/elements/drishti-extra` (a status pill under the host's own registry point `extra.badge`) with an example page (`gallery/drishti_host_example.html`, which asks for the pill with `need()` and so loads the library on the first ask). No behaviour change.
* Modularization M12: imports narrowed. `tools/elements/narrow.py` reads the entries and rewrites every import of an old name (`drishti-core`, `drishti-inputs`, `drishti-grid` and the rest) in the fine libraries to import each name from the library that holds it; each `requires` follows (an old name becomes the libraries actually imported, the kernel where none), and the packs name what their members need from outside. No fine library requires an old name (guard 7 at zero). The bundles name the library each name comes from: the tree pack's budget rises 170,000 to 171,000 and three lazy parts have a few hundred bytes of allowance. No behaviour change.
* Modularization M13: run-time dependencies declared. `uses`, `needs` and `provides` are filled in: the painter's `library()` asks the registry for a part of a family (`views.part`, `tree.part`; a host's `options.libraries` still wins) and has `part()` and `partStyles()` for the views family's own; the shell, the pages and the events hub ask the same way (`events.part`); the inputs add Select, DatePicker and CodeEditor under `inputs.widget` and the grid's cell editors ask for them there; the inspector declares the grid and is handed it; the map helper reads the maps folder from the kernel. Guards 4 and 5 are at zero. No behaviour change.
* Modularization M15: distribution, pack, declarations and reference. `pack --libs` takes the fine names (`grid-view,chart-maps`); `--with-uses` also packs what the libraries may load at run time (their `uses` and the providers of every registry point they `need`). `--maps` takes asset groups (`--maps world,USA,CAN`; `world` is the world's countries and points, every other group a country's first-level regions by its three-letter code; no value or `all` is every shape as before), so a host no longer ships 7.7 MB of shapes for three countries; the pack record lists the groups. The release index `drishti-elements.json` gives each library its layer, stability, the release that first shipped it (`since`), its registry (`uses`, `needs`, `provides`), its bundle's bytes and SHA-384, and its files' count, bytes and one digest, so a host caches a library by digest; `dist --since <earlier release>` (its index, folder or zip) adds a generated `changedSince` list (added, changed, unchanged, removed, from the file hashes). The API reference is one page per library (`docs/api/<library>.md`, with its place in the graph) under the index `docs/API.md`, beside the generated `docs/LIBRARIES.md` (every library's layer, size and requirements, what a page pays, the registry); the gallery's catalogue carries the same facts. No behaviour change.
* Modularization M17: the migration kit. `python3 tools/elements/migrate.py --scan <folder>` reports (and never edits) every reach into a library's source (with the library that holds the module now), every part entry and every old name (`load('drishti-grid')`, `loadPart(...)`, `Drishti.elements.grid`, a pack's script or sheet), as text or `--json`; `--strict` exits 1 while any is left (the check before the packs go). The old-to-new name table is generated from the manifests into `docs/USING.md` ("Moving to the fine libraries"). Dry run against copies of Drishti's console and the GenUI sample: Drishti has the four reach-ins and six part entries of the plan, the sample has none. No behaviour change.
* Modularization M16 (the part that needs no browser): the final budgets of the fine libraries are their shipped size plus 2%, rounded up to 1,000 (chart-core 223,000 to 150,000, designer 170,000 to 150,000, maps 70,000 to 52,000, tree-sequence 60,000 to 43,000, events-core 110,000 to 97,000, inputs-approval 36,000 to 27,000 and the other libraries that carried an allowance); the JSDoc type paths of five modules name the library that holds the type, so the internal-path guard's baseline shrinks; the gallery's Libraries page, `gallery/drishti_libraries.html` (generated: every library's family, layer, bundle bytes, budget, release, requirements and registry, and what a page pays; static, no script), and a link to `docs/LIBRARIES.md` in the gallery's docs panel. The gallery on the fine libraries and the render census follow after the browser suites run.

### Grid parity track

Grid parity track (branch `grid/parity`): capability parity with the commercial grids, in our own design.

* drishti-grid (E01): the **grid benchmark**. `tools/bench/gen_rows.mjs` (a seeded generator: 20 columns, 100,000 and 1,000,000 rows as an Arrow file, 100,000 also as JSON), the page `drishti_bench.html` (the grid built through the public `Grid` API only) and the runner `tools/bench/grid_bench.py` (first paint, scroll frame times, sort, filter, group, pivot, memory; each step five times, every time also as a ratio to a calibration loop; `--against` compares with a local AG Grid Community build kept outside the repository). The 3.6.0 baseline is in `docs/BENCHMARK.md`.
* drishti-grid (E02): the **row-model contract and registry** (`drishti_row-model.js`, no imports): `registerRowModel`, `rowModelFor`, `rowModelNames`, `rowModelProblems`, the capabilities each model states (`here`, `source` or false). The option `rowModel` names a model; without it the registered model whose `match` fits is used (a datasource: the server model, else the client model). The client and server models register themselves; `ClientRowModel` gains `capabilities`, `ensureRange` and `setGrouping`, `ServerRowModel` gains `capabilities` and `indexOfId`, and `memoryDatasource` filters and sorts with the client model's own filters and every sort key. One conformance kit (`tests/elements/row-model-kit.mjs`, 50 cases: order, filter, groups, open state, ids, events, transactions) runs over every model. The registry is a local stand-in for the kernel point `grid.rowModel`, swapped at the first sync with the modular track.
* drishti-grid-view (E03): the grid's **body recycles**. A scroll keeps the rows still in view (their elements are not made again) and takes the rest out; any other change draws every row again, from the row and cell elements taken out of view (a cell that is only its text is patched in place: class, style, attributes, text). The heading is drawn again only when the columns in view change.
* drishti-data-core, drishti-grid-columnar (E04): the **columnar row model** (`rowModel: 'columnar'`, or an option `table` or `frame`): rows held by column (typed arrays; text dictionary-encoded; one byte per row for nulls only where there are some), no object per row. Filters are a bitmap per column (a text column is tested once per distinct word) anded together, sorts are an index permutation over one typed key per column, ids are found only when asked, the grid draws row views. Groups, figures, open state and events are the client model's, so the answers equal its answers (a test runs both on generated data with nulls, blanks and ties). `ClientRowModel` gained the hooks `init`, `rowOf`, `rowTest` and `matching`.
* drishti-data-core, drishti-grid-columnar (E05): the **query kernels in the data worker**. `runQuery(table, spec)` (filter, sort, group and aggregate over a table by column; groups and figures in the client model's order and with its own aggregation functions, so the figures equal its figures bit for bit) is one pure function: the data worker runs it for a table of 100,000 rows or more (`DataWorker.putTable`, one column a message; `query`; `cancelQuery`), the page's thread for a smaller table or when the worker fails; a request the worker has not begun is skipped when a newer one of the table arrives and an answer of a superseded request is never drawn. The columnar model's `idle()` settles when the newest request has landed; the option `worker` (false, true, or a shared DataWorker) and `workerRows` say when the worker is used. A column the kernels cannot read (a value getter, a column's own comparator, a restricted or mixed column) is answered by the model's own way.
* drishti-data-core, drishti-grid-columnar (E06): **Arrow streaming ingest**. `streamTable(source, {Arrow, onTable})` reads an Arrow IPC stream batch by batch into a table by column and hands out the first rows at once and the table again each time the rows have doubled; `ColumnarRowModel.stream(source)` fills a grid from it while it is scrolled, sorted and filtered (`grow` keeps the rows shown valid). A column `name$masked` (and `name$reason`) makes `name` a `MaskedVector` whose masked cells are the restricted chip; 64-bit integers past 2^53 and decimals are exact text. `arrowSource` answers its blocks from the columns and makes the frame's row views only for a grouped block.
* drishti-views-spec, drishti-views-core, drishti-views-makers (3.7.0 finish): **three gaps of streaming and the grid closed** (and a reserved place no longer carries padding of its own, so a panel drawn in it moves nothing). A grid panel's `rowModel` (contract 1.6 `Grid.rowModel`: `columnar`, `client`, `auto`) now reaches the grid (rows held in the page; a server source keeps its own model), and the maker loads `drishti-grid-columnar` so the default really is columnar. `panel-add` and `panel-replace` carry `datasets: {name: Dataset}` (added to the view before the panel is drawn; a name the view has keeps its rows; at most 20 datasets and 50,000 inline rows each, `STREAM_LIMITS.maxDatasets`, `maxDatasetRows`), so a streamed grid, chart, tree or live panel finds its data. `error` names its panel in `place` (text), no longer `panel`.
* drishti-views-spec, drishti-views-core (G02): **streaming a screen**. The patch ops `skeleton`, `panel-add`, `panel-replace`, `done` and `error` (`STREAM_OPS`, `STREAM_LIMITS` and `streamProblems` in the spec: 200 panels per stream, 200 places per skeleton, 500 ops per frame, heights to 4,000 px, messages to 500 characters): the painter reserves the places with their heights, draws each panel in its place with the height held until `done` (no layout jump), draws a panel again in its element, says an error as text in the panel's place, and refuses an op over a limit in words (`error` event `view.stream`). Every op has a fire case (`views-stream.test.mjs`) and a browser case (`test_views_stream_browser.py`). docs/VIEWS.md "Streaming a screen".
* drishti-kernel (G02): **Trusted Types**. One policy, `drishti-elements` (`trustedHtml`, `useHtmlSanitizer`, `TRUSTED_POLICY`); the toast's `html`, the "more" toast and the chart tooltip's string go through it; a guard (`test_elements_trusted_types.py`) allows no sink without it and no `eval`.
* drishti-grid-model, drishti-grid-columnar (E07): **one grid, a choice of store**. `rowModel: 'columnar'` is the default for rows in the page when `drishti-grid-columnar` is loaded (not for a tree or a datasource); `'client'` keeps plain rows; `'auto'` decides from the data (`autoRowModel`, `autoRows`, default 5,000: plain rows when few, mostly unique or a tree; columnar otherwise); the choice is `GridModel.rowModelChoice` {requested, name, reason}. The columnar model now writes (`applyTransaction`: add, update, remove by id, the client model's result; the columns are made again from the rows after the change) and its ids follow a replaced table. Parity tests run the kit and one scripted sequence (sort, filter, transaction) on both stores. Pivot and its live update, master-detail rows and the AG adapter's nodes and ids are proven equal on both stores (`columnar-parity.test.mjs`); the adapter's node list reads rows through `rowOf`; tree data with `rowModel: 'columnar'` is refused in words. Documented in docs/USING.md, "Where a grid's rows live".
* drishti-grid-window (E08): the **window row model** (`rowModel: 'window'`: the rows a viewer holds of a set the server keeps current, merged by key and version, the window to tell the server; the live set's grid is built on it, and `LiveRows` merges through the same `mergeWindow`) and the **pager** (the option `pagination`: a presenter over any row model: rows and counts of a page, first, previous, next, last, rows per page in the status bar, PageDown and PageUp turn the page at its edge, the page announced). A member of the `drishti-grid` pack.
* gallery: the Row models demo (the same rows held by the client or the server model).

## 3.6.0 (2026-12-05)

* drishti-views: the pages part's icons (an alert's and a banner's) come through the painter's `library('drishti-views:icons')`, so a host that gives the part (the console's renderer, which adopts one sheet and loads nothing into its page) never has the loader add the bundle and every library sheet to the host page; lazy pages part only.
* drishti-views: the painter draws **what Rachana level 1.4's last gap round adds** (contract 1.5; the pinned schema copy has it): (1) a panel's **`landmark: {role, label}`** is the panel's own `role` (`navigation`, `region`, `form`, `search`) named by `aria-label` in place of the `group` named by its title, back to a group when a later paint has none; (2) **`ViewModel.submit`**, a list of `{label, controls?}`: the controls a button applies hold the reader's picks and typing (nothing is asked live), and the button (drawn after the last control it applies by the lazy pages part, `submitBar`) or Enter in one of those fields applies them together, the last one asking the host's bind once; a control no button names stays live; (3) a table's **`caption`** is a visually hidden `<caption>` and **`rowActions: true`** draws the Actions column header of a table with no row to show one; (4) a **selectable bar** (`selects`) is `role=button`, as the console's bar is. Eager views bundle 303,841 of 304,000 (some long trailing comments of the eager sources were shortened to make room; the budget is not raised). Tests: `test_a_panel_with_a_landmark_is_that_region_named...`, `test_a_table_has_its_own_hidden_caption...` (`test_views_pages_browser.py`), `test_with_submit_buttons_each_group_of_controls_waits...` and the bar's role (`test_views_controls_browser.py`).
* gallery: the shell demo's captured model no longer carries a Drishti product version: the gallery stamps the Elements version (`ELEMENTS_VERSION` of the core bundle, read from the manifest) into `footer.version` when it draws, so a host that vendors the gallery holds no product version of its own to keep in step.
* docs: `docs/VIEWS.md` gains the outline options (`headingLevel`, `panelLevel`), the table tools (`tableTools.tree`, `menus`, `filters`, `chart`) and the link hooks (`links.href`, `links.route`, `hrefOf`, links to another origin); the gallery catalogue is regenerated.
* drishti-views: **`Cell.route`** (contract 1.5) is drawn: a table cell with a route link is an anchor to the host's address (`links.route`), a click still raises the cancelable `route` event. The **partial and behind banners** are the lazy pages part's (`bannerEls`), in the words of the console, announced as alerts: "Partial: not every server that holds this page's data answered (a; b). The totals and rows leave out what it holds; the page is whole again when it is back." and "<source> is behind: its last new data was <time>, and it expects some within 15m. What you see may be out of date." (the eager `partial` word is gone). A donut's share line shows one decimal always ("4.5m · 50.0%"). Eager bundle 303,353 of 304,000. Tests: `test_a_cell_with_a_route_is_a_link_to_the_hosts_address`, the banners in `test_frames_strip_panel_provenance...` and `test_computing_stale_waiting_and_a_partial_view`.
* drishti-views: an alert's own buttons (Ask, Print) are set apart from its words by a space in the text itself (`textContent`: "... yet. Ask", not "... yet.Ask"), so a status region reads the same to a screen reader and a text extract as the page it replaces; lazy pages part only, the eager bundle is unchanged. Test: `test_an_alerts_actions_are_buttons_inside_it...`.
* drishti-views: the control kind **`text`** (contract 1.5; Rachana level 1.4, SPEC 2.11.21) is a plain text input (`type=text`, no search placeholder, a group not a search landmark) holding `ControlView.value`; a `search` control is still a search box and a `role=search` landmark. The starting value of a control and the rendered label already come in the ViewModel (`value`, `label`), as does a form field's value (`FormPanel.values`; a password is drawn empty). Eager bundle 302,794 of 304,000. Test: `test_a_text_control_is_a_plain_text_input...` in `test_views_controls_browser.py`.
* drishti-views: the right column beside the main one (panels with `area: right`) is a **named complementary region** (the words `areaRight`, default "Context", a host overrides it by `messages`); a provenance Sutra or connector link hook gets the view's own record when the panel names none.
* drishti-views: the **title line** is a box (`.dv-title`, a div that names the region) holding the pill, the heading (`.dv-id`, an h1 to h5 by `headingLevel`: the entity's id alone, as a screen reader's heading outline reads it) and the counterparty; the heading no longer carries the pill and the "with" words.
* drishti-views: the `panelLevel` option (2 to 6): a host page whose outline puts every panel below its sections (a title h1, groups h2, panels h3, as the console's entity page) draws exactly that; a group's title sits one level above, the panels inside a group stay at the level; test `test_a_host_that_sets_the_panel_level_keeps_its_own_outline`.
* **Entity links hold no address** (i9d): drishti-core `foreignAttrs(doc, href)`; the painter's `linkTo` (every Cell, title, key and chart link) draws an address on another origin with `target="_blank"` and `rel="noopener noreferrer"` (a new tab), one on this origin in the same tab. The live set's record panel no longer builds `/v/<kind>/<id>`: its Open link comes from the new `hrefOf({kind, id})` option (the host's link hook; none, no link). Guard: `test_no_library_source_holds_an_entity_address`. Tests: `test_an_entity_link_on_another_origin_opens_in_a_new_tab_and_one_on_this_origin_stays` (light and dark).
* drishti-views: the **Shell**, the page chrome as a lazy part (`drishti_views-shell.js`, 45,960 bytes, budget 48,500, and `drishti_views-shell.css`, 24,509 bytes, budget 25,700; loaded by `loadPart('drishti-views', 'shell')`): drawn from the shell model a host's server builds once per request and from a view's `page` asks (contract 1.5: title, breadcrumb, section, notices, head tools, chrome mode). The top bar (the brand only from the model, the command line in a search form, search everything, the business date with time travel, Live), the menus as mega panels (disclosures: Down, Up, Home, End, Esc, Left and Right), the tools (servers, approvals, inbox, the packs shown, the theme menu, the person's menu with the clock and Sign out), the public bar for someone signed out, the notices, the section tabs or the rail (only on a page they hold), the page's head (breadcrumb, head tools with confirm, disabled with the reason, menus), the footer; the modes full, bare, embed and print; a phone's chrome (the bar wraps, panels span the screen less a 16 px gutter, the model's phone tools); landmarks and a skip link; every colour a token, so every theme, light and dark. The theme menu puts a theme in force and keeps it in this browser (the person's own theme wins). No address of its own: the host's `routes` and the events `SHELL_EVENTS`. `<elements-shell>` for pages that prefer an element. The eager drishti-views bundle is unchanged (303,837 bytes).
* tests: `test_views_shell_browser.py` (each region, each mode, the keys, the theme kept, a phone's width, landmarks and names, and the host's own chrome of the same model drawn in full), `test_views_shell.py` (the fixtures); a captured shell model and the host's chrome under `tests/support/`; the gallery's **Shell** page.

* drishti-views renderer parity with the server-drawn pages, the measured list of the console's real-shadow comparison (i9d): **a panel without a title draws no heading** (a hidden span names the group, so the outline has no heading made of the panel's id); **an empty table keeps its column headers** (and says it is empty in a row under them); **the items of a group without a title sit at the panel's own heading level**; **an alert panel's `actions` are buttons inside the alert** (Ask, Print), a disabled one with its reason; **a `date` control is a native date input** (`min`, `max`, an ISO value) and **a `search` control a `role=search` landmark**; **a form field of type `bool` is a checkbox**, and a required field's mark is drawn by the sheet (`.di-label-req::after`, with empty alternative text) and is not part of the label's name; **a provenance Source field draws its connector as a link** when the host answers an address (`options.links.connector(name, ref)`), as the Sutra already is by `links.sutra`; a panel's code and key read as one phrase (`CRV · F4`); a title with a second name says the word between the two (the producer's `label`, else `with`); the Shell names its section tabs and rail from the model's `section_label` (default `Sections`, `Section`). Browser tests in `tests/test_views_shadow_browser.py` (light and dark).
* drishti-views: the dense presentations of a table (tiles, a line, chips; `PresentView`) are the lazy `dense` part (`drishti_views-dense.js`, 7,214 bytes, budget 7,600), loaded the first time a view asks for one: 5,200 bytes out of the eager bundle, which makes room for the fixes above (300,307 of 304,000 bytes; the eager budget is not raised). `PRESENTS`, `drawnCell`, `cellMask` and `drawActions` are exported from the entry.
* **One icon library** (i9d): drishti-views' lazy **icons part** (`drishti_views-icons.js`, 181,930 bytes, budget 190,000; `loadPart('drishti-views', 'icons')`) is the one set of icons of Elements: Bootstrap Icons (MIT; `vendor/bootstrap-icons/`, listed in `vendor/VENDOR.md`) drawn as aria-hidden SVG (16 by 16 grid, `fill: currentColor`, 1em). It holds 237 outlines: the 177 Rachana names and the 60 further Bootstrap Icons ids Drishti's shell models and console use. The hand-drawn Feather paths (`vendor/icons`) and the 89-name table of the pages part are gone (the pages part is 18,280 bytes now, 26,475 before). The eager views bundle did not grow (303,589 of 304,000): the painter's `iconInto` asks the icons part directly, so a view with an icon loads one part, not two, and a page with no icon loads neither. One API: `iconEl(name, doc?)` (an SVG, or null for a name the part does not have), `icon(slot, name)` (fills a slot; an unknown name removes it and the words stay), `hasIcon(name)`, `iconId(name)`, `ICON_NAMES`, `ICON_IDS`, `ICON_TABLE`; a name is a Rachana name or a Bootstrap Icons id. The part is generated by `tools/icons/build_icons.py` from `tools/icons/rachana-icons.yaml` (a verbatim copy of drishti-rachana's `spec/1/icons.yaml`, the one table of name to Bootstrap Icons id), `tools/icons/extra-icons.txt` and the vendored font (outlines read from it with the standard library, `tools/icons/bifont.py`; no install, no network).
* drishti-views: the **Shell** draws its icons through the icons part (a model's name, or a Bootstrap Icons id such as `gear-wide-connected`, draws its own glyph; the nearest-name table `NEAR` is only the fallback for a name the part lacks). `options.icon` stays for a host that still loads an icon font (`'bi bi-'` draws the font) or draws its own (a function); the default no longer needs the font.
* tests: `test_views_icons_browser.py` (the part loads once and only when an icon is drawn, not the pages part; aria-hidden beside words; the colour of the text in light and dark; an unknown name draws nothing; `iconEl` on a host page; every table name draws; the Shell draws SVG by name or id and a host font still works), `test_elements_icons.py` (the data is fresh, the table is Rachana's: with `DRISHTI_RACHANA` set its `spec/1/icons.yaml` and `rachana.lang.json` are the same); `tests/support/rachana_icons.json` is the 177 names and their ids.
* drishti-views accessibility and structure parity with the server-drawn pages (i9d): **one heading outline from the host's starting level** (`options.headingLevel`, 1 to 5, default 2: the view's title is that level, a panel one below it, a section's heading at the panel level with its panels one lower, a group item's title one below its panel and the panels inside it one lower again, a tab pane of `layout: columns` likewise; never past h6, so no level is skipped; before, the title was h2, panels h3, section headings h2 and group titles h4). The Shell draws `page.title` as the page's `h1` (`.dsh-title`, first in the page head). A table's filter box sits in a named `role=search` group and says "Filter rows" (as the console's panel macro does). A drishti-inputs form marks a required text or file field with the native `required` as well as `aria-required` (the form is `novalidate`, so only a reader's tool sees the difference). The words of the states follow the macro: a denied panel says the reason first ("Hidden for you", then why) in one status region, a panel with an error says "No data available, the data did not have the shape this panel expects" (the producer's own text after it, still in the alert), the computing strip says "Computing · connector" with no ellipsis; the state block puts a space between its words and its detail. **Per-panel help link:** when the host gives `options.links.help(panel)`, a small "?" link in the panel header (`.dv-help`, named "Help: <panel title>", hidden in print) opens it; without the hook (an embed) nothing is drawn. Eager views bundle 303,589 bytes (budget 304,000). Browser tests: `test_views_outline_browser.py` (outline from levels 1 and 2 with groups, tab panes and sections; names, labels and required marks; state words and roles; light and dark).
* drishti-views: **the tree and grid parts of the console in the painter's table** (host option `tableTools: { tree, menus }`, both off by default; lane i9d R3). `tree`: a table whose rows have `children` is drawn by drishti-tree's table tree in the new lazy `tabletools` part (`drishti_views-tabletools.js`, 9,678 bytes; the eager bundle grows by 41 bytes to 303,534, inside its 304,000): the tree grid with the grid's column menus (sort, hide, pin) or the org chart of the same rows (a chain opens as the org chart; `data.mode` may say `grid` or `org`), a `Tree grid` / `Org chart` switch, a filter box that keeps matching rows and their ancestors (client side: it only shows and hides rows), the producer's total and "more" as the footer, the pivot button beside it; the mode, the open rows and the filter survive a patch. `menus`: a column menu on each heading of a flat table (sort, hide, pin up to here, show all). The tables the tree cannot draw (row picks, events, drills, row actions, `select: multi`) stay the plain table.
* drishti-grid: a column menu of a grid inside a shadow root (the painter's) opens in that root, where the grid's sheet is, with its keys and its outside-click close following the root's focus (it was appended to the document, unstyled); tree data places each sibling by its own row's sort order (a parent that has a row followed its first descendant: sorting a table tree by a column did not reorder the top rows).
* tests: `test_views_tabletools_browser.py` (the tree grid and its footer, the switch, the filter, the grid's menu and a sort, the org chart and its keys, a patch, a flat table's menu with sort, hide, pin and the keys, the pivot button, light and dark and a phone's width).

* drishti-views: a pivot or a drill table drawn by the lazy makers part marks its panel body `aria-busy` until the part has drawn it and then emits `drawn` (as the chart, form and page kinds do), so a reader that waits for the view to settle finds the cells; Drishti's render parity read `examples/pivot-row-groups` in that gap and saw none (`tests/test_views_pivot_phone_browser.py`, 390 and 1280 px).
* drishti-views paints ViewModel contract 1.5, part B (Sutra language level 1.4, 2.11.5, 2.11.13 to 2.11.15; the pinned schema is drishti-rachana's at 8f879c24): **overlays** (`ViewModel.overlays`: a dialog or a drawer is a modal `<dialog>` in the view's own root, role dialog, `aria-modal`, named by its title; Tab stays inside, Escape and the backdrop close it unless `dismiss` is false, focus goes back to what had it; the effects `{do: open, overlay}` and `{do: close, overlay?}` open and close them, at most two are open and a third closes the top one; the painter asks the host to bind the panels, `options.overlay(id, {state, params})`, each time one opens and again after the state changed; `on.open` and `on.close` effects run; `handle.openOverlay(id)`, `handle.closeOverlay(id?)`, `handle.openOverlays`, the event `overlay`); **disabled actions** (`ActionView.disabled`: header actions, row actions and menu entries are drawn disabled with the host's words as the button's title and as visible text, described by it; a press runs nothing and `fire` refuses it as RCH-5001 "action 0 of panel 'x' is disabled: <words>"); **menus** (`ActionView.menu`: aria-haspopup, an Arrow-key menu, entries with their own confirm, requires and disabled, trigger `menu-action`); **new form fields** (password never pre-filled or kept, checklist, radio, file handed to the host through `host.file(file, {accept, field, panel})` which answers a handle that is kept as the value and never uploaded by the painter, code with its `language` in the inputs' CodeMirror, hidden with no control and its value replaced by the one the form was bound with); **the form answer** (`host.post({panel, trigger, values})` answers a `FormAnswer`; `handle.answer(panel, answer)` takes one the host posted by itself: problems shown at their fields with the Form's own linked messages, warnings as notes, problems with no field at the form; a refused answer runs nothing; a sent or cancelled one runs its effects, the state writes go into the next bind; the notice is drawn in the view's tray with its tone, icon and Dismiss button; `go` is the cancelable `route` event; the events `answer` and `route`); **host kinds** (panel kind `host` is dispatched on `HostPanel.kind` through `registerKind`, which now takes a dotted name such as `bi.report`; the component fires its events with `ctx.fire(panel.id, trigger, 0, event)`; with none registered the `alt` words are drawn muted). `open` and `close` effects are handed on as run; the host event of a row or menu action carries the action's id as `actionId` (it was `action`, which hid the host action's own name). A contract 1.4 view paints exactly as before.
* drishti-views: overlays, the answer, the new fields and the menu are the lazy `overlays` part (`drishti_views-overlays.js`, 26,498 bytes, budget 28,000, and its sheet, budget 5,600), loaded the first time a view opens an overlay, answers a form, draws one of the fields or opens a menu. The eager bundle holds the schema of part B inside its 304,000 budget (301,861): the compact schema is generated with more shared constants (spreads for `additionalProperties: false` and `type: object`, constants for the references and arrays that repeat, one function for the thirty-odd per-kind clauses of a panel; `tools/views/gen.py`), which paid for the contract 1.5 additions. `fixtures/fire_cases.json` is regenerated at 8f879c24 and includes `fire/level-1-4`.
* drishti-views paints ViewModel contract 1.5 (Sutra language level 1.4, part A; the pinned schema is drishti-rachana's at 156b9be3): the kinds `group` (layout stack, columns or grid, an item per element, four deep), `prose` (the blocks heading, para, list, code, quote, table, rule and image, spans em, strong, strike, code, br, link, route and picture, a contents list, anchors that move inside the view; no HTML is ever made), `image` (the host's picture, caption, fit, route link; the alt words when there is none) and `alert` (the compiler's tone, an icon by tone, the host's code, hint and links; announced as an alert for bad and warn, a status otherwise); `ViewModel.pageState` is drawn in place of the body and announced as an alert; `Row.actions` end each row of a table or ladder (confirm, requires, a past view disables them; trigger `row-action`); `Cell.sub` is a second quiet line; `icon` on a panel, an action, a tab and an alert (the 89 names of Rachana's set, aria-hidden beside the label); `Timeline.moreLabel` is the hidden-event words. Route links go to a host hook `options.links.route(ref)` (an address) and the cancelable `route` event; the painter never builds an address. A contract 1.4 view paints exactly as before.
* drishti-views: the new painters, the icon set and the row actions are the lazy `pages` part (`drishti_views-pages.js`, 26,422 bytes, budget 28,000, and its sheet); the eager bundle stays under its 304,000 budget (303,825): the compact schema is written with shared constants for its repeated fragments (`tools/views/gen.py`), which paid for the contract 1.5 additions. Icon geometry follows Feather (MIT, `vendor/icons/LICENSE`, listed in `vendor/VENDOR.md`).

* drishti-views renderer parity with the server-drawn panels (rows 1-9, 12-20, 23-24 of the Drishti parity-gap table): a denied panel says why in words by the reason (`deniedHidden`, `deniedRole`, `deniedOff`, `deniedKind`); a computed source draws a strip (`.dv-cmp`: a bar with the percent from `progress.done/of` and the connector while computing, the message when stale, the connector, reason and request id when failed or refused) over the last result when `hasResult`, and the header chip is gone; a Cell whose text is an http(s) address is a safe external anchor, an array text is chips, the inactive tone carries visually hidden words and a title; data-path on cells, rows and metric values; rows with `ev` are focusable; the metric draws `value.label` and its group name; charts: an accessible name by kind, the legend with the limit, the foot (`markText`, `source` link, scatter and graph "more", histogram markers and counts, candlestick last and change), the donut legend with share, a graph's Entities list, units and group column in the data tables (`chartTable(kind, d, messages)`); host hooks `options.links.pivot(source)` (a Pivot button on a table that names `data.pivot.source`, event `pivot`) and `options.links.sutra(name, version)` (a provenance Layout field "Sutra <name> v<N>" as a link, event `sutra`); the server's phone tier (`panel.phone.spark`, `.list`, `.compact`) is drawn, with a Show all button that raises `phone-all`. drishti-views bundle 297,097 -> 316,503 bytes (budget 324,000). tests: `test_views_parity_browser.py`.

* drishti-views parity rows 10, 11, 17, 19, 21, 22 (E1 finish): a table shows its search box unless the ViewModel says `search: false` (row 10; the compiler writes the answer into every ViewModel, so the painter never guesses); a table whose ViewModel has `levels` is a **drill table** (row 11, `drishti_makers-drill.js`): one level at a time with a breadcrumb, an Up button and Esc, the parent row's values, each level's count and total and "No <rows>" for an empty level; each level is an ordinary table (sort, filter, paging); the painter raises `drill` ({panel, path, depth}) and a host may answer `options.drillAt(panelId)` with the address to open first; a surface has the Heatmap and 3D buttons (row 17); a map lists its places ("Open a country" or "Open a region") with a status note for keyboards (row 21); a scatter point that names an entity is a link in the data table, a candlestick's data table has the heads Date, Open, High, Low, Close, Volume, and a histogram marker without a label reads "Marker" (row 19); a timeline keeps the producer's order and never sorts, and its cut reads "N earlier events not shown" (row 22).
* drishti-views bundle held lean: the chart chrome (legend, foot, accessible name, graph entities, surface buttons, map places), the compute strip, the phone glance, the column funnel menu, the drill table and their words moved to the lazy `makers` part (new `drishti_makers-chart.js`, `-states.js`, `-menu.js`, `-drill.js`, `-words.js`; the words register in `LAZY_MESSAGES`, which `say` reads after `MESSAGES`): the bundle is 303,351 bytes (316,503 before; 297,097 at 3.5.2) and its budget 304,000 (was 324,000). Those parts now draw one tick after the panel's frame: a test waits for them; the makers part budget is 59,000 (57,690). A table with no rows shows no search box. New exports: `tableView`, `linkTo`, `LAZY_MESSAGES`.

* drishti-views bundle 322,501 -> 297,097 bytes (budget 304,000 by the 3.5 rule: shipped size + 2%, rounded up to 1,000): the painters of `grid`, `live`, `tree`, `chart`, `spans`, `sequence`, `thread`, `board` and `pivot` moved to a lazy part, `makers` (`drishti_views-makers.js`, 29,896 bytes, budget 31,000), loaded by `loadPart` the first time a view draws one of them. A view of words, tables, charts of contract 1.0 and forms never loads it. The bundle keeps the dataset frame and a stub per kind, so the kinds, `FLOW_KINDS`, `FLOW_REQUIRED` and every export are unchanged; `say`, `drawCell` and `clickable` are now exported (the part reaches the bundle only through its index). pack and dist ship the part from the manifest's one list. `drishti_views-flowkinds.js` is gone (its constants live in `drishti_views-datakinds.js`, its painters in the part).
* drishti-graph: the layout worker's request and answer cross as transferred typed arrays (`wireRequest`, `unwireRequest`, `positionsFromWire`; one table of distinct values for ids, labels, types, groups and ends) instead of a structured clone of every node and edge object (5,000 nodes, 11,000 edges: 27 ms of clone on the page's thread, now about 3 ms plus 17 ms to pack). The long task that started with the request is gone; the one left (60-90 ms, spec 50) starts when the answer arrives and is the page's own reindex, fit and draw.
* tests: the live-flash test finds and reads the flash in one `wait_for_function` (the flash may end between two calls under load); the inputs live-client reconnect test waits on the client's state (a third open or the heartbeat may overtake a strict count on a busy machine), with no 5 s cap.

## 3.5.2 (unreleased)

* views: a table column can wrap (`layout.place[<panel>].wrap`: header labels; `white-space: normal`, 12 em minimum) so a free-text column such as "Why" is not cut; every other table cell carries its full text as a `title`; `.dv-tbl-scroll` shows an edge cue on the side that has more to scroll to (tokens only). Docs: VIEWS.md 6.
* The renderer's panel help link (`/help/panels#<kind>`, `drishti_about.js` and the panel macro) is in the Drishti console, not in this repository: nothing to change here; the host links `/help/rachana-reference-panels#<kind>`.

## 3.5.1 (2026-12-01)

* pack (tools/elements/cli.py pack) ships the lazy parts and the workers: drishti-tree `sequence`, drishti-views `threads` and `board`, drishti-inputs `approval` (and the existing parts: chart `geo` and `report`, events `worker`, `mock`, `inspector`), the hand-written workers (`drishti_data-worker.js`, `drishti_graph-layout-worker.js`) with the modules they import, and the painter-vector fixture `fixtures/fire_cases.json`, so those kinds load from a pack. The parts' style sheets are in the pack's one sheet. `pack` and `dist` take these files from ONE list, the manifest (`parts`, `workers`, `fixtures`, `assets`; `fixtures` is new, on drishti-views), so they cannot differ again; the map helper (chart `geo`) is now a file like every part, shipped with or without `--maps` (the map shapes still need it).

## 3.5.0 (2026-12-01)

* Budgets (policy in `tests/test_elements_budget.py`: at a release, shipped size + 2%, rounded up to 1,000; the headroom is for patch fixes only, and a feature that needs more splits a lazy part): views 329,000, data 78,000, inputs 336,000, core 243,000, events 203,000, graph 180,000, tree 170,000 (unchanged), the `drishti_tree-sequence.css` sheet 6,500. Four lazy parts: drishti-tree `sequence`, drishti-views `threads` and `board`, drishti-inputs `approval`; one module worker for graph layouts. The shared contracts (the Sequence API, the contract 1.4 kind records, the protocol words `sample`, `around`, `distinct`) are documented in [CONTRACTS.md](docs/CONTRACTS.md).

* views (security): a masked table cell (contract 1.3) with producer text beside the mask reads as empty for sort, search, a column condition and "Chart this table"; the funnel lists the mask's words and the "Select", "Open" and "Close" labels carry them, never the producer's text.

* drishti-views: dense screens, read from the ViewModel's free `layout` object ([VIEWS.md](docs/VIEWS.md), 6): `layout.density: "compact"` (`.dv-dense` on the view's root: 6 px gutters, slim panel headers, rows of about 21 px, mono figures, an empty table as one line); `layout.large: {areas, columns}` (a second picture from 1,600 px of container width, `WIDTHS.large`, `fitMode`; an area only it names takes panels, drawn under the picture below 1,600 px; a `large` that leaves out an area with panels is not used); and in `layout.place[<panel>]`: `present` (`tiles`, `line`, `chips`: a table panel as figure tiles, a slim line or a launch bar, in a bare frame, rows clickable as a table row), `draw` (a column by its header label drawn as `spark`, `bullet`, `strip`, `chip` or `toned`; exports `DRAWS`, `parseSpark`, `parseBullet`, `parseStrip`, `parseChip`, `stripWords`, `drawsOf`, `PRESENTS`, `presentOf`) and `rows` (at most n rows, then the table scrolls inside). Views without these keys draw as before. 

* graph: edge types and status words (`edgeTypes`: label, tone, line, end, flow) drawn with dash and end glyph, listed in the legend with counts, in the tables, the CSV and the SVG; a flowing dash only while the view animates and fewer than 500 such edges are drawn.

* graph: a caption under the canvas with the host's count of edges it did not send (`caption`, `setCaption`), `expandAround` (button, Shift+E, the terminal's `expand`) that applies the host's answer and carries its `hidden`.

* graph: `diff` / `clearDiff` / `diffNow` / `setChangesOnly`: added, removed (ghosted) and changed marks with a glyph and a tone, a Changes legend block and table; `clearDiff` restores the data exactly.

* graph: layout in a module worker from 3,000 nodes plus edges (`layoutWorker`, needs `worker-src 'self'`); the same functions, the same picture; a failing worker falls back to the page once.

* chart: interval marks (`series[].interval {low, high, label}`): a stem and a cap at the bounds the row gives, one-sided without a guess, never summed, worded in the tooltip, the labels and the data table; `notes` on a built chart; `notices` and `setNotices` on the card.

* data: `rdpSource.sample`, `.distinct` and `rdpGraph` (a graph over the Data Protocol: the heaviest edges, their nodes, expand around a node), `hidden` and `more` read from JSON and Arrow pages; the plain read is `GET rows`; `rdpSource({events})` follows a table on a drishti-events hub (duck-typed), a reduced fidelity as a notice.

* grid: `notices` and `grid.setNotices` on the card chrome.

* drishti-tree, part `sequence` (ELM-014): `Sequence` and `<drishti-sequence>` (participants, events, statuses by line style and end glyph, activation bars from the host's kinds, folded groups, ordinal and time axes, a windowed layout for 20,000 events by 500 participants, a list and a table as text alternatives, keys, a throttled live feed with "N new"); gallery page `sequence`.

* drishti-inputs, part `approval` (ELM-020): `ApprovalPanel` (fields to check marked by word, the payload as a read-only tree, the hash in full with Copy, earlier approvals with void ones said, a reason, actions; Edit through a Form and the host's `check`, the new hash shown, earlier approvals void on screen, the editor cannot approve; stale and deadline handling; panel-scoped keys); gallery page `approval`.

* drishti-inputs editor (ELM-021): `registerMode` and `modes()` (a host's language beside the built-ins), the JSON mode, `jsonSchema` (completion of property names and enum values, lint with lines: type, required, enum, additionalProperties false, local `$ref`).

* drishti-inputs forms: a `when` that cannot be read is said by field and reason and never hides its field (L15); a restricted value is drawn as the chip, left out of values, changes and validation (ELM-003).

* drishti-tree: the node status chip in the grid, the org chart and the outline (L16, `statusField`, `statusTones`, `nodeStatus`); `notices` and `setNotices` in the card chrome (ELM-004); `rdpChildren` (ELM-011).

* drishti-views, new lazy parts `threads` (`Threads`, `<drishti-threads>`: threaded discussion, inert bodies, streamed drafts, host counts) and `board` (`Board`, `<drishti-board>`: cards in columns and lanes, host counts, `move` raised only), each with a gallery page and a table alternative; `toneClass` is exported from the views entry.

* drishti-views, contract 1.4 kinds `spans`, `sequence`, `thread` and `board` (one module, `drishti_views-flowkinds.js`); dataset form `{rdp: {table, query?, base?}}` through the page's `options.rdp`; lazy panels (`load: "visible"`, one bind per frame, each id once, the `lazy` event); a library's part can be named `"lib:part"` by `ctx.library` and `ctx.styles`.

* drishti-views (security): a restricted cell is the one mask chip in tiles, line, chips and in every drawn cell (`drawnCell` routes `cellMask(cell)` to `drawCell` first); no skip, no dash, never the producer's text.

* drishti-views, `select: "multi"` and bulk actions (contract 1.4, the painter's half of RCH-009, built to the SPEC text of Rachana 1.3 R0): a checkbox column and a "select all loaded" box on a table, the grid's own selection on a grid and a live table, a bulk bar (count + the actions with `bulk: true`), keys in `where.keys` and `event.keys` through the existing action path (confirm once, `requires`, historical-disabled unchanged), the `select` event with the panel's selection, no checkboxes or bar in a past view, a rebind that drops rows drops their selection; gallery page `bulk`.

* drishti-views, contract 1.4: `CONTRACT` is "1.4" against drishti-rachana's `viewmodel.schema.json` at commit b78c3b90 (R2 and R3: `PanelView.select` and `load`, `ActionView.bulk`, `Dataset.rdp` and the four kinds), the copy and its pin synced (`tools/views/gen.py --sync`); the painter's fire vectors are regenerated at that commit, with the five `fire/flow-kinds` cases (spans, sequence, thread, board, a bulk action) run through the painter. Drift fixed: a bulk action fired by code with nothing selected now runs with empty `keys` (the reference's `fire` does) instead of doing nothing; the bar's buttons stay disabled until rows are selected.

* Distribution: the manifest names a library's hand-written module workers (`workers`), and the release tree ships them beside the bundle (`drishti_data-worker.js`, `drishti_graph-layout-worker.js`); before, a page served from the release tree started no worker and used the page's thread. A test serves the release tree and checks that the layout worker ran.

## 3.4.0 (2026-11-30)

Folds in 3.3.3 (never tagged: `ViewModel.selects` and `ControlView.remember` restored, below). Not in 3.4.0 and carried to a later release
(release review I9_ER_WAVE1, findings 13 to 16; the owner may still choose to build some before the tag): `rdpSource` reads rows only by `POST /tables/{name}/query` (never `GET
/tables/{name}/rows`) and follows changes by the minimal SSE form, the bridge or a host's `subscribe` (not by drishti-events `rdp.<table>`
topics); the tree `loadChildren` adapter (the grid's `ServerRowModel` takes an `rdpSource` as it is), the views dataset form `{rdp: ...}` and `spans` as a views kind are not
built; L15 (the `when` shape check in `Form`) and L16 (a status chip on tree nodes) are not built; the mask chip in drishti-inputs' read-only
fields and the notice option on grid, chart, graph and tree card chrome are not built (core's slot, views panels and the live lane have them);
Rachana's `data_client.js` is still a second copy of the wire until Rachana moves `<rachana-view>` onto `rdpSource`.

- **One restricted value and one chip** (drishti-core): a value the reader may not see is `{"$masked": true, "reason": "<word>"}` (the reason is
  optional). `registerMaskReasons({word: words})` is how a host gives each reason word its words (a library names none); `maskChip(doc, value,
  {compact, words})` is the only drawing (dots for the eye, `aria-label` "Restricted: <words>", a tooltip, tokens only, no style attribute); an
  unknown reason draws the plain mask; `maskText` is the copy and export text, "Restricted (<word>)"; `restrictedValue`, `maskReason`,
  `maskWords`, `maskLabel`, `maskReasons`, `clearMaskReasons`. `aggregate` keeps a reason on a masked total when every masked member names the
  same one (`mergeMasks`). The state kit has a fifth state, `restricted`.
- **A notice slot** (drishti-core): `notices: [{id, text, tone?}]` as `NoticeSlot` / `noticeSlot(doc, list)`, `normalizeNotices`, `noticeLine`:
  one status line in a card's chrome, a notice announced once (when its id appears or its words change), tones info, good, warn, bad.
- **Live state in the events client** (drishti-events): a message carries the server's clock, `hlc` (`hlcWall`, `hlcCounter`, `compareHlc`,
  `latencyFrom(msg, offset?)`); a `subd` stream may carry `token` (sent back in `after` while nothing newer was heard) and `at`; a resync
  carries `at` and is also on `$events.resync`; a gap the replay fills is on `$events.healed {stream, from, to, at}`. The status badge says
  "Gap healed at ..." and "Caught up at ..." (`healedWords`, `caughtUpWords`, `timeWords`, UTC). The `fidelity` frame `{id, mode, since}` moves
  a subscription to the new state `coalesced` (`sub.fidelity`, `$events.fidelity`); the badge says "Reduced detail" and `onNotice` gets
  `fidelityNotice(...)`. The mock server offers `hlc` and `fidelity` (`server.fidelity(mode)`).
- drishti-grid: a restricted cell draws the chip, and its copy and export text (`formatValue`) is "Restricted (<word>)". drishti-chart: a
  report's tooltip and mark text say "Restricted (<word>)" for a masked measure (`meta.maskReasons`: column to reason word).
- drishti-graph: `groupCounts` (option, `setGroupCounts`) gives a folded group the size the host knows when its members are not all loaded
  (a map by group value or id, or a function); `showPath({nodes, edges?, label?})` draws a path the host computed as the found path is;
  `highlight(ids, {label, dim})` rings its nodes (dim false: nothing dimmed) and names the mark in the status line; `toolbar: 'top' | 'overlay' | 'none'`;
  an edge given by an id that exists is an upsert in `applyTransaction`; a restricted node or edge label is read as "Restricted" in the canvas and
  the export and drawn as the shared chip in the inspector and the tooltip.
- The bundle budget of drishti-core is raised to 240,000 and the state sheet's to 6,000 (the chip, the slot).
- **One key registry** (drishti-core): `Keys` / `createKeys(options)`: `register({id, keys, scope, area, group, description, when, run, typing, capture})`
  returns the unregister function; chords ("Mod+K") and sequences ("G P") with a time-out; the most specific active scope wins (dialog, panel,
  screen, global; `enter(scope)` or `data-keys-scope`); an area is `data-keys-area`; a second claim of a chord in one scope and area throws and
  names both ids; keys typed into a text field stay the field's unless `typing`; `list()` feeds a keys sheet and the palette; `install(target)`,
  `dispose()`. The palette skips sequences when it lists keys.
- **ApiClient `errorFrom(body, status)`**: an engine or module that answers errors in its own shape returns `{code, detail, issues?}` (or words);
  null leaves the answer to the two shapes `errorWords` knows. `asOf` may now give an as-of value and `asOfHeaders(value)` names the headers.
- **Command line, application shell and route state**: `CommandLine` (mnemonic registry `{word, arg, title, go}`, host `suggest` and `fallback`,
  history, the GO key, an ARIA combobox), `AppShell` (skip link, bar with brand, command line, as-of slot and an icon row with counts, sub-bar of
  facts and actions, link tabs, footer, notifications; `setBar`, `setCount`, `setSubBar`, `setTabs`, `setFooter`, `notify`, `setState`, typed events
  tab, bar, action, state), `routeState` (`serializeRoute`, `restoreRoute`, `RouteState`: one query parameter, a damaged link restores to null).
  `buttonEl` is core's own plain button. Stylesheet `css/drishti_shell.css`.
- **One as-of value and its control** (ELM-007): the value is `"live"` or `{date?, instant?, position?}` (`normalizeAsOf`, `isHistorical`,
  `asOfEquals`, `asOfLabel`, `asOfHeaders`); `AsOf` / `asOfControl` is the Live toggle, field, slider with markers, step buttons and keys
  (`bindKeys` on the registry), Play; every change is one `asof.changed` bus event `{value, previous, live, historical, actionsDisabled, source}`;
  `mark(root)` sets `data-asof-historical`. Stylesheet `css/drishti_asof.css`.
- **Figure tile**: `figure(doc, {label, value, unit, delta, spark, meter, visual, notices, href})`; a delta is an arrow and words as well as a tone
  (`deltaTone`); a restricted value is the chip. Stylesheet `css/drishti_figure.css`.
- L12: `css/drishti_toast.css` styles the default toast tray and toast (`toast()` gives a toast the class `drishti-toast` when none is named).
  L13: `CommandPalette` option `groupOrder` orders the groups of the empty query.
- Budgets: drishti-core 240,000 bytes; drishti-tree 170,000; drishti-inputs 320,000; drishti-views 288,000; drishti-data 52,000. Gallery pages: "Application shell, command line and keys", "As-of control", "Figure tile".
- **drishti-tree: the spans component (ELM-006).** One time-axis component for a trace, a Gantt chart and a timeline: rows `{id, parent, label, kind, start, end, status, after, markers, values}` on a shared axis, three modes by configuration (`tree`, `gantt` with dependency links, `timeline`), open spans that grow to the clock, markers, figures (a non-additive one marked and never summed), zoom, pan, a cut line that says what was running, `applyTransaction` for a live trace, a virtual treegrid of names, a table of every span as the text alternative, and a restricted label or figure drawn by the one mask chip. `Spans`, `SpansModel`, `<drishti-spans>`, `SPANS_EVENTS`; a gallery page with the code that drives it. The tree bundle budget is 170,000 bytes (145,000 before).
- **drishti-chart: the remaining literal mask text goes.** The report kinds (axis labels of a masked axis, the gauge, the histogram and the heatmap-style empty answers) say "Restricted (<word>)" through `maskText` instead of the dots.
- **Inert content renderer** (drishti-views): `<drishti-inert>`, `inertContent(doc, text, {markup, max})`, `markupNodes`/`inlineNodes` with `{inert: true}` and a
  `markdown` panel with `data.inert`: untrusted words drawn so nothing can act. A link is words plus its target as text, an image a placeholder, a tag or a
  `javascript:` address plain text, a bidi or zero-width character a visible token (`‹U+202E RLO›`); a length cap says how many characters it left out.
  No anchor, image, script or handler is ever made.
- **Notices on panels** (drishti-views): a panel's `notices` are drawn by drishti-core's notice slot under the header; the live table's paused and stale
  words (`LiveNotices`, drishti-grid) now use the same slot (the `data-live-banner` hook is kept).
- **Guarded action** (drishti-inputs): `guardedAction({title, preview, form, reason, typedConfirm, expiresAt, hash, actions, fourEyes, run})` answers
  `{ok, action, values, reason, hash, result}` or `{ok: false, why}`; `Form` takes named submit actions (`submits`), and `onSubmit(values, id)`, the
  `submitted` event and a proposal carry the id.
- **The historical state** (drishti-views): `paint(el, view, {asOf})` follows `asof.changed`: the view is marked (`dv-historical`, a banner line), its buttons
  and form submits are disabled when the past is read only, a write is refused with the `blocked` event, and the `historical` event tells the host.
- drishti-data: `rdpSource({base, table, query?, asOf?, live?, fetch?, headers?, csrf?, onNotices?, onRefused?})`, the one Rachana Data Protocol client, as a data source for the grid (sort, filter, one level of grouping and offset or cursor windows pushed down by the table's `can`); `toRdpFilter(filterModel, {quickFilter, quickColumns, kinds})` and `toRdpSort`; the host's mask reasons registered from its base document; each answer's notices and its `historical` flag; `subscribe` (keyed patches in order, a resync on a gap, another epoch or a missed message) and `write` (a ULID id, CSRF token); `RdpError`, `rdpRows`, `rdpKeyId`, `ulid`. `rdpLiveSet(source)` and `rdpSpec(schema)` give `LiveSetGrid` its spec, api and channel from the same source. Data bundle budget 42,000 to 52,000 bytes.
- drishti-data: `rdpSource` carries the whole Data Protocol transport, so Rachana's own `data_client.js` can be retired onto it: `form: 'arrow'` (Arrow IPC pages, only of a table whose `can` has `arrow`, read with the vendored Arrow JS loaded on the first page) and `form: 'ndjson'` pages, `bridge` (the in-process bridge, PROTOCOL 12: requests, changes, window moves and writes as bridge messages), a change stream that is filtered (`filter`), conflated (`everyMs`) and windowed (`window: {keys, top}` with `setWindow(keys, top)`), a host's own `subscribe`, and `asOf` on every page. New in the entry: `RdpBridge`, `rdpArrowPage`, `rdpNdjsonPage`, `rdpFollow` (drishti_rdp-wire.js). Data bundle budget 52,000 to 64,000 bytes, then 70,000 with the protocol checks below.
- drishti-data: `rdpSource` checked field by field against Data Protocol v1. Arrow pages keep every protocol fact: a `<name>$reason` column
  (field metadata `rachana.reason`) gives a masked cell its reason and is no data column; `rachana.at` is `version.at`, `rachana.historical`
  the answer's `historical`, `rachana.notices` its notices (PROTOCOL 3.2, 5.2). The plain change stream is `GET {base}/changes?table=&after=`;
  `POST` only for a filtered, conflated or windowed one (8.2); the SSE reader takes CR LF and CR line ends (`sseFrames`). A capability the table
  does not declare is never used (2): a text `asOf` needs `asof`, a version `{epoch, seq}` needs `snapshot` and is not historical, `filter` and
  `window` on a stream need `changes.filter` and `changes.window`, `write` needs `write` (refused here with `rdp.write.unsupported`). The bridge
  reads `welcome` (its `maskReasons` registered; `baseDocument()` answers it, option `welcomeMs`), answers `ping` with `pong`, and request ids
  are unique per view (12). Only the base on the page's origin or one in `allow` is called (options `origin`, `allow`; else `rdp.forbidden`
  before anything is asked, 9). A patch keeps `reset` and `top`, a gap its `expired` (`rdpLiveSet` applies `reset`, passes `top` and
  `expired`); `rdp.cursor.invalid` starts the cursor walk again from the first page (6.2); a decimal filter value travels as exact text with
  `type: decimal` and a null group key as `is-null` (7). drishti-core: `normalizeNotices` reads the protocol's and contract 1.3's tones `muted`
  and `ok` as `info` and `good`, so a panel notice of tone `ok` is drawn good.
- **drishti-views on ViewModel contract 1.3** (review finding 4): the specification copy is drishti-rachana's at fa1ea325 (`CONTRACT` 1.3: `Masked`,
  `Notice`, `AsOf`; `ViewModel.maskReasons`, `asOf`, `historical`; `Cell.masked`; `PanelView.notices`). The painter registers a view's
  `maskReasons` and draws a `Cell.masked` as the mask chip (class `dv-masked`; a live update in place draws it too); a 1.2 view is drawn as before.
- drishti-grid: column options `flex` (a share of the free width), `wrap` (the row grows to its text, measured for the rows in view), `link` and `chips` (anchor and chip cells), `restricted` (every cell the restricted chip; sort, filter, group, pivot and sum refused in words on the new `refused` event and in the status line; `restrictedWords`); grid option `autoHeight` (true or a row cap); a restricted pivot member is one label; `flexWidths` exported; `LiveSetGrid` columns take `restricted`.
- drishti-views (3.3.3): `ViewModel.selects` restored: a click or Enter on a table row (its `pick`) or a bar (its label) in a panel a `selects` entry names sets that entry's control (the same value again clears it), through the control's `change` (effects, bind, `control-change`); the rows and bars whose pick is the control's value are marked (`aria-selected`, `.dv-picked`); the status region says what was set.
- drishti-views (3.3.3): `ControlView.remember` restored: a control that says `remember` keeps the reader's value through `options.remember` `{get(key), set(key, value)}` (key `drishti.ctl.<scope>.<id>`, scope `options.scope` or the view's `ref.kind`), else the browser's local storage (a throwing storage is tolerated); the remembered values the reader has not overridden are applied together with one request.

## 3.3.2 (2026-11-22)

- **A view's controls are drawn by the painter** (drishti-views): a ViewModel's `controls` (dropdown, cascading, top-n, multi-select, toggle,
  segmented, date, date-range, number-range, slider, search) are drawn with drishti-inputs' own components (Select, MultiSelect, Switch,
  ButtonGroup, DatePicker, DateRangePicker, WhatIf; a search or a number is the library's field) in the bar under the title line, a side bar
  or a panel's header (`placement`), each a `[data-ctl=<id>]` holder with its label, drawn in the first paint with its height kept (nothing
  moves when drishti-inputs fills it). A pick runs the control's change effects, then the host's `bind` with every value the reader set
  (`ctl.<id>` in `params`, `controls`; `panels` names the panels it will draw again, null for the whole view), and the panels the control `reads` are drawn again in their frames (the header's controls stay, with
  the focus); typing counts when the reader pauses; a bind's `controls` bring new options and corrected values; a status region tells a screen
  reader which panels were updated, and the panels being read again are `aria-busy`. Without `bind`, a view given by its address is read
  again with the values. New: the paint option `controls` (the values the reader had set, as query text or an object; `false`: none drawn,
  the host draws its own), the event `control-change` `{control, value, values, query}`, the handle's `controlValues` and `controlQuery()`,
  `<elements-view controls="...">` and its `controls` property, and the exports `CONTROL_KINDS`, `Controls`, `controlValues`,
  `controlQuery`, `controlText`. Until now the painter passed `ctl.*` through and drew no control: a screen embedded through the painter
  (another page, a pure-JS application) showed none. The bundle's budget is 276,000 bytes (263,045 with the controls, plus about 5%).

## 3.3.1 (2026-11-21)

- **Report charts** (drishti-chart, a new part `report`: `drishti_chart-report.js`, loaded beside the bundle or by `loadPart('drishti-chart', 'report')`):
  a report page's chart visuals drawn from the server's answers, moved in from Drishti's BI so that a host draws no chart of its own.
  `reportOption(visual, answer, env)` builds bar, column, line, area, combo (a second axis), small multiples, pie, donut, waterfall, treemap,
  heatmap, scatter, bubble, gauge, funnel, histogram (the server's bins), box plot (the server's figures) and the rolling line of a live visual,
  with stacks and 100%, the highlighted part over the faded whole, the host's conditional colours and the format's axes, labels, legend and
  series colours; `drawReport` and `mountReport` draw it with the keyboard's marks, hover, click, live redraw in place and the range brush
  (`reportBrush`); `reportMap` draws countries and a country's regions over the geo part's helper; `sparkline`, `pythonOption` (a program's
  option made safe and themed), `measureBarsOption`, `drawOption`, `tableChartOption` (Chart any table's option, every colour a token) and
  `OptionChart` (one engine instance: draw, resize, tip, SVG, PNG). The part's budget is 70,000 bytes (66,198 when written).

## 3.3.0 (2026-11-21)

- **IDE launchers follow the platform standard**: one `run-configs/`, every launcher named `Elements: <verb> <what>` (IntelliJ folder `Elements`), the same names as the VS Code tasks and launches; `Elements: test` (all pytest suites) added; the check `tools/launchers/check_launchers.py` (static test `tests/test_launchers.py`).

- **A link whose target is missing is still a link** (drishti-views, links): its `missing` chip says so; only a `denied` target is drawn as words.
- **Table tools for embeds** (drishti-views, drishti-chart): the paint option `tableTools: {filters, chart}` gives a table a funnel on each column
  heading (values with counts, search, Select all, a number condition such as `> 1m`; filters combine across columns and survive a patch) and Chart any
  table (the rows as shown opened as a chart in a dialog beside the table: kind, across, series; the card's data table and export). drishti-chart's new
  `TableChart`, `openTableChart`, `tableChartSpec` and `tableChartData` chart any rows of text; a grid panel's "Chart the range" opens the same dialog.
  drishti-views' size budget is 255,000 bytes (243,130 with them; was 232,000).
- **The host styles and loads** (drishti-views): `sheets` (constructable sheets adopted by the view's root; the painter links no stylesheet) and
  `engine` (the host loads ECharts its own way); without `engine` the painter loads the vendored chart engine itself the first time a view has a chart.
- **A candlestick's data table prints the producer's texts** (drishti-views): `openText`, `highText`, `lowText`, `closeText` (the raw number only
  when a text is absent), as the contract carries them.
- **`complete` gives a ViewModel without a contract the painter's** (drishti-views): a document with no `contract` speaks contract 1.

- **Quoted-phrase search in all ten search sites** (decision accepted): a "quoted phrase" is one word in the grid, tree, inputs, designer and core
  filter searches, one reader (`searchWords`), no site keeps its own. **Core's size budget is 190,000** bytes (was 180,000; deliberate, owner: bigger
  is fine when deliberate).
- **Button and ButtonGroup** (drishti-inputs, new): the one way a screen draws a button. `button(doc, {label, action, variant, pressed, toggle, role,
  selected, current, data, attrs, onClick})`, `<drishti-button>`, `<drishti-button-group mode="single">`. The gallery's 35 hand-made buttons (the toolbars, the
  tabs, the mode segment, the navigator, the link button) and the chart studio's kind rail now use it; a guard fails on a new hand-made button in the
  gallery or the studio, and the libraries' own internal buttons (167) are counted and may only fall.
- **One name per thing** (breaking): chart kinds lose their aliases (`column`, `columns`, `bars`, `lines`, `point`, `points`, `doughnut`, `box`, `box-plot`,
  `hist`, `choropleth`, `geo`, `candles`; `KIND_ALIASES` is gone) and the engine's aggregations lose theirs (the views keep the ViewModel's `distinct`, translated at their own boundary by `engineAgg`) (`average`, `mean`, `distinct`, `countDistinct`: write `bar`,
  `line`, `scatter`, `donut`, `boxplot`, `histogram`, `map`, `candlestick`, `avg`, `count_distinct`). A spec with an old kind is refused by its name.
- **Known duplicates folded into drishti-core** (all libraries): `isObject`, `clamp`, `pad`, `copyText`, `fetcher` and `now` (one copy each, the local ones removed);
  `searchWords` and `hasWords`, the one quick-search reader (a "quoted phrase" is one word) used by the grid, tree, inputs, designer and core filter;
  the aggregation engine (`aggFunc`, `aggregate`, `registerAggFunc`, `isMasked`) moved to drishti-core with the masked rule, used by the grid, the views and the
  Vega-Lite chart (`median` stays in the chart); `formatCount` for counts. The grid, views and chart keep their public names.

## 3.2.0 (2026-11-21)

- **The painter in a shadow root takes a pack's stylesheet** (drishti-views): when the page links `drishti-elements.css` (a pack), the view's shadow root links it once
  instead of asking for one file per library (404s in a pack, an unstyled grid); the loader adds no per-library sheet to a page that links the pack's.
- **The grid's live-mode edit UI** (drishti-grid, drishti-views): for a live table whose declaration says `edit: cells` or `beside`, the grid reads the
  schema's `write` (only those columns, their rules, the reason mode; no `write`, no edit control) and edits it: cells mode an editor by each rule
  (number, text, pick list, date), beside mode a record panel (a drishti-inputs form) with Save and Cancel; a masked cell is never editable. The
  page checks the rules first, then `write({id: ulid, op: update, key, basedOn: the row's version, set, reason})`, the same id on a retry; the row is
  never changed locally: the cell is marked sending, queued or held (with the host's message) until the table's patch arrives. 409 says who changed
  the row and when, the value now, and offers Edit again; 422 puts each message on its column; 403 and 405 make the row read only; 404 drops it.
  The held-changes tray decides in cells (`state`: released or rejected, a rejection asks its reason, `basedOn` held). Enter or F2 edits, Escape
  cancels, Tab goes to the next editable cell; every editor has a name. The paused and stale banners come from the schema, "N new" counts rows that
  arrive above a scrolled page. The page's `options.tables(ref)` answers `schema()` as well as `page`, `follow` and `write`. Fix found by it: the
  grid in a shadow root looked its cells up in the document (an editor opened hidden).
- **G2 golden: budgets alone, browsers required, the pack's own version** (tests, tools): the performance-budget tests (pytest marker `budget`,
  Node tests named `budget: ...`) run serially after the parallel run, in the standard command `python3 tools/run_tests.py`, so load cannot fail
  them; Playwright is pinned (1.64.0) and a missing Playwright or Chromium fails the run with the install command (no silent skips); the run
  fails on any skipped test. `tools/elements/cli.py pack --label <version>` makes the pack say the version of the folder a host pins it in
  (`3.2.0-dev+<commit>`), in its record and headers. The fire fixture is regenerated against Rachana's latest `g2/integration`.
- **A surface's point clicked in Chromium, heatmap and 3D** (tests): the 3D view drawn by the vendored ECharts GL, each point clicked
  where the camera shows it, fires `point-click` on that mark and hands `{panel, ev, set}` to the host; on the heatmap an empty point is
  no mark. Fix found by it (drishti-chart): the surface heatmap's tooltip no longer asks for ECharts' arrow (`position: 'top'`), whose
  inline style a strict CSP (`style-src-attr`) refused.
- **Test pins and flake** (G2 gate F15, F18): `tests/support/fire_cases.json` carries the drishti-rachana commit and the hash of the `fire` case
  files it was made from (`tools/views/fire_fixture.mjs` writes both); `tests/test_views_spec.py` reads Rachana's files by that commit, never by the
  branch the sibling checkout has out, and fails when the cases at the pinned commit differ from the fixture, naming the one command that moves the pin: `node tools/views/fire_fixture.mjs --pin <commit>` (checks the commit out, builds its runtime, rewrites the fixture). No moving ref is compared. The ViewModel schema pin is read the same way.
  The Node timing budgets measure CPU time, and the 200 KB validation budget takes the least of its rounds, so a parallel run no longer fails them
  (160 runs of the Node suite, eight at a time: no failure).

- **Painter `requires` fails closed** (G2 gate F10, owner O8): an action button that names a permission is enabled only when `options.host.allowed(name)`
  answers exactly `true`; with no hook, any other answer, or a hook that throws, it is disabled. A page that wants every button passes
  `allowed: () => true`. Elements still runs no host action.

- **Pivot cells and surface points are marks** (drishti-views, drishti-chart; ViewModel contract 1.2: `Cell.ev`, `set`, `on`,
  `Surface.ev`, `set`, `on`): a pivot cell with a figure is clickable (keyboard too), runs its effects as `point-click` and hands its
  `ev` to the host as the `point` event; a surface point (heatmap and 3D) does the same through the chart. `marksOf` counts a pivot's
  cells and a surface's points row by row; the schema copy synced with drishti-rachana 19b16da; fire fixture regenerated.
- **Formats `pct4`, `bp1`, `df4`, `price4` bundled** (drishti-core, `data/formats.yaml`): Rachana's language level 1.2 promotes these four
  names from Drishti's packs into Core with Drishti's definitions, so the shared table carries them (`since: "1.2"`, kept in
  `SERVER_FORMATS`); a painter draws them from any view. **`pack --data`** puts `data/formats.yaml` and `data/world-regions.yaml` in the
  pack (hashed in its manifest), so a host pins the painter and the tables it formats with in one folder.
- **Forms, actions and control changes** (drishti-views, drishti-inputs; ViewModel contract 1.2): the `form` panel drawn by drishti-inputs' Form (types, options, required, min and max, starting values, Submit and Cancel; a refused submit shows the messages the host's `check` hook answers, nothing is evaluated in the browser); panel `actions:` buttons in the header (confirm in a dialog, `requires` through `host.allowed`); `handle.change(control, value)` for a control's `on.change`; effects read `event` (a submitted value, the new control value). `Form` option `cancelLabel` and `onCancel`. The `fire/forms`, `fire/actions` and `fire/change` cases of drishti-rachana run through the painter in Chromium and on the store under Node.

- **Charts, views**: a chart drawn before its box had a height (the engine at 0 px high) now follows its own box: each chart container is observed, not only the view, so the chart-point click is steady under parallel load (the browser test waits for the chart to be sized to its box).
- **IDE launchers**: `run-configs/` (PyCharm configurations for the checks and the pytest suites; Maven launchers of `pom.xml` for the Node tests and the gallery server, so IntelliJ Community on Windows needs no bash) and `drishti-elements.code-workspace` for VS Code; README, Build and run in the IDE.

- **Treemap and bullet panels** (contract 1.2): `treemap` drawn by drishti-chart's panel charts (cells nested by group, toned by sign,
  the groups' labels on top, no zoom; a cell that carries its row is a `point` event) with its data table; `bullet` drawn by drishti-views
  as elements (the zones, the bounds, the figure's mark toned by its zone, the bounds' words, a meter for assistive technology).
- **Several series on a line panel** (drishti-chart's panel charts, drishti-views; contract 1.2 `Series.mark`, `axis`, `ev`): a series'
  mark (bar, area, point; a line by default), a right-hand axis when a series asks for it, the palette's colours past the first, and a
  legend drawn by drishti-views as elements (the engine's legend writes inline styles); a click on a mark that carries its row (a series'
  `ev`, else the chart's) is the view's new event `point` (`{panel, ev, series?, set?}`; `PanelCharts` option `onPoint`, `pointOf`).
- **The live kind** (drishti-views; ViewModel contract 1.2, the pin moved to drishti-rachana g3/kinds): a grid over a live table of the
  Data Protocol. The dataset's `live` reference (table, window, top, filter) is read through `options.tables(ref)`, the page's live tables
  (drishti-rachana's `liveTables` over its DataClient: `page(query)` and `follow(after, keys, top, onPatch, onGap)`): the first window in the
  panel's order, a windowed subscription with its keys, each patch applied (reset, remove by key lists, update with ticking cells, add,
  `top` inserts first, the total), rows past the window leave from the bottom and the window follows, a gap reads the page again; "n of N
  rows, live" under the grid; without `options.tables` the panel says so. Cell bars: a column's `bar` (grid and live) draws drishti-grid's
  `barCell` against the column's largest magnitude. Browser tests with an in-page live table.
- **Donut clicks and tooltips under a strict CSP** (drishti-views, drishti-chart): the donut shape of an hbar fires `bar-click` on the slice's bar exactly as the
  bar form does (`set` and `on` lists, contract 1.2; each slice carries its bar). The panel charts' tooltips are elements built with the DOM
  (`elementTooltips`; no markup string, no style attribute), so no chart tooltip needs `'unsafe-inline'` for styles; the chart-click browser test
  now asserts zero CSP violations instead of skipping the check.

- **State and effects** (drishti-views, ViewModel contract 1.2, the pin moved to drishti-rachana `g2/integration` c89e068; the painter's side of
  Rachana's I1): the painter keeps `state[]`; a click on a table or tree row (depth first through `children`), an hbar bar, a timeline event, a
  figure (metric, gauge, kv, status) or a chart point (scatter, waterfall, candlestick, a line or area's x position) runs the mark's `set` or `on`
  list exactly as the `fire` conformance cases say: `set`, `toggle` and `clear` on the state, `notify` and `host` handed to `options.host` (never run
  by Elements), the state sent back through `options.host.bind` for the next bind, and only the panels the changed states' `reads` name drawn again.
  `handle.fire(panel, trigger, mark)`, `handle.stateValues`, the events `state-change`, `notify`, `host` and `bound`; a trigger the screen does not
  have answers `RCH-5001`. Evaluation stays with Rachana: nothing is evaluated here. The bundle's budget moves to 209,000 (198,954 measured, plus
  about 5%). Tests: the 13 `fire` cases through the painter in Chromium and on the store under Node (`tests/support/fire_cases.json`, made by
  `tools/views/fire_fixture.mjs`).
- **Studio widgets** (drishti-inputs, for Rachana Studio's screens; no bespoke UI): `SplitPane` (horizontal or vertical, minimum and maximum sizes,
  sizes kept as shares, the separator by pointer and by keyboard: arrows, Shift, Home, End, Enter; remembered with `persistKey`; `<drishti-split>`);
  `Tabs` (tablist, roving arrows, disabled tabs skipped, badge, closable, a panel made when first opened; `<drishti-tabs>`); `NavList` (a searchable
  list under headings that nests into a tree; search by label, detail and group keeps a match's parents; keyboard on `aria-activedescendant`;
  `<drishti-nav-list>`); `ColumnMap` and the form field type `columnmap` (a table of local columns, each a select of the caller's columns, the
  same names mapped at the start, required, type and uniqueness problems in words; `identityMap`, `mapProblems`, `typesFit`; `<drishti-column-map>`).
  drishti-inputs' bundle budget raised to 310,000 bytes for them (295,747 measured).
- **Fixed** `searchOptions` threw on options that were plain strings, numbers or `{value}` alone (so a list of strings never filtered); it now reads
  them as labels (and returns the items as given).
- **Fixed** drishti-views: `complete()` filled `ref` and `provenance` with `null` (a record behind a reference), so a minimal view still failed
  validation with "ref is null; it should be an object"; it now fills the record's own required fields. New painter option `complete` (and the
  `complete` attribute of `<elements-view>`) completes a view on a copy before checking, so a producer that sends the minimum draws without the console warning.
- **Documented**: an enum is radios up to three values and a select above; `widget: 'select'` (or `'radio'`) forces either whatever the count.

## 3.1.0

Released 2026-11-21. drishti-views, the tenth library: whole screens from a ViewModel of contract 1 (drishti-rachana's
`spec/1/viewmodel.schema.json`, pinned): the validator, the painter with every kind of contract 1, live frames (conflated; over
drishti-events or a plain stream), `<elements-view>`, and the builders of views and frames with `sse()`; and contract 1.1's datasets with
the `grid`, `tree` and `chart` kinds. Still 3.1.0: nothing was tagged since, and every addition is new API (the versioning rules make an
addition a minor, and 3.1.0 is that minor).

- **Datasets, grids, trees and charts** (drishti-views, VIEWS_DESIGN step 5; ViewModel contract 1.1, the pin moved to drishti-rachana
  `g1/integration` 52e112f): a view's `datasets` by name in six forms (`values` with `fields`, `rows`, `name` handed by the page through
  `options.data`, `arrow` by address or base64, REST `pages` read a window at a time, a `server`-side row model), each address passing the
  data allow-list (the page's origin, the view's origin, `options.data.allow`); raw values formatted by the field's `fmt`, the mask as the
  mask; the kinds `grid` (drishti-grid: virtual rows, typed columns, groups, an order, a pivot in the browser, a sign tone, pinned and
  hidden columns, group figures), `tree` (drishti-tree, four modes, measures rolled up) and `chart` (drishti-chart: bar, line, area, scatter,
  pie, donut, heatmap, histogram over a derived read: rows combined per `x` and `by`, the largest categories kept); panels share a dataset;
  the frame op `rows` (reset, remove, update, add by key) reaches every panel that reads it (a grid by transaction, a tree and a chart in the
  next animation frame); each library loaded and its sheets adopted into the shadow root only when a view needs it; `handle.dataset(name)`,
  the events `select` and `drawn`; map `points` drawn as the geo helper's bubbles (a bubble with a link opens it; listed in the map's data
  table). Builders: `dataset(name, rows, o)`, `grid`, `tree`, `chart`, `frame().rows(...)`, `stampOf(view)`: a view is stamped `1.1` only when
  it uses what 1.1 adds. The validator bounds inline rows (`limits.rows`, 50,000). Gallery page *Datasets: grids, trees and charts* with
  made-up data from a seeded generator (a blotter of 10,000 trades that can tick live, a risk hierarchy of 64 books, a year of daily P&L by
  desk with VaR, DV01 by tenor, 3,000 trades by counterparty, and a pivot of 10,000 positions); *Maps in a view* gains trading hubs as
  points. Node tests (`views-data.test.mjs`) and browser tests (`test_views_datasets_browser.py`: 10,000 rows virtual, patches through a
  grid and a chart, a tree and charts of derived reads, pages, a server, rows by name, a refused origin, map points, every gallery
  example). The bundle's budget moves to 192,000 (182,651 measured, plus about 5%: the datasets, three kinds and a schema 13 definitions
  larger).

- **Maps out of the box** (drishti-chart, drishti-views): drishti-chart's **geo part** (`drishti_chart-geohelper.js`,
  `loadPart('drishti-chart', 'geo')`): the map helper of a view's map panels (`world`, `region`, `find`, `place`, `project`, `bounds`,
  `option`, `codeOf`) over the vendored Natural Earth shapes (the world's countries, every country's first-level regions: the United
  States' states with Alaska and Hawaii as insets, Canada's provinces and territories) and the Elements projections, with a layer of
  bubbles at places or at a longitude and latitude. drishti-views uses it by default: a map panel draws with no host helper (a host's
  `geo` still overrides it; `geo: false` turns maps off in words; `mapsBase` names another folder), loading the part and only the
  shapes that map needs the first time a view has a map. `locate(geo, lon, lat)` places a point in the United States' insets (the
  chart's map kind's bubbles use it too); maps keep their shape in any box (`preserveAspect: 'contain'`, also the map kind). `cli.py pack
  --maps` packs the part with the shapes. Gallery pages *Maps in a view* and *The map helper: bubbles*; USING's Maps section; CONTRACTS'
  map helper; Node and browser tests (a world choropleth, a US states map, a Canada map, a bubbles layer).
- **drishti-views** (new, being built in the steps of `docs/VIEWS_DESIGN.md`; steps 1 to 3 here): the ViewModel specification as a
  pinned copy of drishti-rachana's `spec/1/viewmodel.schema.json` with its compact form (`tools/views/gen.py`, written by the build) and
  conformance vectors; `validate(view, { strict })` (normal mode ignores unknown fields and words as the specification asks a consumer to;
  strict mode refuses them; the bounds and the keys that would reach a prototype are refused in both); `paint(el, source, options)` and its
  handle: the title line, the strip, the freshness line and the function keys, the panels' frames with their states, the layout (two
  columns, named areas, tabs, folds, sections, a sticky area, the divider; the container's medium and narrow forms in the phone order),
  frames of the live stream applied in one animation frame, the cards drawn instead of a view, navigation in place; `registerKind`.
  Speed budgets in `tests/views_budget.json`.
- **drishti-views** (step 4, the kinds of words and tables): `kv` and `provenance` (label and value pairs), `status` (the values as
  toned chips), `metric` (one large figure, its change, unit and caption; updated in place by a patch), `markdown` (a basic markup of
  headings, emphasis, code, lists and links built as DOM nodes; a tag in the text stays text, an address an href may not carry stays
  text), `links` (with badges and statuses; a denied or missing one is not a link), `timeline` (oldest first, "3 more events"),
  `table` (sort by a column, a numeric column ordered by its text's number; a filter box; rows a hundred at a time; rows with children
  opened and closed, a level's own column heads, subtotals and a total; a row with a `pick` raises the handle's new `pick` event),
  `ladder` (the current row marked `aria-current`), `pivot` (rows nested by their path, groups opened and closed, the column across,
  row and grand totals, heat over the values) and `tabs` (fields and whole panels per tab, as tabs or columns, nesting at most four
  deep). A patch that replaces a table keeps its sort, filter and open rows. The ViewModel schema re-synced from drishti-rachana's
  g1/integration (only its `$id` changed).
- **drishti-views** (step 6, the kinds of charts): `line`, `area`, `waterfall`, `histogram`, `scatter`, `candlestick`, `surface`,
  `graph`, `map` and `hbar`'s donut drawn by drishti-chart's panel charts (a graph by drishti-graph), loaded through drishti-core's
  loader the first time a view has such a panel (a page of words and tables loads no chart engine; options `libraries`, `geo` and `gl`
  for a host that gives its own); `hbar`'s bars and `gauge` (a `meter`) drawn as elements; every chart carries its data table, closed
  until opened; a patch moves a drawn chart to its new data; the charts are disposed with the view. Every kind of contract 1 is now
  drawn; datasets and the `grid`, `tree` and `chart` kinds wait for the specification (contract 1 has no `datasets`).
- **drishti-views** (step 7, patches): frames that arrive faster than the page paints are conflated (`conflate(patches)`: the newest
  strip cell per index, panel per id and provenance win, in the order of their last arrival, never across `deleted` or `restored`;
  `metrics().conflated` counts them); a hidden page paints nothing, keeps only the conflated pending state and catches up in one paint
  when shown; a view that arrives in pieces (every panel computing, then a `panel` patch each) ends as a one-shot paint of it.
- **drishti-views** (step 8, live): `paint(el, view, { live: { events | url, topic?, raw?, resync?, connect? } })` subscribes the view's
  topic (default `views.<the view's id>`) through the page's Events or one connected for it (drishti-events loaded only then); a
  message of kind `view` paints the whole view again, `view.frame` applies a frame, `view.piece` one patch; a gap drishti-events cannot
  fill (a resync notice, a new epoch) reads the view again (`resync()`, else the address it was painted from) and paints it
  (`metrics().resyncs`); a plain stream (Server-Sent Events named `view` and `frame`) through raw mode; the connection's state is a chip
  in the status line and the view is marked while the line is down; the subscription and its connection stop with the view.
- **drishti-views** (steps 12 and 13, the element and the builders): `<elements-view>` (`define({ tag })`, installed by the bundle;
  `viewModel` and `options` properties, `src`, an inline JSON script, the attributes `density`, `header`, `panels`, `locale`,
  `validate`, `label` and `live`; disposed when it leaves the page; `elements-view:painted`); `view(title)` with one method per kind
  of contract 1 (`provenancePanel` for that kind), `panel(obj)`, `ref`, `title`, `strip`, `key`, `provenance`, `layout`, ids guessed
  from titles and the fields contract 1 requires filled from the schema (`complete`), each panel checked when added and the whole by
  `toJSON()` (a `ViewError` names the path and the fix); `frame(seq)` with `strip`, `panel`, `provenance`, `deleted`, `restored`;
  `sse(write, { topic, raw })` writes a view's stream as the read-only events protocol or the plain form; no DOM touched, so Node runs
  them. Budget 156,000 (measured plus about 5%). USING has a drishti-views section; CONTRACTS the live stream.
- **drishti-events**: a stream born after its subscription was answered (the server named no streams yet) is now resynced too when
  the server restarts: the resync notice reaches every subscription whose pattern hears the stream.

## 3.0.0

Released 2026-11-21. drishti-events, the ninth library, complete (steps E1 to E12): events in the page, across tabs and with a server, one
connection shared by every tab, an offline queue that survives a reload, the mock server and its faults, metrics, "why didn't I get it?",
the status badge and the inspector. Its wire protocol is in docs/CONTRACTS.md. Breaking since 2.4.0: every removal and its replacement is in the 3.0.0-rc.1 and 3.0.0 entries below.

- **drishti-events** (eventing step E12, documentation and guards): the wire protocol, version 1, is "The events contract" in
  docs/CONTRACTS.md (with `epoch: null` in `after` and `replay`, retained values outside the numbering, and raw mode's resume); how it keeps
  its promises (reliability, security, observability, browsers, accessibility) is in docs/DESIGN.md; docs/USING.md's drishti-events section
  is current (`namespace` is required with `share`, the inspector's drawer and keys, the queue and the badge); the design document is
  folded into them and removed. The release tree carries a `.d.ts` for each part a page imports (`drishti-events-mock.d.ts`,
  `drishti-events-inspector.d.ts`). Byte budgets settled at the measured size plus about 5%. Two guards: what drishti-events replaced is
  gone everywhere and its timing and stream parsing have one home; drishti-events names no host (routes, settings keys, header names,
  error codes, vocabulary).
- **drishti-events** (eventing step E11, the gallery and the browser tests): the gallery's Eventing pages on the mock server (Connection,
  Ticker, Chat, Across tabs, Offline, Unreliable network, Why, Inspector), each with the status badge and "Open the inspector"; the
  library's fixture harness (`drishti_harness.html`: the shared hub, the queue across a reload, the inspector, the ticker) and its browser
  tests over a real local HTTP server (three tabs on one stream in the SharedWorker and in the leader tab, the leader's hand-over, five
  queued edits sent once in order after a reload, the inspector's names and keys, the badge, 10,000 messages a second into a grid). The
  shared hub in raw mode resumes from the server's event id the tabs last heard when a new leader takes over (it started the feed again).
- **drishti-events** (eventing step E10, the inspector): `events.inspect(el?)` opens the inspector (its own file and sheet, loaded when
  opened, with drishti-grid): Messages (time, direction, scope, topic, kind, seq, latency, what happened; a filter by pattern or words;
  pause), Subscriptions, Connection (figures and the state timeline), Queue, Why (`explain` drawn); keys `/`, Space, Enter, Escape;
  `inspectorCommand(events)` for the command palette. **drishti-core**: `loadPart(library, part)`; the manifest names each library's parts.
- **drishti-events** (eventing step E9, observability): `metrics()` in groups (`connection`, `in` with rates over 1 s and 10 s, bytes,
  counts by pattern, delivery latency and listener time; `out` with acknowledgement time and requests; `drops` by reason; `stores`),
  fixed log-scale histograms (`Histogram`, `Rate`); `$events.metrics` once a second while someone listens, and `onMetrics`; the recorder
  (the last 5,000 headers, `recorder: { max, payloads }`, `false` to turn it off); `events.explain({ topic, key, id, since })` answers
  "why didn't I get it?" in steps, the first that failed marked (drawn with `renderExplain`); `statusBadge(el, events)` ("Live",
  "Reconnecting in 4 s" with Reconnect now, "Offline: 3 changes waiting", "Missed 12 updates" with Refresh), announcing at most once in
  five seconds; the library's sheet `drishti_events.css`.
- **drishti-events** (eventing step E8, the mock server): `MockServer` speaks the protocol through an in-memory transport (`connect(server)`
  or `connect('mock:')`): numbered streams, retained values, a replay log, acknowledged and deduplicated publishes, `reply(pattern, fn)`,
  `every(ms, fn)`, and faults on purpose (`drop`, `partition(ms)`, `lose(n)`, `duplicate(n)`, `delay(ms)`, `reorder(n)`, `refuse(what)`,
  `restart()` with a new epoch, `slow(n)` with a gap). The mock and `MockTabs` are their own file, `drishti_events-mock.js`
  (`Drishti.elements.events_mock`), not in the bundle. The conformance vectors (`tests/events/protocol-v1.json`) and their runner
  (`node tools/events/conformance.mjs --url <address>` or `--mock`). The client: a retained value bypasses the numbering; streams a server
  no longer names after `recovered: false` start again with a resync; `after` carries the positions of streams the pattern names.

## 3.0.0-rc.1

The first release candidate of 3.0.0: drishti-events steps E1 to E7 (the kernel, the connection, order and gaps, flow, the offline queue, the tabs and the shared hub). Breaking: see drishti-core and drishti-data below.

- **drishti-events** (eventing step E7, tabs): the `tabs` scope over a `BroadcastChannel` named by the `namespace` (frames checked before
  use; `$` topics never leave), request and reply across tabs (the first tab that answers; a cancel reaches it), `signOut()` told to every
  tab. The shared hub: `connect(url, { share: true, namespace })` gives all the tabs one server connection, held by a `SharedWorker`
  (`drishti_events-worker.js`, option `worker`) or else the leader tab (a Web Lock; the next tab takes over and resumes by sequence), else
  each tab connects for itself; one server subscription per pattern, retained values for a late tab, publishes and requests relayed,
  `auth` asked of a tab; `$events.state` says `shared` and `mode`. `MockTabs` joins several `Events` in one page as tabs (channel, locks,
  worker). The build writes a library's **parts** (files beside its bundle, from the manifest's `parts`); the release tree ships them.
- **drishti-events** (step E4): the Sequencer is wired into the connection (order, repeats, gaps with a `replay` frame, `after` on a `sub`, resume,
  `$events.gap`, a `resync` notice with the subscription `recovering`); `Sequencer` and `SEQUENCE_LIMITS` are exported.
- **drishti-data**: `FeedMonitor` and `feedBadge` are removed (the sequencer's `stats` replace the monitor; the badge returns as `statusBadge` in step 9).
- **drishti-core** (eventing step E1): `EventBus` listens to patterns over dotted topics (`*` one segment, a last `>` the rest; exact
  listeners are told first, then patterns, then a lone `*`); new topic helpers `isTopic`, `isPattern`, `topicMatches`, `segment`,
  `unsegment`, `selectionTopic`, `filterTopic`. Linked selection is the topic `ui.selection.<channel>` and the filter model the topic
  `ui.filter.<channel>`: `SELECTION_EVENT` and `FILTER_CHANNEL` are removed (no aliases); chart, graph, tree, selection chip, grid
  (`followFilters`) and filter bar (`channel` is now a channel name, default `default`) moved in the same change.
- **drishti-events** (new, the ninth library; eventing step E2, the kernel): `createEvents(options)` and `connect()` (no server yet: the
  page and its tabs), `Events` with routes (the most specific pattern wins; `share(pattern, { to })` adds a scope), the page scope as
  drishti-core's shared bus itself, `on`, `subscribe` (a `Subscription`: state, `ready`, `stats`, `latest(key)`, a feed through
  `subscribe(fn)`, `byKind(handlers)` for a live-set channel, an async iterator), `once`, `off`, `publish` (a `Receipt`), `request` and
  `reply` (timeouts, `AbortSignal`, `no.responder`), `stream`, typed `topic(name, { kind, validate })`, `define(kind, validate)` and
  `shape({...})`, `events.page` / `events.tabs` / `events.server` pinned to a scope, the library's own events as `$events.*` topics
  (`$events.error`, `$events.drop`, `$events.subscription`), `EventError`, `TimeoutError` and `AbortError`, one clock for every timer
  (`systemClock()`, `testClock({ seed })`). Budget 110,000 bytes; no domain words (the generic libraries' guard).
- **drishti-events** (eventing step E3, the connection): `connect(url, options)` opens a connection to any server that speaks the events
  protocol, version 1 (`events.v1`: hello, welcome, sub, subd, msg, pub, ok, req, res, cancel, err, gap, auth, ping, pong, bye), over a
  WebSocket, Server-Sent Events by `EventSource` (subscriptions and the resume position in the address), or Server-Sent Events read with
  `fetch` (the token in `Authorization`, hello and subscriptions in the body, `Last-Event-ID`); clients' frames over SSE go to
  `<events>/send`. `protocol: 'raw'` reads a server's own JSON (`topicOf`, `seqOf`, `idOf`, `keyOf`, `kindOf`). The state machine
  (`idle`, `connecting`, `open`, `reconnecting`, `offline`, `refused`, `closed`, each change on `$events.state`), back-off with full jitter
  on the clock (a server's advice a floor), the heartbeat watchdog and WebSocket pings (round trip and clock offset), refusals that stop
  (close 4400 and 4403, HTTP 400, 403, 404, version, `bye` without reconnect), `auth` before every connect, once more after a refusal and
  a minute before a token runs out (an `auth` frame, or a new stream resumed before the old one closes), `wsAuth` (`hello`,
  `subprotocol`, `cookie`), the address guard (no secret in a query), subscriptions sent on open and after every reconnect, publishes
  held in order while down and sent again until acknowledged, requests with `cancel`, hostile frames dropped and counted. `parseSse`
  (now with `retry:`) and `readSse(response)`; `Backoff` and `Heartbeat` on the clock. `connect()` with no address uses the endpoint
  `configure({ endpoints: { events } })` names.
- **drishti-data** (breaking, 3.0.0): `LiveClient`, `LIVE_STATES`, `live()`, `parseSse`, `Backoff`, `Heartbeat`, `TransactionSink`, `FeedMonitor`, `feedBadge` and the file `drishti_backpressure.js` removed: connections
  are drishti-events' (`connect(url, { protocol: 'raw' })` reads the same feeds; `subscription.toGrid(grid, { getRowId, onStats })` replaces `pipeToGrid` and
  `TransactionSink`, the subscription's `stats`, `metrics()` and `events.explain(...)` replace `FeedMonitor`, `statusBadge(el, events)` replaces `feedBadge`, its
  `conflate`, `buffer`, `deliver` and `batch` options replace the backpressure file; a subscription is a feed for `liveSource` and `grid.connectLive`). Its budget is lowered to 42,000 bytes. The guard that only one library opens a WebSocket or an
  `EventSource` now names drishti-events (and `BroadcastChannel`, `SharedWorker`). The gallery's live page is drishti-events'
  "Connection" page; the inputs harness feeds its live grid through a drishti-events connection.
- **drishti-events** (eventing step E5, flow): every subscription has a pipeline between arrival and its listeners: `conflate` (`true`:
  the message's key; `{ key, merge }`: a field of the message or of its data, or a function), a bounded `buffer` (`max`, `overflow`:
  `conflate`, `drop-oldest`, `drop-newest`, `error`), and `deliver` (`'now'`, `'frame'`, `{ everyMs }`) with `batch`; a hidden page
  delivers once a second and keeps conflating; every drop is counted with its reason. `Conflater` (the latest value by key) and
  `GridSink`; `subscription.toGrid(grid, { getRowId, onStats })` feeds a grid with at most one batch in flight (folding the grid's way).
  The page's life: `pagehide` and `freeze` close the connection cleanly (back-forward cache), `pageshow` and `resume` open and resume
  it, `idleCloseMs` gives it back while hidden. Publishing pauses while a socket holds more than 1 MB unsent. `conflate: { server: true }`
  asks a server whose welcome offers `conflate` to conflate before the wire. The bundle's budget is 150,000 bytes for now (step 12
  settles it).
- **drishti-data** (breaking): `TransactionSink` and `pipeToGrid` removed: `subscription.toGrid(grid)` (drishti-events) is the one way.
- **drishti-events** (eventing step E6, the offline queue): every publish to a server waits in `Outbox` until acknowledged (sent again
  after a reconnect, in order); bounded (`outbox: { max, maxBytes, maxAgeMs }`, defaults 1,000 messages, 1 MB, 24 hours; past a bound
  the publish is refused in words, or `overflow: 'drop-oldest'`), aged (a publish's `ttlMs`, dropped as `expired` even while nothing
  else happens); `queue: false` fails at once when not connected; an abort takes back a publish not yet sent. Persistence by choice
  (`queue: 'persist'`, `outbox: { persist: true }`): IndexedDB (`indexedDbStore`, named by the `namespace`), or `memoryStore()`;
  without IndexedDB the queue is memory and `metrics().outbox.persisted` says `false`. What a reload left is sent first, by one tab at
  a time (a Web Lock). `events.flush()`, `events.clearOutbox()` and `events.signOut()` (the queue and the disk emptied, stream positions
  and the session forgotten).
- **drishti-grid**: the grid's style sheet restored in full (a change to it had kept only its last block, so the grid, its pivot wells and
  its side panel were drawn without their look); a guard test now fails when a library's class names lose their rules.
- **drishti-core**: the loader adds a library's style sheets even when its bundle is on the page already (drishti-core by its script
  tag: the resize and chips sheets), and knows a sheet the page links by a relative address as the same sheet.
- **drishti-chart**: the map shapes are not asked for from a page opened from the file system (the browser refuses it); the map says so.
- **Gallery**: the States entry draws again (its compact switch); the documentation's Playground page works from the file system too.
- **Brand**: a light logo for dark backgrounds (`brand/drishti_elements-logo-light.svg`), used by the README in dark mode.

## 2.4.0

The first version of Drishti Elements as its own project: the libraries, the gallery, the build and the tests in one repository, one release
tree built from a tag (`python3 tools/elements/cli.py dist`).

- **drishti-core 2.4.0**: formats and the themes' tokens, the API client with its error contract, events, accessibility helpers, resize, keymap, dialogs, drawers and toasts, the state kit, the command palette and the dock, the filter model every library shares, the loader. New: `configure({ endpoints })` and `endpoint(name)` name the addresses of the host's server (live, changes, pivotPage, capabilities); `register(name, options)` adds a library that lives outside the manifest to the loader; `ApiClient` takes `asOfHeader`. The loader needs no built-in folder: it uses the folder the core bundle was loaded from, or `configure({ base })`.
- **drishti-inputs 2.4.0**: date and range pickers with holiday calendars, the multi-select, the combobox, forms from a schema with four eyes, the filter bar, the code editor over CodeMirror.
- **drishti-grid 2.4.0**: the grid and its pivot in three layouts and three densities, cell editing, the live-set mode, export, the AG Grid-style adapter. New: the live-set client and the pivot link read their addresses from the configured endpoints (`base`, `changesUrl` and `pivotPage`); without one the feature says so in words.
- **drishti-chart 2.4.0**: one engine-neutral spec over ECharts, the general kinds, the maps from the world to every country's first-level regions, Explain on any mark, export, linked selection and live updates. New: the maps folder is required when the core bundle gives no folder.
- **drishti-data 2.4.0**: one data-source contract (memory, REST pages, server-side rows, Arrow, live), the live client over SSE and WebSocket, the Arrow client. New: `capabilitiesUrl` defaults to the configured endpoint `capabilities`; with none the client uses Arrow or JSON over HTTP only.
- **drishti-tree 2.4.0**: hierarchies as an indented tree grid, an org chart, a sunburst and an icicle, with measures, search, an edit mode that proposes moves, and the outline of an authoring screen.
- **drishti-graph 2.4.0**: networks on a canvas with force, layered, radial, circular and grouped layouts, paths, groups, selection and an adjacency table.
- **drishti-designer 2.4.0**: the designer kit: the layout canvas, palette, inspector, outline, YAML pane, undo and redo, and the designer shell.

Also in 2.4.0:

- **drishti-chart**: heatmap tracks, category cells and the overview strip; a scatter's segments, top labels and surface; the
  rectangle brush; frames with a slider and Play; box plots from given figures; the kinds `segmented`, `matrix`, `lollipop` and `trace3d`
  (on the vendored ECharts GL, loaded the first time, drawn flat or as its table without WebGL). Each has a gallery page and Node tests.
- **drishti-core**: `Tour`, a page walked in steps (marks for what each step says and shows, back, at and next controls).
- **drishti-grid**: Escape closes Explain whatever came before it (a pending focus follow never reopens a closed Explain).
- **drishti-inputs**: the query builder's choices on drishti-inputs' Select; the selection chip's history as buttons.
- **Build**: a host's own libraries (`build.py --root --manifest`) require this project's bundles under Node by their path from the
  library's folder, and a host's manifest may leave the version out (this project's is used).
- **Vendor**: ECharts GL 2.1.0 (BSD-3-Clause, one local change without eval, `vendor/echarts-gl/PATCHED.md`).
- **drishti-grid**: the grid's style sheet restored in full (a change to it had kept only its last block, so the grid, its pivot wells and
  its side panel were drawn without their look); a guard test now fails when a library's class names lose their rules.
- **drishti-core**: the loader adds a library's style sheets even when its bundle is on the page already (drishti-core by its script
  tag: the resize and chips sheets), and knows a sheet the page links by a relative address as the same sheet.
- **drishti-chart**: the map shapes are not asked for from a page opened from the file system (the browser refuses it); the map says so.
- **Gallery**: the States entry draws again (its compact switch); the documentation's Playground page works from the file system too.
- **Brand**: a light logo for dark backgrounds (`brand/drishti_elements-logo-light.svg`), used by the README in dark mode.

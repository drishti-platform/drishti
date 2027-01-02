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

## 5.3.0 (unreleased)

- **New library drishti-inputs-runs** (preview): `<drishti-progress>` draws the runs of a long job from the rows a server sends (the newest
  as a bar or as named steps, earlier runs as a list); `drishti:done`, `drishti:failed` and `drishti:cancelled` are raised once per run, never
  for a run already ended when first seen; Cancel only raises `drishti:cancel`. `<drishti-bulk-bar>` counts the changes made in a table or grid
  and its selected rows, raises `drishti:save` once and keeps every change until the host calls `saved()`, `failed()` or `setProblems()`;
  actions on the selection (`drishti:action`) are off while it is empty or above `max`. `<drishti-upload-list>` is a large drop area and one
  card per file with its state in words, its own progress and the server's checks; it sends no byte (`drishti:send`, then `setProgress`,
  `setReply`, `setRefused`), refuses a wrong ending, size or count before anything is sent, and says `drishti:ready`.
- **New lazy library drishti-views-drag** (preview, `views.part` `drag`): the drag layer of a painted view. A table, grid or ladder with
  `reorder: true`, a tree with `reparent: true`, a board with an `on.move` list and panels with `drag` / `drop` raise the view events `move`,
  `reorder`, `drop` and `move-to` (M, Shift+F10, the menu key, a right click or a long press); the item waits dimmed at its target until the
  host calls `answerMove(panel, key)`, and a refusal (`{refused: words}`) goes back with the words and Dismiss. An action that sends a
  selection (`each:` with `max`) is off, with the reason in words, while the selection is empty or above `max`.
- **Row keys in the page** (drishti-views-core, drishti-views-kinds, drishti-views-makers): a panel that names its row key, or offers a drag,
  reorder, reparent, move or drop, draws each row with `data-dv-key`; `rowKeyField` and `keysInPage` say which. A grid that names its row key
  selects by it. Older views draw as before.
- **A rows field for forms** (drishti-inputs-forms, the lazy part `rows`): line items as a live form over one list of records, with min and
  max, add, remove and move, and the server's problems at their cells. A form reaches it as the field type `rows` once the part is loaded.
- **The tree reparents by drag** (drishti-tree-core): with `reparent`, a node dragged under another raises `drishti:move` (or `drishti:move-to`
  from the keyboard) and waits for `answerMove`; a selection raises `drishti:selection-changed {ids, path}`.
- **Hindi for every new label** (drishti-locale-hi).
- **The kernel's table of libraries** writes a library's own style sheets relative to its folder; the table the code reads is unchanged.
- **A closable tab's × is no longer a button inside the tab** (drishti-inputs-core): Delete on the tab closes it and is said as the tab's
  description; the × stays for the pointer. Focus goes to the tab that opens instead.
- **Sunburst and icicle slices are tree items** (drishti-tree-core), with their level and selection, so assistive technology can tell what is
  selected; before they were pictures the keyboard stopped on.
- **Containment suite for generated code.** One harness and one case per file check that code in the sandbox cannot reach outside it. A
  browser in which no blocking case ran is reported as not run, never as a pass, and the runner then exits with code 3.

## 5.1.0 (2027-01-01)

Typed option schemas for every stable element, so a Sutra can place custom elements and be checked before it runs; high contrast as a
kernel theme; the server additions of drishti-math with their vectors.

### Breaking

- **The `contrast` theme reads at 7:1 under tints and on fills too.** Red and orange text are lighter, tints fainter, labels on bright fills black, and the FRTB-SA view, form messages and edges follow the theme.

- **Passing a `name` to `selectElement` makes one form field** (drishti-inputs-core): the `<drishti-select>` itself, with no hidden input, in
  attributes, options or both. The value follows every change, `component.setValue` and `setOptions` included, and `form.reset()` restores it.
- **A fixed-size list of floats reads as numbers, not words** (drishti-data-core): each cell is a Float32Array or Float64Array view of
  its row's numbers (a null row null, a null number inside a row NaN) in `fromArrow` frames, `ColumnTable`, `streamTable` and both paths of
  `arrowSource`. It was a `"[…]"` word per row; a list column is no longer filtered, sorted or quick-searched as text by the query
  kernels (a request on it goes to the row source). A list of half floats (Float16) keeps the general reader's cell.
- **`DesignerShell` takes a `label`** (drishti-designer): an option and a `shell.label` property that name the shell for a screen reader; a `div`
  or custom element given a name becomes a `group`. A page that passes none is unchanged.
- **Attribute names starting with "on" are refused** (drishti-inputs-forms): `pathAttr`, `submitHook`, a field's `hook` (a name) or
  `optionHook` that starts with "on" in any case (`onclick`, `once`, `ON`) throws a TypeError naming it, checked before the form draws;
  it was turned into an inert `data-on…` attribute. `upgradeForms` reports such a form on the console, leaves it undrawn and draws the
  page's other forms.
  Every other name is taken as 5.0.0 took it: capitals, an underscore, a dot or a colon (`live-field-TRADE_ID`, a column name) give
  the lower-case `data-*` name the browser makes of it.
- **`simpleReturns` and `logReturns` are `relativeChanges` and `logChanges`** (drishti-math, preview): the same results for any positive
  series; the argument is `values` and the error reads "a change needs positive finite values".
- **A one-theme sheet carries only its own theme's blocks** (`themes/drishti-theme-<id>.css`, a pack's `--theme`): the contrast theme's
  focus ring rode in every other theme's sheet and now sits in the contrast sheet alone, on `:root` as its tokens are. A page that took
  the yellow ring from another theme's sheet no longer gets it.
- **Loading `drishti-views-board` or `drishti-views-threads` defines its element** (`<drishti-board>`, `<drishti-threads>`): loading the
  library is enough, as for every other element; it was left to the page to call `install`, so a copied example drew an empty box. A page
  that calls `install` needs no change.

### Fixed

- **Reference headings and tables show types as written.** `Array<KitElement>` no longer appears as `Array&lt;KitElement&gt;`, and the links to those headings carry the matching anchors.

### Option schemas and kind manifests (format 1)

- A button's `action`, `data` and `attrs` (also on each button of a group) and a form field's `hook` are code-only: a page's script sets them, never
  a Sutra, so a Sutra writes no `data-*` attribute that a page's handlers might act on through them.
- The addresses of `elements-view` (`src`, `mapsBase`, `live.url`) and `elements-shell` (`routes`) are code-only: a page's script gives them.

- **One option schema per library** (`elements/<library>/drishti_options.schema.json`, JSON Schema draft 2020-12, schema subset 1 frozen)
  and **one kind manifest** (`elements/drishti_kinds.json`: `manifestVersion`, `elementsVersion`, `schemaSubset`, the SHA-256 of each
  schema file, then a manifest per element: options with their class and level 1.4 type, events with closed, typed details, `bind`,
  `data` with its shape, `slots`, `use`, `alt`, `altRequired`). Generated by `tools/elements/option_schemas/option_schemas.py` from the
  JSDoc at the source; a finish file holds only what JSDoc cannot say (a constraint, a class, a mark), under a ceiling that only falls.
  The shared cases (`option_schema_cases.json`) and the reference check (`check_props.mjs`) ship with the schemas, and the distribution
  signs all three.
- **All 37 stable elements have a schema**; every option is typed or decided (`value`, `expression`, `data`, `code-only`; marks `x-code`,
  `x-host`, `x-loose`). Offered kinds follow the offer rule; containers whose job Core already does are not offered and name the Core
  construct (`use`): tabs, split, accordion, wizard, tree, board, and the hosts el.view (a fragment or a page), el.shell (the
  application's shell) and el.inert (`when` / `requires`). el.file-drop is held until a Core upload action types its reply.
- **Shapes as JSDoc typedefs at the source**: ChartSpec, ChartAxis and ChartSeries beside `checkSpec`; the grid's DataRule, pagination and
  clipboard; a column's `cellClass` takes plain class names only.
- **A form field's `options` are typed by its widget**: one of the input elements' option types (combobox, tree, multiselect, date, time,
  datetime, daterange, code, columnmap) or the form's own (formula, textarea); a widget a page defines itself (`defineWidget`) takes no
  options from a Sutra. A combobox's `source` is typed (strings, numbers or choices).
- **Inputs give their value**: `@bind` on el.number, el.slider, el.switch and el.button (`pressed`), each with a typed `change`; el.date-range
  and el.filter-bar bind the whole detail (`@bind value drishti:change .`).
- **Dates fit a date state**: el.date's value and the ends of el.date-range are `IsoDate` (yyyy-mm-dd, with its pattern).
- **Grid editing is a page's script** until the grid sends a typed edit event: `editing` and a column's `editable` and `editor` are code-only.
- **The shell's event details are closed** (find, keys and sign-out carry an empty record; `ready.shell` is the live Shell).
- **Where text could become markup is listed** (`sinks` in `rules.json`, for the containment gate): no element writes HTML from an option;
  basic markup is drawn as DOM nodes (el.inert's text, el.threads' bodies); el.button's `attrs` and `data` name attributes of the page.
- **Attributes from options pass the kernel's one check** (`attrAllowed`): el.button's `attrs` (now code-only) and `data`, and a form
  field's `hook`, never set an on* handler, a style, a src or a name outside the allow-list; such a name is left out.
- **The grid's cell context is typed** (additive): the `context` of `drishti:drill-through` and `drishti:explain-shown` is
  `GridCellContext`: `coords` (field to member, text), `path` (texts), `measure`, `members`, `rowId`, `kind`, `data` and `view`, none
  required, any other key still a JSON value. A typo under those keys no longer checks.
- **A Sutra names no attribute through el.form**: `pathAttr` and `submitHook` are code-only, and a field's `hook`, `optionHook`, `itemHook`
  and `addHook` are code (`x-code`); each name passes `attrAllowed` (`dataAttrOf`: a `data-*` name, else `data-path` or nothing). The
  attribute guard also sees a quoted prefix (`'data-' + x`), a template and a computed key of an `attrs` or `data` map.
- **No address a Sutra writes**: a chart's `data.source` (the address the chart reads) is the host's (`x-host`, typed `ChartData`); the
  address guard follows unions and the members of a data entry's spec, and knows `source` and `path`.
- **No open nested object in an event detail or in an offered kind's options**: the live objects, tree columns (`TreeColumn`; `format` is a
  named format or a page's function), the live connect (`LiveConnect`: `auth` and `headers` are code), upload answers, the shell's route and
  effects are typed at source; a guard holds it. The view's `controls` values are typed.

### Theme

- **High contrast (`contrast`) is a kernel theme**: black grounds, white text and lines, one yellow accent, no gradients or shadows, thick
  focus rings; text reads at 7:1 or more on every ground and tint, lines and chart series at 3:1 or more. The gallery, its example frames
  and the showcases use it (`?theme=contrast`, the High contrast button) instead of an override of their own. A contrast check covers every
  theme (text at 4.5:1 or more).
- `dataAttrOf` (drishti-inputs-forms) is exported: the one check that turns a hook name into a data-* attribute or nothing (a name
  starting with "on" is refused: see Breaking).
- The kernel's generated theme table is written compact, one theme a line (about 5,000 bytes less): the contrast theme and the manifest
  rows of the libraries 5.1.0 adds fit under the kernel's budget of 102,100 bytes, unchanged. No behaviour change.

### Data (Arrow stays columnar)

- **`streamTable` / `TableStream` keep Arrow's columns**: a dictionary column is read as codes into one dictionary per column (each word decoded
  once per batch, never once per row; day dates and plain text likewise coded once per distinct value); float columns stay views on the
  batches' buffers; a table's number and word columns read each cell from their batch and are joined into one array only when a kernel (sort,
  filter, group) asks for it. The values, kinds, nulls, NaN and word order are the ones the general reader makes (a test compares them cell by
  cell). Measured (BM-0 shapes, Node, one core): 100,000 × 9 130 -> 60 ms; 1,000,000 × 12 258 -> 74 ms, peak memory 2.3 -> 1.3 × the stream.
- **A fixed-size list of floats is a list vector** (kind `list`): one typed array, a row a view of its numbers (a null row reads null, a
  null number inside a row NaN), the same cell in a frame, a stream, `ColumnTable.fromFrame` and `arrowSource` (see Breaking). P&L
  20,000 × 509: 2.0 s and 558 MB peak, now 14 ms and 94 MB.
- `concatVectors` joins lists of one size; it is defined in `drishti_vectors.js` (the same export of the library).
- Smaller code elsewhere in drishti-data-core, behaviour unchanged (shared helpers for page addresses, JSON bodies, capabilities, row views,
  query refusals, the worker's page-thread tables), so both bundle budgets hold unchanged.

### Sandbox (preview)

- **`drishti-sandbox`, a library of the train** (preview, layer 1, requires the kernel): `DrishtiSandbox` (`available`, `mount`) mounts a
  generated panel's sandboxed frame and checks its messages; `DrishtiNodes` (`strict`, `host`) is the one node builder the page's painter
  shares with the frame renderer. Its bundle `drishti_sandbox.js` and the page sheet ship like every library; the frame runtime, frame
  sheet and worker prelude (`frame/`), the contract files (`contract/`) and `drishti_sandbox_manifest.json` ship beside it as assets, so the
  release carries both `DrishtiSandbox` and `DrishtiNodes`. The bundler takes `import './x.js';` (a classic script run for its effect).
- One vocabulary pin in three repositories: `contract/drishti_render-vocabulary-1.json` is the byte copy of Rachana's
  `spec/1/l3-contract/render-vocabulary-1.json` (SHA-256 `7bb7da52…`).
- The host policy (`HOST`) and the vocabulary are frozen all the way down and both policies are compiled at load; the invoker
  attributes `command`, `commandfor` and `interestfor` are barred under every policy; a test holds the host policy's key sets exactly.
- **The node builder and the frame runtime are two files**: `frame/drishti_sandbox_nodes.js` (the helpers, `compile`,
  `createNodeBuilder`) and `frame/drishti_sandbox_frame.js` (the runtime). The page bundle carries only the builder (bundle 80,202 ->
  55,992 bytes, minified 52,378 -> 38,485; budgets 84,000 -> 57,000 and min 50,000 -> 39,500); the frame document loads both, the
  builder first, and its policy names both hashes; the runtime refuses to load without the builder. Still one node builder. The
  runtime starts only in a frame document (framed, with its configuration and its vocabulary). A pack now ships the frame's own sheet beside the frame (it folded every
  library sheet, the frame's too); a test holds frame/ and contract/ in the release and in a pack.
- The Playground's frame carries its own `<meta>` policy (all of the served header but `frame-ancestors`): a host that forgets the
  header, or `file://`, still gets the wall.
- The library's own Node tests (`elements/*/test`) run in every gate, in `tools/run_tests.py` and in the Maven build.
- The gallery's Playground stays a documentation tool: its frame is always `sandbox="allow-scripts"` (also from the file system), no product
  page mounts it, and SECURITY.md gives the policy a host must send with the frame.

### Maths (preview)

- **The server additions** (simple and log returns, cumulative sum and returns, drawdown, resampling, histogram, Simpson and adaptive
  integration) carry examples that run as written, and their exact vectors have a file of their own (`math-vectors/additions.json`):
  the server's acceptance vectors until its own functions compute them.

## 5.0.0 (2026-12-30)

A major release because a library is removed and twenty-two grid names change; the earlier names keep working until 6.0.0.

One release carries the legal and contract work, the proof, the kits, the components and the launch; each has its own heading below.

### Legal and contract

- **More BI product names on the guard's list** (`config/names-not-used.txt`).
- **`migrate.py --scan` no longer reports a row model's `applyTransaction`.** The row-model contract keeps that name (only the grid's own
  methods were renamed); a call on the grid's row model, on a name set from `.rowModel`, or a row model's own method is not an `old-option`.
- **Data quality on a linked page.** An answer's `marks.quality` gives two pills ahead of the others, Held and "N checks failed", with a popover
  of the holds, the counts and the links to the issues and the data-quality page; `qualityDots` of drishti-grid-headings marks the columns concerned.
  Words through the words hook; a gallery example (A linked page: Data quality).
- **Twenty-two grid options, methods and events have clearer names; the earlier ones work and warn until 6.0.**
  `agg`, `canGroup`, `canPivot`, `canAggregate`, `showWhen`, `fixedPlace`, `fixedPin`, `cellRules`, `rowRules`, `getTreePath`, `hasChildren`,
  `getTreeKey`, `openLevels`, `alignWith`, `sidePanel`, `statusItems`, `filterRow`, `grandTotalAt`, `applyChanges`, `queueChanges`,
  `rowsChanged` and `columnVisibilityChanged`. An earlier spelling still works, says so once per page in the browser console (the kernel's new
  `deprecated()` channel), and loses to the new name where both are written. `cellRules` and `rowRules` are lists of `{when, class}`; a map in
  the earlier form is converted. A saved grid state written by 4.x reads the same and is saved with the new names. The DOM events are sent
  under both names until 6.0.0. The one table (`RENAMED` in drishti-grid-model) also drives `tools/elements/migrate.py --scan` (finding
  `old-option`, counted by `--strict`), the `@deprecated` members of the `.d.ts` files, the "Earlier spellings" tables of `docs/USING.md`
  and the new `docs/POLICY.md`, and a guard that keeps the earlier names out of the rest of the tree. The datasource request sends a group figure as
  `valueCols: [{colId, agg}]`, with the earlier key beside it until 6.0.0; Elements' own datasource readers read `agg`.

- **The grid's compatibility adapter and its migration guide are removed.** Applications use the grid's own options.
  The library, its harness page, its gallery tab and code tab, its tests and its reference page are gone; `docs/USING.md` describes the grid's own
  options only. A page that still loads the adapter's bundle gets a missing file: remove that script tag (nothing else on the page used it).

- **The grid benchmark reports the grid's own figures only.** `tools/bench/grid_bench.py` and the benchmark page measure Elements alone;
  `docs/BENCHMARK.md` keeps the method, the machine and every run of Elements, with no comparison column.

- **The release tree carries its third-party notices.** `THIRD-PARTY-NOTICES.txt` at the root of the release tree lists every vendored library
  with its version and licence, followed by the licence, notice and change texts. It is generated from `vendor/VENDOR.md`, and the
  distribution stops when a vendored folder has no entry there. The two changed engine files (ECharts, ECharts GL) say at their top that
  they were changed and where the changes are described.

- **A written upgrade promise, and a stability tier on every library.** `docs/POLICY.md` says what may change in which release (at most one major
  a year, two minor releases of deprecation before a removal, 12 months of fixes on the previous major), how a name is deprecated and what is
  supported; `SECURITY.md` says how to report a problem and how vendored engines get security updates. Each library's manifest says `stable`,
  `preview` or `internal`, shown in the reference, in `LIBRARIES.md` and in `drishti-elements.json`. Tested on Chromium; Firefox and Safari are
  tested from 5.1.

- **Minified bundles with source maps.** The release tree holds `drishti_<name>.min.js` and its map beside every bundle, about a third smaller;
  `pack --min` packs them, and `configure({ minified: true })` makes the loader fetch them. Each has a byte budget. The minifier (terser) is
  vendored under `tools/vendor/terser`, so the bytes do not depend on the machine.

- **Install from a file as a package.** The release zip holds `drishti-elements-<version>.tgz`: `npm install ./drishti-elements-<version>.tgz`
  gives `@drishti/elements` with an export per library. Nothing is published to a registry.

- **The TypeScript declarations compile under `strict`.** A type that cannot be written as a declaration now stops the release, where it was
  silently `any` before. Corrected: optional parameters before required ones, self-referring and duplicate declarations, generic message and
  topic types, and `GridViewOptions`, which now includes every option of `GridOptions` (`columns`, `rows`, `getRowId`).

- **Descriptions name the thing, not another company's product.** Comments and descriptions that compared a part with another product
  (the trading-terminal theme, the field list, the "(Blank)" member, the panes beside the grid) now describe what the part does. A
  guard test fails on any product name listed in `config/names-not-used.txt`; released changelog sections keep their words, and the
  gallery's changelog tab leaves out a released entry that holds such a name.

- **Every library imports without a browser.** Each entry module and part imports under Node with no window and no document, so a
  server-side render, a bundler or a test runner may import Elements; a test keeps it so. `docs/USING.md` says what still needs the page.
- **The web-component contract.** `docs/WEB_COMPONENTS.md` states, for each of the 39 custom elements, the attributes it watches and reads, its properties, methods and events, its shadow root, slots, `::part` names and form association. It is generated from the code (`tools/elements/custom_elements.py`), and the release tree and the packs carry the same list as `custom-elements.json` (a Custom Elements Manifest, schema 2.1.0).

### Proof

- **Fixes found on Firefox.** A code editor waits for its style sheet, so a line number is no longer measured as wide as the page; the
  bookmarks star is at least 24 px; the shell's top row wraps in a narrow column, so the menus no longer cover the business date.
- **Every library says its fixed labels in the page's language.** Buttons, headings, hints, announcements and accessible names go through the
  words hook (`tx` in the kernel); with no language set they read as before. The new lazy library `drishti-locale-hi` is a complete Hindi
  sample for the libraries and the grid's word table. The Hindi words are machine-prepared, not reviewed by a native
  speaker. The grid's fixed labels are all in its word table; sentences it composes from values (counts, sort and filter announcements,
  some error messages) are still English.
- **Stylesheets write logical sides.** Margins, padding, borders, corner radii, insets and text alignment follow the page's direction, so
  inputs, forms, dialogs, drawers and menus mirror under `dir="rtl"`. Resize handles, drag surfaces and the designer's graph canvas stay
  where the pointer expects them.
- **"More contrast" is honoured.** With the system setting on, muted and faint text takes the ink colour, lines darken and focus rings thicken
  in every theme.
- **The browser tests can run on Firefox and WebKit** (`tools/run_tests.py --engines firefox,webkit`), and new tests check keyboard and
  screen-reader semantics, right to left, more contrast and (with axe-core, vendored for tests only) every gallery page.
- **An accessibility conformance report**, `docs/ACCESSIBILITY.md`, says what is tested and what is not.
- **A benchmark re-run script** for a quiet machine: `tools/bench/quiet_rerun.py`.
- **Budgets raised where the word table grew.** With every fixed label and composed sentence in the word table, four budgets rise:
  drishti-grid-words readable 17,000 -> 22,000 and minified 10,000 -> 16,500 (the table itself, about 20,650 and 15,360 bytes);
  drishti-locale-hi minified 100,000 -> 104,000 and readable 115,000 -> 118,000 (the Hindi for those entries); drishti-linked minified
  45,000 -> 47,500; drishti-grid-headings minified 11,000 -> 11,500. With the column heading hook and the header components beside the word
  table, drishti-grid-view readable 258,500 -> 260,500 and drishti-kits minified 20,000 -> 22,500. Every other budget is unchanged.

### Components

- **One browser statement.** Which browsers Elements is written for and tested on is said once, in POLICY.md (Browsers), with no release
  promised; the README, the design and the accessibility page link to it. The web components page says which input elements are form-associated.
- **The grid's sentences read in the reader's language.** Counts, sort and filter announcements and error sentences the grid builds from values
  are entries of its word table with places (`tg(text, vars)`, `view.say(text, vars)`), and drishti-locale-hi has their Hindi (machine-prepared,
  not reviewed by a native speaker). A label such as "Filter {name}" is one entry, so a language orders the words its own way.
- **A number input with a stepper.** `<drishti-number>` (`NumberInput`): Up and Down move a step, Page Up and Page Down a big step, Home and
  End go to the bounds; a figure typed as 1.5m, 300k or (2,000) is read, kept within its bounds and on its step, and shown grouped with its
  prefix or suffix. A screen reader hears it as a spin button with its value.
- **A slider for one value or a range.** `<drishti-slider>` (`Slider`): keys, a press or a drag on the track, ticks with their words; the two
  thumbs of a range never cross, and a right-to-left page mirrors it.
- **A text input with a mask.** `<drishti-masked>` (`MaskedInput`) keeps a fixed shape such as an account code or a phone number: the marks
  are put in as a person types or pastes, the caret stays in place, and an incomplete value is named in words.
- **A tags input.** `<drishti-tags>` (`TagsInput`): Enter or a comma adds a tag, a paste of several adds each, duplicates and tags past the
  most allowed are refused in words, suggestions open as a list, and every tag can be reached and removed by keyboard.
- **An accordion.** `<drishti-accordion>` (`Accordion`): sections under headings of the page's level, several open or one at a time, panels
  made the first time they open.
- **A wizard.** `<drishti-wizard>` (`Wizard`): steps in order, each checked before Next (the check may answer later), done steps gone back to,
  the focus on each new step's heading, Finish only when every required step is done.
- **Every value input works inside a plain HTML form.** The number input, slider, masked input and tags input, and the select,
  multi-select, combobox, switch, tree picker, date, date range, time and date-and-time pickers are submitted under their name, reset,
  checked for validity (required, or the input's own refusal in words) and turned off by a disabled fieldset, like the form's own
  fields. A list is one entry per item, a range is `from/to`, a switch that is on is `on`.
- The six are the new library `drishti-inputs-more`, stable from this first release as decided for 5.0.0: its browser, accessibility (axe),
  right-to-left and phone tests are in the stable tier's gate (`docs/POLICY.md`), which fails when one is missing; a stable library now
  requires no preview library. With gallery examples, Hindi words for their labels (machine-prepared) and keyboard tests.
- **The what-if controls use the shared slider and number input.** `WhatIf` (drishti-inputs-filters) draws drishti-inputs-more's `Slider` for
  the slider and the range, and its `NumberInput` for the stepper, in place of controls of its own; its options, methods and events are as
  they were, and `focus()` is new. What a person sees and can do differs: a range's two thumbs are on one track and never cross; the slider
  takes a press or a drag on the track and mirrors on a right-to-left page; the stepper has a field to type a figure in (1.5m, 300k) between
  minus and plus, and its value stays written above with `format`; the slider writes its value with `format` beside its label. A value is fitted
  by `fitNumber` (no binary drift: 0.1 + 0.2 is 0.3), the starting value too; when `max` is not on the step counted from `min`, the largest
  value is the last step under it (as a native range input does), and a range set with its ends the wrong way round is put in order.
  drishti-inputs-filters now requires drishti-inputs-more: the loader and the packs bring it; a page that lists the bundles by hand loads
  `drishti_inputs_more.js` (and its sheet) before `drishti_inputs_filters.js`, as the harness pages now do.

### Kits

- **The kits guide says how a kit input works in a form.** The value inputs of drishti-inputs-core are form-associated, so a named kit input
  inside a `<form>` is submitted with it; the browsers are stated once, in POLICY.md.
- **Framework kits for every custom element (drishti-kits, stable).** React and Vue 3 get a typed component per element (`reactKit(React)`,
  `vueKit(Vue)`: `DrishtiGrid`, `DrishtiSelect`, `ElementsView` ...), Angular a typed directive and Svelte 5 a typed component per element (see
  below), Svelte 4 an action (`use:elementAction`), and plain pages the one binding the kits share (`bindElement`). Attributes are in the markup (server rendering keeps them),
  properties are set only when they change and only after the element is defined, `on<Name>` handlers listen to `drishti:<name>`, and a
  `className` never wipes the classes an element gives itself. Property values carry their library's own types (`GridViewOptions` ...). The list
  of elements is generated from the code with `docs/WEB_COMPONENTS.md`. No framework is shipped: React, Vue, Angular and Svelte are optional
  peers of the package, which has typed entries `@drishti/elements/kits/react`, `/kits/vue`, `/kits/angular` and `/kits/svelte`; the React and
  Vue kits load only on a page that uses them. The library is stable from its first release, as decided for 5.0.0: its browser, accessibility
  (axe), right-to-left and phone tests are part of the stable tier's gate (`docs/POLICY.md`).
- **Typed Angular directives for every custom element.** `@drishti/elements/kits/angular` gives a standalone directive per element whose
  selector is its tag (`DrishtiGrid`, `DrishtiSelect` ..., or `DRISHTI_ELEMENTS` for all): attributes and properties are inputs with the
  libraries' own types, so strict templates check every binding; the element's events are outputs named `drishti` and the event's name
  (`(drishtiChange)`, `(drishtiReady)`), and other events go through the `handlers` input. No `CUSTOM_ELEMENTS_SCHEMA` is needed for an Elements
  tag. Listeners run outside Angular's zone, which is entered only for an output someone listens to. The entry is in Angular's
  partial-declaration form, linked by the application's own Angular (16 and later). The directive to copy into an application is gone from
  the starter: the typed directives replace it.
- **Typed Svelte 5 components for every custom element.** `@drishti/elements/kits/svelte` gives a component per element (`DrishtiGrid` ...): props
  are the element's attributes and properties with the libraries' own types, `on<Name>` callback props and `class`; `bind:element` gives the
  element. Each draws its tag with its attributes (server rendering keeps them) and binds through the same action a Svelte 4 page uses. The
  components are `.svelte` files compiled by the application's own Svelte (the entry has the `svelte` export condition).
- **Grid cells and editors from a React or Vue component.** `reactCellRenderer`, `reactCellEditor`, `vueCellRenderer` and `vueCellEditor` give
  the grid's own `cellRenderer` and `editors` a component; a cell's component is taken down when the cell leaves the page.
- **Grid headings drawn by a React, Vue, Angular or Svelte component.** A column's new `headerRenderer` draws its heading's words, inside the
  heading, which keeps its sort mark, menu button and resize edge and its accessible name. `reactHeaderRenderer`, `vueHeaderRenderer`,
  `angularHeaderRenderer` and `svelteHeaderRenderer` make it from a component, which gets `{ label, column, sort }` and is taken down when its
  heading leaves the page ([docs/KITS.md](docs/KITS.md#grid-headings-from-a-component)).
- **The host's own items in the grid's menus, from any framework.** The column and cell menu items take a `visible` callback beside `disabled`, and
  `useHostMenu` (React), `vueHostMenu`, `angularHostMenu` (callbacks in Angular's zone) and `hostMenu` (Svelte and plain pages) give the grid's
  `menuItems` from a component's newest state: label, icon, key, action, disabled and visible callbacks and submenus, all typed
  ([docs/KITS.md](docs/KITS.md#the-hosts-menu-items)).
- **Starters** for React, Vue, Angular, Svelte and a plain page in `docs/kits/`, each with its framework's typed kit; the guide is `docs/KITS.md`.
- **The grid's first framework bindings are earlier spellings of the kits.** `reactGrid`, `vueGrid`, `angularGrid` and `bindGrid` bind through
  the kits' one binding, warn once each and are removed in 6.0.0.

### Maths

- **Maths in the browser, with the server's names and definitions (drishti-math, preview).** A new library for pages that must compute in
  the browser: compensated sums, moments, the nine quantile rules, ranks, covariance and correlation (and their matrices), weighted moments,
  least squares with standard errors and p values, histograms; the error function, the gamma and beta functions and the normal, Student t,
  chi-square, lognormal and exponential distributions; EWMA and the EWMA variance, rolling windows, differences, interpolating curves (linear,
  log-linear, natural, not-a-knot and monotone cubic), returns, drawdown and resampling. Everything works on Float64Array, has no dependency and
  gives the same answer every run. Each function has the name, arguments and definition of the server's Drishti Math (no defaults: the rule,
  the divisor and the bias are always named), and shared test vectors generated from Drishti Math check every export to a stated tolerance.
- **Figures computed in the browser are previews.** Official figures (stored, exported, reported, used for a limit) come from the server.
  `markPreview` puts the word Preview beside a browser figure, with a longer description for screen readers.
- **Large arrays off the page's thread.** `MathRunner` runs a function by name in a module worker that needs only `worker-src 'self'`, and on the
  page's thread with the same function when a page has no worker or its policy forbids one.
- **Linear algebra and numerics in the browser.** Dot and matrix products, Cholesky, LU, solve, QR least squares and symmetric eigenvalues;
  Brent's root and minimum, Nelder-Mead, Simpson and adaptive integration, with the server maths' names and test vectors.
- **Risk previews (drishti-math-finance, preview).** Historical VaR and expected shortfall under the server's rank rules, the parametric forms
  and the year fraction, checked against the server's risk maths; every figure is labelled a preview.

### Launch

- **A docs site with every document and a search.** `tools/docs/render_site.py` turns every document of the repository (the guides, tutorials,
  reference pages, policy, security page and CHANGELOG) into pages with a contents bar and a search that runs in the page. Every asset is the
  site's own: no CDN, no web font, a strict Content-Security-Policy, and the build refuses a page that would load anything from another address.
- **A software bill of materials in every release.** `drishti-elements.cdx.json` (CycloneDX 1.5) sits beside `THIRD-PARTY-NOTICES.txt` in the
  release tree and in a pack: every library with its bundle's hashes and every vendored library with its version, licence and package address. It
  is generated from `vendor/VENDOR.md` by the same reader as the notices, and a test keeps the two in step.
- **A task guide for building a data screen.** `docs/TASKS.md` shows, task by task, how to show rows, sort, group and total, pin and size columns,
  edit cells, filter, export, take live updates, follow a theme and work from the keyboard with Elements.
- **Commercial and evaluation licences are available on request.** `LICENSE` stays the licence text of the repository.
- **The docs site keeps earlier versions, with a version picker.** Each version has its folder (`/5.0/`, `/4.2/`) and `/latest/` is the newest;
  `versions.json` lists them and every page has a picker. The releases kept are the tags in `earlier_versions` of `config/site.json`; each is read
  from its tag and drawn the same way, and every page of an earlier version links to the latest.
- **Each page of the docs site names its canonical address, and the site has a sitemap.** Both are under the site's GitHub Pages address, one
  value in `config/site.json`, so a search engine lists the latest copy of each page.
- **Sign your own builds.** `python3 tools/elements/cli.py sign --zip <zip>` writes a detached SSH signature and the public key beside a zip
  you build, and `cli.py verify` (or `ssh-keygen -Y verify`) checks it with no network. Official release zips are verified with `SHA256SUMS.txt`
  ([docs/topics/installing.md](docs/topics/installing.md#checking-a-download-and-signing-your-own-builds)).

### Docs and gallery

- **The rules editor's card button shows its title again.** The button that opens a rule's card now carries "Rule 1" and the rule's kind, for the
  eye and for a screen reader (drishti-designer-rules).
- **Examples for every library.** The gallery has a demo for the chart, graph, tree, view, events and designer libraries that had none, and two
  whole screens: a risk dashboard and a what-if that resizes three books (its figures are marked Preview).
- **New guides.** Languages and right-to-left, performance, server data, security policy, server-side drawing and maths in the browser; notes on
  when to use each element and how it works with a keyboard and a screen reader.
- **New guides and gallery showcases for the grid, the inputs and the foundation.** Getting started, theming, accessibility and testing guides;
  notes on when to use each component; examples for every library of these families; an editable trade blotter and a pivot analysis to copy from. The using guide is now Installing and using, and the task guide is the Cookbook.
  Events of the grid and input elements carry typed details in the framework kits.
- **Every gallery example shows its code in React, Vue, Angular and Svelte as well as plain JavaScript.** An example is written once, as a
  descriptor (the element, its attributes, properties and handlers, or a class and its create), drawn by one mounter through the kits' binding
  and printed in the five forms from that same descriptor, so the code shown is the code that runs. Each form has Copy, Open in playground
  and Edit the code (docs/EXAMPLES.md).
- **The events and approval examples keep what they showed before they became descriptors.** The ticker has its status badge, an Open
  the inspector button and its sent count; the offline example switches the network off and on, makes five edits and says how many wait;
  the approval request again carries a review block and a field to check that is not in the request.
- **The render census reads a live grid the same on every run.** A cell's change flash (`dg-flash-up` / `dg-flash-down`) is left out
  of the record with its colour, and the numbers of the Connection example's live grid, which its mock feed moves, are masked (the census finds
  the grid by its toolbar's label; the printed example carries nothing for the census). The Connection and Trade blotter pages are compared again; the masks are ten.
- **The render census reads a page at rest**: an animation that ends (a fade, a value's highlight) is played to its end before the page
  is read. The view, pivot, live chart, blotter and datasets pages were recorded again.
- **The render census reads every page on the day it was recorded** (`CENSUS_DAY` in `tools/elements/census.py`; the page's clock
  runs on from that moment), so a page that shows today's date (as-of, the app shell, datasets dated from today) draws the same on any later day.
- **An example's editable page loads the libraries its code reaches.** A page whose create calls another library (`E.inputs_core.button`)
  drew nothing in the sandbox; it now inlines that library as the printed code loads it (the Across tabs, Accessibility helpers, API
  client, Live rows, Dialogs, drawers and toasts, and Tour pages draw again).
- **A landing page for the gallery.** A card per demo with its picture, grouped by family, filtered by family, library and what is new in this
  release, with one search; showcases (whole applications made of the gallery's examples, each panel with its source) open full width.
- **The gallery in high contrast, right to left and at phone width.** Buttons in the gallery's bar; the example frames and showcases take
  `?theme=contrast` and `?dir=rtl`.
- **An example alone in a frame** (`gallery/drishti_example-frame.html#<example id>`), for documentation pages: it draws one example with its own
  libraries and reports when it is ready.
- **A page for every component.** Each of the 39 custom elements has its own page (`docs/components/<tag>.md`): a live example with its code,
  when to use it, every attribute, property, option, event and method with its type, default and words, the theme tokens it reads, accessibility,
  and its component in the React, Vue, Angular and Svelte kits. Each library that is used through functions and classes has a feature page
  (`docs/features/<library>.md`). All are generated from the code by `python3 tools/docs/elements_api.py`, so they never drift from it.
- **Live examples in the docs, with the code in five forms.** A docs page shows an example running in place, with its code as plain JavaScript,
  React, Vue, Angular and Svelte on tabs, a Copy button and links to the playground and the gallery; the framework you pick is kept in the address
  (`?fw=react`) for every example of the page.
- **Search from every page.** A search box in each page's header (press `/`) finds pages, components, attributes, properties, options, events,
  methods, theme tokens and examples by name and lists them as you type; Enter opens every match. The index loads only when the box is first used.
- **A reference of the theme tokens.** `docs/TOKENS.md` lists every token with its value in each theme and the libraries that read it.
- **Typed event details in the kits.** Where a library describes an event's `detail`, the React, Svelte and Angular kits type the handler with it
  (`onChange` of `<drishti-select>` gets the select's change); other handlers keep `unknown`.
- **Documentation coverage is checked.** `python3 tools/docs/elements_coverage.py --check` lists every element field without words or a type,
  every element or event no example shows and every library without a demo, against a baseline that only shrinks.
- **The playground names the failing line in Firefox again.** Firefox names a script the sandbox writes `<frame> line N > injectedScript`,
  not `about:srcdoc`, so an error in the code was reported as a library's without its line; and the reporter's pattern for a stack line
  lost its backslashes in the page it writes, so it never matched. Both fixed in `gallery/drishti_gallery-page.js`.

## 4.2.1 (2026-12-29)

- **Smaller bundles.** A bundle names each export and each imported module once, and the report charts' notes are no longer carried in the
  running code: `drishti-chart-report` is back under its size budget with every chart and the thin-bar click it had.

- **drishti-linked-live: a slow answer is never cancelled by the next live tick.** When the server needed longer than the live interval to answer, the page asked again and cancelled the question before, so nothing was ever drawn. A question in flight now runs to its end, its answer is drawn, and then the figures are asked once more with the newest state. The redraw cap is unchanged.

- **drishti-chart-report: a masked name is drawn as the mask, not as a dash.** A chart's category that the reader may not see now reads "Restricted (<reason>)", the same as tables and exports do. A name that is simply empty keeps its dash.

- **drishti-chart-report: a bar thinner than a pixel can be clicked.** A click within 5 pixels of such a bar, at its height, opens the bar's menu as a click on it does. Nothing drawn changes. The hit test is public as `nearBar(engine, option, x, y, slop)`, for a host that draws its own bar charts.

## 4.2.0 (2026-12-17)

- **drishti-chart-panels, drishti-chart-report: one chart path (A9a).** A console panel kind is drawn by the report part's `reportOption`, from the visual its adapter writes (`panelVisualOf(kind, data)` in the new `drishti_chart-panels-visual.js`, with `panelReportEnv(tokens)`), and by nothing else: `PanelCharts` takes the host hook `report` (`() => Promise<report part>`, as it takes `graph` and `geo`) and maps a click on a mark back to its panel mark (`ev`, `set`, `link`; a views painter fires a mark's effects by `el.__markAt`). The old option builder of a kind is deleted with the commit that moves it. The report part's formats gain what the panels need: `format.total` (a donut's figure in its hole) and `format.texts` (the server's own words of each slice in the tooltip). Moved: donut, treemap, scatter, histogram, waterfall (labelFit moved to the report part), line, area; the map, candlestick, graph and surface stay with PanelCharts. The painter hands PanelCharts the `report` hook. Moved: donut, treemap, scatter (the formats gain `format.texts`: the server's own words of a slice, a cell or a point's two figures). `chart-one-path.test.mjs` keeps the list of kinds still drawn twice (shrink-only); `chart-panels-via-report.test.mjs` compares each moved kind's figures and click points with what the old builders drew (`panel-kinds-before.json`).

- **drishti-kernel: the live redraw rule, in one place (`Drishti.pace(draw, {minMs})`).** A visual that follows a live stream draws at most once per `minMs` (default 250 ms, 4 a second) and always its newest value: the leading answer draws at once, older pending answers are dropped, the last one always draws, and a hidden tab draws nothing until it is shown again, then the newest once. A host gives each visual its own pace; no painter keeps its own throttle.

- **drishti-chart-map, drishti-chart-map-zoom: a map says what it cannot place.** The shaded places a map cannot place are named in the map's note (*Not on the map*), and a map zoomed to a country with no shaded region says that the location field holds countries.
- **drishti-views-core: the live redraw rule for a painted view's patches (`paint` option `liveMinMs`).** Frames pushed to a view (`handle.patch`, a live view's frames, the GenUI `Streamer` ops they carry) paint in the next animation frame, as before, up to 60 times a second. With `liveMinMs` (ms; the console passes the page's 250) the handle paints through `Drishti.pace`: at most one paint per `liveMinMs`, the newest values, a hidden tab paints once on return. Unset: nothing changes. The bundle holds its budget (comments on code lines were shortened; no code changed).
- **drishti-views-core: repeated `panel-replace` of one panel conflate.** Several `panel-replace` patches of one panel in one flush draw it once, with the newest; a `panel-replace` that brings `datasets` is never dropped (a later one may not repeat the rows).
- **drishti-linked-brush: a histogram drawn as bands is brushed by its bins' positions.** The one chart path draws a histogram's bins on a category axis; the brush reads a bin's centre from its position when the axis is a category axis (a value axis still reads the bin's middle value), so a drag still lands on the bins it covers.
- **drishti-inputs-core: the NavList keywords change is recorded for the identity proof.** `tests/baseline_v3_6_0/changes.d/i12-navlist-keywords.txt` lists `drishti_nav-list.js` (changed since 3.6.0 by the additive `keywords` of an item), the one record a package keeps of the 3.6.0 modules it changes.
- **drishti-chart-panels: one finite-number test.** The visual adapter (`drishti_chart-panels-visual.js`) imports the kernel's `isFiniteNumber` instead of a copy of its body (the duplicate guard: one home per body); bundle 32,757 -> 32,750 bytes.
- **drishti-views-core, drishti-kernel: views-core names `drishti-chart-report` in its `uses`; the kernel's run-time manifest no longer carries `uses`.** The painter hands the panels the report part's loader (the one chart path), so views-core truly loads it and declares it. `uses` is a build-time fact (the index and each library's manifest keep it, read by the guard, the pack and the docs) and no code reads it at run time, so the generated `drishti_manifest.js` drops it: kernel 102,095 -> 101,540 bytes.
- **drishti-chart-panels: a line or area panel's point is clicked by its place again.** On the one chart path the line adapter listed only the points that carry a server `ev`, so a views painter could not find the clicked point's place and a line point without an `ev` wrote no state (the browser test of a chart point's click). Every point is now a mark by its place, as for the other kinds; the `ev` stays only where the server gave one. Bundle 32,750 -> 32,820 bytes (budget 33,500).

## 4.1.1 (2026-12-17)

- **SIMM removed from the examples and comments (owner decision 2026-12-17).** The Shell test model and chrome fixture no longer list the SIMM and SIMM Playground menu entries, and the comments of the token sheet and the grid Excel writer no longer name SIMM; the regenerated catalogue and gallery shell model follow. No library behaviour changes.

No behaviour change: the version, the regenerated bundles and docs, and the texts above. Vendoring copies of 4.1.0 stay valid; Drishti, Rūpaka, GenUI sample and Rachana re-vendor with their next release.

## 4.1.0 (2026-12-15)

- **drishti-chart-map-zoom (new lazy part), drishti-chart-map, drishti-chart-panels, drishti-views-core: a map picks a place and shades a zoomed country's regions (A3b follow-up).** A click on a shaded place gives the painter's `point` event `{ panel, field: interact.by[0], value: <place code>, label: <place name> }` only when the panel's `interact` has `by` (then it still drills when `drill`); a drilled map shades the `shade.items` whose ISO 3166-2 code is a region of the country (the world draws country codes only; the painter adds nothing up). A map without region items or without `interact.by` behaves as before. The drill crumb moved out of drishti-chart-map into the new lazy part `drishti-chart-map-zoom` (point `chart.map` `zoom`, loaded by the first map that says `drill` or has an `interact`; 5,000 budget), so drishti-chart-map is smaller than before (8,442 of 8,780) and no budget rose. `PanelCharts` takes the optional `interactOf(el)` (drishti-views-core hands the panel's `interact`); `drawMap` takes an optional `pick`. Tests: `geohelper.test.mjs`.

- **drishti-views-kinds: a table is read by the keyboard.** Down on the table's region goes to the first row that can be picked (a `pick`, an event, a drill or a mark, or a row of a table that selects many); Up and Down move between those rows, Home and End go to the first and last, Enter or Space picks the focused row, Space ticks the row of a multi-select table. No public name changes.
- **drishti-views-core: a re-asked view is drawn in place.** `handle.update(viewModel)` (and a live `view` message) of the shape already painted (the same panels of the same kinds in the same order, the same title, controls, layout and datasets) draws the strip, the provenance and each panel into the frames that exist: a chart is updated, not rebuilt, and a table, a control and the focus stay where they were. Any other ViewModel is built from nothing as before.
- **drishti-views-core: the feed chip.** A `grid`, `chart` or `live` panel over a dataset whose `feed` (contract 1.6 `FeedState`) is `waiting`, `stale` or `off` shows one chip in its head (**Feed waiting**, **Feed stale**, **Feed off**, the reason as its title) in the one chip style; a live feed shows none. `feedChipOf(ctx, panel)` is the pure decision; Node test `views-feed-chip.test.mjs`, browser test `test_views_feed_chip_browser.py`, `docs/VIEWS.md`, bundle and API docs regenerated.
- **The gallery's API catalogue is regenerated** (`gallery/drishti_catalogue.js`, `tools/docs/elements_api.py`) after the OptionChart resize change; the API-reference test is current again.
- **drishti-chart-report: a chart fits its drawing again when its box changes size.** `OptionChart` made its engine instance once; where the box measured 0 high at that moment (a shadow root whose style sheet had not arrived, a panel drawn while hidden) the line chart stayed 0 high and empty for ever. An instance without a fixed size now watches its box (a `ResizeObserver`, taken off at `dispose`) and fits again.
- **drishti-chart-panels: the surface's 3D button works on a host that marks surfaces with its own attribute.** `PanelCharts.surfaceButton` looked for `.surface[<attr>]` (the attribute that marks a chart still to draw, `data-chart` in the console) and found nothing where the host marks a surface with `data-surface`: the Heatmap | 3D buttons did nothing. It now finds the surface by the host's `selector`.
- **`tools/gates.yaml` (the gate list of this repository).** The generators with their `--check` lines, the tier-0 commit checks, the guards, and the merge and batch commands the gates and the drill chain run, in one file read by `quick.py` of the index repository (`python3 quick.py commit`, `merge`, `batch`, `doctor`, `list`). No suite is new; the file only names them.
**Painter keys (i11a A3b; Rachana language 1.8 and ViewModel contract 1.8).**

- **A figure with its own format (K8).** The chart report part writes each value axis' ticks in the format of that axis' first figure and a mark's label in its series' own (`Measure.fmt`; the combo's second axis its own); a figure with no format keeps the compact ticks and labels.
- **`Map.drill` (K9).** `drawMap` zooms to a clicked shaded country (its regions) and draws a crumb back to the world (`dv-map-crumb`); the zoom is the reader's state. A map that does not take `on:` keeps its link on a click when `drill` is off; with it the places list still opens a link.
- **`DataChart.outliers` and `DataChart.count` (K10).** A chart panel of type `box` names the server's outlier list and member count by field (`wells.count`, `wells.outliers` of the visual); a report answer's columns 6 and 7 read as before.
- **`DataChart.bucketMs` (K11).** A live chart panel asks the table with `bucket: { x, ms }` and says the width in a chip (`liveBucket`); nothing is added up in the browser.
- **The looks of a chart (contract 1.8, Rachana SPEC 2.16.7; A4b).** `DataChart.labelDensity`, `labelPosition`, `labelStyle`, `valueAxis`, `categoryAxis`, `legend`, `tones` and `multiples` reach the report part's format; `tones` are tone words read through the theme (`seriesColour` takes the host's `env` as a fourth argument), a funnel takes `labelStyle` and tones, a heatmap and a calendar take the hue of a figure's tone and a legend that is hidden or moved, a pie and small multiples place the legend. The ViewModel schema pin is contract 1.8 (drishti-rachana 1aca1675). The budget of drishti-chart-report rises 80,000 to 81,500 (owner-approved 2026-12-15); no other budget moves.
- The pinned ViewModel schema is the 1.8 one.

**Budgets back under their size, by moving code, not by raising a number (no behaviour change).** The pivot kind (the matrix the server lays out) moved out of drishti-views-makers into the lazy part drishti-views-tabletools: `lazyKind` asks the `tabletools` part for it, so a page loads it only when it has a pivot, and it loads under the same CSP and from the same vendored tree as before (a part is a library). drishti-views-makers 94,774 -> 81,829 bytes, its budget 95,600 -> 84,000; drishti-views-tabletools 10,227 -> 23,218 bytes, its budget 11,000 -> 24,000 (it now requires drishti-values). The makers part no longer exports `pivot`; the tabletools part does. The events worker part `drishti_events-worker.js` is 3,122 bytes of generated wrapper around 1,148 of source, with nothing left to move out: its budget is 3,200 with the reason beside it in its manifest; a new static test (`tests/test_elements_worker_paths.py`) checks that the files its `importScripts` prologue names exist beside it and are the library's requirements in order.

- **The map panel is a lazy part of its own (chart-panels split, i11).** `drawMap` and the crumb of a drilled map moved out of drishti-chart-panels into the new lazy part **drishti-chart-map** (point `chart.map`; budget 8,780, built 8,696), which `PanelCharts` loads when the first map panel is drawn. drishti-chart-panels 41,488 -> 35,366 bytes, its budget 40,000 -> 35,700: a page with no map panel no longer carries the map code. `drawMap` is exported by drishti-chart-map instead of drishti-chart-panels (same signature; it already returned a promise); `PanelCharts` draws a map as before. A page that loads the libraries by script tags (not by the kernel's loader) adds `drishti_chart_map.js` after `drishti_chart_panels.js` when it draws maps.
- **The plain Excel writer is a lazy part of its own (grid-model split, i11).** `drishti_export.js` (the one-sheet stored writer `toXlsx`, the zip writer `crc32` and `zipStore`, and `excelFormat`) moved out of drishti-grid-model into the new lazy part **drishti-grid-xlsx** (point `grid.xlsx`; budget 14,500, built 14,364), which drishti-grid-export now builds on. drishti-grid-model 222,019 -> 210,279 bytes, its budget 222,000 -> 211,000: a page that never exports to Excel no longer carries the writer. Behaviour change: `GridModelBase.exportXlsx`, the AG-style `getDataAsExcel` and `exportDataAsExcel` return a promise (the part loads on first use); `crc32`, `zipStore`, `excelFormat` and `toXlsx` are exported by drishti-grid-xlsx, no longer by drishti-grid-model; `XLSX_TYPE` stays in the model. A browser test checks that the part loads under the page's CSP from the vendored tree on the first plain export.

## 4.0.1 (2026-12-12)

**Part of Drishti i10b (2026-12-12).** Elements 4.0.1 is the one pack every product of the release pins; 4.0.0 was never tagged and no pack of it was released.

**Fix: the grid's column names under column groups.** The designer graph (new in 3.9.0) defined its classes with the grid's own prefix, `dg-`, and its style sheet set `.dg-head {display: flex}` for the graph's node heads. On a page that loads both, the grid's two heading rows (the group row and the column-name row, both `.dg-head`) were laid side by side: the column names stood to the right of the groups and the grid was narrower than its host. The graph's classes are `dgn-` now (`dgn-node`, `dgn-edge`, `dgn-head` and the rest); the `data-dg-node` and `data-dg-edge` attributes are unchanged. A page, a theme or a test that styled or selected the graph by its old `dg-` classes follows the rename; no consumer in the platform did. The gallery test asserts that the column names sit under their groups.

**Guard: one class name, one part.** `tests/test_elements_css_unique.py` fails when a class name is defined in the style sheets of two libraries, unless `tests/css_shared_classes.json` lists it with exactly those libraries (a ratchet: a new shared class, a library joining one, or an entry that is no longer shared all fail). The first run found 95 classes in that list, each one family split across the fine libraries (the owner and the library that extends it, a forced-colors twin) or CodeMirror's own; none of them across two families, so the graph was the only accidental collision. A second test keeps the graph off the grid's prefix.

**Test support.** The report bridge of the views tests reads the map helper from `drishti-maps` (`E.maps`), the global of the part that was `chart_geo` before the 3.7 split; the shipped libraries already did.

**Which releases carry the fault.** 3.9.0 (the version that added the graph) was never tagged or released, and 4.0.0 was never tagged. The released packs (3.8.1 in i10a, 3.8.0 in i9f and the older ones) have no designer graph, so none of them has the fault; only development builds from 3.9.0 until this release do (the i10/develop packs of the framework, Rachana, Rūpaka and the GenUI sample, replaced by this one).

## 4.0.0 (2026-12-12)

**Part of Drishti i10b (2026-12-12).** Elements 4.0.0 is the one pack every product of the release pins (no `-dev` label). The versions that go together are the index repository's `COMPATIBILITY.md`, row `i10b`.

**Upgrade from 3.8.1.** The nine old library names (`drishti-core`, `drishti-grid`, the rest) are gone: a page names the fine libraries that replaced them (`docs/LIBRARIES.md`, `tools/elements/migrate.py`). A fix after this release is 4.0.1 with a full consumer re-pin.

**Events worker part imported from another worker.** `drishti_events-worker.js` resolved its `importScripts` paths against the importing worker's entry script, so it broke when another worker imported it from a different folder; it now resolves them from its own address (read from the stack), or from `self.DRISHTI_ELEMENTS_BASE` (the folder of `drishti-events-link`) when the importer sets it. `serveSharedWorker` keeps an `onconnect` the importer already set and runs it beside the hub's. Test `tests/elements/events-worker-import.test.mjs`.

**Canvas parity row 5: the rules editor (new lazy part drishti-designer-rules).** The Format pane draws a format schema's `x-control: rules` and `x-control: conditional` with an editor in place of JSON text: a card per rule (a rule on a measure with a text and a background colour, a colour scale of two or three colours, icons with their numbers, a colour per value), Add a rule with the kind to add, move up and down (also Alt+Arrow), remove, a preview, the words of what is wrong under the rule, and the short form as rows. A card shows its header, summary line and preview and opens (`aria-expanded`) only while it is edited or just added; the short form is drawn only for a Sutra that already has short-form rules (`formatSections` takes `env.format`) and has no Add button; the preview's chip text on a fill reads by contrast (`contrastInk`); the kind picker and Add a rule share one row; `env.stateKey` names the panel so a host that draws the pane again after a change keeps the open card. The value in and out is the list the key already holds. `formatSections(family, type, env)` takes the measures and fields to offer; the designer loads the part by name (`need('designer.control', 'rules')`) the first time such a field is drawn.

**Linked brush: a histogram takes a drag.** A histogram panel with `interact: {brush: x, by: [field]}` is dragged over its bins: the band spans the bins between the two ends and the context is the range of the field the bins cover (from the first bin's start to the last bin's end), the same `range` context a line gives; a click picks one bin, arrows and Shift+arrows move and extend as on a line. `specOf` gives a histogram's items their `lo`, `hi` and `mid`; the overlay places a bin by its middle on the value axis. Node case and a browser case (a drag over the bins, then a click) in Simple and Simple dark.

**Linked brush: the frame answers `plot()`.** `PanelFrame.plot()` returns the one element every chart drawer marks `data-dv-plot` (the chart kinds of drishti-views-kinds set it); the brush of drishti-linked lays its overlay over that element instead of reading the class `.dv-chart` of one drawer, so a drag over a drawn chart brushes whichever drawer made it. Browser case: a drag over a line and a rectangle over a scatter with the drawer's class taken off, in Simple and Simple dark.

**Grid parity E43: the grid documentation wave.** The grid guide gains the table "Which lazy part a feature loads"; the grid tutorial gains steps 10 to 15 (a pivot ordered by a column, charts beside the grid, a row's detail, a calculated column and a cell formula, print and PDF, words and right to left), each with the options and a command-line path with real output and a screenshot marker; USING says how the lazy parts are packed and when a grid reads right to left; DESIGN records the lazy-part rule, arithmetic without valuation, one table for every export, and words and direction.

**Grid parity E37: words and direction in the grid (new lazy part drishti-grid-words).** The grid's menus, function keys and messages are said through the words hook keyed by their English text; a word table, a pseudo-language and sample French and Arabic locales; option `dir` (ltr, rtl, auto) mirrors the columns, pins, scroll, resize handle, alignment and side panels.

- **E36, keyboard and ARIA pass over the grid's additions.** The side bar's tabs are one stop in the tab order with arrow, Home and End keys between them and `aria-controls` to their panel (named, with an id); a spanning cell carries `aria-rowspan` and the cells it covers `aria-hidden`; a browser audit checks names, roles and references of the side bar, group well and status panels.

**Grid parity E44: print layout and PDF export (in the lazy part drishti-grid-export).** `model.exportPdf`, `printGrid` and `printLayout`; Export menu items PDF and Print; option `printSetup` (paper, orientation, margins, fit to the width or a scale or split into column bands, repeated heading row, gridlines, zebra, title, header and footer with page, pages, title and date, RTL). One pagination serves the PDF writer (PDF 1.4, standard fonts) and the print document (@page, repeated thead, rows that do not split).


- **E40, aligned grids and framework bindings (drishti-grid-tools).** `alignedGrids` / `alignGrids(views)` keep columns (width, place, pin, shown) and the horizontal scroll of grids in step; `reactGrid(React)`, `vueGrid(Vue, events)` and `angularGrid(el, zoneRun)` bind `<drishti-grid>` with no framework imported; a node test audits that every emitted grid event is listed.
- **E42, the AG Grid-style adapter refreshed.** `suppressMovable`, `lockPosition`, `lockPinned`, `tooltipField`, a column `rowSpan` (a function of `{data, node}`), a column `rowDrag` and the grid option `rowDragManaged` are mapped to the grid's own `movable`, locks, tooltips, `rowSpan` and `rowDrag` (AG_MAPPING rows 'mapped'; they are no longer reported as unsupported).

**Grid parity E39: calculated columns and cell formulas (new lazy part drishti-grid-formula).** A column's `formula` makes it a calculated column; the option `cellFormulas` makes a supplied text that begins with `=` a formula of its row (shown as its figure, edited as its text). Spreadsheet-style arithmetic over supplied values (own parser and evaluator, no `eval`, no pricing): the row's other columns, another row by id (`NOTIONAL@T7`), `SUMC`/`AVGC`/`MINC`/`MAXC`/`COUNTC` over the rows that pass the filters, 30 functions; errors are values (`#DIV/0!`, `#NAME?`, `#VALUE!`, `#CYCLE!`, `#REF!`, `#ERR!`). The pointer hub's drag now swallows only the click that ends it (the next press takes the swallower off), so a quick click after a drag is not lost.


- **Budgets down (lazy-split pass).** drishti-grid-model 223,000 -> 222,000 (bundle 220,389), drishti-views-makers 96,000 -> 95,600 (93,737) and drishti-kernel 104,000 -> 102,100 (100,121). Their optional parts are synchronous API (exportXlsx, the pivot, the wells) that a lazy part would turn asynchronous, so they stay; only the limits tighten.
- **Docs: the tree and events guides** carry the run compare (`drishti-tree-compare`) and the AG-UI turn (`drishti-events-agui`) as sections of their own (notes in `tools/docs/notes/`); the 4.0.0 move off the old names is *Moving to the fine libraries* in USING.md.

**Row spanning (grid parity E34; drishti-grid-tools).** A column's `rowSpan` (a number, a function or `{when, span}`) makes a cell take the rows after it in its column; a span cut by the scroll goes on from the first row in view.

**Lazy split (drishti-grid-tools).** Find in the grid, the batch editing bar, the set filter panel and the advanced filter builder moved out of drishti-grid-view into the lazy part drishti-grid-tools, loaded the first time each is used (`grid.tool(name, fn)`); no behaviour change. drishti-grid-view 274,876 -> 253,279 bytes, its budget 276,000 -> 258,500. The export of drishti-grid-view no longer has attachFind, attachBatch, batchWords, openSetFilter, keptBy, setFilterOf and openAdvancedFilter: they are in drishti-grid-tools.

**Grid parity E28: master-detail rows II (new lazy part drishti-grid-detail).** A detail panel's content is `render`, `load` (a promise: Loading, then the content, or an alert and the view event `detailFailed`) or `grid` (a nested grid of the row's own rows: a field of the row, or `rows(row)` at once or by promise); `height: 'auto'` takes the content's height up to `maxHeight` and follows it; the panel (and a nested grid) is kept while its row is open; Alt+Down on an open row moves into the panel, Escape or Alt+Up inside it goes back to the row. The panels moved out of drishti-grid-view into the lazy part (loaded when a row's detail is first opened; budget 9,000).

**Grid parity E30 and E31: charts docked beside the grid, linked to its range or its pivot, with cross-filter and image export (new lazy part drishti-grid-charts).** The grid option `charts` (or `grid.charts.open('range' | 'pivot')`) docks a chart beside or under the grid with a settings pane. A range chart follows the last range (the table chart of drishti-chart-core over its cells, at most 500 rows); a pivot chart draws the pivot answer (`pivotChartSpec`: row members across, first-level column members as series, one value; no figure is made in the chart); with `crossFilter` a click on a mark filters the grid to the mark's row and series members and Escape or a second click takes the filter away; `image('png' | 'svg')` and the Image button export the picture. New library drishti-grid-charts (budget 24,000); `grid.charts` is a registry point of drishti-grid-view.

**Grid parity E11: the pivot on the columnar model in a worker, ordered by one column, column totals before or after (drishti-grid-model, drishti-grid-columnar, drishti-data-core, drishti-grid-view).** A grid on `rowModel: 'columnar'` pivots in the data worker for a large table (the worker file `drishti_pivot-worker.js` of drishti-grid-columnar: the data worker with the operation `pivot` registered; drishti-data-core gains `registerOp` and `DataWorker.run` for a library's own worker operations): the table's filter, then `pivotLocal` over the row numbers read from the vectors, so no row object is made and the answer equals the client model's to the bit; the page's thread runs the same function when there is no worker. A click on any pivot column heading orders the rows of every level by that column (`sort: {dimension: {by, desc, column}}`, `sortPivotRows`, applied to a server answer too), and `pivotOptions.columnTotals: 'before'` (`placeColumnTotals`, the panel switch "Column totals before") puts column totals before their members. `PivotState.toPlain()` / `fromPlain()`. Bundle budgets: grid-model 223,000, grid-columnar 22,000.

**Row drag (grid parity E33; in drishti-grid-chrome).** `rowDrag`: a grip on each row; rows are dragged to a new place (one or the selected several), to another grid of the same group (move or copy), onto the host's drop zone, or onto the middle of a tree row to become its children (rows that name their parent, with the cycle check); Ctrl+Alt+Up and Down move the focused row; a sorted or grouped list refuses a new order in words; events `rowsMoved` and `rowsDropped`. `pinRows`: pin a row to the top or bottom from the cell menu, unpin from the pinned row's menu (E34 remainder; row spanning is not done).

**Grid chrome (grid parity E20, E35; drishti-grid-chrome, a lazy part).** `sideBar` (Columns with search, show, hide, pin, Autosize all and Size to fit; Filters in words; the host's panes), `statusPanels`, `menuItems` for the column and cell menus with submenus (the menu drills into a submenu with a Back item), `overlay` / `setOverlay`, column `tooltip`, `tooltipField` and `headerTooltip`, and `cellNotes` with `setNote` and `getNotes`. The grid gains `onShell`-style hooks (`menuHooks`, `hostRun`, `paintHooks`) for the part. Node, browser (both Simple themes, phone width), gallery demo `grid-chrome`.

**Grid headings (grid parity E18; drishti-grid-headings, a lazy part).** `headingDrag: true`: a heading is dragged beside another, into a pin zone at an edge (pin left, right) or onto the group well (`groupWell: true`, a bar with a chip per row group); Alt+Shift+Left/Right move the focused cell's column, Alt+Shift+Home/End pin it, Alt+Shift+Down unpins it. Locks per column: `movable: false`, `lockPosition`, `lockPinned`, refused in words. A sort of several columns numbers them in the headings. `onShell(fn)` on the grid draws a lazy part's regions again with every new shell. Node, browser (both Simple themes, phone width), gallery demo `grid-headings`.

**Docs: the grid features, the live screens and the graph canvas in the guides and tutorials.** The generated guides and tutorials take the family's written sections from `tools/docs/notes/<family>.guide.md` and `<family>.tutorial.md` (grid, views, designer): the grid features of E09 to E38, the live chart toolbar, the explorer, the card of a mark, the bookmarks star and the graph canvas. `docs/USING.md` adds what else changes for a host in 4.0.0.

**Field parameters (screen 4, option A, E5-2; no new key) and one chart path.** A field parameter is a page control (a `segmented`, `dropdown` or `toggle` of the ViewModel's `controls`) whose choice names the field or measure a visual draws; the bar is the page's controls row (no second bar; it wraps on a phone). One pick asks the host's `bind` with the values the reader set, the answer writes the chosen field into the panels' data, and only the panels that read the control are drawn again, with the choice said in the status line. A gallery demo (`field-parameters`), a browser test and a Node test show the round trip. The chart path: every `DataChart` type is drawn by the report part's `reportOption` and by nothing else (`funnel` is the report part's alone), and a Node guard holds the kinds PanelCharts and the report part both still draw as a shrink-only list (area, donut, histogram, line, map, scatter, treemap, waterfall).

**The live chart panel (drishti-views-makers; screen 2 of the live screens, E5-1).** A `chart` panel that writes `last` over a live dataset draws the newest rows of the table and follows them with drishti-linked-live's `LiveChart` (new points added, the points past the window dropped, one paint for what arrived, the entry's `every` as the throttle). Over the chart: the window chips the panel wrote (the default pressed; the window is counted back from the newest x held, never from the page's clock), Pause (the chart keeps the rows it shows and says how many came since; Resume draws them) and a status chip Live, Paused or Stale; when the table's schema says stale the chip and a banner say so and the line is drawn grey and is not extended. Pause is the reader's state, not a key. New: `lastChoices`, `windowText`, `LiveWindow`, `liveChart` (the makers part), the sheet `drishti_views-makers.css`, the words `liveWindows`... `liveStaleLine`; the makers part is `uses` drishti-linked-live. Budget: the makers part 66,000 -> 92,000 bytes (the toolbar, the window logic, the drawing, the field bar and the pivot chart) and a new sheet `drishti_views-makers.css`. Tests: `tests/elements/views-live-chart.test.mjs` (the window, pause, stale and patch logic), `tests/test_views_live_chart_panel_browser.py` (the toolbar, the drawing and the follow in Chromium under the strict CSP).

**The explorer (drishti-views-makers; screen 3 of the live screens).** A live panel whose data carries `pivot` (Rachana 1.7, SPEC 2.15.8a), and a grid whose pivot carries `fields`, `chart` or `heat`, shows a field bar over the grid's pivot: Rows and Columns chips (a click or Left moves a chip toward the front, Right back, Delete or the x removes it, a `+ field` list adds one of `pivot.fields`, at most four levels each), the Grid / Chart / Both switch and the line "pivots the followed window (the newest rows the panel holds, at most 5,000), never the whole table". The pivot is the grid engine's, computed in the page over the rows the panel holds; a pivot that writes no value sums the first figure; the chart is drawn from the pivot's answer as it is (`chart` bar, line or heatmap; `heat` without `chart` opens the heatmap) and follows the live patches. New: `explorer`, `asksExplorer`, `explorerFields`, `pivotChart`, `chartSpecOf` (the makers part). On a phone the bar is one Fields sheet. Tests: `tests/elements/views-explorer.test.mjs` (the answer's chart), `tests/test_views_explorer_browser.py`.

**The nine old library names are removed (breaking).** `drishti-core`, `drishti-inputs`, `drishti-grid`, `drishti-chart`, `drishti-tree`, `drishti-graph`, `drishti-data`, `drishti-events` and `drishti-views` (and their lazy parts, as `loadPart('<old>', '<part>')` and `'<old>:<part>'`) no longer exist: their packs, aliases, `Drishti.elements.<old>` globals and generated sheets are gone. Name the fine libraries (59 of them; `docs/LIBRARIES.md`). `tools/elements/migrate.py --scan` lists every place of a host that still names an old library and the libraries to name instead; `docs/USING.md` holds the table of what each old name stood for.

**The painter's lazy parts are registry parts.** The painter asks for `views.part/pages`, `tree.part/sequence` and the like (the key of a library that adds to the point); the libraries a host supplies in `options.libraries` use those keys, `drishti-maps` replaces `drishti-chart:geo` and `drishti-chart-report` replaces `drishti-chart:report`. The events worker is a part of `drishti-events-link`.

**Every pill literal is the control radius.** No component sheet writes a radius in pixels: they draw the `--d-radius-*` tokens (`--d-radius-7` is new, 7px), so the Simple theme's one token reaches every control; the guard ratchet is 0.

**Grid parity E38: the look of one grid (drishti-grid-model, drishti-grid-view).** Option and method `theme` / `setTheme({spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground, accent})` set one CSS custom property each on that grid's element only (a plain length or colour; no url, no foreign variable; null clears one) and restyle with no reload; `rowHeight` / `setRowHeight(px)` is a row of any size from 16 to 160 px in place of the density's (null goes back); `rowClassRules` and a column's `cellClassRules` put class names on a leaf row or a cell by a rule written as data (`{field, op, value}`, a list for all, `{any}`, `{not}`; ops eq ne gt ge lt le in between empty filled) or by a function. Theme and row height are kept in `getState()`.

**Canvas S5: the Format pane generated from a format schema (drishti-designer).** `formatSections(family, type)` turns a visual family's resolved format schema (`x-label`, `x-group`, `x-types`, `x-hint`, `x-control`) into the sections of the pane, each an object schema for the Inspector: a boolean is a checkbox, an enum a choice, a number its range, a nested object a group, a list of choices a set of checkboxes, and a property that needs a widget of its own (rules, a colour per series, a JSON object) a code field holding its JSON text; a property the visual's type does not use is left out. `formatValues(format, section)` and `formatChange(section, path, value, values)` carry the panel's `format` into the form and a change back as the key and value to write (an empty field removes its key).

**Grid parity E25: the advanced filter and find in the grid (drishti-grid-model, drishti-grid-view).** `GridModel.setAdvancedFilter(text or tree)`, `getAdvancedFilter()`, `advancedText()`: a condition over several columns with AND, OR, NOT and brackets, as text (`Desk = 'RATES' AND (Qty > 5 OR Qty < -5) AND NOT [Trader name] contains ao`; also `in (a, b)`, `not in`, `between a and b`, `is blank`, `is not blank`, `startsWith`, `endsWith`) or as a tree; it narrows the rows beside the column filters, a bad text names what is wrong and changes nothing (`parseAdvanced`, `formatAdvanced`, `compileAdvanced`). Option `advancedFilter` adds an `Advanced` toolbar button that opens a dialog with the condition as rows (groups of all-of or any-of, a NOT on each, + Condition, + Group) and as text, kept the same. Option `findInGrid`: Ctrl+F opens a find bar (`GridModel.findCells`): matches marked, `3 of 12`, Enter and Shift+Enter walk them, Escape closes. For the rows in the page (a server's rows say so). Budgets: grid-model 210,000, grid-view 262,000. Tests: `grid-advanced.test.mjs`, `test_elements_grid_advanced_browser.py`.

**Grid parity E23: the set filter panel (drishti-grid-view).** A column menu's `Filter members…` opens one panel for any number of members (100,000 and more): a search box (case and accents ignored), `(Select all)` on what the search shows (`(Select all results)`), a windowed list (only the rows in view are drawn) with each member's count and its own `(blank)`, keys (arrows, Page keys, Space), and a note of how many are kept. It sets the column's `{type: 'set'}` filter (`values` when few are kept, `excluded` when few are left out); a member list that arrives late (the `members` option answering with a promise) fills the open panel. The old 200-member menu is gone (one way); `membersOf` asks for up to 200,000 members; a menu item may be `{panel: fn}`. Tests: `grid-setfilter.test.mjs`, `test_elements_grid_setfilter_browser.py`; grid-view budget 252,000.

**Grid parity E27: row editing and batch mode (drishti-grid-model, drishti-grid-view).** Option `editing.batch: true` keeps edits as unsaved changes: the cell shows its new value with a dirty mark, nothing is sent, and a bar names the count ("2 unsaved changes in 2 rows") with Save changes and Discard; what the columns' rules refuse is listed under it and stops the save. By code: `editing.commitBatch(rowIds?)` (one transaction, source `batch`, to `writeBack`; a row's save when rows are named; a refusal puts the old values back), `discardBatch(rowIds?)`, `batchEdits()`, `batchProblems()`, `dirtyRows()`, `isBatch()`; event `batchDiscarded`. Several edits of one cell are one change from its first old value, and putting the value back clears the mark; undo and redo work inside a batch. New module `drishti_grid-batch.js` (`attachBatch`, `batchWords`). Server rows (`serverSide`) stay as they were (not editable). Tests: `grid-batch.test.mjs`, `test_elements_grid_batch_browser.py`.

**Grid parity E34: row layout (drishti-grid-view).** Option `getRowHeight(row, index)` or data `rowHeightRules: [{when, height}]` gives a list row its height (16 to 160 px; the first rule that holds; the scroll stays exact for up to 100,000 rows). Option `fullWidthRow` (a function giving the text, or `{when, text: field}`) draws a row as one cell over the whole width. A column's `colSpan` (a number, a function of the record, or `{when, span}`) makes a cell take the columns after it in its pane (left or centre; the covered cells are not drawn). Not done: row spanning (a cell over rows below), pin row from the menu. New module `drishti_grid-layout.js` (`rowHeightRule`, `fullWidthRule`, `colSpanOf`). Tests: `grid-layout.test.mjs`, `test_elements_grid_layout_browser.py`.

**Grid parity E19: column groups that open and close, wrapped headings (drishti-grid-model, drishti-grid-view).** A column with a `group` and `columnGroupShow: 'open'` shows only while its group is open, `'closed'` only while it is closed (a summary column); a column without it always shows. The group's heading gets a toggle; `columns.setGroupOpen(name, open)`, `isGroupOpen`, `collapsibleGroups`, option `columnGroupsClosed`, and the state keeps `closedGroups`. Option `headingLines` (1 to 4) lets a column heading wrap over that many lines instead of being cut. Tests: `grid-columngroups.test.mjs`, `test_elements_grid_columngroups_browser.py`.

**Grid parity E24: the floating filter row (drishti-grid-view).** Option `floatingFilters` draws a row of small inputs under the headings, one per column (a list of records, not a pivot). Text is a contains filter (`=x` equals, `!=x`, `!x` does not contain, `^x` starts, `x$` ends); a number or date `>5`, `>=5`, `<5`, `<=5`, `=5`, `!=5`, `5..10` (dates may be relative: `today-7d`); `blank` and `!blank` for any type. A heading with a filter shows a mark, a filter set elsewhere shows as the cell's title, a bad number is marked and keeps the old filter, Escape clears a cell, and `×` clears every filter. The caret stays in the box through the repaint. New module `drishti_grid-floating.js` (`parseFloating`, `applyFloating`, `floatingRow`). Tests: `grid-floating.test.mjs`, `test_elements_grid_floating_browser.py`; grid-view budget 241,000.

**Grid parity E12 remainder: row numbers and the range handle (drishti-grid-model, drishti-grid-view, drishti-grid-fill).** Option `rowNumbers` adds a narrow pinned column `#` with the place of each row in the view (a group row has none; the twisty and the check stay in the first data column): a click selects the row's cells, Shift+click takes the rows down to it, a drag down takes the rows between, Ctrl adds. Option `rangeHandle` puts a handle at the corner of the selected range that is dragged over cells to stretch the range there (no cell changes; with `fillHandle` the one handle fills instead). Tests: `grid-ranges.test.mjs`, `test_elements_grid_ranges_browser.py`; fill budget 14,000, grid-view 236,000.

**Grid parity E12: ranges II (drishti-grid-model).** Ctrl+Shift+Arrow stretches the range to the edge of the data block as a spreadsheet does (`GridModel.edgeOf(r, c, dr, dc)`: the end of a filled run, else the next filled cell, else the edge of the grid); Ctrl+Space selects the whole column. New API: `selectColumn(c, mods)`, `selectRowCells(r, mods)`, `selectRange(r1, c1, r2, c2, mods)` (clamped; Ctrl adds), `getRanges()`. Tests: `tests/elements/grid-ranges.test.mjs`, `tests/test_elements_grid_ranges_browser.py`. Row numbers and the range handle: see Ranges II, the remainder.

**Grid parity E13: the fill handle (drishti-grid, a new lazy part drishti-grid-fill).** Option `fillHandle`: a handle at the corner of the selected range is dragged down, up, left or right and the cells continue as a series (1, 2 gives 3, 4, 5; a date steps by its difference in days, one date by a day; text repeats; one number is copied); Ctrl+D and Ctrl+R copy the first row or column through the selected range; a cell that cannot be edited is skipped and counted, a value a column's rules refuse is left out and listed, a masked cell is never copied, and the whole fill is one undo step. New: the view event `filled`, and the part's `series`, `fillRange` and `fillCopy` (no change to a declared signature).

**Grid parity E32: sparklines II in a grid cell.** `sparklineCell({kind, markers, format})`: `kind` is `line` (the default, drawn as before), `area`, `column` (negatives below the zero line) or `winloss` (equal squares up or down, none for zero); `markers` marks the last point, the extremes (low, high, last) or every point; every drawn point and the whole drawing carry their figures as tooltips (an SVG title; `format` shapes them). Forced colours and the theme tokens are honoured. The gallery's grid-cells demo shows an area with extremes and a win/loss column. Budget drishti-grid 627,000 -> 632,000.

**Test bookkeeping: the census record is one file per gallery demo and per harness page** (`tests/baseline_v3_6_0/census/gallery/<demo>.json`, `harness/<library>__<page>.json`, `demos.json`; `census.py record --only` rewrites just its own pages), and the identity allow-list gains `tests/baseline_v3_6_0/changes.d/<package>.txt` beside `changes.txt`. Lanes that touch different pages no longer conflict. No behaviour change.

**Grid parity E15, E16: export II (drishti-grid-export, a lazy part under the point `grid.export`).** `GridModel.exportWorkbook(o)` writes a workbook with several sheets (`o.more`), a merged title row and merged group headings above the headings (`groups`), fills, fonts and borders (`header`, `rowStyles`, `borders`), frozen rows and columns (`freeze`), formulas (a cell `{f, v}`), a totals row of SUBTOTAL formulas (`totals`), outline levels, list validation (a column's `list`; a long list goes to a hidden sheet) and deflate (`CompressionStream`; stored where it is missing). `exportCsvWith(o)` is the one CSV writer (`toCsv` of drishti-values) with `quote: 'all'`, `eol`, `decimal` and `heading: false`; `exportOnServer(hook)` hands the state and the shown columns to the host's function, which makes the file on its server. The grid's Export menu and context menu gain "Excel: styled workbook" (`export-report`; options `exportServer`, `exportTitle`). `zipStore` takes an entry already deflated. Budgets: drishti-grid-export 26,000 (new), drishti-grid-model 180,000 (unchanged), drishti-grid-view 221,000 -> 223,000, drishti-grid 618,000 -> 621,000, drishti-core 280,000 -> 281,000.

**Documentation wave (DX02): a guide and a tutorial for each family, a searchable reference, copy links, recipes.** `docs/guides/<family>.md` and `docs/tutorials/<family>.md` (eleven families) are generated by `tools/docs/elements_guides.py` (called by `tools/docs/elements_api.py`, held by `--check`) from the manifests, the gallery's demos (`tools/docs/gallery_demos.mjs` reads their titles, examples and code) and the reference, so each gallery example is one step of one tutorial. `gallery/drishti_reference.html` is the searchable API reference: every function, class, method, type, option and constant of every library from the catalogue, static and offline, the search kept in the address. Each example of the gallery's Documentation page has a **Copy link** button; its address (`#mode=docs&c=<component>&tab=examples&ex=<n>`) opens the page on that example. `docs/RECIPES.md`: Elements in the console, in Rūpaka and in a GenUI page.

**The live grid's stale state (drishti-grid-live).** The status chip of `LiveSetGrid` shows the server's `staleSince` mark: the stream's `stale` handler (`{staleSince: ms}` or null) and `setStale(at)` make the chip say `STALE since <time> UTC` in the warn tone (`data-tone="warn"`, `data-stale-since`); null takes it away. The grid decides nothing by its own clock.

**Grid parity E21: state II (drishti-grid-model, drishti-grid-view).** `getState()` is versioned (`version: 2`) and also keeps the groups and which are open (`groupBy`, `open`), the selected rows, the cell ranges, the scroll position and the open detail panels; columns keep their order, widths, pins and hidden flags as before. A state without a version is read as it was. `rowModel.getOpen()` and `setOpen()` carry the open groups.

**The keys `last` and `pivot` of Rachana 1.7 (SPEC 2.15.8a; drishti-views-spec).** The pinned ViewModel schema is re-synced: `DataChart.last` = `{choicesMs, defaultMs}` (the time windows a reader may choose for a chart that follows a live table; its dataset carries `live` and no rows) and `Grid.pivot` gains `fields` (the fields a reader may regroup by), `chart` (`bar`, `line` or `heatmap`) and `heat`. A view without them validates and draws as before. Test: `tests/elements/views-keys-last-pivot.test.mjs`.

**Grid parity E21, the page (drishti-grid-window, drishti-grid-model).** `getState()` also carries `paging: { page, size }` when the row model is the pager, and `setState()` gives it back after the rows are in place (the page kept in range). The pager has `getPaging()` and `setPaging()`. A restored scroll position stays as set with sticky group rows on (no browser scroll anchoring on the grid body).

**Grid parity E10: aggregation depth (drishti-values, drishti-grid-model, drishti-grid-columnar).** `median`, the percentiles `p0` to `p100` (linear ranks) and `wavg` (a weighted average; the column's `aggWeight` names the weights, without it the figure is the server's) are computed from a group's own members, on the client and the columnar model alike (a columnar group of these is made from the members, not by the kernel). `grid.aggregateOver(colId, func, scope)` gives a column's figure over the filtered rows (default) or the selected rows. When the sort is on a value column the groups of every level follow the order of their figures (a figure the server gives is last).

**Grid parity E22: the filter model II (drishti-values, drishti-data-rdp).** A column's filter may be `{ type: 'compound', join: 'and' | 'or', conditions: [...] }`: two or more filters of that column, of any kinds (a number band, a text or a set). A date filter's value may be relative (`today`, `today-7d`, `today+1m`, `startOfWeek`, `endOfMonth`, `startOfQuarter`, `startOfYear` ...; `relativeDate`), read by the clock when the rows are tested. A text filter takes `caseSensitive` and `ignoreAccents`. `filterWords` says a compound in words, and `toRdpFilter` writes it as the protocol's tree (relative dates as the day they are, `caseSensitive` without `lower`; `ignoreAccents` is the browser's: refused as unsupported).

**Grid parity E29: tree data II on the client model (drishti-grid-model).** Rows may name their parent instead of a path: `getParentId(row)` (or `parentIdField`) with `getRowId`; a parent that is not among the rows makes a top row, a row that is its own ancestor is refused. `getTreeLabel` / `treeLabelField` give the words of a node. `treeFilterMode: 'descendants'` keeps what is below a row that passes the filters (default `'ancestors'`: the nodes above it). `treeRollup: true` shows, for a node with a row and children, the figures of its own row and everything below it. Lazy children stay the server model's (`isServerSideGroup`).

**Studio canvas S4 (drishti-designer).** The patch primitives of `yaml-write`, beside `yamlRanges`: `setKey`, `removeKey`, `insertItem`, `removeItem`, `moveItem` (and `setKeyText`, `insertItemText` for a host that writes its own lines). Each patches only the text range of what it touches: every other line keeps its bytes, a document keeps its line endings, its BOM and a missing final newline. A target written in flow style, an anchor or alias on a touched line and a text of several documents are refused in words ("edit it in Advanced"). The designer bundle budget 156,000 to 168,000.

**The matrix: the pivot kind draws the server's layout (ViewModel contract 1.7, Rachana language 1.7, SPEC 2.15.10; drishti-views-makers).** `Pivot.measures` (several figures in a cell, side by side under each column, or, with `valuesOn: rows`, a line for each), `Pivot.columnPaths` (two across fields: a header row of the outer keys), `PivotRow.rowTotals` (the row's total of each figure), `Pivot.stepped` (the Sutra's layout: nested rows as one indented column or a column for each level; the reader's Stepped and Tabular buttons still switch it), and no across field (the figures are the columns). Every cell, subtotal and total is the server's `Cell.text`; a group row with no figures (`rowSubtotals: false`) draws empty cells. A pivot of contract 1.6 draws as before. New message `measure`. Test: `tests/test_views_matrix_browser.py`.

**The report words of ViewModel contract 1.7 (Rachana language 1.7, SPEC 2.15.9; drishti-views and drishti-values).** The server writes the figure and the tone; the painter draws them and adds nothing up. A table cell draws `Cell.bar` (a data bar, `--dv-bar`), `Cell.level` (a colour scale, `--dv-level`) and `Cell.icon` (the icons part); a metric draws `Metric.spark` (the server's series as a small line) and its delta in the tone the server wrote (a fall that is good is `ok`); a gauge draws from `Gauge.min` and takes `Gauge.tone` (with a tone the painter adds no 80 and 100 per cent colour of its own; a 1.6 gauge keeps them); the total row and the histogram's bins were drawn from `Table.total` and `Histogram.bins` already (Rachana now writes them from `totalFrom` and the flat `from`, `to`, `count`). The named formats `amount` (up to two decimals, none when whole), `share` and `pct` join `data/formats.yaml` with the format fields `maxDecimals` and `scaleUpTo` (`formatNumber` and `formatNamed` read both; the generated table carries them); budgets of drishti-core, -values, -views-core and -views raised by the growth (2% over the shipped size), the identity baseline re-recorded for the stylesheet and the two modules of drishti-values that moved. Tests: `tests/test_views_report_keys_browser.py`.

**Grid parity E09 completed: group footers, group display modes and a grand row from the server (drishti-grid-model, drishti-grid-view).** Options `groupFooters` (a footer row closes each open group with the group's own figures; nothing is summed again; `groupFooterLabel`), `groupDisplay: 'wide'` (a group row is its member and count over the whole width), and `grandTotalRow: 'top' | 'bottom'` with `grandTotal` (the host's figures) or the `grandTotal` of a server datasource's top-level answer (the grid sums none of it; `grandTotalLabel`). A grid without the options is as it was. Node, browser (keys, 390 px phone, simple and simple-dark).

**Grid parity E14: clipboard II (drishti-grid, a new lazy part drishti-grid-clipboard).** Ctrl+X (and the browser's cut) copies the selected cells and empties the editable ones as one undo step; a paste repeats a block smaller than the selected range over it (a 2 by 2 block into a 4 by 4 range), lands in each of several ranges, and reads a spreadsheet's HTML table (the part, loaded on the first copy or paste) so cells keep their types; the grid options `clipboard.processCellForClipboard` and `clipboard.processCellFromClipboard` change each text on the way out and in; a masked cell is copied as its words, never its value. New API: `GridModel.copyBlock`, `GridEditing.pasteBlock`, `GridEditing.clearRanges`, `Grid.pasteRows`, the `cut` view event.

**E5-1: one read policy, frames for a chart, a map, a tree and a graph, the incremental live chart, the link state of a route (drishti-linked, drishti-linked-live).** Every read of an entry through the coordinator has one policy: a superseded read is aborted (also while it waits), a failed read is read again once (`retry: {retries: 1, delay: 250}`; an answer of 4xx is not read again; `stats.retries`). `FrameView.rows()` gives the rows that pass as views over the shared columns (no row copied). `LinkCoordinator.state()` / `setState(snap)` keep and put back the brushes. In the lazy part drishti-linked-live: `LiveChart` draws a line or an area over a time or value axis incrementally (the new points added to the series, the points that left the rolling window dropped, by count `live.keep` or by time `live.keepMs`, the engine told once per paint in merge mode; a chart that cannot be extended exactly as a rebuild would draw it, such as a stack, a split by member or an x that does not grow, takes its own path and is counted in `stats.rebuilt`); `LiveDeltaAdapter.onDelta(fn)` (what changed, once per paint); `bindChart` (a chart or a map), `bindTree` and `bindGraph` take their rows from a FrameView, once per paint; `captureLinkState`, `linkStateText`, `restoreLinkState` and `syncLinkState` keep the brushes, the link groups and the as-of as text and read them back (a context that is not well formed, or of a panel the page lacks, is left out). Budgets: drishti-linked 68,000 -> 70,000 (the read policy, `rows()`, `state()`), drishti-linked-live 12,000 -> 30,000 (a lazy part).

**E5-3: the card of a mark and the star of bookmarks (drishti-views-overlays, a lazy part; drishti-views-core).** Rachana 1.6 keys `tooltip`, `drill-to`, `drill-target`, `bookmarks` and the effect `apply-bookmark`, drawn by the painter for a host; no new key. `handle.markCard(spec)` opens ONE card over the view: a bottom sheet over a scrim on a phone (a viewport of 640 px or less, or `sheet: true`; modal, Tab held inside), a card anchored to the mark on a wide screen (inside the viewport, a press outside closes it). It opens from a tap or Enter on a mark, never from hovering alone; the focus goes in and comes back to the mark on close; Escape closes. Its body is the tooltip page's panels, asked of the host's server (`spec.ask`) or given (`spec.panels`) and drawn in frames: every figure is the server's. Buttons: Drill through (`spec.drill {page, field}`; runs the host effect `analytic.goto-page` with the mark's value carried), Filter page (only when the host gives `onFilter`) and Close. `options.bookmarks` (a list, or `{list, current, save, onSave, onApply}`) draws one star button in the page header; its menu holds the saved views (the current one marked) and Save current view (the host gets the view state). An applied bookmark runs the host effect `analytic.apply-bookmark`. New on the handle: `markCard`, `starMenu`, `runHost(action, with, where)`, `openCard`; events `card` and `bookmark`; word `bookmarks`. Both load with the overlays part the first time one opens; the budgets of drishti-views-core (207,000 to 209,000) and of the drishti-views pack (321,000 to 323,000) grow by the star button, the hook and its words.

**Grid parity E09, the first slice: sticky group rows (a new lazy part, drishti-grid-groups) and pinned bottom rows (drishti-grid-view).** Option `stickyGroups`: a grouped grid keeps the group rows above the first row in view (one per level, outermost first) under the headings, drawn from the grid's own group rows (a client group's figure or the server's; no figure is computed by the part), hidden from a reader (the rows themselves carry the names), a click scrolls to the group, and a key that moves the focus up to a row never leaves it under them. The part loads on first use through the registry point `grid.band` (`need('grid.band', 'groups')`); a page without it draws the grid as before. Option `pinnedBottomRows`: rows kept under the body, drawn as `pinnedTopRows` are (a grand total the server computed is passed here; the grid sums nothing for it); `pinnedCellClicked` carries `where` (`top` or `bottom`). Group footers, group display modes and a grand row computed from held rows stay in E09.

**Studio canvas S2 (drishti-views-core, drishti-designer).** `<elements-view selected="id,id">`: the host's mark of a selection. The named panels carry `data-selected` and `aria-current`, drawn with the accent outline of the theme; setting the attribute marks without painting again, and the mark is kept across a repaint (a host never writes styles into the painted tree). `DesignerShell.confirm(title, text, {yes, no})` asks a question on the shell's own dialog and answers a promise: true for the first button, false for the second, Escape or any other close; the focus starts on the safe answer.

**Simple theme, shape: one token, `--d-radius-control`.** Buttons and text inputs draw `--d-radius-control` (a pill, 999px, in the ten older themes; 6px in Simple and Simple dark); chips, tags, counts, switches, gauges and bars keep `--d-radius-pill`. Switched rules: `.drishti-state-fix`, `.drishti-modsw-trigger`, `.dv-back`, `.dv-retry`, `.dv-more-btn`, `.dsh-known-btn`, `.dsh-known-x`, `.dsh-tool`, `.dsh-pill`, `.di-whatif-step`, `.dsh-cmd-in`. The nine `999px` literals in component sheets are `var(--d-radius-pill)` now (no pixel changes); guards: the number 999px lives in the token sheet only, and the count of px radius literals can only go down.

**The designer graph canvas (ELM-023; `drishti-designer-graph`, a lazy part of `drishti-designer`, 3.9.0).** `GraphCanvas` draws a node and edge document (`GraphDoc`: `nodes` with id, kind, label and `at`, `edges` with id, `from` and `to` as `node.port`) with typed ports (an output joins an input of the same type, `any` joins every type; the host adds its own `rule`, and a refusal says why in words). It adds no second command stack and no second drag system: every operation (add, delete with the edges on it, move, connect, reconnect an end, rename, align by the grid canvas's `alignRects`, arrange by drishti-graph's layouts) is one step of the page's `CommandStack`, the picks are the page's `Selection` (the outline, the inspector and the YAML pane follow), and every pointer action is a drag of the page's `DragHub` (a node by its head, from a port to a port, the end of the selected connection, a marquee, a kind from the `Palette`). Every pointer action has a key: arrows pick the neighbour, Alt+arrows move by the grid (a run of them is one step), `C` connects (the source port, the target node, the target port, each chosen from a list when several fit), `E` walks a node's connections, `R` and `Shift+R` move an end, Ctrl+Shift+arrows align, `L` arranges, Delete, Ctrl+Z and Ctrl+Y; on a phone a tap on a port then a tap on a node connects. Markers come from the host's lint keyed by node or edge id (`setMarkers`): a word on the node as well as a colour, a line under the toolbar and the screen reader's live region. A minimap (not on a phone), and `outline()` for the outline. Every step also tells the host the operation in the vocabulary of the yaml-write patch primitives (`setKey`, `removeKey`, `insertItem`, `removeItem`: path, key, at, value; the inverse on undo and redo), and `applyOps(text, ops, write)` replays them onto the text of the document with those primitives (`import * as K from drishti-designer` is the `write` argument), so an unedited document keeps its comments, key order and unknown keys. New budget 58,000 bytes of script and 8,000 of style. Gallery page `designer-graph`.

**The pane layout model of a studio canvas (i10b canvas S1; drishti-designer).** `PANE_IDS`, `PANE_ARRANGEMENTS` (A tabs, B passage beside, C command line: one pane set, three data rows), `layoutFor(arrangement, width, open)` (which panes show where and how wide; on a tablet fields and properties are drawers, on a phone every pane is stacked) and `nextPane` (the pane-cycling key F6). No DOM: Rachana Studio applies the answer. The designer's budget 150,000 -> 156,000.

**One option builder for a chart panel (ViewModel contract 1.7; Rachana language 1.7, SPEC 2.15.8).** A `chart` panel is now drawn by drishti-chart's report part (`reportOption`), the same code that draws a report visual, for `bar`, `line`, `area`, `pie`, `donut`, `heatmap` (with its second field) and the four new types: `combo` (bars of `y` on the first axis, the lines of `secondary` on the second), `funnel` (one bar per stage in the order of the rows), `box` (five figures the server wrote: min, q1, median, q3, max) and `calendar` (one cell per day). A panel's new keys name fields of its rows: `split` (small multiples), `highlight` (the part of the first figure that belongs to the linked selection, drawn over the faded whole), `toneBy` (the server's tone word of each mark, drawn in the theme's colour) and `selected` (the marks that stay, the rest fade). The browser adds nothing up: every figure, tone and flag is a field of the rows; `derive` keeps the split value and the per-mark fields when a panel says `agg`. New in the report part: `panelVisual`, `panelOption`, `drawPanel`, `viaReport`, `PANEL_REPORT_TYPES`, the kind `calendar`, `drawBuilt` (the one mount of a report visual and a chart panel). The view's chart panels now draw in `.dv-report-chart` (a chart with a height of its own). A host panel's own marks are in `marksOf` (`options.marks`). Budgets: the report part 77,000 bytes (the `chart` part 78,000), the `makers` part 65,000 (the library 64,000); the 3.6.0 identity baseline records the new sheet and the two modules.

**The second chart builder is retired (lane P4): `histogram`, `scatter` and `heatmap` without `by` are drawn by the one option builder too.** `PANEL_REPORT_TYPES` now holds every type of the schema; `check_second_builder_retired.py --pre-drill` passes (the list is empty). A `histogram` keeps its 1.1 arrangement (equal-width bins from the smallest to the largest value, `bins` default 20; `histogramRows`); rows that already carry `bin` and `count` (the server's bins) are drawn as they are, and a figure the viewer may not see says so in words. A `scatter` draws one point per row, the second figure as the size, and a `by` field makes one series per member in the colours of the palette (the report scatter's new legend); a `heatmap` without `by` is one row of cells. Parity tests: the bins equal drishti-chart's `bin`, the scatter points equal the report scatter's. **Pivot (gap E):** a pivot with nested levels has reader's tools, open all, close all, and a stepped or tabular layout (a column per level); the server's rows are only arranged. **Metric (gap H):** a figure that changes on a live tick flashes once (none for reduced motion). Not done here, because each needs a new key in the ViewModel (Rachana) or the Rupaka page host: gap D (re-ask for header sort and show-all: LoweredHost `total` and `limit`), the pivot's layout key and multi-measure across/down (E), tree inner-node figures and the status bar of a tree measure (F: `levels` carry and a `bar` word on `Measure`), the metric's sparkline and `goodWhen` (H).

**The chart key is `toneBy`, not `tone` (Rachana language 1.7; the pinned ViewModel schema is re-synced).** On a chart panel the field that holds each mark's tone word is `DataChart.toneBy`; `tone` stays a tone word everywhere else, and a `tone` on a chart panel colours nothing. **A shrink-only guard** (`tools/check_second_builder_retired.py`, test `test_elements_second_builder.py`) lists the chart types not drawn through the one option builder (`histogram`, `scatter`, `heatmap` without `by`); it fails when the list grows, and with `--pre-drill` while it is not empty (the i10b drill's pre-drill check; a host's own check, such as Rupaka's, calls it). Under `agg` a mark combined from several rows takes `toneBy` and `selected` of the first row, and `highlight` summed as its `y` is.
**A host panel's own marks, and a height for a report chart.** `marksOf` of a `host` panel is its `options.marks` (each with the server's `set` and `on`), so a click on a mark of a host component runs the server's rules like any mark. A report visual is NOT an Elements kind: it travels as a host component of the host (Rūpaka's `rupaka.report`), and the per-kind node tests in `tests/elements/views-report.test.mjs` hold the report part's output until DataChart takes those chart types.

**Budget of the `makers` part: 61,000 bytes (was 59,000).** The merged 3D surface and rows-view work ships it at 59,252 bytes; policy: shipped size + 2%, rounded up to 1,000.

**The surface's 3D button draws, and no failure is swallowed.** A view painted without a `gl` option (the console's way) never loaded the 3D engine, so 3D fell back to the heatmap without a word. drishti-views now loads the vendored ECharts GL itself; where it cannot (no WebGL), the panel says why under the chart and shows the heatmap. Every `.catch(() => undefined)` in the sources now shows a message on its panel or carries a one-line `silent:` reason; a guard test keeps it so.

**Grid: "Is in a list" / "Is not in a list".** The column menu of a grid (not a pivot, not a list column) gains two items: type values separated by commas, or paste a column (new lines, tabs and semicolons separate values; a value in double quotes keeps its commas; a value is kept once). The filter is the set filter that already travels everywhere (`{type: 'set', values}` / `{type: 'set', excluded}`): the grid's own rows, `toRdpFilter` (`in`, or `!in`), the server's blocks. New: `parseValueList` (drishti-grid-view). The menu's one-line field turns a pasted column's line breaks into commas (`input.lines`).

**Linked and live, the headless part: `drishti-linked`** (new library, 3.9.0). One `PageFrame` per page (columns shared by every panel; views are row-index vectors; caps of 1,000,000 rows and 64 MB per entry and 256 MB per page, then windowed and marked partial), typed selection contexts (`keys`, `filter`, `range`), the `LinkCoordinator` (the other panels' brushes ANDed; held rows hidden at once; every figure asked of the server again, debounced 150 ms, superseded requests aborted, one `{epoch, seq}` for the figures of a brush; the browser never adds a figure up), the `PageClock` (as-of `follow`, `fixed` or a date; "live only" for a table that cannot answer as-of) and the partial, thinned and stale marks. It reads the ViewModel's `interact` mapping and `asOf` as given. No drawing; nothing in the core imports it. The library budget is 41,000 bytes; `tests/elements/linked.test.mjs`.

**Linked and live, S1 prep (headless).** A filter leaf that cannot apply to a panel (a masked column, a field the panel's entry lacks) is dropped alone, for that panel, in its held rows and in its request, and listed in `filterFor(id).skipped`; it is never sent and never becomes zero rows (`pruneTree`). A brush by a masked field is refused at `publish`. A `keys` brush is resolved with the publisher's key columns. An entry whose Sutra says nothing follows the page clock (`follows(null)` is true, `resolve(entry, null)` is `follow`), and a past clock marks a table that cannot answer as-of "live only". The entry of a panel is the ViewModel's `PanelView.entry` (`NAMES.entry`); the host's `register(panel, {entry})` is used only when the field is absent. `FrameView.heldCount` is a number only when the frame holds every row of the entry. `fallback` is for the old options only: the Rachana painter never passes it. The old options call `selectIds`, `setFilterModel` and `onFilterModel` on the coordinator (channel = group) and it emits the old `ui.selection.<channel>` and `ui.filter.<channel>` topics outward from one place. The marks are the server's names (`MARK_NAMES`: partial, thinned, thinnedIn, thinnedOut, method, rule, cap, rowsSeen, cut, reason, why, order, read from the answer's `marks`), and the server's `cut` and `rule` are shown as given. `drishti-data-rdp`'s `toRdpFilter` is also the one converter of a neutral filter tree to the wire (budget 53,000 bytes).

**Linked and live, S1: panel views with the marks.** A view takes `options.linked`, a painter made by `linkedPainter({coordinator, ask, views})` from `drishti-linked` (the core never imports the library): each panel the view draws is registered with the page's coordinator with its `interact` as the ViewModel gives it (a panel that says nothing stays out), and its marks are drawn. The coordinator now reads `to` (the publisher's mode for one named target: filter, highlight or none) and `combine` (`single`: one brush in the group). Marks are corner pills in the title line in the fixed order stale, partial, thinned, as of, live only, each a real button whose popover takes focus, shows the server's own words (`cut`, `why`, `reason`, `rule`, as given) and closes on Esc with focus returned; the warn pills say their number ("Stale 4 min", "Partial 200,000 of 1,412,330"); at most two pills, then "+N"; at phone width they sit on their own line; a partial answer on a row-listing panel also gets the inline note "List shows the first 200,000 rows. Totals cover every row."; a panel becoming stale or partial is announced once, politely; the glyph is hidden from a screen reader and the word is the name, so colour is never alone. The four old options take the coordinator as an option: `linkGrid(grid, {channel, coordinator})`, a chart's `link: {channel, coordinator}`, `followFilters(bus, {channel, coordinator})` and the filter bar's `coordinator`; the old topics are emitted from the coordinator, once.

**Linked and live: gallery pages.** `drishti-linked`, `drishti-linked-brush` and `drishti-linked-chips` have their gallery pages (`linked-page`, `linked-brush`, `linked-chips`): one small page of a line, bars and a table over one coordinator, with brushing, the chip strip, the time strip and the marks, drawn from the answers of a stand-in server function (the playground test and the census cover them).

**Linked and live: the live-delta adapter** (`drishti-linked-live`, a lazy part of `drishti-linked`, 3.9.0). One `LiveDeltaAdapter` per streaming entry, fed by the server's live channel (`hello`, `snapshot`, `rows`, `resync`, `stale`, `gone`): row-level upserts (newer version wins) and removes are applied to the rows the frame holds, one frame write per paint; every aggregate panel is asked of the server again through the coordinator (new `LinkCoordinator.reask(entry)`), throttled to one ask a second, and nothing is ever summed in the browser. Paused (the page clock's pause) stops applying and asking and says "N updates waiting"; resuming applies what waited as one batch with one re-ask, or reads the snapshot again after an overflow. A gap in `seq` or a new epoch is a resync; the server's `staleSince` sets the stale mark; a page in the past closes the stream.

**Linked and live, S3: the time strip, and `drishti-linked` split.** *Split:* the brush and the chip strip (with the badges and the re-asking state) leave `drishti-linked` for two libraries, `drishti-linked-brush` and `drishti-linked-chips`, that a page loads only when a panel says `interact` (`linkedPainter` loads them, or takes them as `options.parts`); `drishti-linked` goes from 110,495 to about 66,500 bytes (budget 113,000 to 68,000; the S1 size was 52,351 before the coordinator took the selections, their undo and the per-panel effects of S2), the parts have their own budgets (32,000 and 23,000) and style sheets. The old exports `specOf`, `BrushModel`, `CANVAS_KINDS`, `PanelBrush`, `ChipStrip`, `describeContext` and `PanelState` are now those libraries'; `fieldLabel` stays in the core. *Time strip:* `asOfControl(doc, { strip: true })` is the same control with the words Live | Paused | Date, a scrubber read on release, Back to live, the past in amber with an icon and "figures are as of then; writes are off", step buttons instead of the scrubber on a phone, and keys (arrows step, Home earliest, End live); `announce: false` leaves the announcing to the page. `asof.changed` carries `paused` and `mode`; `PageClock.paused`, `pause()` and `onPause()`; `asOfWords(value)` ("6 Nov 2026") in drishti-values. The painter shows "Live only" (and Back to live) for a table that keeps no history in the past, dims a panel that is read again (`aria-busy`), and announces a clock change once with its counts. The sheet is the new `css/drishti_asof-strip.css`; budgets: drishti-app 70,000 to 74,000.

**Linked and live, S2: brushing, badges and the chip strip.** `linkedPainter` now also gives each panel its brush, its badge and the page its chip strip (options `strip`, `labels`, `brush`). *Brushing:* a range is dragged on a line or area (`brush: x`), a rectangle on a scatter (`brush: xy`), and marks are picked on bars, rows, slices and points; Shift, Ctrl or Meta adds; on a touch screen a tap picks and a second tap adds, a range is a long press then a drag with two handles, and a swipe is never a brush. Keys on every kind the brush reads (line, area, candlestick, waterfall, histogram, scatter, bars, donut, treemap, map, tables): arrows move, Space or Enter picks, Shift+arrows extend, Ctrl+Space adds, Esc clears this panel, Shift+Esc clears all; a status line says where the cursor is. Nothing is asked while a drag goes on; the brush is published on release (a key press at once) and every other panel's figures are asked of the server again (150 ms debounce, nothing added up in the browser). The default is "only the selected" (the Sutra's `interact.as` and `to` still say filter or highlight per target); picked marks carry a left bar and bold, the rest dim to 0.62 only when the brush highlights. Each panel says "Filtered by Week W10–W17, Team Data" (field labels; a button that moves focus to its chip), "Picked: ..." on the panel that holds the brush, and "Not filtered by Country (no such field)" or "Refused: Team (restricted field)" where it could not take a field; "re-asking…" shows while its figures come back (the old figure stays, dimmed, `aria-busy`, the panel keeps its height), and zero rows shows "No rows match" with Clear beside it (one undo step). *Chip strip:* one fixed row that exists only on a page whose panels say `interact`, never wrapping; each chip reads "Team is Data · from Cost by team" with its mode as a glyph and a word (filter, highlight, mixed), authored in the Sutra (there is no reader filter/highlight switch); its menu lists what the brush does to each panel (filtered, highlighted, left out, "not filtered (no such field)", "refused (restricted field)"); more chips than fit give "+N more"; Undo, Redo and Clear all are buttons (icons alone at phone width, named for a screen reader); the strip is one tab stop (`role="toolbar"`: arrows, Delete or Backspace removes and focus goes to the next chip, Enter opens the menu); Ctrl+Z and Ctrl+Y act outside an editor; one polite announcement per change with the server's count ("Team is Data: 2 panels filtered, 1,204 rows"; the count is the first row-listing panel's own `count`, never a sum). The coordinator gains `undo`, `redo`, `canUndo`, `canRedo`, `clearMany`, `effectsOf`, `effectOn`, `modeOf`, `panelsOf`, `panelInfo`, `onChange`, `onAsk`, `onAnswered` and `onSettled`; an answer may carry `count` and `highlighted` (labels of the panel's own marks). New modules: `drishti_brush.js` (the model, no DOM), `drishti_brush-ui.js`, `drishti_panel-state.js`, `drishti_chips.js`. The library budget is 113,000 bytes. Node tests `tests/elements/linked-s2.test.mjs`; browser checks `tests/test_elements_linked_brush_browser.py` (keyboard and mouse and touch brushing, the strip at phone width in one row, announcements, contrast in Simple and Simple dark).

**Two new themes, `simple` and `simple-dark`** (the look of the Rupaka studio mock-up: cool grey page, white panels, one blue accent, 1px hairlines, flat chrome, 8px panels). Each is one block of `css/drishti_tokens.css` and nothing else; the per-theme sheets (`themes/drishti-theme-simple.css`, `-simple-dark.css`) and the theme table are generated. Every text colour reads at 4.5:1 on its grounds (a small darkening of muted, ok and warn against the mock-up, and a dark label on the dark accent). Neither is the default (`terminal` stays).

**Elements owns theme switching.** `drishti-kernel` is the one place that puts a theme in force: `themes/drishti-theme-boot.js` (generated; a classic script a host includes in its `<head>`, no inline code) applies it before first paint, `setTheme` / `Drishti.theme.set` switches, keeps the pick in the browser, fires the one `drishti:theme` event (detail `{theme, scheme}`) and calls the ONE optional host hook `onThemeSaved(name)`; any element with `data-theme-choice` is a theme menu entry. One rule (`chooseTheme`): an explicit pick, else the host's preference (`data-user-theme`), else the browser's, else the host's default (`data-default-theme`), else the sheet's. Hosts delete their own apply/switch code and never write `data-theme`. The Shell takes its start theme from the same rule.

**One list of themes.** The build writes `elements/drishti-kernel/drishti_themes.json` (shipped as `themes/drishti-themes.json`, beside the per-theme sheets) (id, label, light or dark, menu order, the default) from the `@theme <id> "<label>" <position>` line before each theme block of the token sheet. Hosts read that file (the console's menu and allow-list, the server, the GenUI sample, the tests) instead of keeping a list of their own.

**New tokens.** `--d-series-1..8` (chart colours; `visualTheme` draws its palette with them when a theme defines all eight, otherwise it keeps the palette computed from the theme's colours, so no other theme's charts change); `--d-ok-tint`, `--d-warn-tint`, `--d-bad-tint` (a status chip's ground, by default 14% of the status colour in every theme); `--d-cmd-bg`, `--d-cmd-ink` (the command strip); `--d-swatch-simple-*`, `--d-swatch-simple-dark-*`. Swatch classes `dsh-sw-simple`, `dsh-sw-simple-dark` in `drishti-views-shell`.

The kernel bundle budget is 104,000 bytes and the core's 279,000 (policy: shipped size + 2%, rounded up to 1,000): the generated theme table carries two more themes (each theme repeats the whole token set) and the three tints, and the kernel carries the theme switch.

The contrast guard covers the two themes and checks the series (each at 3:1 on the surface and the page ground, no two alike) and the tints (status and accent text on its tint at 4.5:1). The nine old names still stay for one more release (their removal is not part of this release).

**Run compare (Vyuha ELM-025; a new lazy part, drishti-tree-compare, and `<drishti-spans-compare>`).** Two runs of spans side by side on one shared axis and window, row against row, aligned by a matching the host gives (`pairs: [{a, b, change}]`) or by span id (`matchById`). Each run keeps its own SpansModel with its times rebased to its own first start, so two nights line up; the window (zoom, pan) is one SpansModel's and the layout of a bar is SpansModel.layout, so nothing of a span's time, tone, figure or bar is computed twice; the spans component's bar drawing is now the exported `drawSpanBar` (and its row heights `SPAN_ROW_HEIGHTS`), used by both. A change is a word (same, changed, moved, added, removed, or the host's own, with `changeTones`) drawn by its tone (a band across the row, the bar's tone), its mark and its word; a restricted figure makes a restricted delta; spans no pair names are appended as added or removed, never dropped. Toolbar: Changes only (also the key `c`), previous and next change (`[` and `]`, or `p` and `n`), zoom, All; the legend counts the changes; the table of pairs sits under the drawing. Phone: the names narrow and the figures' columns shrink, the drawing scrolls and the page does not.

**The AG-UI codec, the turn reducer and the turn view (Vyuha ELM-026; a new lazy part, drishti-events-agui, and `<drishti-turn>`).** `decodeEvent`, `encodeEvent` and `AguiDecoder` (JSON, or a server-sent-events stream cut anywhere) read and write AG-UI's events (run, step, text message, tool call, state snapshot and delta, messages snapshot, custom, raw; any other type is kept as unknown and counted); `toMessage` and `fromMessage` put an event on the topic `agui.<thread>` as a message of kind agui with no seq and no stream, so nothing is replayed. `TurnReducer` keeps one turn: text per message, tool calls (arguments as they stream, then the result), steps, the run's status, and one state object that STATE_SNAPSHOT replaces and STATE_DELTA patches with JSON Patch (`applyPatch`, applied to a copy of that object only; a path through `__proto__`, `constructor` or `prototype` is refused and a failed patch changes nothing). What the stream says is provisional until the host calls `commit(stepRef)` when the journal step lands; after a reconnect `resume(committed)` shows the last committed step first, drops the drafts and ignores events for what is committed. `bindThreads` feeds the threads component's streaming API; `feedReducer` feeds the reducer from drishti-events. `TurnView` draws the turn (text only, Draft until committed, a draft never in a live region, an error as an alert, one Tab stop with the arrows). Recorded frames (tests/events/agui) replay to identical golden turns whatever the transport's chunking.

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

Elements is cut from ten bundles into a small kernel and independent libraries (53 in all, in nine layers) (the nine old names stay for this release as generated packs, and 3.8.0 removes them): a page loads only what it uses, a library requires only libraries of a lower layer, and nothing reaches into another library's `src/`. Behaviour is unchanged; each package below was proven by the move proof (the API surface, the declarations, the side effects, the sheets' bytes and the closure sizes of 3.6.0, recorded as fixtures) and by the whole suite. What a page pays, library by library, is in [docs/LIBRARIES.md](docs/LIBRARIES.md); how to move off the old names is in [docs/topics/installing.md](docs/topics/installing.md#moving-to-the-fine-libraries).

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

## 3.5.2 (2026-12-05, released in 3.6.0)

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

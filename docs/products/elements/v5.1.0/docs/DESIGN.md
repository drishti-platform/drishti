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
# Design

How Drishti Elements is built and the rules it keeps. How to use it is [Installing and using](topics/installing.md); every option and call is in the generated
[reference](API.md); the libraries and their sizes are in [LIBRARIES.md](LIBRARIES.md); every component is live in the gallery.

## 1. One implementation of each thing

An application that grows screen by screen collects a grid per screen, a chart wrapper per chart, a number formatter per file, each with its own
keyboard, accessibility, bugs and look. Drishti Elements is one implementation of each, in libraries that each have one job and that a page loads one by one,
and a guard that stops a second copy from growing beside them (sections 2 and 11).

## 2. The libraries

Elements is a small **kernel** and independent **libraries**. The list, with each library's layer, size and requirements, is generated from the
manifests in [LIBRARIES.md](LIBRARIES.md), and each library's calls are on its page under [api/](api/); this section says how they fit together.

**A library is the one unit.** A folder `elements/drishti-<name>/` with its modules under `src/`, **one entry** (`src/drishti_index.js`, the only door), one
bundled classic script, its own manifest (`drishti_library.json`), its own style sheet when it draws, its own byte budget, its `.d.ts` and its page in the
reference. There is no second kind of unit: what were lazy parts of a library (the shell, the approval panel, the sequence diagram, the inspector, the icon
set) are libraries that load when a page asks for them.

**Families.** A family shares a prefix; the first library of a family is the one to ask for.

| Family | What it holds |
|---|---|
| Foundation | the **kernel** (base path, element maker, events, theme tokens, dialogs and toasts, the Trusted Types policy for every HTML sink, the loader and the registry; it imports nothing), `values` (formats, parsing, the filter model, aggregation, restricted values, states, the as-of value), `visual` (tone and ramp colours, sparkline, Explain's drawing, the figure tile, the bullet bar), `keys`, `resize`, `app` (the shell, command line and palette, dock, as-of control, API client, route state, tour) and `icons` |
| Inputs | `inputs-core` (the everyday controls and `Select`), `-dates`, `-forms`, `-filters`, `-code` (the code editor over the vendored CodeMirror), `-approval`, `-more` (number input, slider, masked text, tags input, accordion, wizard) |
| Tables and grid | `tables` (a page's own tables without a grid), `grid-model` (the engine: columns, row models, pivot, selection, export; draws nothing, runs in Node and in a worker), `grid-view` (the look), `grid-columnar` and `grid-window` (row models for very large sets; the option `rowModel` picks the store, columnar by default for rows in the page, see USING "Where a grid's rows live"), `grid-live` (live sets) |
| Chart and maps | `chart-core`, `-kinds`, `-panels` (the painter's charts), `-vega`, `-report`, `maps` (projections, regions, the shape loader) and `chart-maps` |
| Tree, graph | `tree-core`, `-grid`, `-spans`, `-sequence`, `-decomposition`; `graph-core`, `graph-table` |
| Data, events | `data-core`, `data-rdp`; `events-core`, `-link`, `-inspector`, `-mock` |
| Views | `views-spec` (the contract: schema, validator, builders; no DOM), `views-core` (the painter, with the streaming of a screen: reserved places, panel by panel, see VIEWS "Streaming a screen"), `views-kinds`, and the page libraries `-shell`, `-pages`, `-overlays`, `-makers`, `-tabletools`, `-threads`, `-board`, `-dense` |
| Designer | `designer` |

**The direction.** Every library has a **layer**: 0 when it requires nothing, otherwise one more than the highest layer it requires, and it requires only
libraries of a lower layer, so the graph has no cycle. The kernel is the lowest; a **core**, a **model** or a **spec** library (`tree-core`, `grid-model`,
`views-spec`) names none of its own family's features. A library imports another only through that library's entry and only one it requires; nothing
reaches into another library's `src/`. A library that draws a choice draws it with `inputs-core`'s `Select`, so a chart, a graph or a tree requires
`inputs-core` and nothing larger. Nothing depends on a host: a library names no host route and needs no host page (section 4).

**How a library reaches a feature it does not name: the registry.** The kernel holds a registry of points. A feature library **provides** a name at a point
(`tree-grid` provides `grid` at `tree.layout`; `views-shell` provides `shell` at `views.part`; `inputs-dates` provides `DatePicker` at `inputs.widget`) when it
loads, and a core library **needs** the point and asks it by name (`need(point, name)`), so `tree-core` draws a grid layout when the page has loaded `tree-grid` and
says so in words when it has not. A library may also **use** a library of another family it loads on first use by name (`views-core` loads `chart-core` when a view
has a chart panel). `requires`, `uses`, `needs` and `provides` are all in the manifest, so the guard, the pack and the loader read the same facts; the loader's table
of providers is generated from them. `provide` and `need` are the kernel's; a host library uses the same registry.

**What a manifest holds.** `name`, `title`, `summary`, `entry`, `requires`, `uses`, `needs`, `provides`, the sheets (`css`), a vendored engine (`scripts`), run-time
folders (`assets`), worker files (`workers`), the custom elements it defines (`elements`), the byte `budget`, and the release it first shipped in (`since`) and
its `stability`. There is **no version field**: one Elements version covers every library (section 10). `elements/drishti_elements.json` is generated from the
manifests (a hand edit is a stale file); the build, the distribution, the pack, the declarations, the reference and the budget test read through one reader
(`tools/elements/manifest.py`).

**The old names.** The nine old library names were generated packs of the libraries that replaced them. They were removed in 4.0.0: a page names the fine libraries. [Installing and using](topics/installing.md#moving-to-the-fine-libraries) shows the scan that finds what to change.

**Loading.** A page names the kernel's bundle; `load('<library>')` adds every script of the closure at once (fetched together, run in dependency order) and the
sheets once each. A host of ES modules asks for module mode (`configure({ mode: 'module', styles: 'none' })`): `load` is then `import()` of the library's entry.
`pack` writes the closure of the libraries a host names as two files, and `--with-uses` adds what they may load by name.

**What keeps it so** (static checks in the gate, `tests/test_elements_modules.py`): the requirements are a DAG that respects the layers; an import crosses a library
only through its entry and only to a library it requires; no file names another library's internal path; every library a library names at run time is declared and
its registry points are listed; no API is taken from a global; the kernel imports nothing; nothing requires an old name; and the same function body is not written
twice. Each guard is shown to catch a planted violation. A minimal page per library (`gallery/drishti_minimal.html`) loads one library alone under the strict
Content-Security-Policy and checks what it did to the page.

### The spans component (drishti-tree-spans)

One component draws everything that is a row with a start and an end on a shared time axis. A span is `{id, parent, label, kind, start, end,
status, after, markers, values}`; the host's words (kind, status) are never named by the library, a status word becomes a tone through
`options.tones`. **One implementation, three modes by configuration:** `tree` (a trace: parents above their children), `gantt` (the same rows
plus dependencies, `after: [ids]`, drawn as links from the end of what a span waits for), `timeline` (the parents ignored: a flat list in start
order). A span with no end is open and grows to the clock's now (`options.now`, drawn again every `liveMs`). The engine (`SpansModel`) is pure:
the open state, the window (zoom, pan, reset), the cut line (and what was running at it), figures (an additive one sums the children when a parent
has none of its own; a non-additive one, marked with a lozenge, is never summed), `applyTransaction({add, update, remove})` for a live trace, the
layout of a window in pixels, and `table()`. The view (`Spans`, `<drishti-spans>`) draws a virtual treegrid of names (only the rows in view are
made), the axis as one SVG, the toolbar and a table of the same spans in a disclosure as the text alternative. Keys: arrows walk, Right and Left
open, close and go up, Enter selects, `+` and `-` zoom, `c` cuts at the span's start, `x` removes the cut, Shift+PageUp and Shift+PageDown pan; a
drag on the axis pans, a click puts the cut line, Ctrl+wheel zooms. A restricted label or figure is drawn by drishti-values' `maskChip` and written
as "Restricted (<word>)" in the table. Events: `select`, `openChanged`, `modeChanged`, `windowChanged`, `cutChanged` (DOM events
`drishti:spans-<name>`). Colours are tokens, positions go through CSSOM: nothing is inline, so a strict CSP holds. Run compare and the registered
views kind come after this (ELM-025, RCH-008).

### The sequence component (drishti-tree-sequence)

A sequence diagram of participants (lifelines) and events (an arrow from one to another, or on itself), as a library a page loads when it draws one:
`load('drishti-tree-sequence')` gives `Sequence`, `SequenceModel` and defines `<drishti-sequence>`. It shares spans' `spanTime` and
`axisTicks` (no second time parser). Words are the host's: `kinds` (`label`, the head `glyph`, and `opens` / `closes` which mark an activation
bar: never inferred from words) and `statuses` (`label`, `tone`, `line` solid / dashed / dotted, `end` arrow / cross / none): a status is drawn by
line style and end, never by colour alone, and survives forced colours. `axis: 'ordinal'` gives equal steps in time order (ties by input order);
`'time'` gives proportional time with a minimum gap of one row (the gutter then shows a break mark). `groups: 'folded'` makes participants of one
group one lifeline (a button head folds and unfolds it; events inside become self events counted in a badge). `layout()` returns only the lifelines
and rows in view, in both directions: 500 participants by 20,000 events are a screenful of nodes. The events are also a `role="list"` in time
order (each item focusable, named "<at> <from> to <to>: <label>, <status>"; a restricted label reads its words) and a table behind a toolbar
toggle, the critical ones first. Keys: Up and Down step, Home and End, Left and Right go to the other end's lifeline head, Enter selects (`select`
carries `{id, event, link}`), `C` the next critical event, `+` and `-` zoom, `T` the table. A live `applyTransaction` is applied at most every
`live.throttleMs`; a reader at the bottom follows, any other gets an "N new" button and no jump. Events: `select`, `axisChanged`, `groupChanged`,
`windowChanged` (DOM events `drishti:sequence-<name>`). Class prefix `dq-`.

**Tree: status chips, notices, children over a table** (drishti-tree-core). A node's status word (the node's `status` field, or `statusField`; the host's word) is drawn
as a chip beside its label in the tree grid, the org chart and the outline: the word is always shown, its tone comes from `statusTones` (a word not named is
muted), and a node without one has no chip (`nodeStatus`). `notices` is the card chrome's one polite status line (`setNotices` replaces them). `rdpChildren(source,
{parent, key?})` is a `loadChildren` over a Data Protocol table: children are the rows whose parent column holds the node's id (an exact set filter), the top
level (`.root()`) the rows whose parent column is blank; the source is passed in and drishti-tree-core imports nothing of the data libraries.

## 3. The rules every library keeps

- **No framework required.** Each component is a **web component** (`<drishti-grid>`, `<drishti-chart>`, ...) and a **plain JavaScript class** with the
  same options (`new Grid(el, options)`); React, Vue, Angular and Svelte use them as they use any custom element, and the kits of `drishti-kits` make them
  typed components there ([KITS.md](KITS.md)) without importing or shipping any framework.
- **Plain ES modules, no build step**, readable as served; one entry per library, its style sheet, a `.d.ts` and a bundle. The bundle is written by
  `python3 tools/elements/build.py` (offline, no npm): a classic script that registers the library on `window.Drishti.elements` and is a CommonJS module
  under Node. A stale bundle fails the checks.
- **Vendored, never a CDN.** Engines (ECharts, CodeMirror, Arrow JS) and map shapes live under `vendor/` with their licences, listed in
  `vendor/VENDOR.md`.
- **Files under 2,000 lines**; object-oriented, configuration-driven, one namespace on `window` (`Drishti.elements`).
- **The theme is CSS custom properties** from drishti-kernel's tokens ([Theming](topics/theming.md)); light and dark, three **densities** (comfortable,
  compact, terminal) shared by every component. Colours come from tokens only.
- **Accessibility is part of the component**: roles, names, keyboard, focus, announcements, contrast (WCAG 2.2 AA); every drawing has a table or text
  alternative; `prefers-reduced-motion` is honoured.
- **The browser computes no figure a server owns.** The grid's client-side aggregation exists for standalone use and is switched off with
  `clientAggregation: false`; every total is then the server's, and a non-additive measure (a ratio, a distinct count, a percentile) is never a sum.
- **One chrome**: the same toolbar, menus, status bar, Explain entry and export menu on the grid, the chart and the map.
- **No bespoke UI in a host**: an authoring screen is assembled from the libraries; a need they do not meet is met by extending a library.

## 4. A library names no host

Everything that belongs to the host is an option:

- **Where the libraries are.** The loader's default folder is the folder the core bundle was loaded from; an ES module import with no script tag calls
  `configure({ base })`. The map shapes are `vendor/echarts/maps/` beside the elements folder (option `mapsBase`).
- **Where the host's server is.** `configure({ endpoints: { live, changes, pivotPage, capabilities } })`; a component that needs an address it does not
  have is off and says so in words ([CONTRACTS.md](CONTRACTS.md)).
- **Libraries that live elsewhere.** `Drishti.elements.register(name, { bundle, requires, css, scripts, module, base })` adds a library to the loader, which
  orders and refuses it by the same rules as the manifest's (`module` is the host's own grouping: a host may allow only some modules).
  `python3 tools/elements/build.py --root DIR --manifest FILE --header FILE --elements DIR` bundles them.
- **Errors and headers.** The error shape is `{ code, detail }` with any code string; the as-of header's name is `asOfHeader`.
- **Explain.** An option `explain` supplies the answer; without it a component shows no Explain action.

## 5. The foundation: the kernel, values, visual, keys, resize and app

Formats (numbers, money, percentages, dates, durations, "3 min ago", with half-up rounding), the themes and the switch, the API client (cancellation,
retries, an error in words), a typed event bus, accessibility helpers (live region, focus trap, roving tab index), the one resize component, the keymap
(one registry, conflicts refused), dialogs, menus, toasts and popovers, the state kit (loading, empty, error, stale, restricted blocks), the restricted value and its chip, the notice slot, chips for list
attributes ("+N more"), the command palette, the dock, the CSV writer, typed number reading, and the loader that loads other libraries with their sheets and
engines once each.

**One restricted value.** A value the reader may not see is `{"$masked": true, "reason": "<word>"}`; the reason is optional. The host registers
the words of each reason (`registerMaskReasons`); no library names a reason, and a reason that is not registered draws the plain mask (the word
may be the host's internal name). `maskChip(doc, value, {compact, words})` is the only drawing of it, in every library: a pill of dots
(`aria-hidden`), `role="img"` with the label "Restricted: <words>" and the same words as the tooltip, drawn in the muted ink on the second
ground (4.5:1 in every theme), classes and tokens only, no style attribute. What is copied or exported is `maskText`, "Restricted (<reason
word>)" or "Restricted"; the value itself was never sent, so no figure can leak through a copy. A total over restricted members is restricted
(`aggregate`), with the reason when they share one. The state kit's fifth state, `restricted`, is the same words for a whole block. A component
never edits, sorts, filters or groups on what it cannot see; it says so in words.

**One key registry, one command line, one shell, one as-of value.** Every key a page binds is registered in `Keys` with its scope (dialog,
panel, screen, global) and area, so a clash is found when it is registered (it throws, naming both ids), the most specific scope wins and one
`list()` feeds the keys sheet and the palette. `CommandLine` takes the host's mnemonics (`{word, arg, title, go}`) and its own suggestions;
`AppShell` draws the frame from options (bar, sub-bar, link tabs, footer, notifications) and keeps the page's state in one query parameter
(`routeState`). A past view is one value, `"live"` or `{date?, instant?, position?}`, shown by one control and announced as one bus event,
`asof.changed`, whose `actionsDisabled` tells a screen to stop what writes; the host names the headers a call sends (`asOfHeaders`). None of
them names a product, a page or a mnemonic: the host's hooks do. A figure tile (`figure`) shows one value with its delta told in words.

**One notice slot.** The facts about a panel's whole scope ("Partial data: 2 of 5 answered", "As of 10:04") are `notices: [{id, text, tone?}]`
(tone: info, good, warn, bad). `NoticeSlot` is the one drawing: a polite status region in the card chrome, hidden when empty; a notice with a
new id, or new words under its id, is drawn in place and announced once; an unchanged notice is not touched. A library puts the slot's element
in its chrome and feeds it its panel's notices; it never draws its own line for the same thing.

**The guarded action** (drishti-inputs-forms, `guardedAction(options)`) is the one way to change something that matters. A modal dialog shows a
preview (each change, with what it blocks), takes the fields the action needs (a `Form` from a schema), asks for a reason (`required`,
`optional` or `none`), can ask for a typed word before the main action (`typedConfirm`), and expires (`expiresAt`: after it every action
is refused and the dialog says so). The answer is one value: `{ok, action, values, reason, hash, result}`, or `{ok: false, why:
'cancelled' | 'expired'}`. The `hash` is an opaque string the host gives with the preview and the dialog returns unchanged, so the host can
tell that what was approved is what was shown. The actions are named (the first is the main one); `fourEyes` makes the main action file a
proposal. A `Form` takes named submit actions too (`submits: [{id, label, tone?, primary?}]`: `onSubmit(values, id)`, the `submitted`
event and a proposal carry the id). Nothing here knows what is being changed.

**The approval panel** (drishti-inputs-approval: `load('drishti-inputs-approval')` gives `ApprovalPanel`) is the page a person reads before
deciding on a proposed change; `GuardedAction` is the proposer's side. In the order a screen reader should hear it (and so the DOM has it): the subject
and the deadline; the fields to check (each `risky` path with its value, in the warn tone and with the word "Check"; a path that is not in the request
says "not in the request"); the whole payload as a read-only tree; context cells; the hash in full, monospace, with a Copy button; the earlier approvals
(a void one struck through and suffixed "void: <reason>"); the reason; the actions. **The hash sent is the hash shown:** `decide({decision, hash, reason,
amended})` gets `panel.shownHash`, a field set only where the hash text is written, and the hash is an opaque string given by the host (as in the guarded
action). Edit is offered when the request carries a `schema` and the host gave `check(amended)`: a `Form` on the schema, then the host re-hashes the
amendment, the shown hash is replaced, every earlier approval reads "void: amended" on screen only (the server's answer is the truth), the amendment is
shown as `changes()` rows and a `CodeDiff`, the words "You edited this request: another person must approve it" appear, and the editor's own main action
(the first) stays disabled unless the request says `mayApproveOwnEdit`. A `decide` that fails as stale (`err.stale`, or `err.code === staleCode`) disables
the actions and asks for a reload (the Reload button emits `stale`); a passed deadline disables them. Keys (scope `panel`, so never while typing): the first
letter of an action when unique, `E` edit, `J` and `K` emit `next` and `previous`; `keys: true` uses the panel's own registry, a host's registry lists them in
its KeysSheet. Events: `decided`, `stale`, `edited`, `cancelled`, `next`, `previous`. Class prefix `di-approval`.

**Editor languages** (drishti-inputs-code). `MODES` is the frozen table of the built-in languages (rachana, yaml, json, python, javascript, html, text); a host's
own language is added with `registerMode(name, {cm, ours | vendor, label})` and read with `modes()`; `tokens()`, the editor and the diff view read both. A
built-in name cannot be taken. The library knows no host language: a policy language is the documented example of `registerMode` (see its JSDoc), shipped
nowhere. The JSON mode (`jsonMode()`: property, string, number, atom, bracket, error) with `CodeEditorOptions.jsonSchema` completes the property names valid at
the cursor's path (the schema's `description` as the detail, those already present left out) and enum values after a colon, and lints, when the host gave no
`lint`, a parse error and then `type`, `required`, `enum` and `additionalProperties: false`, each with its line. The schema words read are `type`, `properties`,
`required`, `enum`, `items`, `additionalProperties`, `description` and a local `$ref` (`#/$defs/name`); anything else is ignored and a remote `$ref` is never fetched.

**Forms: conditions and restricted values** (drishti-inputs-forms). A field's `when` is checked for its shape when the schema is read (`conditionProblems`): an unknown
test, a missing field name or a field that is not in the form is listed at the top of the form by field and reason, and the field stays shown, never silently
hidden. A field whose value is restricted is drawn as the one restricted chip (`maskChip`, with its words), never an input; it is left out of `getValue()`, of
`changes()` and of validation, and `change()` refuses it.

**Form association** (drishti-inputs-core's element class, every inputs library). The value inputs are form-associated elements:
`<drishti-number>`, `<drishti-slider>`, `<drishti-masked>`, `<drishti-tags>`, `<drishti-select>`, `<drishti-multiselect>`, `<drishti-combobox>`,
`<drishti-switch>`, `<drishti-tree-picker>`, `<drishti-date>`, `<drishti-date-range>`, `<drishti-time>` and `<drishti-datetime>` (not the file
drop, the code editor, the form or the filter bar, which are not one value). A surrounding `<form>` submits each under its `name`, a reset
puts back the value the element started with (and clears a refusal), a disabled fieldset turns it off (the component's `setDisabled`, or its
native controls), and `checkValidity()` is answered by the component. One rule says what is submitted: a component's own `formValue()`
(the number as plain digits, a slider's range as `low,high`, the masked text or its characters alone, one entry per tag), else `formEntry`
of its value (a list is one entry per item, a picked option its value, a date range `from/to`, a switch that is on `on`, nothing is not
submitted). Validity is the component's `validity()`, else its own refusal in words (a holiday typed in a date picker), else required and
empty. All of it is kept in step on every change.

**More controls** (drishti-inputs-more). Each follows its WAI-ARIA pattern: spin button, slider and multi-thumb slider, text box with a described shape, a list of tags
with remove buttons and a combobox for suggestions, accordion, and a wizard whose steps are an ordered list with `aria-current="step"`. Their
rules (a number on its step without binary drift, a mask over typed text with the caret kept, tags by the rules, a wizard's open steps) live
in `drishti_more-model.js` and are tested without a page. A number typed is read by `parseNumberText` and written by `formatNumber`
(drishti-values), the one home of both.

**Inert content and the past view** (drishti-views-core). The inert renderer (`<drishti-inert>`, `inertContent`, `markupNodes(doc, text, {inert:
true})`) is the one drawing for words from an untrusted source: nodes only, a link as words and a target in text, an image a placeholder,
hidden characters as visible tokens, a length cap; nothing it draws can run or load. A view that follows an as-of bus has the historical
state beside the frozen one: marked, read only when the value says so, a write refused with the `blocked` event.

## 6. The grid

**Three layouts of one component**, chosen with `layout` (they share the grid, the pivot model, the menus, the status bar and Explain):

| `layout` | Arrangement | Best at |
|---|---|---|
| `'wells'` | one line above the grid: Rows, Columns and Filters as chips, the measures as Values, a field picker behind each well | a pivot on a page among other things |
| `'panel'` | Build (the wells as lists, pivot mode, subtotal and grand-total switches, deferred update) and Fields (search, hierarchies, folders), closing to a rail | building and changing pivots all day |
| `'terminal'` | a command line, compact wells, a dense grid, Explain in a split pane below, function keys at the foot | the keyboard |

**Server-side rows II (drishti-grid-server).** The `server-blocks` row model extends `ServerRowModel`: every block is a frame (an Arrow answer as it came, a JSON answer as one made from its rows) drawn through its row views; a level the source says is small (`fullBelow`, default 2,000 rows) is read whole and sorted here, a leaf level read unfiltered is also filtered here, and any other level is asked again; select-all is "all except these ids" so unloaded rows count; `applyTransaction` changes loaded blocks only; `members(colId)` is asked of the source (`rdpSource.members`, the Data Protocol's `distinct`). `serverSideSource` is the binding to Drishti's `/api/v1/pivot/blocks` (JSON or Arrow).

**Lazy parts of the grid.** A feature that not every page uses is a library of its own: the grid asks for it through the registry (`need('grid.formula', 'formula')`), the manifest says which library provides the point, and a page that never touches the feature never loads it. A part is a new library when it is big or optional (charts, detail, formula, words), and a part of an existing one when it shares its code (PDF and print live in `drishti-grid-export` beside the workbook, and both read the one table `toTable()` gives and one pagination). The grid works while a part loads: a calculated column is drawn blank until `drishti-grid-formula` has attached its getters, then the grid draws again.

**Arithmetic, never valuation.** A formula is parsed and evaluated by a small parser of its own (no `eval`, no `Function`): it can reach only the columns of its row, another row by its id and a column's values over the rows that pass the filters. An error is a value (`#DIV/0!`, `#NAME?`, `#CYCLE!`), so one bad cell never stops a grid drawing. A column function refuses a server's non-additive figure, as the status bar does. The grid prices nothing.

**One table, three outputs.** CSV, Excel, PDF and print all read `toTable()`: the columns and rows as shown, with the group and total rows marked bold and the level of each. A PDF is written by the grid (PDF 1.4, the standard fonts): there is no library and no server.

**Words and direction.** Labels are said through the kernel's words hook, keyed by their English text (gettext style), so no label needs an id invented for it and English is the fallback; a guard test keeps the word table equal to the labels in the sources. A sentence built from values (a count, a sort or filter announcement, an error) is one entry with places (`tg('Saved {n} changes', { n })`), never English pieces joined around a value; a guard test refuses a joined one. A right-to-left grid swaps the side a pinned column sticks to and the side a handle sits on, counts `scrollLeft` from the right, and lets the browser's `direction` flow the cells; the rest is the grid's own CSS under `.dg-rtl`.

**Features.** Virtual rows and columns (millions of rows); server-side rows in windows with prefetch and cancellation; column pinning, reorder, resize,
autosize, groups, header menus; multi-column sort, Excel-style filters and a quick filter; tree data and grouping; cell ranges with a status bar (count,
sum, average, min, max, and a warning when a range mixes measures or sums a non-additive one); copy and paste; editing with validation, undo and four
eyes; conditional formatting; a context menu extendable by the host; CSV and Excel export from the browser; the keyboard of a grid with `role="grid"` or
`treegrid` and virtual `aria-rowcount`.

**The pivot.** A pivot is a view: `rows`, `columns` (dimensions, in order), `values` (a measure with its aggregation), `filters` (members, and value
filters such as "greater than" or "top 5 by"), `totals`, `expanded`. The grid draws row groups opened lazily, pivot result columns with collapsible
column groups, totals and subtotals in the server's order, a grand total row and column, `≈` beside an approximate figure and `◆` on a non-additive
measure. Two row models: **server-side** (the grid sends the view and the window it needs and the server answers rows in display order with every total
computed: non-additive measures are right at every level) and **client-side** (rows in memory, built-in aggregations sum, count, average, min, max, first,
last, distinct count and the host's registered functions; a measure marked `aggregate: 'server'` shows no client total).

**Wide and tall as the page needs.** A column with `flex` takes a share of the width the other columns leave (within its `minWidth` and `maxWidth`),
and follows the element's width; a person who drags its edge gives it a width of its own. A column with `wrap` breaks its words and its row grows to
fit, measured from the drawn text for the rows in view only (a long table stays virtual: the scrolled height settles as rows are measured).
`autoHeight` (true, or the most rows to show before it scrolls; default 40) makes the element as tall as its rows, wrapped rows counted at their own
height. A column with `link` draws its text as an anchor (an address with `{FIELD}` placeholders, or a function of the row; only http, https, mailto and
relative addresses are drawn as links), and a column with `chips` draws it as a chip whose tone follows the value.

**A restricted column.** A column with `restricted` (true, or the reason word the host registered) is every cell the one restricted chip. It is never
sorted, filtered, grouped, pivoted or summed: a try (a header click, a menu, a drop in a well, `setSortModel`, `setFilterModel`, `setRowGroups`) drops that
part of the request and says why in words ("Cannot sort by Amount: it is restricted for you (no entitlement to this desk)."), on the `refused` event
and in the grid's status line. A restricted member in a pivot is one label, "Restricted (<reason word>)".

**The live-set mode.** `LiveSetGrid` draws a live result set of a server (a blotter, a form or query result): the snapshot, then the changes the server
streams, ticking cells, a record panel beside the grid and the person's tray. It decides nothing: rights, masks, versions and four eyes are the server's.
`rdpLiveSet(source)` (drishti-data-rdp) gives it the snapshot, the keyed patches and the resync of a Data Protocol table from the one client below.

**The Data Protocol client.** `rdpSource({base, table})` (drishti-data-rdp) is the one client of the Rachana Data Protocol v1 and a data source like the others:
the grid's block request goes out as a query document (`toRdpFilter` writes the filter model as the protocol's filter tree, never text; sort, one level of
grouping and offset windows are pushed down where the table's `can` says so, a table without offset is paged by its cursors), and the answer's rows come
back with their restricted values. It reads the host's base document and registers its mask reasons, so every component says why a value is restricted;
it refuses a sort, filter or group on a restricted column in words before it asks; it keeps each answer's notices (`notices()`, `onNotices`; the
protocol's `muted` and `ok` tones are `info` and `good`); an `asOf` reading says it is historical and is never followed or written; `subscribe` follows
the keyed patches in order of `seq` and ends with a resync on a gap, another epoch or a missed message; `write` sends a change with its id (a ULID).
Rows are JSON (columnar or objects); Arrow tables are read by `arrowSource`, and the in-process bridge is a host's.

## 7. The chart and maps

**One engine-neutral spec above ECharts**; nothing in a spec names the engine:

```json
{ "kind": "line", "title": "Daily P&L", "data": { "source": "/data/pnl.json" },
  "x": { "field": "date", "type": "time" }, "y": { "format": "money" },
  "series": [{ "field": "hypothetical" }, { "field": "limit", "negate": true, "style": "dashed", "tone": "bad" }],
  "legend": "bottom", "zoom": { "window": [150, 250] }, "onClick": "explain", "export": ["png", "svg", "csv"], "a11y": { "table": true } }
```

Every chart gets the theme and density, drishti-values' formats on axes and tooltips, a crosshair tooltip, legend toggles, click to Explain, export (PNG at
2x, SVG, CSV, the spec), a **data-table alternative** and the grid's card chrome and status line. **Kinds**: line, area, bar (grouped, stacked,
horizontal), scatter, bubble, heatmap (sequential and diverging), waterfall, candlestick, histogram, box plot, treemap, sankey, graph, gauge,
sparkline, calendar, map, segmented, matrix, lollipop, 3D trace. A kind is a module that turns the spec into engine options; a domain library registers its own (`registerKind`) and it appears
in the gallery like the general ones.

**Maps.** `kind: "map"`: the world, then a country's first-level regions (US states and DC, Canadian provinces and territories, and every country with a
file), from the vendored Natural Earth shapes (`world-countries.json` at 1:110m, `world-points.json` for countries too small for that scale,
`regions/<ISO3>.json` at 1:10m simplified; public domain). A country's regions load when first opened and stay cached; nothing comes from a map service.
Codes are ISO 3166 (alpha-3 for countries, 3166-2 for regions). Projections: Equal Earth for the world, Albers for the USA (with Alaska and Hawaii
insets) and Canada, a conic fitted to the country otherwise. The grouping of countries into sub-regions and continents is one table,
`data/world-regions.yaml`, which a host's server may read too.

**Vega-Lite** is translated into the spec (`fromVegaLite`) and drawn by the chart; Vega itself is not drawn: one drawing engine.

**More kinds and options**, each with its gallery page and Node tests; a domain library builds on them and draws nothing itself:

| Capability | Spec | For example |
|---|---|---|
| Heatmap **tracks** | `tracks: [{axis: 'x'\|'y', title, values \| field, type, tones, scale}]`, `trackSize` | a limit's status over desks, a region beside each row |
| Heatmap **category cells** | `value: {field, type: 'category', tones, order}`; `x.domain` (every column, an empty one too), `x.labels: false` | a status matrix (within, warning, breach) |
| Heatmap **overview strip** | `zoom: true` or `{window: [first, last]}`: a window over the columns, the tracks move with it | a wide date-by-row matrix on a phone |
| Scatter **segments** | `segments: {values: [{name, from, to}], tones}`: one value axis of named segments, alternate bands and tones | sessions of a trading day |
| Scatter **top labels** | `labelTop: {field, n}`: the tallest point of the top members named | the largest moves of the day |
| Scatter **surface** | `surface: {rows: [{x, y, value}], cell, scale}`: the server's grid of values under the points | a cost surface under the points |
| **Interval marks** | a series `interval: {low?, high?, label?}` (field names): a stem and a cap at each bound the row gives, on a line, area or bar (not stacked: `notes` says so). A bound is the one row's own: a point of several folded rows has none, a bound on one side is drawn on that side only. The words stay in the tooltip (`0.8% (≤ 2.1%)`, the `label` first inside the brackets), the labels and the data table (`<series> low`, `<series> high`) | a VaR with its upper bound, a forecast's band |
| **Rectangle brush** | `brush: 'rect'`: the points inside are selected, told to the link's channel; event `brushed` {box, ids} | picking points on a scatter, a linked grid follows |
| **Frames** | `frames: {field, play, interval, mode: 'only'\|'upto', at, label, playText}`: a slider and Play (none with reduced motion); `setFrame`, `frame`, `play`, `pause`; event `frameChanged` | stepping the dates of a history |
| Box plot from the server's figures | `boxes: {low, q1, median, q3, high, n}` (field names; nothing computed in the page) | quantiles computed by a server |
| `segmented` kind | `x`, `y`, `segments: [{name, from, to}]`, `thresholds: [{value, label, tone}]` (the first colours the points past it), `labelTop` | moves through a day by session |
| `matrix` kind | `x: {field, domain}`, `y: {field, domain}`, `value: {field, tones, order}`, `tracks`: category cells in the given order, every column kept, the overview strip past 150 columns | a status matrix by row and day |
| `lollipop` kind | `x`, `y`, `colour` (a category's tones or a number's ramp with `legend` words), `length`, `bands` | events along a year |
| `trace3d` kind | `x`, `y`, `z`, `order`, `colour`, `selected`, `turn` (none with reduced motion), `fallback: 'flat'\|'table'`: points joined in order on the vendored ECharts GL, loaded on first use; where WebGL is off, drawn flat or its table shown | a path or a trajectory |
| drishti-app **`Tour`** | marks `data-tour-say`, `data-tour-steps`, controls `data-tour="back\|at\|next"`; `go`, `next`, `back`, `destroy` | a guided first visit of any board |

### The graph (drishti-graph-core): what a host knows

A graph shows what it was given and never computes what the host knows better. A folded group shows the host's count (`groupCounts`) when the
members are not all loaded, else the members loaded. A path the host computed is given whole (`showPath`) and drawn as a found path is; marks
are rings (`highlight`), dimming the rest only when asked. The toolbar is above the canvas, over it or absent (`toolbar`); every action of it is
an API call. A restricted label (`{"$masked": true}`) is kept as given: the canvas and the export read "Restricted", the inspector and the
tooltip draw drishti-values' chip.

**Edge words** (`edgeTypes`, an edge's `status` or `type`): the host's words, each with a label, a tone, a line (solid, dashed, dotted) and an end (arrow,
cross, none); the line and the end are the meaning, the tone only a help, so a forced-colours page reads the same. The legend lists the words in use
with their count, the tables and the exports name them, the SVG keeps the dash and the cross; `flow` runs a dash while the view animates and fewer
than 500 such edges are drawn (never under reduced motion). **A picture that is a sample** says so: `caption: {hidden}` (the host's own count of the
edges it did not send; the graph never counts what it was not sent), and `expandAround` (the Expand around button, Shift+E, the `expand` option) adds
what the host sent and takes its `hidden`. **A diff** is the host's: `diff({added, removed, changed})` draws added items (+), removed ones ghosted (−)
and changed ones (~) with their fields, counts them in the legend and lists them in a Changes table; `clearDiff` takes exactly what the diff added
away. **A large graph** (3,000 nodes plus edges, `layoutWorker`) is laid out in a module worker with the same functions, so the same seed gives the same
picture; a page whose policy forbids workers (`worker-src 'self'` is needed) lays it out on the page. Notices (`notices`, `setNotices`) are one status
line under the canvas, read once, here and on the chart and grid cards.

## 8. The events libraries

One event model for the page, its tabs and a server; the one home of every connection to a server: outside the events libraries no library
constructs a `WebSocket`, an `EventSource`, a `BroadcastChannel` or a `SharedWorker`, and what it replaced (the data library's live client, the grid
sink, the feed monitor, the core's selection constant) is gone with no alias (guards in `tests/test_elements_guards.py`). It names no host:
its files, the gallery's Eventing pages and the conformance vectors carry no host's routes, settings keys, header names, error codes or
vocabulary (a guard too). The wire protocol is [CONTRACTS.md](CONTRACTS.md#the-events-contract-the-events-libraries-protocol-version-1); how to use it
is [EVENTS.md](EVENTS.md). It is plain ES modules in `drishti-events-core` (the page and its tabs) and `drishti-events-link` (a server); two more are libraries a page loads only when it needs them: the inspector (`load('drishti-events-inspector')`) and the mock server (`drishti-events-mock`: demos and tests,
never needed in production); the shared hub's worker (`drishti_events-worker.js`) is a file the hub starts by address.

### Reconnect and back-off

A dropped connection is opened again after an exponential back-off with full jitter (500 ms growing to 30 s; a server's advice in `bye` or
SSE's `retry:` is a floor), at once when the browser comes back online or the tab becomes visible, and never in a hot loop: a refusal that
trying again cannot cure (bad address, version, forbidden) stops in the state `refused` with the reason in words.

### Heartbeats

Any frame is a sign of life. With none for `heartbeatMs` (the server's figure from `welcome`, else 45 s; the watchdog allows 1.5 times) the
connection is taken as dead and opened again. On a WebSocket the client pings every third of that and the pong carries the server's time, which
gives the round-trip time and the clock offset used for latency (Metrics, below). On SSE the server sends a comment line;
an `EventSource` cannot see comment lines, so over it the watch is on only when `heartbeatMs` is given. Raw mode's watch is `heartbeatMs` itself.

### Resume and replay

A server numbers the messages of each **stream** with `seq` and names the stream's incarnation with an `epoch`. The client keeps the last
`seq` of each stream it hears (bounded: 5,000 streams, least recently heard forgotten) and, when it subscribes again after a reconnect, says
where it was. The server answers `recovered: true` and sends what was missed, or `recovered: false` (too long ago, or a new epoch): the
subscription then enters `recovering`, a `resync` notice is delivered (`byKind({ resync })`, or `m.kind === 'resync'`), retained values are
asked for when the subscription wants them, and the page shows the state again from the truth.

### Once only, and in order

- **Inbound.** Within a stream a message whose `seq` is not above the last one delivered is a repeat and is dropped; messages with no `seq` are
  deduplicated by `id` in a window of the last 2,048 ids. Order within a stream is the server's; nothing is promised across streams.
- **Outbound.** Every publish carries an id made in the page (sortable by time, random per tab). The client sends it again until acknowledged;
  the server ignores an id it has seen ([CONTRACTS.md](CONTRACTS.md)). Together: at-least-once delivery with idempotent receipt, which is exactly-once in
  effect for as long as the server remembers ids.
- A page's own publishes to one topic leave in the order they were made, including across a reconnect and a flush of the queue.

### Gaps

A `seq` that jumps is a gap. The messages after it are held (at most 5,000 per stream, at most `gapWaitMs`, default 2 s) while the client asks
the server to `replay` the missing range; when they arrive everything is delivered in order. If they cannot be had the held messages are
delivered, the gap is published on `$events.gap` with the range, and the subscription resyncs. The **feed monitor** is this same sequencer
seen from outside: `subscription.stats` (received, gaps, missed, repeats, stale) and the status badge's "Missed 3 updates" come from it.
`staleMs` on a subscription says how long silence is normal.

### Backpressure, conflation and frames

Messages can arrive faster than a page can draw. Between arrival and the listener each subscription has a small pipeline:

1. **Conflate** by key: a later message replaces an earlier undelivered one with the same key (a price tick per symbol). For grid transactions
   the rule is the grid's (an add then an update is an add of the new row, an add then a remove is nothing).
2. **Hold** in a bounded buffer; the overflow rule is the subscription's, and every message dropped is counted and recorded with its reason.
3. **Deliver** now, once per animation frame, or at most every `everyMs`, optionally as one array. A hidden tab has no animation frames: the
   pipeline then delivers on a one-second timer and keeps conflating, so memory stays bounded and the page is right when shown again.

`subscription.toGrid(grid)` is this pipeline ending in `queueChanges`, with at most one batch in flight.

Toward the server: a subscription may ask the server to conflate before the wire (`conflate` in `sub`, where the server can), publishing
pauses while the socket's `bufferedAmount` is above 1 MB, and a server that had to drop for a slow client says so with `gap`.

### The offline queue

Every publish to a server waits in the queue until the server acknowledges it, so one made while the connection is down is held and sent,
in order, when it is back. A page takes back a reload's leftovers when it persists (`outbox: { persist: true }`, a `store`, or
`outbox: { restore: true }`); they go before the page's own.

| | Default | |
|---|---|---|
| where | memory | `queue: 'persist'` on a publish, or `outbox: { persist: true }`, keeps it in IndexedDB so it survives a reload |
| bounds | 1,000 messages, 1 MB, 24 hours | past them a publish rejects in words (`outbox: { overflow: 'drop-oldest' }` to drop instead) |
| flush | after `welcome`, in order, each acknowledged before it is removed | one tab flushes at a time (a Web Lock), so tabs never send a queued message twice |
| requests | never queued across a reload | a request fails on its timeout; the asker is gone after a reload |

Persistence is off by default because the payloads rest on the person's disk (What is kept, below). Where IndexedDB is not to be had (some private
windows) the queue is memory and `events.metrics().outbox.persisted` says `false`.

### Memory bounds

Every store has a ceiling and a counter: undelivered messages per subscription (10,000), held messages per gap (5,000), streams remembered
(5,000), ids for duplicates (2,048), the queue (1,000 and 1 MB), the recorder (5,000 headers), pending requests (1,000), frame size (1 MB;
larger frames are dropped as `too-large`). `limits` changes any of them; memory is bounded by them, whatever the server sends.

### One connection for all tabs (the shared hub)

`connect(url, { share: true })`: the application's tabs share one server connection, which matters most for Server-Sent Events over HTTP/1.1,
where a browser opens six connections to a site and no more.

1. A `SharedWorker` holds the connection, parses and deduplicates off the page's thread, and posts each tab what its subscriptions want;
   each tab keeps its own pipeline (conflation, frames, buffers) and its own unacknowledged publishes (sent again, same ids, when the hub
   changes). A subscription held by several tabs is one subscription to the server; a tab that joins late is given the retained values.
2. Where there is no `SharedWorker`, the tab holding a Web Lock is the leader and relays over a `BroadcastChannel`; when it closes the next
   tab takes over and resumes by sequence from the positions the tabs report (raw mode: from the server's event id they last heard).
3. Otherwise each tab connects for itself.

The worker is its own file (`drishti_events-worker.js`), same origin, no blob and no `eval`. The tabs must belong to one signed-in person:
the `namespace` (Tabs, frames and origins, below) keeps two people's tabs apart.

### The page's life

On `pagehide` and `freeze` the connection is closed cleanly (the page stays eligible for the browser's back-forward cache) and on `pageshow`
and `resume` it is opened and resumed. A tab hidden for longer than `idleCloseMs` (off by default) gives its subscriptions back and takes
them again when shown.

### Who is connecting

`auth` is one function, asked before every connect and before a token runs out:

```js
connect(url, { auth: async ({ reason, status }) => ({ token, expiresAt }) });   // reason: 'connect' | 'expiring' | 'refused'
```

| Transport | How the token travels |
|---|---|
| `fetch` (SSE) | the `Authorization: Bearer` header; any `headers` (an object or a function) |
| WebSocket, `wsAuth: 'hello'` (default) | in the first frame; the server closes a socket that has not said hello within a few seconds |
| WebSocket, `wsAuth: 'subprotocol'` | as a second sub-protocol, `bearer.<token, base64url>`, for a gateway that must decide at the handshake |
| WebSocket or `EventSource`, `wsAuth: 'cookie'` | the site's cookie; the server must check `Origin` |

**Refresh.** A minute before `expiresAt` the client asks `auth` again and hands the new token to the open connection (an `auth` frame on a
WebSocket; on `fetch` a new stream is opened and resumed before the old one is closed, with duplicates dropped by sequence), so a session
outlives its tokens without a gap. A refusal asks `auth` once with `reason: 'refused'`; a second refusal is the state `refused`, never a loop.

### No secrets in addresses

`connect` refuses an address whose query names a secret (`token`, `access_token`, `jwt`, `key`, `apikey`, `secret`, `password`, `auth`,
`signature`) and says how to send it instead. The resume position travels in a header (`fetch`) or the `lastEventId` parameter
(`EventSource`); it is a position, not a secret. Tokens are never logged, recorded, shown in the inspector or written to the queue.

### Tabs, frames and origins

- `BroadcastChannel`, `SharedWorker` and Web Locks are same-origin by the browser's rule. On top of that the channel's name carries the
  `namespace` the host gives (an opaque string that differs per application and per signed-in person), so a second person signed in on the
  same origin shares nothing. With `share` on and no namespace, `connect` refuses, in words.
- Every message from another tab is checked before use: protocol version, envelope shape, topic grammar, size. It is data, never code or HTML.
- Only topics routed to `tabs` leave the page; `$` topics never do.

### Content-Security-Policy

No `eval`, no `new Function`, no inline script or style, no blob or data workers, nothing from another origin. A page needs `connect-src`
for its server and `worker-src 'self'` for the shared hub. The library's browser tests run under a strict policy.

### What is kept, and for how long

The queue's persisted messages are the page's own publishes; persistence is opt-in, bounded and aged (24 hours), and `events.signOut()`
clears the queue, forgets the stream positions and tells the person's other tabs to do the same. The recorder keeps headers only unless a
developer turns payloads on, and lives in memory.

### Hostile input

Topics, kinds and sizes are validated on the way in; maps are `Map`s (no prototype tricks); a frame that is not JSON, is too large, or names
an unknown type is dropped and counted; nothing received is ever put into the page as HTML by the library (the inspector draws text).

### States

```
idle ──► connecting ──► open ──► closed
              ▲           │
              │           ▼
           reconnecting ◄─┘        offline (the browser says so; waits for "online")
                                   refused (trying again cannot help; says why)
```

Each change is a message on `$events.state`: `{ state, was, attempt, waitMs, reason, transport, shared, resumed }`. Subscriptions have their
own (`pending`, `active`, `recovering`, `refused`, `closed`) on `$events.subscription`.

`statusBadge(el, events)` draws the state with drishti-values' state kit: "Live", "Reconnecting in 4 s" with a **Reconnect now** button,
"Offline: 3 changes waiting", "Missed 12 updates" with **Refresh**. It is a `role="status"` region that announces changes of state, never
each message.

### Metrics

`events.metrics()` answers one plain object, also published on `$events.metrics`:

| Group | Figures |
|---|---|
| connection | state, transport, connects, reconnects, time connected, round trip (last, p50, p99), clock offset |
| in | messages and bytes (total, per second over 1 s and 10 s), per topic pattern; delivery latency (publisher's time to listener, p50, p99); listener time (p99, the slowest pattern) |
| out | publishes, acknowledged, retried, failed; acknowledgement time; requests (sent, answered, timed out) |
| drops | by reason: `duplicate`, `conflated`, `overflow`, `invalid`, `filtered`, `too-large`, `expired`, `unrouted`, `gap` |
| stores | undelivered, held for gaps, the queue (count, bytes, persisted), pending requests, recorder |

Histograms are fixed log-scale buckets (no dependency, constant memory). `onMetrics` hands the object to a host's own telemetry.

### The inspector

`events.inspect()` opens the inspector in a drawer at the page's side (or `events.inspect(el)` in a page's own element, a dock's panel for one); the command palette has
"Open the events inspector". It is assembled from the libraries (the message list is a grid, the filter an inputs field, the
answer of "why" is drishti-visual's Explain drawing) and loads only when opened.

- **Messages**: time, direction, scope, topic, kind, seq, size, latency, and what happened (delivered to 2, conflated, dropped: why); a
  filter: a topic pattern when it has `*` or `>`, otherwise words in the topic, kind or outcome; pause and resume; the message opened as JSON (its payload when the recorder keeps payloads).
- **Subscriptions**: pattern, scopes, state and counts.
- **Connection**: the figures and the state timeline, with the reasons.
- **Queue**: what waits, and since when.
- **Why**: "Why didn't I get it?", below.

Keyboard: the grid's own keys in the list, `/` to filter, `Space` to pause, `Enter` to open a message, `Esc` to close; every colour has a
word or an icon beside it; light and dark from the tokens; `prefers-reduced-motion` stops the scrolling tail.

### "Why didn't I get it?"

Every place a message can stop records a reason against its id, topic and seq in the **recorder** (a ring of the last 5,000 headers).
`events.explain({ topic, key?, id?, since? })` reads it and answers an `ExplainResult` (drishti-values' shape, drawn by `renderExplain`), a
list of steps in words, the first that failed marked:

| Step | A failing answer reads |
|---|---|
| a listener matched | "No subscription matches `prices.fx.USDCAD`. The nearest is `prices.eq.*`." |
| the route reached that scope | "`prices.>` is routed to the page only; nothing asked the server." |
| the subscription was active | "`prices.fx.*` was refused by the server at 10:42:07: forbidden." |
| the connection was open | "The connection was reconnecting from 10:41:58 to 10:42:03." |
| the message arrived | "Stream `prices.fx` jumped from 48,213 to 48,220; a replay was asked and answered `unavailable`." |
| it was valid | "Dropped as invalid: `bid` should be a number." |
| it was kept | "Conflated: replaced by seq 48,231 with the same key 8 ms later." / "Dropped: the buffer was full (10,000), rule drop-oldest." |
| the listener ran | "The listener threw: TypeError ... (see `$events.error`)." |

and when nothing failed: "Delivered at 10:42:07.118 to 2 listeners, 14 ms after it was published."

### Browsers

Which browsers Elements is written for and tested on is stated once, in [POLICY.md](POLICY.md#browsers).

| Needs | Without it |
|---|---|
| WebSocket, `EventSource`, streaming `fetch`, `AbortController` | (all supported browsers have them) |
| `BroadcastChannel` | the `tabs` scope is off and says so |
| `SharedWorker` | the leader tab (Web Locks), else a connection per tab |
| IndexedDB | the queue is memory only |
| `file://` | page scope, mock server, queue and every gallery page work; real cross-tab and the shared worker depend on the browser and say so |

Under Node 22 or later the page scope, the mock and the WebSocket and `fetch` transports run as they are, which is how the tests run.

### Accessibility

- The status badge is a `role="status"` live region: it speaks changes of state and counts ("Reconnecting", "Live again, 3 updates missed"),
  rate-limited to one announcement in five seconds, and never individual messages. Its button is a real button with a name.
- The inspector meets the libraries' rule (WCAG 2.2 AA): the grid's roles and keyboard, a focus trap only when it is a dialog, names on every
  control, outcomes as words and icons beside colour, tokens for light and dark and the three densities, reduced motion honoured.
- Nothing the library does steals focus or announces by itself in a host's page; flashing cells are the grid's and follow its reduced-motion rule.

### Bytes

The bundle and the parts have byte budgets like every library (`tests/test_elements_budget.py`): each is its size when 3.0.0 was made ready
plus about 5%, so growth is a decision, not a drift.

## 9. The painter: the views libraries

The aim: **anyone's server, script or page can describe a whole screen as JSON and have Drishti Elements paint it.** A screen is a **ViewModel**:
a title line, a strip of figures, panels of many kinds, a layout, controls, datasets and, when it is live, frames of patches. The description is an
open, versioned specification with a JSON Schema; the painter is one library over the grid, the chart, the tree, the graph and the inputs that
already exist. No framework, no build step, no CDN; it runs from `file://`. How to use it is [VIEWS.md](VIEWS.md); the shapes are in
[CONTRACTS.md](CONTRACTS.md#the-viewmodel-the-views-libraries).

### Three things, each with one home

| Thing | What it is | Home |
|---|---|---|
| **The specification** | the ViewModel as a JSON Schema (contract 1.x), the frames and patches of a live view, and the conformance vectors; its one home is drishti-rachana's `spec/1/viewmodel.schema.json`, and drishti-views carries a byte-for-byte copy whose SHA-256 is pinned beside it | `elements/drishti-views/spec/` |
| **The painter** | `paint(el, viewModel, options)` and `<elements-view>`: draws a ViewModel, applies frames, follows a stream | `elements/drishti-views-core/src/` |
| **The builders** | a fluent builder of views and of frames, and `sse()`, in one source that runs in the browser and under Node (no DOM) | `elements/drishti-views-spec/src/drishti_views-build.js` |

A ViewModel is **data, no logic**. It holds no expression, no script, no template and no style text. A client walks the JSON and draws it; a script
reads it; a test compares it; a stream patches it. That is what makes it safe to accept from a server one does not control, easy to write from any
language, and stable across versions.

drishti-views draws nothing of its own that another library draws. A grid is drishti-grid, every chart is drishti-chart (the only place an engine is
called), a tree is drishti-tree, a network is drishti-graph, a control is a drishti-inputs component, a live connection is drishti-events. It owns only
what is about a *screen*: the frame of a panel, the layout, the title line and strip, the states, the application of frames, and the specification.
A library is loaded only for a view that needs it: a view of words and tables never loads a chart engine.

### The libraries

| Library | Holds |
|---|---|
| `drishti-views-spec` | `spec/drishti_viewmodel.schema.json`, `spec/drishti_viewmodel.pin.json` and `spec/drishti_vectors.json` (the pinned copy of the schema, its hash and the rachana commit it was taken at, and the conformance vectors); `drishti_views-schema.js` (**generated** from the copy by `python3 tools/views/gen.py` and by the build: the compact form the validator reads); `drishti_views-validate.js` (the validator: the keywords the schema uses, no dependency, normal and strict modes, the bounds `LIMITS` and the refused keys); `drishti_views-build.js` (the builders of views and frames, `ViewError`, `sse()`). No DOM: it runs in Node |
| `drishti-views-core` | the painter: `drishti_views-paint.js` and `-screen.js` (`paint` and the handle; the title line, the strip, the freshness line, the function keys and the cards a view shows instead of itself); `-layout.js` (the 12-column flow, named areas, tabs, folds, sections, the narrow and medium forms); `-panels.js` and `-kinds.js` (the panel frame and its states; the registry of kinds, `registerKind`); `-cells.js` and `-words.js` (cells, tones, links, the painter's own words, the words-and-figures kinds and the markdown parser); `-data.js` (datasets, contract 1.1, and the `rdp` form of 1.4); `-patch.js` and `-live.js` (frames, order and conflation; the stream over the events libraries); `-controls.js`, `-forms.js` and `-state.js` (controls drawn with the inputs libraries; the form panel and the actions; the screen's state and effects, contract 1.2); the inert renderer and `<elements-view>` |
| `drishti-views-kinds` | the table, ladder and pivot kinds with the column funnels (`-tables.js`), the tabs kind, the chart and map kinds, the page kinds and the `grid`, `tree` and `chart` kinds that read datasets |
| `drishti-views-makers` | the painters of the dataset kinds (`grid`, `live`, `tree`, `chart`), of the flow kinds `spans`, `sequence`, `thread` and `board` (contract 1.4), of `pivot`, and the drill |
| `drishti-views-pages`, `-overlays`, `-shell`, `-tabletools` | the page kinds (group, prose, image, alert, row actions, the submit bar); dialogs, drawers, the form answer and menus; the page chrome; the table tree and the column menus |
| `drishti-views-threads`, `-board`, `-dense` | `Threads` and `Board`, each a model (pure), a view and a web component, loaded only by a page that draws one (styles `dv-th-`, `dv-bd-`); the dense presentations of a table (tiles, a line, chips) |
| `drishti-icons` | the one icon library (237 outlines) |

A view asks for a page library by the registry (`views.part`), not by name, so a host that supplies its own gives it under `libraries`; a page that never draws a
board never loads one.

### The rules

- **Text or value, never guessed.** In the words, tables and figures kinds every figure is the producer's text and the painter computes and formats
  nothing. A dataset's values are raw and printed by the field's named format (drishti-values' formats, rounding half up), so a server that formats
  and a browser that formats print the same digits.
- **A tone is a word.** `pos`, `neg`, `link`, `accent`, `ok`, `warn`, `bad`, `muted`, `inactive`: the theme decides the colour and always pairs it with
  a sign or a glyph. A ViewModel never names a colour, a font or a class.
- **Failures stay local.** A panel that cannot be filled carries its state; one whose painter throws is drawn in its `error` state; the rest of the view
  is drawn. An error never blanks a view that was already painted.
- **Unknown is ignored.** A painter ignores a field it does not know, draws an unknown kind as a titled panel that says so, ignores an unknown patch,
  and refuses another major in words. Producers and painters of different minor versions work together.
- **Structure and data are separate.** Rows live in datasets, so two panels can read one dataset and a rows patch reaches both.
- **Every screen has a text alternative.** Every chart keeps a data table, closed until opened; every panel has a name; a live change is announced
  through one polite status region, and flashes stop under `prefers-reduced-motion`.

### A paint

1. Read the source (a ViewModel, an address, a `Response`, a promise of one), refuse a major the painter does not draw, validate (`warn` by default).
2. Draw the frame in one pass: the title line, the strip, the freshness line, the keys, the controls and every panel's frame in its place, each in
   its state. This first paint needs no data and no engine.
3. Draw each panel's body; a library (grid, tree, chart, graph, the chart engine) is loaded, and its sheets adopted into the view's root, the first
   time a view has a panel that needs it. Then `ready`; the stream is subscribed when the view is live.

### Live

A live view, a view that arrives in pieces and a view a page updates by hand are the same thing: a ViewModel, then **frames** of **patches** applied in
order. A frame is `{seq, generation, patches}`; the ops are `strip`, `panel`, `provenance`, `deleted`, `restored` and `rows` (a dataset's rows, by
key). A patch is addressed by identity (a strip index, a panel id, a row key), so it can be validated, conflated and explained: there is no
path-addressed "set anything".

- Frames are applied in `seq` order; a frame not newer than the last applied is dropped. Every frame that arrived since the last paint is applied
  whole, in **one animation frame**, so the reader never sees half of one; frames that arrive faster than the page paints are conflated, and a hidden
  page catches up in one paint when shown.
- A patch goes from the stream to the node that draws it through a map by identity: no validation, no deep copy and no re-layout of the view on that
  path. Validation, the builders and any mapping of a host's contract run when a view is loaded, never per patch.
- The stream is drishti-events' (the view's topic, ordered, resumed and replayed by the events protocol); a gap it cannot fill, or a new epoch, makes
  the painter read the view again. A server that speaks no protocol sends Server-Sent Events named `view` and `frame` through raw mode, and every
  reconnect of such a stream begins with a `view`. `handle.patch(frame)` is the third way, for a host's own channel.

### Security

A ViewModel may come from a server the page does not control, and frames arrive all day. The rule: **a ViewModel can make the painter draw text and
shapes and offer links and actions; it can never run code, load code, style the page, or reach an address the host did not allow.**

- Strings are written as text: the painter never assigns `innerHTML` and evaluates nothing. Markdown is built as DOM nodes by the library's own
  parser; raw HTML in it is text.
- A link's address is made safe first and a click raises a cancelable event: the host decides. An action raises an event and stops.
- The painter fetches only from the page's origin, the view's own origin and the origins the host allowed (`data.allow`).
- The validator holds a view to its bounds (panels, strip cells, nesting, inline rows) and refuses the keys `__proto__`, `constructor` and `prototype`.
- The view draws inside a shadow root by default; drawing is DOM and CSSOM, so no inline script, no inline style and no `unsafe-eval` are needed.
- Who may see what is the producer's job: a value a reader may not see is absent or masked before it is sent.

### Speed

Screens like these are used by people who act on what they see within a second, so speed is held by tests, not by intent. `tests/views_budget.json`
holds the budgets and the browser test checks each as a ratio to a calibration loop run in the same page, so a slow runner does not fail a good change:

| Budget | What it bounds |
|---|---|
| `first-paint-ms` 60 | a 12-panel view's frame drawn after its JSON arrives |
| `ready-ms` 400 | every panel drawn or in a state |
| `patch-apply-ms` 1 | one frame of strip and panel patches applied |
| `patch-to-pixel-p99-ms` 20 | from handing a frame to the painter to the next animation frame |
| `validate-200kb-ms` 15 | a 200 KB view validated under Node |

A budget is loosened only by a commit that says why. The bundle has a byte budget like every library (`tests/test_elements_budget.py`).

### A library that names no host

drishti-views contains no address, route, header name, authentication scheme, entity type, error-code prefix or settings key of any host. What a host
needs is an option (`fetch`, `links`, `data`, `host`, `messages`, `libraries`, `live`), a registered kind, or an adapter that lives in the host's own
code. The generic-library guard (`tests/test_elements_guards.py`) reads every source and style sheet of the library for domain vocabulary, and the
gallery's made-up sample data is the only place instruments and countries are named.

## 9b. Linked and live: the page frame (drishti-linked)

`drishti-linked` is the headless part of linked and live (Elements 4.0.0): no drawing, no page, and the core never imports it. It holds the rules the painters will share.

- **One frame per page** (`PageFrame`). A data entry's answer is kept by column (a `ColumnTable`: Arrow buffers in place, dictionary codes for text, `MaskedVector` for masked cells), keyed by entry, query and as-of. A panel asks for a **view** (`FrameView`): a row-index vector over the shared columns; a row object is made only when a caller asks for one row. Caps: an entry holds up to 1,000,000 rows and 64 MB, the page 256 MB (`LIMITS`); beyond that an entry is **windowed** (the server filters it) and marked `partial`, and the least recently used unviewed answer is let go. `dispose()` drops everything at sign-out.
- **Typed contexts.** A brush is `keys` (row ids), `filter` (a tree on named fields: `and`, `or`, or `{field, op, value}`) or `range` (a field, from, to), published on a link group by the panel that holds it. A panel receives the AND of the **other** panels' contexts, split by what each publisher says (`as`: `filter` hides the rows, `highlight` marks them). A masked column cannot be filtered; the frame refuses the leaf and the view says which (`refused`). The host's wire form of a tree is one function (`toWire`).
- **The coordinator** (`LinkCoordinator`) reads the ViewModel's `interact` mapping as given (`readInteract`; every name it reads is in `NAMES`, so a rename is one line, and nothing tests a level). A brush hides or marks the rows the frame holds at once; then **every figure is asked of the server again**, one request per listening panel, debounced 150 ms, the superseded requests aborted, all of one brush read at the same `{epoch, seq}` (an answer of another version is asked once more at the first one, and marked `stale` if it still differs). The browser never adds a figure up: a view has no sum, total or count of values, and the number a panel shows is the server's answer.
- **The page clock** (`PageClock`) is the one as-of value (the `AsOf` control's `asof.changed`). An entry says `follow` (read again at each step, once per entry however many panels read it), `fixed` (stays where it was first read) or a date (pinned). A past clock on a table that cannot answer as-of gives the mark `liveOnly`; the rows are kept and marked, never passed off as the past. A step aborts what is in flight.
- **Marks** (`marksOf`, `markWords`) are read from the answer: `version`, `partial`, `cap`, `rowsSeen`, `thinned`, `rule`, `historical`, `stale`, `liveOnly` and the server's as-of notices. An official or sign-off figure is refused for a partial, thinned or stale answer (`officialRefusal`), never cut.

The painter (S1): `linkedPainter` is handed to a view as `options.linked`; the view calls `panel(frame, panel)` for each panel it draws and `gone(id)` when it leaves. `MarkPills` draws a panel's marks (`pillsOf` gives the pills; `drishti_linked.css` styles them with tokens, so every theme reads); the coordinator's `onMarks` feeds it from each answer.

Data quality: an answer's `marks.quality` = {state, warn, fail, notRun, held, runAt, holds: [{id, reason, placedBy, placedAt, rule}], issues, links: {issues, page}, columns, columnWords} is read as given (`qualityOf`). Two pills come first in the order: **Held** (tone danger) when `held` is true, else **N checks failed** (tone warn, N = fail + warn) when the state is warned or failed; each is a glyph and a word, never colour alone. Their popover (a bottom sheet on a phone) lists each hold's reason with who placed it and when, the counts in words and the links Open issues and Data quality (a web or page address only). `qualityDots(view, quality)` of drishti-grid-headings puts a dot on the headings of `columns`, named and titled by `columnWords[col]`. Every word goes through the words hook: `linked.quality.held`, `linked.quality.oneFailed`, `linked.quality.nFailed` ({n}), `linked.quality.counts` ({fail}, {warn}, {notRun}), `linked.quality.placed` ({who}, {when}), `linked.quality.someone`, `linked.quality.unknownTime`, `linked.quality.noReason`, `linked.quality.openIssues`, `linked.quality.page`, `grid.quality.column`.

The brush and the chip strip (S2): `specOf(panel, interact)` reads what a panel can pick from its ViewModel data as given (a `range` of steps, a `rect` over two fields, or `items`); `BrushModel` holds the cursor and the selection and turns the keys into a context (`rangeContext`, `pickContext` or a box filter); `PanelBrush` draws it (an overlay over a chart drawing, the body of an element kind as the focus host; mouse, touch with a long press for a range, handles after a touch); `PanelState` is a panel's badge, its "re-asking…" state and "No rows match"; `ChipStrip` is the one fixed row of chips with undo and redo (the coordinator keeps the history). The mode of a chip is the Sutra's (`as`, `to`): the reader has no switch. The server's answer may carry `count` (rows left) and `highlighted` (labels of the panel's own marks); the page never adds a figure.

**Three libraries, two lazy parts (S3).** The core `drishti-linked` stays headless plus the marks and the painter's shell; the brush (`drishti-linked-brush`: `specOf`, `BrushModel`, `PanelBrush`) and the chip strip with the badges (`drishti-linked-chips`: `ChipStrip`, `describeContext`, `PanelState`) are libraries of their own that register as `linked.part` `brush` and `chips`. The painter loads them (loader, or `options.parts` when the host holds them) only when a panel says `interact`, and reaches them by name; a part reaches the core only through its entry, and the core never imports a part. Each has its own budget and style sheet.

**The time strip (S3, Set 2 B).** It is the existing `AsOf` control with the option `strip` (the one control, a different face): the words **Live | Paused | Date**, a scrubber that shows the date while dragged and reads on release (arrows step, Home is the earliest day, End is live), a date field, **Back to live**, and the value in words. A past date turns the strip amber with an icon and "Viewing 6 Nov 2026. Figures are as of then; writes are off."; on a phone the scrubber gives way to earlier and later buttons. **Paused** keeps the value live and sets `paused` on `asof.changed`; `PageClock.paused` follows it, and a pause reads nothing again (the page stops taking live changes; a date leaves it). The painter marks a panel whose table keeps no history, in the past, as **Live only** (nothing is drawn rather than today's rows, with Back to live: `options.live`, else the clock's `set('live')`), says the page's change once ("Page as of 6 Nov 2026: 3 panels re-read, 1 live only"), and keeps the old figure dimmed with `aria-busy` while a panel is read again. A host that lets the painter announce passes `announce: false` to the control.

Not in this library yet: the live-delta adapter and the bridge of the old `ui.selection` and `ui.filter` topics.

## 10. Packaging and versions

One distribution: the release tree `drishti-elements-<version>/` and its zip, built from a tag by `python3 tools/elements/cli.py dist` (offline, Python
only, reproducible: the same sources make the same bytes). It holds every library's folder, and its index `drishti-elements.json` gives each library its
layer, requirements, registry, bundle hash and folder digest, and (with `--since <an earlier release>`) the libraries added, changed and removed since. `cli.py pack` writes one
JavaScript file and one style sheet for a page that wants two files: the libraries it names and what they require (`--with-uses`: and what they may load by name),
and the map shapes by asset group (`--maps world,USA`). The pack and the distribution take what a library reads at run time from one list in the manifest, so a
kind loaded from either finds its worker, its fixture and its shapes. **One version for every library**: `elements` in `elements/drishti_train.json`; the bundles'
headers, the loader's `ELEMENTS_VERSION`, the release tree's index, the catalogue and the reference are generated from it. Libraries reach each other through wide
entries (the grid's exports about two hundred names), so an independent version per library would need a compatibility matrix across the whole set; in lockstep every
combination a page can load was built and tested together, and the index's hashes say which libraries moved. A released version never changes; a fault is fixed by the
next patch version. Each library's manifest names a stability tier (`stable`, `preview`, `internal`); [POLICY.md](POLICY.md) says what each promises. The release also
holds a minified form of every bundle and part with its source map (`build.py`'s `minify`, the vendored terser; never committed) and an npm-shaped tarball with an
`exports` entry per library.

## 11. Documentation, the gallery and the checks

- **The reference** ([API.md](API.md): the index, and a page per library under `api/`) and [LIBRARIES.md](LIBRARIES.md) are generated from the typed JSDoc and the manifests by
  `python3 tools/docs/elements_api.py`; a public symbol without a typed comment fails the check, and so does a stale file or a page no library owns. The same parse writes
  the gallery's catalogue, the library table of the README, and the old-to-new name table of topics/installing.md. Each library's `.d.ts` is generated from the same JSDoc.
- **The gallery** (`gallery/drishti_gallery.html`) shows every component live with its options, its events and the code to use it, in a playground and a
  documentation mode. It is static: it runs from the file system and needs no server; its stand-in data is made up. It ships in the release tree.
- **The checks** (the gate): `python3 tools/elements/build.py --check`, `python3 tools/docs/elements_api.py --check`, `python3 tools/license_headers.py`,
  `python3 tools/run_tests.py` (the Node tests and `pytest -n 8`, then the `budget` tests alone, serially). They include the byte budget of each bundle, the guard that the generic
  libraries hold no domain vocabulary, the guard that nothing loads from a CDN, one version everywhere, the licence guard of `vendor/`, and a real browser
  for every library (Chromium, under a strict Content-Security-Policy).

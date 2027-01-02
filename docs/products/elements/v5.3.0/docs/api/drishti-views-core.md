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

# drishti-views-core

The painter of views: paint and its handle, the title line, the strip, the freshness line and the function keys, the panels' frames and their states, the layout (two columns, named areas, tabs, folds, sections, a sticky area, the divider, the container's narrow and medium forms in the phone order), the cells, the state and the patches, the controls and the forms, the datasets, the frames of the live stream applied by identity in one animation frame, conflated, and a live stream over drishti-events; the &lt;elements-view&gt; element; the registry of panel kinds (the kinds of words and the form are its own)

Bundle `elements/drishti-views-core/drishti_views_core.js`, global `Drishti.elements.views_core`, declarations `elements/drishti-views-core/drishti-views-core.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 212,788 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-views-spec`](drishti-views-spec.md) |
| May load at run time (uses) | [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-dates`](drishti-inputs-dates.md), [`drishti-inputs-code`](drishti-inputs-code.md), [`drishti-inputs-filters`](drishti-inputs-filters.md), [`drishti-inputs-forms`](drishti-inputs-forms.md), [`drishti-data-core`](drishti-data-core.md), [`drishti-events-link`](drishti-events-link.md), [`drishti-chart-core`](drishti-chart-core.md), [`drishti-chart-kinds`](drishti-chart-kinds.md), [`drishti-chart-panels`](drishti-chart-panels.md), [`drishti-chart-report`](drishti-chart-report.md), [`drishti-maps`](drishti-maps.md), [`drishti-graph-core`](drishti-graph-core.md) |
| Asks the registry for (needs) | `views.part`, `tree.part` |
| Custom elements | `<elements-view>`, `<drishti-inert>` |

## drishti_views-cells.js

### `MESSAGES`

The painter's own words; a host's options.messages replaces any of them ({name} is filled in as text).

### `TONES`

The tones of the specification; a word outside it is drawn untoned.

### `toneClass(tone)`

The class of a tone, or '' for a word the specification does not name.

| Parameter | Type | Meaning |
|---|---|---|
| `tone` | `*` |  |

Returns `string`.

### `say(messages, key, vars)`

The words for a message name, with {name} filled in from vars.

| Parameter | Type | Meaning |
|---|---|---|
| `messages` | `Object<string, string>` | the host's messages over MESSAGES |
| `key` | `string` |  |
| `[vars]` | `Object<string, *>` |  |

Returns `string`.

### `drawCell(ctx, cell, tag)`

Draws a Cell: its text as the producer wrote it (a dash when it has none), its tone, emphasis and link; a masked Cell (contract 1.3) is the mask chip, whose label says why when the view's maskReasons name its reason. The label is not drawn here: a strip or a list of fields places it.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `cell` | `Object` | the specification's Cell |
| `[tag='span']` | `string` |  |

Returns `HTMLElement`.

### `cellMask(cell)`

The mask of a Cell (contract 1.3 Cell.masked: {"$masked": true, "reason"?}), or null for a Cell the reader may see.

| Parameter | Type | Meaning |
|---|---|---|
| `cell` | `*` |  |

Returns `?Object`.

### `linkTo(ctx, link, content, label)`

Draws a Link around a node: an address when the host's links.href answers one (a click still raises the cancelable link event), otherwise a button that asks the host (handle.open). A link is never followed by the painter on its own.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (doc, open) |
| `link` | `Object` | the specification's Link ({kind, id, mnemonic}) |
| `content` | `(Node\|string)` |  |
| `[label]` | `string` | the accessible name when the content is not words |

Returns `HTMLElement`.

### `iconInto(ctx, el, name)`

An icon (contract 1.5: an icon name on a panel, action, tab or alert) put in an element, aria-hidden: the text beside it names the thing. The set is the icons part's (the one icon library), loaded the first time a view has an icon; a name it does not have draws none.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `el` | `HTMLElement` |  |
| `name` | `*` |  |

Returns `void`.

### `safeHref(u)`

An address made safe for an href, or null (javascript:, data: and the like are refused).

| Parameter | Type | Meaning |
|---|---|---|
| `u` | `*` |  |

Returns `?string`.

### `LAZY_MESSAGES`

The words of the painters that load later (the makers part adds them when it loads); a host's own messages still win.

## drishti_views-panels.js

### `PANEL_STATES`

The states a panel's frame is drawn in (data-state on the frame).

### class `PanelFrame`

One panel: its frame (kept for the life of the panel, so a patch never moves it) and its body.

#### `new PanelFrame(ctx, panel)`

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `panel` | `Object` | the specification's PanelView |

#### `PanelFrame.plot()`

The plot of a chart panel: the one element every chart drawer marks `data-dv-plot` (the linked brush lays its overlay over it), or null when the panel draws none.

Returns `?HTMLElement`.

#### `PanelFrame.level(n)`

Moves the panel's title to heading level n (a panel inside a section or a group sits one below it).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `PanelFrame.tag()`

The title's tag: a heading of the level, or, with no title, a hidden span that only names the group (no heading in the outline).

Returns `void`.

#### `PanelFrame.selected(n)`

The bulk bar's count and buttons follow the selection (n rows selected).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `PanelFrame.draw(panel)`

Draws the panel (again): the header's words, then the body in its state. A kind that can update itself in place does so.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `void`.

#### `PanelFrame.computeStrip(panel)`

The strip of a computed source (compute.state, never a blank panel): computing with a bar and the percent when progress gives done and of, stale with its message, failed or refused with the connector, the reason and the request; "showing the last result" when the last result is drawn under it. Words only: the percent is the server's done over of, shown as given.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `void`.

#### `PanelFrame.phoneAll(panel)`

The Show all button of a compact panel on a phone: it asks the host (event "phone-all": {panel}) to fetch the whole panel.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `void`.

#### `PanelFrame.dispose()`

Disposes the kind's drawing; the frame leaves the page with its container.

Returns `void`.

### `feedChipOf(ctx, panel)`

The feed chip of a grid, chart or live panel over a dataset with a feed (contract 1.6, Dataset.feed as first painted): Waiting, Stale or Off with the reason as its title, in the one chip style; a feed that is live shows nothing. Words only: the state is the host's, never a source, a tool or a cursor.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (dataset(name), messages) |
| `panel` | `Object` | the specification's PanelView |

Returns `?{state: string, text: string, tone: string, title: string}`: null when there is nothing to show.

## drishti_views-layout.js

### `WIDTHS`

The container widths (px) at which the arrangement changes: at most NARROW is a phone, at most MEDIUM a tablet, from LARGE on the large picture (layout.large) when the view has one.

### `arrange(vm)`

The arrangement a view's layout asks for, as data: the mode (flow, columns, areas, sections), each area's panels in order, the tabbed and sticky areas, the split, the folds, and each panel's rank in the phone order. Pure: no DOM.

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` | the ViewModel |

Returns `Object`.

### `fitMode(width, large)`

The arrangement for a container width: narrow, medium, wide, or large (at least WIDTHS.large, and only with a large picture).

| Parameter | Type | Meaning |
|---|---|---|
| `width` | `number` | the container's width in px |
| `[large]` | `boolean` | whether the view has a large picture |

Returns `string`.

## drishti_views-drawn.js

### `PRESENTS`

The presentations of a table panel.

### `drawnCell(ctx, cell, how, where)`

Draws a Cell the way a draw hint asks; a text that does not read is drawn as the plain cell.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `cell` | `Object` | the specification's Cell |
| `how` | `string` | one of DRAWS |
| `[where='table']` | `string` | table, tile or line (a chip in a line is a dot and its words) |

Returns `HTMLElement`.

### `DRAWS`

The ways a cell can be drawn.

### `DRAW_TONES`

The tone words a drawn cell's text may end with.

### `parseSpark(text)`

A spark cell's numbers (two or more, every word a number), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "1.2 1.4 1.3" |

Returns `?number[]`.

### `parseBullet(text)`

A bullet cell's ratio of its limit and its tone, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "0.94 warn" |

Returns `?{ratio: number, tone: ?string}`.

### `parseStrip(text)`

A strip cell's marks (each ok, warn, bad, muted or none; 0 reads muted, 1 reads bad), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "0 0 1 0" or "ok ok warn none" |

Returns `?string[]`.

### `parseChip(text)`

A chip's (or a toned text's) words and its trailing tone; a text of one tone word is its own words.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "Breach bad" |

Returns `?{text: string, tone: ?string}`.

### `stripWords(marks)`

The words a strip says to a screen reader ("3 of 250 bad, 2 warn").

| Parameter | Type | Meaning |
|---|---|---|
| `marks` | `string[]` |  |

Returns `string`.

### `drawsOf(place, columns)`

A panel's draw hints as column places: {index: how} from {header label: how}.

| Parameter | Type | Meaning |
|---|---|---|
| `place` | `?Object` | the panel's layout.place entry |
| `columns` | `string[]` | the table's header labels |

Returns `Object<number, string>`.

## drishti_views-patch.js

### `OPS`

The patch ops of contract 1 (rows since 1.1).

### `conflate(patches)`

The patches of frames, conflated: for each identity (a strip index, a panel id, the provenance) only the newest, placed where it last arrived; deleted and restored are kept and nothing is conflated across them. Patches with no identity are kept as they are.

| Parameter | Type | Meaning |
|---|---|---|
| `patches` | `Object[]` | in arrival order |

Returns `{patches: Object[], conflated: number}`.

### class `Patcher`

Applies frames to one painted view; owned by its handle.

#### `new Patcher(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the handle's internals: vm, screen, frames, root, ctx, metrics, raf(fn) |

#### `Patcher.push(frame)`

Queues a frame ({seq?, patches}) or a list of patches; drawn in the next animation frame.

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `(Object\|Object[])` |  |

Returns `boolean`: false when the frame was dropped as old or a duplicate.

#### `Patcher.stop()`

Stops waiting for the page to be shown (the view is disposed).

Returns `void`.

#### `Patcher.flush()`

Applies every queued frame now (the animation frame's work); answers the patches applied.

Returns `number`.

#### `Patcher.apply(p)`

Applies one patch to the painted view.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | the patch ({op, ...}); the streaming ops go to the view's Streamer |

Returns `boolean`: whether it changed something (else it is counted as ignored).

## drishti_views-paint.js

### `SPECS`

The contract majors this painter draws.

### class `ViewHandle`

A painted view: what paint() answers.

#### `new ViewHandle(el, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the container |
| `[options]` | `PaintOptions` |  |

#### `ViewHandle.load(source)`

Reads and paints a source: a ViewModel, an address, a Response or a promise of one.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `*` |  |

Returns `ViewHandle`.

#### `ViewHandle.update(source)`

A new ViewModel (or address) for the same container.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `*` |  |

Returns `Promise<ViewHandle>`.

#### `ViewHandle.patch(frame)`

Applies a frame of the live stream ({seq, patches}) or a list of patches, in the next animation frame.

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `(Object\|Object[])` |  |

Returns `boolean`: false when the frame was dropped (not newer than the last applied).

#### `ViewHandle.panel(id)`

One panel: its frame element, the panel as drawn, and its body.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{element: HTMLElement, body: HTMLElement, panel: Object, state: string}`.

#### `ViewHandle.on(name, fn)`

Listens to the view's events: ready, error, issues, link*, key*, patch, navigate, pick (a row with a pick: {panel, pick, ev}), dispose (* cancelable). Each is also a DOM event elements-view:&lt;name&gt; on the container.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` | receives {type, detail, preventDefault} |

Returns `function(): void`: stops listening.

#### `ViewHandle.open(link)`

Opens a Link the way a click on it does: the cancelable link event, then the host's resolveView, painted in place.

| Parameter | Type | Meaning |
|---|---|---|
| `link` | `Object` |  |

Returns `boolean`: false when a listener cancelled it.

#### `ViewHandle.answerMove(panel, key, result)`

The host's answer to a move or a reorder the view raised (contract 1.13): without a refusal the item stays at its target until the host draws its data; with {refused: words} it goes back with the server's words on it.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` |  |
| `key` | `string` |  |
| `[result]` | `{refused?: (string\|boolean), words?: string}` |  |

Returns `void`.

#### `ViewHandle.back()`

Goes back to the view before the last one opened in place.

Returns `boolean`: whether there was one.

#### `ViewHandle.fire(panel, trigger, mark, values, checked)`

Fires a trigger on a mark of a panel as a click does (a row, a bar, a point, a step, an event, a candle, a figure): the mark's effect list runs in order (set, toggle, clear on the state; notify and host go to the host's hooks), the state goes back to the host's bind, and the panels the changed states' reads name are drawn again from the ViewModel it answers. Triggers run one after the other.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` | the panel's id |
| `trigger` | `string` | row-click, bar-click, point-click, submit or cancel (a form panel), or action (a panel's button) |
| `[mark=0]` | `number` | the mark's place, in the order the specification counts them (an action's place in the panel's list) |
| `[values]` | `Object` | a form's submitted values (event.&lt;field&gt; in its effects) |
| `[checked=false]` | `boolean` | the values were checked already (the form drawn by the painter checks them as the reader submits) |

Returns `Promise<{effects: Object[], problems: Object[], state: Object<string, *>}>`: effects as run; problems: RCH-5001 for a panel, trigger or mark the screen does not have (nothing runs).

#### `ViewHandle.change(control, value)`

A control's change (contract 1.2): the control takes the value and its change effects run in order with that value as the event, the state and the control go back to the host's bind, and the panels that read them are drawn again. A control the screen lacks is refused (RCH-5001; nothing runs). The painter's own controls call it when the reader picks a value; a host that draws its own (controls: false) calls it.

| Parameter | Type | Meaning |
|---|---|---|
| `control` | `string` | the control's id |
| `value` | `*` | the new value (a list for a multi-select) |

Returns `Promise<{effects: Object[], problems: Object[], state: Object<string, *>}>`.

#### `ViewHandle.setSelection(id, keys, extra)`

A panel's selected row keys (the painter's `selection` of the panel, in the order shown), reported by its kind; the bulk bar follows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the panel's id |
| `keys` | `Array` |  |
| `[extra]` | `Object` | more words for the select event (the dataset) |

Returns `void`.

#### `ViewHandle.answer(panel, ans, where)`

The answer to a form the host posted (contract 1.5, FormAnswer {outcome, problems?, effects?, notice?, go?}): the problems shown at their fields (or at the form), a refused answer runs nothing; a sent or cancelled one runs its effects (state writes go into the next bind; notify, host, open and close are handed on), shows its notice and follows go through the route hook (the cancelable route event). A host that posts by itself calls this with what the server answered.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` | the form panel's id |
| `ans` | `Object` | the FormAnswer |
| `[where]` | `Object` | {panel, trigger, mark} |

Returns `Promise<{effects: Object[], problems: Object[], state: Object<string, *>, outcome: string}>`.

#### `ViewHandle.openOverlay(id)`

Opens an overlay (contract 1.5; the effect {do: open, overlay}): a dialog or a drawer over the view, its panels bound by the host's `options.overlay(id, {state, params})` (panels, or an object with them) or, without it, as the ViewModel holds them. At most two are open: a third closes the top one.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise<boolean>`: whether it is open.

#### `ViewHandle.closeOverlay(id)`

Closes an overlay (the effect {do: close, overlay?}); with none named, the one on top.

| Parameter | Type | Meaning |
|---|---|---|
| `[id]` | `string` |  |

Returns `Promise<boolean>`: whether one was closed.

#### `ViewHandle.markCard(spec)`

Opens the card of a mark (contract 1.6 `tooltip`, `drill-to`): a bottom sheet on a phone, a card anchored to the mark on a wide screen, over the view. Its panels are the tooltip page's, asked of the host's server (spec.ask) or given (spec.panels); buttons Drill through (spec.drill {page, field}: runs the host effect analytic.goto-page), Filter page (only with spec.onFilter) and Close; Escape closes it and gives the focus back. One card at a time.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `{id?: string, title: string, mark?: Object, anchor?: Object, sheet?: boolean, ask?: function(Object): Promise<Object>, panels?: Object[], drill?: Object, onFilter?: function(Object): *, onAction?: function(Object): *}` |  |

Returns `Promise<{el: HTMLElement, close: function(string=): void}>`.

#### `ViewHandle.starMenu(button, spec)`

Opens (or closes) the star menu of a page's bookmarks under a button.

| Parameter | Type | Meaning |
|---|---|---|
| `button` | `HTMLElement` |  |
| `spec` | `Object` |  |

Returns `Promise<void>`.

#### `ViewHandle.runHost(action, withArgs, where)`

Hands a host effect to the host (options.host.run and the `host` event) as an effect of the view runs one; Elements runs nothing itself.

| Parameter | Type | Meaning |
|---|---|---|
| `action` | `string` |  |
| `[withArgs]` | `Object` |  |
| `[where]` | `Object` |  |

Returns `Promise<void>`.

#### `ViewHandle.controlQuery()`

The control values the reader set as query text (ctl.legs=2&ctl.when=2026-01-01..), for the host's address or its own request.

Returns `string`.

#### `ViewHandle.metrics()`

Paint times and counts: firstPaintMs, readyMs, paints, patches applied, ignored and dropped, lastApplyMs.

Returns `Object<string, number>`.

#### `ViewHandle.addDatasets(defs)`

Adds the datasets a streamed panel brings (panel-add, panel-replace); a name the view already has keeps its rows.

| Parameter | Type | Meaning |
|---|---|---|
| `defs` | `Object` | name: Dataset |

Returns `number`: how many were added.

#### `ViewHandle.dataset(name)`

A dataset of the painted view (contract 1.1): its fields, its rows (held, with rows patches applied) or its source.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?import('./drishti_views-data.js').Dataset`.

#### `ViewHandle.dispose()`

Stops everything, disposes every panel's drawing and empties the container.

Returns `void`.

### `paint(el, source, options)`

Paints a view into an element (replacing what paint drew there before) and answers its handle.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the container |
| `source` | `*` | a ViewModel, its address, a Response, or a promise of one |
| `[options]` | `PaintOptions` |  |

Returns `ViewHandle`.

```js
const view = paint(document.getElementById('orders'), '/views/orders.json'); view.ready.then(() => view.patch(frame));
```

## drishti_views-kinds.js

### `kinds()`

The kinds that have a painter, in the order they were registered.

Returns `string[]`.

### `defineKind(name, def)`

Registers the painter of a kind (a built-in kind, or a host's own; the last registration of a name wins).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `def` | `KindPainter` |  |

Returns `void`.

### `kindOf(name)`

The painter of a kind, or null when none is registered.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?KindPainter`.

## drishti_views-state.js

### class `StateStore`

The screen's state values as the ViewModel's state[] gave them and as the effects changed them.

#### `new StateStore()`

An empty store (load fills it from the ViewModel's state[]).

#### `StateStore.load(states)`

Takes the ViewModel's state[] (replacing every value: the host's bind is the truth).

| Parameter | Type | Meaning |
|---|---|---|
| `states` | `Object[]` |  |

Returns `void`.

#### `StateStore.get(id)`

A state's value.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `*`: its value (null when empty or unknown).

#### `StateStore.values()`

Every state's value.

Returns `Object<string, *>`: id to value, the empty ones left out.

#### `StateStore.request()`

The state.&lt;id&gt; parameters of the next bind.

Returns `Object<string, ?string>`: without the prefix (an empty value is not carried).

#### `StateStore.readers(ids)`

The panels (and strip or title) that read any of the states, each once.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `?string[]`: null when one of them does not say.

#### `StateStore.run(effects, event)`

Runs an effect list on the values, in order. set, toggle and clear change them (a state the ViewModel does not hold is made); notify and host change nothing and are handed back for the host. Answers the effects as run: {do, state, value} for the three, the effect itself for the two. With an event (a submitted form's values, a control's new value), a set that names `event` takes that part of it and a host effect's `withEvent` arguments are filled from it; nothing is evaluated.

| Parameter | Type | Meaning |
|---|---|---|
| `effects` | `Object[]` |  |
| `[event]` | `*` |  |

Returns `{ran: Object[], changed: string[]}`.

### `clickable(ctx, el, panel, trigger, ix, mark)`

Makes an element fire a mark's trigger when clicked (or Enter or Space on it), when the mark carries effects: the pointer cursor, a place in the tab order, and data-mark (the mark's place). Answers whether the mark carries effects.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (its fire) |
| `el` | `HTMLElement` |  |
| `panel` | `Object` |  |
| `trigger` | `string` |  |
| `ix` | `number` | the mark's place |
| `mark` | `Object` |  |

Returns `boolean`.

### `marksOf(panel)`

The marks of a panel in the order the specification counts them: a table's rows (depth first through children), an hbar's bars, a chart's points, steps, events or candles, a line or area chart's x positions, the one mark of a metric, gauge or fields panel. Each mark is {set, on, ev} (the ViewModel's own objects, or the pieces beside x of a line or area chart).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object[]`.

### `effectsOf(mark, trigger)`

The effect list a mark carries for a trigger: its `on` list when it has one, else its `set` map written as set effects.

| Parameter | Type | Meaning |
|---|---|---|
| `mark` | `Object` |  |
| `trigger` | `string` |  |

Returns `Object[]`.

### `hasEffects(mark)`

Whether a mark carries any effect (set or on) at all, for the cursor and the keyboard.

| Parameter | Type | Meaning |
|---|---|---|
| `mark` | `Object` |  |

Returns `boolean`.

### `triggerFor(kind)`

The trigger a kind's marks fire.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |

Returns `?string`: null when it fires none.

### `requestText(v)`

A value as a bind request carries it: text, a list's items joined by commas.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?string`: null when there is none.

### `resolveFire(panel, id, trigger, mark)`

Checks a trigger against the screen as the specification's fire cases do. Answers the marks and the effects, or the refusal (RCH-5001: a panel, trigger or mark the screen does not have; nothing runs).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?Object` | the panel as drawn, or null when the screen has none of that id |
| `id` | `string` | the panel's id as asked |
| `trigger` | `string` |  |
| `[mark=0]` | `number` |  |

Returns `{problems: Object[], effects?: Object[]}`.

### `resolveWire(panel, id, trigger, o)`

Checks a form trigger (submit or cancel), an action button's press or a control's change against the screen as the specification's fire cases do. Answers the effects and the values they read as event, or the refusal (RCH-5001; nothing runs). The form's own rules are not evaluated here: the host's check hook answers them (paint.js).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?Object` | the panel as drawn (null for a control's change) |
| `id` | `string` | the panel's id (or the control's) as asked |
| `trigger` | `string` | submit, cancel, action or change |
| `[o]` | `{mark: (number\|undefined), values: ?Object, control: ?Object}` | mark: the action's place; values: the submitted values; control: the ControlView |

Returns `{problems: Object[], effects?: Object[], event?: *}`.

### `pickEvent(event, path)`

The part of an event a path names: '' the whole event, else the dotted fields of it (null when it has none).

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `*` |  |
| `path` | `string` |  |

Returns `*`.

### `formFields(panel)`

The fields of a form panel as the ViewModel gives them.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object[]`.

## drishti_views-forms.js

### `formSchema(panel)`

The object schema drishti-inputs' Form draws for a form panel's fields.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a form panel |

Returns `Object`.

### `formValues(panel)`

The values a form starts with (the ViewModel's, the empty ones left out).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object`.

### `problemsByField(panel, problems)`

Where each problem the host answered belongs in the form: a rule's message at the rule's first field, a message that begins with a field's label at that field, any other at the first field. The form shows them in its summary and at those fields.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |
| `problems` | `Object[]` |  |

Returns `Object<string, string>`: field id to message.

### `disabledWords(ctx, b, why)`

A disabled action shows why in words (contract 1.5, ActionView.disabled): the host's words are the button's title and a visible line beside it (the button's description); nothing runs. Without words the button alone is answered back.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `b` | `HTMLElement` | the button |
| `why` | `(string\|boolean)` | the words |

Returns `HTMLElement`: what to put in the bar: the button, or a wrapper with the button and the words.

### `drawActions(ctx, panel, into)`

The buttons of a panel's header, in order (an empty list: none). Each fires its place (trigger action, mark = its place), after asking when it has a confirm; a button whose requires the host does not allow is disabled.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `panel` | `Object` |  |
| `into` | `HTMLElement` | the element that holds them (emptied first) |

Returns `void`.

## drishti_views-historical.js

### class `Historical`

One view's historical state.

#### `new Historical(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the ViewHandle |

#### `Historical.set(on, o)`

Sets the state.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |
| `[o]` | `{value?: *, actionsDisabled?: boolean}` | actionsDisabled default true |

Returns `boolean`: whether it changed.

#### `Historical.apply()`

Paints the state on the view (after each build, and when it changes).

Returns `void`.

#### `Historical.blocks(panel, trigger)`

Whether a trigger is refused now (and says so as an event).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?string` |  |
| `trigger` | `string` |  |

Returns `boolean`.

#### `Historical.stop()`

Stops listening.

Returns `void`.

### `WRITING_TRIGGERS`

The triggers that write (refused in a read-only past view).

## drishti_views-words.js

### `inlineNodes(doc, text, o)`

The inline parts of a line: code, strong, emphasis and links (an address an href may carry: http, https, mailto or relative; anything else is drawn as text).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `{inert?: boolean}` | inert: nothing can act (see drishti_views-inert.js): a link is words and its target as text, an image a placeholder, a hidden character a token |

Returns `Node[]`.

### `markupNodes(doc, text, o)`

Text in the basic markup as nodes: # headings (drawn one level under the panel's title), paragraphs, - and 1. lists, ``` code blocks, and the inline parts. No HTML is read: a tag in the text is text.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `{inert?: boolean}` | inert: as inlineNodes |

Returns `DocumentFragment`.

### `LINK_STATUS`

The words of the link statuses (a status outside them is drawn as its own word).

## drishti_views-inert-text.js

### `hiddenToken(ch)`

The code point of an invisible character as the words of its token: "U+202E RLO".

| Parameter | Type | Meaning |
|---|---|---|
| `ch` | `string` |  |

Returns `string`.

### `inertText(doc, text)`

Text as nodes with each invisible character shown as a token (a span of the class dv-inert-mark, its words the token).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |

Returns `Node[]`.

### `inertLink(doc, src, image)`

A markup link or image as inert nodes: a link is "words (target)" with the target in its own span; an image is "[image: words]" and its target. Both are spans of text, nothing to follow or load.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `src` | `string` | a markup link or image: brackets, then the address in parentheses (an image has a bang before them) |
| `image` | `boolean` |  |

Returns `HTMLElement`.

## drishti_views-inert.js

### `INERT_ELEMENT`

The element's tag.

### `INERT_MAX`

The default length cap, in characters.

### `inertContent(doc, text, o)`

Untrusted text as inert nodes, capped.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `InertOptions` |  |

Returns `{nodes: DocumentFragment, truncated: boolean, length: number, shown: number}`.

### `defineInert(o)`

Registers &lt;drishti-inert&gt; (or another tag); nothing when the window has none or the tag is taken.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{tag?: string, window?: Object}` |  |

Returns `boolean`: whether it was registered now.

## drishti_views-data.js

### `AGGS`

The aggregations a measure may name.

### `engineAgg(name)`

The engine's name for an aggregation a view names (the ViewModel says `distinct`; the engine and the server say `count_distinct`).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `aggregate(values, name)`

Aggregates values by a view's aggregation name.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array<*>` |  |
| `name` | `string` |  |

Returns `*`.

### `DATASET_FORMS`

The forms a dataset's rows come in.

### `READ_LIMIT`

How many rows a chart or a tree reads from a source by address at most.

### `valueText(v, fmt, type)`

A raw value as text, by a format name (drishti-core's named formats) and the field's type; the mask as the mask, nothing as ''.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `fmt` | `?string` |  |
| `[type]` | `string` |  |

Returns `string`.

### `rowKey(row, key, index)`

A row's key: its key fields' values as text, joined by U+001F (docs/CONTRACTS.md, datasets); the row's place when the dataset has no key.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `key` | `string[]` |  |
| `[index]` | `number` |  |

Returns `string`.

### `rowKeyField(panel)`

contract 1.13: the row key field a panel names (rowKey, else data.rowKey; '' for none), written as each row's data-dv-key.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `string`.

### `keysInPage(panel)`

Whether a panel's rows carry data-dv-key: a row key named, or a drag, reorder, reparent, move or drop offered.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `boolean`.

### `inferFields(rows)`

The fields of rows given without any: every own key of the first 50 rows, in order, typed from their values.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `Array<{name: string, type: string}>`.

### `derive(rows, q)`

A derived read (docs/VIEWS.md, datasets): the rows grouped by x (and by), each measure combined by its aggregation; without any aggregation the rows as they are. limit keeps the categories with the largest first figure (the others are left out).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `q` | `{x: ?string, by: ?string, y: Array<{field: string, agg: ?string}>, limit: number}` | also split (a field whose values stay apart) and carry (the fields the server wrote per mark, kept from the first member of a group) |

Returns `Object[]`.

### `allowedAddress(url, where)`

Whether an address may be read: http(s) (or the page's own scheme) at the page's origin, the view's origin or an origin the host allowed (options.data.allow: origins, or 'any-https').

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `where` | `{page: string, view: ?string, allow: string[]}` |  |

Returns `?string`: the address resolved, or null when it is refused.

### class `Dataset`

One dataset of a view: its fields, its rows (inline) or its source (by address or handed by the page), and the panels that read it.

#### `new Dataset(name, def, env)`

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `def` | `Object` | the specification's Dataset |
| `env` | `Object` | {library(name), data: options.data, where: {page, view, allow}, fetch} |

#### `Dataset.field(name)`

A field by name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`.

#### `Dataset.rows()`

Every row held or read (a source by address is read up to READ_LIMIT rows, a page at a time).

Returns `Promise<Object[]>`.

#### `Dataset.source()`

The rows as a source: an array (rows held) or a drishti-data DataSource (by address, or one the page handed).

Returns `Promise<(Object[]\|Object)>`.

#### `Dataset.on(fn)`

Listens to the dataset's changes: fn({reset, add, update, remove}) with whole rows (update) and keys (remove).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

#### `Dataset.apply(p)`

A rows patch (contract 1.1): reset first, then remove, update (merged by key; an unknown key added), add (appended; an existing key updated). Only rows the dataset holds can change: a windowed source is told by its own server.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{reset: Object[], remove: string[], update: Object[], add: Object[]}` |  |

Returns `boolean`: whether the dataset holds rows that a patch can change.

### `datasetsOf(vm, env)`

The datasets of a view, by name (made when the view is drawn; nothing is read until a panel asks).

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` | the ViewModel |
| `env` | `Object` | see Dataset |

Returns `Map<string, Dataset>`.

## drishti_aggregate.js

### `isMasked(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

## drishti_views-live.js

### `LIVE_KINDS`

The message kinds a view's stream carries.

### class `LiveLink`

One view's subscription to its stream.

#### `new LiveLink(handle, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `handle` | `Object` | the view's handle (ViewHandle) |
| `o` | `LiveOptions` |  |

#### `LiveLink.resync()`

Reads the view again and paints it (a gap the stream could not fill, or a new epoch).

Returns `void`.

#### `LiveLink.stop()`

Stops the subscription (and the connection it made).

Returns `void`.

## drishti_views-buttons.js

### `tbtn`

A button of type "button" with the caller's class, words, attributes and listeners.

## drishti_views-controls.js

### `CONTROL_KINDS`

The control kinds drawn (contract 1: ControlView.kind); another kind is drawn as a search field.

### `TYPING_PAUSE_MS`

Milliseconds of rest before a typed value (search, a number) counts.

### `handed`

The value handed to a view's change(): a multi-select's list, else the text.

### class `Controls`

The controls of one painted ViewModel, drawn into the view's header, side bar and panels' headers.

#### `new Controls(view, list, panels)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the view's handle (ViewHandle): its ctx, frames, library loading, change() and the reader's values (view.ctl) |
| `list` | `Object[]` | the ViewModel's controls |
| `panels` | `{drawn: string[], all: boolean}` | the panels drawn (all: no panels option) |

#### `Controls.keep(id, text)`

Keeps a control's value when the control says remember (the view calls it for every pick and change()).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `text` | `string` |  |

Returns `void`.

#### `Controls.value(id)`

The reader's value of a control now.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`: its text (empty when none).

#### `Controls.mount(screen, frames, focus)`

Draws every control's holder in its place (the frames exist), then fills them with drishti-inputs' components.

| Parameter | Type | Meaning |
|---|---|---|
| `screen` | `Object` | the view's Screen (its header element) |
| `frames` | `Map<string, Object>` | the panels' frames |
| `[focus]` | `string` | the control that had the focus before a full paint: it gets it back |

Returns `?HTMLElement`: the side bar, when a control is placed there (the caller lays it out beside the panels).

#### `Controls.show(id)`

A value taken by the view (a pick, or the host's change()): the widget shows it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `Controls.reconcile(list)`

The controls a bind answered: new options draw the control again (not while the reader is in it), a corrected value is shown.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Object[]` |  |

Returns `void`.

#### `Controls.say(text)`

Says in the status region (read by a screen reader) what the last change did.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `Controls.focused()`

The control that holds the focus.

Returns `?string`: its id, or null.

#### `Controls.focus(id)`

Puts the focus on a control's component.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `Controls.dispose()`

Stops the pending picks and takes every component out (an open list closes).

Returns `void`.

### `controlValues(given)`

The control values a host gives: a query text ("legs=2&ctl.when=2026-01-01..") or an object, keyed by the control's id (ctl. dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `given` | `(string\|Object<string, *>)` |  |

Returns `Object<string, string>`.

### `controlQuery(values, ids)`

The query text of control values (ctl.&lt;id&gt;=&lt;value&gt;&...), commas and colons kept readable.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object<string, string>` |  |
| `[ids]` | `string[]` | these, in this order (default every value) |

Returns `string`.

### `controlText(c)`

A ControlView's value as text: a multi-select's values joined with commas, a range from..to, empty when none.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` |  |

Returns `string`.

## drishti_views-element.js

### `VIEW_ELEMENT`

The element's tag.

### `VIEW_ATTRIBUTES`

The attributes the element reads (each as the option of the same name; live is the events address).

### `define(o)`

Registers &lt;elements-view&gt; (or another tag) in a window's custom elements; nothing when the window has none or the tag is taken.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{tag: string, window: Object}` | tag: another name for a host's own; window: default the page's |

Returns `boolean`: whether it was registered now.

## drishti_index.js

### `registerKind(name, def)`

Registers a panel kind's painter: a host's own kind, drawn in the frame, with the states, the layout and the patches of every kind.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a lower-case word ("seat-map") |
| `def` | `import('./drishti_views-kinds.js').KindPainter` | paint(body, panel, ctx) answers {update(panel), dispose()} or nothing |

Returns `void`.

```js
registerKind('note', { paint(body, panel, ctx) { body.textContent = panel.data.text; } });
```

### `install(root)`

Registers &lt;elements-view&gt; in a page (the bundle calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

## Types of drishti-views-core

### `InertOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[markup='basic']` | `('basic'\|'plain')` | basic: headings, paragraphs, lists, code, emphasis; plain: the words as they are, lines kept |
| `[max=20000]` | `number` | the length cap in characters |

### `KindPainter` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `paint` | `function(HTMLElement, Object, Object): ?{update: function(Object): void, dispose: function(): void}` | draws panel.data into the body (the element, the panel, the paint's context); answers what updates and disposes it, or nothing |
| `[chart]` | `boolean` | true for a kind whose drawing is a picture (it keeps a data table as its text alternative) |

### `LiveConnect` : `Object`

More options for drishti-events' connect. auth and headers carry the page's credentials: a page's script sets them, never a Sutra.

| Name | Type | Meaning |
|---|---|---|
| `[auth]` | `(string\|function(): *)` | a token, or a function that gives one |
| `[headers]` | `Object<string, string>` | headers of the connection |
| `[namespace]` | `string` | the namespace of the topics |
| `[share]` | `boolean` | share one connection between the page's views |

### `LiveOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[events]` | `import('../../drishti-events-core/src/drishti_index.js').Events` | the page's Events (drishti-events) to subscribe through |
| `[url]` | `string` | the server's events address, connected for this view when no events is given |
| `[topic]` | `string` | the view's topic (default "views.&lt;ref.id&gt;") |
| `[raw=false]` | `boolean` | the address is a plain stream: SSE events named "view" and "frame", no protocol, nothing replayed |
| `[resync]` | `function(): *` | the ViewModel again (a ViewModel, an address or a promise of either), after a gap that could not be filled; default the address the view was painted from |
| `[connect]` | `LiveConnect` | more options for drishti-events' connect (auth, headers, namespace, share) |

### `PaintOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[shadow=true]` | `boolean` | draw inside a shadow root (false: into the element itself, styled by the page's sheets) |
| `[sheets]` | `CSSStyleSheet[]` | the host styles the view: these constructable sheets (Elements' tokens and the painter's and libraries' rules, as the host builds them) are adopted by the view's shadow root, or without one by the root the element is in (a host's shadow root or the document), and the painter links no stylesheet of its own or of a library: a host page whose style-src refuses links works |
| `[engine]` | `function(): Promise<Object>` | loads the chart engine (ECharts) the host's way (its Trusted Types policy); default: the painter loads the vendored engine the first time a view has a chart (drishti-core's loadScript of drishti-chart's scripts) |
| `[tableTools]` | `{filters: boolean, chart: boolean, tree: boolean, menus: boolean}` | tree: a table whose rows have children is drawn as drishti-tree's table tree (the tree grid with the grid's column menus, or the org chart; a switch, a filter box that keeps the matching rows and their ancestors); menus: a menu on each column heading of a table (sort, hide, pin); filters: a funnel on each column heading of a table (its values with counts, Select all, a search, a condition on a number column such as "&gt; 1m"), filters that combine across columns; chart: Chart any table (a table's rows as shown, or a grid's range, opened as a chart in a dialog beside it: drishti-chart's openTableChart) |
| `[density]` | `('comfortable'\|'compact'\|'terminal')` | the density of the view (default: the page's) |
| `[messages]` | `Object<string, string>` | the painter's own words, over the bundled English ones |
| `[header='full']` | `('full'\|'strip'\|'none')` | how much of the header is drawn |
| `[panels]` | `string[]` | draw only these panel ids |
| `[validate='warn']` | `('off'\|'warn'\|'refuse')` | warn: paint and report the issues; refuse: do not paint an invalid view |
| `[complete=false]` | `boolean` | fill the fields contract 1 requires and the producer left out (ref, provenance, timings, a title's pill ...) with null or the type's empty value before checking, on a copy: a view made by hand, or by a producer that sends the minimum, then draws without the console warning "has no ref" (the contract still requires them of a producer that claims to follow it) |
| `[liveMinMs]` | `number` | the live redraw rule for frames pushed with handle.patch (live frames and the streaming ops): at most one paint per this many ms, always the newest values (Drishti.pace); unset: a paint in the next animation frame, as before |
| `[keys=false]` | `boolean` | the view's function keys answer the keyboard (inside the view) |
| `[links]` | `{href: function(Object): ?string, resolveView: function(Object): *, pivot: ?function(string): ?string, help: ?function(Object): ?string, sutra: ?function(string, string, ?Object): ?string}` | href: an address for a Link (else a link is a button that raises the link event); resolveView: a ViewModel, an address or a promise of either for a Link, painted in place with a back step Host hooks in the same object: pivot(source) answers an address, and a table that names its pivot source ({data.pivot.source}) draws a Pivot button to it; sutra(name, version, ref) answers an address, and a provenance "Layout" field "Sutra &lt;name&gt; v&lt;N&gt;" draws the Sutra as a link to it; connector(name, ref) answers an address, and a provenance "Source" field "&lt;connector&gt;[, gen N]" draws the connector's name as a link to it |
| `[fetch]` | `function(string, Object): Promise<Response>` | the host's fetch, for a view given by its address |
| `[headingLevel=2]` | `number` | the level of the view's title (1 to 5); panels are one below it, sections and groups one more, never past 6 |
| `[panelLevel]` | `number` | the level of every panel's title (2 to 6), for a host page whose own outline puts panels below its sections (a title h1, panels h3): a group's title (and a section's heading) then sits one level above its panels and the panels inside an untitled group or a section stay at this level, a titled group nests as ever (default: panels one below the title, a group nests one deeper) |
| `[label]` | `string` | the region's accessible name (default: the title) |
| `[locale]` | `string` | how times are printed (default: the page's) |
| `[libraries]` | `Object<string, Object>` | the libraries a kind draws with, given by the host (drishti-chart, drishti-graph); else the ones on the page, else loaded by drishti-core's loader the first time a view has such a panel |
| `[geo]` | `(function(): Promise<Object>\|boolean)` | the map helper of map panels (world, region, find, option, codeOf): by default drishti-chart's geo part (loaded the first time a view has a map, with the vendored Natural Earth shapes); a host's own function overrides it; false: no maps (a map panel says so in words) |
| `[mapsBase]` | `string` | the folder of the map shapes for the default helper (default: the static root's vendor/echarts/maps/) |
| `[gl]` | `function(): Promise<void>` | loads the 3D engine for a surface's 3D view |
| `[host]` | `{notify: ?function(Object, Object): void, run: ?function(Object, Object): void, bind: ?function(Object): *}` | the host's hooks for the screen's state and effects (contract 1.2). notify(effect, where) shows a notify effect {do, text, tone}; run(effect, where) runs a host effect {do, action, with} (Elements never runs one); bind({state, params}) is the next bind after a click wrote state: state is every value as text (null: cleared, its default stands), params the same as state.&lt;id&gt; request parameters; it answers the new ViewModel (or a promise of one), of which only the panels the changed states' reads name are drawn again (req.panels names them, null for the whole view: a host may ask its server for only those). Without bind the values are kept and nothing is drawn again (a control's change re-reads a view given by its address). where is {panel, trigger, mark}. |
| `[overlay]` | `function(string, {state: Object, params: Object}): (Array\|Object\|Promise)` | contract 1.5: binds an overlay when it opens: the host asks its server for the overlay's panels (a bind request that names `overlay=&lt;id&gt;` with the state) and answers them (an array of PanelViews, or an object with `panels`); without it the overlay is drawn from the panels the ViewModel holds. host.post({panel, trigger, values}) posts a form (the host sends it with its own sign-in) and answers the FormAnswer; host.file(file, {accept, field, panel}) keeps a file a `file` field was given and answers its handle (text); the painter never uploads one |
| `[rdp]` | `function({table: string, query?: Object, base?: string}, {asOf: *}): Object` | the page's source of a Data Protocol table for a dataset `{rdp: {table, query?, base?}}`: makes the drishti-data rdpSource (the view's as-of value is given while it reads the past); drishti-views imports nothing of drishti-data. Without it such a dataset's panels say so |
| `[asOf]` | `(boolean\|Object)` | the view follows an as-of control: true (the page's shared bus) or a bus (or {bus}) that carries asof.changed; a past value marks the view historical (dv-historical, a banner line, the historical event) and, when it says actionsDisabled, refuses what writes (the blocked event); handle.past is the state (set(on, {value, actionsDisabled}) by hand). A ViewModel with historical: true starts so |
| `[live]` | `import('./drishti_views-live.js').LiveOptions` | the view's live stream over drishti-events (subscribed after the first paint) |
| `[linked]` | `{panel: function(Object, Object): void, gone: function(string): void}` | a linked painter (drishti-linked's linkedPainter): the view calls panel(frame, panel) each time it draws a panel and gone(id) when the panel leaves; it registers the panel with the page's coordinator and draws the panel's marks. This library never imports drishti-linked |
| `[controls]` | `(string\|Object<string, (string\|number\|boolean\|null\|string[]\|number[])>\|boolean)` | the view's controls (ViewModel.controls) are drawn by the painter with drishti-inputs' components (in the bar under the title line, a side bar or a panel's header); a query text ("legs=2&ctl.when=2026-01-01..") or an object gives the values the reader had set (sent with every bind and added to a view's address); false: none drawn (the host draws its own and calls change()). A pick runs the control's change effects, then the host's bind with every value the reader set (ctl.&lt;id&gt;); without bind, a view given by its address is read again with them. The control-change event {control, value, values, query} tells the host first. |

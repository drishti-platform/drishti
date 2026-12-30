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

# drishti-app

The application workbench: the API client, the route state, the command line, the as-of control, the application shell, the command palette, the dock, the selection chip and the tour

Bundle `elements/drishti-app/drishti_app.js`, global `Drishti.elements.app`, declarations `elements/drishti-app/drishti-app.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 71,934 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-keys`](drishti-keys.md), [`drishti-resize`](drishti-resize.md) |

## drishti_api.js

### `AS_OF_HEADER`

The default name of the header that carries the page's as-of date (option asOfHeader).

### class `ApiError`

A failed call, in words.

#### `new ApiError(message, info)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` | the words a person reads |
| `[info]` | `{status: number, code: ?string, detail: ?string, body: *, issues: Array, aborted: boolean, timedOut: boolean}` |  |

### `errorWords(body, status, fallback)`

The words of an error answer: its code and the server's detail ("E-1001 ..."), else the fallback.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `*` | the answer's JSON ({code, detail} or {error: {code, message}}) |
| `status` | `number` |  |
| `[fallback]` | `string` | words when the server gave none (default "The server answered &lt;status&gt;.") |

Returns `{message: string, code: ?string, detail: ?string}`.

### class `ApiClient`

An API client.

#### `new ApiClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `ClientOptions` |  |

#### `ApiClient.request(method, path, body, c)`

Calls the server; resolves with the answer (JSON by default; null for 204) or rejects with an ApiError in words.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` | GET, POST, PUT, PATCH, DELETE |
| `path` | `string` |  |
| `[body]` | `*` | sent as JSON (FormData as it is) |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `ApiClient.send(method, path, body, c)`

The call's outcome as an envelope that never rejects ({ok, status, body, error}), for code that branches on the status.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` |  |
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;Envelope&gt;`.

#### `ApiClient.get(path, c)`

A GET (retried on a network failure or a busy server).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `ApiClient.post(path, body, c)`

A POST (never retried unless asked).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `ApiClient.put(path, body, c)`

A PUT.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `ApiClient.patch(path, body, c)`

A PATCH.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `ApiClient.del(path, c)`

A DELETE.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

### `createClient(o)`

A new API client.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `ClientOptions` |  |

Returns `ApiClient`.

### `api` : `ApiClient`

The client a console page shares: same origin, the browser's session. In the console the as-of date travels in its cookie (the console sends it on as X-Drishti-As-Of); a page that calls a Drishti server directly makes its own client with {asOf}.

### `call(method, url, body, c)`

One line of a screen's "call and throw in words" helper: the fetch the console's screens used to write each for itself.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` |  |
| `url` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

## drishti_route-state.js

### `ROUTE_MAX`

The longest serialized state (characters) an address may carry.

### `serializeRoute(state)`

A state as one short string of URL-safe characters.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` | plain JSON (an object) |

Returns `string`: '' for an empty state.

### `restoreRoute(text)`

The state a string stands for, or null when it is empty, damaged or not an object (a link somebody edited opens the screen as new).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `?string` |  |

Returns `?Object`.

### class `RouteState`

The route state of a window: one query parameter of its address.

#### `new RouteState(win, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `[o]` | `{param: string, push: boolean}` | param: the query parameter (default "s"); push: write adds a history entry (default: replaces the current one, so the back button leaves the screen) |

#### `RouteState.read()`

The state in the address now (null when none or damaged).

Returns `?Object`.

#### `RouteState.write(state, w)`

Writes the state into the address (an empty state takes the parameter off); other parameters stay.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` |  |
| `[w]` | `{push: boolean}` |  |

Returns `string`: the address now.

#### `RouteState.onChange(fn)`

Hears the back and forward buttons: fn gets the state of the address then.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(?Object): void` |  |

Returns `function(): void`: stops.

#### `RouteState.destroy()`

Stops listening.

Returns `void`.

### `routeState(win, o)`

A route state for a window.

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `[o]` | `Object` | see RouteState |

Returns `RouteState`.

## drishti_command-line.js

### `parseCommandLine(text)`

Splits what was typed into its first word and the rest.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `{word: string, arg: string}`.

### class `CommandLine`

The command line.

#### `new CommandLine(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `Object` |  |
| `[o.mnemonics]` | `Mnemonic[]` | registered at once |
| `[o.suggest]` | `function(string): (Promise&lt;Suggestion[]&gt;\|Suggestion[])` | the host's own suggestions for the text now (a search) |
| `[o.fallback]` | `function(string): *` | what Enter does with words that are no mnemonic and no suggestion was chosen |
| `[o.history]` | `string[]` | words run before, newest first |
| `[o.historyLimit=20]` | `number` |  |
| `[o.onHistory]` | `function(string[]): void` | told when the history changes (a host that keeps it) |
| `[o.limit=8]` | `number` | suggestions shown |
| `[o.label='Command line']` | `string` | the input's name for a screen reader |
| `[o.placeholder='Type a command']` | `string` |  |
| `[o.goLabel='Go']` | `string` | the GO button's words |
| `[o.unknown]` | `string` | the words for an unknown mnemonic with no fallback (a function of the word is allowed) |

#### `CommandLine.register(m)`

Registers a mnemonic; the function returned takes it off.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Mnemonic` |  |

Returns `function(): void`.

#### `CommandLine.mnemonics()`

The mnemonics, by word.

Returns `Array&lt;{word: string, arg: ?{name: string, required: boolean}, title: string}&gt;`.

#### `CommandLine.history()`

The words run before, newest first.

Returns `string[]`.

#### `CommandLine.focus()`

Puts the focus in the line.

Returns `void`.

#### `CommandLine.run(text)`

Runs what was typed (the GO key): a mnemonic with its argument, else the host's fallback.

| Parameter | Type | Meaning |
|---|---|---|
| `[text]` | `string` | default: the input's text |

Returns `Promise&lt;{ok: boolean, kind: string, message: ?string}&gt;`: kind: mnemonic, suggestion, fallback, unknown, missing.

#### `CommandLine.destroy()`

Takes the line out of the page.

Returns `void`.

### `commandLine(doc, o)`

A new command line.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `Object` | see CommandLine |

Returns `CommandLine`.

## drishti_asof.js

### class `AsOf`

The as-of control.

#### `new AsOf(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `AsOfOptions` |  |

#### `AsOf.setPaused(on)`

Paused: the page stops taking live changes and stays on the present (the value is still live); a past view is left first. One asof.changed, with paused set.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `boolean`: whether it changed.

#### `AsOf.mode()`

The mode in words: live, paused or date.

Returns `string`.

#### `AsOf.get()`

The value now.

Returns `(string\|Object)`.

#### `AsOf.set(v, source)`

Sets the value; one asof.changed when it differs.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | "live" or {date, instant, position} |
| `[source='api']` | `string` | who changed it (live, field, slider, step, play, keys, api), carried in the event |

Returns `boolean`: whether it changed.

#### `AsOf.step(n)`

Moves by steps (negative: back); from live it starts at the newest place. At either end it stays.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `boolean`.

#### `AsOf.play()`

Starts Play: one step forward each playMs until the newest place, then it stops.

Returns `void`.

#### `AsOf.pause()`

Stops Play.

Returns `void`.

#### `AsOf.toggle()`

Plays when stopped, pauses when playing.

Returns `void`.

#### `AsOf.bindKeys(keys, k)`

Registers the step keys with a key registry (ELM-002): {back, forward, live} are key names (default Alt+ArrowLeft, Alt+ArrowRight, Alt+L); a clash with another binding throws there. Returns a function that takes them off.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `{register: function(Object): function(): void}` |  |
| `[k]` | `{back: string, forward: string, live: string, scope: string, group: string}` |  |

Returns `function(): void`.

#### `AsOf.mark(root)`

Marks a root element as a past view while the value is not live (data-asof-historical), for a host's styling, and keeps it so. Returns a function that stops.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Element` |  |

Returns `function(): void`.

#### `AsOf.destroy()`

Stops Play and the key bindings and takes the control out of the page.

Returns `void`.

### `asOfControl(doc, o)`

A new as-of control.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `AsOfOptions` |  |

Returns `AsOf`.

## drishti_app-shell.js

### class `AppShell`

The application shell.

#### `new AppShell(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `ShellOptions` |  |

#### `AppShell.on(type, fn)`

Hears an event: tab {id}, bar {id}, action {id}, state {state}.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `('tab'\|'bar'\|'action'\|'state')` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

#### `AppShell.setBar(items)`

Replaces the icon row.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `ShellBarItem[]` |  |

Returns `AppShell`.

#### `AppShell.setCount(id, count)`

Sets the count of one bar item (the bell, the inbox); announced when it grows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `count` | `number` |  |

Returns `AppShell`.

#### `AppShell.setSubBar(sub)`

Replaces the sub-bar: the facts about the page and its actions.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `?Object` | {title, facts: [{label, value, tone}], actions: [{id, label, href, run, disabled}]}; null hides it |

Returns `AppShell`.

#### `AppShell.disableActions(disabled, ids)`

Disables or enables the sub-bar's actions that write (a past view is read only): every action with write: true, or all when ids is null.

| Parameter | Type | Meaning |
|---|---|---|
| `disabled` | `boolean` |  |
| `[ids]` | `?string[]` |  |

Returns `AppShell`.

#### `AppShell.setTabs(tabs, current)`

Replaces the link tabs; the current one carries aria-current="page".

| Parameter | Type | Meaning |
|---|---|---|
| `tabs` | `Array&lt;{id: string, label: string, href: string, count: number}&gt;` |  |
| `[current]` | `string` |  |

Returns `AppShell`.

#### `AppShell.setCurrent(id)`

Marks a tab current.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `AppShell`.

#### `AppShell.setFooter(f)`

Replaces the footer.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `?{text: string, items: Array&lt;{text: string, href: string}&gt;}` | null hides it |

Returns `AppShell`.

#### `AppShell.notify(n)`

Shows a notification in the shell's tray (announced politely; it goes by itself).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `{text: string, tone: string, action: {label: string, run: function(): void}, timeout: number, href: string}` |  |

Returns `?{element: HTMLElement, close: function(): void}`.

#### `AppShell.get()`

The page's state (a copy).

Returns `Object`.

#### `AppShell.setState(patch, w)`

Merges keys into the page's state and writes it to the address (a key set to null leaves it); one state event.

| Parameter | Type | Meaning |
|---|---|---|
| `patch` | `Object` |  |
| `[w]` | `{push: boolean}` |  |

Returns `Object`: the state now.

#### `AppShell.destroy()`

Takes the shell out of the page.

Returns `void`.

### `appShell(doc, o)`

A new application shell.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `ShellOptions` |  |

Returns `AppShell`.

## drishti_command-palette.js

### `fuzzyScore(query, text)`

How well a query's letters follow a text, or -1 when they do not occur in order. Runs of letters and letters at the start of a word score higher, an earlier match scores higher.

| Parameter | Type | Meaning |
|---|---|---|
| `query` | `string` |  |
| `text` | `string` |  |

Returns `number`.

### `rankCommands(commands, query, limit)`

The commands that match a query, best first (title, then synonyms and the detail count less); every command when the query is empty.

| Parameter | Type | Meaning |
|---|---|---|
| `commands` | `PaletteCommand[]` |  |
| `query` | `string` |  |
| `[limit=50]` | `number` |  |

Returns `PaletteCommand[]`.

### `keymapCommands(registry, doc)`

The commands of the console's keymap registry (Drishti.keys: register/list): each registered key with a description, run by firing its chord at the document, so the registry's own scope and conditions apply.

| Parameter | Type | Meaning |
|---|---|---|
| `registry` | `{list: function(): Array&lt;{id: string, keys: string[], description: string, group: string}&gt;}` |  |
| `doc` | `Document` |  |

Returns `PaletteCommand[]`.

### class `CommandPalette`

The palette: a dialog with a search box and a list, over a page's registered commands.

#### `new CommandPalette(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{placeholder: string, label: string, empty: string, limit: number, source: function(): PaletteCommand[], onRun: function(PaletteCommand): void, groupOrder: string[]}` | source: more commands asked for each time it opens (the page's current state); groupOrder: the groups' names in the order the empty query lists them (a group not named follows, in the order its first command was registered) |

#### `CommandPalette.register(commands)`

Registers commands; the function returned takes them off.

| Parameter | Type | Meaning |
|---|---|---|
| `commands` | `(PaletteCommand\|PaletteCommand[])` |  |

Returns `function(): void`.

#### `CommandPalette.isOpen()`

Whether it is open.

Returns `boolean`.

#### `CommandPalette.open()`

Opens it with an empty search (what had the focus gets it back on close).

Returns `void`.

#### `CommandPalette.close()`

Closes it; focus goes back to what had it.

Returns `void`.

#### `CommandPalette.toggle()`

Opens it when closed, closes it when open.

Returns `void`.

#### `CommandPalette.destroy()`

Closes it and takes it out of the page.

Returns `void`.

### `bindPaletteKey(win, palette, registry)`

Binds Ctrl+K and Cmd+K to a palette: through the console's keymap registry when it is given (so the "?" list shows it and a clash is found), else a keydown on the window. Returns a function that takes the binding off.

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `palette` | `CommandPalette` |  |
| `[registry]` | `{register: function(Object): function(): void}` |  |

Returns `function(): void`.

## drishti_dock.js

### class `DockModel`

The dock's layout as data.

#### `new DockModel(root)`

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `DockNode` | the layout (default: empty) |

#### `static DockModel.of(ids)`

A model with the panels in one group.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `DockModel`.

#### `DockModel.onChange(fn)`

Listens to changes.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(DockModel): void` |  |

Returns `function(): void`: stops listening.

#### `DockModel.panels()`

Every panel id, in layout order.

Returns `string[]`.

#### `DockModel.groupOf(id)`

The tab group holding a panel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?DockNode`.

#### `DockModel.add(id, besideId)`

Adds a panel as a tab of the group of another (or of the first group).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[besideId]` | `string` |  |

Returns `void`.

#### `DockModel.activate(id)`

Makes a panel the shown one of its group.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `DockModel.close(id)`

Takes a panel out (an emptied group goes, its sibling takes its place).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `DockModel.split(id, dir, besideId, before)`

Splits the group of a panel and puts the panel in the new half (after: right or below; before: left or above).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the panel to move into the new half |
| `dir` | `('row'\|'column')` |  |
| `[besideId]` | `string` | the panel whose group is split (default: the panel's own group) |
| `[before=false]` | `boolean` |  |

Returns `void`.

#### `DockModel.moveToGroupOf(id, intoId)`

Moves a panel into the group of another as a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `intoId` | `string` | a panel of the target group |

Returns `void`.

#### `DockModel.setRatio(node, ratio)`

Sets the share of a split (the node as found in root).

| Parameter | Type | Meaning |
|---|---|---|
| `node` | `DockNode` |  |
| `ratio` | `number` |  |

Returns `void`.

#### `DockModel.toJSON()`

The workspace as data, to keep (JSON).

Returns `DockNode`.

#### `static DockModel.fromJSON(saved, known)`

A model from a saved workspace; panels not in `known` are dropped and `known` panels it lacks are added to the first group, so a workspace saved before a panel existed still opens.

| Parameter | Type | Meaning |
|---|---|---|
| `saved` | `DockNode` |  |
| `known` | `string[]` |  |

Returns `DockModel`.

### class `Dock`

The dock drawn: groups with tabs, splits with handles, a keyboard path for every move.

#### `new Dock(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `DockOptions` |  |

#### `Dock.draw()`

Draws the layout again (the model calls it on every change).

Returns `void`.

#### `Dock.popOut(id)`

Moves a panel into a window of its own; closing that window brings it back as a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Window`.

#### `Dock.destroy()`

Stops listening and takes the dock out (pop-out windows are closed).

Returns `void`.

### `workspaceStore(key, storage)`

Keeps a workspace in the browser under a key (this person's, this browser's; a failure to store is silent).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `[storage]` | `Storage` | default localStorage |

Returns `{save: function(DockModel): void, load: function(string[]): ?DockModel, clear: function(): void}`.

## drishti_selection-chip.js

### class `SelectionHistory`

The last selections of a channel, newest first, each once.

#### `new SelectionHistory(limit)`

| Parameter | Type | Meaning |
|---|---|---|
| `[limit=10]` | `number` |  |

#### `SelectionHistory.push(channel, ids, label)`

Remembers a selection (an empty one is not kept; the same set again moves to the front).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[label]` | `string` | words for it ("12 rows") |

Returns `void`.

#### `SelectionHistory.list()`

The history, newest first.

Returns `Array&lt;{channel: string, ids: string[], label: string, at: number}&gt;`.

### class `SelectionChip`

The chip: the selection now, a Clear, and a History menu that brings an earlier selection back (published on the channel).

#### `new SelectionChip(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `ChipOptions` |  |

#### `SelectionChip.clear()`

Clears the selection of the channel (every card hears it).

Returns `void`.

#### `SelectionChip.restore(index)`

Brings an earlier selection back.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | its place in the history (0: the newest) |

Returns `void`.

#### `SelectionChip.draw()`

Draws the chip again.

Returns `void`.

#### `SelectionChip.destroy()`

Stops listening and takes the chip out.

Returns `void`.

## drishti_tour.js

### class `Tour`

A page walked in steps: the parts marked for a step shown, the others hidden, Back and Next and the step in words.

#### `new Tour(root, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Element` | the part of the page the tour walks |
| `[o]` | `TourOptions` |  |

#### `Tour.go(n)`

Shows a step (clamped to the steps there are).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `number`: the step shown.

#### `Tour.next()`

The next step.

Returns `number`.

#### `Tour.back()`

The step before.

Returns `number`.

#### `Tour.destroy()`

Stops the tour: every part shown again, the controls let go.

Returns `void`.

## Types of drishti-app

### `ClientOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[base='']` | `string` | put before every path that does not start with http(s):// or / |
| `[asOf]` | `(string\|function(): ?string)` | the as-of date sent with every call (a function: asked at each call) |
| `[asOfHeader='X-Drishti-As-Of']` | `string` | the name of the header that carries the as-of date |
| `[asOfHeaders]` | `function((string\|Object)): Object&lt;string, string&gt;` | when asOf gives an as-of value ("live" or {date, instant, position}, see drishti_asof.js) the host names the headers it becomes (asOfHeaders(value, names) in drishti_asof.js does it); without it an object value sends its date under asOfHeader |
| `[headers]` | `Object&lt;string, string&gt;` | sent with every call |
| `[credentials='same-origin']` | `string` | the fetch credentials: the browser's session |
| `[retries=2]` | `number` | how many more tries a GET gets after a network failure or 502, 503, 504 |
| `[retryDelay=300]` | `number` | the first pause in ms (then doubled) |
| `[timeout=0]` | `number` | ms before a call is given up (0: none) |
| `[onUnauthorized]` | `function(ApiError): void` | told of a 401 (the session ended) |
| `[fetch]` | `function(string, Object): Promise&lt;Response&gt;` | the fetch to use (default: globalThis.fetch) |
| `[unreachable]` | `string` | the words when the server cannot be reached |
| `[errorFrom]` | `function(*, number): ({code: ?string, detail: ?string, issues: ?Array}\|string\|null\|undefined)` | reads an error answer in the server's own shape: given the body and the status it returns {code, detail, issues?} (or just the words as a string); null or undefined leaves the answer to the two shapes errorWords knows. For an engine or a module that answers errors in its own way |

### `CallOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[signal]` | `AbortSignal` | aborts the call |
| `[headers]` | `Object&lt;string, string&gt;` |  |
| `[asOf]` | `?string` | this call's as-of date (null: none) |
| `[retries]` | `number` | this call's retries (a POST gets none unless given) |
| `[timeout]` | `number` |  |
| `[fallback]` | `string` | the words of an error without the server's own |
| `[as='json']` | `('json'\|'text'\|'blob'\|'response')` | what the call returns |

### `Envelope` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `ok` | `boolean` |  |
| `status` | `number` | 0 when the server was not reached |
| `body` | `*` | the JSON answer ({} when there was none); on a failure {detail} at least |
| `error` | `?ApiError` |  |

### `ShellBarItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` | what it is, in words (the text alternative of an icon) |
| `[icon]` | `(string\|Node\|function(Document): Node)` | a glyph, or the host's own drawing; without one the label shows |
| `[count]` | `number` | a count beside it ("3"); 0 and undefined show none |
| `[href]` | `string` | a link (a safe address only) |
| `[run]` | `function(ShellBarItem): void` | or a button's action |
| `[tone]` | `string` | good, warn or bad: the count's tone |

### `ShellOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[brand]` | `{text: string, href: string, label: string}` | the product's name and where it goes (the host's, from its config) |
| `[commandLine]` | `(CommandLine\|Object\|Node)` | a CommandLine, the options of one (the shell makes it: mnemonics, suggest, ...), or any node the host puts in the middle of the bar |
| `[asOf]` | `(AsOf\|Object\|Node)` | an AsOf control, the options of one, or any node for the as-of slot |
| `[bar]` | `ShellBarItem[]` | the icon row |
| `[subBar]` | `{facts: Array&lt;{label: string, value: string, tone: string}&gt;, actions: Array&lt;{id: string, label: string, href: string, run: function(): void, disabled: boolean}&gt;, title: string}` |  |
| `[tabs]` | `Array&lt;{id: string, label: string, href: string, count: number}&gt;` |  |
| `[current]` | `string` | the id of the current tab |
| `[footer]` | `{text: string, items: Array&lt;{text: string, href: string}&gt;}` |  |
| `[main]` | `Node` | the content |
| `[route]` | `RouteState` | the page's state in the address |
| `[state]` | `Object` | the state to start with (default: the address's) |
| `[navLabel='Primary']` | `string` | names the bar's navigation for a screen reader |
| `[skipLabel='Skip to content']` | `string` |  |
| `[toastMs=9000]` | `number` |  |

### `AsOfOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[kind='date']` | `('date'\|'instant'\|'position')` | what the control moves: a business date, an instant, or a host position |
| `[value='live']` | `*` | the value to start with |
| `[min]` | `string` | the earliest (a date or an instant, by kind) |
| `[max]` | `string` | the latest |
| `[step='day']` | `(string\|number)` | the step: day, hour, minute or a number of milliseconds (kind instant); days for date are always 1 |
| `[positions]` | `Array&lt;{id: string, label: string}&gt;` | kind position: the host's positions, oldest first |
| `[markers]` | `Array&lt;{at: string, label: string}&gt;` | marks on the slider: at is a date, an instant or a position id by kind |
| `[playMs=1000]` | `number` | the pause between steps of Play |
| `[bus]` | `EventBus` | where asof.changed is published (default: the page's shared bus) |
| `[onChange]` | `function(Object): void` | also told of a change, with the same payload |
| `[snap]` | `function((string\|Object)): (string\|Object)` | the host moves a value to one it has (the previous business day) |
| `[label='As of']` | `string` | the group's name for a screen reader |
| `[strip=false]` | `boolean` | the time strip face of the same control (a linked page): the words Live \| Paused \| Date, a scrubber that reads on release (a phone gets step buttons instead), Back to live, and the past in amber saying "figures are as of then" |
| `[announce=true]` | `boolean` | the control announces a change itself (a page that announces once, with its counts, says false) |

### `Mnemonic` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `word` | `string` | the short word typed first ("VAR"); letters and digits, any case |
| `[arg]` | `(string\|{name: string, required: boolean})` | the argument it takes: its name ("desk"), or {name, required} |
| `title` | `string` | what it does, in words ("Open the VaR of a desk") |
| `go` | `function(string, Object): *` | does it; given the argument text ('' when none) and {mnemonic, text} |

### `Suggestion` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `[detail]` | `string` |  |
| `go` | `function(): *` |  |

### `PaletteCommand` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `title` | `string` | what the list shows and the search reads ("Go to the VaR page") |
| `[group='Commands']` | `string` | Commands, Pages, Words or the page's own |
| `[detail]` | `string` | a quieter second line |
| `[words]` | `string[]` | more words that find it (synonyms) |
| `[keys]` | `string[]` | the key chords to show beside it ("Ctrl+S") |
| `[href]` | `string` | a page: opened with the address (a safe one only) when there is no run |
| `[run]` | `function(PaletteCommand): void` | what it does |

### `DockNode` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `type` | `('tabs'\|'split')` |  |
| `[panels]` | `string[]` | tabs: the panel ids, in tab order |
| `[active]` | `string` | tabs: the shown panel |
| `[dir]` | `('row'\|'column')` | split: row puts a left of b, column puts a above b |
| `[ratio]` | `number` | split: a's share, 0.1 to 0.9 |
| `[a]` | `DockNode` |  |
| `[b]` | `DockNode` |  |

### `DockOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `model` | `DockModel` |  |
| `render` | `function(string): HTMLElement` | the element of a panel (made once; moved between groups, never rebuilt) |
| `[title]` | `function(string): string` | a panel's tab text (default: its id) |
| `[popOut=true]` | `boolean` | the Pop out button |

### `ChipOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `channel` | `string` | the channel to follow (the one the cards share) |
| `[bus]` | `Object` | default drishti-core's |
| `[describe]` | `function(string[]): string` | the words for a selection ("Desk Rates, Credit") |
| `[history=10]` | `number` |  |

### `TourOptions` : `Object`

The options of a tour.

| Name | Type | Meaning |
|---|---|---|
| `[steps]` | `number` | how many steps (default: the highest step the marks name) |
| `[at=1]` | `number` | the step shown first |
| `[onStep]` | `function(number): void` | told each step shown (after its parts are shown: a chart there may resize) |
| `[words]` | `function(number, number): string` | the step in words (default "Step 2 of 4") |

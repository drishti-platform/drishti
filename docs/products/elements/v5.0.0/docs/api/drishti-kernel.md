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

# drishti-kernel

What every library stands on: the base path, the element maker and escape, accessibility helpers, the event bus and topics, selection links, the theme and its tokens, dialogs, drawers and toasts, the pointer tracker, the loader and the table of libraries, the registry and the words hook

Bundle `elements/drishti-kernel/drishti_kernel.js`, global `Drishti.elements.kernel`, declarations `elements/drishti-kernel/drishti-kernel.d.ts`; layer 0, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 101,889 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

## drishti_base.js

### `basePath()`

The base: '' (served at /) or '/drishti' (never a trailing slash). setBase() wins over the page's meta (read once: it is in the head, before every script); a worker reads globalThis.DRISHTI_BASE.

Returns `string`.

### `setBase(base)`

Names the base for the libraries where the page has no meta (a host application, a worker); null goes back to the page's.

| Parameter | Type | Meaning |
|---|---|---|
| `base` | `?string` | for example '/drishti' |

Returns `void`.

### `url(path)`

A root-absolute URL of the console under the base: '/api/x' -&gt; '/drishti/api/x'. Anything else (relative, '//host', 'https:', a URL that already carries the base, not a string) comes back as it is, so calling it twice is harmless.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `*` |  |

Returns `*`.

### `routePath(pathname)`

A path of this page (location.pathname) as the console's routes name it: '/drishti/bi/x' -&gt; '/bi/x'.

| Parameter | Type | Meaning |
|---|---|---|
| `[pathname]` | `string` | default location.pathname |

Returns `string`.

### `installBase(root)`

In a page: window.drishti_url and window.drishti_route (and Drishti.url, Drishti.routePath, Drishti.basePath) for the console's classic scripts; under a base, a link or form the server drew from data (a menu's href, a guide's link) with a root-absolute URL is put under the base the moment it is used (pressed, focused, submitted), so nothing reaches the host's root.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## drishti_util.js

### `isObject(v)`

Whether a value is a plain object (not null, not a list).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### `clamp(v, lo, hi)`

A number held between two bounds.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `number`.

### `pad(n, width)`

A whole number as text of a width, with leading zeros (pad(7) is "07").

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[width=2]` | `number` |  |

Returns `string`.

### `copyText(win, text)`

Writes text to the system clipboard when the page has one; a refusal (no permission, no clipboard) is not an error.

| Parameter | Type | Meaning |
|---|---|---|
| `[win]` | `Window` | default: the global |
| `text` | `string` |  |

Returns `boolean`: whether a write was started.

### `fetcher(custom, win)`

The fetch to use: the one given, else the page's own, bound to it; null when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `[custom]` | `function` |  |
| `[win]` | `Object` | default: the global |

Returns `?function`.

### `now()`

A fine clock in milliseconds (performance.now where there is one, else the date).

Returns `number`.

## drishti_pace.js

### `pace(draw, o)`

The live redraw rule: one draw per minMs (250), the newest value.

| Parameter | Type | Meaning |
|---|---|---|
| `draw` | `function(*)` |  |
| `[o]` | `{minMs: number}` |  |

Returns `{push: function(*), cancel: function()}`.

## drishti_dom.js

### `h(doc, tag, p, children)`

Makes an element: classes, text, attributes, data, CSSOM styles (never a style attribute), listeners and children.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `tag` | `string` |  |
| `[p]` | `{cls: string, text: string, attrs: Object&lt;string, string&gt;, data: Object&lt;string, string&gt;, style: Object&lt;string, string&gt;, on: Object&lt;string, function(Event): void&gt;}` |  |
| `[children]` | `Array&lt;(Node\|string\|null)&gt;` |  |

Returns `HTMLElement`.

### `buttonEl(doc, p, children)`

The plain button of drishti-core's own parts (the shell, the as-of control, the command line), which cannot use drishti-inputs' Button: a &lt;button type="button"&gt; made through h.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[p]` | `Object` | as for h (the type attribute is set) |
| `[children]` | `Array&lt;(Node\|string\|null)&gt;` |  |

Returns `HTMLButtonElement`.

### `escapeHtml(s)`

The one HTML escape of Drishti Elements: text made safe for an element's text and for a quoted attribute value (double or single quotes), and for XML text too (SVG, SpreadsheetML). Escapes & &lt; &gt; " ' ; null and undefined are the empty string.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `string`.

### `placeAt(el, x, y)`

Keeps a floating element inside the window: at (x, y), moved left or up when it would leave it.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `x` | `number` |  |
| `y` | `number` |  |

Returns `void`.

### `placeUnder(el, anchor, o)`

Places a floating element (position: fixed) under an anchor, or above it when there is no room below, inside the window.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `anchor` | `Element` |  |
| `[o]` | `{gap: number, matchWidth: boolean}` | gap default 4 px; matchWidth: at least as wide as the anchor |

Returns `void`.

### `attrAllowed(name)`

Whether an attribute name may carry a value from data (the allow-list, data-* and aria-*; never on*, style, src, srcdoc, formaction).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

### `safeUrl(u)`

The address itself when it is safe in an href (control characters and spaces around it ignored), else null.

| Parameter | Type | Meaning |
|---|---|---|
| `u` | `*` |  |

Returns `?string`.

### `foreignAttrs(doc, href)`

The anchor attributes an address needs: an address on another origin than the page opens in a new tab and carries no opener (target=_blank, rel="noopener noreferrer"); an address of this origin (or a relative one) gets none, so it stays in the same tab.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `href` | `*` |  |

Returns `Object&lt;string, string&gt;`.

## drishti_a11y.js

### `FOCUSABLE`

What can take focus, in a selector.

### `focusable(container)`

The elements inside a container that take focus by Tab, in order (hidden ones left out).

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |

Returns `Element[]`.

### `trapFocus(container, o)`

Keeps Tab and Shift+Tab inside a container until released; focuses its first focusable element (or opts.initial) now, and gives focus back to what had it when released.

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |
| `[o]` | `{initial: Element, returnFocus: boolean}` | returnFocus default true |

Returns `function(): void`: releases the trap.

### `announce(text, o)`

Says something to a screen reader without moving focus (one shared live region per politeness, made on first use).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{politeness: ('polite'\|'assertive'), document: Document}` |  |

Returns `void`.

### `rovingIndex(index, count, key, o)`

The index a key moves to in a roving tabindex: arrows by one (by orientation), Home and End to the ends; null when the key does not move.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the current index |
| `count` | `number` | how many items |
| `key` | `string` | KeyboardEvent.key |
| `[o]` | `{orientation: ('horizontal'\|'vertical'\|'both'), wrap: boolean, columns: number}` | columns: a grid of that many per row |

Returns `?number`.

### `rovingTabindex(container, o)`

Makes a container's items one Tab stop: the current item has tabindex 0, the others -1; arrows (and Home, End) move between them.

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |
| `[o]` | `{selector: string, orientation: string, wrap: boolean, columns: number, onMove: function(Element, number): void}` | selector: the items (default: [role=tab], [role=option], [role=menuitem], [role=gridcell], button) |

Returns `{focus: function(number): void, refresh: function(): void, destroy: function(): void, index: function(): number}`.

## drishti_events.js

### class `EventBus`

An event bus.

#### `new EventBus(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{onError: function(Error, string): void}` | who hears a listener's error (default: console.error) |

#### `EventBus.on(type, fn)`

Listens to an event ("*": every event; a dotted name with "*" for one segment or a last "&gt;" for the rest: a pattern).

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `Listener` |  |

Returns `function(): void`: stops listening.

#### `EventBus.once(type, fn)`

Listens to the next event of a type only.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `Listener` |  |

Returns `function(): void`: stops listening.

#### `EventBus.off(type, fn)`

Stops a listener (or, without one, every listener of the type).

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `[fn]` | `Listener` |  |

Returns `void`.

#### `EventBus.emit(type, payload)`

Tells every listener of the type, then every "*" listener.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `[payload]` | `*` |  |

Returns `number`: how many listeners heard it.

#### `EventBus.count(type)`

How many listeners a type has.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |

Returns `number`.

#### `EventBus.clear()`

Forgets every listener.

Returns `void`.

### `createBus(o)`

A new bus.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{onError: function(Error, string): void}` |  |

Returns `EventBus`.

### `bus`

The bus a page shares.

## drishti_topics.js

### `MAX_TOPIC_SEGMENTS`

The most segments a topic has.

### `MAX_TOPIC_LENGTH`

The most characters a topic has.

### `isTopic(topic)`

Says whether text is a topic (concrete: no wildcards).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `*` |  |

Returns `boolean`.

### `isPattern(pattern)`

Says whether text is a pattern: a topic whose segments may be "*", and whose last segment may be "&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `*` |  |

Returns `boolean`.

### `hasWildcard(name)`

Says whether a name carries a wildcard segment ("*" or "&gt;") and has more than one segment, or is "&gt;": a lone "*" is not a pattern here, it is the bus's "every event".

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

### `topicMatches(pattern, topic)`

Says whether a topic matches a pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` | 'prices.*.USDCAD', 'prices.&gt;', 'prices.fx.USDCAD' |
| `topic` | `string` | a concrete topic |

Returns `boolean`.

### `segment(text)`

Encodes any text as one topic segment: letters, digits, "_", "-" and ":" stay; every other byte of its UTF-8 becomes "~" and two capital hexadecimal digits (so "~" itself is "~7E"); the empty text is "~".

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

### `unsegment(seg)`

The text a segment encodes (the inverse of segment).

| Parameter | Type | Meaning |
|---|---|---|
| `seg` | `string` |  |

Returns `string`.

### `DEFAULT_FILTER_CHANNEL`

The channel a filter bar and the grids on it share when none is named.

### `selectionTopic(channel)`

The topic of a linked selection channel: 'ui.selection.&lt;channel&gt;'. Its payload is {channel, ids, source}.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |

Returns `string`.

### `filterTopic(channel)`

The topic of a filter channel: 'ui.filter.&lt;channel&gt;' (default channel 'default'). Its payload is {source, model, quickFilter}.

| Parameter | Type | Meaning |
|---|---|---|
| `[channel]` | `string` |  |

Returns `string`.

## drishti_link.js

### `linkGrid(grid, o)`

Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` |  |
| `o` | `{channel: string, bus: Object}` | the channel the charts share; bus default drishti-core's; also coordinator (a drishti-linked LinkCoordinator, handed in by the page): the grid's selection then goes to its selectIds (channel = group), the old topic is emitted from there; id: the grid's panel id on it (default made here); panel: {entry, view, ask} for the coordinator when the grid is new to it |

Returns `function(): void`: unlinks.

### `publishSelection(channel, ids, o)`

Publishes a selection on a channel (a page's own control, a test).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[o]` | `{bus: Object, source: *}` |  |

Returns `void`.

## drishti_theme.js

### `DEFAULT_THEME`

The default theme (the sheet's :root).

### `THEME_STORAGE_KEY`

Where a person's last theme is kept in this browser (as the console's start-up script reads it).

### `TEXT_TOKENS`

The tokens a theme uses for text, each held to 4.5:1 on every ground.

### `GROUND_TOKENS`

The grounds text sits on.

### `themes()`

Every theme: its name, light or dark.

Returns `Array&lt;{name: string, scheme: string}&gt;`.

### `scheme(name)`

Light or dark.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a theme |

Returns `('light'\|'dark')`.

### `currentTheme(doc)`

The theme in force on a document (data-theme on &lt;html&gt;, else the default).

| Parameter | Type | Meaning |
|---|---|---|
| `[doc]` | `Document` |  |

Returns `string`.

### `setTheme(name, o)`

Puts a theme in force: data-theme on &lt;html&gt;, kept in this browser unless persist is false; tells the page (event drishti:theme).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a theme (themes()) |
| `[o]` | `{persist: boolean, document: Document}` | persist false: a theme put in force for the page only (not kept, not saved) |

Returns `void`.

### `chooseTheme(o)`

The theme to show, by ONE rule: an explicit pick now, else the person's preference the host provided (data-user-theme on &lt;html&gt;), else the pick this browser kept, else the host's default (data-default-theme on &lt;html&gt;), else the default of the sheet. A name Elements does not know (or the caller's offered list does not hold) is passed over.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{document: Document, explicit: string, offered: string[]}` |  |

Returns `string`.

### `onThemeSaved(fn)`

Registers the ONE optional host hook, called with the theme's name after a person picked it (not when a theme is put in force at page load): the host stores the person's preference (the console calls its settings API). A second registration replaces the first.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `?function(string): *` | null removes it; a returned promise that rejects is ignored (the browser still remembers the pick) |

Returns `void`.

### `startTheme(doc)`

Starts the theme in a page: the menu's marks follow the theme in force (put in force before first paint by drishti_theme-boot.js, or by the Shell), and every element with data-theme-choice="&lt;name&gt;" switches theme when pressed. Nothing changes the theme by itself here.

| Parameter | Type | Meaning |
|---|---|---|
| `[doc]` | `Document` |  |

Returns `void`.

### `token(token, o)`

A token's value: in a page, as the page's style computes it (on the element given, else &lt;html&gt;); otherwise from the theme table.

| Parameter | Type | Meaning |
|---|---|---|
| `token` | `string` | "--d-ink" (the "--d-" may be left out) |
| `[o]` | `{theme: string, element: Element}` | theme: read the table for that theme, not the page |

Returns `string`: '' when unknown.

### `tokens(name)`

Every token of a theme.

| Parameter | Type | Meaning |
|---|---|---|
| `[name]` | `string` | default: the theme in force |

Returns `Object&lt;string, string&gt;`.

### `parseColor(c)`

A colour as red, green, blue (0 to 255) and alpha: #rgb, #rrggbb, rgb() and rgba().

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` |  |

Returns `?{r: number, g: number, b: number, a: number}`.

### `luminance(c)`

WCAG relative luminance.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` | a colour |

Returns `number`: 0 (black) to 1 (white).

### `contrastRatio(a, b)`

The WCAG contrast ratio of two colours, 1 to 21.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |

Returns `number`.

### `readableOn(ground, candidates, min)`

Of some colours, the one that reads best on a ground (the first that reaches the minimum, else the highest).

| Parameter | Type | Meaning |
|---|---|---|
| `ground` | `string` |  |
| `candidates` | `string[]` |  |
| `[min=4.5]` | `number` |  |

Returns `string`.

### `contrastProblems(name)`

The text tokens of a theme that read under 4.5:1 on one of its grounds (opaque colours only): empty when the theme is accessible.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `Array&lt;{text: string, ground: string, ratio: number}&gt;`.

## drishti_trusted.js

### `TRUSTED_POLICY`

The policy's name: allow it in the page's CSP (`trusted-types drishti-elements`).

### `useHtmlSanitizer(fn)`

Sets a function every HTML text passes through before it becomes markup (a host's sanitizer); null removes it.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `?function(string, string): string` | (html, why) =&gt; html |

Returns `void`.

### `trustedHtml(html, why)`

HTML text made ready for a sink (innerHTML): a TrustedHTML under Trusted Types, else the text.

| Parameter | Type | Meaning |
|---|---|---|
| `html` | `string` |  |
| `[why]` | `string` | the sink's purpose, for the sanitizer ('toast', 'toast-more', 'chart-tooltip') |

Returns `(string\|Object)`.

### `trustedScriptUrl(src)`

The address of a script file made ready for a script's src: a TrustedScriptURL under Trusted Types, else the text. The page's `script-src` still decides which addresses may load.

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `string` |  |

Returns `(string\|Object)`.

## drishti_overlay.js

### `openDialog(dialog, o)`

Opens a &lt;dialog&gt; as a modal (when it is not open already) and focuses its first field (or opts.focus); focus goes back to what had it when the dialog closes.

| Parameter | Type | Meaning |
|---|---|---|
| `dialog` | `HTMLDialogElement` |  |
| `[o]` | `{focus: (Element\|string), within: Element}` | focus: the element (or a selector inside the dialog) to focus; within: look for the first field only inside this part of the dialog (its body) |

Returns `HTMLDialogElement`.

### `closeDialog(dialog, value)`

Closes a &lt;dialog&gt; when it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `dialog` | `HTMLDialogElement` |  |
| `[value]` | `string` | its returnValue |

Returns `void`.

### `openDrawer(el, o)`

Opens a drawer (any element): shown, marked open (data-open, aria-hidden false), Tab kept inside, Escape and the returned function close it; focus goes back to what had it.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[o]` | `{onClose: function(): void, initial: Element, escape: boolean}` | escape default true |

Returns `function(): void`: closes the drawer.

### class `ToastTray`

A tray of toasts.

#### `new ToastTray(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` |  |
| `[o.parent]` | `Element` | where the tray goes (default: document.body) |
| `[o.className='drishti-toasts']` | `string` | the tray's classes |
| `[o.bare=false]` | `boolean` | no tray element: the toasts go straight into parent |
| `[o.max=3]` | `number` | at most this many at once; more are counted in one "more" toast |
| `[o.single=false]` | `boolean` | a new toast replaces the one shown |
| `[o.timeout=9000]` | `number` |  |
| `[o.more]` | `{href: string, className: string, html: function(number): string, timeout: number}` | the "N more" toast |
| `[o.document]` | `Document` |  |

#### `ToastTray.show(t)`

Shows a toast.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ToastOptions` |  |

Returns `?{element: HTMLElement, close: function(): void}`: null when the toast was counted in "more".

### `toast(t)`

Shows a toast in the page's shared tray (made on first use).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `(ToastOptions\|string)` | the options, or the text |

Returns `?{element: HTMLElement, close: function(): void}`.

## drishti_pointer.js

### `trackPointer(e, h, o)`

Tracks one pointer from a press until it is let go.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `PointerEvent` | the pointerdown |
| `h` | `TrackHandlers` |  |
| `[o]` | `{threshold: number, capture: Element}` | threshold: pixels before a press is a drag (default 5; 0: at once); capture: an element that captures the pointer (the moves over frames and outside the window still come here) |

Returns `{cancel: function(): void}`.

## drishti_loader.js

### `configure(o)`

Where the libraries are: base, the elements folder ("/elements/"); staticBase, the static root the style sheets are named from (default: the folder above base); modules, the domain modules on for the person (a library of any other module is refused; null: the page's own meta, or nothing said). endpoints names the addresses of the host's server for the components that talk to one: live (the live-set API), changes (the change history), pivotPage (the page a pivot opens in), capabilities (what the data server offers). A component with no address for what it needs says so in words and does the rest of its work without it. minified true: the bundles and parts of Elements' own libraries load as their minified files (the release tree and `pack --min` hold them).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base: string, staticBase: string, modules: ?string[], endpoints: Object&lt;string, string&gt;, minified: boolean}` |  |

Returns `void`.

### `endpoint(name)`

An address the host configured (configure({ endpoints })), or '' when it did not.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | live, changes, pivotPage or capabilities |

Returns `string`.

### `register(name, o)`

Registers a library that lives outside the manifest (a host's own, or a domain module's): the loader loads it, orders it after what it requires and refuses it by the same rules as the manifest's libraries.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-extra" |
| `o` | `{base: string, entry: string, bundle: string, requires: string[], uses: string[], provides: Object&lt;string, string[]&gt;, legacy: string[], css: string[], scripts: string[], module: string}` | base: the folder holding the bundle (default: the elements folder); bundle: the file below it ("drishti-extra/drishti_extra.js", `entry` is the same thing under its older name); requires: library names; uses: libraries it may load by name at run time; provides: the registry points and names it adds as it loads ({"views.kind": ["gauge"]}), which need() follows to it; legacy: the libraries its one file holds (a pack, so they are not fetched again); css and scripts: addresses below the static root; module: the module it belongs to |

Returns `void`.

### `manifest()`

The manifest: every library by name, its files and requirements, and the one Elements version.

Returns `{elements: string, libraries: Object&lt;string, Object&gt;}`.

### `ELEMENTS_VERSION` : `string`

The version of Drishti Elements: one for every library (the manifest's `elements`), not Drishti's own.

### `libraryVersion(name)`

A library's version: the one Elements version (null when there is no such library).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-grid-view" |

Returns `?string`.

### `requirements(name)`

A library and every library it requires, deepest first, each once.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string[]`.

### `loaded(name)`

The library's API when it is loaded, else null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`.

### `load(names)`

Loads libraries (and what they require) into the page, each once; resolves with the API of the one named, or the APIs in order.

| Parameter | Type | Meaning |
|---|---|---|
| `names` | `(string\|string[])` | for example "drishti-grid-view" |

Returns `Promise&lt;(Object\|Object[])&gt;`.

```js
Drishti.elements.kernel.load('drishti-grid-model').then((grid) => grid.createGridModel({...}))
```

### `loadPart(name, part)`

Loads a part of a library (a file beside its bundle: drishti-events' inspector), after the library itself; resolves with the part's API.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the library ("drishti-events-link") |
| `part` | `string` | the part ("inspector") |

Returns `Promise&lt;Object&gt;`.

### `refused(name)`

Why a library may not be loaded on this page (its module is not on for the person), or null when it may.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-extra" |

Returns `?string`.

### `staticUrl(path)`

The address of a file under the static root (the vendored engines: "vendor/codemirror/codemirror.js").

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | relative to the static root |

Returns `string`.

### `loadScript(src)`

Loads a classic script into the page once (a vendored engine a library wraps: ECharts, CodeMirror, Arrow JS); resolves when it has run. A script the page already has (the same address, the query aside) is not loaded again.

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `string` | its address (staticUrl for a vendored file) |

Returns `Promise&lt;void&gt;`.

### `loadStyle(href)`

Adds a style sheet to the page once (a vendored engine's).

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` |  |

Returns `void`.

### `providerLibraries(point)`

Who provides the names of a registry point, from the manifest and from register(): { name: [libraries] }. Reads the table, loads nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `point` | `string` | for example "tree.layout" |

Returns `Object&lt;string, string[]&gt;`.

## drishti_registry.js

### `provide(point, name, value, o)`

A feature library adds something to a point as it loads. The first registration of a name is kept (a bundle loaded twice, or a pack and a single library, register once); `replace` lets a host override on purpose.

| Parameter | Type | Meaning |
|---|---|---|
| `point` | `string` | for example "tree.layout" |
| `name` | `string` | for example "grid" |
| `value` | `*` | what the point's owner reads (a function, a table) |
| `[o]` | `{replace: boolean}` |  |

Returns `boolean`: true when the value was stored.

### `provided(point, name)`

What is on the page under a point and a name now, or undefined. Never loads anything.

| Parameter | Type | Meaning |
|---|---|---|
| `point` | `string` |  |
| `name` | `string` |  |

Returns `*`.

### `need(point, name)`

Asks for what a point's owner needs: answers at once when it is on the page, else loads the library the manifest says provides it (a host's own, from register({ provides })) and answers with it.

| Parameter | Type | Meaning |
|---|---|---|
| `point` | `string` |  |
| `name` | `string` |  |

Returns `Promise&lt;*&gt;`: rejected, in words, when no library provides it.

### `providers(point)`

The names known under a point, loaded or not (the manifest's and the page's), in the order first seen.

| Parameter | Type | Meaning |
|---|---|---|
| `point` | `string` |  |

Returns `string[]`.

## drishti_deprecated.js

### `deprecated(name, instead, removedIn)`

Says once per page that an earlier spelling was used, and what to write instead.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the earlier spelling |
| `instead` | `string` | the name to write |
| `removedIn` | `string` | the version that no longer accepts it |

Returns `boolean`: whether this call warned (false: said before on this page).

### `deprecations()`

The earlier spellings met on this page so far, in order.

Returns `Array&lt;{name: string, instead: string, removedIn: string}&gt;`.

### `resetDeprecations()`

Forgets what was met (a test's fresh start).

Returns `void`.

## drishti_words.js

### `defineWords(language, table)`

Adds a language's words (a locale library calls it as it loads); a key already defined keeps its text.

| Parameter | Type | Meaning |
|---|---|---|
| `language` | `string` | for example "fr" |
| `table` | `Object&lt;string, string&gt;` | key -&gt; text, with {name} places |

Returns `void`.

### `language()`

The language the words are said in (default "en").

Returns `string`.

### `setLanguage(language)`

Sets the language of the words said from now on.

| Parameter | Type | Meaning |
|---|---|---|
| `language` | `string` |  |

Returns `void`.

### `tg(text, vars)`

A fixed label or a composed sentence of the grid in the current language: the key is "grid:" + the English text, which is also the fallback; {name} places filled from `vars` (a sentence built from values is one entry with places, never English pieces joined).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the English text, for example "Select all rows" or "Saved {n} changes" |
| `[vars]` | `Object&lt;string, *&gt;` |  |

Returns `string`.

### `tx(text, vars)`

A fixed label of a library in the current language: the key is "ui:" + the English text, which is also the fallback; {name} places filled from `vars`. (The grid's own labels are keyed "grid:".)

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the English text, for example "Move {name} up" |
| `[vars]` | `Object&lt;string, *&gt;` |  |

Returns `string`.

### `words(key, fallback, vars)`

A key's text in the current language, then in English, then the fallback, then the key; {name} places filled from `vars`.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` | for example "grid.noRows" |
| `[fallback]` | `string` | the text the library carries itself |
| `[vars]` | `Object&lt;string, *&gt;` |  |

Returns `string`.

## drishti_shared.js

### `SVG_NS`

The SVG namespace, for every element a library draws with createElementNS.

### `LINE_STYLES`

The line styles a line or an edge can have (a status is told by its line and glyph, never colour alone).

### `LINE_ENDS`

The ends a line or an edge can have at its target.

### `asList`

A value as a list: the array itself, or an empty one for anything else.

### `asText`

A value as text: empty for null and undefined, else String(v).

### `isFiniteNumber`

Whether a value is a number that is finite (not NaN, not an infinity, not a numeric string).

### `asOption(o)`

An option as a list or a column offers it: a {value, label} object, or a plain value that is its own label.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `*` |  |

Returns `{value: *, label: string}`.

### `ulid(now, rnd)`

A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `number` | milliseconds (default: now) |
| `[rnd]` | `function(): number` | a random number in [0, 1) (default: crypto, else Math.random) |

Returns `string`.

## drishti_index.js

### `install(root)`

Starts drishti-kernel in a page (the bundle calls it when it loads; nothing happens without a document): the console's URL sub-path (window.drishti_url, Drishti.url) and window.Drishti.elements.load.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-kernel

### `Listener`

A listener: the event's payload and its name.

| Name | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `type` | `string` |  |

### `ToastOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[text]` | `string` | the message, as text |
| `[html]` | `string` | the message as markup (escape what is not yours) |
| `[href]` | `string` | the toast is a link |
| `[className]` | `string` | the toast's classes |
| `[attrs]` | `Object&lt;string, string&gt;` | more attributes (data-toast ...) |
| `[action]` | `{label: string, run: function(): void, className: string}` | a button in the toast; a click runs it and closes the toast |
| `[timeout]` | `number` | ms before it goes (the tray's default; 0: it stays) |

### `TrackHandlers` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[start]` | `function(PointerEvent): (boolean\|void)` | the press became a drag; false cancels it |
| `move` | `function(PointerEvent): void` |  |
| `end` | `function(PointerEvent, boolean, boolean): void` | (event, committed, moved): committed is false after Escape or a cancel |
